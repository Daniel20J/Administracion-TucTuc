import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import App from './features/status/StatusPage';
import { checkHealth } from './api/http';

vi.mock('./api/http', () => ({ checkHealth: vi.fn() }));
afterEach(() => { cleanup(); vi.resetAllMocks(); });
describe('Consulta de disponibilidad', () => {
  it('solo muestra disponible después de la confirmación del servidor', async () => {
    vi.mocked(checkHealth).mockResolvedValue();
    render(<App />);
    expect(screen.getByText('Consulta pendiente')).toBeInTheDocument();
    expect(checkHealth).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole('button', { name: 'Comprobar conexión' }));
    expect(await screen.findByText('Servicio disponible')).toBeInTheDocument();
  });
  it('permite recuperarse de un fallo sin presentar éxito ficticio', async () => {
    vi.mocked(checkHealth).mockRejectedValueOnce(new Error('network')).mockResolvedValueOnce();
    render(<App />);
    fireEvent.click(screen.getByRole('button', { name: 'Comprobar conexión' }));
    expect(await screen.findByText('Sin respuesta del servicio')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Comprobar conexión' }));
    expect(await screen.findByText('Servicio disponible')).toBeInTheDocument();
  });
});
