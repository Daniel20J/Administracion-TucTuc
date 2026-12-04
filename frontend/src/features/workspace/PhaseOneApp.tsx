import { lazy, Suspense } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider } from '../../auth/AuthContext';
import { ProtectedRoute } from '../../routes/ProtectedRoute';
import { LoginPage } from '../auth/LoginPage';
import { ProfilePage } from '../auth/ProfilePage';
import { LineDetailPage } from '../lineas/LineDetailPage';
import StatusPage from '../status/StatusPage';
import { WorkspaceLayout } from './WorkspaceLayout';
import { HomePage } from './HomePage';
import { ResourcePage } from './ResourcePage';
import '../../styles/phase1.css';

const QuotaSchemesPage = lazy(() => import('../cuotas/QuotaSchemesPage').then(module => ({ default: module.QuotaSchemesPage })));
const NonDeliveryReasonsPage = lazy(() => import('../cuotas/NonDeliveryReasonsPage').then(module => ({ default: module.NonDeliveryReasonsPage })));
const QuotasPage = lazy(() => import('../cuotas/QuotasPage').then(module => ({ default: module.QuotasPage })));
const PaymentsPage = lazy(() => import('../cuotas/PaymentsPage').then(module => ({ default: module.PaymentsPage })));
const FleetQuotasPage = lazy(() => import('../cuotas/FleetQuotasPage').then(module => ({ default: module.FleetQuotasPage })));

export function PhaseOneApp() {
  return <BrowserRouter><AuthProvider><Suspense fallback={<p className="p1-session-loading" role="status">Cargando sección…</p>}><Routes>
    <Route path="/estado" element={<StatusPage />} />
    <Route path="/login" element={<LoginPage />} />
    <Route element={<ProtectedRoute />}><Route element={<WorkspaceLayout />}>
      <Route index element={<HomePage />} />
      <Route path="/lineas" element={<ResourcePage key="lineas" kind="lineas" />} />
      <Route path="/lineas/:id" element={<LineDetailPage />} />
      <Route path="/lineas/:id/esquemas" element={<QuotaSchemesPage />} />
      <Route path="/cuotas" element={<QuotasPage />} />
      <Route path="/cuotas/pagos" element={<PaymentsPage />} />
      <Route path="/vehiculos" element={<ResourcePage key="vehiculos" kind="tuc-tucs" />} />
      <Route path="/pilotos" element={<ResourcePage key="pilotos" kind="pilotos" />} />
      <Route path="/perfil" element={<ProfilePage />} />
      <Route element={<ProtectedRoute roles={['ADMIN', 'PROPIETARIO']} />}>
        <Route path="/propietarios" element={<ResourcePage key="propietarios" kind="propietarios" />} />
        <Route path="/motivos-cuota" element={<NonDeliveryReasonsPage />} />
        <Route path="/cuotas/flota" element={<FleetQuotasPage />} />
      </Route>
      <Route element={<ProtectedRoute roles={['ADMIN']} />}><Route path="/usuarios" element={<ResourcePage key="usuarios" kind="usuarios" />} /></Route>
    </Route></Route>
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes></Suspense></AuthProvider></BrowserRouter>;
}
