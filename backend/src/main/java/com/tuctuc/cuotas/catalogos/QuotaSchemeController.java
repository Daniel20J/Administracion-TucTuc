package com.tuctuc.cuotas.catalogos;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/lineas/{lineaId}/esquemas-cuota")
public class QuotaSchemeController {
    private final QuotaCatalogService service;
    public QuotaSchemeController(QuotaCatalogService service) { this.service = service; }
    @GetMapping public List<QuotaCatalogDtos.Scheme> list(@PathVariable UUID lineaId) { return service.schemes(lineaId); }
    @PostMapping public ResponseEntity<QuotaCatalogDtos.Scheme> create(@PathVariable UUID lineaId,
            @RequestHeader("Idempotency-Key") UUID operation, @Valid @RequestBody QuotaCatalogDtos.CreateScheme request) {
        var result = service.createScheme(lineaId, operation, request);
        return ResponseEntity.created(URI.create("/api/v1/lineas/" + lineaId + "/esquemas-cuota")).body(result);
    }
}
