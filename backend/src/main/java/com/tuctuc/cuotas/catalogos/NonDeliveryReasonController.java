package com.tuctuc.cuotas.catalogos;

import com.tuctuc.common.api.PageResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/motivos-no-entrega")
public class NonDeliveryReasonController {
    private final QuotaCatalogService service;
    public NonDeliveryReasonController(QuotaCatalogService service) { this.service = service; }
    @GetMapping public PageResponse<QuotaCatalogDtos.Reason> list(@RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean activo, @RequestParam(required = false) Boolean exonera,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) { return service.reasons(q, activo, exonera, page, size); }
    @PostMapping public ResponseEntity<QuotaCatalogDtos.Reason> create(@RequestHeader("Idempotency-Key") UUID operation,
            @Valid @RequestBody QuotaCatalogDtos.CreateReason request) {
        var result = service.createReason(operation, request);
        return ResponseEntity.created(URI.create("/api/v1/motivos-no-entrega")).body(result);
    }
    @PutMapping("/{id}") public QuotaCatalogDtos.Reason update(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID operation, @Valid @RequestBody QuotaCatalogDtos.UpdateReason request) {
        return service.updateReason(id, operation, request);
    }
    @PatchMapping("/{id}/activo") public QuotaCatalogDtos.Reason activate(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID operation, @Valid @RequestBody QuotaCatalogDtos.ActivateReason request) {
        return service.activateReason(id, operation, request);
    }
}
