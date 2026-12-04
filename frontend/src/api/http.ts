import axios, { AxiosHeaders, type InternalAxiosRequestConfig } from 'axios';
import type { AuthResponse } from '../types/domain';
import { getSession, getSessionRevision, setSession } from '../auth/session';

declare module 'axios' {
  interface AxiosRequestConfig { skipAuthRefresh?: boolean; authRetried?: boolean; authActorId?: string }
}

/** The only HTTP client. Credentials and CSRF tokens stay in memory. */
export const http = axios.create({ baseURL: '/api/v1', timeout: 15_000,
  withCredentials: true, headers: { Accept: 'application/json' } });
let csrfToken: string | null = null;
let csrfFlight: Promise<string> | null = null;
let refreshFlight: Promise<AuthResponse> | null = null;

const cookieAuth = (url: string) => ['/auth/login', '/auth/refresh', '/auth/logout', '/auth/csrf'].includes(url);

function currentCsrfCookie(): string | null {
  if (typeof document === 'undefined') return null;
  const cookie = document.cookie.split(';').map(value => value.trim()).find(value => value.startsWith('XSRF-TOKEN='));
  if (!cookie) return null;
  try { return decodeURIComponent(cookie.slice('XSRF-TOKEN='.length)); }
  catch { return null; }
}

export function resetCsrf() { csrfToken = null; }
export async function ensureCsrf(): Promise<string> {
  // The server or another tab may clear/rotate the cookie between domain commands.
  // A cached header alone cannot authenticate an unsafe request without that cookie.
  if (csrfToken && currentCsrfCookie() === csrfToken) return csrfToken;
  csrfToken = null;
  if (!csrfFlight) {
    csrfFlight = http.get<{ token: string; headerName: string }>('/auth/csrf', { skipAuthRefresh: true })
      .then(({ data }) => {
        if (typeof data.token !== 'string' || !data.token || data.headerName !== 'X-XSRF-TOKEN') throw new Error('No fue posible preparar una solicitud segura.');
        csrfToken = data.token;
        return data.token;
      }).finally(() => { csrfFlight = null; });
  }
  return csrfFlight;
}

export function refreshSession(): Promise<AuthResponse> {
  if (!refreshFlight) {
    const startedRevision = getSessionRevision();
    refreshFlight = http.post<AuthResponse>('/auth/refresh', {}, { skipAuthRefresh: true })
      .then(({ data }) => {
        if (getSessionRevision() !== startedRevision) throw new Error('La sesión cambió durante la renovación.');
        setSession(data); resetCsrf(); return data;
      })
      .catch((error: unknown) => {
        if (getSessionRevision() === startedRevision) { setSession(null); resetCsrf(); }
        throw error;
      })
      .finally(() => { refreshFlight = null; });
  }
  return refreshFlight;
}

http.interceptors.request.use(async (config: InternalAxiosRequestConfig) => {
  config.headers = AxiosHeaders.from(config.headers);
  const session = getSession();
  const token = session?.accessToken;
  if (session && !config.authActorId) config.authActorId = session.usuario.id;
  if (token && !cookieAuth(config.url ?? '')) config.headers.set('Authorization', `Bearer ${token}`);
  else config.headers.delete('Authorization');
  if (!['get', 'head', 'options'].includes((config.method ?? 'get').toLowerCase())) {
    config.headers.set('X-XSRF-TOKEN', await ensureCsrf());
  }
  return config;
});

http.interceptors.response.use(response => response, async (error: unknown) => {
  if (!axios.isAxiosError(error)) throw error;
  const config = error.config;
  if (error.response?.status !== 401 || !config || config.skipAuthRefresh || cookieAuth(config.url ?? '')) throw error;
  const problem: unknown = error.response.data;
  // A rejected current password is a form error, not an expired access session.
  if (typeof problem === 'object' && problem !== null && 'codigo' in problem && problem.codigo === 'INVALID_CREDENTIALS') throw error;
  // Never replay an earlier account's request as a newly logged-in account.
  if (config.authActorId !== getSession()?.usuario.id) throw error;
  if (config.authRetried) { setSession(null); resetCsrf(); throw error; }
  config.authRetried = true;
  // A concurrent request may receive its old-token 401 after refresh already finished.
  const currentToken = getSession()?.accessToken;
  if (!currentToken || config.headers.get('Authorization') === `Bearer ${currentToken}`) await refreshSession();
  return await http.request(config);
});

export async function login(identificador: string, password: string) {
  const { data } = await http.post<AuthResponse>('/auth/login', { identificador, password }, { skipAuthRefresh: true });
  setSession(data); resetCsrf();
  return data;
}

export async function logout() {
  await http.post('/auth/logout', {}, { skipAuthRefresh: true });
  setSession(null); resetCsrf();
}

export function errorMessage(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const data: unknown = error.response?.data;
    if (typeof data === 'object' && data !== null && 'mensaje' in data && typeof data.mensaje === 'string') return data.mensaje;
    if (error.response?.status === 403) return 'No tienes permiso para realizar esta operación.';
    if (error.response?.status === 409) return 'Los datos cambiaron. Actualiza la vista antes de volver a guardar.';
    if (!error.response) return 'No fue posible conectar con el servicio. Inténtalo nuevamente.';
  }
  return 'No fue posible completar la operación.';
}

export async function checkHealth(): Promise<void> {
  const { data } = await http.get<unknown>('/health');
  if (typeof data !== 'object' || data === null || !('status' in data) || data.status !== 'UP') {
    throw new Error('El servicio no confirmó su disponibilidad.');
  }
}
