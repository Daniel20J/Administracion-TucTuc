import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { http, errorMessage } from '../../../api/http';
import { Button } from '../../../components/Button';
import { FormField } from '../../../components/FormField';
import { ErrorNotice } from '../../workspace/Feedback';
import { catalogMoney, useCatalogOperation } from '../catalogSupport';
import type { Payment } from '../financialTypes';
import { amountAtMost, observation, PendingSelector, positiveAmount } from './shared';

export function AdvanceForm({ payment, done, cancel }: { payment: Payment; done: () => void; cancel: () => void }) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const schema = z.object({ monto: positiveAmount.refine(value => amountAtMost(value, payment.montoSinAplicar), 'El monto supera el anticipo disponible'),
    modoAplicacion: z.enum(['ANTIGUEDAD', 'SELECCION']), cuotasSeleccionadas: z.array(z.string().uuid()).max(1000), observacion: observation,
  }).refine(value => value.modoAplicacion !== 'SELECCION' || value.cuotasSeleccionadas.length > 0,
    { path: ['cuotasSeleccionadas'], message: 'Selecciona al menos una cuota' });
  type Values = z.infer<typeof schema>;
  const { register, control, handleSubmit, watch, setValue, formState: { errors, isSubmitting } } = useForm<Values>({
    resolver: zodResolver(schema), defaultValues: { monto: '', modoAplicacion: 'ANTIGUEDAD', cuotasSeleccionadas: [], observacion: '' },
  });
  const submit = handleSubmit(async values => {
    const payload = { ...values, cuotasSeleccionadas: values.modoAplicacion === 'SELECCION' ? values.cuotasSeleccionadas : [], version: payment.version };
    setError('');
    try { await http.post(`/cuotas/pagos/${payment.id}/aplicar-anticipo`, payload, operation(payload)); done(); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <p>Anticipo disponible: <strong>{catalogMoney(payment.montoSinAplicar)}</strong>. Se aplicará únicamente a deuda de {payment.pilotoNombre} en la línea {payment.numeroLinea}.</p>
    <p>No registra un nuevo ingreso de efectivo. El servidor exige que todo el importe solicitado pueda aplicarse a deuda existente.</p>
    <FormField label="Monto de anticipo a aplicar (GTQ)" required inputMode="decimal" {...register('monto')}
      {...(errors.monto?.message ? { error: errors.monto.message } : {})} />
    <label className="financial-native-field">Aplicación del anticipo<select {...register('modoAplicacion', { onChange: () => setValue('cuotasSeleccionadas', []) })}>
      <option value="ANTIGUEDAD">Por antigüedad</option><option value="SELECCION">Seleccionar cuotas</option></select></label>
    {watch('modoAplicacion') === 'SELECCION' ? <Controller control={control} name="cuotasSeleccionadas" render={({ field, fieldState }) =>
      <PendingSelector lineId={payment.lineaId} pilotId={payment.pilotoId} value={field.value} onChange={field.onChange}
        {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} /> : null}
    <FormField label="Observación" maxLength={2000} {...register('observacion')} {...(errors.observacion?.message ? { error: errors.observacion.message } : {})} />
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting}>Confirmar aplicación de anticipo</Button>
      <Button variant="secondary" disabled={isSubmitting} onClick={cancel}>Cancelar</Button></div>
  </form>;
}

const reversalSchema = z.object({ motivo: z.string().trim().min(1, 'Indica el motivo de la reversión').max(1000),
  confirmado: z.boolean().refine(value => value, 'Confirma que deseas revertir el pago completo') });

export function ReversePaymentForm({ payment, done, cancel }: { payment: Payment; done: () => void; cancel: () => void }) {
  const [error, setError] = useState('');
  const operation = useCatalogOperation();
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.infer<typeof reversalSchema>>({
    resolver: zodResolver(reversalSchema), defaultValues: { motivo: '', confirmado: false },
  });
  const submit = handleSubmit(async values => {
    const payload = { motivo: values.motivo, version: payment.version };
    setError('');
    try { await http.post(`/cuotas/pagos/${payment.id}/revertir`, payload, operation(payload)); done(); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
    <p>Se revertirá el pago completo de <strong>{catalogMoney(payment.montoRecibido)}</strong> de {payment.pilotoNombre}, línea {payment.numeroLinea}, incluyendo aplicaciones de anticipo.</p>
    <p>Se conservará el historial y se reabrirá la deuda correspondiente. Esto no registra un reembolso. Registra de nuevo el dinero realmente conservado cuando corresponda.</p>
    <FormField label="Motivo de reversión" required maxLength={1000} {...register('motivo')} {...(errors.motivo?.message ? { error: errors.motivo.message } : {})} />
    <label className="financial-check"><input type="checkbox" {...register('confirmado')} />Confirmo la reversión completa del pago</label>
    {errors.confirmado?.message ? <p className="tt-field__error" role="alert">{errors.confirmado.message}</p> : null}
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" variant="danger" loading={isSubmitting}>Revertir pago completo</Button>
      <Button variant="secondary" disabled={isSubmitting} onClick={cancel}>Cancelar</Button></div>
  </form>;
}
