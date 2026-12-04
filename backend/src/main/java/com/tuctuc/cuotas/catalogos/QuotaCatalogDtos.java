package com.tuctuc.cuotas.catalogos;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class QuotaCatalogDtos {
    private QuotaCatalogDtos() { }

    public record SchemeDay(@Min(1) @Max(7) int diaSemana, @NotNull String monto) { }
    public record CreateScheme(@NotNull LocalDate vigenteDesde, LocalDate vigenteHasta,
                               @NotNull @Size(min = 7, max = 7) List<@NotNull @Valid SchemeDay> dias,
                               UUID reemplazaId, @PositiveOrZero Long versionReemplazada) { }
    public record Scheme(UUID id, UUID lineaId, LocalDate vigenteDesde, LocalDate vigenteHasta,
                         long version, List<SchemeDay> dias) { }
    public record CreateReason(@NotBlank @Size(max = 120) String nombre,
                               @NotNull Boolean exonera, @NotNull Boolean cuentaDiaTrabajado) { }
    public record UpdateReason(@NotBlank @Size(max = 120) String nombre,
                               @NotNull Boolean exonera, @NotNull Boolean cuentaDiaTrabajado,
                               @NotNull @PositiveOrZero Long version) { }
    public record ActivateReason(@NotNull Boolean activo, @NotNull @PositiveOrZero Long version) { }
    public record Reason(UUID id, String nombre, boolean exonera, boolean cuentaDiaTrabajado,
                         boolean activo, long version) { }
}
