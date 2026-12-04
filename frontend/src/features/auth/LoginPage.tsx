import { useState } from 'react';
import { Link, Navigate, useLocation } from 'react-router-dom';
import { Eye, EyeOff, LogIn } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { login, errorMessage } from '../../api/http';
import { useAuth } from '../../auth/AuthContext';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { FormField } from '../../components/FormField';
import { TucTucMark } from '../../assets/TucTucMark';
import { ErrorNotice } from '../workspace/Feedback';

const loginSchema = z.object({ identificador: z.string().trim().min(1, 'Ingresa tu usuario o correo'), password: z.string().min(1, 'Ingresa tu contraseña') });
type LoginValues = z.infer<typeof loginSchema>;

export function LoginPage() {
  const { user, restoring } = useAuth();
  const location = useLocation();
  const [visible, setVisible] = useState(false);
  const [error, setError] = useState('');
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<LoginValues>({ resolver: zodResolver(loginSchema) });
  const target: unknown = (location.state as { from?: unknown } | null)?.from;
  const destination = typeof target === 'string' && target.startsWith('/') && !target.startsWith('//') && target !== '/login' ? target : '/';
  if (restoring) return <div className="p1-session-loading" role="status">Comprobando sesión…</div>;
  if (user) return <Navigate to={destination} replace />;
  const submit = handleSubmit(async values => {
    setError('');
    try { await login(values.identificador, values.password); }
    catch (failure) { setError(errorMessage(failure)); }
  });
  return <main className="p1-login"><div className="p1-login__brand"><span className="tt-brand__symbol"><TucTucMark /></span>
    <div><strong>TucTuc Manager</strong><span>GESTIÓN DE LÍNEAS</span></div></div>
    <Card title="Iniciar sesión" description="Accede a las líneas y vehículos que tienes asignados.">
      <form onSubmit={event => void submit(event)} className="tt-stack" noValidate>
        <FormField label="Usuario o correo" autoComplete="username" required {...register('identificador')} {...(errors.identificador?.message ? { error: errors.identificador.message } : {})} />
        <div className="p1-password"><FormField label="Contraseña" type={visible ? 'text' : 'password'} autoComplete="current-password" required {...register('password')} {...(errors.password?.message ? { error: errors.password.message } : {})} />
          <button type="button" className="p1-password__toggle" aria-label={visible ? 'Ocultar contraseña' : 'Mostrar contraseña'} onClick={() => setVisible(value => !value)}>{visible ? <EyeOff size={20} /> : <Eye size={20} />}</button></div>
        <ErrorNotice message={error} />
        <Button type="submit" icon={LogIn} loading={isSubmitting} loadingLabel="Iniciando sesión…">Iniciar sesión</Button>
      </form>
    </Card><Link to="/estado" className="p1-login__status">Consultar disponibilidad del servicio</Link>
  </main>;
}
