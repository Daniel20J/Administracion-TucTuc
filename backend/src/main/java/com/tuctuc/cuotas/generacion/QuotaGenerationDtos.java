package com.tuctuc.cuotas.generacion;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class QuotaGenerationDtos {
    private QuotaGenerationDtos() { }
    public record Request(@NotNull LocalDate hasta) { }
    public record Day(UUID id, LocalDate fecha, int generadas, int omitidas, int noEvaluables) { }
    public record Result(UUID id, LocalDate desde, LocalDate hasta, int fechasProcesadas,
                         int generadas, int omitidas, int noEvaluables, LocalDate ultimaFecha,
                         Instant coberturaDesde, LocalDate primeraFechaPermitida) { }
}
