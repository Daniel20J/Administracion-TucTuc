package com.tuctuc.common.audit;

import com.tuctuc.common.ids.UuidGenerator;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AuditWriter {
    private final JdbcTemplate jdbc;
    private final UuidGenerator ids;

    public AuditWriter(JdbcTemplate jdbc, UuidGenerator ids) {
        this.jdbc = jdbc;
        this.ids = ids;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID actorId, String entityType, UUID entityId, String action, Long version) {
        jdbc.update("""
                INSERT INTO tuctuc.audit_log(id, actor_id, entity_type, entity_id, action, origin, trace_id, entity_version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, ids.newId(), actorId, entityType, entityId, action,
                actorId == null ? "SYSTEM" : "WEB", UUID.randomUUID(), version);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSystem(String entityType, UUID entityId, String action, Long version) {
        record(null, entityType, entityId, action, version);
    }
}
