-- Phase 0: technical infrastructure only. Business tables arrive in later phases.
-- UUIDs are supplied by applications; PostgreSQL 16 has no built-in UUID v7 generator.
CREATE SCHEMA IF NOT EXISTS tuctuc;

CREATE TABLE tuctuc.audit_log (
    id UUID PRIMARY KEY,
    actor_id UUID,
    entity_type VARCHAR(64) NOT NULL,
    entity_id UUID,
    action VARCHAR(64) NOT NULL,
    origin VARCHAR(16) NOT NULL,
    trace_id UUID NOT NULL,
    entity_version BIGINT,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT audit_entity_type_not_blank CHECK (btrim(entity_type) <> ''),
    CONSTRAINT audit_action_not_blank CHECK (btrim(action) <> ''),
    CONSTRAINT audit_origin_valid CHECK (origin IN ('WEB', 'OFFLINE', 'SYSTEM')),
    CONSTRAINT audit_actor_required CHECK (origin = 'SYSTEM' OR actor_id IS NOT NULL),
    CONSTRAINT audit_version_valid CHECK (entity_version IS NULL OR entity_version >= 0)
);

CREATE INDEX audit_entity_time_idx
    ON tuctuc.audit_log (entity_type, entity_id, occurred_at, id);
CREATE INDEX audit_actor_time_idx
    ON tuctuc.audit_log (actor_id, occurred_at, id) WHERE actor_id IS NOT NULL;
CREATE INDEX audit_trace_idx ON tuctuc.audit_log (trace_id);

-- Protect history even against accidental repository updates/deletes.
-- Database administrators remain responsible for role separation and backups.
CREATE FUNCTION tuctuc.reject_audit_mutation() RETURNS TRIGGER
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only'
        USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER audit_log_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_audit_mutation();

CREATE TABLE tuctuc.idempotency_record (
    actor_id UUID NOT NULL,
    operation_id UUID NOT NULL,
    operation_type VARCHAR(96) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'IN_PROGRESS',
    resource_id UUID,
    response_status SMALLINT,
    response_body JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (actor_id, operation_id),
    CONSTRAINT idempotency_operation_type_not_blank CHECK (btrim(operation_type) <> ''),
    CONSTRAINT idempotency_hash_valid CHECK (request_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT idempotency_state_valid CHECK (state IN ('IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT idempotency_version_valid CHECK (version >= 0),
    CONSTRAINT idempotency_response_object CHECK (
        response_body IS NULL OR jsonb_typeof(response_body) = 'object'
    ),
    CONSTRAINT idempotency_response_consistent CHECK (
        (state = 'IN_PROGRESS' AND response_status IS NULL
            AND response_body IS NULL AND completed_at IS NULL)
        OR
        (state = 'COMPLETED' AND response_status BETWEEN 200 AND 499
            AND response_status IS NOT NULL AND response_body IS NOT NULL
            AND completed_at IS NOT NULL)
    ),
    CONSTRAINT idempotency_timestamps_valid CHECK (
        updated_at >= created_at
        AND (completed_at IS NULL OR (completed_at >= created_at AND completed_at <= updated_at))
    )
);

COMMENT ON TABLE tuctuc.audit_log IS
    'Append-only metadata. No credentials, tokens, request bodies or private document contents.';
COMMENT ON COLUMN tuctuc.audit_log.actor_id IS
    'Logical authenticated actor; NULL for system events. User FK deferred until phase 1.';
COMMENT ON TABLE tuctuc.idempotency_record IS
    'Atomic operation receipt. Reauthorize before replay. No automatic financial TTL cleanup.';
COMMENT ON COLUMN tuctuc.idempotency_record.request_hash IS
    'Lowercase SHA-256 of canonical method, route, payload and relevant base version.';
COMMENT ON COLUMN tuctuc.idempotency_record.response_body IS
    'Minimal replay receipt only; never tokens, credentials or full private resource snapshots.';
