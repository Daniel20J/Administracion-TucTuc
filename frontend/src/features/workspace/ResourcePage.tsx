import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Plus, Search, Pencil, Power, UserRoundPlus, Unlink } from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { usePage } from '../../hooks/usePage';
import { http, errorMessage } from '../../api/http';
import { Button } from '../../components/Button';
import { EmptyState } from '../../components/EmptyState';
import { StatusBadge } from '../../components/StatusBadge';
import type { Entity, Resource, User } from '../../types/domain';
import { stateLabel } from '../../utils/format';
import { ActionForm } from './ActionForm';
import { Dialog } from './Dialog';
import { EntityForm } from './EntityForm';
import { ErrorNotice, Pagination } from './Feedback';
import { entityLabel } from './RemoteSelect';

const names: Record<Resource, { title: string; singular: string; description: string }> = {
  usuarios: { title: 'Usuarios', singular: 'usuario', description: 'Administra las cuentas y su acceso al sistema.' },
  propietarios: { title: 'Propietarios', singular: 'propietario', description: 'Perfiles de quienes administran sus líneas y vehículos.' },
  pilotos: { title: 'Pilotos', singular: 'piloto', description: 'Consulta pilotos y gestiona sus asignaciones vigentes.' },
  'tuc-tucs': { title: 'Vehículos', singular: 'vehículo', description: 'Identidad física, disponibilidad y línea asignada de cada tuc tuc.' },
  lineas: { title: 'Líneas', singular: 'línea', description: 'Consulta el estado y las asignaciones de tus líneas.' },
};

type Modal = { type: 'create' } | { type: 'edit'; item: Entity } | { type: 'vehicle'; item: Extract<Entity, { placa: string }> }
  | { type: 'pilotAssign' | 'pilotRemove'; item: Extract<Entity, { licencia: string }> } | { type: 'userActive'; item: User };

function UserActivation({ user, done, cancel }: { user: User; done: () => void; cancel: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  async function confirm() {
    setBusy(true); setError('');
    try { await http.patch(`/usuarios/${user.id}/activo`, { activo: !user.activo, version: user.version }); done(); }
    catch (failure) { setError(errorMessage(failure)); }
    finally { setBusy(false); }
  }
  return <div className="tt-stack"><p>{user.activo ? 'Se revocarán todas las sesiones de esta cuenta. Su historial y sus vínculos se conservarán.' : 'La cuenta podrá volver a iniciar sesión con sus credenciales.'}</p>
    <ErrorNotice message={error} /><div className="p1-actions"><Button loading={busy} onClick={() => void confirm()}>{user.activo ? 'Confirmar desactivación' : 'Confirmar activación'}</Button><Button variant="secondary" onClick={cancel} disabled={busy}>Cancelar</Button></div></div>;
}

export function ResourcePage({ kind }: { kind: Resource }) {
  const { user } = useAuth();
  const admin = user?.rol === 'ADMIN';
  const [search, setSearch] = useState('');
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState('');
  const [modal, setModal] = useState<Modal | null>(null);
  const extra = filter ? new URLSearchParams({ [kind === 'usuarios' ? 'rol' : 'estado']: filter }).toString() : '';
  const { data, loading, error, reload } = usePage<Entity>(`/${kind}`, q, page, extra);
  const title = names[kind];
  const close = () => setModal(null);
  const done = () => { close(); reload(); };

  return <><div className="tt-page-heading"><div><h1>{title.title}</h1><p>{title.description}</p></div>
    {admin ? <Button icon={Plus} onClick={() => setModal({ type: 'create' })}>Crear {title.singular}</Button> : null}</div>
    <section className="p1-toolbar" aria-label={`Filtros de ${title.title}`}>
      <form onSubmit={event => { event.preventDefault(); setQ(search.trim()); setPage(0); }} className="p1-search"><label htmlFor={`buscar-${kind}`} className="p1-visually-hidden">Buscar {title.title.toLowerCase()}</label><input id={`buscar-${kind}`} type="search" placeholder={`Buscar ${title.title.toLowerCase()}`} value={search} onChange={event => setSearch(event.target.value)} /><Button type="submit" icon={Search}>Buscar</Button></form>
      {kind === 'usuarios' || kind === 'lineas' ? <label className="p1-filter">{kind === 'usuarios' ? 'Rol' : 'Estado'}<select value={filter} onChange={event => { setFilter(event.target.value); setPage(0); }}><option value="">Todos</option>
        {(kind === 'usuarios' ? ['ADMIN', 'PROPIETARIO', 'PILOTO'] : ['OPERANDO', 'SIN_PILOTO', 'SIN_VEHICULO', 'INACTIVO', 'VARADO', 'SIN_PERMISO']).map(value => <option key={value} value={value}>{stateLabel(value)}</option>)}
      </select></label> : null}
    </section>
    <ErrorNotice message={error} retry={reload} />
    {loading ? <p role="status" className="p1-loading">Cargando registros…</p> : null}
    {!loading && data?.items.length === 0 ? <EmptyState title="No hay registros" description={q || filter ? 'Cambia los filtros para buscar otros resultados.' : 'Aquí aparecerán los registros disponibles para tu cuenta.'} /> : null}
    {data && !loading ? <><div className="p1-records" role="list" aria-label={title.title}>{data.items.map(item => <article className="p1-record" key={item.id} role="listitem">
      <div className="p1-record__heading"><h2>{entityLabel(item)}</h2>
        {'estadoOperativo' in item ? <StatusBadge tone={item.estadoOperativo === 'OPERANDO' ? 'success' : item.estadoOperativo === 'VARADO' || item.estadoOperativo === 'SIN_PERMISO' ? 'error' : 'neutral'}>{stateLabel(item.estadoOperativo)}</StatusBadge> : 'activo' in item ? <StatusBadge tone={item.activo ? 'success' : 'neutral'}>{item.activo ? 'Activo' : 'Inactivo'}</StatusBadge> : null}
      </div>
      <dl className="p1-details">
        {'username' in item ? <><dt>Rol</dt><dd>{stateLabel(item.rol)}</dd><dt>Correo</dt><dd>{item.email}</dd></> : null}
        {'nombre' in item ? <><dt>Teléfono</dt><dd>{item.telefono || 'Sin registrar'}</dd></> : null}
        {'licencia' in item ? <><dt>Licencia</dt><dd>{item.licencia}</dd><dt>Asignación</dt><dd>{item.lineaId ? <Link to={`/lineas/${item.lineaId}`}>Ver línea asignada</Link> : 'Sin línea asignada'}</dd></> : null}
        {'placa' in item ? <><dt>Año / color</dt><dd>{item.anio} · {item.color}</dd><dt>Asignación</dt><dd>{item.lineaId ? <Link to={`/lineas/${item.lineaId}`}>Ver línea asignada</Link> : 'Sin línea asignada'}</dd></> : null}
        {'numero' in item ? <><dt>Piloto</dt><dd>{item.piloto?.nombre ?? 'Sin piloto asignado'}</dd><dt>Vehículo</dt><dd>{item.tucTuc ? `${item.tucTuc.placa} · ${item.tucTuc.marca} ${item.tucTuc.modelo}` : 'Sin vehículo asignado'}</dd></> : null}
      </dl>
      <div className="p1-actions p1-record__actions">
        {'numero' in item ? <Link className="p1-link-button" to={`/lineas/${item.id}`}>Ver detalle</Link> : null}
        {admin ? <Button icon={Pencil} variant="secondary" onClick={() => setModal({ type: 'edit', item })}>Editar</Button> : null}
        {'placa' in item && (admin || user?.rol === 'PROPIETARIO') ? <Button icon={Power} variant="secondary" onClick={() => setModal({ type: 'vehicle', item })}>{item.activo ? 'Inactivar' : 'Activar'}</Button> : null}
        {'licencia' in item && admin ? <><Button icon={UserRoundPlus} variant="secondary" disabled={!item.activo} onClick={() => setModal({ type: 'pilotAssign', item })}>{item.lineaId ? 'Reasignar piloto' : 'Asignar piloto'}</Button>
          {item.lineaId ? <Button icon={Unlink} variant="secondary" onClick={() => setModal({ type: 'pilotRemove', item })}>Desasignar piloto</Button> : null}</> : null}
        {'username' in item && admin ? <Button icon={Power} variant="secondary" onClick={() => setModal({ type: 'userActive', item })}>{item.activo ? 'Desactivar cuenta' : 'Activar cuenta'}</Button> : null}
      </div>
    </article>)}</div><Pagination page={page} totalPages={data.totalPages} total={data.totalElements} loading={loading} change={setPage} /></> : null}
    {modal ? <Dialog title={modal.type === 'create' ? `Crear ${title.singular}` : modal.type === 'edit' ? `Editar ${title.singular}` : modal.type === 'vehicle' ? `${modal.item.activo ? 'Inactivar' : 'Activar'} vehículo` : modal.type === 'pilotAssign' ? 'Asignar piloto a una línea' : modal.type === 'pilotRemove' ? 'Desasignar piloto' : 'Cambiar acceso de la cuenta'} close={close}>
      {modal.type === 'create' || modal.type === 'edit' ? <EntityForm kind={kind} {...(modal.type === 'edit' ? { item: modal.item } : {})} saved={done} cancel={close} /> : null}
      {modal.type === 'vehicle' ? <ActionForm path={`/tuc-tucs/${modal.item.id}/activo`} method="patch" version={modal.item.version} extra={{ activo: !modal.item.activo }} explanation={modal.item.activo ? 'El vehículo dejará de prestar servicio. Se conservarán su línea, piloto e historial.' : 'El vehículo volverá a estar activo. Sus asignaciones e historial se conservarán.'} saved={done} cancel={close} /> : null}
      {modal.type === 'pilotAssign' ? <ActionForm path={`/pilotos/${modal.item.id}/asignar`} version={modal.item.version} choice={{ label: 'Línea de destino', path: '/lineas', field: 'lineaId' }} explanation="Se cerrará la asignación anterior del piloto, si existe, y se conservará su historial." saved={done} cancel={close} /> : null}
      {modal.type === 'pilotRemove' ? <ActionForm path={`/pilotos/${modal.item.id}/desasignar`} version={modal.item.version} explanation="Se cerrará la asignación y se desactivará la cuenta del piloto, revocando su acceso. Esta operación no genera una liquidación." saved={done} cancel={close} /> : null}
      {modal.type === 'userActive' ? <UserActivation user={modal.item} done={done} cancel={close} /> : null}
    </Dialog> : null}
  </>;
}
