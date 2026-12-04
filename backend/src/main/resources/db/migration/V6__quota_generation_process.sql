-- Operational metadata only. Baseline starts at deployment; no business seeds.
SET LOCAL search_path = tuctuc, public;

CREATE TABLE tuctuc.cuota_generacion_cursor (
    proceso VARCHAR(32) PRIMARY KEY CHECK (proceso = 'CUOTAS_DIARIAS'),
    cobertura_desde TIMESTAMPTZ NOT NULL CHECK (isfinite(cobertura_desde)),
    ultima_fecha DATE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    CONSTRAINT cuota_generacion_cursor_coverage_valid CHECK (
        ultima_fecha IS NULL OR (isfinite(ultima_fecha)
            AND ((ultima_fecha + TIME '00:05') AT TIME ZONE 'America/Guatemala') >= cobertura_desde)
    ),
    CONSTRAINT cuota_generacion_cursor_timestamps_valid CHECK (isfinite(updated_at) AND updated_at >= cobertura_desde)
);
WITH baseline AS (SELECT clock_timestamp() AS instante)
INSERT INTO tuctuc.cuota_generacion_cursor(proceso,cobertura_desde,updated_at)
SELECT 'CUOTAS_DIARIAS',instante,instante FROM baseline;

CREATE TABLE tuctuc.cuota_generacion_ejecucion (
    id UUID PRIMARY KEY,
    fecha DATE NOT NULL CHECK (isfinite(fecha)),
    estado VARCHAR(8) NOT NULL CHECK (estado IN ('EXITO','FALLO')),
    generadas INTEGER NOT NULL DEFAULT 0 CHECK (generadas >= 0),
    omitidas INTEGER NOT NULL DEFAULT 0 CHECK (omitidas >= 0),
    no_evaluables INTEGER NOT NULL DEFAULT 0 CHECK (no_evaluables >= 0),
    error_codigo VARCHAR(64),
    inicio TIMESTAMPTZ NOT NULL,
    fin TIMESTAMPTZ NOT NULL,
    CONSTRAINT cuota_generacion_ejecucion_timestamps_valid CHECK (isfinite(inicio) AND isfinite(fin) AND fin >= inicio),
    CONSTRAINT cuota_generacion_ejecucion_result_valid CHECK (
        (estado='EXITO' AND error_codigo IS NULL)
        OR (estado='FALLO' AND error_codigo IS NOT NULL
            AND error_codigo ~ '^[A-Za-z][A-Za-z0-9_]{0,63}$'
            AND generadas=0 AND omitidas=0 AND no_evaluables=0)
    )
);
CREATE UNIQUE INDEX cuota_generacion_ejecucion_success_unique
    ON tuctuc.cuota_generacion_ejecucion(fecha) WHERE estado='EXITO';
CREATE INDEX cuota_generacion_ejecucion_date_idx ON tuctuc.cuota_generacion_ejecucion(fecha, inicio DESC, id);

CREATE TABLE tuctuc.cuota_generacion_lote (
    id UUID PRIMARY KEY,
    hasta DATE NOT NULL CHECK (isfinite(hasta)),
    desde DATE,
    registrado_por UUID REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP CHECK (isfinite(created_at)),
    ultima_fecha DATE,
    fechas_procesadas INTEGER NOT NULL DEFAULT 0 CHECK (fechas_procesadas BETWEEN 0 AND 366),
    generadas INTEGER NOT NULL DEFAULT 0 CHECK (generadas >= 0),
    omitidas INTEGER NOT NULL DEFAULT 0 CHECK (omitidas >= 0),
    no_evaluables INTEGER NOT NULL DEFAULT 0 CHECK (no_evaluables >= 0),
    CONSTRAINT cuota_generacion_lote_range_valid CHECK (
        (fechas_procesadas=0 AND desde IS NULL AND ultima_fecha IS NULL
            AND generadas=0 AND omitidas=0 AND no_evaluables=0)
        OR (fechas_procesadas>0 AND desde IS NOT NULL AND ultima_fecha IS NOT NULL
            AND isfinite(desde) AND isfinite(ultima_fecha)
            AND desde<=ultima_fecha AND ultima_fecha<=hasta
            AND fechas_procesadas=ultima_fecha-desde+1)
    )
);
CREATE INDEX cuota_generacion_lote_actor_date_idx ON tuctuc.cuota_generacion_lote(registrado_por, created_at DESC, id);

CREATE FUNCTION tuctuc.guard_quota_generation_cursor() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $cursor$
BEGIN
    IF ROW(NEW.proceso,NEW.cobertura_desde) IS DISTINCT FROM ROW(OLD.proceso,OLD.cobertura_desde)
        OR (OLD.ultima_fecha IS NOT NULL AND (NEW.ultima_fecha IS NULL OR NEW.ultima_fecha<OLD.ultima_fecha)) THEN
        RAISE EXCEPTION 'Generation coverage is immutable and progress cannot move backwards' USING ERRCODE='55000';
    END IF;
    RETURN NEW;
END;
$cursor$;
CREATE TRIGGER a_cuota_generacion_cursor_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.cuota_generacion_cursor
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER a_cuota_generacion_ejecucion_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.cuota_generacion_ejecucion
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER a_cuota_generacion_lote_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.cuota_generacion_lote
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER cuota_generacion_cursor_context BEFORE UPDATE ON tuctuc.cuota_generacion_cursor
    FOR EACH ROW EXECUTE FUNCTION tuctuc.guard_quota_generation_cursor();
CREATE TRIGGER cuota_generacion_cursor_no_delete BEFORE DELETE OR TRUNCATE ON tuctuc.cuota_generacion_cursor
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER cuota_generacion_ejecucion_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.cuota_generacion_ejecucion
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER cuota_generacion_lote_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.cuota_generacion_lote
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();

COMMENT ON TABLE tuctuc.cuota_generacion_cursor IS
    'Single technical cursor, coverage begins at V6 deployment. Progress records processed dates even when no quota is generated. Never inferred from MAX(cuota.fecha).';
COMMENT ON TABLE tuctuc.cuota_generacion_ejecucion IS
    'Final append-only daily results. One EXITO per date; FALLO attempts after business rollback record safe codes and zero committed effects, never SQL/messages.';
COMMENT ON TABLE tuctuc.cuota_generacion_lote IS
    'Final immutable result for manual atomic batches, maximum366 processed dates. Empty result has no from/last date or financial counters. SYSTEM may have no user actor.';
