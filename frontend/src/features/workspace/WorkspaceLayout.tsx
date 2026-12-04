import { useState } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import { Home, Route, Truck, Users, UserRound, Shield, LogOut, Tags, CalendarDays } from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { logout, errorMessage } from '../../api/http';
import { Button } from '../../components/Button';
import { TucTucMark } from '../../assets/TucTucMark';
import { ErrorNotice } from './Feedback';
import { stateLabel } from '../../utils/format';

export function WorkspaceLayout() {
  const { user } = useAuth();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const navigation = [{ path: '/', label: 'Inicio', icon: Home }, { path: '/lineas', label: 'Líneas', icon: Route },
    { path: '/cuotas', label: 'Cuotas', icon: CalendarDays },
    { path: '/vehiculos', label: 'Vehículos', icon: Truck }, { path: '/pilotos', label: 'Pilotos', icon: Users }];
  if (user?.rol === 'ADMIN' || user?.rol === 'PROPIETARIO') navigation.push(
    { path: '/propietarios', label: 'Propietarios', icon: UserRound },
    { path: '/motivos-cuota', label: 'Motivos', icon: Tags });
  if (user?.rol === 'ADMIN') navigation.push({ path: '/usuarios', label: 'Usuarios', icon: Shield });
  async function signOut() {
    setBusy(true); setError('');
    try { await logout(); } catch (failure) { setError(`No se confirmó el cierre de sesión. Puedes volver a intentarlo. ${errorMessage(failure)}`); }
    finally { setBusy(false); }
  }
  return <div className="tt-shell p1-workspace"><a className="tt-skip-link" href="#contenido-principal">Saltar al contenido</a>
    <header className="tt-header"><div className="tt-header__inner p1-header-inner"><Link to="/" className="tt-brand p1-brand" aria-label="TucTuc Manager, inicio"><span className="tt-brand__symbol"><TucTucMark /></span><span className="tt-brand__text"><strong>TucTuc Manager</strong><span>GESTIÓN DE LÍNEAS</span></span></Link>
      <nav className="p1-desktop-nav" aria-label="Navegación principal">{navigation.map(({ path, label, icon: Icon }) => <NavLink key={path} to={path} end={path === '/'}><Icon size={18} aria-hidden="true" />{label}</NavLink>)}</nav>
      <div className="p1-account"><Link to="/perfil" aria-label="Mi perfil"><UserRound size={20} aria-hidden="true" /><span>{user?.username}</span></Link><Button variant="secondary" icon={LogOut} loading={busy} loadingLabel="Saliendo…" onClick={() => void signOut()}>Salir</Button></div>
    </div></header>
    <div className="p1-context"><span>{user ? stateLabel(user.rol) : ''}</span><Link to="/perfil">Mi perfil</Link></div>
    <nav className="p1-mobile-menu" aria-label="Más secciones">{navigation.slice(3).map(({ path, label }) => <NavLink key={path} to={path}>{label}</NavLink>)}</nav>
    <main id="contenido-principal" className="tt-main" tabIndex={-1}><ErrorNotice message={error} /><Outlet /></main>
    <nav className="p1-bottom-nav" aria-label="Navegación principal móvil">{navigation.slice(0, 3).map(({ path, label, icon: Icon }) => <NavLink key={path} to={path} end={path === '/'}><Icon size={22} aria-hidden="true" /><span>{label}</span></NavLink>)}<NavLink to="/perfil"><UserRound size={22} aria-hidden="true" /><span>Perfil</span></NavLink></nav>
  </div>;
}
