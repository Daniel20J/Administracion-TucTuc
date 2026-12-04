import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import type { Role, User } from '../types/domain';
import { ProtectedRoute } from './ProtectedRoute';

const state = vi.hoisted(() => ({ user: null as User | null, restoring: false }));
vi.mock('../auth/AuthContext', () => ({ useAuth: () => state }));
afterEach(() => { cleanup(); state.user = null; state.restoring = false; });

function LoginDestination() {
  const location = useLocation();
  const destination = location.state as { from?: string } | null;
  return <p>Acceso requerido para {destination?.from}</p>;
}
function open(rol?: Role) {
  state.user = rol ? { id: 'user-1', username: 'test.user', email: 'user@example.test', rol, activo: true, version: 0 } : null;
  return render(<MemoryRouter initialEntries={['/usuarios']}><Routes>
    <Route path="/" element={<p>Inicio autorizado</p>} />
    <Route path="/login" element={<LoginDestination />} />
    <Route element={<ProtectedRoute roles={['ADMIN']} />}><Route path="/usuarios" element={<p>Administración de cuentas</p>} /></Route>
  </Routes></MemoryRouter>);
}

describe('Navegación protegida por rol', () => {
  it('redirige una sesión ausente al login y conserva el destino solicitado', async () => {
    open();
    expect(await screen.findByText('Acceso requerido para /usuarios')).toBeInTheDocument();
    expect(screen.queryByText('Administración de cuentas')).not.toBeInTheDocument();
  });
  it.each<Role>(['PROPIETARIO', 'PILOTO'])('impide a %s abrir administración mediante URL directa', async rol => {
    open(rol);
    expect(await screen.findByText('Inicio autorizado')).toBeInTheDocument();
    expect(screen.queryByText('Administración de cuentas')).not.toBeInTheDocument();
  });
  it('permite al administrador abrir las cuentas', () => {
    open('ADMIN');
    expect(screen.getByText('Administración de cuentas')).toBeInTheDocument();
  });
  it('espera restaurar la sesión antes de mostrar información o redirigir', () => {
    state.restoring = true;
    open();
    expect(screen.getByRole('status')).toHaveTextContent('Comprobando sesión');
    expect(screen.queryByText('Acceso requerido para /usuarios')).not.toBeInTheDocument();
  });
});
