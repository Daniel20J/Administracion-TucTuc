import './calendar.css';

export type CalendarStatus = 'PENDIENTE' | 'PARCIAL' | 'ENTREGADA' | 'EXONERADA' | 'SIN_CUOTA';

export interface CalendarDay {
  fecha: string;
  estado: CalendarStatus;
  montoEsperado: string;
  montoExigible?: string;
  montoExonerado?: string;
  montoPagado: string;
  saldo: string;
  fechaCubierta?: string | null;
  motivo?: string | null;
}

export interface QuotaCalendarProps {
  month: string;
  days: readonly CalendarDay[];
  onSelect: (date: string) => void;
  selectedDate?: string;
}

const weekdays = [
  ['Lun', 'Lunes'], ['Mar', 'Martes'], ['Mié', 'Miércoles'], ['Jue', 'Jueves'],
  ['Vie', 'Viernes'], ['Sáb', 'Sábado'], ['Dom', 'Domingo'],
] as const;

const statuses: Record<CalendarStatus, { label: string; mark: string; className: string }> = {
  PENDIENTE: { label: 'Pendiente', mark: '!', className: 'pending' },
  PARCIAL: { label: 'Parcial', mark: '◐', className: 'partial' },
  ENTREGADA: { label: 'Entregada', mark: '✓', className: 'paid' },
  EXONERADA: { label: 'Exonerada', mark: '—', className: 'exempt' },
  SIN_CUOTA: { label: 'Sin cuota', mark: '·', className: 'none' },
};

const monthFormatter = new Intl.DateTimeFormat('es-GT', { month: 'long', year: 'numeric', timeZone: 'UTC' });
const dayFormatter = new Intl.DateTimeFormat('es-GT', { dateStyle: 'full', timeZone: 'UTC' });
const coveredFormatter = new Intl.DateTimeFormat('es-GT', { dateStyle: 'long', timeZone: 'America/Guatemala' });

function parseMonth(value: string): Date | null {
  if (!/^[0-9]{4}-(?:0[1-9]|1[0-2])$/.test(value) || value.startsWith('0000-')) return null;
  const date = new Date(`${value}-01T12:00:00Z`);
  return Number.isNaN(date.getTime()) ? null : date;
}

/** Display a decimal string without binary floating point or financial calculations. */
function money(value: string): string {
  const parts = /^(\d+)(?:\.(\d{1,2}))?$/.exec(value);
  if (!parts?.[1]) return 'Monto no disponible';
  const integer = parts[1].replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `Q${integer}.${(parts[2] ?? '').padEnd(2, '0')}`;
}

function coveredDate(value: string): string {
  if (/^[0-9]{4}-[0-9]{2}-[0-9]{2}$/.test(value)) {
    const date = new Date(`${value}T12:00:00Z`);
    return Number.isNaN(date.getTime()) ? value : dayFormatter.format(date);
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : coveredFormatter.format(date);
}

function description(date: string, day: CalendarDay | undefined): string {
  const label = dayFormatter.format(new Date(`${date}T12:00:00Z`));
  if (!day) return `${label}. Sin información disponible.`;
  const details = [label, statuses[day.estado].label,
    `Esperado: ${money(day.montoEsperado)}`, `Pagado: ${money(day.montoPagado)}`, `Saldo: ${money(day.saldo)}`];
  if (day.montoExigible !== undefined) details.push(`Exigible: ${money(day.montoExigible)}`);
  if (day.montoExonerado !== undefined) details.push(`Exonerado: ${money(day.montoExonerado)}`);
  if (day.fechaCubierta) details.push(`Cubierta: ${coveredDate(day.fechaCubierta)}`);
  if (day.motivo) details.push(`Motivo: ${day.motivo}`);
  return details.join('. ') + '.';
}

/** Controlled, read-only financial projection: selection only requests a day's detail. */
export function QuotaCalendar({ month, days, onSelect, selectedDate }: QuotaCalendarProps) {
  const firstDate = parseMonth(month);
  if (!firstDate) return <p role="alert">Selecciona un mes válido para consultar las cuotas.</p>;

  const monthName = monthFormatter.format(firstDate);
  const nextMonth = new Date(firstDate);
  nextMonth.setUTCMonth(nextMonth.getUTCMonth() + 1, 0);
  const numberOfDays = nextMonth.getUTCDate();
  const firstColumn = (firstDate.getUTCDay() + 6) % 7;
  const numberOfCells = Math.ceil((numberOfDays + firstColumn) / 7) * 7;
  const daysByDate = new Map(days.filter(day => day.fecha.startsWith(`${month}-`)).map(day => [day.fecha, day]));
  const weeks = Array.from({ length: numberOfCells / 7 }, (_, week) =>
    Array.from({ length: 7 }, (_, column) => {
      const day = week * 7 + column - firstColumn + 1;
      return day < 1 || day > numberOfDays ? null : `${month}-${String(day).padStart(2, '0')}`;
    }));

  return <div className="quota-calendar">
    <p className="quota-calendar__help">Selecciona un día para consultar su detalle.</p>
    <table className="quota-calendar__table">
      <caption>Cuotas de {monthName}</caption>
      <thead><tr>{weekdays.map(([short, name]) => <th key={name} scope="col"><abbr title={name}>{short}</abbr></th>)}</tr></thead>
      <tbody>{weeks.map((week, index) => <tr key={index}>{week.map((date, column) => {
        if (!date) return <td key={`empty-${column}`} aria-hidden="true" />;
        const day = daysByDate.get(date);
        const status = day ? statuses[day.estado] : { label: 'Sin datos', mark: '·', className: 'none' };
        const label = description(date, day);
        return <td key={date}><button type="button" className={`quota-calendar__day quota-calendar__day--${status.className}`}
          aria-label={label} title={label} aria-pressed={selectedDate === date} onClick={() => onSelect(date)}>
          <span className="quota-calendar__number" aria-hidden="true">{Number(date.slice(-2))}</span>
          <span className="quota-calendar__status" aria-hidden="true"><span>{status.mark}</span><span className="quota-calendar__status-text">{status.label}</span></span>
        </button></td>;
      })}</tr>)}</tbody>
    </table>
    <ul className="quota-calendar__legend" aria-label="Estados de cuota">{Object.entries(statuses).map(([key, status]) =>
      <li key={key}><span className={`quota-calendar__key quota-calendar__key--${status.className}`} aria-hidden="true">{status.mark}</span>{status.label}</li>)}</ul>
  </div>;
}
