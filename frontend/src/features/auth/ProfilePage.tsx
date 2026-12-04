import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { http, errorMessage, resetCsrf } from '../../api/http';
import { useAuth } from '../../auth/AuthContext';
import { newPasswordSchema } from '../../auth/password';
import { setSession } from '../../auth/session';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { FormField } from '../../components/FormField';
import { ErrorNotice } from '../workspace/Feedback';
import { stateLabel } from '../../utils/format';

export const passwordSchema = z.object({ passwordActual: z.string().min(1, 'Ingresa la contraseña actual'),
  passwordNueva: newPasswordSchema,
  confirmacion: z.string(),
}).refine(value => value.passwordNueva === value.confirmacion, { message: 'Las contraseñas no coinciden', path: ['confirmacion'] });
type PasswordValues = z.infer<typeof passwordSchema>;

export function ProfilePage() {
  const { user } = useAuth();
  const [error, setError] = useState('');
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<PasswordValues>({ resolver: zodResolver(passwordSchema) });
  const submit = handleSubmit(async values => {
    setError('');
    try {
      await http.put('/auth/change-password', { passwordActual: values.passwordActual, passwordNueva: values.passwordNueva });
      resetCsrf(); setSession(null);
    } catch (failure) { setError(errorMessage(failure)); }
  });
  return <><div className="tt-page-heading"><div><h1>Mi perfil</h1><p>Tu identidad y la seguridad de tu cuenta.</p></div></div>
    <div className="tt-grid"><Card title="Datos de la cuenta"><dl className="p1-details"><dt>Usuario</dt><dd>{user?.username}</dd><dt>Correo</dt><dd>{user?.email}</dd><dt>Rol</dt><dd>{user ? stateLabel(user.rol) : ''}</dd></dl></Card>
      <Card title="Cambiar contraseña" description="Al cambiarla se cerrarán tus sesiones y deberás iniciar sesión nuevamente.">
        <form className="tt-stack" noValidate onSubmit={event => void submit(event)}>
          <FormField label="Contraseña actual" type="password" autoComplete="current-password" required {...register('passwordActual')} {...(errors.passwordActual?.message ? { error: errors.passwordActual.message } : {})} />
          <FormField label="Nueva contraseña" type="password" autoComplete="new-password" required hint="Al menos 12 caracteres y hasta 72 bytes." {...register('passwordNueva')} {...(errors.passwordNueva?.message ? { error: errors.passwordNueva.message } : {})} />
          <FormField label="Confirmar nueva contraseña" type="password" autoComplete="new-password" required {...register('confirmacion')} {...(errors.confirmacion?.message ? { error: errors.confirmacion.message } : {})} />
          <ErrorNotice message={error} /><div><Button type="submit" loading={isSubmitting}>Cambiar contraseña y cerrar sesiones</Button></div>
        </form>
      </Card></div></>;
}
