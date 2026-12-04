import { useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { v7 as uuidv7 } from 'uuid';
import { http, errorMessage } from '../../api/http';
import { newPasswordSchema } from '../../auth/password';
import { Button } from '../../components/Button';
import { FormField } from '../../components/FormField';
import type { Entity, Resource } from '../../types/domain';
import { ErrorNotice } from './Feedback';
import { RemoteSelect } from './RemoteSelect';

type Values = Record<string, string>;
const text = (max: number) => z.string().trim().min(1, 'Completa este campo').max(max, `Máximo ${max} caracteres`);
const optionalText = (max: number) => z.string().trim().max(max, `Máximo ${max} caracteres`);
const id = z.string().uuid('Selecciona una opción válida');

function schemaFor(kind: Resource, editing: boolean): z.ZodType<Values, Values> {
  switch (kind) {
    case 'usuarios': return editing
      ? z.object({ username: text(80).regex(/^[a-zA-Z0-9._-]{3,80}$/, 'Utiliza de 3 a 80 letras, números, punto, guion o guion bajo'), email: z.email('Ingresa un correo válido').max(254) })
      : z.object({ username: text(80).regex(/^[a-zA-Z0-9._-]{3,80}$/, 'Utiliza de 3 a 80 letras, números, punto, guion o guion bajo'), email: z.email('Ingresa un correo válido').max(254), password: newPasswordSchema, rol: z.enum(['ADMIN', 'PROPIETARIO', 'PILOTO'], 'Selecciona un rol') });
    case 'propietarios': {
      const shape = { nombre: text(160), telefono: optionalText(32) };
      return editing ? z.object(shape) : z.object({ ...shape, usuarioId: id });
    }
    case 'pilotos': {
      const shape = { nombre: text(160), telefono: optionalText(32), licencia: text(40),
        fechaIngreso: text(10).regex(/^\d{4}-\d{2}-\d{2}$/, 'Selecciona una fecha válida') };
      return editing ? z.object(shape) : z.object({ ...shape, usuarioId: id });
    }
    case 'lineas': {
      const shape = { numero: text(32), observacion: optionalText(2000) };
      return editing ? z.object(shape) : z.object({ ...shape, propietarioId: id });
    }
    case 'tuc-tucs': {
      const shape = { placa: text(16), marca: text(80), modelo: text(80),
        anio: z.string().regex(/^\d{4}$/, 'Ingresa un año de cuatro dígitos').refine(value => Number(value) >= 1886 && Number(value) <= 2100, 'El año debe estar entre 1886 y 2100'), color: text(40) };
      return editing ? z.object(shape) : z.object({ ...shape, propietarioId: id });
    }
  }
}

function defaults(item?: Entity): Values {
  const result: Values = { username: '', email: '', password: '', rol: '', usuarioId: '', nombre: '', telefono: '', licencia: '', fechaIngreso: '', numero: '', observacion: '', propietarioId: '', placa: '', marca: '', modelo: '', anio: '', color: '' };
  if (item) for (const [key, value] of Object.entries(item)) if (typeof value === 'string' || typeof value === 'number') result[key] = String(value);
  return result;
}

export function EntityForm({ kind, item, saved, cancel }: { kind: Resource; item?: Entity; saved: () => void; cancel: () => void }) {
  const editing = Boolean(item);
  const [error, setError] = useState('');
  const operationId = useRef(uuidv7());
  const previousPayload = useRef('');
  const { register, control, handleSubmit, formState: { errors, isSubmitting } } = useForm<Values>({
    defaultValues: defaults(item), resolver: zodResolver(schemaFor(kind, editing)),
  });
  const field = (name: string, label: string, props: { type?: string; required?: boolean; autoComplete?: string; maxLength?: number } = {}) => (
    <FormField key={name} label={label} {...props} {...register(name)} {...(errors[name]?.message ? { error: String(errors[name]?.message) } : {})} />
  );
  const lookup = (name: string, label: string, path: string, params = '') => <Controller key={name} name={name} control={control}
    render={({ field: selection, fieldState }) => <RemoteSelect label={label} path={path} params={params}
      name={selection.name} inputRef={selection.ref} value={selection.value ?? ''} onChange={selection.onChange} onBlur={selection.onBlur}
      {...(fieldState.error?.message ? { error: fieldState.error.message } : {})} />} />;
  const submit = handleSubmit(async values => {
    const payload: Record<string, unknown> = { ...values };
    if ('anio' in payload) payload.anio = Number(payload.anio);
    if (item) payload.version = item.version;
    const encoded = JSON.stringify(payload);
    if (previousPayload.current && previousPayload.current !== encoded) operationId.current = uuidv7();
    previousPayload.current = encoded;
    setError('');
    try {
      const config = kind === 'usuarios' ? {} : { headers: { 'Idempotency-Key': operationId.current } };
      if (item) await http.put(`/${kind}/${item.id}`, payload, config);
      else await http.post(`/${kind}`, payload, config);
      saved();
    } catch (failure) { setError(errorMessage(failure)); }
  });
  return <form className="p1-form" noValidate onSubmit={event => void submit(event)}>
    <div className="p1-form__fields">
      {kind === 'usuarios' ? <>
        {field('username', 'Nombre de usuario', { required: true, autoComplete: 'off', maxLength: 80 })}
        {field('email', 'Correo electrónico', { type: 'email', required: true, autoComplete: 'email', maxLength: 254 })}
        {!editing ? <>{field('password', 'Contraseña inicial', { type: 'password', required: true, autoComplete: 'new-password' })}
          <label className="p1-select-field">Rol (obligatorio)<select {...register('rol')} aria-invalid={Boolean(errors.rol)}><option value="">Seleccionar…</option><option value="ADMIN">Administrador</option><option value="PROPIETARIO">Propietario</option><option value="PILOTO">Piloto</option></select>
            {errors.rol?.message ? <span className="tt-field__error">{String(errors.rol.message)}</span> : null}</label><p className="tt-muted p1-span">La contraseña debe tener al menos 12 caracteres y hasta 72 bytes. Comunícala por un canal seguro.</p></> : <p className="tt-muted p1-span">El rol no se modifica desde este formulario.</p>}
      </> : null}
      {kind === 'propietarios' || kind === 'pilotos' ? <>
        {!editing ? lookup('usuarioId', kind === 'propietarios' ? 'Cuenta de propietario' : 'Cuenta de piloto', '/usuarios', `rol=${kind === 'propietarios' ? 'PROPIETARIO' : 'PILOTO'}&activo=true`) : null}
        {field('nombre', 'Nombre completo', { required: true, maxLength: 160 })}
        {field('telefono', 'Teléfono', { type: 'tel', maxLength: 32 })}
        {kind === 'pilotos' ? <>{field('licencia', 'Licencia', { required: true, maxLength: 40 })}{field('fechaIngreso', 'Fecha de ingreso', { type: 'date', required: true })}</> : null}
      </> : null}
      {kind === 'lineas' ? <>{field('numero', 'Número de línea', { required: true, maxLength: 32 })}{!editing ? lookup('propietarioId', 'Propietario', '/propietarios') : null}
        <label className="p1-select-field p1-span">Observación<textarea rows={3} maxLength={2000} {...register('observacion')} />{errors.observacion?.message ? <span className="tt-field__error">{String(errors.observacion.message)}</span> : null}</label></> : null}
      {kind === 'tuc-tucs' ? <>{field('placa', 'Placa', { required: true, maxLength: 16 })}{!editing ? lookup('propietarioId', 'Propietario', '/propietarios') : null}
        {field('marca', 'Marca', { required: true, maxLength: 80 })}{field('modelo', 'Modelo', { required: true, maxLength: 80 })}
        {field('anio', 'Año', { type: 'number', required: true })}{field('color', 'Color', { required: true, maxLength: 40 })}</> : null}
    </div>
    <ErrorNotice message={error} /><div className="p1-actions"><Button type="submit" loading={isSubmitting} loadingLabel="Guardando…">{editing ? 'Guardar cambios' : 'Crear registro'}</Button><Button variant="secondary" onClick={cancel} disabled={isSubmitting}>Cancelar</Button></div>
  </form>;
}
