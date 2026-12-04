# Modelo de datos — TucTuc Manager

## Alcance por fases

PostgreSQL 16, esquema `tuctuc`, migraciones Flyway, Java 21/Spring Boot 4.2.0.
La versión Spring Boot conserva la del proyecto original por instrucción explícita
del usuario, que prevalece sobre la referencia anterior a Spring Boot 3.
Fase 0 entregó y verificó `V1__technical_foundations.sql`: crea `audit_log`,
`idempotency_record`, sus índices y protección append-only de auditoría. V1 permanece
inmutable y no contiene usuarios, flota ni semillas.

Fase 1 añade `V2__security_and_fleet.sql`, conforme a [PHASE1_CONTRACTS.md](PHASE1_CONTRACTS.md):
identidad, sesiones, perfiles, flota, asignaciones, historiales y tarjetas mínimas por
reasignación. El principal verificó V1→V2, restricciones y operaciones mediante
44 pruebas de integración PostgreSQL aprobadas; detalle en IMPLEMENTATION_STATUS.
La presencia de SQL por sí sola no acredita servicios ni permisos
operativos. Cuotas, pagos, taller, rentas y demás módulos F2+ siguen como diseño futuro;
no se crean tablas financieras, semillas ni recursos AWS.

Fuentes: `AGENTS.md`, `PLANS.md`, `docs/referencias/reque.txt`, ambos documentos DOCX,
`PROMPT-MAESTRO.md`; decisiones coordinadas con `architect`. Los contratos generales
se mantienen en `ARCHITECTURE.md`, `BUSINESS_RULES.md`, `API.md` y `DECISIONS.md`.
El SQL orientativo del documento de análisis requiere adaptación a estos contratos;
no debe copiarse como migración sin comprobar historia, concurrencia y atribución.

## Catálogos independientes de Fase 2 (V4)

`V4__quota_catalogs.sql` implementa únicamente esquemas y motivos acordados en
PHASE2_CONTRACTS, después del historial de actividad V3. No crea cuotas, pagos,
anticipos, procesos programados ni semillas; las decisiones financieras pendientes
no quedan resueltas por este modelo. V1/V2/V3 permanecen sin modificaciones.

- `cuota_esquema`: UUID de aplicación, línea y registrador con FK RESTRICT,
  `vigente_desde`/`vigente_hasta` DATE, timestamps y versión no negativa. Fechas
  finitas; hasta nulo es abierto. API y columnas usan ambos extremos inclusivos.
  Exclusión GiST de `linea_id` y `daterange(desde,hasta,'[]')`; PostgreSQL canoniza
  a `[desde,hasta+1)`, por lo que rangos adyacentes no se solapan. Índices por
  línea/desde descendente/id y registrador. Cambios sólo futuros y autorización
  pertenecen al servicio, no a un CHECK dependiente del reloj que envejezca.
- `cuota_esquema_dia`: PK(esquema_id,dia_semana), FK RESTRICT, día ISO1–7,
  monto NUMERIC(12,2) no negativo. Cero es válido. El servicio valida exactamente
  siete días distintos y los inserta en la misma transacción que el esquema;
  también rechaza exceso de decimales antes de que PostgreSQL convierta el NUMERIC.
- `motivo_no_entrega`: UUID, nombre trim/no vacío/máximo120, único por lower(nombre),
  `exonera`, `cuenta_dia_trabajado`, activo inicialtrue, timestamps y versión no
  negativa. No tiene registrador persistido: actor queda en auditoría compartida.
  Índice activo/nombre/id. Las futuras exoneraciones deben guardar snapshot de
  nombre/flags; editar catálogo no debe modificar decisiones históricas.

`QuotaCatalogSchemaIT` prepara ocho casos reales PostgreSQL16: migración V3→V4,
historia V3 conservada, dinero/días, vigencias inclusivas/abiertas, CHECK/FK,
unicidad de motivos, rollback de reemplazo y dos altas concurrentes. Database
no ejecutó Maven; la evidencia integrada se registrará por el principal.

## Ledger de cuotas y correcciones de Fase 2 (V5)

`V5__quota_ledger.sql` añade cinco tablas sin generar obligaciones ni movimientos.
La política de corte y la ejecución del generador corresponden a sus servicios;
los fixtures de las pruebas sólo existen en PostgreSQL desechable.

- `cuota_diaria`: única por línea+fecha. Conserva piloto, vehículo, asignaciones,
  esquema, corte e importe esperado originales. El contexto debe coincidir con
  las vigencias en el corte y con el importe semanal del esquema. Activación
  histórica de vehículo/usuario la comprueba el generador, nunca el flag actual
  para fechas antiguas. `monto_exigible` empieza igual a esperado y sólo cambia
  con evento explícito de ajuste; `monto_pagado` suma aplicaciones vigentes.
  Estados y fecha cubierta son coherentes con exigible/pagado. EXONERADA exige
  exigible/pagado0, motivo exonera=true y fecha cubierta NULL. Puede provenir de
  un ajuste individual sin lote. Original esperado nunca se sobrescribe.
- `pago_cuota`: recibido original, línea, piloto, fecha real, método/receptor y
  observación originales inmutables. Sólo EFECTIVO/TRANSFERENCIA. Remanente del
  mismo piloto/línea en `monto_sin_aplicar`; no es crédito de taller. Revertir
  conserva recibido y aplicaciones, registra `revertido_por`, `motivo_reversion`,
  `revertido_en` y deja disponible0. No representa reembolso automático.
- `pago_cuota_aplicacion`: append-only, origen PAGO/ANTICIPO, actor, operación,
  fecha efectiva e instante servidor separados. Misma línea/piloto que pago y
  cuota. No permite aplicar antes de la fecha de obligación; PAGO usa la fecha
  real del pago, ANTICIPO la fecha de aplicación explícita. Sólo cuenta si el
  pago fuente está CONFIRMADO. No hay columna duplicada monto_aplicado en el pago.
- `cuota_ajuste`: append-only, exigible anterior/nuevo, motivo y flags como
  snapshot, observación, actor/instante, operación y versiones anterior/nueva.
  La versión nueva es anterior+1 y única por cuota; versiones posteriores por
  pagos/anotaciones no invalidan el último importe ajustado. Se admite ajuste
  parcial y corrección al original, sin aplicaciones vigentes; monto0 exonera.
  Una cuota ya exonerada no se reabre por este flujo.
- `cuota_exoneracion_lote`: recurso inmutable con línea/rango inclusivo máximo366
  días, snapshot de motivo y actor. Cuotas vinculadas deben corresponder a su
  línea/rango y snapshot. El servicio exige al menos una cuota y todo-o-nada.

Montos NUMERIC(12,2) acotados rechazan NaN y negativos. FK RESTRICT y guardias
impiden borrar historia. Índices sirven ámbito línea/piloto, fechas, pendientes,
anticipos, aplicaciones por cuota y referencias históricas. Todos los escritores
monetarios adquieren advisory74012001 en BEFORE STATEMENT, antes de row locks,
compartido con el servicio de flota, para evitar write-skew al comprobar sumas.
Constraint triggers diferidos permiten el orden transaccional de INSERT/UPDATE y
comprueban al COMMIT: aplicaciones+remanente=recibido para pagos confirmados;
aplicado histórico<=recibido y remanente0 si revertido; pagado de cuota igual a
aplicaciones confirmadas; exigible consistente con la cadena de ajustes. Un
ajuste nuevo no puede confirmar si aún existen aplicaciones vigentes.

`QuotaLedgerSchemaIT` prepara catorce pruebas PostgreSQL16: V4→V5, contexto y
unicidad, importes/estados, Q330−Q250=Q80, anticipos explícitos, reversión sin
borrar, ajustes parciales/totales, rollback diferido, ámbitos/contexto/fechas,
inmutabilidad, bloqueo de ajuste pagado, lote y gasto concurrente de anticipo.
Database no ejecutó Maven; el principal coordina la verificación integrada.

## Metadatos del generador de cuotas (V6)

`V6__quota_generation_process.sql` añade metadatos de ejecución, sin generar deuda.
Una sola fila técnica de cursor se inicializa al instante real de despliegue V6;
no constituye una semilla de negocio ni una atribución de estados hacia el pasado.

- `cuota_generacion_cursor`: PK `proceso='CUOTAS_DIARIAS'`, cobertura_desde,
  ultima_fecha nullable, updated_at y version. Cobertura inmutable y progreso
  monotónico. El primer corte elegible es00:05 Guatemala en o después de cobertura;
  los intervalos históricos incluyen su extremo inferior. La fecha procesada
  persiste aunque no genere ninguna cuota; no se deduce de MAX(cuota.fecha).
- `cuota_generacion_ejecucion`: UUID, fecha, estado EXITO/FALLO, generadas/omitidas/
  no_evaluables, error_codigo seguro y comienzo/fin. Índice único por fecha para
  EXITO; varios intentos FALLO permitidos. Registros finales append-only, contadores
  no negativos y timestamps finitos ordenados. FALLO tiene contadores0 y código
  máximo64 con caracteres alfanuméricos/guion bajo, nunca SQL ni mensaje libre.
- `cuota_generacion_lote`: UUID duradero para recibo de ejecución manual; hasta,
  desde/ultima_fecha nullable, actor nullable SYSTEM, creación y contadores finales.
  Máximo366 fechas contiguas. Un resultado vacío guarda desde/ultima_fechaNULL y
  contadores0. Lote final inmutable: se inserta después de procesar la transacción,
  sin confirmaciones intermedias ni edición posterior de sus resultados.

Los escritores comparten advisory74012001 antes de row locks. El servicio manual
confirma recibo, lote y fechas en una sola transacción; el job confirma cada fecha
por separado para recuperación. Los fallos se registran en transacción nueva sólo
después del rollback exterior, evitando esperar el lock que retenía esa misma
operación. No se avanza cursor por un fallo. Los servicios validan límite de fecha,
elegibilidad histórica, autorización, intervalo máximo y coordinación del cursor.

`QuotaProcessSchemaIT` prepara ocho pruebas PG16: V5→V6 y baseline real, progreso
sin cuotas, cobertura/retroceso, reintentos/éxito único, contadores/códigos/fechas,
lotes finales/vacíos, inmutabilidad/rollback y escritores concurrentes. Database
no ejecutó Maven; el principal coordina la evidencia real de integración.

## Convenciones

- Identidades `UUID` suministradas por aplicación; UUID v7 se generará mediante una
  implementación compatible y probada en Java/TypeScript. No existe dependencia
  de un generador UUID v7 nativo de PostgreSQL 16 ni extensión implícita. V1 acepta
  UUID del tipo PostgreSQL; no verifica los bits de versión, tarea del contrato de entrada.
- Dinero `NUMERIC(12,2)` y `BigDecimal`, moneda única GTQ. Importe entre 0 y
  9,999,999,999.99, redondeo monetario explícito al persistir; los desbordamientos se rechazan.
  Cantidades de repuestos positivas; `NUMERIC(10,3)` es una propuesta de diseño,
  pendiente de confirmar escala y redondeo en D-P02 antes de crear las tablas.
  Los subtotales monetarios se recalculan en servidor con la política acordada.
- Fechas de negocio `DATE` en `America/Guatemala`; instantes de creación, modificación,
  auditoría y sincronización `TIMESTAMPTZ`. Intervalos temporales `[desde, hasta)`;
  `hasta NULL` equivale a futuro ilimitado y `hasta > desde` cuando no sea nulo.
  Se debe fijar la granularidad de reasignaciones intradía antes de su migración.
- Entidades mutables: `created_at`, `updated_at`, `version BIGINT NOT NULL DEFAULT 0`
  con `CHECK (version >= 0)`; `deleted_at` solo para catálogos/datos que permitan baja lógica.
  La aplicación incrementará `version` con actualización optimista y verificará filas afectadas.
- Transacciones confirmadas y auditoría no se eliminan para corregirlas: se agrega
  reversión explícita vinculada al original y se preservan responsable, fecha y motivo.
- Identificadores relacionados usan FK `ON DELETE RESTRICT` por defecto; sin cascadas
  sobre historia financiera. Cada FK de consulta frecuente tendrá índice justificado.
  Las claves naturales financieras permanecen únicas aunque se revierta una operación;
  la reversión no habilita recrearla silenciosamente como una operación nueva.
- Estados como `VARCHAR` con `CHECK` nombrados, sin enums PostgreSQL para facilitar
  evolución aditiva. Un estado derivado no reemplaza los hechos que lo justifican.
- Permisos se verifican en servicios backend. FK/índices no equivalen a autorización
  por propietario o piloto; se añaden pruebas explícitas de acceso por recurso.

## Fundamentos realmente migrados

### `audit_log`

`id UUID PK`, `actor_id UUID NULL` para procesos de sistema, `entity_type VARCHAR(64)`,
`entity_id UUID NULL`, `action VARCHAR(64)`, `origin WEB|OFFLINE|SYSTEM`, `trace_id UUID`,
`entity_version BIGINT NULL >= 0`, `occurred_at TIMESTAMPTZ`.
El actor sigue siendo una referencia lógica también en V2 para preservar eventos y
recibos históricos de V1 sin una FK que invalide datos existentes. La identidad procede
siempre de la sesión validada por el servicio, no del cliente.
WEB/OFFLINE requieren actor no nulo; SYSTEM permite
actor nulo. No se crea un usuario técnico ficticio.

Índices `(entity_type, entity_id, occurred_at, id)`, `(actor_id, occurred_at, id)` parcial
para actor no nulo y `(trace_id)`. El trigger `audit_log_append_only` rechaza `UPDATE`,
`DELETE` y `TRUNCATE` con SQLSTATE `55000`, incluso si una operación afectaría cero filas.
El propietario del esquema puede alterar triggers: esta protección no sustituye roles
separados de migración/ejecución ni un respaldo probado. No se crean roles/credenciales
desde V1. Una futura ampliación añadirá snapshots antes/después saneados: V1 contiene
solo metadatos y no registra contraseñas, tokens, documentos ni payloads de solicitudes.

### `idempotency_record`

PK `(actor_id UUID, operation_id UUID)`; `operation_type VARCHAR(96)`,
`request_hash VARCHAR(64)` SHA-256 hexadecimal minúscula, `state IN_PROGRESS|COMPLETED`,
`resource_id UUID NULL`, `response_status SMALLINT NULL`, `response_body JSONB NULL`,
`created_at`, `updated_at`, `completed_at NULL`, `version BIGINT >= 0`.
`operation_id` corresponde al identificador estable `clientOpId` para operaciones offline.
La identidad se comparte entre rutas de escritura para impedir que el mismo actor
reutilice la misma operación con otra finalidad. Actores diferentes tienen ámbitos distintos.

Restricciones: tipo no vacío, hash de 64 caracteres válido, respuesta objeto JSON,
`IN_PROGRESS` sin resultado ni finalización; `COMPLETED` con estado HTTP 200–499,
objeto de respuesta y fecha de finalización. `created_at <= completed_at <= updated_at`
y `created_at <= updated_at`. Respuestas 5xx transitorias no se fijan como éxito durable.
Solo se almacena un recibo mínimo autorizado (identificadores/versión/confirmación),
sin tokens ni snapshots de recursos privados. No existe TTL o purga automática.

El servicio futuro deberá realizar, dentro de **una misma transacción**, la reserva
de identidad, el cambio de dominio, el evento auditado y el recibo COMPLETED.
Una excepción revierte también IN_PROGRESS; no debe confirmarse una reserva aislada
que bloquee reintentos tras un fallo. La PK serializa conflictos concurrentes de identidad.
Reintento con hash igual devuelve el recibo ya confirmado, sin repetir efectos;
hash distinto devuelve 409. El hash incluye método/ruta canónicos, cuerpo canónico y
versión base; el actor procede de la sesión, nunca del payload sin comprobar.
**Revalidar usuario, rol y acceso al recurso antes de cualquier replay**.
Los estados 4xx definitivos solo se persisten si la política del servicio los considera
terminales; no se guardan fallos de autenticación como operación de negocio.
La tabla no impide por sí sola hashes cambiados mediante UPDATE ni estados regresivos:
el servicio y permisos SQL restringidos deben preservar esa transición.

```mermaid
erDiagram
    audit_log {
        uuid id PK
        uuid actor_id
        varchar entity_type
        uuid entity_id
        varchar action
        varchar origin
        uuid trace_id
        bigint entity_version
        timestamptz occurred_at
    }
    idempotency_record {
        uuid actor_id PK
        uuid operation_id PK
        varchar operation_type
        varchar request_hash
        varchar state
        uuid resource_id
        smallint response_status
        jsonb response_body
        timestamptz created_at
        timestamptz updated_at
        timestamptz completed_at
        bigint version
    }
```

## Contrato de seguridad y flota V2

V2 usa JdbcTemplate/SQL parametrizado por feature, sin duplicar agregados JDBC/JPA.
Flyway sigue siendo la única autoridad de DDL. Tipos y nombres exactos:

- `usuario`: UUID `id`; `username VARCHAR(80) UNIQUE`, `email VARCHAR(254) UNIQUE`,
  `password_hash VARCHAR(255)`, `rol VARCHAR(16)`, `activo BOOLEAN DEFAULT true`,
  `token_version BIGINT DEFAULT 0`, `created_at`, `updated_at`, `version`.
  Username lower/trim y regex `^[a-z0-9._-]{3,80}$`, email lower/trim no vacío.
  Login distingue email con @ de username sin @, sin búsqueda OR ambigua.
  Roles ADMIN/PROPIETARIO/PILOTO; versiones no negativas. BCrypt y formato de email
  se validan en el servicio. No hay cuentas, hashes ni identidades predeterminadas.
- `auth_session`: UUID `id`, `usuario_id FK`, `created_at`, `expires_at`, `revoked_at NULL`.
  Expiración posterior a creación; revocación no anterior. Índice usuario/revocación.
- `auth_refresh_token`: UUID `id`, `session_id FK`, `token_hash VARCHAR(64) UNIQUE`
  SHA-256 hexadecimal minúscula, `created_at`, `expires_at`, `consumed_at NULL`,
  `replaced_by UUID NULL FK` diferible al commit al token sustituto. Reemplazo exige
  consumo y no puede apuntar a sí mismo; consumo entre creación y expiración.
  Índice por sesión. Todos los digests rotados se retienen para detectar replay;
  no se guarda refresh en claro ni se purgan hashes F1. Pertenencia del sustituto
  a la misma sesión y vigencia dentro de esta se verifican en el servicio.
- `login_throttle`: `bucket_hash VARCHAR(64) PK` SHA-256, `window_started_at TIMESTAMPTZ`,
  `attempts INTEGER >=0`. Clave de origen de red real e identificador normalizado,
  sin contraseña ni confianza implícita en headers proxy. Límites en seguridad.
- `propietario`: UUID `id`, `usuario_id FK UNIQUE`, `nombre VARCHAR(160)` no vacío,
  `telefono VARCHAR(32) NULL`, timestamps/version. `piloto`: mismos campos más
  `licencia VARCHAR(40)` no vacía y `fecha_ingreso DATE`. No existe `piloto.activo`:
  se deriva de usuario.activo. Rol correcto y cuenta activa se validan en servicio.
- `linea`: UUID `id`, `numero VARCHAR(32) UNIQUE` upper/trim no vacío, `propietario_id FK`,
  `observacion VARCHAR(2000) NULL`, `causa_manual NULL|VARADO|SIN_PERMISO`, timestamps/version.
  Índice propietario/numero/id. Propietario inmutable en F1.
- `tuc_tuc`: UUID `id`, `placa VARCHAR(16) UNIQUE` upper/trim no vacía, `marca` y
  `modelo VARCHAR(80)`, `anio SMALLINT`, `color VARCHAR(40)`, `propietario_id FK`,
  `activo DEFAULT true`, timestamps/version. Campos físicos no vacíos; año 1886–2100
  es rango técnico de captura F1, no regla tributaria. Índice propietario/placa/id.
- `asignacion_piloto`: UUID `id`, `piloto_id FK`, `linea_id FK`, `desde TIMESTAMPTZ`,
  `hasta TIMESTAMPTZ NULL`, `motivo VARCHAR(1000)` no vacío, `registrado_por UUID FK`,
  timestamps/version. `linea_tuc_tuc` equivale con línea/vehículo. Exclusiones GiST
  por ambos recursos y únicos parciales por cada recurso `WHERE hasta IS NULL`.
  Índices de historia por recurso/desde/id y por actor.
- `tuc_tuc_activacion_historial`: UUID `id`, `tuc_tuc_id FK`, `activo`, desde/hasta,
  motivo, registrado_por FK, timestamps/version. `linea_estado_historial`: equivalente
  por línea con `estado VARCHAR(24)` y `causas_snapshot JSONB` array. Ambos excluyen
  solapamientos y admiten una sola historia vigente por recurso. Estado admite solo
  OPERANDO, VARADO, SIN_PERMISO, SIN_PILOTO, SIN_VEHICULO e INACTIVO; RENTADA/EN_TALLER
  requerirán sus módulos reales y una nueva migración, sin simularlos ahora.
- `tarjeta_operaciones`: UUID `id`, `linea_tuc_tuc_id FK`, municipio SAN_BENITO/FLORES,
  `anio SMALLINT`, estado PENDIENTE_ACTUALIZACION/VIGENTE/VENCIDA,
  `fecha_actualizacion DATE NULL`, `fecha_vencimiento DATE`, `registrado_por FK`,
  timestamps/version. UNIQUE(asignación,municipio,año), vencimiento exacto 31/12,
  fecha de actualización requerida para VIGENTE. F1 solo crea dos pendientes en la
  transacción de asignación; sin costo/monto/archivo. Gestión en F5. Índice estado/vencimiento/id.

Todas las FK son RESTRICT. Versiones no negativas y updated_at >= created_at en
entidades mutables. Sesiones/tokens/throttle tienen ciclo técnico específico.
Períodos `[desde,hasta)` con desde finito y hasta nulo o finito estrictamente posterior;
adyacencias permitidas. El servicio usa Clock servidor bajo bloqueo, no fechas cliente;
empates avanzan al próximo instante representable, sin borrar historia.

V2 instala explícitamente `btree_gist` en `public` si no existe y usa search_path
local `tuctuc,public`. Migrador necesita CREATE sobre la base o extensión preinstalada
por DBA. Es una extensión trusted que provee clases GiST para UUID y no genera UUIDv7.
Los rangos `tstzrange(desde,hasta,'[)')` se excluyen mediante `&&`; referencias:
[btree_gist PostgreSQL 16](https://www.postgresql.org/docs/16/btree-gist.html) y
[tipos rango y restricciones](https://www.postgresql.org/docs/16/rangetypes.html).

Propiedad igual de línea/vehículo, rol del perfil, permisos por recurso, inmutabilidad
de dueño/rol/usuarioId y exactamente dos tarjetas por asignación son invariantes del
servicio transaccional; FK/índices no los sustituyen. Desactivar usuario revoca sesiones
sin liquidar ni borrar vínculos. Desasignar piloto cierra el vínculo y desactiva la
cuenta mediante UserDirectory. No baja financiera hasta F4.

## Modelo objetivo y trazabilidad de los 23 módulos

Las entidades F1 tienen DDL en V2, pendiente de validación integrada; las restantes se
crearán por fases. El contrato exacto de columnas F1 se detalla en la sección anterior
y en V2. Los campos siguientes describen el objetivo completo, sin acreditar negocio.

1. **Autenticación y usuarios (F1):** `usuario(username, email, password_hash, rol,
   activo, token_version)`; username/email normalizados y únicos.
   `auth_session` y `auth_refresh_token` mantienen sesión y cadena de rotación;
   nunca persistir token en claro. `propietario(usuario_id FK
   UNIQUE, nombre, telefono)` y `piloto(usuario_id FK UNIQUE, nombre, licencia,
   telefono, fecha_ingreso)` con activo derivado de usuario. Las bajas preservan historia y revocan sesiones.
2. **Líneas y flota (F1):** `linea(numero UNIQUE, propietario_id FK, observacion)` y
   `tuc_tuc(placa UNIQUE normalizada, propietario_id FK, marca, modelo, anio, color)`.
   `linea_tuc_tuc(linea_id FK, tuc_tuc_id FK, desde, hasta, registrado_por FK)`.
   Sin relación directa piloto→vehículo. Cerrar vínculo no traslada historia física.
3. **Activación/inactivación (F1):** `tuc_tuc_activacion_historial(tuc_tuc_id FK,
   activo, desde, hasta, motivo, registrado_por FK)` conserva la vigencia efectiva.
   Inactivar no cierra asignaciones ni reinicia mantenimiento.
4. **Pilotos y asignaciones (F1):** `asignacion_piloto(piloto_id FK, linea_id FK,
   desde, hasta, registrado_por FK)`, unicidades parciales de piloto/línea vigentes;
   exclusión de solapamientos también históricos. Una cuota guarda al responsable original.
5. **Esquemas de cuota (F2):** `cuota_esquema(linea_id FK, desde, hasta)` y
   `cuota_esquema_dia(esquema_id FK, dia_iso 1..7, monto >= 0)`, UNIQUE(esquema_id,dia_iso).
   No superponer vigencias de la misma línea. Cambios crean versión futura del esquema.
6. **Cuotas y pagos (F2):** `cuota_diaria(linea_id FK, piloto_id FK,
   asignacion_piloto_id FK, linea_tuc_tuc_id FK, esquema_id FK, fecha, monto_esperado,
   monto_pagado, estado, motivo_id FK NULL, cubierta_at NULL)`, UNIQUE(linea_id,fecha).
   `0 <= monto_pagado <= monto_esperado`. Snapshot de responsabilidad y monto al generar.
   `motivo_no_entrega(nombre UNIQUE, exonera, cuenta_dia_trabajado, activo)`.
   `pago_cuota(linea_id FK, piloto_id FK, fecha_pago, recibido_por FK, metodo, monto,
   monto_adelantado, idempotency_actor_id, operation_id, reversa_de_id FK NULL)` y
   `pago_cuota_aplicacion(pago_id FK, cuota_id FK, monto > 0, fecha_aplicacion)` con
   UNIQUE(pago_id,cuota_id). Responsabilidad igual y suma aplicada se validan bajo bloqueo.
   `anticipo_aplicacion(pago_origen_id FK, cuota_id FK, monto > 0)` distingue anticipo
   autorizado de crédito de taller; saldos nunca negativos.
7. **Calendario (F2):** proyección de `cuota_diaria`, aplicaciones y motivos;
   no tabla de calendario duplicada. Índices `(linea_id,fecha)`, `(piloto_id,fecha)` y
   parcial `(linea_id,piloto_id,fecha)` para estados PENDIENTE/PARCIAL.
8. **Reparaciones (F3):** `taller(nombre, telefono)`, `repuesto(nombre, unidad)`;
   `ingreso_taller(tuc_tuc_id FK, linea_id FK, linea_tuc_tuc_id FK, piloto_id FK NULL,
   tipo, taller_id FK, fecha_ingreso, fecha_salida NULL, descripcion, mano_obra,
   otros_gastos, total_repuestos, total_general, pagador, monto_pagado_piloto,
   kilometraje_servicio NULL, proximo_cambio_km NULL,
   registrado_por FK, origen, estado_aprobacion, revisado_por FK NULL, revisado_at NULL,
   motivo_rechazo NULL)`; salida >= ingreso y montos >=0. El límite propuesto
   piloto_pagado <= total requiere confirmar D-P02, junto con reconocimiento y redondeo.
   `ingreso_taller_detalle(ingreso_id FK, repuesto_id FK NULL, nombre_snapshot,
   cantidad > 0, precio_unitario >= 0, subtotal >= 0, proveedor_id FK NULL)`.
   `ingreso_revision(ingreso_id FK, estado, monto_reconocido, motivo, actor_id FK, fecha)`
   preserva decisiones. El servidor recalcula totales; no CHECK de agregados entre filas.
9. **Mantenimiento (F3):** `mantenimiento_programa(tuc_tuc_id FK, modo, desde, hasta,
   intervalo_dias, intervalo_km, avisos_dias, aviso_km, recordatorio_semanal)`;
   parámetros activos positivos según modo y una programación efectiva por vehículo.
   `lectura_kilometraje(tuc_tuc_id FK, fecha, kilometraje >= 0, registrado_por FK,
   origen)` con índice `(tuc_tuc_id,fecha,id)`. Decrecimiento/correcciones requieren
   decisión auditada, no un CHECK que consulte otra fila. Reinicio se calcula desde
   último ingreso MANTENIMIENTO no rechazado, por fecha efectiva del servicio.
10. **Días trabajados (F3):** `dia_servicio(tuc_tuc_id FK, fecha, linea_id FK NULL,
    asignacion_piloto_id FK NULL, cuenta, motivo_id FK NULL, estado_snapshot,
    corregido_por FK NULL, motivo_correccion NULL)`, UNIQUE(tuc_tuc_id,fecha).
    Contadores mensual/anual y desde mantenimiento son consultas sobre hechos;
    no se guardan contadores contradictorios ni se excluye domingo por calendario.
11. **Historial de repuestos (F3):** proyección de ingresos/detalles por vehículo,
    repuesto y fecha, índice detalle `(repuesto_id,ingreso_id)` e ingreso
    `(tuc_tuc_id,fecha_ingreso,id)`. Nombres/precios snapshot conservan historia.
12. **Créditos del piloto (F4):** `credito_piloto(piloto_id FK, ingreso_taller_id FK
    UNIQUE, linea_id FK, monto_reconocido, monto_compensado, monto_reembolsado, estado)`.
    CHECK sumas entre 0 y reconocido. El límite propuesto reconocido <= pago piloto
    se validará con negocio en D-P02 antes de materializar y se protegerá bajo bloqueo ingreso.
    `compensacion(credito_id FK, monto > 0, destino, pago_cuota_id FK NULL,
    deuda_id FK NULL, decidido_por FK, fecha)`; destino exclusivo validado por CHECK.
    `reembolso(credito_id FK, monto > 0, fecha, autorizado_por FK, metodo, referencia)`.
    No se crea aplicación de cuota al aprobar: decisión explícita posterior.
13. **Deudas y liquidaciones (F4):** `deuda_piloto(piloto_id FK, linea_id FK NULL,
    concepto, fecha, monto_original, saldo, estado)`, `0 <= saldo <= monto_original`.
    `deuda_abono(deuda_id FK, monto > 0, fecha, metodo, compensacion_id FK NULL)`.
    `liquidacion_piloto(piloto_id FK, asignacion_piloto_id FK UNIQUE, fecha,
    cuotas_snapshot, deudas_snapshot, creditos_snapshot, saldo_snapshot, confirmado_por FK)`;
    `liquidacion_obligacion(liquidacion_id FK, cuota_id FK NULL, deuda_id FK NULL,
    saldo_snapshot)` con exactamente un destino y UNIQUE parcial por obligación;
    `liquidacion_abono(liquidacion_id FK, monto > 0, fecha, metodo)` y
    `liquidacion_abono_aplicacion(abono_id FK, obligacion_id FK, monto > 0)`.
    Abonos actualizan la obligación original y su proyección de liquidación en una
    transacción, evitando cobrar dos veces. Remanentes de crédito se preservan separados.
14. **Gastos secundarios (F5):** `categoria_gasto(nombre UNIQUE)` y
    `gasto(linea_id FK NULL, tuc_tuc_id FK NULL, fecha_gasto, categoria_id FK,
    monto >= 0, descripcion, ingreso_taller_id FK NULL, registrado_por FK)`.
    Requiere al menos línea o vehículo; si ambos figuran se verifica atribución histórica.
    Un gasto ligado al taller es referencia, no un segundo egreso en reportes.
15. **Cotizaciones (F5):** `proveedor(nombre, telefono)` y `cotizacion(repuesto_id FK,
    proveedor_id FK, precio >= 0, fecha_cotizacion, vigente_hasta NULL, observacion)`.
    Índice `(repuesto_id,proveedor_id,fecha_cotizacion DESC,id)`; últimas por proveedor,
    vigencia explícita, sin sustituir precios históricos de facturas.
16. **Impuestos anuales (F5):** `tipo_impuesto(codigo UNIQUE, entidad_tipo)` con códigos
    PERMISO_BENITO/PERMISO_FLORES/ASOCIACION de línea y TARJETA_CIRCULACION de vehículo.
    `impuesto_anual(tipo_id FK, entidad_tipo, linea_id FK NULL, tuc_tuc_id FK NULL,
    anio, monto >= 0, fecha_vencimiento, estado, fecha_pago NULL, registrado_por FK)`.
    FK compuesta `(tipo_id,entidad_tipo)` al catálogo y CHECK destino exclusivo coherente.
    UNIQUE parcial `(tipo_id,linea_id,anio)` y `(tipo_id,tuc_tuc_id,anio)`;
    anio válido y estado PAGADO requiere fecha. No tasas legales predeterminadas.
17. **Tarjetas de operaciones (base F1, gestión F5):** `tarjeta_operaciones(linea_tuc_tuc_id FK,
    municipio SAN_BENITO|FLORES, anio, estado, fecha_actualizacion NULL,
    fecha_vencimiento, registrado_por FK)`; UNIQUE(asignacion,municipio,anio).
    Vencimiento 31/12 del año. Reasignación crea dos trámites en misma transacción;
    sin columna costo ni duplicación del impuesto de servicios.
    Por dependencia de M02, la tabla mínima y su creación transaccional se migrarán
    ya en F1; edición, documentos y avisos de M17 se completarán en F5/F6. No se
    habilita reasignación que omita los dos trámites ni los simule como placeholders.
18. **Renta de permisos (F5):** `renta_permiso(linea_id FK, arrendatario, telefono,
    desde, hasta, monto_mensual >= 0, dia_pago 1..31, estado, observaciones)`;
    no solapamientos por línea. `renta_cobro(renta_id FK, periodo DATE primer día mes,
    monto >= 0, fecha_vencimiento, estado, fecha_pago NULL)` con UNIQUE(renta_id,periodo).
    Vencimiento usa min(día pactado, último día mes); renta suprime cuotas durante vigencia.
19. **Estado operativo (F1 y evolución):** `linea_estado_historial(linea_id FK,
    estado, desde, hasta, motivo, registrado_por FK NULL, causas_snapshot JSONB)`.
    Conserva causas efectivas; resolver prioridad en servicio único según BUSINESS_RULES.
    Histórico de activaciones, asignaciones, renta e ingresos fundamenta reprocesos.
20. **Reportes y auditoría (F7):** consultas sobre hechos anteriores y `audit_log`;
    snapshots saneados antes/después y vínculo de reversión se añadirán por migración.
    `proceso_ejecucion(nombre, periodo, estado, iniciado_at, finalizado_at, error_codigo)`
    registra recuperación programada; exclusión PostgreSQL por proceso/periodo.
    No crear tabla de saldos independiente sin política de reconciliación.
21. **Comprobantes (F3/F5/F6):** `archivo(storage_key UNIQUE, mime, bytes >0 y <=5242880,
    sha256, propietario_usuario_id FK, estado, creado_at)` más vínculos explícitos
    `ingreso_archivo`, `impuesto_archivo`, `tarjeta_archivo`, `gasto_archivo`,
    `renta_cobro_archivo`, con FKs y
    UNIQUE(entidad_id,archivo_id). Evitar referencia polimórfica sin integridad.
    Máximo cinco vínculos activos por registro bajo bloqueo padre; validar MIME/contenido
    en servidor. Operación carga con identidad propia evita duplicar archivo y padre.
    Por decisión explícita del usuario del 2026-12-01, el proveedor de producción
    será un bucket privado AWS S3 detrás de un único `StorageService`.
    `storage_key` corresponde al `objectKey`, nunca a una URL pública; el acceso
    sigue autorizado por el registro padre. Almacenamiento local solo para desarrollo.
    La integración se hará en F3/F5/F6, sin crear recursos AWS ni utilizar credenciales
    durante Fase 0.
22. **Notificaciones (F6):** `notificacion(usuario_id FK, tipo, entidad_id, mensaje,
    dedupe_key, leida_at NULL, created_at)`, UNIQUE(usuario_id,dedupe_key).
    `push_subscription(usuario_id FK, endpoint_hash UNIQUE, endpoint_cifrado,
    claves_cifradas, activo, revocado_at NULL)`; secretos no se incluyen en auditoría.
    `notificacion_entrega(notificacion_id FK, suscripcion_id FK, intento, estado,
    proximo_intento_at)` con identidad de evento/dispositivo para reintentos controlados.
23. **Sincronización (F6):** `sync_operacion(actor_id FK, client_op_id UUID, entidad,
    entity_id UUID, base_version NULL, estado, error_codigo NULL, processed_at NULL)`
    referencia `(actor_id,client_op_id)` a `idempotency_record`; no duplica efectos ni
    guarda credenciales. `sync_cambio` futuro guarda eventos/tombstones y alcance de acceso;
    su cursor requiere orden de confirmación seguro, no solo updated_at o secuencia asignada
    antes de commit. Revocaciones y bajas deben llegar también al cliente autorizado.

Ampliaciones al modelo original: `idempotency_record`, `ingreso_revision`,
`anticipo_aplicacion`, `reembolso`, `deuda_abono`, detalle de obligaciones/aplicaciones
de liquidación, vínculos de archivo, entregas de notificación y registro de procesos.
Cada una evita pérdida de historia, duplicación, referencias sin FK o agregados ambiguos.
La materialización exacta de `sync_cambio` se acuerda con pwa antes de su fase.

## Relaciones principales (F1 con DDL; dominio F2+ todavía futuro)

```mermaid
erDiagram
    usuario ||--o| propietario : identifica
    usuario ||--o| piloto : identifica
    usuario ||--o{ auth_session : sesiones
    auth_session ||--o{ auth_refresh_token : rotaciones
    propietario ||--o{ linea : posee
    propietario ||--o{ tuc_tuc : posee
    linea ||--o{ linea_tuc_tuc : historial
    tuc_tuc ||--o{ linea_tuc_tuc : historial
    linea ||--o{ asignacion_piloto : historial
    piloto ||--o{ asignacion_piloto : historial
    linea ||--o{ cuota_esquema : vigencias
    cuota_esquema ||--|{ cuota_esquema_dia : importes
    linea ||--o{ cuota_diaria : obligaciones
    piloto ||--o{ cuota_diaria : responsable_historico
    pago_cuota ||--o{ pago_cuota_aplicacion : distribuye
    cuota_diaria ||--o{ pago_cuota_aplicacion : recibe
    tuc_tuc ||--o{ ingreso_taller : historia_fisica
    ingreso_taller ||--o{ ingreso_taller_detalle : repuestos
    repuesto ||--o{ ingreso_taller_detalle : catalogo
    ingreso_taller ||--o| credito_piloto : importe_aprobado
    credito_piloto ||--o{ compensacion : decision
    credito_piloto ||--o{ reembolso : decision
    piloto ||--o{ deuda_piloto : obligaciones
    piloto ||--o{ liquidacion_piloto : bajas
    liquidacion_piloto ||--o{ liquidacion_obligacion : agrupa
    liquidacion_piloto ||--o{ liquidacion_abono : recibe
    tuc_tuc ||--o{ dia_servicio : hechos
    tuc_tuc ||--o{ lectura_kilometraje : lecturas
    tuc_tuc ||--o{ mantenimiento_programa : configura
    linea ||--o{ impuesto_anual : permisos_y_asociacion
    tuc_tuc ||--o{ impuesto_anual : circulacion
    linea_tuc_tuc ||--o{ tarjeta_operaciones : por_municipio_y_anio
    linea ||--o{ renta_permiso : vigencias
    renta_permiso ||--o{ renta_cobro : mensual
    proveedor ||--o{ cotizacion : precios
    repuesto ||--o{ cotizacion : precios
    usuario ||--o{ notificacion : bandeja
    usuario ||--o{ push_subscription : dispositivos
    ingreso_taller ||--o{ ingreso_archivo : comprobantes
    archivo ||--o{ ingreso_archivo : vinculo
```

## Integridad temporal y concurrencia a implementar por fase

Las unicidades parciales `WHERE hasta IS NULL` resuelven asignaciones vigentes, pero
no evitan dos períodos históricos cerrados superpuestos. V2 añade exclusiones GiST
sobre rango y recurso (`linea_id`, `tuc_tuc_id`, `piloto_id`) mediante `btree_gist`
explícita; V1 no instala extensiones. El funcionamiento debe acreditarse ejecutando
PhaseOneSchemaIT, no por la presencia del DDL.
Si el entorno no permite esa extensión, antes de aplicar V2 se acordará una alternativa
con bloqueo del recurso padre y trigger bajo concurrencia: no sustituir por consulta
previa sin bloqueo. El mismo criterio aplica a esquemas y rentas. Intervalos adyacentes
están permitidos; intervalos vacíos o invertidos no.

Pagos bloquean cuotas pendientes y crédito/anticipo fuente en orden estable
`fecha,id`, revalidan saldos y responsabilidad, insertan aplicaciones y actualizan
snapshots/versiones dentro de la transacción. Selección manual requiere permiso explícito.
Cuota/renta/servicio conserva índice único natural, incluso si dos jobs compiten.
Los procesos históricos consultan vigencias de cada fecha y no el estado actual.

Reasignar vehículo cierra vínculo anterior, abre el siguiente y crea ambos trámites
de operaciones; no cambia al piloto ni las cuotas anteriores. Baja del piloto confirma
la liquidación histórica sin duplicar obligaciones, cierra asignación y revoca acceso
en transacción coordinada. Cualquier uso de créditos durante ese cierre requiere
selección explícita: nunca se netean automáticamente los saldos, conforme a D-010.
Los agregados entre tablas (totales de ingreso, saldo de crédito, aplicaciones de pago)
no caben en CHECK de fila: servicio transaccional y pruebas concurrentes son obligatorios.

## Consultas e índices previstos

- Pendientes: `cuota_diaria WHERE linea_id=:linea AND piloto_id=:responsable AND
  estado IN ('PENDIENTE','PARCIAL') ORDER BY fecha,id`, suma esperado-pagado.
  Histórico pertenece al piloto de la obligación, no al actual por join de asignación vigente.
- Frecuencia de repuesto: join detalle/ingreso filtrado por `tuc_tuc_id` y `repuesto_id`,
  `lag(fecha_ingreso)` con orden `fecha_ingreso,id`; diferencia porcentual solo si precio
  anterior >0. Reporte muestra estado de revisión y no mezcla vehículos de una línea.
- Cotización: `row_number() OVER (PARTITION BY proveedor_id ORDER BY fecha_cotizacion
  DESC,id DESC)` por repuesto; filtrar rn=1 y ordenar precio, distinguiendo vigencia.
- Reportes agregan cada fuente primero antes del join para impedir multiplicación
  cuota×detalle×archivo. Ingreso: pago efectivo/transferencia separado de compensación;
  renta desde cobro PAGADO. Egreso: ingreso de taller aprobado una vez, gastos no
  ligados a taller e impuestos PAGADO una vez. Tarjetas de operaciones sin egreso propio.
  Fecha efectiva y asignación snapshot determinan atribución, no la asignación actual.
- Propuestas de índices deben confirmarse con `EXPLAIN (ANALYZE, BUFFERS)` en datos
  representativos durante su fase. No hay planes de ejecución de negocio medidos en F0.

## Flyway y operación segura

Ubicación única `backend/src/main/resources/db/migration/`; migraciones coordinadas
por database y numeración serial asignada al integrar. Nunca editar una versión ya aplicada.
`ddl-auto=validate`, `clean-disabled=true`, `baseline-on-migrate=false`, esquema/default
schema `tuctuc`; Flyway mantiene su propio historial. No usar `repair` para ocultar errores.
Cada cambio posterior agrega tablas/columnas/índices de forma compatible y valida datos
antes de endurecer restricciones. Una base con tablas existentes requiere inspección
y plan de adopción; no activar baseline automáticamente ni borrar para instalar V1.

Migrador con DDL separado del usuario de ejecución con mínimo DML; auditoría INSERT/SELECT
y sin UPDATE/DELETE/TRUNCATE, además del trigger. PostgreSQL solo en red interna en
producción. Credenciales vía entorno; no SQL con contraseñas versionadas.
Respaldo antes de cambios y restauración ensayada son requisitos operativos, no se
consideran completados por este documento. No ejecutar `clean`, `DROP`, `down -v`
ni purgas sobre información existente como mecanismo de rollback.

Versiones posteriores se asignarán al integrar: F1 seguridad/flota/historia y tarjetas
mínimas necesarias para reasignación, F2 cuotas,
F3 taller/servicio/archivos, F4 créditos/liquidaciones, F5 gastos/permisos/rentas,
F6 sincronización/notificaciones y F7 consultas/auditoría ampliada. Las FK de catálogos
creados después se incorporan cuando exista su destino, sin placeholders falsos.

## Verificación y límites

`TechnicalFoundationsIT` usa Testcontainers 2 (BOM de Spring Boot 4.2.0),
`postgres:16-alpine`, Flyway real y JDBC;
es opt-in con `./mvnw -Pintegration verify` desde `backend/` (en Windows `mvnw.cmd`).
Comprueba migración/reaplicación, tablas técnicas solamente, unicidad por actor,
hash/versión inválidos, estado/resultado, dos reservas concurrentes, rollback de reserva y auditoría inmutable.
No usa H2 ni omite silenciosamente las pruebas si Docker no está disponible.
`database/verify_foundations.sql` permite inspección manual de solo lectura.

Fase 1 prepara `PhaseOneSchemaIT`: 14 pruebas reales PostgreSQL 16 para upgrade desde
V1 con datos existentes, extensión/schema exacto sin tablas F2, normalización y
unicidad de identidad, FK/perfiles, hashes/rotación y checks temporales, claves físicas,
solapamientos históricos por ambos recursos, adyacencia e intervalos inválidos,
asignaciones concurrentes, historiales, tarjetas por municipio/año/31 diciembre,
rollback conjunto y separación de asignación de piloto/vehículo. **Preparadas, aún
no ejecutadas ni aprobadas** al entregar V2; el principal coordina su ejecución cuando
las clases de seguridad y backend estén estabilizadas. TechnicalFoundationsIT fija
`Flyway.target("1")` para conservar la regresión exacta de V1 sin depender de V2.
V1 SQL permanece inmutable. `PhaseOneSchemaIT` fija target2 y prueba V1→V2.

Verificación definitiva ejecutada por el principal el 2026-12-01 con Java 21 y
Spring Boot 4.2.0: compilación correcta, Testcontainers 2.0.5 y PostgreSQL 16.16 real.
`TechnicalFoundationsIT`: **8 pruebas aprobadas, cero fallos, errores o saltos**.
`StartupIT`: **1 prueba aprobada, cero fallos, errores o saltos**, con Flyway V1
aplicada, Hibernate 7.4.15 inicializado y salud `UP`. Los reportes se encuentran en
`backend/target/failsafe-reports/` (salida generada no versionada); los XML de ambas
suites confirman los resultados. Esta ejecución reemplaza la evidencia provisional
del daemon inicialmente ausente y las comprobaciones previas sobre Spring Boot 3.

Estas pruebas acreditan los fundamentos técnicos migrados y el arranque integrado;
no acreditan el modelo de dominio ni los 23 módulos futuros. Quedan para sus fases
las pruebas Q330/Q250/Q80, solapamientos,
generación histórica, doble compensación, autorizaciones y replay completo HTTP.

Pendientes de decisión de negocio antes de materializar tablas correspondientes:
transferencias de responsabilidad, corte intradía de asignaciones/cuotas, corrección
de kilometraje, reglas de vencimiento/avisos de operaciones y uso de anticipos.
No se fijan saldos ni flujos irreversibles para resolver estas ambigüedades.

## Modelo materializado de Fase 2 (2026-12-03)

Las observaciones anteriores de Fase 0 se conservan como evidencia histórica.
V3–V6 materializan historia de actividad de usuario, esquemas semanales/motivos,
cuotas diarias, pagos, aplicaciones, exoneraciones por lote, ajustes y cursores de
procesamiento. Las migraciones son aditivas; V1/V2 se conservan intactas.
La obligación guarda original, exigible, pagado y contexto histórico. Triggers y
restricciones diferidas al commit verifican conservación del dinero y cadena de
ajustes; aplicaciones e historial monetario no se borran ni editan para corregir.
Una reversión mantiene el recibo y aplicaciones originales. Índices por línea/fecha,
responsable y pagos soportan las consultas autorizadas y paginadas. Una cuota por
línea/fecha y exclusiones de vigencias protegen concurrencia.
La cobertura histórica comienza en instalación real; no se extrapola el usuario
actual al pasado. Corte00:05 y anticipo manual ya confirmados para cuotas; detalles
vigentes en PHASE2_CONTRACTS y pruebas SQL/concurrencia en IMPLEMENTATION_STATUS.