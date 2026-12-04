package com.tuctuc.tuctucs;

import com.tuctuc.common.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/tuc-tucs")
public class VehicleController {
    private final VehicleService vehicles;
    public VehicleController(VehicleService vehicles){this.vehicles=vehicles;}
    @GetMapping public PageResponse<VehicleDtos.Vehicle> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String q,@RequestParam(required=false) Boolean activo,@RequestParam(required=false) UUID propietarioId,@RequestParam(required=false) String sort){return vehicles.list(page,size,q,activo,propietarioId,sort);}
    @GetMapping("/{id}") public VehicleDtos.Vehicle get(@PathVariable UUID id){return vehicles.get(id);}
    @PostMapping public ResponseEntity<VehicleDtos.Vehicle> create(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody VehicleDtos.Create request){var result=vehicles.create(operation,request);return ResponseEntity.created(URI.create("/api/v1/tuc-tucs/"+result.id())).body(result);}
    @PutMapping("/{id}") public VehicleDtos.Vehicle update(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody VehicleDtos.Update request){return vehicles.update(id,operation,request);}
    @PatchMapping("/{id}/activo") public VehicleDtos.Vehicle activation(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody VehicleDtos.Activation request){return vehicles.activation(id,operation,request);}
}
