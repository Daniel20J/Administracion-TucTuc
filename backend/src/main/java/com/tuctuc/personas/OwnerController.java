package com.tuctuc.personas;

import com.tuctuc.common.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/propietarios")
public class OwnerController {
    private final PersonService people;
    public OwnerController(PersonService people){this.people=people;}
    @GetMapping public PageResponse<PersonDtos.Owner> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String q,@RequestParam(required=false) String sort){return people.owners(page,size,q,sort);}
    @GetMapping("/{id}") public PersonDtos.Owner get(@PathVariable UUID id){return people.owner(id);}
    @PostMapping public ResponseEntity<PersonDtos.Owner> create(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody PersonDtos.CreateOwner request){var result=people.createOwner(operation,request);return ResponseEntity.created(URI.create("/api/v1/propietarios/"+result.id())).body(result);}
    @PutMapping("/{id}") public PersonDtos.Owner update(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody PersonDtos.UpdateOwner request){return people.updateOwner(id,operation,request);}
}
