import type { CalendarDay } from './QuotaCalendar';

export type QuotaState = 'PENDIENTE' | 'PARCIAL' | 'ENTREGADA' | 'EXONERADA';
export interface Quota {
  id: string; lineaId: string; pilotoId: string; tucTucId: string; fecha: string; montoEsperado: string;
  montoExigible: string; montoExonerado: string; montoPagado: string; saldo: string; estado: QuotaState;
  fechaCubierta: string | null; motivo: string | null; version: number; pilotoNombre: string;
}
export interface FinancialDay extends CalendarDay {
  cuotaId: string | null; montoExigible: string; montoExonerado: string; pilotoId: string | null; pilotoNombre: string | null;
}
export interface QuotaSummary { montoEsperado: string; montoExigible: string; montoExonerado: string; montoPagado: string; saldoPendiente: string }
export interface QuotaCalendarResponse { lineaId: string; numero: string; mes: string; fechaActual: string; dias: FinancialDay[]; resumen: QuotaSummary }
export interface FleetQuotaLine extends QuotaCalendarResponse { saldoAcumulado: string }
export interface Responsible { id: string; nombre: string }
export interface QuotaApplication {
  id: string; pagoId: string; monto: string; origen: 'PAGO' | 'ANTICIPO'; fechaAplicacion: string;
  aplicadoEn: string; estadoPago: 'CONFIRMADO' | 'REVERTIDO'; fechaPago: string; metodo: string;
}
export interface PaymentApplication { id: string; cuotaId: string; fecha: string; monto: string; origen: 'PAGO' | 'ANTICIPO'; aplicadoEn: string }
export interface Payment {
  id: string; lineaId: string; pilotoId: string; fechaPago: string; montoRecibido: string; montoAplicado: string;
  montoSinAplicar: string; metodo: string; estado: 'CONFIRMADO' | 'REVERTIDO'; observacion: string | null; version: number;
  aplicaciones: PaymentApplication[]; reversion: { motivo: string; fecha: string } | null;
  numeroLinea: string; pilotoNombre: string;
}
export type ApplicationMode = 'ANTIGUEDAD' | 'SELECCION';
export interface PaymentInput {
  lineaId: string; pilotoId: string; fechaPago: string; monto: string; metodo: 'EFECTIVO' | 'TRANSFERENCIA'; modoAplicacion: ApplicationMode;
  cuotasSeleccionadas: string[]; observacion: string;
}
export interface PaymentPreview {
  montoRecibido: string; montoAplicado: string; montoSinAplicar: string;
  aplicaciones: { cuotaId: string; fecha: string; monto: string; saldoRestante: string; estadoResultante: string }[];
}
