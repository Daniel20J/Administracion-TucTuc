import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Home } from 'lucide-react';
import { AppShell } from '../layouts/AppShell';
import { Button } from './Button';
import { Card } from './Card';
import { FormField } from './FormField';

afterEach(cleanup);

describe('Fundamentos de interfaz accesibles', () => {
  it('asocia etiqueta, ayuda y error con el campo e identifica campos obligatorios', () => {
    render(<FormField label="Correo" hint="Usa tu correo registrado." error="Revisa el correo." required />);
    const input = screen.getByRole('textbox', { name: 'Correo (obligatorio)' });
    expect(input).toBeRequired();
    expect(input).toHaveAttribute('aria-invalid', 'true');
    expect(input).toHaveAccessibleDescription('Usa tu correo registrado. Revisa el correo.');
  });

  it('bloquea otro envío durante carga y comunica el estado', () => {
    const onClick = vi.fn();
    const { rerender } = render(<Button onClick={onClick}>Consultar servicio</Button>);
    fireEvent.click(screen.getByRole('button', { name: 'Consultar servicio' }));
    expect(onClick).toHaveBeenCalledTimes(1);
    rerender(<Button onClick={onClick} loading loadingLabel="Consultando…">Consultar servicio</Button>);
    const button = screen.getByRole('button', { name: 'Consultando…' });
    expect(button).toBeDisabled();
    expect(button).toHaveAttribute('aria-busy', 'true');
    fireEvent.click(button);
    expect(onClick).toHaveBeenCalledTimes(1);
  });

  it('expone el nombre de cada tarjeta como región', () => {
    render(<Card title="Servicio"><p>Consulta disponible.</p></Card>);
    expect(screen.getByRole('region', { name: 'Servicio' })).toHaveTextContent('Consulta disponible.');
  });

  it('no crea navegación de módulos cuando todavía no existen destinos', () => {
    render(<AppShell><h1>Fundamentos</h1></AppShell>);
    expect(screen.queryByRole('navigation')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Saltar al contenido' })).toHaveAttribute('href', '#contenido-principal');
    expect(screen.getByRole('main')).toHaveAttribute('id', 'contenido-principal');
  });

  it('marca el destino actual en las navegaciones desktop y móvil', () => {
    render(<AppShell navigation={[{ label: 'Inicio', href: '/', icon: Home }]} activeHref="/"><h1>Inicio</h1></AppShell>);
    const destinations = screen.getAllByRole('link', { name: 'Inicio' });
    expect(destinations).toHaveLength(2);
    for (const destination of destinations) expect(destination).toHaveAttribute('aria-current', 'page');
  });
});
