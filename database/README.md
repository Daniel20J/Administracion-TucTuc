# Base de datos

El modelo y sus límites están en [DATABASE.md](../docs/DATABASE.md).
La única fuente de cambios aplicables es
`backend/src/main/resources/db/migration/`, gestionada por Flyway.
No ejecutar SQL del documento de análisis como si fuera una migración.

Fase 0 contiene únicamente las tablas técnicas `tuctuc.audit_log` y
`tuctuc.idempotency_record`; no incluye seeds ni tablas de negocio.
Fase 1 añade V2 de seguridad y flota según `docs/PHASE1_CONTRACTS.md`, con btree_gist
explícita para exclusiones históricas; el migrador necesita CREATE en la base o
aprovisionamiento previo de la extensión por DBA. Sin tablas financieras ni seeds.
`TechnicalFoundationsIT` conserva target1; `PhaseOneSchemaIT` prueba upgrade V1→V2.
Al entregar V2 sus 14 pruebas están preparadas y pendientes de ejecución integrada.
Las pruebas reales se ejecutan con Docker disponible:

```powershell
Set-Location backend
.\mvnw.cmd -Pintegration verify
```

`verify_foundations.sql` solo inspecciona metadatos de la base ya migrada:

```powershell
psql --host localhost --username <usuario> --dbname <base> --file database/verify_foundations.sql
```

La contraseña se proporciona por el mecanismo seguro de la instalación, no como
argumento ni archivo versionado. Este comando no inicia PostgreSQL ni aplica V1.
La disponibilidad de `psql` y el puerto local dependen del entorno de desarrollo.
No se habilita exposición pública de PostgreSQL.

## Preparación histórica de Fase 2

`V3__user_activity_history.sql` añade `usuario_estado_historial` sin modificar V1/V2,
datos de identidad ni reglas de cuotas. PK compuesta `(usuario_id, desde)`;
`activo`, `desde`, `hasta`, `origen`. El baseline de cuentas existentes empieza en
un instante común del servidor durante la migración, nunca en `usuario.created_at`.
Los orígenes son BASELINE, CREACION y CAMBIO. No se guardan secretos ni credenciales.

Un trigger de `usuario` captura altas y cambios reales de `activo` dentro de la
misma transacción, incluso si procede de bootstrap o baja de piloto. Escribir el
mismo valor no añade intervalo. Los períodos son `[desde,hasta)`, hasta NULL vigente;
índice único parcial y exclusión GiST impiden dos estados actuales o solapados.
Los cambios repetidos conservan intervalos no vacíos a precisión de microsegundo.

La tabla no admite edición directa, cierre manual, inserción ni borrado por la
ruta ordinaria. El trigger interno sólo puede cerrar la fila vigente y añadir la
siguiente. Esto no pretende defenderse del propietario del esquema/DBA, que puede
alterar triggers; producción requiere separar roles de migración y ejecución.
No hay un endpoint de corrección ni ampliación retroactiva de esa cobertura.

Para un corte histórico `:corte`, buscar por `usuario_id` con `desde <= :corte`
y `(hasta IS NULL OR hasta > :corte)`. Si no existe fila, el estado es
**NO_EVALUABLE**, no falso, ni el `activo` actual: no se debe inventar deuda anterior
a la primera cobertura. La política de corte diario y financiera sigue pendiente
de respuesta y no queda aprobada por esta migración técnica.

`UserActivityHistoryIT` prepara ocho casos PostgreSQL16: upgrade V2→V3 preservando
cuentas y baseline honesto, altas, cambios atómicos/intradía, no-op, rollback,
protección de historia, exclusión ante defecto de un trigger y cambios concurrentes.
**No ejecutados por database**; el principal coordina Maven y registra la evidencia.

## Catálogos independientes de Fase 2 (V4)

`V4__quota_catalogs.sql` añade `cuota_esquema`, `cuota_esquema_dia` y
`motivo_no_entrega`. No genera deuda, pagos, anticipos ni datos de ejemplo.
Vigencias DATE inclusivas, hasta NULL abierto, sin solapamiento por línea mediante
exclusión GiST. Días ISO1–7 y montos no negativos NUMERIC(12,2); exactamente siete
días y entradas decimales sin redondeo se validan en el servicio transaccional.
Motivos con nombre trim único case-insensitive, flags obligatorios y versión.

`QuotaCatalogSchemaIT` prepara ocho casos de upgrade V3→V4, conservación de historia,
CHECK/FK/unicidad/exclusión, importes, rollback y concurrencia. Database no ejecutó
Maven ni aplicó esta migración a la base personal; el principal coordina la prueba.
El alcance exacto y el modelo se describen en docs/DATABASE y PHASE2_CONTRACTS.

## Ledger monetario de cuotas (V5)

V5 añade `cuota_diaria`, `pago_cuota`, `pago_cuota_aplicacion`, `cuota_ajuste` y
`cuota_exoneracion_lote`; no crea cuotas/pagos de ejemplo ni ejecuta generadores.
Mantiene esperado original, exigible ajustable explícitamente y pagado vigente.
Pagos/apps respetan línea+piloto y fecha; anticipos siguen en el mismo pago fuente.
Reversión conserva aplicaciones; lotes, aplicaciones y ajustes no se editan/borran.

Triggers de statement comparten advisory74012001 antes de locks de filas y
constraint triggers diferidos verifican conservación de recibido/remanente/apps,
sumas pagadas por cuota y cadena del importe exigible al COMMIT. No modificar
importes a mitad de operación fuera de una transacción. Ajuste sin pago vigente
requiere evento, motivo y versiones; no hay fórmula automática de trabajo parcial.

`QuotaLedgerSchemaIT` contiene catorce casos preparados sobre PG16, incluido
Q110×3−Q250=Q80, rollback, reversión, ajuste, anticipo y concurrencia. No ejecutados
por database; el principal registra el resultado real y la aplicación local.

## Recuperación del generador (V6)

V6 crea cursor técnico, ejecuciones por fecha y lotes manuales finales. Inicializa
únicamente `CUOTAS_DIARIAS` con cobertura NOW real y sin fecha procesada; no cuotas
ni pagos. El primer corte00:05 Guatemala debe ser mayor o igual a esa cobertura.
Cursor no retrocede ni cambia cobertura; éxitos por fecha son únicos y fallos
admiten nuevos intentos con código seguro sin datos SQL ni texto sensible.

Lotes y ejecuciones son append-only. El lote manual incluye todos sus contadores,
un máximo366 fechas contiguas y actor; vacío significa0 fechas y sin desde/última.
Job porfecha y manual transaccional reutilizan advisory74012001. El registro de
fallo en REQUIRES_NEW se realiza después del rollback exterior, nunca mientras
retiene el mismo lock. La prueba de recuperación funcional pertenece al servicio.

`QuotaProcessSchemaIT`: ocho casos PG16 preparados para migración/cobertura,
progreso sin cuotas, unicidad/reintentos, contadores y códigos, lotes, rollback,
protección de metadatos y concurrencia. Database no ejecutó Maven; principal coordina.
