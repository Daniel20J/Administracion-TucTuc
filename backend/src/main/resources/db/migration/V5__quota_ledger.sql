-- Phase 2 ledger. No generated quotas, payments, reasons or other seed data.
SET LOCAL search_path = tuctuc, public;

CREATE TABLE tuctuc.cuota_exoneracion_lote (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    desde DATE NOT NULL,
    hasta DATE NOT NULL,
    motivo_id UUID NOT NULL REFERENCES tuctuc.motivo_no_entrega(id) ON DELETE RESTRICT,
    motivo_nombre VARCHAR(120) NOT NULL,
    motivo_exonera BOOLEAN NOT NULL CHECK (motivo_exonera),
    motivo_cuenta_dia_trabajado BOOLEAN NOT NULL,
    observacion VARCHAR(2000),
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT cuota_exoneracion_lote_range_valid CHECK (
        isfinite(desde) AND isfinite(hasta) AND hasta >= desde AND hasta - desde <= 365
    ),
    CONSTRAINT cuota_exoneracion_lote_name_valid CHECK (motivo_nombre = btrim(motivo_nombre) AND motivo_nombre <> '')
);
CREATE INDEX cuota_exoneracion_lote_line_date_idx ON tuctuc.cuota_exoneracion_lote(linea_id, desde, id);
CREATE INDEX cuota_exoneracion_lote_reason_idx ON tuctuc.cuota_exoneracion_lote(motivo_id);
CREATE INDEX cuota_exoneracion_lote_actor_idx ON tuctuc.cuota_exoneracion_lote(registrado_por);

CREATE TABLE tuctuc.cuota_diaria (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    piloto_id UUID NOT NULL REFERENCES tuctuc.piloto(id) ON DELETE RESTRICT,
    tuc_tuc_id UUID NOT NULL REFERENCES tuctuc.tuc_tuc(id) ON DELETE RESTRICT,
    asignacion_piloto_id UUID NOT NULL REFERENCES tuctuc.asignacion_piloto(id) ON DELETE RESTRICT,
    linea_tuc_tuc_id UUID NOT NULL REFERENCES tuctuc.linea_tuc_tuc(id) ON DELETE RESTRICT,
    esquema_id UUID NOT NULL REFERENCES tuctuc.cuota_esquema(id) ON DELETE RESTRICT,
    fecha DATE NOT NULL,
    corte_at TIMESTAMPTZ NOT NULL,
    monto_esperado NUMERIC(12,2) NOT NULL,
    monto_exigible NUMERIC(12,2) NOT NULL,
    monto_pagado NUMERIC(12,2) NOT NULL DEFAULT 0,
    estado VARCHAR(16) NOT NULL DEFAULT 'PENDIENTE',
    fecha_cubierta DATE,
    motivo_id UUID REFERENCES tuctuc.motivo_no_entrega(id) ON DELETE RESTRICT,
    motivo_nombre VARCHAR(120),
    motivo_exonera BOOLEAN,
    motivo_cuenta_dia_trabajado BOOLEAN,
    observacion VARCHAR(2000),
    exoneracion_lote_id UUID REFERENCES tuctuc.cuota_exoneracion_lote(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT cuota_diaria_line_date_unique UNIQUE (linea_id, fecha),
    CONSTRAINT cuota_diaria_date_valid CHECK (
        isfinite(fecha) AND isfinite(corte_at)
        AND (corte_at AT TIME ZONE 'America/Guatemala')::date = fecha
        AND (fecha_cubierta IS NULL OR (isfinite(fecha_cubierta) AND fecha_cubierta >= fecha))
    ),
    CONSTRAINT cuota_diaria_money_valid CHECK (
        monto_esperado > 0 AND monto_esperado <= 9999999999.99
        AND monto_exigible >= 0 AND monto_exigible <= monto_esperado
        AND monto_pagado >= 0 AND monto_pagado <= monto_exigible
    ),
    CONSTRAINT cuota_diaria_state_valid CHECK (
        (estado = 'PENDIENTE' AND monto_exigible > 0 AND monto_pagado = 0 AND fecha_cubierta IS NULL)
        OR (estado = 'PARCIAL' AND monto_pagado > 0 AND monto_pagado < monto_exigible AND fecha_cubierta IS NULL)
        OR (estado = 'ENTREGADA' AND monto_exigible > 0 AND monto_pagado = monto_exigible AND fecha_cubierta IS NOT NULL)
        OR (estado = 'EXONERADA' AND monto_exigible = 0 AND monto_pagado = 0
            AND fecha_cubierta IS NULL AND motivo_id IS NOT NULL AND motivo_exonera IS TRUE)
    ),
    CONSTRAINT cuota_diaria_reason_snapshot_valid CHECK (
        (motivo_id IS NULL AND motivo_nombre IS NULL AND motivo_exonera IS NULL AND motivo_cuenta_dia_trabajado IS NULL)
        OR (motivo_id IS NOT NULL AND motivo_nombre IS NOT NULL AND motivo_nombre = btrim(motivo_nombre)
            AND motivo_nombre <> '' AND motivo_exonera IS NOT NULL AND motivo_cuenta_dia_trabajado IS NOT NULL)
    ),
    CONSTRAINT cuota_diaria_exoneration_batch_valid CHECK (exoneracion_lote_id IS NULL OR estado = 'EXONERADA'),
    CONSTRAINT cuota_diaria_version_valid CHECK (version >= 0),
    CONSTRAINT cuota_diaria_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE INDEX cuota_diaria_pilot_date_idx ON tuctuc.cuota_diaria(piloto_id, linea_id, fecha, id);
CREATE INDEX cuota_diaria_pending_idx ON tuctuc.cuota_diaria(linea_id, piloto_id, fecha, id)
    WHERE estado IN ('PENDIENTE', 'PARCIAL');
CREATE INDEX cuota_diaria_vehicle_idx ON tuctuc.cuota_diaria(tuc_tuc_id, fecha);
CREATE INDEX cuota_diaria_pilot_assignment_idx ON tuctuc.cuota_diaria(asignacion_piloto_id);
CREATE INDEX cuota_diaria_vehicle_assignment_idx ON tuctuc.cuota_diaria(linea_tuc_tuc_id);
CREATE INDEX cuota_diaria_scheme_idx ON tuctuc.cuota_diaria(esquema_id);
CREATE INDEX cuota_diaria_reason_idx ON tuctuc.cuota_diaria(motivo_id) WHERE motivo_id IS NOT NULL;
CREATE INDEX cuota_diaria_batch_idx ON tuctuc.cuota_diaria(exoneracion_lote_id) WHERE exoneracion_lote_id IS NOT NULL;

CREATE TABLE tuctuc.pago_cuota (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    piloto_id UUID NOT NULL REFERENCES tuctuc.piloto(id) ON DELETE RESTRICT,
    fecha_pago DATE NOT NULL CHECK (isfinite(fecha_pago)),
    monto_recibido NUMERIC(12,2) NOT NULL CHECK (monto_recibido > 0 AND monto_recibido <= 9999999999.99),
    monto_sin_aplicar NUMERIC(12,2) NOT NULL CHECK (monto_sin_aplicar >= 0 AND monto_sin_aplicar <= monto_recibido),
    metodo VARCHAR(16) NOT NULL CHECK (metodo IN ('EFECTIVO', 'TRANSFERENCIA')),
    estado VARCHAR(16) NOT NULL DEFAULT 'CONFIRMADO' CHECK (estado IN ('CONFIRMADO', 'REVERTIDO')),
    recibido_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    observacion VARCHAR(2000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    revertido_por UUID REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    motivo_reversion VARCHAR(1000),
    revertido_en TIMESTAMPTZ,
    CONSTRAINT pago_cuota_reversal_valid CHECK (
        (estado = 'CONFIRMADO' AND revertido_por IS NULL AND motivo_reversion IS NULL AND revertido_en IS NULL)
        OR (estado = 'REVERTIDO' AND monto_sin_aplicar = 0 AND revertido_por IS NOT NULL
            AND motivo_reversion IS NOT NULL AND btrim(motivo_reversion) <> ''
            AND revertido_en IS NOT NULL AND isfinite(revertido_en) AND revertido_en >= created_at)
    ),
    CONSTRAINT pago_cuota_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE INDEX pago_cuota_line_pilot_date_idx ON tuctuc.pago_cuota(linea_id, piloto_id, fecha_pago DESC, id);
CREATE INDEX pago_cuota_pilot_idx ON tuctuc.pago_cuota(piloto_id, id);
CREATE INDEX pago_cuota_advance_idx ON tuctuc.pago_cuota(linea_id, piloto_id, fecha_pago, id)
    WHERE estado = 'CONFIRMADO' AND monto_sin_aplicar > 0;
CREATE INDEX pago_cuota_receiver_idx ON tuctuc.pago_cuota(recibido_por);
CREATE INDEX pago_cuota_reverser_idx ON tuctuc.pago_cuota(revertido_por) WHERE revertido_por IS NOT NULL;

CREATE TABLE tuctuc.pago_cuota_aplicacion (
    id UUID PRIMARY KEY,
    pago_id UUID NOT NULL REFERENCES tuctuc.pago_cuota(id) ON DELETE RESTRICT,
    cuota_id UUID NOT NULL REFERENCES tuctuc.cuota_diaria(id) ON DELETE RESTRICT,
    monto NUMERIC(12,2) NOT NULL CHECK (monto > 0 AND monto <= 9999999999.99),
    origen VARCHAR(8) NOT NULL CHECK (origen IN ('PAGO', 'ANTICIPO')),
    aplicado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    aplicado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP CHECK (isfinite(aplicado_en)),
    fecha_aplicacion DATE NOT NULL CHECK (isfinite(fecha_aplicacion)),
    operation_id UUID NOT NULL,
    observacion VARCHAR(2000),
    CONSTRAINT pago_cuota_aplicacion_operation_unique UNIQUE (pago_id, cuota_id, operation_id)
);
CREATE INDEX pago_cuota_aplicacion_quota_idx ON tuctuc.pago_cuota_aplicacion(cuota_id, fecha_aplicacion, id);
CREATE INDEX pago_cuota_aplicacion_actor_idx ON tuctuc.pago_cuota_aplicacion(aplicado_por);

CREATE TABLE tuctuc.cuota_ajuste (
    id UUID PRIMARY KEY,
    cuota_id UUID NOT NULL REFERENCES tuctuc.cuota_diaria(id) ON DELETE RESTRICT,
    monto_exigible_anterior NUMERIC(12,2) NOT NULL CHECK (monto_exigible_anterior >= 0 AND monto_exigible_anterior <= 9999999999.99),
    monto_exigible_nuevo NUMERIC(12,2) NOT NULL CHECK (monto_exigible_nuevo >= 0 AND monto_exigible_nuevo <= 9999999999.99),
    motivo_id UUID NOT NULL REFERENCES tuctuc.motivo_no_entrega(id) ON DELETE RESTRICT,
    motivo_nombre VARCHAR(120) NOT NULL CHECK (motivo_nombre = btrim(motivo_nombre) AND motivo_nombre <> ''),
    motivo_exonera BOOLEAN NOT NULL CHECK (motivo_exonera),
    motivo_cuenta_dia_trabajado BOOLEAN NOT NULL,
    observacion VARCHAR(2000),
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    registrado_en TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP CHECK (isfinite(registrado_en)),
    operation_id UUID NOT NULL,
    version_anterior BIGINT NOT NULL CHECK (version_anterior >= 0),
    version_nueva BIGINT NOT NULL,
    CONSTRAINT cuota_ajuste_version_valid CHECK (version_nueva = version_anterior + 1),
    CONSTRAINT cuota_ajuste_operation_unique UNIQUE (cuota_id, operation_id),
    CONSTRAINT cuota_ajuste_version_unique UNIQUE (cuota_id, version_nueva)
);
CREATE INDEX cuota_ajuste_reason_idx ON tuctuc.cuota_ajuste(motivo_id);
CREATE INDEX cuota_ajuste_actor_idx ON tuctuc.cuota_ajuste(registrado_por);

-- All writers, including accidental direct SQL, acquire the same lock BEFORE
-- row locks. This prevents write skew in deferred cross-row ledger sums and
-- shares the established service/fleet lock order (74012001).
CREATE FUNCTION tuctuc.lock_quota_ledger() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $lock$
BEGIN
    PERFORM pg_advisory_xact_lock(74012001);
    RETURN NULL;
END;
$lock$;
CREATE TRIGGER a_cuota_diaria_ledger_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.cuota_diaria
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER a_pago_cuota_ledger_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.pago_cuota
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER a_pago_aplicacion_ledger_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.pago_cuota_aplicacion
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();
CREATE TRIGGER a_cuota_ajuste_ledger_lock BEFORE INSERT OR UPDATE OR DELETE ON tuctuc.cuota_ajuste
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.lock_quota_ledger();

CREATE FUNCTION tuctuc.reject_quota_ledger_mutation() RETURNS trigger
LANGUAGE plpgsql AS $immutable$
BEGIN
    RAISE EXCEPTION 'Confirmed quota ledger records are immutable; use an explicit reversal or adjustment'
        USING ERRCODE = '55000';
END;
$immutable$;
CREATE TRIGGER cuota_diaria_no_delete BEFORE DELETE OR TRUNCATE ON tuctuc.cuota_diaria
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER pago_cuota_no_delete BEFORE DELETE OR TRUNCATE ON tuctuc.pago_cuota
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER pago_cuota_aplicacion_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.pago_cuota_aplicacion
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER cuota_ajuste_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.cuota_ajuste
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();
CREATE TRIGGER cuota_exoneracion_lote_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON tuctuc.cuota_exoneracion_lote
    FOR EACH STATEMENT EXECUTE FUNCTION tuctuc.reject_quota_ledger_mutation();

CREATE FUNCTION tuctuc.guard_quota_context() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $quota$
BEGIN
    IF TG_OP = 'UPDATE' AND ROW(NEW.id,NEW.linea_id,NEW.piloto_id,NEW.tuc_tuc_id,
        NEW.asignacion_piloto_id,NEW.linea_tuc_tuc_id,NEW.esquema_id,NEW.fecha,NEW.corte_at,NEW.monto_esperado,NEW.created_at)
        IS DISTINCT FROM ROW(OLD.id,OLD.linea_id,OLD.piloto_id,OLD.tuc_tuc_id,
        OLD.asignacion_piloto_id,OLD.linea_tuc_tuc_id,OLD.esquema_id,OLD.fecha,OLD.corte_at,OLD.monto_esperado,OLD.created_at) THEN
        RAISE EXCEPTION 'Historical quota context and expected amount are immutable' USING ERRCODE='55000';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.estado='EXONERADA' AND NEW IS DISTINCT FROM OLD THEN
        RAISE EXCEPTION 'An exempted quota cannot be reopened or edited' USING ERRCODE='55000';
    END IF;
    IF TG_OP = 'INSERT' THEN
        IF NEW.monto_exigible <> NEW.monto_esperado OR NEW.monto_pagado <> 0 OR NEW.estado <> 'PENDIENTE'
            OR NEW.fecha_cubierta IS NOT NULL OR NEW.exoneracion_lote_id IS NOT NULL THEN
            RAISE EXCEPTION 'A new quota starts unpaid at its original expected amount' USING ERRCODE='23514';
        END IF;
        IF NOT EXISTS(SELECT 1 FROM tuctuc.asignacion_piloto a WHERE a.id=NEW.asignacion_piloto_id
            AND a.linea_id=NEW.linea_id AND a.piloto_id=NEW.piloto_id
            AND a.desde<=NEW.corte_at AND (a.hasta IS NULL OR a.hasta>NEW.corte_at))
            OR NOT EXISTS(SELECT 1 FROM tuctuc.linea_tuc_tuc a WHERE a.id=NEW.linea_tuc_tuc_id
            AND a.linea_id=NEW.linea_id AND a.tuc_tuc_id=NEW.tuc_tuc_id
            AND a.desde<=NEW.corte_at AND (a.hasta IS NULL OR a.hasta>NEW.corte_at))
            OR NOT EXISTS(SELECT 1 FROM tuctuc.cuota_esquema e JOIN tuctuc.cuota_esquema_dia d ON d.esquema_id=e.id
            WHERE e.id=NEW.esquema_id AND e.linea_id=NEW.linea_id
            AND e.vigente_desde<=NEW.fecha AND (e.vigente_hasta IS NULL OR e.vigente_hasta>=NEW.fecha)
            AND d.dia_semana=extract(isodow FROM NEW.fecha) AND d.monto=NEW.monto_esperado) THEN
            RAISE EXCEPTION 'Quota historical assignments or scheme do not match the cutoff' USING ERRCODE='23514';
        END IF;
    END IF;
    IF NEW.exoneracion_lote_id IS NOT NULL AND NOT EXISTS(
        SELECT 1 FROM tuctuc.cuota_exoneracion_lote l WHERE l.id=NEW.exoneracion_lote_id
        AND l.linea_id=NEW.linea_id AND NEW.fecha BETWEEN l.desde AND l.hasta
        AND ROW(l.motivo_id,l.motivo_nombre,l.motivo_exonera,l.motivo_cuenta_dia_trabajado)
            IS NOT DISTINCT FROM ROW(NEW.motivo_id,NEW.motivo_nombre,NEW.motivo_exonera,NEW.motivo_cuenta_dia_trabajado)
    ) THEN
        RAISE EXCEPTION 'Exoneration batch does not match the quota context and snapshot' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$quota$;
CREATE TRIGGER cuota_diaria_context BEFORE INSERT OR UPDATE ON tuctuc.cuota_diaria
    FOR EACH ROW EXECUTE FUNCTION tuctuc.guard_quota_context();

CREATE FUNCTION tuctuc.guard_payment_context() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $payment$
BEGIN
    IF ROW(NEW.id,NEW.linea_id,NEW.piloto_id,NEW.fecha_pago,NEW.monto_recibido,
        NEW.metodo,NEW.recibido_por,NEW.observacion,NEW.created_at)
        IS DISTINCT FROM ROW(OLD.id,OLD.linea_id,OLD.piloto_id,OLD.fecha_pago,OLD.monto_recibido,
        OLD.metodo,OLD.recibido_por,OLD.observacion,OLD.created_at)
        OR (OLD.estado='REVERTIDO' AND NEW IS DISTINCT FROM OLD) THEN
        RAISE EXCEPTION 'Original payment context and received amount are immutable' USING ERRCODE='55000';
    END IF;
    RETURN NEW;
END;
$payment$;
CREATE TRIGGER pago_cuota_context BEFORE UPDATE ON tuctuc.pago_cuota
    FOR EACH ROW EXECUTE FUNCTION tuctuc.guard_payment_context();

CREATE FUNCTION tuctuc.guard_payment_application_context() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $application$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM tuctuc.pago_cuota p JOIN tuctuc.cuota_diaria q ON q.id=NEW.cuota_id
        WHERE p.id=NEW.pago_id AND p.estado='CONFIRMADO'
        AND p.linea_id=q.linea_id AND p.piloto_id=q.piloto_id
        AND NEW.fecha_aplicacion>=q.fecha
        AND (NEW.origen<>'PAGO' OR NEW.fecha_aplicacion=p.fecha_pago)) THEN
        RAISE EXCEPTION 'Payment application has an invalid pilot, line, source or effective date' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$application$;
CREATE TRIGGER pago_cuota_aplicacion_context BEFORE INSERT ON tuctuc.pago_cuota_aplicacion
    FOR EACH ROW EXECUTE FUNCTION tuctuc.guard_payment_application_context();

CREATE FUNCTION tuctuc.check_payment_balance(payment_id UUID) RETURNS void
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $payment_balance$
DECLARE
    pago tuctuc.pago_cuota%ROWTYPE;
    aplicado NUMERIC;
BEGIN
    SELECT * INTO STRICT pago FROM tuctuc.pago_cuota WHERE id=payment_id;
    SELECT coalesce(sum(monto),0) INTO aplicado FROM tuctuc.pago_cuota_aplicacion WHERE pago_id=payment_id;
    IF aplicado>pago.monto_recibido
        OR (pago.estado='CONFIRMADO' AND aplicado+pago.monto_sin_aplicar<>pago.monto_recibido)
        OR (pago.estado='REVERTIDO' AND pago.monto_sin_aplicar<>0) THEN
        RAISE EXCEPTION 'Payment amount, applications and available advance do not balance' USING ERRCODE='23514';
    END IF;
END;
$payment_balance$;

CREATE FUNCTION tuctuc.check_quota_balance(p_quota_id UUID) RETURNS void
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $quota_balance$
DECLARE
    cuota tuctuc.cuota_diaria%ROWTYPE;
    aplicado NUMERIC;
    exigible NUMERIC;
BEGIN
    SELECT * INTO STRICT cuota FROM tuctuc.cuota_diaria WHERE id=p_quota_id;
    SELECT coalesce(sum(a.monto),0) INTO aplicado FROM tuctuc.pago_cuota_aplicacion a
        JOIN tuctuc.pago_cuota p ON p.id=a.pago_id WHERE a.cuota_id=p_quota_id AND p.estado='CONFIRMADO';
    SELECT a.monto_exigible_nuevo INTO exigible FROM tuctuc.cuota_ajuste a
        WHERE a.cuota_id=p_quota_id ORDER BY a.version_nueva DESC LIMIT 1;
    exigible:=coalesce(exigible,cuota.monto_esperado);
    IF aplicado<>cuota.monto_pagado OR exigible<>cuota.monto_exigible THEN
        RAISE EXCEPTION 'Quota totals disagree with effective payments or its adjustment history' USING ERRCODE='23514';
    END IF;
END;
$quota_balance$;

CREATE FUNCTION tuctuc.check_quota_ledger_deferred() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog, tuctuc AS $deferred$
DECLARE
    quota_id UUID;
    cuota tuctuc.cuota_diaria%ROWTYPE;
    anterior NUMERIC;
BEGIN
    IF TG_TABLE_NAME='pago_cuota' THEN
        PERFORM tuctuc.check_payment_balance(NEW.id);
        FOR quota_id IN SELECT DISTINCT a.cuota_id FROM tuctuc.pago_cuota_aplicacion a WHERE a.pago_id=NEW.id LOOP
            PERFORM tuctuc.check_quota_balance(quota_id);
        END LOOP;
    ELSIF TG_TABLE_NAME='pago_cuota_aplicacion' THEN
        PERFORM tuctuc.check_payment_balance(NEW.pago_id);
        PERFORM tuctuc.check_quota_balance(NEW.cuota_id);
    ELSIF TG_TABLE_NAME='cuota_diaria' THEN
        PERFORM tuctuc.check_quota_balance(NEW.id);
    ELSE
        SELECT * INTO STRICT cuota FROM tuctuc.cuota_diaria WHERE id=NEW.cuota_id;
        SELECT a.monto_exigible_nuevo INTO anterior FROM tuctuc.cuota_ajuste a
            WHERE a.cuota_id=NEW.cuota_id AND a.version_nueva<NEW.version_nueva ORDER BY a.version_nueva DESC LIMIT 1;
        anterior:=coalesce(anterior,cuota.monto_esperado);
        IF anterior<>NEW.monto_exigible_anterior OR NEW.monto_exigible_nuevo>cuota.monto_esperado
            OR NEW.version_nueva>cuota.version
            OR EXISTS(SELECT 1 FROM tuctuc.pago_cuota_aplicacion a JOIN tuctuc.pago_cuota p ON p.id=a.pago_id
                WHERE a.cuota_id=NEW.cuota_id AND p.estado='CONFIRMADO') THEN
            RAISE EXCEPTION 'Quota adjustment is inconsistent or still has effective payments' USING ERRCODE='23514';
        END IF;
        PERFORM tuctuc.check_quota_balance(NEW.cuota_id);
    END IF;
    RETURN NULL;
END;
$deferred$;
CREATE CONSTRAINT TRIGGER pago_cuota_balance AFTER INSERT OR UPDATE ON tuctuc.pago_cuota
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION tuctuc.check_quota_ledger_deferred();
CREATE CONSTRAINT TRIGGER pago_cuota_aplicacion_balance AFTER INSERT ON tuctuc.pago_cuota_aplicacion
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION tuctuc.check_quota_ledger_deferred();
CREATE CONSTRAINT TRIGGER cuota_diaria_balance AFTER INSERT OR UPDATE ON tuctuc.cuota_diaria
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION tuctuc.check_quota_ledger_deferred();
CREATE CONSTRAINT TRIGGER cuota_ajuste_balance AFTER INSERT ON tuctuc.cuota_ajuste
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION tuctuc.check_quota_ledger_deferred();

COMMENT ON TABLE tuctuc.cuota_diaria IS
    'Unique daily historical obligation. Original expected amount and assignment context never change; collectible amount changes only through explicit adjustment events.';
COMMENT ON TABLE tuctuc.pago_cuota IS
    'Cash/transfer received once. Unused amount remains this same pilot/line advance. Full reversal preserves received amount and all historical applications; it is not an automatic refund.';
COMMENT ON TABLE tuctuc.pago_cuota_aplicacion IS
    'Append-only applications. Effective only while the source payment is CONFIRMADO. PAGO uses actual payment date; explicit ANTICIPO uses application date, separate from server timestamp.';
COMMENT ON TABLE tuctuc.cuota_ajuste IS
    'Append-only explicit collectible-amount changes, including total exemption; never a formula or an automatic consequence of inactivation.';
