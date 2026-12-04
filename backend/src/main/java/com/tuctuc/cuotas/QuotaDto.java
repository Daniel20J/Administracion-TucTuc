package com.tuctuc.cuotas;

import java.time.LocalDate;
import java.util.UUID;

/** Financial amounts are exact decimal strings; historical expected amount never changes. */
public record QuotaDto(UUID id, UUID lineaId, UUID pilotoId, UUID tucTucId, LocalDate fecha,
                       String montoEsperado, String montoExigible, String montoExonerado,
                       String montoPagado, String saldo, String estado, LocalDate fechaCubierta,
                       String motivo, long version, String pilotoNombre) { }
