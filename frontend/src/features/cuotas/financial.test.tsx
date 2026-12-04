import type { ReactNode } from 'react';
import { AxiosError, AxiosHeaders } from 'axios';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http } from '../../api/http';
import type { Line, Role, User } from '../../types/domain';
import { QuotasPage } from './QuotasPage';
import { PaymentsPage } from './PaymentsPage';
import { FleetQuotasPage } from './FleetQuotasPage';
import { PaymentForm } from './operaciones/PaymentForm';
import { AdvanceForm, ReversePaymentForm } from './operaciones/PaymentCorrections';
import { ExemptionForm, QuotaCorrectionForm } from './operaciones/QuotaCorrections';
import type { Payment, PaymentPreview, Quota, QuotaCalendarResponse } from './financialTypes';
import { amountAtMost } from './operaciones/shared';

const auth = vi.hoisted(() => ({ user: null as User | null }));
vi.mock('../../auth/AuthContext', () => ({ useAuth: () => auth }));
vi.mock('../workspace/Dialog', () => ({ Dialog: ({ title, children }: { title: string; children: ReactNode }) =>
  <div role="dialog" aria-label={title}>{children}</div> }));
afterEach(() => { cleanup(); vi.restoreAllMocks(); auth.user = null; });

const lineId = '01920000-0000-7000-8000-000000000010';
const pilotId = '01920000-0000-7000-8000-000000000011';
const quotaId = '01920000-0000-7000-8000-000000000012';
const paymentId = '01920000-0000-7000-8000-000000000013';
const reasonId = '01920000-0000-7000-8000-000000000014';
const quota: Quota = { id: quotaId, lineaId: lineId, pilotoId: pilotId, tucTucId: lineId, fecha: '2020-01-01',
  montoEsperado: '110.00', montoExigible: '110.00', montoExonerado: '0.00', montoPagado: '0.00', saldo: '110.00', estado: 'PENDIENTE',
  fechaCubierta: null, motivo: null, version: 3, pilotoNombre: 'Piloto financiero' };
const calendar: QuotaCalendarResponse = { lineaId: lineId, numero: 'FIN-1', mes: '2020-01', fechaActual: '2020-01-03',
  dias: [{ ...quota, cuotaId: quotaId }], resumen: { montoEsperado: '110.00', montoExigible: '110.00', montoExonerado: '0.00', montoPagado: '0.00', saldoPendiente: '110.00' } };
const payment: Payment = { id: paymentId, lineaId: lineId, pilotoId: pilotId, fechaPago: '2020-01-03', montoRecibido: '100.00', montoAplicado: '80.00',
  montoSinAplicar: '20.00', metodo: 'EFECTIVO', estado: 'CONFIRMADO', observacion: null, version: 4,
  aplicaciones: [{ id: paymentId, cuotaId: quotaId, fecha: '2020-01-01', monto: '80.00', origen: 'PAGO', aplicadoEn: '2020-01-03T18:00:00Z' }], reversion: null,
  numeroLinea: 'FIN-1', pilotoNombre: 'Piloto financiero' };
const preview: PaymentPreview = { montoRecibido: '250.00', montoAplicado: '250.00', montoSinAplicar: '0.00',
  aplicaciones: [{ cuotaId: quotaId, fecha: '2020-01-01', monto: '110.00', saldoRestante: '0.00', estadoResultante: 'ENTREGADA' },
    { cuotaId: '01920000-0000-7000-8000-000000000015', fecha: '2020-01-02', monto: '110.00', saldoRestante: '0.00', estadoResultante: 'ENTREGADA' },
    { cuotaId: '01920000-0000-7000-8000-000000000016', fecha: '2020-01-03', monto: '30.00', saldoRestante: '80.00', estadoResultante: 'PARCIAL' }] };
const line: Line = { id: lineId, numero: 'FIN-1', propietarioId: lineId, observacion: null, version: 0, piloto: null, tucTuc: null,
  estadoOperativo: 'SIN_PILOTO', causasEstado: ['SIN_PILOTO'] };
function page<T>(items: T[]) { return { items, page: 0, size: 20, totalElements: items.length, totalPages: items.length ? 1 : 0 }; }
function actor(rol: Role = 'ADMIN') { auth.user = { id: 'financial-user', username: 'financial.test', email: 'financial@example.test', rol, activo: true, version: 0 }; }
function mockOptions() {
  return vi.spyOn(http, 'get').mockImplementation(async url => {
    const path = String(url);
    if (path.startsWith('/cuotas/responsables')) return { data: page([{ id: pilotId, nombre: 'Piloto financiero' }]) };
    if (path.startsWith('/cuotas/pendientes')) return { data: page([quota]) };
    if (path.startsWith('/motivos-no-entrega')) return { data: page([{ id: reasonId, nombre: 'Trabajo parcial', exonera: true, cuentaDiaTrabajado: true, activo: true, version: 0 }]) };
    if (path.startsWith('/lineas')) return { data: page([line]) };
    if (path.startsWith('/cuotas/calendario')) return { data: calendar };
    if (path.endsWith('/aplicaciones?page=0&size=20')) return { data: page([{ id: paymentId, pagoId: paymentId, monto: '30.00', origen: 'PAGO',
      fechaAplicacion: '2020-01-03', aplicadoEn: '2020-01-03T18:00:00Z', estadoPago: 'REVERTIDO', fechaPago: '2020-01-03', metodo: 'EFECTIVO' }]) };
    if (path === `/cuotas/${quotaId}`) return { data: quota };
    if (path.startsWith('/cuotas/pagos')) return { data: page([payment]) };
    return { data: page([]) };
  });
}
async function completePayment() {
  await screen.findByRole('option', { name: 'Piloto financiero' });
  fireEvent.change(screen.getByRole('combobox', { name: 'Piloto responsable (obligatorio)' }), { target: { value: pilotId } });
  fireEvent.change(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)'), { target: { value: '250.00' } });
  fireEvent.change(screen.getByLabelText('Método de pago (obligatorio)'), { target: { value: 'EFECTIVO' } });
}
function apiError(message: string) {
  return new AxiosError('Unprocessable', 'ERR_BAD_REQUEST', undefined, undefined,
    { status: 422, statusText: 'Unprocessable', data: { mensaje: message }, headers: new AxiosHeaders(), config: { headers: new AxiosHeaders() } });
}

describe('Flujos financieros F2', () => {
  it('toma la fecha máxima del servidor y rechaza dinero con escala adicional sin redondearlo', async () => {
    actor(); mockOptions();
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: preview });
    render(<PaymentForm lineId={lineId} serverDate="2020-01-03" done={vi.fn()} cancel={vi.fn()} />);
    expect(screen.getByLabelText('Fecha del pago (obligatorio)')).toHaveValue('2020-01-03');
    expect(screen.getByLabelText('Fecha del pago (obligatorio)')).toHaveAttribute('max', '2020-01-03');
    await completePayment();
    fireEvent.change(screen.getByLabelText('Fecha del pago (obligatorio)'), { target: { value: '2020-01-04' } });
    fireEvent.change(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)'), { target: { value: '0.001' } });
    fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    await waitFor(() => expect(screen.getByLabelText('Fecha del pago (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)')).toHaveAttribute('aria-invalid', 'true');
    expect(post).not.toHaveBeenCalled();
  });

  it('invalida una vista previa al editar y exige otra simulación antes de confirmar', async () => {
    actor(); mockOptions();
    const done = vi.fn();
    const post = vi.spyOn(http, 'post').mockResolvedValueOnce({ data: preview })
      .mockResolvedValueOnce({ data: { ...preview, montoRecibido: '300.00', montoAplicado: '300.00',
        aplicaciones: preview.aplicaciones.map((item, index) => index === 2 ? { ...item, monto: '80.00', saldoRestante: '30.00' } : item) } })
      .mockResolvedValueOnce({ data: { ...payment, montoRecibido: '300.00', montoAplicado: '300.00', montoSinAplicar: '0.00' } });
    render(<PaymentForm lineId={lineId} serverDate="2020-01-03" done={done} cancel={vi.fn()} />);
    await completePayment();
    fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    expect(await screen.findByRole('region', { name: 'Vista previa del pago' })).toHaveTextContent('Q250.00');
    expect(post.mock.calls[0]?.[0]).toBe('/cuotas/pagos/simular');
    fireEvent.change(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)'), { target: { value: '300.00' } });
    expect(screen.queryByRole('region', { name: 'Vista previa del pago' })).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)'), { target: { value: '250.00' } });
    expect(screen.queryByRole('region', { name: 'Vista previa del pago' })).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Monto recibido (GTQ) (obligatorio)'), { target: { value: '300.00' } });
    expect(screen.getByRole('button', { name: 'Confirmar pago' })).toBeDisabled();
    fireEvent.submit(screen.getByRole('button', { name: 'Confirmar pago' }).closest('form')!);
    expect(await screen.findByRole('alert')).toHaveTextContent('Revisa una nueva simulación');
    expect(post).toHaveBeenCalledOnce();
    fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    expect(await screen.findByRole('region', { name: 'Vista previa del pago' })).toHaveTextContent('Q300.00');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar pago' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar pago' }));
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(post.mock.calls[2]?.[0]).toBe('/cuotas/pagos');
    expect(post.mock.calls[2]?.[1]).toEqual({ lineaId: lineId, pilotoId: pilotId, fechaPago: '2020-01-03', monto: '300.00',
      metodo: 'EFECTIVO', modoAplicacion: 'ANTIGUEDAD', cuotasSeleccionadas: [], observacion: '' });
  });

  it('conserva la clave de pago al reintentar un fallo de red y no vuelve a simular implícitamente', async () => {
    actor(); mockOptions();
    const done = vi.fn();
    const post = vi.spyOn(http, 'post').mockResolvedValueOnce({ data: preview })
      .mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK')).mockResolvedValueOnce({ data: payment });
    render(<PaymentForm lineId={lineId} serverDate="2020-01-03" done={done} cancel={vi.fn()} />);
    await completePayment(); fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    await screen.findByRole('region', { name: 'Vista previa del pago' });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar pago' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar pago' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No fue posible conectar');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar pago' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar pago' }));
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledTimes(3);
    expect(post.mock.calls[1]?.[2]).toEqual(post.mock.calls[2]?.[2]);
  });

  it('requiere cuotas explícitas del responsable al cambiar al modo selección', async () => {
    actor(); const get = mockOptions();
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { ...preview, montoAplicado: '110.00', montoSinAplicar: '140.00', aplicaciones: preview.aplicaciones.slice(0, 1) } });
    render(<PaymentForm lineId={lineId} serverDate="2020-01-03" done={vi.fn()} cancel={vi.fn()} />);
    await completePayment();
    fireEvent.change(screen.getByLabelText('Aplicación del pago'), { target: { value: 'SELECCION' } });
    const check = await screen.findByRole('checkbox', { name: /2020-01-01.*Q110.00/ });
    fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Selecciona al menos una cuota');
    expect(post).not.toHaveBeenCalled();
    fireEvent.click(check);
    fireEvent.click(screen.getByRole('button', { name: 'Simular pago' }));
    await screen.findByRole('region', { name: 'Vista previa del pago' });
    expect(post.mock.calls[0]?.[1]).toEqual(expect.objectContaining({ pilotoId: pilotId, lineaId: lineId,
      modoAplicacion: 'SELECCION', cuotasSeleccionadas: [quotaId] }));
    expect(get.mock.calls.some(call => String(call[0]).includes(`pilotoId=${pilotId}`))).toBe(true);
  });

  it('permite al piloto consultar cuota e historial revertido sin acciones de escritura', async () => {
    actor('PILOTO'); const get = mockOptions();
    render(<MemoryRouter initialEntries={[`/cuotas?lineaId=${lineId}`]}><Routes><Route path="/cuotas" element={<QuotasPage />} /></Routes></MemoryRouter>);
    await screen.findByRole('heading', { name: 'Línea FIN-1' });
    expect(get.mock.calls.some(call => String(call[0]) === `/cuotas/calendario?lineaId=${lineId}`)).toBe(true);
    expect(screen.getByLabelText('Mes de cuotas')).toHaveValue('2020-01');
    fireEvent.click(screen.getByRole('button', { name: /1 de enero de 2020\. Pendiente/ }));
    await screen.findByRole('heading', { name: 'Cuota del 2020-01-01' });
    expect(await screen.findByText('Pago revertido: esta aplicación no cuenta en el saldo.')).toBeVisible();
    expect(screen.queryByRole('button', { name: /Registrar pago|Exonerar|Ajustar monto/ })).not.toBeInTheDocument();
  });

  it('el piloto ve sus pagos con nombres y sin aplicar anticipos ni revertirlos', async () => {
    actor('PILOTO'); mockOptions();
    render(<MemoryRouter initialEntries={[`/cuotas/pagos?lineaId=${lineId}`]}><PaymentsPage /></MemoryRouter>);
    expect(await screen.findByRole('heading', { name: /Pago de Q100.00/ })).toBeVisible();
    expect(screen.getByText(/Línea FIN-1 · Piloto financiero/)).toBeVisible();
    expect(screen.queryByRole('button', { name: /Registrar pago|Aplicar anticipo|Revertir pago/ })).not.toBeInTheDocument();
  });

  it('ajusta exigible con motivo y versión sin registrar un abono ni cambiar el original', async () => {
    actor(); const get = mockOptions();
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { ...quota, montoExigible: '50.00' } });
    const done = vi.fn();
    render(<QuotaCorrectionForm quota={quota} action="adjust" done={done} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Trabajo parcial' });
    fireEvent.change(screen.getByLabelText('Nuevo monto exigible (GTQ) (obligatorio)'), { target: { value: '111.00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar ajuste' }));
    await waitFor(() => expect(screen.getByLabelText('Nuevo monto exigible (GTQ) (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Nuevo monto exigible (GTQ) (obligatorio)'), { target: { value: '50.00' } });
    fireEvent.change(screen.getByRole('combobox', { name: 'Motivo de exoneración (obligatorio)' }), { target: { value: reasonId } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar ajuste' }));
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledWith(`/cuotas/${quotaId}/ajustar-monto`, { motivoId: reasonId, observacion: '', version: 3, montoExigible: '50.00' }, expect.any(Object));
    expect(get.mock.calls.some(call => String(call[0]).includes('exonera=true'))).toBe(true);
  });

  it('anota un motivo no exonerador sin mandar importes al backend', async () => {
    actor(); const get = mockOptions();
    const patch = vi.spyOn(http, 'patch').mockResolvedValue({ data: quota });
    render(<QuotaCorrectionForm quota={quota} action="annotate" done={vi.fn()} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Trabajo parcial' });
    fireEvent.change(screen.getByRole('combobox', { name: 'Motivo de no entrega (obligatorio)' }), { target: { value: reasonId } });
    fireEvent.click(screen.getByRole('button', { name: 'Guardar motivo de no entrega' }));
    await waitFor(() => expect(patch).toHaveBeenCalledOnce());
    expect(patch.mock.calls[0]?.[1]).toEqual({ motivoId: reasonId, observacion: '', version: 3 });
    expect(get.mock.calls.some(call => String(call[0]).includes('exonera=false'))).toBe(true);
  });

  it('aplica sólo anticipo disponible con la versión fuente y conserva el recibo al fallar la red', async () => {
    actor(); mockOptions();
    const post = vi.spyOn(http, 'post').mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK')).mockResolvedValueOnce({ data: payment });
    const done = vi.fn();
    render(<AdvanceForm payment={payment} done={done} cancel={vi.fn()} />);
    fireEvent.change(screen.getByLabelText('Monto de anticipo a aplicar (GTQ) (obligatorio)'), { target: { value: '20.01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar aplicación de anticipo' }));
    await waitFor(() => expect(screen.getByLabelText('Monto de anticipo a aplicar (GTQ) (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Monto de anticipo a aplicar (GTQ) (obligatorio)'), { target: { value: '20.00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar aplicación de anticipo' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No fue posible conectar');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar aplicación de anticipo' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar aplicación de anticipo' }));
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(post.mock.calls[0]?.[0]).toBe(`/cuotas/pagos/${paymentId}/aplicar-anticipo`);
    expect(post.mock.calls[0]?.[1]).toEqual({ monto: '20.00', modoAplicacion: 'ANTIGUEDAD', cuotasSeleccionadas: [], observacion: '', version: 4 });
    expect(post.mock.calls[0]?.[2]).toEqual(post.mock.calls[1]?.[2]);
  });

  it('sólo revierte después del motivo y confirmación completos, sin mandar el checkbox como dato financiero', async () => {
    actor(); const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { ...payment, estado: 'REVERTIDO' } });
    render(<ReversePaymentForm payment={payment} done={vi.fn()} cancel={vi.fn()} />);
    expect(post).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Revertir pago completo' }));
    await waitFor(() => expect(screen.getByLabelText('Motivo de reversión (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    fireEvent.change(screen.getByLabelText('Motivo de reversión (obligatorio)'), { target: { value: '  Corrección autorizada  ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Revertir pago completo' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Confirma que deseas revertir');
    expect(post).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('checkbox', { name: 'Confirmo la reversión completa del pago' }));
    fireEvent.click(screen.getByRole('button', { name: 'Revertir pago completo' }));
    await waitFor(() => expect(post).toHaveBeenCalledOnce());
    expect(post.mock.calls[0]?.[1]).toEqual({ motivo: 'Corrección autorizada', version: 4 });
  });

  it('presenta el rechazo de exoneración pagada y permite corregir el rango sin ocultar ni revertir pagos', async () => {
    actor(); mockOptions();
    const post = vi.spyOn(http, 'post').mockRejectedValueOnce(apiError('La cuota tiene pagos vigentes; revierte el pago completo primero'))
      .mockResolvedValueOnce({ data: { id: quotaId } });
    const done = vi.fn();
    render(<ExemptionForm lineId={lineId} serverDate="2020-01-03" initialDate="2020-01-01" done={done} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Trabajo parcial' });
    fireEvent.change(screen.getByRole('combobox', { name: 'Motivo de exoneración (obligatorio)' }), { target: { value: reasonId } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar exoneración' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('La cuota tiene pagos vigentes');
    expect(done).not.toHaveBeenCalled();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar exoneración' })).toBeEnabled());
    fireEvent.change(screen.getByLabelText('Desde (obligatorio)'), { target: { value: '2020-01-02' } });
    fireEvent.change(screen.getByLabelText('Hasta (obligatorio)'), { target: { value: '2020-01-02' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar exoneración' }));
    await waitFor(() => expect(done).toHaveBeenCalledOnce());
    expect(post.mock.calls.every(call => call[0] === '/cuotas/exonerar')).toBe(true);
    expect(post.mock.calls[1]?.[2]).not.toEqual(post.mock.calls[0]?.[2]);
  });

  it('distingue deuda mensual de acumulada y no permite al piloto consultar la flota', async () => {
    actor('PROPIETARIO');
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: page([{ ...calendar, saldoAcumulado: '830.00' }]) });
    const view = render(<MemoryRouter><FleetQuotasPage /></MemoryRouter>);
    await screen.findByRole('heading', { name: 'Línea FIN-1' });
    expect(screen.getByText('Q830.00')).toBeVisible();
    expect(screen.getByText('Saldo acumulado de todos los meses:')).toBeVisible();
    expect(screen.getByText('Resumen del mes 2020-01')).toBeVisible();
    view.unmount(); get.mockClear(); actor('PILOTO');
    render(<MemoryRouter><FleetQuotasPage /></MemoryRouter>);
    expect(screen.getByRole('alert')).toHaveTextContent('No tienes permiso');
    expect(get).not.toHaveBeenCalled();
  });

  it('compara límites de montos sin coma flotante ni redondeo', () => {
    expect(amountAtMost('9999999999.99', '9999999999.99')).toBe(true);
    expect(amountAtMost('50.01', '50.00')).toBe(false);
    expect(amountAtMost('0.001', '1.00')).toBe(false);
  });
});
