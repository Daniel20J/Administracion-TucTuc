import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { History, Truck, Unlink, Flag } from 'lucide-react';
import { http, errorMessage } from '../../api/http';
import { useAuth } from '../../auth/AuthContext';
import { Card } from '../../components/Card';
import { Button } from '../../components/Button';
import { StatusBadge } from '../../components/StatusBadge';
import { EmptyState } from '../../components/EmptyState';
import type { AssignmentHistory, Line, LineHistory } from '../../types/domain';
import { stateLabel, dateLabel } from '../../utils/format';
import { ErrorNotice } from '../workspace/Feedback';
import { Dialog } from '../workspace/Dialog';
import { ActionForm } from '../workspace/ActionForm';

type Operation = 'vehicle' | 'removeVehicle' | 'VARADO' | 'SIN_PERMISO' | 'clear';

function AssignmentTimeline({ title, rows }: { title: string; rows: AssignmentHistory[] }) {
  return <section><h3>{title}</h3>{rows.length ? <ol className="p1-timeline">{rows.map(row => <li key={row.id}>
    <strong>{row.referencia}</strong><p>{dateLabel(row.desde)} — {dateLabel(row.hasta)}</p><p>{row.motivo}</p>
  </li>)}</ol> : <p className="tt-muted">No se han registrado asignaciones.</p>}</section>;
}

export function LineDetailPage() {
  const { id } = useParams();
  const { user } = useAuth();
  const [line, setLine] = useState<Line | null>(null);
  const [history, setHistory] = useState<LineHistory | null>(null);
  const [error, setError] = useState('');
  const [historyError, setHistoryError] = useState('');
  const [revision, setRevision] = useState(0);
  const [loading, setLoading] = useState(true);
  const [operation, setOperation] = useState<Operation | null>(null);
  const admin = user?.rol === 'ADMIN';
  const canHistory = user?.rol === 'ADMIN' || user?.rol === 'PROPIETARIO';
  const reload = () => setRevision(value => value + 1);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true); setError(''); setHistoryError(''); setLine(null); setHistory(null);
    void http.get<Line>(`/lineas/${id}`, { signal: controller.signal }).then(({ data }) => {
      if (!controller.signal.aborted) setLine(data);
    }).catch((failure: unknown) => { if (!controller.signal.aborted) setError(errorMessage(failure)); })
      .finally(() => { if (!controller.signal.aborted) setLoading(false); });
    if (canHistory) void http.get<LineHistory>(`/lineas/${id}/historial`, { signal: controller.signal }).then(({ data }) => {
      if (!controller.signal.aborted) setHistory(data);
    }).catch((failure: unknown) => { if (!controller.signal.aborted) setHistoryError(errorMessage(failure)); });
    return () => controller.abort();
  }, [id, revision, canHistory, user?.id]);
  const close = () => setOperation(null);
  const done = () => { close(); reload(); };
  return <><Link className="p1-back" to="/lineas">Volver a líneas</Link><div className="tt-page-heading"><div><h1>{line ? `Línea ${line.numero}` : 'Detalle de línea'}</h1><p>Asignaciones vigentes e historial de la línea.</p></div>
    {line ? <StatusBadge tone={line.estadoOperativo === 'OPERANDO' ? 'success' : 'neutral'}>{stateLabel(line.estadoOperativo)}</StatusBadge> : null}</div>
    <ErrorNotice message={error} retry={reload} />{loading ? <p role="status">Cargando línea…</p> : null}
    {line ? <><div className="tt-grid"><Card title="Vehículo asignado" icon={Truck}>
      {line.tucTuc ? <dl className="p1-details"><dt>Placa</dt><dd>{line.tucTuc.placa}</dd><dt>Vehículo</dt><dd>{line.tucTuc.marca} {line.tucTuc.modelo}</dd><dt>Disponibilidad</dt><dd>{line.tucTuc.activo ? 'Activo' : 'Inactivo'}</dd></dl> : <EmptyState title="Sin vehículo" description="Esta línea todavía no tiene un tuc tuc asignado." />}
      {admin ? <div className="p1-actions"><Button icon={Truck} variant="secondary" onClick={() => setOperation('vehicle')}>{line.tucTuc ? 'Reasignar vehículo' : 'Asignar vehículo'}</Button>
        {line.tucTuc ? <Button icon={Unlink} variant="secondary" onClick={() => setOperation('removeVehicle')}>Desasignar vehículo</Button> : null}</div> : null}
    </Card><Card title="Piloto asignado">
      {line.piloto ? <p className="p1-prominent">{line.piloto.nombre}</p> : <EmptyState title="Sin piloto" description="No hay un piloto asignado a esta línea." />}
      {admin ? <p><Link to="/pilotos">Gestionar asignaciones de pilotos</Link></p> : null}
      {line.observacion ? <p>{line.observacion}</p> : null}
    </Card></div>
    <Card title="Estado operativo" icon={Flag} className="p1-section"><div className="p1-actions">{line.causasEstado.length ? line.causasEstado.map(cause => <StatusBadge key={cause}>{stateLabel(cause)}</StatusBadge>) : <StatusBadge tone="success">Operando</StatusBadge>}</div>
      {admin ? <div className="p1-actions p1-section"><Button variant="secondary" onClick={() => setOperation('VARADO')}>Marcar varado</Button><Button variant="secondary" onClick={() => setOperation('SIN_PERMISO')}>Marcar sin permiso</Button><Button variant="secondary" onClick={() => setOperation('clear')}>Quitar causa manual</Button></div> : null}
    </Card>
    <div className="p1-actions p1-section"><Link className="p1-link-button" to={`/cuotas?lineaId=${line.id}`}>Ver cuotas</Link>
      <Link className="p1-link-button" to={`/lineas/${line.id}/esquemas`}>Ver esquemas de cuota</Link></div>
    {canHistory ? <Card title="Historial de la línea" icon={History} className="p1-section"><ErrorNotice message={historyError} retry={reload} />
      {!history && !historyError ? <p role="status">Cargando historial…</p> : null}
      {history ? <div className="p1-history"><AssignmentTimeline title="Vehículos" rows={history.asignacionesVehiculo} /><AssignmentTimeline title="Pilotos" rows={history.asignacionesPiloto} />
        <section><h3>Estados</h3>{history.estados.length ? <ol className="p1-timeline">{history.estados.map(row => <li key={row.id}><strong>{stateLabel(row.estado)}</strong><p>{dateLabel(row.desde)} — {dateLabel(row.hasta)}</p><p>{row.motivo}</p></li>)}</ol> : <p className="tt-muted">No hay cambios de estado registrados.</p>}</section>
      </div> : null}
    </Card> : null}
    {operation ? <Dialog title={operation === 'vehicle' ? 'Asignar vehículo' : operation === 'removeVehicle' ? 'Desasignar vehículo' : 'Cambiar causa manual'} close={close}>
      {operation === 'vehicle' ? <ActionForm path={`/lineas/${line.id}/asignar-tuc-tuc`} version={line.version}
        choice={{ label: 'Vehículo del propietario', path: '/tuc-tucs', field: 'tucTucId', params: `propietarioId=${line.propietarioId}` }}
        explanation="Se conservarán el piloto y el historial. La nueva asignación generará los dos trámites municipales pendientes." saved={done} cancel={close} />
        : operation === 'removeVehicle' ? <ActionForm path={`/lineas/${line.id}/desasignar-tuc-tuc`} version={line.version} explanation="Se conservarán el piloto y el historial de vehículos. La línea quedará sin vehículo asignado." saved={done} cancel={close} />
        : <ActionForm path={`/lineas/${line.id}/estado`} method="patch" version={line.version} extra={{ causaManual: operation === 'clear' ? null : operation }}
          explanation={operation === 'clear' ? 'Se retirará la causa manual. El estado se recalculará según las asignaciones y la disponibilidad del vehículo.' : `Se registrará la causa ${stateLabel(operation).toLowerCase()}. Los estados derivados de asignaciones y activación se conservarán.`} saved={done} cancel={close} />}
    </Dialog> : null}</> : null}
  </>;
}
