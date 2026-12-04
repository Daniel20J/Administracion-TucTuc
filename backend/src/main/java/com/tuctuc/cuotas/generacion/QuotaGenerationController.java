package com.tuctuc.cuotas.generacion;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cuotas")
public class QuotaGenerationController {
    private final QuotaGenerationService service;
    public QuotaGenerationController(QuotaGenerationService service) { this.service = service; }
    @PostMapping("/generar") public ResponseEntity<QuotaGenerationDtos.Result> generate(@RequestHeader("Idempotency-Key") UUID operation,
            @Valid @RequestBody QuotaGenerationDtos.Request request) {
        var result = service.generate(operation, request);
        return ResponseEntity.created(URI.create("/api/v1/cuotas/generaciones/" + result.id())).body(result);
    }
    @GetMapping("/generaciones/{id}") public QuotaGenerationDtos.Result result(@PathVariable UUID id) { return service.result(id); }
}
