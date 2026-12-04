import { Link } from 'react-router-dom';
import { Route, Truck, Users } from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { usePage } from '../../hooks/usePage';
import { Card } from '../../components/Card';
import { EmptyState } from '../../components/EmptyState';
import { StatusBadge } from '../../components/StatusBadge';
import type { Line } from '../../types/domain';
import { stateLabel } from '../../utils/format';
import { ErrorNotice } from './Feedback';

export function HomePage() {
  const { user } = useAuth();
  const { data, loading, error, reload } = usePage<Line>('/lineas', '', 0);
  return <><div className="tt-page-heading"><div><h1>{user?.rol === 'PILOTO' ? 'Mi unidad' : 'Panel de flota'}</h1><p>{user?.rol === 'ADMIN' ? 'Administra las personas y las asignaciones de tus líneas.' : 'Consulta las líneas disponibles para tu cuenta.'}</p></div></div>
    <ErrorNotice message={error} retry={reload} />
    {loading ? <p role="status">Consultando flota…</p> : null}
    {!loading && data ? <><div className="p1-home-summary"><Card title="Líneas disponibles" icon={Route}><p className="p1-kpi">{data.totalElements}</p><Link to="/lineas">Consultar líneas</Link></Card>
      <Card title="Vehículos" icon={Truck}><p>Consulta la disponibilidad y la asignación de cada tuc tuc.</p><Link to="/vehiculos">Consultar vehículos</Link></Card>
      <Card title="Pilotos" icon={Users}><p>{user?.rol === 'PILOTO' ? 'Consulta tu perfil y tu asignación vigente.' : 'Consulta los perfiles y sus líneas asignadas.'}</p><Link to="/pilotos">Consultar pilotos</Link></Card></div>
      {data.items.length ? <section className="p1-section"><h2>{user?.rol === 'PILOTO' ? 'Tu asignación vigente' : 'Líneas de tu flota'}</h2><div className="p1-records">{data.items.map(line => <Card key={line.id} title={`Línea ${line.numero}`}>
        <StatusBadge tone={line.estadoOperativo === 'OPERANDO' ? 'success' : 'neutral'}>{stateLabel(line.estadoOperativo)}</StatusBadge><dl className="p1-details"><dt>Vehículo</dt><dd>{line.tucTuc ? `${line.tucTuc.placa} · ${line.tucTuc.marca} ${line.tucTuc.modelo}` : 'Sin vehículo asignado'}</dd><dt>Piloto</dt><dd>{line.piloto?.nombre ?? 'Sin piloto asignado'}</dd></dl><Link className="p1-link-button" to={`/lineas/${line.id}`}>Ver línea</Link>
      </Card>)}</div>{data.totalElements > data.items.length ? <p><Link to="/lineas">Consultar todas las líneas</Link></p> : null}</section> : <EmptyState title="Sin líneas disponibles" description={user?.rol === 'ADMIN' ? 'Registra un propietario y una línea para comenzar a organizar tu flota.' : 'No tienes líneas asignadas actualmente. Contacta al administrador.'} />}
    </> : null}
  </>;
}
