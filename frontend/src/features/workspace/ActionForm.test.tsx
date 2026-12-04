import { AxiosError } from 'axios';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '../../api/http';
import type { Line } from '../../types/domain';
import { ActionForm } from './ActionForm';

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

const line: Line = { id: '01920000-0000-7000-8000-000000000012', numero: 'L-123', propietarioId: '01920000-0000-7000-8000-000000000002',
  observacion: null, version: 0, piloto: null, tucTuc: null, estadoOperativo: 'SIN_VEHICULO', causasEstado: ['SIN_VEHICULO'] };
const choice = { label: 'Línea', path: '/lineas', field: 'lineaId' };

describe('Corrección de asignaciones después de validación', () => {
  it('permite corregir motivo y luego selección sin cerrar el formulario ni enviar operaciones inválidas', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [line], page: 0, size: 20, totalElements: 1, totalPages: 1 } });
    const request = vi.spyOn(http, 'request').mockResolvedValue({ data: { id: line.id } });
    const saved = vi.fn();
    render(<ActionForm path="/pilotos/pilot/asignar" version={3} choice={choice} explanation="Asignar piloto" saved={saved} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Línea L-123' });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    await waitFor(() => expect(screen.getByLabelText(/^Motivo/)).toHaveAttribute('aria-invalid', 'true'));
    expect(request).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Motivo/), { target: { value: 'Cambio de turno' } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    const select = screen.getByRole('combobox', { name: 'Línea (obligatorio)' });
    await waitFor(() => expect(select).toHaveAttribute('aria-invalid', 'true'));
    expect(request).not.toHaveBeenCalled();
    fireEvent.change(select, { target: { value: line.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(request).toHaveBeenCalledExactlyOnceWith({ url: '/pilotos/pilot/asignar', method: 'post',
      data: { motivo: 'Cambio de turno', version: 3, lineaId: line.id }, headers: { 'Idempotency-Key': expect.any(String) } });
  });

  it('rechaza una opción con identificador inválido y permite corregirla', async () => {
    const invalid = { ...line, id: 'invalid-line-id', numero: 'INVÁLIDA' };
    vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [line, invalid], page: 0, size: 20, totalElements: 2, totalPages: 1 } });
    const request = vi.spyOn(http, 'request').mockResolvedValue({ data: { id: line.id } });
    const saved = vi.fn();
    render(<ActionForm path="/pilotos/pilot/asignar" version={3} choice={choice} explanation="Asignar piloto" saved={saved} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Línea INVÁLIDA' });
    fireEvent.change(screen.getByLabelText(/^Motivo/), { target: { value: 'Motivo válido' } });
    const select = screen.getByRole('combobox', { name: 'Línea (obligatorio)' });
    fireEvent.change(select, { target: { value: invalid.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    await waitFor(() => expect(select).toHaveAttribute('aria-invalid', 'true'));
    expect(request).not.toHaveBeenCalled();
    fireEvent.change(select, { target: { value: line.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(request).toHaveBeenCalledOnce();
  });

  it('mantiene el UUIDv7 al reintentar la misma asignación tras un fallo de red', async () => {
    vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [line], page: 0, size: 20, totalElements: 1, totalPages: 1 } });
    const request = vi.spyOn(http, 'request').mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK')).mockResolvedValueOnce({ data: { id: line.id } });
    const saved = vi.fn();
    render(<ActionForm path="/pilotos/pilot/asignar" version={3} choice={choice} explanation="Asignar piloto" saved={saved} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: 'Línea L-123' });
    fireEvent.change(screen.getByLabelText(/^Motivo/), { target: { value: 'Motivo válido' } });
    fireEvent.change(screen.getByRole('combobox'), { target: { value: line.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No fue posible conectar');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Confirmar operación' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Confirmar operación' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(request).toHaveBeenCalledTimes(2);
    expect(request.mock.calls[0]?.[0]).toEqual(request.mock.calls[1]?.[0]);
    expect(request.mock.calls[0]?.[0]?.headers).toEqual({ 'Idempotency-Key': expect.stringMatching(/^[\da-f]{8}-[\da-f]{4}-7[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i) });
  });
});
