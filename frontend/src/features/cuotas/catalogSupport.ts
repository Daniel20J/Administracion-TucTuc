import { useRef } from 'react';
import { v7 as uuidv7 } from 'uuid';
import { z } from 'zod';

export interface QuotaSchemeDay { diaSemana: number; monto: string }
export interface QuotaScheme {
  id: string; lineaId: string; vigenteDesde: string; vigenteHasta: string | null; version: number; dias: QuotaSchemeDay[];
}
export interface NonDeliveryReason {
  id: string; nombre: string; exonera: boolean; cuentaDiaTrabajado: boolean; activo: boolean; version: number;
}

export const quotaWeekdays = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'] as const;
export const quotaAmount = z.string().regex(/^(?:0|[1-9][0-9]{0,9})(?:\.[0-9]{1,2})?$/,
  'Ingresa un monto de 0 a 9999999999.99, con hasta dos decimales');

export function addCalendarDays(value: string, days: number): string {
  const date = new Date(`${value}T12:00:00Z`);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

export function tomorrowGuatemala(now: Date = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-US', { year: 'numeric', month: '2-digit', day: '2-digit',
    timeZone: 'America/Guatemala' }).formatToParts(now);
  const part = (type: Intl.DateTimeFormatPartTypes) => parts.find(value => value.type === type)?.value ?? '';
  return addCalendarDays(`${part('year')}-${part('month')}-${part('day')}`, 1);
}

export function catalogDate(value: string): string {
  return new Intl.DateTimeFormat('es-GT', { dateStyle: 'long', timeZone: 'UTC' }).format(new Date(`${value}T12:00:00Z`));
}

export function catalogMoney(value: string): string {
  const [whole = '', fraction = ''] = value.split('.');
  return `Q${whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}.${fraction.padEnd(2, '0')}`;
}

/** A retry keeps the same receipt; editing a submitted payload starts another operation. */
export function useCatalogOperation() {
  const receipt = useRef<{ payload: string; id: string } | null>(null);
  return (payload: object) => {
    const encoded = JSON.stringify(payload);
    if (!receipt.current || receipt.current.payload !== encoded) receipt.current = { payload: encoded, id: uuidv7() };
    return { headers: { 'Idempotency-Key': receipt.current.id } };
  };
}
