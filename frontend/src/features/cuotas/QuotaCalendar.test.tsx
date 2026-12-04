import { cleanup, fireEvent, render, screen, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { QuotaCalendar, type CalendarDay } from './QuotaCalendar';

afterEach(cleanup);

const quota = (fecha: string, estado: CalendarDay['estado'], extra: Partial<CalendarDay> = {}): CalendarDay => ({
  fecha, estado, montoEsperado: '110.00', montoPagado: '0.00', saldo: '110.00', ...extra,
});

describe('Calendario de cuotas controlado', () => {
  it('conserva original, exigible y exonerado de una cuota ajustada sin convertirlos en un abono', () => {
    render(<QuotaCalendar month="2026-12" onSelect={vi.fn()} days={[{
      fecha: '2026-12-02', estado: 'ENTREGADA', montoEsperado: '110.00', montoExigible: '50.00', montoExonerado: '60.00',
      montoPagado: '50.00', saldo: '0.00',
    }]} />);
    expect(screen.getByRole('button', { name: /2 de diciembre de 2026.*Esperado: Q110.00.*Pagado: Q50.00.*Saldo: Q0.00.*Exigible: Q50.00.*Exonerado: Q60.00/ })).toBeVisible();
  });
  it('alinea lunes a domingo y muestra el 29 de febrero bisiesto sin desplazamiento de fecha', () => {
    render(<QuotaCalendar month="2024-02" days={[]} onSelect={vi.fn()} />);
    const table = screen.getByRole('table', { name: 'Cuotas de febrero de 2024' });
    expect(within(table).getAllByRole('columnheader').map(header => header.textContent)).toEqual(['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom']);
    expect(within(table).getAllByRole('button')).toHaveLength(29);
    const firstWeek = within(table).getAllByRole('row')[1];
    expect(firstWeek).toBeDefined();
    // Leading padding cells are intentionally hidden from assistive technology.
    const cells = Array.from(firstWeek!.querySelectorAll('td'));
    expect(cells.slice(0, 3).every(cell => cell.textContent === '')).toBe(true);
    expect(within(cells[3]!).getByRole('button', { name: /jueves, 1 de febrero de 2024/ })).toBeVisible();
    expect(within(table).getByRole('button', { name: /jueves, 29 de febrero de 2024/ })).toBeVisible();
    expect(within(table).queryByRole('button', { name: /30 de febrero/ })).not.toBeInTheDocument();
  });

  it('renderiza los estados recibidos, importes exactos, motivo y fecha de cobertura sin decidir si un día es futuro', () => {
    const days = [
      quota('2099-03-01', 'ENTREGADA', { montoPagado: '110.00', saldo: '0.00', fechaCubierta: '2099-03-02' }),
      quota('2099-03-02', 'PARCIAL', { montoPagado: '30.00', saldo: '80.00' }),
      quota('2099-03-03', 'PENDIENTE', { montoEsperado: '9999999999.99', saldo: '9999999999.99' }),
      quota('2099-03-04', 'EXONERADA', { saldo: '0.00', motivo: 'Todo el día en taller' }),
      quota('2099-03-05', 'SIN_CUOTA', { montoEsperado: '0.00', saldo: '0.00' }),
      quota('2099-04-01', 'ENTREGADA'),
    ];
    render(<QuotaCalendar month="2099-03" days={days} onSelect={vi.fn()} />);
    expect(screen.getByRole('button', { name: /1 de marzo de 2099\. Entregada.*Cubierta:.*2 de marzo de 2099/ })).toBeVisible();
    expect(screen.getByRole('button', { name: /2 de marzo de 2099\. Parcial\. Esperado: Q110\.00\. Pagado: Q30\.00\. Saldo: Q80\.00/ })).toBeVisible();
    expect(screen.getByRole('button', { name: /Pendiente\. Esperado: Q9,999,999,999\.99/ })).toBeVisible();
    expect(screen.getByRole('button', { name: /4 de marzo de 2099\. Exonerada.*Motivo: Todo el día en taller/ })).toBeVisible();
    expect(screen.getByRole('button', { name: /5 de marzo de 2099\. Sin cuota/ })).toBeVisible();
    expect(screen.queryByRole('button', { name: /abril/ })).not.toBeInTheDocument();
    const legend = screen.getByRole('list', { name: 'Estados de cuota' });
    expect(within(legend).getAllByRole('listitem')).toHaveLength(5);
    expect(legend).toHaveTextContent('!Pendiente');
    expect(legend).toHaveTextContent('✓Entregada');
  });

  it('sólo comunica selección y espera la selección controlada sin cambiar estados ni registrar pagos', () => {
    const onSelect = vi.fn();
    const days = [quota('2026-12-02', 'PENDIENTE')];
    const view = render(<QuotaCalendar month="2026-12" days={days} onSelect={onSelect} selectedDate="2026-12-01" />);
    const button = screen.getByRole('button', { name: /2 de diciembre de 2026\. Pendiente/ });
    expect(button).toHaveAttribute('type', 'button');
    button.focus();
    expect(button).toHaveFocus();
    fireEvent.click(button);
    expect(onSelect).toHaveBeenCalledExactlyOnceWith('2026-12-02');
    expect(button).toHaveAttribute('aria-pressed', 'false');
    expect(button).toHaveAccessibleName(/Pendiente/);
    view.rerender(<QuotaCalendar month="2026-12" days={days} onSelect={onSelect} selectedDate="2026-12-02" />);
    expect(button).toHaveAttribute('aria-pressed', 'true');
    expect(days[0]?.estado).toBe('PENDIENTE');
    expect(screen.queryByRole('button', { name: /Registrar pago|Exonerar/ })).not.toBeInTheDocument();
  });

  it('distingue días sin datos de días sin cuota y acepta un mes sin cuotas sin inventar importes', () => {
    render(<QuotaCalendar month="2025-02" days={[]} onSelect={vi.fn()} />);
    const buttons = screen.getAllByRole('button');
    expect(buttons).toHaveLength(28);
    expect(buttons.every(button => button.getAttribute('aria-label')?.endsWith('Sin información disponible.'))).toBe(true);
    expect(buttons[0]).not.toHaveAccessibleName(/Q0\.00|Sin cuota/);
  });

  it('presenta un error de mes inválido sin construir fechas incorrectas', () => {
    render(<QuotaCalendar month="2026-13" days={[]} onSelect={vi.fn()} />);
    expect(screen.getByRole('alert')).toHaveTextContent('Selecciona un mes válido');
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});
