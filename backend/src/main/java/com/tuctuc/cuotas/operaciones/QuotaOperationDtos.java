package com.tuctuc.cuotas.operaciones;

import com.tuctuc.cuotas.QuotaDto;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class QuotaOperationDtos {
    private QuotaOperationDtos() { }
    public record Payment(@NotNull UUID lineaId, @NotNull UUID pilotoId, @NotNull LocalDate fechaPago,
                          @NotNull String monto, @NotBlank String metodo, @NotBlank String modoAplicacion,
                          @NotNull @Size(max=1000) List<@NotNull UUID> cuotasSeleccionadas, @Size(max=2000) String observacion) { }
    public record Advance(@NotNull String monto, @NotBlank String modoAplicacion,
                          @NotNull @Size(max=1000) List<@NotNull UUID> cuotasSeleccionadas,
                          @Size(max=2000) String observacion, @NotNull @PositiveOrZero Long version) { }
    public record Reverse(@NotBlank @Size(max=1000) String motivo, @NotNull @PositiveOrZero Long version) { }
    public record Exempt(@NotNull UUID lineaId, @NotNull LocalDate desde, @NotNull LocalDate hasta,
                         @NotNull UUID motivoId, @Size(max=2000) String observacion) { }
    public record Annotate(@NotNull UUID motivoId, @Size(max=2000) String observacion,
                           @NotNull @PositiveOrZero Long version) { }
    public record Adjust(@NotNull String montoExigible, @NotNull UUID motivoId, @Size(max=2000) String observacion,
                         @NotNull @PositiveOrZero Long version) { }
    public record Preview(String montoRecibido, String montoAplicado, String montoSinAplicar, List<PreviewApplication> aplicaciones) { }
    public record PreviewApplication(UUID cuotaId, LocalDate fecha, String monto, String saldoRestante, String estadoResultante) { }
    public record Exemption(UUID id, UUID lineaId, LocalDate desde, LocalDate hasta, List<QuotaDto> cuotas) { }
}
