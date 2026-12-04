import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { http, errorMessage } from '../../../api/http';
import { Button } from '../../../components/Button';
import { FormField } from '../../../components/FormField';
import { ErrorNotice } from '../../workspace/Feedback';
import { catalogMoney, quotaAmount, useCatalogOperation, type NonDeliveryReason } from '../catalogSupport';
import type { Quota } from '../financialTypes';
import { amountAtMost, FinancialSelect, observation } from './shared';

export function QuotaCorrectionForm({ quota, action, done, cancel }: {
  quota: Quota; action: 'adjust' | 'annotate'; done: () => void; cancel: () => void;
}) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const adjusting = action === 'adjust';
  const schema = z.object({ motivoId: z.string().uuid('Selecciona un motivo'), observacion: observation,
    montoExigible: adjusting ? quotaAmount.refine(value => amountAtMost(value, quota.montoEsperado), 'No puede superar el importe original') : z.string(),
  });
  type Values = z.infer<typeof schema>;
  const { register, control, handleSubmit, formState: { errors, isSubmitting } } = useForm<Values>({
    resolver: zodResolver(schema), defaultValues: { motivoId: '', observacion: '', montoExigible: '' },
  });
  const submit = handleSubmit(async values => {
    const payload = { motivoId: values.motivoId, observacion: values.observacion, version: quota.version,
      ...(adjusting ? { montoExigible: values.montoExigible } : {}) };
    setError('');
    try {
      if (adjusting) await http.post(`/cuotas/${quota.id}/ajustar-monto`, payload, operation(payload));
      else await http.patch(`/cuotas/${quota.id}`, payload, operation(payload));
      done();
    } catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <p>{adjusting ? `Original: ${catalogMoney(quota.montoEsperado)}. Indica cuánto debe entregar el piloto por el tiempo trabajado. El importe original se conservará.`
      : 'Registra el motivo sin cambiar los importes, la fecha ni el responsable de la cuota.'}</p>
    {adjusting ? <><p>Un exigible de cero exonera la cuota. Si tiene pagos vigentes, primero debes revertirlos explícitamente.</p>
      <FormField label="Nuevo monto exigible (GTQ)" required inputMode="decimal" {...register('montoExigible')}
        {...(errors.montoExigible?.message ? { error: errors.montoExigible.message } : {})} /></> : null}
    <Controller name="motivoId" control={control} render={({ field, fieldState }) =>
      <FinancialSelect<NonDeliveryReason> label={adjusting ? 'Motivo de exoneración' : 'Motivo de no entrega'} path="/motivos-no-entrega"
        params={{ activo: 'true', exonera: String(adjusting) }} labelOf={reason => reason.nombre} value={field.value} onChange={field.onChange}
        onBlur={field.onBlur} inputRef={field.ref} {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} />
    <FormField label="Observación" maxLength={2000} {...register('observacion')} {...(errors.observacion?.message ? { error: errors.observacion.message } : {})} />
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting}>
      {adjusting ? 'Confirmar ajuste' : 'Guardar motivo de no entrega'}</Button><Button variant="secondary" disabled={isSubmitting} onClick={cancel}>Cancelar</Button></div>
  </form>;
}

export function ExemptionForm({ lineId, serverDate, initialDate, done, cancel }: {
  lineId: string; serverDate: string; initialDate?: string; done: () => void; cancel: () => void;
}) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const schema = z.object({ desde: z.iso.date('Selecciona una fecha válida'), hasta: z.iso.date('Selecciona una fecha válida'),
    motivoId: z.string().uuid('Selecciona un motivo'), observacion: observation,
  }).superRefine((value, context) => {
    if (value.hasta > serverDate) context.addIssue({ code: 'custom', path: ['hasta'], message: 'No puedes exonerar fechas futuras' });
    if (value.hasta < value.desde) context.addIssue({ code: 'custom', path: ['hasta'], message: 'La fecha final no puede ser anterior al inicio' });
    if (Date.parse(`${value.hasta}T12:00:00Z`) - Date.parse(`${value.desde}T12:00:00Z`) > 365 * 86400000) {
      context.addIssue({ code: 'custom', path: ['hasta'], message: 'El rango no puede superar 366 días' });
    }
  });
  type Values = z.infer<typeof schema>;
  const { register, control, handleSubmit, formState: { errors, isSubmitting } } = useForm<Values>({
    resolver: zodResolver(schema), defaultValues: { desde: initialDate ?? serverDate, hasta: initialDate ?? serverDate, motivoId: '', observacion: '' },
  });
  const submit = handleSubmit(async values => {
    const payload = { lineaId: lineId, ...values }; setError('');
    try { await http.post('/cuotas/exonerar', payload, operation(payload)); done(); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <p>Se exonerarán únicamente cuotas existentes del rango inclusivo. No se crearán cuotas para días sin obligación.</p>
    <p>Si alguna cuota tiene pagos vigentes, debes revertir esos pagos completos antes de exonerar. El lote se confirma completo o no modifica ninguna cuota.</p>
    <div className="financial-form-grid"><FormField label="Desde" required type="date" max={serverDate} {...register('desde')}
      {...(errors.desde?.message ? { error: errors.desde.message } : {})} />
      <FormField label="Hasta" required type="date" max={serverDate} {...register('hasta')} {...(errors.hasta?.message ? { error: errors.hasta.message } : {})} /></div>
    <Controller name="motivoId" control={control} render={({ field, fieldState }) =>
      <FinancialSelect<NonDeliveryReason> label="Motivo de exoneración" path="/motivos-no-entrega" params={{ activo: 'true', exonera: 'true' }}
        labelOf={reason => reason.nombre} value={field.value} onChange={field.onChange} onBlur={field.onBlur} inputRef={field.ref}
        {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} />
    <FormField label="Observación" maxLength={2000} {...register('observacion')} {...(errors.observacion?.message ? { error: errors.observacion.message } : {})} />
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting}>Confirmar exoneración</Button>
      <Button variant="secondary" disabled={isSubmitting} onClick={cancel}>Cancelar</Button></div>
  </form>;
}
