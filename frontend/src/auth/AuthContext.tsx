import { createContext, useContext, useEffect, useState, useSyncExternalStore, type ReactNode } from 'react';
import { refreshSession } from '../api/http';
import { getSession, subscribeSession } from './session';
import type { User } from '../types/domain';

interface AuthContextValue { user: User | null; restoring: boolean }
const AuthContext = createContext<AuthContextValue | null>(null);
let restoration: Promise<unknown> | null = null;

export function AuthProvider({ children }: { children: ReactNode }) {
  const session = useSyncExternalStore(subscribeSession, getSession, () => null);
  const [restoring, setRestoring] = useState(true);
  useEffect(() => {
    let active = true;
    if (!restoration) restoration = refreshSession().catch(() => null);
    void restoration.finally(() => { if (active) setRestoring(false); });
    return () => { active = false; };
  }, []);
  return <AuthContext.Provider value={{ user: session?.usuario ?? null, restoring }}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error('AuthProvider es obligatorio');
  return context;
}
