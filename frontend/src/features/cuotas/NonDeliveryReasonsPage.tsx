import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Pencil, Plus, Power, Search } from 'lucide-react';
import { useAuth } from '../../auth/AuthContext';
import { http, errorMessage } from '../../api/http';
import { usePage } from '../../hooks/usePage';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { EmptyState } from '../../components/EmptyState';
import { FormField } from '../../components/FormField';
import { StatusBadge } from '../../components/StatusBadge';
import { Dialog } from '../workspace/Dialog';
import { ErrorNotice, Pagination } from '../workspace/Feedback';
import { useCatalogOperation, type NonDeliveryReason } from './catalogSupport';
import './catalogs.css';

const reasonSchema = z.object({ nombre: z.string().trim().min(1, 'Ingresa el nombre del motivo').max(120, 'Máximo 120 caracteres'),
  exonera: z.boolean(), cuentaDiaTrabajado: z.boolean() });
type ReasonValues = z.infer<typeof reasonSchema>;

function ReasonForm({ reason, done, cancel }: { reason?: NonDeliveryReason; done: () => void; cancel: () => void }) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<ReasonValues>({
    resolver: zodResolver(reasonSchema), defaultValues: { nombre: reason?.nombre ?? '', exonera: reason?.exonera ?? false,
      cuentaDiaTrabajado: reason?.cuentaDiaTrabajado ?? false },
  });
  const submit = handleSubmit(async values => {
    const payload = { ...values, ...(reason ? { version: reason.version } : {}) };
    setError('');
    try {
      const config = operation(payload);
      if (reason) await http.put(`/motivos-no-entrega/${reason.id}`, payload, config);
      else await http.post('/motivos-no-entrega', payload, config);
      done();
    } catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <FormField label="Nombre del motivo" required maxLength={120} {...register('nombre')}
      {...(errors.nombre?.message ? { error: errors.nombre.message } : {})} />
    <label className="quota-catalog__check"><input type="checkbox" {...register('exonera')} />Exonera cuota</label>
    <label className="quota-catalog__check"><input type="checkbox" {...register('cuentaDiaTrabajado')} />Cuenta como día trabajado</label>
    <p className="tt-muted">Estas opciones se usarán al registrar el motivo. Editarlas conserva los datos históricos ya registrados.</p>
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting} loadingLabel="Guardando…">Guardar motivo</Button>
      <Button variant="secondary" onClick={cancel} disabled={isSubmitting}>Cancelar</Button></div>
  </form>;
}

function ActivationForm({ reason, done, cancel }: { reason: NonDeliveryReason; done: () => void; cancel: () => void }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  async function confirm() {
    const payload = { activo: !reason.activo, version: reason.version };
    setBusy(true); setError('');
    try { await http.patch(`/motivos-no-entrega/${reason.id}/activo`, payload, operation(payload)); done(); }
    catch (failure) { setError(errorMessage(failure)); }
    finally { setBusy(false); }
  }
  return <div className="tt-stack"><p>{reason.activo
    ? 'El motivo dejará de estar disponible para nuevos registros. Su historial se conservará.'
    : 'El motivo volverá a estar disponible para nuevos registros.'}</p><p><strong>{reason.nombre}</strong></p>
    <ErrorNotice message={error} /><div className="p1-actions"><Button loading={busy} onClick={() => void confirm()}>
      {reason.activo ? 'Confirmar desactivación' : 'Confirmar activación'}</Button>
      <Button variant="secondary" onClick={cancel} disabled={busy}>Cancelar</Button></div>
  </div>;
}

type ReasonDialog = { type: 'create' } | { type: 'edit' | 'activate'; reason: NonDeliveryReason };

function ReasonsCatalog({ canWrite }: { canWrite: boolean }) {
  const [search, setSearch] = useState('');
  const [query, setQuery] = useState('');
  const [page, setPage] = useState(0);
  const [active, setActive] = useState('');
  const [dialog, setDialog] = useState<ReasonDialog | null>(null);
  const extra = active ? new URLSearchParams({ activo: active }).toString() : '';
  const { data, loading, error, reload } = usePage<NonDeliveryReason>('/motivos-no-entrega', query, page, extra);
  const close = () => setDialog(null);
  const done = () => { close(); reload(); };
  return <><div className="tt-page-heading"><div><h1>Motivos de cuota</h1><p>Configura cómo se registra un día sin entrega de cuota.</p></div>
    {canWrite ? <Button icon={Plus} onClick={() => setDialog({ type: 'create' })}>Crear motivo</Button> : null}</div>
    <section className="p1-toolbar" aria-label="Filtros de motivos de cuota"><form className="p1-search" onSubmit={event => {
      event.preventDefault(); setQuery(search.trim()); setPage(0);
    }}><label className="p1-visually-hidden" htmlFor="buscar-motivos-cuota">Buscar motivos</label>
      <input id="buscar-motivos-cuota" type="search" maxLength={100} value={search} onChange={event => setSearch(event.target.value)} placeholder="Buscar motivos" />
      <Button type="submit" icon={Search}>Buscar</Button></form>
      <label className="p1-filter">Estado del motivo<select value={active} onChange={event => { setActive(event.target.value); setPage(0); }}>
        <option value="">Todos</option><option value="true">Activos</option><option value="false">Inactivos</option></select></label>
    </section>
    <ErrorNotice message={error} retry={reload} />{loading ? <p role="status">Cargando motivos…</p> : null}
    {!loading && data?.items.length === 0 ? <EmptyState title="No hay motivos de cuota"
      description={query || active ? 'Cambia los filtros para consultar otros resultados.' : 'Aquí aparecerán los motivos registrados por el administrador.'} /> : null}
    {!loading && data ? <><div className="quota-catalog__reasons">{data.items.map(reason => <Card key={reason.id} title={reason.nombre}>
      <StatusBadge tone={reason.activo ? 'success' : 'neutral'}>{reason.activo ? 'Activo' : 'Inactivo'}</StatusBadge>
      <dl className="p1-details"><dt>Exonera cuota</dt><dd>{reason.exonera ? 'Sí' : 'No'}</dd>
        <dt>Cuenta como día trabajado</dt><dd>{reason.cuentaDiaTrabajado ? 'Sí' : 'No'}</dd></dl>
      {canWrite ? <div className="p1-actions"><Button icon={Pencil} variant="secondary" aria-label={`Editar ${reason.nombre}`} onClick={() => setDialog({ type: 'edit', reason })}>Editar</Button>
        <Button icon={Power} variant="secondary" aria-label={`${reason.activo ? 'Desactivar' : 'Activar'} ${reason.nombre}`}
          onClick={() => setDialog({ type: 'activate', reason })}>{reason.activo ? 'Desactivar' : 'Activar'}</Button></div> : null}
    </Card>)}</div><Pagination page={page} totalPages={data.totalPages} total={data.totalElements} loading={loading} change={setPage} /></> : null}
    {canWrite && dialog ? <Dialog close={close} title={dialog.type === 'create' ? 'Crear motivo' : dialog.type === 'edit' ? 'Editar motivo'
      : dialog.reason.activo ? 'Desactivar motivo' : 'Activar motivo'}>
      {dialog.type === 'activate' ? <ActivationForm reason={dialog.reason} done={done} cancel={close} />
        : <ReasonForm {...(dialog.type === 'edit' ? { reason: dialog.reason } : {})} done={done} cancel={close} />}
    </Dialog> : null}
  </>;
}

export function NonDeliveryReasonsPage() {
  const { user } = useAuth();
  if (!user || user.rol === 'PILOTO') return <ErrorNotice message="No tienes permiso para consultar este catálogo." />;
  return <ReasonsCatalog canWrite={user.rol === 'ADMIN'} />;
}
