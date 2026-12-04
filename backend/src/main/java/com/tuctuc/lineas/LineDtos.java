package com.tuctuc.lineas;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LineDtos {
    private LineDtos() { }
    public record Create(@NotBlank @Size(max=32) String numero, @NotNull UUID propietarioId, @Size(max=2000) String observacion) { }
    public record Update(@NotBlank @Size(max=32) String numero, @Size(max=2000) String observacion,
                         @NotNull @PositiveOrZero Long version) { }
    public record VehicleAssignment(@NotNull UUID tucTucId, @NotBlank @Size(max=1000) String motivo,
                                    @NotNull @PositiveOrZero Long version) { }
    public record PilotAssignment(@NotNull UUID lineaId, @NotBlank @Size(max=1000) String motivo,
                                  @NotNull @PositiveOrZero Long version) { }
    public record Unassignment(@NotBlank @Size(max=1000) String motivo, @NotNull @PositiveOrZero Long version) { }
    public record ManualState(@Pattern(regexp="VARADO|SIN_PERMISO") String causaManual,
                              @NotBlank @Size(max=1000) String motivo, @NotNull @PositiveOrZero Long version) { }
    public record PilotSummary(UUID id, String nombre, UUID usuarioId) { }
    public record VehicleSummary(UUID id, String placa, String marca, String modelo, boolean activo) { }
    public record Line(UUID id, String numero, UUID propietarioId, String observacion, long version,
                       PilotSummary piloto, VehicleSummary tucTuc, String estadoOperativo, List<String> causasEstado) { }
    public record AssignmentHistory(UUID id, UUID referenciaId, String referencia, Instant desde, Instant hasta, String motivo) { }
    public record StateHistory(UUID id, String estado, Instant desde, Instant hasta, String motivo, List<String> causasEstado) { }
    public record History(List<AssignmentHistory> asignacionesVehiculo, List<AssignmentHistory> asignacionesPiloto,
                          List<StateHistory> estados) { }
}
