import { useState } from 'react';
import { Activity, RefreshCw } from 'lucide-react';
import { checkHealth } from '../../api/http';
import { Button } from '../../components/Button';
import { Card } from '../../components/Card';
import { EmptyState } from '../../components/EmptyState';
import { StatusBadge } from '../../components/StatusBadge';
import { AppShell } from '../../layouts/AppShell';

type ServiceState = 'idle' | 'loading' | 'available' | 'unavailable';

export default function StatusPage() {
  const [state, setState] = useState<ServiceState>('idle');
  async function verifyConnection() {
    if (state === 'loading') return;
    setState('loading');
    try { await checkHealth(); setState('available'); }
    catch { setState('unavailable'); }
  }
  const label = state === 'available' ? 'Servicio disponible'
    : state === 'unavailable' ? 'Sin respuesta del servicio'
    : state === 'loading' ? 'Comprobando conexión…' : 'Consulta pendiente';

  return (
    <AppShell>
      <div className="tt-page-heading">
        <div><h1>Bienvenido a TucTuc Manager</h1><p>Gestión de líneas, cuotas y mantenimiento de tu flota.</p></div>
      </div>
      <div className="tt-grid">
        <Card title="Estado del servicio" icon={Activity} description="Comprueba la conexión antes de continuar.">
          <div className="tt-stack">
            <div role="status" aria-live="polite"><StatusBadge tone={state === 'available' ? 'success' : state === 'unavailable' ? 'error' : 'neutral'}>{label}</StatusBadge></div>
            {state === 'unavailable' ? <p>No fue posible conectar. Revisa tu conexión e inténtalo de nuevo.</p> : null}
            <div><Button icon={RefreshCw} onClick={() => void verifyConnection()} loading={state === 'loading'} loadingLabel="Comprobando…">Comprobar conexión</Button></div>
          </div>
        </Card>
        <Card title="Tu espacio de trabajo">
          <EmptyState title="Estamos preparando el sistema" description="El acceso a tus líneas y operaciones se habilitará al completar la configuración inicial." />
        </Card>
      </div>
    </AppShell>
  );
}
