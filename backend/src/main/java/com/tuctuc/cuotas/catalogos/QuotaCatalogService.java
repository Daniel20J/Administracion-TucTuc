package com.tuctuc.cuotas.catalogos;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.api.PageResponse;
import com.tuctuc.common.audit.AuditWriter;
import com.tuctuc.common.ids.UuidGenerator;
import com.tuctuc.common.idempotency.IdempotencyService;
import com.tuctuc.common.money.Amounts;
import com.tuctuc.common.security.*;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuotaCatalogService {
    private static final ZoneId GUATEMALA = ZoneId.of("America/Guatemala");
    private final QuotaCatalogRepository repository;
    private final CurrentActor actors;
    private final UserDirectory users;
    private final IdempotencyService receipts;
    private final AuditWriter audit;
    private final UuidGenerator ids;
    private final Clock clock;

    public QuotaCatalogService(QuotaCatalogRepository repository, CurrentActor actors, UserDirectory users,
                               IdempotencyService receipts, AuditWriter audit, UuidGenerator ids, Clock clock) {
        this.repository = repository; this.actors = actors; this.users = users;
        this.receipts = receipts; this.audit = audit; this.ids = ids; this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<QuotaCatalogDtos.Scheme> schemes(UUID line) {
        requireLine(line, actors.require(), false);
        return repository.schemes(line);
    }

    @Transactional
    public QuotaCatalogDtos.Scheme createScheme(UUID line, UUID operation, QuotaCatalogDtos.CreateScheme request) {
        var actor = writer(); requireLine(line, actor, false); validateDays(request);
        UUID id = receipts.execute(actor.userId(), operation, "POST:/lineas/" + line + "/esquemas-cuota", request, () -> {
            lockAndRevalidate(actor); requireLine(line, actor, true);
            if (!request.vigenteDesde().isAfter(LocalDate.now(clock.withZone(GUATEMALA)))) {
                throw invalid("La vigencia debe comenzar mañana o después en Guatemala");
            }
            if (request.reemplazaId() != null) {
                var previous = repository.scheme(request.reemplazaId(), true).orElseThrow(QuotaCatalogService::missing);
                if (!previous.lineaId().equals(line)) throw missing();
                if (previous.version() != request.versionReemplazada()) throw conflict();
                if (!previous.vigenteDesde().isBefore(request.vigenteDesde())
                        || (previous.vigenteHasta() != null && previous.vigenteHasta().isBefore(request.vigenteDesde()))) {
                    throw invalid("El esquema reemplazado debe comenzar antes y cubrir el inicio del nuevo esquema");
                }
                if (repository.closeScheme(previous.id(), request.vigenteDesde().minusDays(1), previous.version()) != 1) throw conflict();
                audit.record(actor.userId(), "cuota_esquema", previous.id(), "QUOTA_SCHEME_CLOSED", previous.version() + 1);
            }
            UUID created = ids.newId(); repository.insertScheme(created, line, request, actor.userId());
            audit.record(actor.userId(), "cuota_esquema", created, "QUOTA_SCHEME_CREATED", 0L); return created;
        });
        // Replays also wait for fleet changes and revalidate identity and ownership.
        lockAndRevalidate(actor); requireLine(line, actor, false);
        var result = repository.scheme(id, false).orElseThrow(QuotaCatalogService::missing);
        if (!result.lineaId().equals(line)) throw missing();
        return result;
    }

    @Transactional(readOnly = true)
    public PageResponse<QuotaCatalogDtos.Reason> reasons(String q, Boolean active, int page, int size) {
        return reasons(q, active, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<QuotaCatalogDtos.Reason> reasons(String q, Boolean active, Boolean exempts, int page, int size) {
        writer();
        if (page < 0 || size < 1 || size > 100 || (q != null && q.length() > 120)) throw invalid("La paginación o búsqueda no es válida");
        String search = q == null ? "" : q.trim();
        return PageResponse.of(repository.reasons(search, active, exempts, page, size), page, size, repository.reasonCount(search, active, exempts));
    }

    @Transactional
    public QuotaCatalogDtos.Reason createReason(UUID operation, QuotaCatalogDtos.CreateReason request) {
        var actor = actors.requireAdmin(); validateReason(request.nombre(), request.exonera(), request.cuentaDiaTrabajado());
        UUID id = receipts.execute(actor.userId(), operation, "POST:/motivos-no-entrega", request, () -> {
            lockAndRevalidate(actor); UUID created = ids.newId(); repository.insertReason(created, request);
            audit.record(actor.userId(), "motivo_no_entrega", created, "NON_DELIVERY_REASON_CREATED", 0L); return created;
        });
        lockAndRevalidate(actor); return reason(id);
    }

    @Transactional
    public QuotaCatalogDtos.Reason updateReason(UUID id, UUID operation, QuotaCatalogDtos.UpdateReason request) {
        var actor = actors.requireAdmin(); reason(id); validateReason(request.nombre(), request.exonera(), request.cuentaDiaTrabajado());
        if (request.version() == null || request.version() < 0) throw invalid("La versión no es válida");
        UUID result = receipts.execute(actor.userId(), operation, "PUT:/motivos-no-entrega/" + id, request, () -> {
            lockAndRevalidate(actor); var current = repository.reason(id, true).orElseThrow(QuotaCatalogService::missing);
            if (current.version() != request.version() || repository.updateReason(id, request) != 1) throw conflict();
            audit.record(actor.userId(), "motivo_no_entrega", id, "NON_DELIVERY_REASON_UPDATED", request.version() + 1); return id;
        });
        lockAndRevalidate(actor); return reason(result);
    }

    @Transactional
    public QuotaCatalogDtos.Reason activateReason(UUID id, UUID operation, QuotaCatalogDtos.ActivateReason request) {
        var actor = actors.requireAdmin(); reason(id);
        if (request.activo() == null || request.version() == null || request.version() < 0) throw invalid("El estado o versión no es válido");
        UUID result = receipts.execute(actor.userId(), operation, "PATCH:/motivos-no-entrega/" + id + "/activo", request, () -> {
            lockAndRevalidate(actor); var current = repository.reason(id, true).orElseThrow(QuotaCatalogService::missing);
            if (current.version() != request.version()) throw conflict();
            if (current.activo() != request.activo()) {
                if (repository.activateReason(id, request.activo(), request.version()) != 1) throw conflict();
                audit.record(actor.userId(), "motivo_no_entrega", id, request.activo() ? "NON_DELIVERY_REASON_ENABLED" : "NON_DELIVERY_REASON_DISABLED", request.version() + 1);
            }
            return id;
        });
        lockAndRevalidate(actor); return reason(result);
    }

    private QuotaCatalogDtos.Reason reason(UUID id) { return repository.reason(id, false).orElseThrow(QuotaCatalogService::missing); }
    private AccessActor writer() {
        var actor = actors.require(); if (actor.role() == Role.PILOTO) throw forbidden(); return actor;
    }
    private void lockAndRevalidate(AccessActor actor) {
        repository.lockFleet(); users.requireActive(actor.userId(), actor.role());
    }
    private void requireLine(UUID line, AccessActor actor, boolean lock) {
        if (line == null || !repository.lineVisible(line, actor, lock)) throw missing();
    }
    private static void validateDays(QuotaCatalogDtos.CreateScheme request) {
        if (request == null || request.vigenteDesde() == null || request.dias() == null || request.dias().size() != 7
                || (request.vigenteHasta() != null && request.vigenteHasta().isBefore(request.vigenteDesde()))
                || ((request.reemplazaId() == null) != (request.versionReemplazada() == null))
                || (request.versionReemplazada() != null && request.versionReemplazada() < 0)) throw invalid("La vigencia o el reemplazo del esquema no es válido");
        var seen = new HashSet<Integer>();
        for (var day : request.dias()) {
            if (day == null || day.diaSemana() < 1 || day.diaSemana() > 7 || !seen.add(day.diaSemana())) throw invalid("Incluye exactamente los siete días de la semana sin repetir");
            Amounts.parseNonNegative(day.monto());
        }
    }
    private static void validateReason(String name, Boolean exempts, Boolean counts) {
        if (name == null || name.trim().isEmpty() || name.length() > 120 || exempts == null || counts == null) throw invalid("Completa el nombre y las opciones del motivo");
    }
    private static ApiException invalid(String message) { return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message); }
    private static ApiException missing() { return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Registro no encontrado"); }
    private static ApiException forbidden() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Acceso denegado"); }
    private static ApiException conflict() { return new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "El registro cambió; vuelve a consultar su versión"); }
}
