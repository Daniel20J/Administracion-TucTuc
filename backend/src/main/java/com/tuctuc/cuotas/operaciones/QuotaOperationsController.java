package com.tuctuc.cuotas.operaciones;

import com.tuctuc.common.api.PageResponse;
import com.tuctuc.cuotas.QuotaDto;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cuotas")
public class QuotaOperationsController {
    private final QuotaOperations operations;
    private final PaymentQueries payments;
    public QuotaOperationsController(QuotaOperations operations,PaymentQueries payments){this.operations=operations;this.payments=payments;}
    @PostMapping("/pagos/simular") public QuotaOperationDtos.Preview simulate(@Valid @RequestBody QuotaOperationDtos.Payment request){return operations.simulate(request);}
    @PostMapping("/pagos") public ResponseEntity<PaymentDto> pay(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Payment request){var result=operations.pay(operation,request);return ResponseEntity.created(URI.create("/api/v1/cuotas/pagos/"+result.id())).body(result);}
    @GetMapping("/pagos/{id}") public PaymentDto get(@PathVariable UUID id){return payments.requireDto(id);}
    @GetMapping("/pagos") public PageResponse<PaymentDto> list(@RequestParam(required=false) UUID lineaId,@RequestParam(required=false) UUID pilotoId,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return payments.list(lineaId,pilotoId,page,size);}
    @PostMapping("/pagos/{id}/aplicar-anticipo") public PaymentDto advance(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Advance request){return operations.advance(id,operation,request);}
    @PostMapping("/pagos/{id}/revertir") public PaymentDto reverse(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Reverse request){return operations.reverse(id,operation,request);}
    @PostMapping("/exonerar") public ResponseEntity<QuotaOperationDtos.Exemption> exempt(@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Exempt request){var result=operations.exempt(operation,request);return ResponseEntity.created(URI.create("/api/v1/cuotas/exoneraciones/"+result.id())).body(result);}
    @GetMapping("/exoneraciones/{id}") public QuotaOperationDtos.Exemption exemption(@PathVariable UUID id){return operations.exemption(id);}
    @PatchMapping("/{id}") public QuotaDto annotate(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Annotate request){return operations.annotate(id,operation,request);}
    @PostMapping("/{id}/ajustar-monto") public QuotaDto adjust(@PathVariable UUID id,@RequestHeader("Idempotency-Key") UUID operation,@Valid @RequestBody QuotaOperationDtos.Adjust request){return operations.adjust(id,operation,request);}
}
