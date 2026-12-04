package com.tuctuc.cuotas;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.security.AccessActor;
import com.tuctuc.common.security.CurrentActor;
import com.tuctuc.common.security.Role;
import com.tuctuc.common.security.UserDirectory;
import com.tuctuc.lineas.FleetAccess;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Shared quota authorization. Alias arguments are service constants, never client input. */
@Component
public class QuotaScope {
    private final CurrentActor current;
    private final UserDirectory users;
    private final FleetAccess fleet;
    private final JdbcTemplate jdbc;

    public QuotaScope(CurrentActor current, UserDirectory users, FleetAccess fleet, JdbcTemplate jdbc) {
        this.current = current; this.users = users; this.fleet = fleet; this.jdbc = jdbc;
    }

    public AccessActor actor() { return current.require(); }
    public AccessActor requireAdmin() { return current.requireAdmin(); }
    public AccessActor requireWriter() {
        var actor = actor();
        if (actor.role() == Role.PILOTO) throw forbidden();
        return actor;
    }
    /** Caller must already hold advisory 74012001, before any account row lock. */
    public void revalidateActor(AccessActor actor) { users.requireActive(actor.userId(), actor.role()); }

    public String lineClause(AccessActor actor, List<Object> args, String lineAlias) {
        return fleet.lineScope(actor, args, lineAlias);
    }
    public String quotaClause(AccessActor actor, List<Object> args, String quotaAlias, String lineAlias) {
        String clause = lineClause(actor, args, lineAlias);
        if (actor.role() == Role.PILOTO) {
            args.add(actor.userId());
            clause += " AND EXISTS (SELECT 1 FROM tuctuc.piloto own_p WHERE own_p.id=" + quotaAlias + ".piloto_id AND own_p.usuario_id=?)";
        }
        return clause;
    }
    public String paymentClause(AccessActor actor, List<Object> args, String paymentAlias, String lineAlias) {
        return quotaClause(actor, args, paymentAlias, lineAlias);
    }
    public void requireLine(UUID id, AccessActor actor) {
        var args = new ArrayList<Object>();
        String clause = lineClause(actor, args, "l"); args.add(id);
        if (id == null || jdbc.queryForObject("SELECT count(*) FROM tuctuc.linea l WHERE " + clause + " AND l.id=?", Long.class, args.toArray()) == 0) throw missing();
    }
    public void requireQuota(UUID id, AccessActor actor) {
        var args = new ArrayList<Object>();
        String clause = quotaClause(actor, args, "q", "l"); args.add(id);
        if (id == null || jdbc.queryForObject("SELECT count(*) FROM tuctuc.cuota_diaria q JOIN tuctuc.linea l ON l.id=q.linea_id WHERE " + clause + " AND q.id=?", Long.class, args.toArray()) == 0) throw missing();
    }
    public void requirePayment(UUID id, AccessActor actor) {
        var args = new ArrayList<Object>();
        String clause = paymentClause(actor, args, "p", "l"); args.add(id);
        if (id == null || jdbc.queryForObject("SELECT count(*) FROM tuctuc.pago_cuota p JOIN tuctuc.linea l ON l.id=p.linea_id WHERE " + clause + " AND p.id=?", Long.class, args.toArray()) == 0) throw missing();
    }
    public static ApiException missing() { return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Registro no encontrado"); }
    public static ApiException forbidden() { return new ApiException(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "Acceso denegado"); }
}
