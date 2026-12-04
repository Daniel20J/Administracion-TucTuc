import { useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { v7 as uuidv7 } from 'uuid';
import { http, errorMessage } from '../../api/http';
import { Button } from '../../components/Button';
import { FormField } from '../../components/FormField';
import { ErrorNotice } from './Feedback';
import { RemoteSelect } from './RemoteSelect';

interface Choice { label: string; path: string; field: string; params?: string }
interface ActionValues { motivo: string; selection: string }

export function ActionForm({ path, method = 'post', version, choice, extra = {}, explanation, saved, cancel }: {
  path: string; method?: 'post' | 'patch'; version: number; choice?: Choice; extra?: Record<string, unknown>;
  explanation: string; saved: () => void; cancel: () => void;
}) {
  const [error, setError] = useState('');
  const operationId = useRef(uuidv7());
  const previous = useRef('');
  const schema = z.object({
    motivo: z.string().trim().min(1, 'Indica el motivo de la operación').max(1000, 'El motivo no puede exceder 1000 caracteres'),
    selection: choice ? z.string().min(1, 'Selecciona un registro').uuid('Selecciona un registro válido') : z.string(),
  });
  const { register, control, handleSubmit, formState: { errors, isSubmitting } } = useForm<ActionValues>({
    defaultValues: { motivo: '', selection: '' }, resolver: zodResolver(schema),
  });
  const submit = handleSubmit(async values => {
    const payload: Record<string, unknown> = { ...extra, motivo: values.motivo.trim(), version };
    if (choice) payload[choice.field] = values.selection;
    const encoded = JSON.stringify(payload);
    if (previous.current && previous.current !== encoded) operationId.current = uuidv7();
    previous.current = encoded;
    setError('');
    try { await http.request({ url: path, method, data: payload, headers: { 'Idempotency-Key': operationId.current } }); saved(); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="tt-stack" onSubmit={event => void submit(event)} noValidate><p>{explanation}</p>
    {choice ? <Controller name="selection" control={control} render={({ field: selection, fieldState }) =>
      <RemoteSelect label={choice.label} path={choice.path} params={choice.params ?? ''} name={selection.name} inputRef={selection.ref}
        value={selection.value} onChange={selection.onChange} onBlur={selection.onBlur}
        {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} /> : null}
    <FormField label="Motivo" required maxLength={1000} {...register('motivo')} {...(errors.motivo?.message ? { error: errors.motivo.message } : {})} />
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting} loadingLabel="Confirmando…">Confirmar operación</Button><Button variant="secondary" onClick={cancel} disabled={isSubmitting}>Cancelar</Button></div>
  </form>;
}
