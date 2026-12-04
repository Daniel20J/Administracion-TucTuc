import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { StatusBadge } from '../../components/StatusBadge';
import type { Page } from '../../types/domain';
import { dateLabel } from '../../utils/format';
import { Dialog } from '../workspace/Dialog';
import { Pagination } from '../workspace/Feedback';
import { catalogDate, catalogMoney } from './catalogSupport';
import type { Payment, QuotaCalendarResponse, Responsible } from './financialTypes';
import { PaymentForm } from './operaciones/PaymentForm';
import { AdvanceForm, ReversePaymentForm } from './operaciones/PaymentCorrections';
import { FinancialFeedback, FinancialSelect, isZero, LinePicker, queryUrl, useFinancialResult } from './operaciones/shared';
import './financial.css';

export function PaymentsPage() {
  const { user } = useAuth();
  const [params, setParams] = useSearchParams();
  const lineId = params.get('lineaId') ?? '';
  const pilotId = params.get('pilotoId') ?? '';
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ type: 'new' } | { type: 'advance' | 'reverse'; payment: Payment } | null>(null);
  const result = useFinancialResult<Page<Payment>>(queryUrl('/cuotas/pagos', { lineaId: lineId, pilotoId: pilotId, page, size: 20 }));
  const calendar = useFinancialResult<QuotaCalendarResponse>(lineId ? queryUrl('/cuotas/calendario', { lineaId: lineId }) : null);
  const canWrite = user?.rol === 'ADMIN' || user?.rol === 'PROPIETARIO';
  const change = (name: string, value: string) => {
    const next = new URLSearchParams(params); if (value) next.set(name, value); else next.delete(name);
    if (name === 'lineaId') next.delete('pilotoId'); setParams(next); setPage(0); setDialog(null);
  };
  const done = () => { setDialog(null); result.reload(); calendar.reload(); };
  return <><div className="tt-page-heading"><div><h1>Pagos y anticipos</h1><p>Dinero recibido, aplicaciones y correcciones explícitas.</p></div>
    {canWrite ? <Button disabled={!calendar.data} onClick={() => setDialog({ type: 'new' })}>Registrar pago</Button> : null}</div>
    <section className="financial-filters" aria-label="Filtros de pagos"><LinePicker value={lineId} onChange={value => change('lineaId', value)} />
      <FinancialSelect<Responsible> label="Piloto" required={false} path={lineId ? '/cuotas/responsables' : null} params={{ lineaId: lineId }}
        value={pilotId} onChange={value => change('pilotoId', value)} labelOf={item => item.nombre} /></section>
    <FinancialFeedback loading={result.loading} error={result.error} retry={result.reload} />
    <FinancialFeedback loading={calendar.loading} error={calendar.error} retry={calendar.reload} />
    {result.data?.totalElements === 0 ? <p>No hay pagos para estos filtros.</p> : null}
    <div className="financial-payment-list">{result.data?.items.map(payment => <Card key={payment.id} title={`Pago de ${catalogMoney(payment.montoRecibido)} · ${catalogDate(payment.fechaPago)}`}>
      <p>Línea {payment.numeroLinea} · {payment.pilotoNombre} · {payment.metodo}</p><StatusBadge tone={payment.estado === 'REVERTIDO' ? 'neutral' : 'success'}>{payment.estado}</StatusBadge>
      <dl className="financial-summary"><div><dt>Recibido</dt><dd>{catalogMoney(payment.montoRecibido)}</dd></div>
        <div><dt>Aplicado vigente</dt><dd>{catalogMoney(payment.montoAplicado)}</dd></div><div><dt>Anticipo disponible</dt><dd>{catalogMoney(payment.montoSinAplicar)}</dd></div></dl>
      {payment.reversion ? <p className="financial-reversed">Revertido: {payment.reversion.motivo} · {dateLabel(payment.reversion.fecha)}. Sus aplicaciones no cuentan en el saldo.</p> : null}
      <details><summary>Ver aplicaciones y observación</summary>{payment.observacion ? <p>{payment.observacion}</p> : null}
        {payment.aplicaciones.length ? <ul>{payment.aplicaciones.map(application => <li key={application.id}>
          {catalogDate(application.fecha)} · {catalogMoney(application.monto)} · {application.origen} · Registrado {dateLabel(application.aplicadoEn)}
          {payment.estado === 'REVERTIDO' ? ' · Aplicación revertida, sin efecto actual' : ''}</li>)}</ul> : <p>Sin aplicaciones registradas.</p>}</details>
      <div className="p1-actions financial-section"><Link className="p1-link-button" to={`/cuotas?lineaId=${payment.lineaId}`}>Ver calendario de línea</Link>
        {canWrite && payment.estado === 'CONFIRMADO' ? <>{!isZero(payment.montoSinAplicar) ? <Button variant="secondary" onClick={() => setDialog({ type: 'advance', payment })}>Aplicar anticipo</Button> : null}
          <Button variant="secondary" onClick={() => setDialog({ type: 'reverse', payment })}>Revertir pago</Button></> : null}</div>
    </Card>)}</div>
    {result.data ? <Pagination page={page} totalPages={result.data.totalPages} total={result.data.totalElements} loading={result.loading} change={setPage} /> : null}
    {canWrite && dialog ? <Dialog title={dialog.type === 'new' ? 'Registrar pago' : dialog.type === 'advance' ? 'Aplicar anticipo' : 'Revertir pago'} close={() => setDialog(null)}>
      {dialog.type === 'new' && calendar.data ? <PaymentForm lineId={calendar.data.lineaId} serverDate={calendar.data.fechaActual}
        {...(pilotId ? { initialPilotId: pilotId } : {})} done={done} cancel={() => setDialog(null)} />
        : dialog.type === 'advance' ? <AdvanceForm payment={dialog.payment} done={done} cancel={() => setDialog(null)} />
          : dialog.type === 'reverse' ? <ReversePaymentForm payment={dialog.payment} done={done} cancel={() => setDialog(null)} /> : null}
    </Dialog> : null}
  </>;
}
