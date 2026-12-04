package com.tuctuc.common.idempotency;

import com.tuctuc.common.api.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Callers authorize before replay and retrieve the current scoped resource after the receipt. */
@Service
public class IdempotencyService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public IdempotencyService(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional
    public UUID execute(UUID actorId, UUID operationId, String operationType, Object request, Supplier<UUID> action) {
        if (operationId == null || operationId.version() != 7 || operationId.variant() != 2) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY", "Se requiere Idempotency-Key UUID v7");
        }
        String hash = digest(operationType + "\n" + json.writeValueAsString(request));
        int claimed = jdbc.update("""
                INSERT INTO tuctuc.idempotency_record(actor_id, operation_id, operation_type, request_hash)
                VALUES (?, ?, ?, ?) ON CONFLICT (actor_id, operation_id) DO NOTHING
                """, actorId, operationId, operationType, hash);
        if (claimed == 0) {
            var receipt = jdbc.queryForMap("""
                    SELECT request_hash, state, resource_id FROM tuctuc.idempotency_record
                    WHERE actor_id=? AND operation_id=? FOR UPDATE
                    """, actorId, operationId);
            if (!hash.equals(receipt.get("request_hash"))) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "La operación ya fue utilizada con otros datos");
            }
            if (!"COMPLETED".equals(receipt.get("state"))) {
                throw new ApiException(HttpStatus.CONFLICT, "OPERATION_IN_PROGRESS", "La operación sigue en curso; reintenta conservando su identificador");
            }
            return (UUID) receipt.get("resource_id");
        }
        UUID id = action.get();
        if (id == null) throw new IllegalStateException("An operation receipt requires a resource identifier");
        jdbc.update("""
                UPDATE tuctuc.idempotency_record SET state='COMPLETED', resource_id=?, response_status=200,
                  response_body=jsonb_build_object('id', CAST(? AS text)), completed_at=CURRENT_TIMESTAMP,
                  updated_at=CURRENT_TIMESTAMP, version=version+1
                WHERE actor_id=? AND operation_id=?
                """, id, id.toString(), actorId, operationId);
        return id;
    }

    private String digest(String input) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
