package com.tuctuc.personas;

import com.tuctuc.common.api.PageResponse;
import com.tuctuc.lineas.FleetService;
import com.tuctuc.lineas.LineDtos;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/pilotos")
public class PilotController {
    private final PersonService people;
    private final FleetService fleet;
    public PilotController(PersonService people,FleetService fleet){this.people=people;this.fleet=fleet;}
    @GetMapping public PageResponse<PersonDtos.Pilot> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String q,@RequestParam(required=false) String sort){return people.pilots(page,size,q,sort);}
    @GetMapping("/{id}") public PersonDtos.Pilot get(@PathVariable UUID id){return people.pilot(id);}
    @PostMapping public ResponseEntity<PersonDtos.Pilot> create(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody PersonDtos.CreatePilot request){var result=people.createPilot(operation,request);return ResponseEntity.created(URI.create("/api/v1/pilotos/"+result.id())).body(result);}
    @PutMapping("/{id}") public PersonDtos.Pilot update(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody PersonDtos.UpdatePilot request){return people.updatePilot(id,operation,request);}
    @PostMapping("/{id}/asignar") public PersonDtos.Pilot assign(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.PilotAssignment request){return people.pilot(fleet.assignPilot(id,operation,request));}
    @PostMapping("/{id}/desasignar") public PersonDtos.Pilot unassign(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody LineDtos.Unassignment request){return people.pilot(fleet.unassignPilot(id,operation,request));}
}
