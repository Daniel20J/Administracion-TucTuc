-- Phase 1 security and fleet. V1 remains immutable; no seeds or financial tables.
-- btree_gist supplies UUID equality for historical GiST exclusion constraints.
-- The migration role needs CREATE on the database, or DBA provisioning beforehand.
CREATE EXTENSION IF NOT EXISTS btree_gist WITH SCHEMA public;
SET LOCAL search_path = tuctuc, public;

CREATE TABLE tuctuc.usuario (
    id UUID PRIMARY KEY,
    username VARCHAR(80) NOT NULL,
    email VARCHAR(254) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    rol VARCHAR(16) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    token_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT usuario_username_unique UNIQUE (username),
    CONSTRAINT usuario_email_unique UNIQUE (email),
    CONSTRAINT usuario_username_normalized CHECK (
        username = lower(btrim(username)) AND username ~ '^[a-z0-9._-]{3,80}$'
    ),
    CONSTRAINT usuario_email_normalized CHECK (email = lower(btrim(email)) AND btrim(email) <> ''),
    CONSTRAINT usuario_password_hash_not_blank CHECK (btrim(password_hash) <> ''),
    CONSTRAINT usuario_role_valid CHECK (rol IN ('ADMIN', 'PROPIETARIO', 'PILOTO')),
    CONSTRAINT usuario_token_version_valid CHECK (token_version >= 0),
    CONSTRAINT usuario_version_valid CHECK (version >= 0),
    CONSTRAINT usuario_timestamps_valid CHECK (updated_at >= created_at)
);

CREATE TABLE tuctuc.auth_session (
    id UUID PRIMARY KEY,
    usuario_id UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    CONSTRAINT auth_session_expiry_valid CHECK (expires_at > created_at),
    CONSTRAINT auth_session_revocation_valid CHECK (revoked_at IS NULL OR revoked_at >= created_at)
);
CREATE INDEX auth_session_user_idx ON tuctuc.auth_session (usuario_id, revoked_at);

CREATE TABLE tuctuc.auth_refresh_token (
    id UUID PRIMARY KEY,
    session_id UUID NOT NULL REFERENCES tuctuc.auth_session(id) ON DELETE RESTRICT,
    token_hash VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES tuctuc.auth_refresh_token(id) ON DELETE RESTRICT
        DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT auth_refresh_hash_unique UNIQUE (token_hash),
    CONSTRAINT auth_refresh_hash_valid CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT auth_refresh_expiry_valid CHECK (expires_at > created_at),
    CONSTRAINT auth_refresh_consumption_valid CHECK (
        consumed_at IS NULL OR (consumed_at >= created_at AND consumed_at <= expires_at)
    ),
    CONSTRAINT auth_refresh_replacement_valid CHECK (
        replaced_by IS NULL OR (replaced_by <> id AND consumed_at IS NOT NULL)
    )
);
CREATE INDEX auth_refresh_session_idx ON tuctuc.auth_refresh_token (session_id);

CREATE TABLE tuctuc.login_throttle (
    bucket_hash VARCHAR(64) PRIMARY KEY,
    window_started_at TIMESTAMPTZ NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT login_throttle_hash_valid CHECK (bucket_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT login_throttle_attempts_valid CHECK (attempts >= 0)
);

COMMENT ON TABLE tuctuc.auth_session IS
    'Stable login session. Access authorization rechecks active user, token version and session.';
COMMENT ON TABLE tuctuc.auth_refresh_token IS
    'Retains every rotated SHA-256 digest for replay detection. Never stores raw refresh tokens.';
COMMENT ON TABLE tuctuc.login_throttle IS
    'SHA-256 bucket of remote network address and normalized identifier; no raw credentials.';

CREATE TABLE tuctuc.propietario (
    id UUID PRIMARY KEY,
    usuario_id UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    nombre VARCHAR(160) NOT NULL,
    telefono VARCHAR(32),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT propietario_user_unique UNIQUE (usuario_id),
    CONSTRAINT propietario_name_not_blank CHECK (btrim(nombre) <> ''),
    CONSTRAINT propietario_version_valid CHECK (version >= 0),
    CONSTRAINT propietario_timestamps_valid CHECK (updated_at >= created_at)
);

CREATE TABLE tuctuc.piloto (
    id UUID PRIMARY KEY,
    usuario_id UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    nombre VARCHAR(160) NOT NULL,
    telefono VARCHAR(32),
    licencia VARCHAR(40) NOT NULL,
    fecha_ingreso DATE NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT piloto_user_unique UNIQUE (usuario_id),
    CONSTRAINT piloto_name_not_blank CHECK (btrim(nombre) <> ''),
    CONSTRAINT piloto_license_not_blank CHECK (btrim(licencia) <> ''),
    CONSTRAINT piloto_version_valid CHECK (version >= 0),
    CONSTRAINT piloto_timestamps_valid CHECK (updated_at >= created_at)
);

CREATE TABLE tuctuc.linea (
    id UUID PRIMARY KEY,
    numero VARCHAR(32) NOT NULL,
    propietario_id UUID NOT NULL REFERENCES tuctuc.propietario(id) ON DELETE RESTRICT,
    observacion VARCHAR(2000),
    causa_manual VARCHAR(16),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT linea_number_unique UNIQUE (numero),
    CONSTRAINT linea_number_normalized CHECK (numero = upper(btrim(numero)) AND btrim(numero) <> ''),
    CONSTRAINT linea_manual_cause_valid CHECK (causa_manual IS NULL OR causa_manual IN ('VARADO', 'SIN_PERMISO')),
    CONSTRAINT linea_version_valid CHECK (version >= 0),
    CONSTRAINT linea_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE INDEX linea_owner_idx ON tuctuc.linea (propietario_id, numero, id);

CREATE TABLE tuctuc.tuc_tuc (
    id UUID PRIMARY KEY,
    placa VARCHAR(16) NOT NULL,
    marca VARCHAR(80) NOT NULL,
    modelo VARCHAR(80) NOT NULL,
    anio SMALLINT NOT NULL,
    color VARCHAR(40) NOT NULL,
    propietario_id UUID NOT NULL REFERENCES tuctuc.propietario(id) ON DELETE RESTRICT,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT tuc_plate_unique UNIQUE (placa),
    CONSTRAINT tuc_plate_normalized CHECK (placa = upper(btrim(placa)) AND btrim(placa) <> ''),
    CONSTRAINT tuc_brand_not_blank CHECK (btrim(marca) <> ''),
    CONSTRAINT tuc_model_not_blank CHECK (btrim(modelo) <> ''),
    CONSTRAINT tuc_color_not_blank CHECK (btrim(color) <> ''),
    CONSTRAINT tuc_year_valid CHECK (anio BETWEEN 1886 AND 2100),
    CONSTRAINT tuc_version_valid CHECK (version >= 0),
    CONSTRAINT tuc_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE INDEX tuc_owner_idx ON tuctuc.tuc_tuc (propietario_id, placa, id);

CREATE TABLE tuctuc.asignacion_piloto (
    id UUID PRIMARY KEY,
    piloto_id UUID NOT NULL REFERENCES tuctuc.piloto(id) ON DELETE RESTRICT,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    desde TIMESTAMPTZ NOT NULL,
    hasta TIMESTAMPTZ,
    motivo VARCHAR(1000) NOT NULL,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT pilot_assignment_period_valid CHECK (
        isfinite(desde) AND (hasta IS NULL OR (isfinite(hasta) AND hasta > desde))
    ),
    CONSTRAINT pilot_assignment_reason_not_blank CHECK (btrim(motivo) <> ''),
    CONSTRAINT pilot_assignment_version_valid CHECK (version >= 0),
    CONSTRAINT pilot_assignment_timestamps_valid CHECK (updated_at >= created_at),
    CONSTRAINT pilot_assignment_pilot_no_overlap EXCLUDE USING gist (
        piloto_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    ),
    CONSTRAINT pilot_assignment_line_no_overlap EXCLUDE USING gist (
        linea_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    )
);
CREATE UNIQUE INDEX pilot_assignment_current_pilot_uq ON tuctuc.asignacion_piloto (piloto_id) WHERE hasta IS NULL;
CREATE UNIQUE INDEX pilot_assignment_current_line_uq ON tuctuc.asignacion_piloto (linea_id) WHERE hasta IS NULL;
CREATE INDEX pilot_assignment_line_history_idx ON tuctuc.asignacion_piloto (linea_id, desde DESC, id);
CREATE INDEX pilot_assignment_pilot_history_idx ON tuctuc.asignacion_piloto (piloto_id, desde DESC, id);
CREATE INDEX pilot_assignment_actor_idx ON tuctuc.asignacion_piloto (registrado_por);

CREATE TABLE tuctuc.linea_tuc_tuc (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    tuc_tuc_id UUID NOT NULL REFERENCES tuctuc.tuc_tuc(id) ON DELETE RESTRICT,
    desde TIMESTAMPTZ NOT NULL,
    hasta TIMESTAMPTZ,
    motivo VARCHAR(1000) NOT NULL,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT vehicle_assignment_period_valid CHECK (
        isfinite(desde) AND (hasta IS NULL OR (isfinite(hasta) AND hasta > desde))
    ),
    CONSTRAINT vehicle_assignment_reason_not_blank CHECK (btrim(motivo) <> ''),
    CONSTRAINT vehicle_assignment_version_valid CHECK (version >= 0),
    CONSTRAINT vehicle_assignment_timestamps_valid CHECK (updated_at >= created_at),
    CONSTRAINT vehicle_assignment_line_no_overlap EXCLUDE USING gist (
        linea_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    ),
    CONSTRAINT vehicle_assignment_vehicle_no_overlap EXCLUDE USING gist (
        tuc_tuc_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    )
);
CREATE UNIQUE INDEX vehicle_assignment_current_line_uq ON tuctuc.linea_tuc_tuc (linea_id) WHERE hasta IS NULL;
CREATE UNIQUE INDEX vehicle_assignment_current_vehicle_uq ON tuctuc.linea_tuc_tuc (tuc_tuc_id) WHERE hasta IS NULL;
CREATE INDEX vehicle_assignment_line_history_idx ON tuctuc.linea_tuc_tuc (linea_id, desde DESC, id);
CREATE INDEX vehicle_assignment_vehicle_history_idx ON tuctuc.linea_tuc_tuc (tuc_tuc_id, desde DESC, id);
CREATE INDEX vehicle_assignment_actor_idx ON tuctuc.linea_tuc_tuc (registrado_por);

CREATE TABLE tuctuc.tuc_tuc_activacion_historial (
    id UUID PRIMARY KEY,
    tuc_tuc_id UUID NOT NULL REFERENCES tuctuc.tuc_tuc(id) ON DELETE RESTRICT,
    activo BOOLEAN NOT NULL,
    desde TIMESTAMPTZ NOT NULL,
    hasta TIMESTAMPTZ,
    motivo VARCHAR(1000) NOT NULL,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT activation_period_valid CHECK (
        isfinite(desde) AND (hasta IS NULL OR (isfinite(hasta) AND hasta > desde))
    ),
    CONSTRAINT activation_reason_not_blank CHECK (btrim(motivo) <> ''),
    CONSTRAINT activation_version_valid CHECK (version >= 0),
    CONSTRAINT activation_timestamps_valid CHECK (updated_at >= created_at),
    CONSTRAINT activation_vehicle_no_overlap EXCLUDE USING gist (
        tuc_tuc_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    )
);
CREATE UNIQUE INDEX activation_current_vehicle_uq ON tuctuc.tuc_tuc_activacion_historial (tuc_tuc_id) WHERE hasta IS NULL;
CREATE INDEX activation_vehicle_history_idx ON tuctuc.tuc_tuc_activacion_historial (tuc_tuc_id, desde DESC, id);
CREATE INDEX activation_actor_idx ON tuctuc.tuc_tuc_activacion_historial (registrado_por);

CREATE TABLE tuctuc.linea_estado_historial (
    id UUID PRIMARY KEY,
    linea_id UUID NOT NULL REFERENCES tuctuc.linea(id) ON DELETE RESTRICT,
    estado VARCHAR(24) NOT NULL,
    desde TIMESTAMPTZ NOT NULL,
    hasta TIMESTAMPTZ,
    motivo VARCHAR(1000) NOT NULL,
    causas_snapshot JSONB NOT NULL DEFAULT '[]'::jsonb,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT line_state_valid CHECK (
        estado IN ('OPERANDO', 'VARADO', 'SIN_PERMISO', 'SIN_PILOTO', 'SIN_VEHICULO', 'INACTIVO')
    ),
    CONSTRAINT line_state_period_valid CHECK (
        isfinite(desde) AND (hasta IS NULL OR (isfinite(hasta) AND hasta > desde))
    ),
    CONSTRAINT line_state_reason_not_blank CHECK (btrim(motivo) <> ''),
    CONSTRAINT line_state_causes_array CHECK (jsonb_typeof(causas_snapshot) = 'array'),
    CONSTRAINT line_state_version_valid CHECK (version >= 0),
    CONSTRAINT line_state_timestamps_valid CHECK (updated_at >= created_at),
    CONSTRAINT line_state_line_no_overlap EXCLUDE USING gist (
        linea_id WITH =, tstzrange(desde, hasta, '[)') WITH &&
    )
);
CREATE UNIQUE INDEX line_state_current_line_uq ON tuctuc.linea_estado_historial (linea_id) WHERE hasta IS NULL;
CREATE INDEX line_state_line_history_idx ON tuctuc.linea_estado_historial (linea_id, desde DESC, id);
CREATE INDEX line_state_actor_idx ON tuctuc.linea_estado_historial (registrado_por);

CREATE TABLE tuctuc.tarjeta_operaciones (
    id UUID PRIMARY KEY,
    linea_tuc_tuc_id UUID NOT NULL REFERENCES tuctuc.linea_tuc_tuc(id) ON DELETE RESTRICT,
    municipio VARCHAR(16) NOT NULL,
    anio SMALLINT NOT NULL,
    estado VARCHAR(32) NOT NULL DEFAULT 'PENDIENTE_ACTUALIZACION',
    fecha_actualizacion DATE,
    fecha_vencimiento DATE NOT NULL,
    registrado_por UUID NOT NULL REFERENCES tuctuc.usuario(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT operations_card_assignment_municipality_year_uq UNIQUE (linea_tuc_tuc_id, municipio, anio),
    CONSTRAINT operations_card_municipality_valid CHECK (municipio IN ('SAN_BENITO', 'FLORES')),
    CONSTRAINT operations_card_year_valid CHECK (anio BETWEEN 1900 AND 9999),
    CONSTRAINT operations_card_state_valid CHECK (estado IN ('PENDIENTE_ACTUALIZACION', 'VIGENTE', 'VENCIDA')),
    CONSTRAINT operations_card_expiry_valid CHECK (fecha_vencimiento = make_date(anio, 12, 31)),
    CONSTRAINT operations_card_current_date_required CHECK (estado <> 'VIGENTE' OR fecha_actualizacion IS NOT NULL),
    CONSTRAINT operations_card_version_valid CHECK (version >= 0),
    CONSTRAINT operations_card_timestamps_valid CHECK (updated_at >= created_at)
);
CREATE INDEX operations_card_state_expiry_idx ON tuctuc.tarjeta_operaciones (estado, fecha_vencimiento, id);
CREATE INDEX operations_card_actor_idx ON tuctuc.tarjeta_operaciones (registrado_por);

COMMENT ON TABLE tuctuc.piloto IS
    'Active status is derived exclusively from usuario.activo. No duplicated profile flag.';
COMMENT ON TABLE tuctuc.linea_tuc_tuc IS
    'Half-open server-timestamp periods. Assignment requires matching ownership in the transactional service.';
COMMENT ON TABLE tuctuc.linea_estado_historial IS
    'Phase 1 states only. Future workshop/rental states require their real modules and a later migration.';
COMMENT ON TABLE tuctuc.tarjeta_operaciones IS
    'Minimal phase 1 dependency: two municipality receipts per new vehicle assignment, no independent cost.';
