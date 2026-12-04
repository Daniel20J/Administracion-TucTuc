package com.tuctuc.personas;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.UUID;

public final class PersonDtos {
    private PersonDtos() { }
    public record CreateOwner(@NotNull UUID usuarioId, @NotBlank @Size(max=160) String nombre, @Size(max=32) String telefono) { }
    public record UpdateOwner(@NotBlank @Size(max=160) String nombre, @Size(max=32) String telefono, @NotNull @PositiveOrZero Long version) { }
    public record Owner(UUID id, UUID usuarioId, String nombre, String telefono, long version) { }
    public record CreatePilot(@NotNull UUID usuarioId, @NotBlank @Size(max=160) String nombre,
                              @Size(max=32) String telefono, @NotBlank @Size(max=40) String licencia,
                              @NotNull @PastOrPresent LocalDate fechaIngreso) { }
    public record UpdatePilot(@NotBlank @Size(max=160) String nombre, @Size(max=32) String telefono,
                              @NotBlank @Size(max=40) String licencia, @NotNull @PastOrPresent LocalDate fechaIngreso,
                              @NotNull @PositiveOrZero Long version) { }
    public record Pilot(UUID id, UUID usuarioId, String nombre, String telefono, String licencia,
                        LocalDate fechaIngreso, boolean activo, long version, UUID lineaId) { }
}
