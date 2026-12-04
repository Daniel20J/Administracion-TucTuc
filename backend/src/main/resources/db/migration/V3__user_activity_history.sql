-- Phase 2 prerequisite: honest activity coverage starts now, never at created_at.
-- This internal timeline has a composite key; it exposes no business UUID.
SET LOCAL search_path = tuctuc, public;
-- Prevent an account write slipping between the baseline snapshot and trigger
-- installation. Ordinary reads remain available during this additive upgrade.
LOCK TABLE tuctuc.usuario IN SHARE ROW EXCLUSIVE MODE;

CREATE TABLE tuctuc.usuario_estado_historial (
    usuario_id UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    activo BOOLEAN NOT NULL,
    desde TIMESTAMPTZ NOT NULL,
    hasta TIMESTAMPTZ,
    origen VARCHAR(10) NOT NULL,
    PRIMARY KEY (usuario_id, desde),
    CONSTRAINT usuario_estado_historial_period_valid CHECK (
        isfinite(desde) AND (hasta IS NULL OR (isfinite(hasta) AND hasta > desde))
    ),
    CONSTRAINT usuario_estado_historial_origin_valid CHECK (
        origen IN ('BASELINE', 'CREACION', 'CAMBIO')
    ),
    CONSTRAINT usuario_estado_historial_no_overlap EXCLUDE USING gist (
        usuario_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    )
);
CREATE UNIQUE INDEX usuario_estado_historial_current_idx
    ON tuctuc.usuario_estado_historial (usuario_id) WHERE hasta IS NULL;

-- A shared server instant identifies the beginning of reliable coverage for
-- every account already present. Current activity is not evidence of its past.
DO $baseline$
DECLARE
    inicio_cobertura TIMESTAMPTZ := clock_timestamp();
BEGIN
    INSERT INTO tuctuc.usuario_estado_historial (usuario_id, activo, desde, origen)
    SELECT id, activo, inicio_cobertura, 'BASELINE' FROM tuctuc.usuario;
END;
$baseline$;

CREATE FUNCTION tuctuc.guard_usuario_estado_historial() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $guard$
BEGIN
    -- Runtime writes originate only from the nested usuario capture trigger.
    -- A schema owner can replace triggers; this is not a privilege boundary
    -- against a DBA. The normal application has no history correction endpoint.
    IF TG_OP = 'DELETE' OR pg_trigger_depth() < 2 THEN
        RAISE EXCEPTION 'User activity history cannot be edited directly'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'UPDATE' AND (
        ROW(NEW.usuario_id, NEW.activo, NEW.desde, NEW.origen)
            IS DISTINCT FROM ROW(OLD.usuario_id, OLD.activo, OLD.desde, OLD.origen)
        OR OLD.hasta IS NOT NULL OR NEW.hasta IS NULL OR NEW.hasta <= OLD.desde
    ) THEN
        RAISE EXCEPTION 'Only an open user activity interval can be closed'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'INSERT' AND NEW.origen NOT IN ('CREACION', 'CAMBIO') THEN
        RAISE EXCEPTION 'Baseline user activity history is migration-only'
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$guard$;

CREATE TRIGGER usuario_estado_historial_guard
    BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.usuario_estado_historial
    FOR EACH ROW EXECUTE FUNCTION tuctuc.guard_usuario_estado_historial();

CREATE FUNCTION tuctuc.capture_usuario_activity() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $capture$
DECLARE
    instante TIMESTAMPTZ;
    previo_desde TIMESTAMPTZ;
    previo_activo BOOLEAN;
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.activo IS NOT DISTINCT FROM OLD.activo THEN
        RETURN NEW;
    END IF;

    instante := clock_timestamp();
    IF TG_OP = 'UPDATE' THEN
        SELECT desde, activo INTO previo_desde, previo_activo
        FROM tuctuc.usuario_estado_historial
        WHERE usuario_id = NEW.id AND hasta IS NULL FOR UPDATE;
        IF NOT FOUND OR previo_activo IS DISTINCT FROM OLD.activo THEN
            RAISE EXCEPTION 'Current user activity history is inconsistent'
                USING ERRCODE = '55000';
        END IF;
        -- Multiple state changes in one transaction still retain nonempty,
        -- contiguous intervals at PostgreSQL's microsecond precision.
        instante := greatest(instante, previo_desde + interval '1 microsecond');
        UPDATE tuctuc.usuario_estado_historial SET hasta = instante
        WHERE usuario_id = NEW.id AND desde = previo_desde;
    END IF;

    INSERT INTO tuctuc.usuario_estado_historial (usuario_id, activo, desde, origen)
    VALUES (NEW.id, NEW.activo, instante,
            CASE WHEN TG_OP = 'INSERT' THEN 'CREACION' ELSE 'CAMBIO' END);
    RETURN NEW;
END;
$capture$;

CREATE TRIGGER usuario_capture_activity
    AFTER INSERT OR UPDATE OF activo ON tuctuc.usuario
    FOR EACH ROW EXECUTE FUNCTION tuctuc.capture_usuario_activity();

REVOKE ALL ON TABLE tuctuc.usuario_estado_historial FROM PUBLIC;
REVOKE ALL ON FUNCTION tuctuc.capture_usuario_activity() FROM PUBLIC;
REVOKE ALL ON FUNCTION tuctuc.guard_usuario_estado_historial() FROM PUBLIC;

COMMENT ON TABLE tuctuc.usuario_estado_historial IS
    'Activity coverage [desde,hasta). Before the first interval the state is UNKNOWN, never inferred from usuario.activo or created_at.';
COMMENT ON COLUMN tuctuc.usuario_estado_historial.origen IS
    'BASELINE begins at migration time; CREACION and CAMBIO are captured by the usuario trigger. Contains no credentials.';
