package com.tuctuc.cuotas.consulta;

import com.tuctuc.common.api.PageResponse;
import com.tuctuc.cuotas.QuotaDto;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cuotas")
public class QuotaReadController {
    private final QuotaQueries queries;
    public QuotaReadController(QuotaQueries queries) { this.queries = queries; }
    @GetMapping("/calendario") public QuotaViews.Calendar calendar(@RequestParam UUID lineaId, @RequestParam(required = false) String mes) { return queries.calendar(lineaId, mes); }
    @GetMapping("/flota") public PageResponse<QuotaViews.FleetLine> fleet(@RequestParam(required = false) String mes,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.fleet(mes, q, page, size);
    }
    @GetMapping("/pendientes") public PageResponse<QuotaDto> pending(@RequestParam(required = false) UUID lineaId,
            @RequestParam(required = false) UUID pilotoId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.pending(lineaId, pilotoId, page, size);
    }
    @GetMapping("/responsables") public PageResponse<QuotaViews.Responsible> responsible(@RequestParam UUID lineaId,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.responsible(lineaId, q, page, size);
    }
    @GetMapping("/{id}") public QuotaDto detail(@PathVariable UUID id) { return queries.requireDto(id); }
    @GetMapping("/{id}/aplicaciones") public PageResponse<QuotaViews.Application> applications(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) { return queries.applications(id, page, size); }
}
