package com.tuctuc.cuotas.consulta;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class QuotaViews {
    private QuotaViews() { }
    public record Day(LocalDate fecha, UUID cuotaId, String estado, String montoEsperado,
                      String montoExigible, String montoExonerado, String montoPagado, String saldo,
                      LocalDate fechaCubierta, String motivo, UUID pilotoId, String pilotoNombre) { }
    public record Responsible(UUID id, String nombre) { }
    public record Summary(String montoEsperado, String montoExigible, String montoExonerado,
                          String montoPagado, String saldoPendiente) { }
    public record Calendar(UUID lineaId, String numero, String mes, LocalDate fechaActual, List<Day> dias, Summary resumen) { }
    public record FleetLine(UUID lineaId, String numero, String mes, LocalDate fechaActual, List<Day> dias, Summary resumen,
                            String saldoAcumulado) { }
    public record Application(UUID id, UUID pagoId, String monto, String origen, LocalDate fechaAplicacion,
                              Instant aplicadoEn, String estadoPago, LocalDate fechaPago, String metodo) { }
}
