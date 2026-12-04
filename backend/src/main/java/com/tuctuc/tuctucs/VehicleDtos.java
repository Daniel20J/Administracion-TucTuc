package com.tuctuc.tuctucs;

import jakarta.validation.constraints.*;
import java.util.UUID;

public final class VehicleDtos {
    private VehicleDtos() { }
    public record Create(@NotBlank @Size(max=16) String placa, @NotBlank @Size(max=80) String marca,
                         @NotBlank @Size(max=80) String modelo, @NotNull @Min(1886) @Max(2100) Integer anio,
                         @NotBlank @Size(max=40) String color, @NotNull UUID propietarioId) { }
    public record Update(@NotBlank @Size(max=16) String placa, @NotBlank @Size(max=80) String marca,
                         @NotBlank @Size(max=80) String modelo, @NotNull @Min(1886) @Max(2100) Integer anio,
                         @NotBlank @Size(max=40) String color, @NotNull @PositiveOrZero Long version) { }
    public record Activation(@NotNull Boolean activo, @NotBlank @Size(max=1000) String motivo,
                             @NotNull @PositiveOrZero Long version) { }
    public record Vehicle(UUID id, String placa, String marca, String modelo, int anio, String color,
                          UUID propietarioId, boolean activo, long version, UUID lineaId) { }
}
