package com.tuctuc.lineas;

import com.tuctuc.common.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/lineas")
public class LineController {
    private final FleetService lines;
    public LineController(FleetService lines){this.lines=lines;}
    @GetMapping public PageResponse<LineDtos.Line> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String q,@RequestParam(required=false) String estado,@RequestParam(required=false) UUID propietarioId,@RequestParam(required=false) String sort){return lines.list(page,size,q,estado,propietarioId,sort);}
    @GetMapping("/estado-flota") public PageResponse<LineDtos.Line> fleet(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String q,@RequestParam(required=false) String estado,@RequestParam(required=false) UUID propietarioId,@RequestParam(required=false) String sort){return lines.list(page,size,q,estado,propietarioId,sort);}
    @GetMapping("/{id}") public LineDtos.Line get(@PathVariable UUID id){return lines.get(id);}
    @GetMapping("/{id}/historial") public LineDtos.History history(@PathVariable UUID id){return lines.history(id);}
    @PostMapping public ResponseEntity<LineDtos.Line> create(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.Create request){var result=lines.create(operation,request);return ResponseEntity.created(URI.create("/api/v1/lineas/"+result.id())).body(result);}
    @PutMapping("/{id}") public LineDtos.Line update(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.Update request){return lines.update(id,operation,request);}
    @PostMapping("/{id}/asignar-tuc-tuc") public LineDtos.Line assign(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.VehicleAssignment request){return lines.assignVehicle(id,operation,request);}
    @PostMapping("/{id}/desasignar-tuc-tuc") public LineDtos.Line unassign(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.Unassignment request){return lines.unassignVehicle(id,operation,request);}
    @PatchMapping("/{id}/estado") public LineDtos.Line state(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.ManualState request){return lines.state(id,operation,request);}
}
