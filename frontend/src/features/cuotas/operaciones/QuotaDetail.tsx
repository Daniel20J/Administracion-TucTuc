import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Button } from '../../../components/Button';
import { Card } from '../../../components/Card';
import { StatusBadge } from '../../../components/StatusBadge';
import type { Page } from '../../../types/domain';
import { dateLabel } from '../../../utils/format';
import { Dialog } from '../../workspace/Dialog';
import { Pagination } from '../../workspace/Feedback';
import { catalogDate, catalogMoney } from '../catalogSupport';
import type { Quota, QuotaApplication } from '../financialTypes';
import { QuotaCorrectionForm } from './QuotaCorrections';
import { FinancialFeedback, isZero, MoneySummary, queryUrl, useFinancialResult } from './shared';

export function QuotaDetail({ id, canWrite, onPay, changed }: {
  id: string; canWrite: boolean; onPay: (pilotId: string) => void; changed: () => void;
}) {
  const [page, setPage] = useState(0);
  const [action, setAction] = useState<'adjust' | 'annotate' | null>(null);
  const result = useFinancialResult<Quota>(`/cuotas/${id}`);
  const applications = useFinancialResult<Page<QuotaApplication>>(queryUrl(`/cuotas/${id}/aplicaciones`, { page, size: 20 }));
  const quota = result.data;
  return <div className="financial-detail"><FinancialFeedback loading={result.loading} error={result.error} retry={result.reload} />
    {quota ? <Card title={`Cuota del ${quota.fecha}`}>
      <p><StatusBadge>{quota.estado}</StatusBadge> · {quota.pilotoNombre}</p>
      <MoneySummary value={{ ...quota, saldoPendiente: quota.saldo }} />
      <p>{quota.fechaCubierta ? `Cubierta el ${catalogDate(quota.fechaCubierta)}` : 'Sin fecha de cobertura'}</p>
      {quota.motivo ? <p>Motivo: {quota.motivo}</p> : null}
      {canWrite ? <><div className="p1-actions">
        <Button onClick={() => onPay(quota.pilotoId)}>Registrar pago para este piloto</Button>
        {quota.estado !== 'EXONERADA' ? <Button variant="secondary" disabled={!isZero(quota.montoPagado)} onClick={() => setAction('adjust')}>Ajustar monto exigible</Button> : null}
        {quota.estado === 'PENDIENTE' || quota.estado === 'PARCIAL' ? <Button variant="secondary" onClick={() => setAction('annotate')}>Registrar motivo de no entrega</Button> : null}
        <Link className="p1-link-button" to={`/cuotas/pagos?lineaId=${quota.lineaId}&pilotoId=${quota.pilotoId}`}>Ver pagos del piloto</Link>
      </div>{!isZero(quota.montoPagado) ? <p className="tt-muted">Para cambiar el exigible o exonerar, primero revierte los pagos aplicados desde el historial de pagos.</p> : null}</> : null}
      {canWrite && action ? <Dialog title={action === 'adjust' ? 'Ajustar cuota' : 'Motivo de no entrega'} close={() => setAction(null)}>
        <QuotaCorrectionForm quota={quota} action={action} done={() => { setAction(null); changed(); }} cancel={() => setAction(null)} />
      </Dialog> : null}
    </Card> : null}
    <Card title="Historial de aplicaciones"><FinancialFeedback loading={applications.loading} error={applications.error} retry={applications.reload} />
      {applications.data?.items.length === 0 ? <p>No hay aplicaciones registradas para esta cuota.</p> : null}
      {applications.data?.items.map(item => <article className="financial-application" key={item.id}>
        <p><strong>{catalogMoney(item.monto)}</strong> · {item.origen === 'ANTICIPO' ? 'Aplicación de anticipo' : 'Pago'} · {item.metodo}</p>
        <p>Aplicación: {catalogDate(item.fechaAplicacion)} · Pago: {catalogDate(item.fechaPago)}</p>
        <p className="tt-muted">Registrado: {dateLabel(item.aplicadoEn)}</p>
        {item.estadoPago === 'REVERTIDO' ? <p className="financial-reversed">Pago revertido: esta aplicación no cuenta en el saldo.</p> : <StatusBadge tone="success">Aplicación vigente</StatusBadge>}
      </article>)}
      {applications.data ? <Pagination page={page} totalPages={applications.data.totalPages} total={applications.data.totalElements}
        loading={applications.loading} change={setPage} /> : null}
    </Card>
  </div>;
}
