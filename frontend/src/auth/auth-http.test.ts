import { AxiosError, AxiosHeaders, type AxiosAdapter, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http, login, logout, resetCsrf } from '../api/http';
import type { AuthResponse } from '../types/domain';
import { getSession, setSession } from './session';

const account: AuthResponse = { accessToken: 'expired', tokenType: 'Bearer', expiresIn: 900,
  usuario: { id: 'account-1', username: 'test.admin', email: 'test@example.test', rol: 'ADMIN', activo: true, version: 0 } };
const renewed: AuthResponse = { ...account, accessToken: 'renewed' };
const originalAdapter = http.defaults.adapter;

function response(config: InternalAxiosRequestConfig, data: unknown, status = 200): AxiosResponse {
  if (config.url === '/auth/csrf' && status === 200 && typeof data === 'object' && data !== null && 'token' in data && typeof data.token === 'string') {
    // Model the actual endpoint's readable cookie, not just its JSON response.
    document.cookie = `XSRF-TOKEN=${encodeURIComponent(data.token)}; path=/`;
  }
  return { data, status, statusText: String(status), headers: new AxiosHeaders(), config };
}
function denied(config: InternalAxiosRequestConfig): never {
  throw new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined, response(config, {}, 401));
}

function clearCsrfCookie() { document.cookie = 'XSRF-TOKEN=; max-age=0; path=/'; }
beforeEach(() => { clearCsrfCookie(); setSession(account); resetCsrf(); });
afterEach(() => {
  if (originalAdapter !== undefined) http.defaults.adapter = originalAdapter;
  else delete http.defaults.adapter;
  clearCsrfCookie(); setSession(null); resetCsrf(); vi.restoreAllMocks();
});

describe('Autenticación HTTP real con adaptador de prueba', () => {
  it('obtiene CSRF nuevo si la cookie desaparece entre dos mutaciones sin repetir un 403', async () => {
    let csrfRequests = 0;
    let writes = 0;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: `csrf-${++csrfRequests}`, headerName: 'X-XSRF-TOKEN' });
      const cookie = document.cookie.split(';').map(value => value.trim()).find(value => value.startsWith('XSRF-TOKEN='));
      if (!cookie || config.headers.get('X-XSRF-TOKEN') !== decodeURIComponent(cookie.slice('XSRF-TOKEN='.length))) {
        throw new AxiosError('Forbidden', 'ERR_BAD_REQUEST', config, undefined, response(config, {}, 403));
      }
      writes += 1;
      // Reproduce the real browser observation after the first assignment.
      clearCsrfCookie();
      return response(config, { id: 'line-1' });
    };
    await http.post('/lineas/line-1/asignar-tuc-tuc', { tucTucId: 'vehicle-1', motivo: 'Primera asignación', version: 0 });
    expect(document.cookie.includes('XSRF-TOKEN=')).toBe(false);
    await http.post('/lineas/line-1/asignar-tuc-tuc', { tucTucId: 'vehicle-2', motivo: 'Reasignación', version: 1 });
    expect(csrfRequests).toBe(2);
    expect(writes).toBe(2);
  });

  it('comparte la obtención CSRF entre escrituras concurrentes tras desaparecer la cookie', async () => {
    let csrfRequests = 0;
    let writes = 0;
    let release: () => void = () => undefined;
    const gate = new Promise<void>(resolve => { release = resolve; });
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') {
        csrfRequests += 1;
        if (csrfRequests > 1) await gate;
        return response(config, { token: `csrf-${csrfRequests}`, headerName: 'X-XSRF-TOKEN' });
      }
      expect(document.cookie.includes(`XSRF-TOKEN=${String(config.headers.get('X-XSRF-TOKEN'))}`)).toBe(true);
      writes += 1;
      return response(config, {});
    };
    await http.post('/lineas', {});
    clearCsrfCookie();
    const requests = Promise.all([http.post('/lineas', {}), http.post('/tuc-tucs', {})]);
    await vi.waitFor(() => expect(csrfRequests).toBe(2));
    release();
    await requests;
    expect(csrfRequests).toBe(2);
    expect(writes).toBe(3);
  });

  it('conserva la identidad y no renueva ni repite si la contraseña actual es incorrecta', async () => {
    const activeSession = { ...account, accessToken: 'valid-session' };
    setSession(activeSession);
    let passwordRequests = 0;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      expect(config.url).toBe('/auth/change-password');
      passwordRequests += 1;
      throw new AxiosError('Unauthorized', 'ERR_BAD_REQUEST', config, undefined,
        response(config, { codigo: 'INVALID_CREDENTIALS', mensaje: 'La contraseña actual no es válida' }, 401));
    };
    await expect(http.put('/auth/change-password', { passwordActual: 'incorrect-password', passwordNueva: 'another-password' })).rejects.toBeInstanceOf(AxiosError);
    expect(passwordRequests).toBe(1);
    expect(getSession()).toBe(activeSession);
  });

  it('comparte una renovación entre solicitudes concurrentes y no envía Bearer al endpoint de cookie', async () => {
    let refreshes = 0;
    let release: () => void = () => undefined;
    const gate = new Promise<void>(resolve => { release = resolve; });
    const adapter: AxiosAdapter = async config => {
      expect(config.withCredentials).toBe(true);
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf-1', headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/refresh') {
        refreshes += 1;
        expect(config.headers.has('Authorization')).toBe(false);
        expect(config.headers.get('X-XSRF-TOKEN')).toBe('csrf-1');
        await gate;
        return response(config, renewed);
      }
      if (config.headers.get('Authorization') !== 'Bearer renewed') denied(config);
      return response(config, { ok: true });
    };
    http.defaults.adapter = adapter;
    const requests = Promise.all([http.get('/lineas'), http.get('/tuc-tucs')]);
    await vi.waitFor(() => expect(refreshes).toBe(1));
    release();
    await requests;
    expect(refreshes).toBe(1);
    expect(getSession()?.accessToken).toBe('renewed');
  });

  it('renueva CSRF después del refresh y conserva la clave de idempotencia en una única repetición', async () => {
    let csrfRequests = 0;
    const writes: { csrf: unknown; key: unknown }[] = [];
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: `csrf-${++csrfRequests}`, headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/refresh') return response(config, renewed);
      writes.push({ csrf: config.headers.get('X-XSRF-TOKEN'), key: config.headers.get('Idempotency-Key') });
      if (config.headers.get('Authorization') === 'Bearer expired') denied(config);
      return response(config, { id: 'vehicle-1' });
    };
    await http.patch('/tuc-tucs/vehicle-1/activo', { activo: false, motivo: 'Revisión', version: 0 }, { headers: { 'Idempotency-Key': 'stable-key' } });
    expect(writes).toEqual([{ csrf: 'csrf-1', key: 'stable-key' }, { csrf: 'csrf-2', key: 'stable-key' }]);
    expect(csrfRequests).toBe(2);
  });

  it('borra la identidad si la renovación falla, sin repetir la mutación', async () => {
    let writes = 0;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      if (config.url !== '/auth/refresh') writes += 1;
      return denied(config);
    };
    await expect(http.post('/lineas', {})).rejects.toBeInstanceOf(AxiosError);
    expect(getSession()).toBeNull();
    expect(writes).toBe(1);
  });

  it('limpia una sesión rechazada tras renovar y nunca entra en un ciclo de refresh', async () => {
    let refreshes = 0;
    let requests = 0;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/refresh') { refreshes += 1; return response(config, renewed); }
      requests += 1;
      return denied(config);
    };
    await expect(http.get('/auth/me')).rejects.toBeInstanceOf(AxiosError);
    expect(refreshes).toBe(1);
    expect(requests).toBe(2);
    expect(getSession()).toBeNull();
  });

  it('conserva la sesión si el servidor no confirma logout y permite reintentarlo', async () => {
    let offline = true;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      expect(config.headers.has('Authorization')).toBe(false);
      if (offline) throw new AxiosError('Network Error', 'ERR_NETWORK', config);
      return response(config, null, 204);
    };
    await expect(logout()).rejects.toBeInstanceOf(AxiosError);
    expect(getSession()).toBe(account);
    offline = false;
    await logout();
    expect(getSession()).toBeNull();
  });

  it('inicia sesión con CSRF y renueva el token CSRF antes de la siguiente escritura', async () => {
    let csrfRequests = 0;
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: `csrf-${++csrfRequests}`, headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/login') {
        expect(config.headers.has('Authorization')).toBe(false);
        expect(config.headers.get('X-XSRF-TOKEN')).toBe('csrf-1');
        return response(config, renewed);
      }
      expect(config.headers.get('X-XSRF-TOKEN')).toBe('csrf-2');
      return response(config, {});
    };
    await login('test.admin', 'a-test-password');
    await http.post('/lineas', {});
    expect(csrfRequests).toBe(2);
  });

  it('no restaura identidad con un refresh tardío después del logout confirmado', async () => {
    let refreshes = 0;
    let release: () => void = () => undefined;
    const gate = new Promise<void>(resolve => { release = resolve; });
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/logout') return response(config, null, 204);
      if (config.url === '/auth/refresh') { refreshes += 1; await gate; return response(config, renewed); }
      return denied(config);
    };
    const request = http.get('/lineas');
    await vi.waitFor(() => expect(refreshes).toBe(1));
    await logout();
    expect(getSession()).toBeNull();
    const rejected = expect(request).rejects.toThrow('La sesión cambió');
    release();
    await rejected;
    expect(getSession()).toBeNull();
  });

  it('no repite una operación pendiente bajo una cuenta diferente', async () => {
    let requests = 0;
    let release: () => void = () => undefined;
    const gate = new Promise<void>(resolve => { release = resolve; });
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      requests += 1;
      await gate;
      return denied(config);
    };
    const request = http.post('/lineas', {});
    await vi.waitFor(() => expect(requests).toBe(1));
    const anotherAccount = { ...renewed, usuario: { ...renewed.usuario, id: 'another-account' } };
    setSession(anotherAccount);
    const rejected = expect(request).rejects.toBeInstanceOf(AxiosError);
    release();
    await rejected;
    expect(requests).toBe(1);
    expect(getSession()).toBe(anotherAccount);
  });

  it('conserva una sesión renovada si la operación repetida falla por permisos', async () => {
    http.defaults.adapter = async config => {
      if (config.url === '/auth/csrf') return response(config, { token: 'csrf', headerName: 'X-XSRF-TOKEN' });
      if (config.url === '/auth/refresh') return response(config, renewed);
      if (config.headers.get('Authorization') === 'Bearer expired') return denied(config);
      throw new AxiosError('Forbidden', 'ERR_BAD_REQUEST', config, undefined, response(config, {}, 403));
    };
    await expect(http.get('/usuarios')).rejects.toBeInstanceOf(AxiosError);
    expect(getSession()).toBe(renewed);
  });
});
