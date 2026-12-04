# Integración técnica propuesta de Fase 2

Fecha: 2026-12-02. Responsable: architect. Análisis previo a implementación;
no acredita migraciones, endpoints, procesos o pruebas ejecutados. El principal
consolidará el contrato definitivo después de las respuestas de negocio.

## Alcance y fuentes

Fase 2 comprende esquemas, cuotas diarias, pagos/abonos, motivos y exoneraciones,
calendario mensual por línea y vista mensual de flota. Mantener Java21,
Spring Boot4.2.0, PostgreSQL16, JDBC por feature y Flyway. No implementar
reconocimiento de crédito, compensaciones de taller, liquidaciones, rentas,
mantenimiento, archivos/S3 ni sincronización offline de fases posteriores.

Se consultaron AGENTS, PLANS, ARCHITECTURE, BUSINESS_RULES, DESIGN_SYSTEM,
IMPLEMENTATION_STATUS, PHASE1_CONTRACTS, DECISIONS, API, DATABASE, reque.txt,
PROMPT-MAESTRO, contenido XML de ambos DOCX y ambas capturas. Las reglas de
cuotas se concentran en módulos5–7 y procesos en sección9 del maestro; el análisis
DOCX apartado4.1 respalda montos por semana, responsabilidad histórica,
aplicaciones individuales y calendario. Las cifras de capturas son ejemplos.

F1 tiene aceptación registrada:53 backend,31 frontend y10 E2E. Eso verifica
sus fundamentos; ninguna de esas cantidades acredita F2 todavía.

## Componentes que deben reutilizarse

- `common.security.CurrentActor`, `AccessActor`, `Role` y `UserDirectory`:
  identidad y autorización vigentes, sin nuevos filtros ni autenticación.
- `common.idempotency.IdempotencyService.execute`: actor+UUIDv7+hash del comando,
  respuesta mínima `{id}` y transacción compartida. Autorizar antes del replay
  y cargar el recurso actual autorizado después. No guardar una fotografía
  de datos privados ni respuestas completas para resolver replay.
- `common.audit.AuditWriter`: metadatos transaccionales; origen SYSTEM mediante
  `recordSystem`, sin fabricar un ADMIN para ejecutar tareas programadas.
- `common.ids.UuidGenerator`, `common.config.TimeConfiguration` y Clock inyectado.
- `PageResponse` y ProblemDetail. Dinero BigDecimal/NUMERIC(12,2), salida decimal
  como string; validar escala máxima2 antes de persistir, sin redondeo oculto.
- Frontera de flota: `FleetService.lockFleet()` usa advisory xact74012001;
  consultas de ámbito pueden reutilizar `FleetAccess` o una interfaz pública
  de servicio acordada, sin exponer repositorios a controllers de cuotas.
- Frontend: única instancia `api/http.ts`, AuthContext y guards. Mantener CSRF
  contra cookie vigente, single-flight y access sólo en memoria. No crear
  otro cliente ni introducir código de almacenamiento offline durante F2.

## Brecha temporal que debe corregirse antes del generador

F1 conserva intervalos TIMESTAMPTZ `[desde,hasta)` para piloto–línea,
línea–vehículo, activación del vehículo y estados. Sin embargo `usuario.activo`
sólo existe como valor actual. Consultarlo para una fecha pasada impediría
generar una cuota que sí correspondía a un piloto entonces activo, o cobraría
cuando estaba inactivo si fue reactivado posteriormente.

Propuesta técnica acordable con database: añadir historial de actividad de
usuario desde la migración nueva, con intervalos no solapados, baseline explícito
al instante de migración y valor actual. No inferir actividad histórica a partir
de created_at, updated_at ni reconstruir intervalos completos con auditoría
parcial. Toda transición posterior debe insertar/cerrar historial en la misma
transacción que actualiza usuario y revoca sesiones. El alta de usuario también
debe registrar su primer intervalo; cubrir bootstrap y creación ordinaria.

El generador sólo procesa cortes para los que existe evidencia temporal completa.
Si se adopta corte00:05, las cuentas existentes al migrar más tarde ese día
tienen su primer corte evaluable al día siguiente. Registrar esa limitación;
no generar deuda prebaseline usando el estado actual. Una ampliación histórica
necesita evidencia y un contrato de corrección explícito, no backfill ficticio.

F1 no permite transferir propietario, usuario del perfil ni rol; conservarlo.
Así la propiedad vigente de la línea sigue siendo la frontera mínima segura.

## Decisiones de negocio que no quedan resueltas aquí

1. **D-P04, corte de la obligación diaria:** el maestro programa ejecución00:05
   para el día, pero no decide a quién cobrar cuando cambia piloto/vehículo/activo
   dentro del día. El principal consultó corte00:05, cierre del día o decisión
   manual. La hora de ejecución por sí sola no autoriza prorrateo ni deuda.
2. **D-P01, anticipos:** recepción de excedente está confirmada, pero aplicar,
   reembolsar o transferir requiere política. La alternativa explícita por
   mismo piloto+línea debe aprobarse; nunca compensar deuda de otro piloto.
3. **Exonerar con pagos:** está prohibido borrar aplicaciones. Elegir reversión
   íntegra del pago, convertir importe en anticipo o diferir esa corrección
   corresponde al negocio; no mutar una cuota pagada silenciosamente.

D-P02 reconocimiento de factura, D-P03 liquidación, D-P05 renta, D-P06 offline y
D-P07 avisos municipales no bloquean todo F2: sus capacidades siguen cerradas.
D-P08 restringe lectura histórica: no ampliar permiso de un piloto reasignado
ni de un propietario anterior. No implementar transferencias para resolverlo.

## Contratos REST candidatos

Base `/api/v1`, autorización servidor y CSRF en unsafe. UUIDv7 de operación en
`Idempotency-Key` para confirmaciones; simulación no guarda recibo ni efectos.
DTO de comando cerrado, paginación0/20 y máximo100; versión en cambios mutables.

### Esquemas y motivos

- `GET /lineas/{id}/esquemas-cuota`: ámbito de línea; P únicamente lectura mínima
  de su línea vigente. Devuelve id, vigencias, versión y siete importes.
- `POST /lineas/{id}/esquemas-cuota`: A/O, `{vigenteDesde,vigenteHasta,dias}`;
  días ISO1..7 sin duplicados, montos>=0. Conviene exigir los siete días para
  que omisiones no cambien una obligación por accidente. Cero no genera.
- Un esquema ya usado no cambia importes pasados. Para reemplazar un esquema
  abierto hay que definir comando explícito que cierre su cola futura y cree
  el nuevo en la misma transacción, con versión del anterior. Dos opciones
  técnicas: incluir `{reemplazaId,versionReemplazada}` en POST, o cerrar mediante
  ruta dedicada antes de crear. Recomendada primera opción atómica; el contrato
  definitivo debe fijarla antes de frontend/database. No editar montos de cuotas.
- `GET/POST /motivos-no-entrega`, `PUT /motivos-no-entrega/{id}` y
  `PATCH /motivos-no-entrega/{id}/activo`: A administra, O consulta necesarios.
  Campos nombre, exonera, cuentaDiaTrabajado, activo/version. No DELETE físico.
  Guardar snapshots de flags y nombre cuando se registra motivo en obligación;
  editar catálogo después no debe modificar historia ni futuros días de servicio.

### Lectura y calendario

- `GET /cuotas/calendario?lineaId=&mes=YYYY-MM`: A/O/P autorizados; todos los
  días del mes con fecha, cuotaId nullable, estado nullable, esperado/pagado/saldo,
  fechaCubierta y motivo mínimo. Día futuro/sin cuota es neutral; no presentarlo
  como PENDIENTE ni fabricar una cuota de importe0.
- `GET /cuotas/flota?mes=&page=&size=&q=`: sólo A/O, filas paginadas por línea,
  días y resumen. No cargar flota completa sin límite por ser un calendario.
- `GET /cuotas/pendientes?lineaId=&pilotoId=&page=&size=` y `GET /cuotas/{id}`:
  P requiere además cuota.piloto_id==su perfil y asignación vigente a esa línea.
  Una autorización de línea no permite ver cuotas del piloto anterior. No exponer
  identificadores/observaciones de otro piloto en celdas filtradas.
- Añadir lectura autorizada de pago por id y aplicaciones, y listado paginado
  por línea/piloto si la pantalla muestra historial. No devolver datos de cuenta
  del receptor innecesarios al piloto. Definir ruta concreta al cerrar contrato.

### Pagos y abonos

- `POST /cuotas/pagos/simular` y `POST /cuotas/pagos`: A/O, entrada base ya
  documentada en API: lineaId, pilotoId, fechaPago, monto string, metodo,
  modoAplicacion, cuotasSeleccionadas y observacion.
- Modo ANTIGUEDAD ordena por cuota.fecha y cuota.id. SELECCION sólo aplica a
  IDs seleccionados, todos del mismo piloto+línea; no derrama a otros días.
  Para una lista de IDs, ordenar por fecha+id es determinista; si el producto
  necesita importe por cuota debe usar otro DTO explícito, sin ambigüedad.
- Externos F2 aceptan EFECTIVO/TRANSFERENCIA. COMPENSACION_TALLER sólo nacerá
  desde decisión validada de crédito en fase posterior; rechazarlo en alta libre.
- Salida: pagoId, montoRecibido, totalAplicado, montoSinAplicar, aplicaciones
  con cuotaId/fecha/monto/estado/saldo y resumen actualizado. La confirmación
  recalcula bajo bloqueo aunque exista simulación. Conservar fecha de cuota,
  fecha real declarada de pago y timestamp servidor de registro como conceptos
  distintos; acordar validación de fecha futura y aplicación a deuda posterior.
- El recibo idempotente devuelve id del pago; el recurso confirmado debe permitir
  reconstruir el resultado sin tomar las cuotas seleccionadas como otro comando.
- Si se aprueba anticipo explícito, proponer comando separado sobre pago fuente
  que registre aplicación a cuotas del mismo piloto+línea, con versionado de
  saldo disponible y trazabilidad; no simular otra entrada de efectivo.

### Exoneraciones y motivos sin perdón

- `POST /cuotas/exonerar`: A/O, `{lineaId,desde,hasta,motivoId,observacion}`;
  límite de rango configurable y resultado de lote con id duradero para replay.
  Sólo motivos activos exonera=true y cuotas existentes autorizadas.
- Bloquear todas las cuotas del rango antes de cambiar; si alguna contiene pago,
  rechazar el lote entero hasta disponer de corrección financiera aprobada.
  Repetición del mismo comando no repite auditoría; no convertir un EXONERADA
  en otro hecho distinto por omitir clave de operación.
- `PATCH /cuotas/{id}` no es CRUD monetario. Candidato acotado:
  `{motivoId,observacion,version}` para anotar no entrega con motivo
  exonera=false, sin cambiar esperado/aplicaciones/responsable/fecha. Si no se
  cierra este contrato, mantener ruta cerrada y no anunciar edición libre.

## Persistencia y transacciones

Database centraliza nuevas migraciones, sin editar V1/V2 aplicadas. Entidades
candidatas ya previstas: cuota_esquema/dia, cuota_diaria, motivo_no_entrega,
pago_cuota y pago_cuota_aplicacion; anticipos según respuesta. Añadir lote de
exoneración y ejecución/progreso del generador si sus comandos devuelven UUID.

Cada cuota guarda línea, propietario snapshot si conviene reporte futuro,
piloto responsable, asignación piloto, asignación vehículo, vehículo físico,
esquema, fecha, instante de corte y monto esperado. No reconstruir responsable
ni monto desde las relaciones actuales al consultar. FK RESTRICT, UNIQUE
línea+fecha y checks de monto; esquema con rangos DATE no superpuestos. La
exclusión btree_gist ya está disponible desdeV2. Importes no negativos y aplicado
no superior a esperado; saldos se obtienen de movimientos válidos, no de cliente.

Confirmar pago/aplicaciones/actualizaciones de cuota/anticipo/audit/recibo en una
transacción. Orden propuesto: recibo idempotente del actor, lockFleet74012001,
revalidación de ámbito, filas de identidad necesarias, línea, cuotas ordenadas,
pago/anticipo fuente. Nunca usuario→lockFleet; un servicio que tomó un lock de
administración no debe pedir luego flota. No tomar flota en login/cambio password.
El lock global F1 privilegia corrección inicial; cambiarlo a locks por línea exige
refactor coordinado y pruebas, no números de advisory independientes por agente.

El job SYSTEM no usa IdempotencyService con actor ficticio/null inválido. Usa
sus propias claves únicas de ejecución/fecha, UNIQUE de cuota y auditoría SYSTEM.
En rutas usuario, identidad actual debe seguir activa al confirmar: no basta
que el JWT fuera válido antes de esperar por otro lock.

## Generación automática y recuperación

Una vez aprobado el corte financiero, Spring Scheduling configurable con zona
America/Guatemala, cron inicial00:05 según maestro y recuperación al arrancar.
No disparar generaciones desde GET/calendario ni usar la apertura del navegador
como sustituto del proceso. Proponer operación ADMIN de recuperación acotada
si se necesita ejecución manual, con recurso ejecución e idempotencia propia.

Registrar progreso por proceso: última fecha procesada con éxito, incluso si
no hubo ninguna cuota por domingo/monto0/sin líneas. No usar MAX(cuota.fecha)
como cursor. Serializar varias instancias mediante lock PostgreSQL y revalidar
cursor dentro de la transacción. Procesar una fecha por transacción para limitar
duración del lock y registrar resultado/contadores al confirmar. Avanzar cursor
sólo si la fecha terminó; error registra ejecución fallida en transacción aparte
para no desaparecer con rollback y no avanza cursor. Reintento seguro.

Elegibilidad se evalúa en el instante de corte usando intervalos de asignación,
activación vehículo, actividad de usuario y esquema de esa fecha. VARADO y
SIN_PERMISO no sustituyen las condiciones y no impiden cuota por sí solos.
No consultar tabla renta inexistente ni fabricar estado RENTADA: F2 no permite
crear rentas, y F5 deberá integrar su exclusión antes de habilitar ese módulo.
Conservar esa dependencia explícita, en vez de un adaptador que aparente leer
rentas productivas y siempre devuelvafalse.

## Frontend y validación exigida

Extender las rutas existentes con calendario Cuotas (A/O/P) y flota (A/O),
esquemas por línea y flujos de pago/exoneración sólo A/O. Usar navegación y
componentes propios; mantener tokens, Roboto y CSS personalizado. Colores de
cuotas verde/amarillo/rojo/gris/neutro siempre con texto/icono y detalle por día.
No activar enlaces de crédito/taller/rentas/reportes aún ausentes. Formularios
dinero envían string validado; totales definitivos vienen del backend. Mostrar
simulación como tentativa, remanente como anticipo cuando proceda y conflicto
si el saldo cambió, sin sobrescribirlo desde UI.

Antes de declarar F2 completa: PostgreSQL real V2→nueva versión, exclusiones de
esquemas, cuotas únicas bajo dos generadores, recuperación sin filas de cuota,
baseline de identidad, corte aprobado y cambio intradía, responsabilidad
histórica tras reasignación, permisos negativos A/O/P, idempotencia de pago,
conflicto de hash, simulación diferente de confirmación, rollback intermedio,
concurrencia sin saldo negativo, selección sin derrame, anticipo según política,
exoneración rango todo-o-nada y catálogo editado sin cambiar snapshot histórico.
Caso obligatorio Q110×3 y pagoQ250 produce110/110/30 y saldoQ80.

E2E real con QA aislado: alta esquema→generación→calendario→simulación→abono→
estado parcial/entregado→exoneración permitida→consulta de propietario/piloto,
negativas a otro ámbito y responsive320/390/1366. No poblar la base personal con
fixtures; no usar la cuenta real ni registrar secretos en trazas. Mantener todas
las regresiones F1. Builds y revisión independiente son posteriores al contrato
y a implementación; este documento no afirma que hayan pasado.
