import type { ReactNode } from 'react';
import { AxiosError } from 'axios';
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http } from '../../api/http';
import type { Line, Role, User } from '../../types/domain';
import { QuotaSchemesPage } from './QuotaSchemesPage';
import { NonDeliveryReasonsPage } from './NonDeliveryReasonsPage';
import { quotaWeekdays, tomorrowGuatemala, type NonDeliveryReason, type QuotaScheme } from './catalogSupport';

const auth = vi.hoisted(() => ({ user: null as User | null }));
vi.mock('../../auth/AuthContext', () => ({ useAuth: () => auth }));
// Native showModal/focus is exercised in browser E2E, not supplied by jsdom.
vi.mock('../workspace/Dialog', () => ({ Dialog: ({ title, children }: { title: string; children: ReactNode }) =>
  <div role="dialog" aria-label={title}>{children}</div> }));

afterEach(() => { cleanup(); vi.restoreAllMocks(); auth.user = null; });

function requestParams(value: unknown): URLSearchParams {
  if (!(value instanceof URLSearchParams)) throw new Error('La solicitud debe enviar parámetros de consulta válidos');
  return value;
}

const line: Line = { id: '01920000-0000-7000-8000-000000000010', numero: 'CAT-10', propietarioId: '01920000-0000-7000-8000-000000000011',
  observacion: null, version: 2, piloto: null, tucTuc: null, estadoOperativo: 'SIN_PILOTO', causasEstado: ['SIN_PILOTO'] };
const scheme: QuotaScheme = { id: '01920000-0000-7000-8000-000000000020', lineaId: line.id, vigenteDesde: '2099-06-01', vigenteHasta: null,
  version: 4, dias: quotaWeekdays.map((_, index) => ({ diaSemana: index + 1, monto: index === 6 ? '0.00' : '110.00' })) };
const reason: NonDeliveryReason = { id: '01920000-0000-7000-8000-000000000030', nombre: 'Taller todo el día', exonera: true,
  cuentaDiaTrabajado: false, activo: true, version: 6 };

function user(rol: Role) { auth.user = { id: 'catalog-user', username: 'catalog.user', email: 'catalog@example.test', rol, activo: true, version: 0 }; }
function openSchemes(rol: Role = 'ADMIN') {
  user(rol);
  return render(<MemoryRouter initialEntries={[`/lineas/${line.id}/esquemas`]}><Routes>
    <Route path="/lineas/:id/esquemas" element={<QuotaSchemesPage />} /></Routes></MemoryRouter>);
}
function mockSchemes(items: QuotaScheme[] = []) {
  return vi.spyOn(http, 'get').mockImplementation(async path => ({ data: String(path).endsWith('/esquemas-cuota') ? items : line }));
}
function openReasons(rol: Role = 'ADMIN') {
  user(rol);
  return render(<MemoryRouter><NonDeliveryReasonsPage /></MemoryRouter>);
}
function reasonsPage(items: NonDeliveryReason[], page = 0, totalPages = 1) {
  return { data: { items, page, size: 20, totalElements: items.length, totalPages } };
}
function fillAmounts(values: readonly string[]) {
  quotaWeekdays.forEach((day, index) => fireEvent.change(screen.getByLabelText(`${day} (GTQ) (obligatorio)`), { target: { value: values[index] ?? '' } }));
}
const keyPattern = /^[\da-f]{8}-[\da-f]{4}-7[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i;

describe('Catálogos de cuota conectados al contrato', () => {
  it('calcula mañana con la fecha de Guatemala cuando UTC ya cambió de día', () => {
    expect(tomorrowGuatemala(new Date('2026-12-03T03:00:00Z'))).toBe('2026-12-03');
    expect(tomorrowGuatemala(new Date('2026-12-03T06:00:00Z'))).toBe('2026-12-04');
    expect(tomorrowGuatemala(new Date('2028-03-01T03:00:00Z'))).toBe('2028-03-01');
  });

  it('permite al piloto consultar su línea sin acciones de creación ni reemplazo', async () => {
    const get = mockSchemes([scheme]);
    const post = vi.spyOn(http, 'post');
    openSchemes('PILOTO');
    expect(await screen.findByText('Línea CAT-10')).toBeVisible();
    expect(await screen.findByText('Q0.00')).toBeVisible();
    expect(get).toHaveBeenCalledWith(`/lineas/${line.id}`, expect.objectContaining({ signal: expect.any(AbortSignal) }));
    expect(get).toHaveBeenCalledWith(`/lineas/${line.id}/esquemas-cuota`, expect.any(Object));
    expect(screen.queryByRole('button', { name: 'Crear esquema' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Reemplazar esquema/ })).not.toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it('no ofrece crear esquemas ni presenta registros si el backend deniega la línea', async () => {
    vi.spyOn(http, 'get').mockRejectedValue(new Error('Denied'));
    openSchemes('PROPIETARIO');
    expect(await screen.findByRole('alert')).toHaveTextContent('No fue posible completar la operación');
    expect(screen.queryByRole('button', { name: 'Crear esquema' })).not.toBeInTheDocument();
    expect(screen.queryByText('Q110.00')).not.toBeInTheDocument();
  });

  it('valida siete importes vacíos, permite corregirlos y conserva la clave al reintentar sin redondear', async () => {
    mockSchemes();
    const post = vi.spyOn(http, 'post').mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK'))
      .mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK')).mockResolvedValueOnce({ data: scheme });
    openSchemes('PROPIETARIO');
    fireEvent.click(await screen.findByRole('button', { name: 'Crear esquema' }));
    const dialog = screen.getByRole('dialog', { name: 'Crear esquema' });
    quotaWeekdays.forEach(day => expect(within(dialog).getByLabelText(`${day} (GTQ) (obligatorio)`)).toHaveValue(''));
    fireEvent.change(screen.getByLabelText('Vigente desde (obligatorio)'), { target: { value: '2099-06-01' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Guardar esquema' }));
    await waitFor(() => expect(screen.getByLabelText('Lunes (GTQ) (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fillAmounts(['0.001', '0', '0', '0', '0', '0', '0']);
    fireEvent.click(screen.getByRole('button', { name: 'Guardar esquema' }));
    await waitFor(() => expect(screen.getByLabelText('Lunes (GTQ) (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    const amounts = ['110.00', '100', '9999999999.99', '0', '100.50', '50', '0'];
    fillAmounts(amounts);
    fireEvent.click(screen.getByRole('button', { name: 'Guardar esquema' }));
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('No fue posible conectar');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Guardar esquema' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Guardar esquema' }));
    await waitFor(() => expect(post).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Guardar esquema' })).toBeEnabled());
    expect(post.mock.calls[0]?.[2]).toEqual(post.mock.calls[1]?.[2]);
    expect(post.mock.calls[0]?.[1]).toEqual({ vigenteDesde: '2099-06-01', vigenteHasta: null,
      dias: amounts.map((monto, index) => ({ diaSemana: index + 1, monto })) });
    expect(post.mock.calls[0]?.[2]).toEqual({ headers: { 'Idempotency-Key': expect.stringMatching(keyPattern) } });
    fireEvent.change(screen.getByLabelText('Lunes (GTQ) (obligatorio)'), { target: { value: '120.00' } });
    fireEvent.click(screen.getByRole('button', { name: 'Guardar esquema' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(post).toHaveBeenCalledTimes(3);
    expect(post.mock.calls[2]?.[2]).not.toEqual(post.mock.calls[1]?.[2]);
  });

  it('reemplaza explícitamente el esquema elegido con su versión y no envía un rango invertido', async () => {
    mockSchemes([scheme]);
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: scheme });
    openSchemes();
    fireEvent.click(await screen.findByRole('button', { name: `Reemplazar esquema desde ${scheme.vigenteDesde}` }));
    expect(screen.getByRole('dialog', { name: 'Reemplazar esquema' })).toHaveTextContent('Sus importes y las cuotas históricas se conservarán');
    expect(screen.getByLabelText('Lunes (GTQ) (obligatorio)')).toHaveValue('110.00');
    fireEvent.change(screen.getByLabelText('Vigente desde (obligatorio)'), { target: { value: '2099-06-02' } });
    fireEvent.change(screen.getByLabelText('Vigente hasta'), { target: { value: '2099-06-01' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar reemplazo' }));
    await waitFor(() => expect(screen.getByLabelText('Vigente hasta')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Vigente hasta'), { target: { value: '2099-06-30' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar reemplazo' }));
    await waitFor(() => expect(post).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledWith(`/lineas/${line.id}/esquemas-cuota`, { vigenteDesde: '2099-06-02', vigenteHasta: '2099-06-30',
      dias: scheme.dias, reemplazaId: scheme.id, versionReemplazada: 4 }, expect.any(Object));
  });

  it('muestra motivos al propietario sin acciones administrativas y no consulta el catálogo como piloto', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue(reasonsPage([reason]));
    const view = openReasons('PROPIETARIO');
    expect(await screen.findByRole('heading', { name: reason.nombre })).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Crear motivo' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Editar|^Desactivar/ })).not.toBeInTheDocument();
    view.unmount(); get.mockClear();
    openReasons('PILOTO');
    expect(screen.getByRole('alert')).toHaveTextContent('No tienes permiso');
    expect(get).not.toHaveBeenCalled();
  });

  it('corrige un nombre vacío y crea sólo los datos y flags indicados por el administrador', async () => {
    vi.spyOn(http, 'get').mockResolvedValue(reasonsPage([]));
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: reason });
    openReasons();
    fireEvent.click(screen.getByRole('button', { name: 'Crear motivo' }));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar motivo' }));
    await waitFor(() => expect(screen.getByLabelText('Nombre del motivo (obligatorio)')).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText('Nombre del motivo (obligatorio)'), { target: { value: '  Taller  ' } });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Exonera cuota' }));
    fireEvent.click(screen.getByRole('checkbox', { name: 'Cuenta como día trabajado' }));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar motivo' }));
    await waitFor(() => expect(post).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledWith('/motivos-no-entrega', { nombre: 'Taller', exonera: true, cuentaDiaTrabajado: true },
      { headers: { 'Idempotency-Key': expect.stringMatching(keyPattern) } });
  });

  it('edita flags con la versión actual y confirma desactivar sin alterar otros campos', async () => {
    const updated = { ...reason, nombre: 'Taller revisado', exonera: false, cuentaDiaTrabajado: true, version: 7 };
    vi.spyOn(http, 'get').mockResolvedValueOnce(reasonsPage([reason])).mockResolvedValueOnce(reasonsPage([updated]))
      .mockResolvedValue(reasonsPage([{ ...updated, activo: false, version: 8 }]));
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: updated });
    const patch = vi.spyOn(http, 'patch').mockResolvedValue({ data: { ...updated, activo: false, version: 8 } });
    openReasons();
    fireEvent.click(await screen.findByRole('button', { name: `Editar ${reason.nombre}` }));
    fireEvent.change(screen.getByLabelText('Nombre del motivo (obligatorio)'), { target: { value: updated.nombre } });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Exonera cuota' }));
    fireEvent.click(screen.getByRole('checkbox', { name: 'Cuenta como día trabajado' }));
    fireEvent.click(screen.getByRole('button', { name: 'Guardar motivo' }));
    await waitFor(() => expect(put).toHaveBeenCalledOnce());
    expect(put).toHaveBeenCalledWith(`/motivos-no-entrega/${reason.id}`, { nombre: updated.nombre, exonera: false,
      cuentaDiaTrabajado: true, version: 6 }, expect.any(Object));
    fireEvent.click(await screen.findByRole('button', { name: `Desactivar ${updated.nombre}` }));
    expect(patch).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar desactivación' }));
    await waitFor(() => expect(patch).toHaveBeenCalledOnce());
    expect(patch).toHaveBeenCalledWith(`/motivos-no-entrega/${reason.id}/activo`, { activo: false, version: 7 },
      { headers: { 'Idempotency-Key': expect.stringMatching(keyPattern) } });
    expect(await screen.findByText('Inactivo')).toBeVisible();
  });

  it('envía búsqueda, estado y paginación al servidor sin ampliar el catálogo por filtros locales', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue(reasonsPage([reason], 0, 2));
    openReasons('PROPIETARIO');
    fireEvent.click(await screen.findByRole('button', { name: 'Siguiente' }));
    await waitFor(() => expect(requestParams(get.mock.lastCall?.[1]?.params).get('page')).toBe('1'));
    fireEvent.change(screen.getByRole('combobox', { name: 'Estado del motivo' }), { target: { value: 'false' } });
    await waitFor(() => expect(requestParams(get.mock.lastCall?.[1]?.params).get('activo')).toBe('false'));
    expect(requestParams(get.mock.lastCall?.[1]?.params).get('page')).toBe('0');
    fireEvent.change(screen.getByRole('searchbox', { name: 'Buscar motivos' }), { target: { value: 'taller' } });
    fireEvent.click(screen.getByRole('button', { name: 'Buscar' }));
    await waitFor(() => expect(requestParams(get.mock.lastCall?.[1]?.params).get('q')).toBe('taller'));
    expect(get.mock.lastCall?.[0]).toBe('/motivos-no-entrega');
  });
});
