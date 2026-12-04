package com.tuctuc.cuotas.operaciones;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PaymentDto(UUID id, UUID lineaId, UUID pilotoId, LocalDate fechaPago,
                         String montoRecibido, String montoAplicado, String montoSinAplicar,
                         String metodo, String estado, String observacion, long version,
                         List<Application> aplicaciones, Reversal reversion,
                         String numeroLinea, String pilotoNombre) {
    public record Application(UUID id, UUID cuotaId, LocalDate fecha, String monto, String origen, Instant aplicadoEn) { }
    public record Reversal(String motivo, Instant fecha) { }
}
