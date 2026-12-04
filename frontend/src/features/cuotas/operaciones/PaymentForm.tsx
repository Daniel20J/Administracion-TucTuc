import { useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { http, errorMessage } from '../../../api/http';
import { Button } from '../../../components/Button';
import { FormField } from '../../../components/FormField';
import { ErrorNotice } from '../../workspace/Feedback';
import { catalogDate, catalogMoney, useCatalogOperation } from '../catalogSupport';
import type { Payment, PaymentInput, PaymentPreview, Responsible } from '../financialTypes';
import { FinancialSelect, observation, PendingSelector, positiveAmount } from './shared';

function paymentSchema(today: string) {
  return z.object({ pilotoId: z.string().uuid('Selecciona un piloto responsable'),
    fechaPago: z.iso.date('Selecciona una fecha válida').refine(value => value <= today, 'La fecha de pago no puede ser futura'),
    monto: positiveAmount, metodo: z.string().pipe(z.enum(['EFECTIVO', 'TRANSFERENCIA'], 'Selecciona el método de pago')),
    modoAplicacion: z.enum(['ANTIGUEDAD', 'SELECCION']), cuotasSeleccionadas: z.array(z.string().uuid()).max(1000), observacion: observation,
  }).refine(value => value.modoAplicacion !== 'SELECCION' || value.cuotasSeleccionadas.length > 0,
    { path: ['cuotasSeleccionadas'], message: 'Selecciona al menos una cuota de este piloto' });
}
type Inputs = z.input<ReturnType<typeof paymentSchema>>;
type Values = z.output<ReturnType<typeof paymentSchema>>;

export function PaymentForm({ lineId, serverDate, initialPilotId = '', done, cancel }: {
  lineId: string; serverDate: string; initialPilotId?: string; done: (payment: Payment) => void; cancel: () => void;
}) {
  const [error, setError] = useState('');
  const [preview, setPreview] = useState<{ fingerprint: string; value: PaymentPreview } | null>(null);
  const inputRevision = useRef(0);
  const operation = useCatalogOperation();
  const form = useForm<Inputs, unknown, Values>({ resolver: zodResolver(paymentSchema(serverDate)), defaultValues: {
    pilotoId: initialPilotId, fechaPago: serverDate, monto: '', metodo: '', modoAplicacion: 'ANTIGUEDAD', cuotasSeleccionadas: [], observacion: '',
  } });
  const { register, control, handleSubmit, watch, setValue, formState: { errors, isSubmitting } } = form;
  const candidate = (value: Inputs) => ({ lineaId: lineId, pilotoId: value.pilotoId, fechaPago: value.fechaPago,
    monto: value.monto, metodo: value.metodo, modoAplicacion: value.modoAplicacion,
    cuotasSeleccionadas: value.modoAplicacion === 'SELECCION' ? value.cuotasSeleccionadas : [], observacion: value.observacion.trim() });
  const payload = (value: Values): PaymentInput => ({ ...candidate(value), metodo: value.metodo });
  const current = watch();
  const fingerprint = JSON.stringify(candidate(current));
  const currentPreview = preview && preview.fingerprint === fingerprint ? preview.value : null;
  const simulate = async (values: Values) => {
    const revision = inputRevision.current;
    const request = payload(values); setError(''); setPreview(null);
    try { const response = await http.post<PaymentPreview>('/cuotas/pagos/simular', request);
      if (inputRevision.current === revision) setPreview({ fingerprint: JSON.stringify(request), value: response.data }); }
    catch (failure) { setError(errorMessage(failure)); }
  };
  const confirm = handleSubmit(async values => {
    const request = payload(values);
    if (!preview || preview.fingerprint !== JSON.stringify(request)) { setError('Revisa una nueva simulación antes de confirmar el pago.'); return; }
    setError('');
    try { const response = await http.post<Payment>('/cuotas/pagos', request, operation(request)); done(response.data); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void confirm(event)}
    onChange={() => { inputRevision.current += 1; setPreview(null); }}>
    <Controller control={control} name="pilotoId" render={({ field, fieldState }) =>
      <FinancialSelect<Responsible> label="Piloto responsable" path="/cuotas/responsables" params={{ lineaId: lineId }} labelOf={item => item.nombre}
        value={field.value} onChange={value => { field.onChange(value); setValue('cuotasSeleccionadas', []); }} onBlur={field.onBlur} inputRef={field.ref}
        {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} />
    <div className="financial-form-grid"><FormField label="Fecha del pago" type="date" required max={serverDate} {...register('fechaPago')}
      {...(errors.fechaPago?.message ? { error: errors.fechaPago.message } : {})} />
      <FormField label="Monto recibido (GTQ)" required inputMode="decimal" {...register('monto')}
        {...(errors.monto?.message ? { error: errors.monto.message } : {})} /></div>
    <label className="financial-native-field">Método de pago (obligatorio)<select {...register('metodo')} aria-invalid={Boolean(errors.metodo)}>
      <option value="">Seleccionar…</option><option value="EFECTIVO">Efectivo</option><option value="TRANSFERENCIA">Transferencia</option></select>
      {errors.metodo?.message ? <span className="tt-field__error">{errors.metodo.message}</span> : null}</label>
    <label className="financial-native-field">Aplicación del pago<select {...register('modoAplicacion', { onChange: () => setValue('cuotasSeleccionadas', []) })}>
      <option value="ANTIGUEDAD">Por antigüedad</option><option value="SELECCION">Seleccionar cuotas</option></select></label>
    {current.modoAplicacion === 'SELECCION' ? <Controller control={control} name="cuotasSeleccionadas" render={({ field, fieldState }) =>
      <PendingSelector key={current.pilotoId} lineId={lineId} pilotId={current.pilotoId} value={field.value} onChange={field.onChange}
        {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} /> : null}
    <p className="tt-muted">Sólo se cubren cuotas del mismo piloto con fecha igual o anterior al pago. Un excedente queda como anticipo y requiere aplicación posterior explícita.</p>
    <FormField label="Observación" maxLength={2000} {...register('observacion')} {...(errors.observacion?.message ? { error: errors.observacion.message } : {})} />
    <ErrorNotice message={error} />
    {currentPreview ? <section className="financial-preview" aria-label="Vista previa del pago"><h3>Vista previa del pago</h3>
      <p>Esta simulación no registra dinero. Al confirmar se recalcularán los saldos disponibles.</p>
      <dl className="p1-details"><dt>Recibido</dt><dd>{catalogMoney(currentPreview.montoRecibido)}</dd><dt>Aplicado</dt><dd>{catalogMoney(currentPreview.montoAplicado)}</dd>
        <dt>Anticipo sin aplicar</dt><dd>{catalogMoney(currentPreview.montoSinAplicar)}</dd></dl>
      {currentPreview.aplicaciones.length ? <ul>{currentPreview.aplicaciones.map(item => <li key={item.cuotaId}>
        {catalogDate(item.fecha)}: {catalogMoney(item.monto)} · Saldo {catalogMoney(item.saldoRestante)}</li>)}</ul> : <p>El importe quedará como anticipo de este piloto y línea.</p>}
    </section> : null}
    <div className="p1-actions"><Button loading={isSubmitting} variant="secondary" onClick={() => void handleSubmit(simulate)()}>Simular pago</Button>
      <Button type="submit" disabled={!currentPreview} loading={isSubmitting} loadingLabel="Procesando…">Confirmar pago</Button>
      <Button variant="secondary" onClick={cancel} disabled={isSubmitting}>Cancelar</Button></div>
  </form>;
}
