import type { AuthResponse } from '../types/domain';

let session: AuthResponse | null = null;
let revision = 0;
const listeners = new Set<() => void>();
export function getSession() { return session; }
export function getSessionRevision() { return revision; }
export function setSession(value: AuthResponse | null) {
  session = value;
  revision += 1;
  for (const listener of listeners) listener();
}
export function subscribeSession(listener: () => void) {
  listeners.add(listener);
  return () => { listeners.delete(listener); };
}
