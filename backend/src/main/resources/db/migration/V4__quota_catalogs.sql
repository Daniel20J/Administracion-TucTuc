-- Phase 2 independent catalogs only. No quota generation, payments or seeds.
SET LOCAL search_path = tuctuc, public;

CREATE TABLE tuctuc.cuota_esquema (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    vigente_desde DATE NOT NULL,
    vigente_hasta DATE,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT cuota_esquema_period_valid CHECK (
        isfinite(vigente_desde)
        AND (vigente_hasta IS NULL OR (isfinite(vigente_hasta) AND vigente_hasta >= vigente_desde))
    ),
    CONSTRAINT cuota_esquema_version_valid CHECK (version >= 0),
    CONSTRAINT cuota_esquema_timestamps_valid CHECK (updated_at >= created_at),
    -- DATE API bounds are inclusive. PostgreSQL canonicalizes [] as [from,to+1).
    -- A null upper bound stays unbounded rather than using a sentinel date.
    CONSTRAINT cuota_esquema_no_overlap EXCLUDE USING gist (
        linea_id WITH =, daterange(vigente_desde, vigente_hasta, '[]') WITH &&
    )
);
CREATE INDEX cuota_esquema_line_start_idx
    ON tuctuc.cuota_esquema (linea_id, vigente_desde DESC, id);
CREATE INDEX cuota_esquema_recorder_idx ON tuctuc.cuota_esquema (registrado_por);

CREATE TABLE tuctuc.cuota_esquema_dia (
    esquema_id UUID NOT NULL REFERENCES tuctuc.cuota_esquema(id) ON DELETE RESTRICT,
    dia_semana SMALLINT NOT NULL,
    monto NUMERIC(12,2) NOT NULL,
    PRIMARY KEY (esquema_id, dia_semana),
    CONSTRAINT cuota_esquema_dia_weekday_valid CHECK (dia_semana BETWEEN 1 AND 7),
    -- The explicit upper comparison rejects NUMERIC NaN as well as negatives.
    CONSTRAINT cuota_esquema_dia_amount_valid CHECK (monto >= 0 AND monto <= 9999999999.99)
);

CREATE TABLE tuctuc.motivo_no_entrega (
    id UUID PRIMARY KEY,
    nombre VARCHAR(120) NOT NULL,
    exonera BOOLEAN NOT NULL,
    cuenta_dia_trabajado BOOLEAN NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT motivo_no_entrega_name_valid CHECK (nombre = btrim(nombre) AND nombre <> ''),
    CONSTRAINT motivo_no_entrega_version_valid CHECK (version >= 0),
    CONSTRAINT motivo_no_entrega_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE UNIQUE INDEX motivo_no_entrega_name_unique ON tuctuc.motivo_no_entrega (lower(nombre));
CREATE INDEX motivo_no_entrega_active_name_idx ON tuctuc.motivo_no_entrega (activo, lower(nombre), id);

COMMENT ON TABLE tuctuc.cuota_esquema IS
    'Inclusive DATE validity per line, without overlaps. Future-only creation and replacement authorization are enforced by the service; never recalculates historical quotas.';
COMMENT ON TABLE tuctuc.cuota_esquema_dia IS
    'ISO weekday 1 Monday through 7 Sunday; zero is valid and creates no quota. The service inserts exactly seven distinct days atomically and validates decimal input before NUMERIC conversion.';
COMMENT ON TABLE tuctuc.motivo_no_entrega IS
    'No seed reasons. Future annotated/exempted quotas must snapshot name and flags; catalog edits must not alter historical decisions.';
