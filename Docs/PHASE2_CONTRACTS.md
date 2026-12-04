# Contratos de Fase 2 — cuotas

Fecha2026-12-02. Responsable principal, con análisis architect/finance.
Este contrato concreta Fase 2 y las decisiones confirmadas por el usuario, incluidas
cuotas parciales manuales. Las propuestas de fases posteriores no quedan aprobadas
implícitamente. Evidencia en IMPLEMENTATION_STATUS.

## Stack y límites

Java21/Spring Boot4.2.0, JDBC/PostgreSQL16, Flyway, React/TypeScript/Vite/CSS.
Reutilizar CurrentActor/AccessActor, UUIDv7, Clock, AuditWriter e IdempotencyService
y el único cliente HTTP/CSRF existente. No implementar taller, rentas, crédito,
liquidaciones, S3 ni offline. No aceptar COMPENSACION_TALLER como cobro externo F2.

API base /api/v1. Importes como strings decimales, parseados mediante
common.money.Amounts; BigDecimal, escala2 sin redondeo silencioso, NUMERIC(12,2).
Fechas ISO; instantes UTC, fecha negocio America/Guatemala. Listados PageResponse
page0,size20,max100. Mutaciones Idempotency-Key UUIDv7, recibo mínimo de recurso y
relectura autorizada actual; versión para modificación. No DELETE ni edición libre
de cuotas históricas. Nombres/observaciones con límites y DTO cerrados.

## Autorización y bloqueos

ADMIN global; propietario sólo sus líneas; piloto sólo lectura de su línea vigente
y cuotas cuyo responsable histórico sea él. El piloto no ve deudas/identidades de
pilotos anteriores aunque usaran la misma línea. Un propietario puede cobrar al
piloto histórico de su línea sin exigir que siga asignado. No transferir propiedad.

Autorizar antes del recibo/replay y dentro de la transacción después de esperar
bloqueos. Orden: recibo, advisory flota74012001, identidad/revalidación de actor,
línea y filas monetarias ordenadas. No usuario→flota ni bloqueo administración→flota.
La exclusión SQL es última barrera; no sustituye transacciones ni permisos.

## Historia de actividad de usuario (V3)

Tabla interna usuario_estado_historial, PK(usuario_id,desde), activo, desde/hasta
TIMESTAMPTZ [desde,hasta), origen BASELINE/CREACION/CAMBIO; vigente único y exclusión
de intervalos. Baseline común al instante REAL de migración, jamás retroceder usando
created_at y estado actual. Triggers registran altas/cambios activo atómicamente,
sin secretos y sin nuevo intervalo para mismo valor. Consulta: desde<=corte y
(hasta IS NULL OR corte<hasta). Antes del primer intervalo: NO_EVALUABLE.

## Esquemas (independiente, acordado técnicamente)

GET /lineas/{id}/esquemas-cuota: lectura A/O/P en ámbito. Devuelve lista ordenada
por vigenteDesde descendente, limitada a100; DTO {id,lineaId,vigenteDesde,
vigenteHasta,version,dias:[{diaSemana:1..7,monto:string}]}.

POST misma ruta: A/O, {vigenteDesde,vigenteHasta,dias,reemplazaId?,versionReemplazada?}.
Exigir exactamente siete días ISO distintos, importes>=0. Vigencias DATE inclusivas
en entrada/salida; hasta null representa abierto. Desde debe ser mañana o posterior
en Guatemala; hasta>=desde. No crear ni editar esquemas pasados/hoy para fabricar deuda.
BD excluye rangos superpuestos por línea; extremos internamente semiabiertos.

Sin reemplazaId, insertar sólo si no solapa. Con reemplazaId/versionReemplazada
(ambos o ninguno), cerrar esquema anterior en nuevoDesde-1 y crear el nuevo en una
transacción. Requiere mismo ámbito/línea, versión y anteriorDesde<nuevoDesde, con
cola que alcance nuevoDesde. No editar sus importes; no tocar cuotas ya generadas.
No debe crear solapamiento con otro esquema futuro: fallo revierte cierre e inserción.
Respuesta201 Location y DTO actual; replay no duplica ni repite cierre.

## Catálogo de motivos (independiente, acordado técnicamente)

GET /motivos-no-entrega?q=&activo=&page=&size=: A/O; P403. DTO
{id,nombre,exonera,cuentaDiaTrabajado,activo,version}.
POST: A, {nombre,exonera,cuentaDiaTrabajado}, activo inicialtrue,201.
PUT /{id}: A, {nombre,exonera,cuentaDiaTrabajado,version},200.
PATCH /{id}/activo: A, {activo,version},200. Nombre trim1..120 único case-insensitive.
Sin seeds ni DELETE. Snapshot nombre/flags en cada cuota anotada/exonerada para que
editar catálogo no cambie pasado. Todas las mutaciones auditan y son idempotentes.

## Calendario y vista flota (contrato de lectura)

GET /cuotas/calendario?lineaId=&mes=YYYY-MM: ámbito A/O/P. Salida
{lineaId,numero,mes,dias:[CalendarDay],resumen:{montoEsperado,montoPagado,saldoPendiente}}.
Cada fecha del mes aparece exactamente una vez, sin fabricar obligaciones. CalendarDay:
{fecha,cuotaId:null|UUID,estado:PENDIENTE|PARCIAL|ENTREGADA|EXONERADA|SIN_CUOTA,
montoEsperado,montoPagado,saldo,fechaCubierta:null|date,motivo:null|string}.
P sólo observa cuotas propias de la línea vigente; otros días son SIN_CUOTA sin IDs,
importes ni motivos privados. Futuro/sin cuota neutro; ningún GET genera deuda.

GET /cuotas/flota?mes=&q=&page=&size=: A/O, PageResponse de filas con calendario
por línea y resumen mensual; distinguir deuda del mes de deuda acumulada si se añade.
GET /cuotas/pendientes?lineaId=&pilotoId=&page=&size=: ámbito anterior, filtros no
amplían permisos, orden fecha/id. GET /cuotas/{id}: QuotaDto plano autorizado.
GET /cuotas/{id}/aplicaciones?page=&size=: aplicaciones paginadas, incluidas las
de pagos revertidos, con fecha de pago y método; no se duplican en el detalle.

UI: calendario lunes-domingo, estados con texto/símbolo además del color, selección
de día sin escritura automática, responsive320. Componente puro QuotaCalendar recibe
month/days/onSelect/selectedDate; no decide reglas con reloj local ni inventa montos.

## Decisiones de negocio

1. **Confirmado por el usuario:** corte00:05 de America/Guatemala; piloto/vehículo
   elegibles a esa hora determinan la cuota del día. Cambios posteriores afectan
   desde el siguiente corte, sin cancelar la cuota ya generada. A/O deciden exoneración.
2. **Confirmado por el usuario:** anticipo reservado al mismo piloto+línea y
   aplicación sólo por decisión explícita ADMIN/propietario.
3. **Confirmado por el usuario:** antes de exonerar una cuota con pagos, revertir
   explícitamente el pago completo con motivo/auditoría y registrar el importe correcto.

Las tres decisiones están confirmadas. Los análisis PHASE2_FINANCIAL_ANALYSIS
y PHASE2_ARCHITECTURE_ANALYSIS documentan alternativas; no son aprobación de negocio.
Pagos por antigüedad, selección manual, importes parciales y preservación del excedente
están confirmados. El usuario añadió cuota parcial por tiempo trabajado: A/O
indican el monto exigible manualmente, con motivo y auditoría. No hay fórmula
automática por horas ni cambio silencioso del importe original del esquema.

## Pagos y correcciones confirmados (contrato independiente del corte diario)

POST /cuotas/pagos/simular y POST /cuotas/pagos: A/O en ámbito de línea;
{lineaId,pilotoId,fechaPago,monto,metodo,modoAplicacion,cuotasSeleccionadas,observacion}.
Método EFECTIVO/TRANSFERENCIA; modo ANTIGUEDAD/SELECCION. fechaPago<=hoy Guatemala.
ANTIGUEDAD exige lista vacía; SELECCION exige IDs no vacíos, únicos y del mismo
piloto+línea, ordenados por fecha/id al aplicar, sin derramar a otros días.
Sólo cuotas existentes PENDIENTE/PARCIAL; no mezclar responsables históricos.
Se permite anticipo sin deuda si el piloto está asignado a la línea; un responsable
histórico se admite si existen obligaciones suyas en esa línea. No crear relación
de negocio para un piloto ajeno por enviarlo en el DTO.

Simular no escribe ni reserva. Confirmar recalcula bajo bloqueo; recibido positivo,
aplicaciones positivas y acotadas al saldo. Excedente queda en montoSinAplicar del
mismo pago fuente, piloto y línea. No se aplica automáticamente ni genera crédito.
POST confirmado201, GET /cuotas/pagos/{id} y GET /cuotas/pagos?lineaId=&pilotoId=
con paginación; P sólo pagos propios de línea vigente. Salida Payment:
{id,lineaId,pilotoId,fechaPago,montoRecibido,montoAplicado,montoSinAplicar,metodo,
estado:CONFIRMADO|REVERTIDO,observacion,version,aplicaciones:[{id,cuotaId,fecha,
monto,origen:PAGO|ANTICIPO,aplicadoEn}],reversion:null|{motivo,fecha}}.
Preview devuelve {montoRecibido,montoAplicado,montoSinAplicar,aplicaciones:[
{cuotaId,fecha,monto,saldoRestante,estadoResultante}]} sinIDs de aplicación persistida.

POST /cuotas/pagos/{id}/aplicar-anticipo: A/O,
{monto,modoAplicacion,cuotasSeleccionadas,observacion,version}; misma selección,
piloto/línea derivados del pago fuente. Monto positivo<=remanente y<=deuda destino;
rechazar si no se puede aplicar el monto solicitado completo. Registrar aplicaciones
con origen ANTICIPO, sin nueva entrada de efectivo ni otro pago recibido. Incrementa
versión del pago, exige CONFIRMADO y retorna Payment actual. No transferir ni reembolsar.

POST /cuotas/pagos/{id}/revertir: A/O, {motivo,version}, retorna Payment actual.
Reversión completa explícita: conserva recibido, receptor y TODAS las aplicaciones
históricas, marca REVERTIDO y motivo/actor/instante. Deja remanente disponible0 y
recalcula cuotas restando todas las aplicaciones de ese pago, incluso las de anticipo.
Las aplicaciones sólo cuentan si el pago fuente está CONFIRMADO. No borrar ni editar
montos originales. No es un reembolso automático: al corregir el registro se debe
volver a registrar el dinero realmente conservado, incluido anticipo si corresponde.
Repetir otro comando de reversión contra REVERTIDO devuelve conflicto; replay
idempotente del mismo comando devuelve el recurso vigente sin repetir efectos.

POST /cuotas/exonerar: A/O,{lineaId,desde,hasta,motivoId,observacion}; rango inclusivo
máximo366días, hasta<=hoy, motivo activo exonera=true. Actúa sobre cuotas existentes
del rango, sin crear cuotas para días neutros; exige al menos una. Si alguna está
EXONERADA o tiene aplicaciones vigentes, rechazar TODO el lote sin cambios: primero
revertir explícitamente esos pagos. Guardar lote duradero, snapshot nombre/flags,
actor y cuotas afectadas. Retorna {id,lineaId,desde,hasta,cuotas:[Quota]}; replay
consulta el lote autorizado actual. GET /cuotas/exoneraciones/{id}: A/O en ámbito.

PATCH /cuotas/{id}: A/O,{motivoId,observacion,version}; sólo anota no entrega en
PENDIENTE/PARCIAL con motivo activo exonera=false y snapshot de sus flags/nombre.
No cambia montos ni responsable ni fecha. Toda mutación es transaccional,
idempotente, auditada y conserva versiones; nunca restar crédito de taller.

POST /cuotas/{id}/ajustar-monto: A/O,{montoExigible,motivoId,observacion,version}.
Exige cuota no EXONERADA, sin aplicaciones vigentes (revertir primero si tiene),
motivo activo exonera=true y0<=nuevoExigible<=montoEsperado. Registra evento
cuota_ajuste inmutable con antes/después, motivo, actor, instante y versiones.
Preserva el original. Exigible0 es EXONERADA con fechaCubiertaNULL, sin exigir lote.
Exigible positivo sin pago es PENDIENTE; pagar exactamente ese importe es ENTREGADA.
Ejemplo original110,exigible50,pago50: exonerado60,saldo0. Toda modificación posterior
del exigible requiere otra decisión explícita versionada; no recalcular desde esquemas.

QuotaDTO: {id,lineaId,pilotoId,tucTucId,fecha,montoEsperado,montoExigible,
montoExonerado,montoPagado,saldo,estado,fechaCubierta,motivo,version,pilotoNombre}.
Saldo EXONERADA0; de las demás exigible-pagado sin negativos. MontoExonerado es
esperado-exigible, no efectivo recibido. FechaCubierta es MAX(fecha_aplicacion) de
apps efectivas al quedar cubierta. PAGO usa fechaPago y sólo aplica cuotas con
fecha<=fechaPago; una selección posterior exige registrar anticipo y aplicarlo
explícitamente. ANTICIPO usa fecha Guatemala de la decisión manual. aplicado_en
siempre es timestamp servidor de registro, separado de la fecha real declarada.
Reversión quita cobertura si vuelve a quedar deuda. Lecturas usan estos importes,
sin activar generación en GET. Ninguno de estos endpoints crea cuotas ficticias.

GET /cuotas/responsables?lineaId=&q=&page=&size: PageResponse de{id,nombre} para
selección de responsable actual/histórico en el ámbito financiero de la línea.
P sólo su identidad en línea vigente. No concede acceso al perfil privado completo.
GET /cuotas/calendario admite mes omitido y usa mes actual del servidor; devuelve
también fechaActual de Guatemala para que formularios no dependan del reloj local.

## Aceptación

V1/V2 inmutables; migraciones sólo database. Nuevas tablas sin semillas y sin borrar datos.
Pruebas PostgreSQL real: permisos/scope, vigencias, versiones, replay y rollback,
concurrencia, generación/historia/cursor, caso330−250=80, selección, anticipos y
exoneración según decisión. Frontend integrado, E2E en QA separado, builds y revisión
independiente sin críticos/altos antes de completar F2. Los resultados F1 no acreditan F2.
