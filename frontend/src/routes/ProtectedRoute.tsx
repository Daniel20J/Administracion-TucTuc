import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import type { Role } from '../types/domain';

export function ProtectedRoute({ roles }: { roles?: readonly Role[] }) {
  const { user, restoring } = useAuth();
  const location = useLocation();
  if (restoring) return <div className="p1-session-loading" role="status">Comprobando sesión…</div>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  if (roles && !roles.includes(user.rol)) return <Navigate to="/" replace />;
  return <Outlet />;
}
