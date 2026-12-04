import { useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { Dialog } from '../workspace/Dialog';
import { QuotaCalendar } from './QuotaCalendar';
import type { QuotaCalendarResponse } from './financialTypes';
import { catalogMoney } from './catalogSupport';
import { PaymentForm } from './operaciones/PaymentForm';
import { ExemptionForm } from './operaciones/QuotaCorrections';
import { QuotaDetail } from './operaciones/QuotaDetail';
import { FinancialFeedback, LinePicker, MoneySummary, queryUrl, useFinancialResult } from './operaciones/shared';
import './financial.css';

export function QuotasPage() {
  const { user } = useAuth();
  const [params, setParams] = useSearchParams();
  const lineId = params.get('lineaId') ?? '';
  const month = params.get('mes') ?? '';
  const [selected, setSelected] = useState(params.get('fecha') ?? '');
  const [notice, setNotice] = useState('');
  const [dialog, setDialog] = useState<{ type: 'payment'; pilotId?: string } | { type: 'exempt' } | null>(null);
  const result = useFinancialResult<QuotaCalendarResponse>(lineId ? queryUrl('/cuotas/calendario', { lineaId: lineId, mes: month }) : null);
  const calendar = result.data;
  const day = calendar?.dias.find(value => value.fecha === selected);
  const canWrite = user?.rol === 'ADMIN' || user?.rol === 'PROPIETARIO';
  const change = (name: string, value: string) => {
    const next = new URLSearchParams(params); if (value) next.set(name, value); else next.delete(name);
    next.delete('fecha'); setParams(next); setSelected(''); setDialog(null); setNotice('');
  };
  return <><div className="tt-page-heading"><div><h1>Calendario de cuotas</h1><p>Cuotas, pagos y motivos por línea.</p></div>
    <Link className="p1-link-button" to={lineId ? `/cuotas/pagos?lineaId=${lineId}` : '/cuotas/pagos'}>Historial de pagos</Link></div>
    <section className="financial-filters" aria-label="Filtros de cuotas"><LinePicker value={lineId} onChange={value => change('lineaId', value)} />
      <label className="financial-native-field">Mes de cuotas<input type="month" value={month || calendar?.mes || ''} onChange={event => change('mes', event.target.value)} /></label></section>
    {!lineId ? <p>Selecciona una línea para consultar su calendario.</p> : null}
    <FinancialFeedback loading={result.loading} error={result.error} retry={result.reload} />
    {notice ? <p role="status" className="financial-success">{notice}</p> : null}
    {calendar ? <><Card title={`Línea ${calendar.numero}`}><MoneySummary value={calendar.resumen} />
      {canWrite ? <div className="p1-actions"><Button onClick={() => setDialog({ type: 'payment' })}>Registrar pago</Button>
        <Button variant="secondary" onClick={() => setDialog({ type: 'exempt' })}>Exonerar cuotas</Button></div> : null}
      <QuotaCalendar month={calendar.mes} days={calendar.dias} onSelect={setSelected} {...(selected ? { selectedDate: selected } : {})} />
    </Card>
      {day?.cuotaId ? <QuotaDetail key={day.cuotaId} id={day.cuotaId} canWrite={canWrite}
        onPay={pilotId => setDialog({ type: 'payment', pilotId })} changed={result.reload} />
        : selected ? <p role="status">No hay cuota registrada para este día.</p> : null}
      {canWrite && dialog ? <Dialog title={dialog.type === 'payment' ? 'Registrar pago' : 'Exonerar cuotas'} close={() => setDialog(null)}>
        {dialog.type === 'payment' ? <PaymentForm lineId={calendar.lineaId} serverDate={calendar.fechaActual}
          {...(dialog.pilotId ? { initialPilotId: dialog.pilotId } : {})} cancel={() => setDialog(null)}
          done={payment => { setDialog(null); setNotice(`Pago de ${catalogMoney(payment.montoRecibido)} registrado.`); result.reload(); }} />
          : <ExemptionForm lineId={calendar.lineaId} serverDate={calendar.fechaActual} {...(selected ? { initialDate: selected } : {})}
            cancel={() => setDialog(null)} done={() => { setDialog(null); setNotice('Exoneración registrada.'); result.reload(); }} />}
      </Dialog> : null}
    </> : null}
  </>;
}
