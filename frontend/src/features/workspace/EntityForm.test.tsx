import { AxiosError } from 'axios';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { http } from '../../api/http';
import type { Owner, Resource, User } from '../../types/domain';
import { EntityForm } from './EntityForm';

afterEach(() => { cleanup(); vi.restoreAllMocks(); });
const user: User = { id: '01920000-0000-7000-8000-000000000001', username: 'owner.test', email: 'owner@example.test', rol: 'PROPIETARIO', activo: true, version: 4 };
const owner: Owner = { id: '01920000-0000-7000-8000-000000000002', usuarioId: user.id, nombre: 'Propietaria de prueba', telefono: null, version: 0 };

const correctionCases: { kind: Resource; label: string; inputs: [string, string][]; payload: Record<string, unknown>; account: boolean }[] = [
  { kind: 'tuc-tucs', label: 'Propietario', inputs: [['Placa', 'MA-6456'], ['Marca', 'Bajaj'], ['Modelo', 'Torito'], ['Año', '2022'], ['Color', 'Rojo']],
    payload: { placa: 'MA-6456', marca: 'Bajaj', modelo: 'Torito', anio: 2022, color: 'Rojo', propietarioId: owner.id }, account: false },
  { kind: 'propietarios', label: 'Cuenta de propietario', inputs: [['Nombre completo', 'Propietaria nueva']],
    payload: { usuarioId: user.id, nombre: 'Propietaria nueva', telefono: '' }, account: true },
  { kind: 'pilotos', label: 'Cuenta de piloto', inputs: [['Nombre completo', 'Piloto nuevo'], ['Licencia', 'LIC-2026'], ['Fecha de ingreso', '2026-12-02']],
    payload: { usuarioId: user.id, nombre: 'Piloto nuevo', telefono: '', licencia: 'LIC-2026', fechaIngreso: '2026-12-02' }, account: true },
  { kind: 'lineas', label: 'Propietario', inputs: [['Número de línea', 'L-123']],
    payload: { numero: 'L-123', observacion: '', propietarioId: owner.id }, account: false },
];

describe('Formularios conectados al contrato F1', () => {
  it.each(correctionCases)('permite corregir la selección obligatoria de $kind después de un envío inválido sin reabrir el formulario', async ({ kind, label, inputs, payload, account }) => {
    const option = account ? user : owner;
    vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [option], page: 0, size: 20, totalElements: 1, totalPages: 1 } });
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 'created' } });
    const saved = vi.fn();
    render(<EntityForm kind={kind} saved={saved} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: account ? 'owner.test · owner@example.test' : owner.nombre });
    for (const [inputLabel, value] of inputs) {
      fireEvent.change(screen.getByLabelText(new RegExp(`^${inputLabel}`)), { target: { value } });
    }
    const select = screen.getByRole('combobox', { name: `${label} (obligatorio)` });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(select).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(select, { target: { value: option.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledExactlyOnceWith(`/${kind}`, payload, {
      headers: { 'Idempotency-Key': expect.stringMatching(/^[\da-f]{8}-[\da-f]{4}-7[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i) },
    });
    expect(select).toHaveAttribute('aria-invalid', 'false');
  });

  it('corrige el propietario del vehículo sin ocultar otros errores ni permitir un UUID inválido', async () => {
    const invalidOwner = { ...owner, id: 'invalid-owner-id', nombre: 'Opción con identificador inválido' };
    vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [owner, invalidOwner], page: 0, size: 20, totalElements: 2, totalPages: 1 } });
    const post = vi.spyOn(http, 'post').mockResolvedValue({ data: { id: 'created' } });
    const saved = vi.fn();
    render(<EntityForm kind="tuc-tucs" saved={saved} cancel={vi.fn()} />);
    await screen.findByRole('option', { name: owner.nombre });
    for (const [label, value] of [['Placa', 'MA-6456'], ['Marca', 'Bajaj'], ['Modelo', 'Torito'], ['Año', '2022']] as const) {
      fireEvent.change(screen.getByLabelText(new RegExp(`^${label}`)), { target: { value } });
    }
    const select = screen.getByRole('combobox', { name: 'Propietario (obligatorio)' });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(select).toHaveAttribute('aria-invalid', 'true'));
    fireEvent.change(select, { target: { value: invalidOwner.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(screen.getByLabelText(/^Color/)).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(select, { target: { value: owner.id } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(screen.getByLabelText(/^Color/)).toHaveAttribute('aria-invalid', 'true'));
    expect(post).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText(/^Color/), { target: { value: 'Rojo' } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(post).toHaveBeenCalledOnce();
  });

  it('no envía una cuenta incompleta y señala los campos inválidos', async () => {
    const post = vi.spyOn(http, 'post');
    render(<EntityForm kind="usuarios" saved={vi.fn()} cancel={vi.fn()} />);
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(screen.getByLabelText(/^Nombre de usuario/)).toHaveAttribute('aria-invalid', 'true'));
    expect(screen.getByLabelText(/^Contraseña inicial/)).toHaveAttribute('aria-invalid', 'true');
    expect(post).not.toHaveBeenCalled();
  });

  it('edita identidad y versión sin enviar rol, contraseña ni otros campos inmutables', async () => {
    const put = vi.spyOn(http, 'put').mockResolvedValue({ data: user });
    const saved = vi.fn();
    render(<EntityForm kind="usuarios" item={user} saved={saved} cancel={vi.fn()} />);
    expect(screen.queryByLabelText(/^Contraseña inicial/)).not.toBeInTheDocument();
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Correo electrónico/), { target: { value: 'updated@example.test' } });
    fireEvent.click(screen.getByRole('button', { name: 'Guardar cambios' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(put).toHaveBeenCalledWith(`/usuarios/${user.id}`, { username: user.username, email: 'updated@example.test', version: 4 }, {});
  });

  it('selecciona una cuenta real filtrada por rol y conserva UUIDv7 si reintenta la misma alta', async () => {
    const get = vi.spyOn(http, 'get').mockResolvedValue({ data: { items: [user], page: 0, size: 20, totalElements: 1, totalPages: 1 } });
    const post = vi.spyOn(http, 'post').mockRejectedValueOnce(new AxiosError('Network Error', 'ERR_NETWORK'))
      .mockResolvedValueOnce({ data: { id: 'owner-1' } });
    const saved = vi.fn();
    render(<EntityForm kind="propietarios" saved={saved} cancel={vi.fn()} />);
    expect(await screen.findByRole('option', { name: 'owner.test · owner@example.test' })).toBeInTheDocument();
    const params = get.mock.calls[0]?.[1]?.params as URLSearchParams;
    expect(params.get('rol')).toBe('PROPIETARIO');
    expect(params.get('activo')).toBe('true');
    fireEvent.change(screen.getByRole('combobox', { name: 'Cuenta de propietario (obligatorio)' }), { target: { value: user.id } });
    fireEvent.change(screen.getByLabelText(/^Nombre completo/), { target: { value: 'Propietario de prueba' } });
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('No fue posible conectar');
    expect(saved).not.toHaveBeenCalled();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Crear registro' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Crear registro' }));
    await waitFor(() => expect(saved).toHaveBeenCalledOnce());
    expect(post.mock.calls[0]?.[1]).toEqual({ usuarioId: user.id, nombre: 'Propietario de prueba', telefono: '' });
    const firstConfig = post.mock.calls[0]?.[2];
    expect(firstConfig).toEqual({ headers: { 'Idempotency-Key': expect.stringMatching(/^[\da-f]{8}-[\da-f]{4}-7[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/i) } });
    expect(post.mock.calls[1]?.[2]).toEqual(firstConfig);
  });
});
