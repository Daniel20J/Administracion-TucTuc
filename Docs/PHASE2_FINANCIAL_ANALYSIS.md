# Análisis financiero de Fase 2

Fecha: 2026-12-02. Responsable: finance. Este documento analiza reglas y propone
límites para que el principal y architect cierren contratos antes de SQL y código.
No acredita implementación ni pruebas ejecutadas. No resuelve por omisión las
decisiones de negocio pendientes.

## Alcance y fuentes

Fase 2 comprende esquemas semanales, generación diaria, pagos y abonos,
exoneraciones, calendario mensual por línea y vista de cuotas de la flota.
Se mantienen Java21/Spring Boot4.2.0, PostgreSQL16/Flyway, JDBC por feature,
API /api/v1, GTQ y America/Guatemala. Identidad, autorización, UUIDv7, Clock,
auditoría e idempotencia son los ya integrados en Fase 1.

Fuentes consultadas: AGENTS, PLANS, IMPLEMENTATION_STATUS, ARCHITECTURE,
BUSINESS_RULES, DESIGN_SYSTEM, DECISIONS, PHASE1_CONTRACTS, API y DATABASE;
reque.txt; PROMPT-MAESTRO secciones de permisos y módulos5–7; análisis DOCX
apartados4.1,5.3,7,8.4 y guía visual DOCX. Se consultaron ambas capturas.
Los ejemplos visuales no se convierten en saldos ni registros de producción.

El análisis DOCX propone generar la cuota del día a las00:05 Guatemala y recuperar
fechas cuando el servidor estuvo apagado. Esa programación no determina por sí
sola qué piloto responde si cambia la asignación dentro del día.

## Reglas confirmadas

- La obligación pertenece a la línea y conserva el piloto responsable histórico.
  Cambiar el vehículo no mueve esa obligación ni sustituye al piloto histórico.
- Un esquema tiene importe independiente por día semanal y vigencia. Un día con
  importe cero no genera cuota. Cambiar esquema no recalcula las cuotas existentes.
- La generación requiere piloto asignado, vehículo asignado activo, esquema vigente
  positivo y ausencia de renta vigente. VARADO/SIN_PERMISO/EN_TALLER por sí solos no
  exoneran. Taller y rentas aún no están implementados: no crear esos estados falsos.
- Una cuota es PENDIENTE sin aplicaciones, PARCIAL con abono menor al esperado,
  ENTREGADA al quedar cubierta y EXONERADA al no ser exigible por motivo explícito.
- Sólo PENDIENTE/PARCIAL suman deuda. No se permiten saldos negativos.
- ADMIN y propietario autorizado reciben pagos. PILOTO consulta, no cobra ni exonera.
- Se aplica por antigüedad, salvo selección manual autorizada. Nunca se utilizan
  pagos de un piloto para la deuda de otro por compartir línea.
- Cada aplicación conserva cuota, pago, importe y fecha; se distinguen fecha de
  obligación, fecha real de pago, instante de registro y fecha en que quedó cubierta.
- El excedente se conserva como pago adelantado, separado del crédito de taller.
  Su uso futuro y los cambios de piloto están pendientes D-P01.
- Exoneración individual/rango exige motivo. El catálogo declara exonera y
  cuentaDiaTrabajado. No elimina aplicaciones anteriores: si las hay, exige un
  flujo de corrección financiero explícito y auditado.
- Pagos, aplicaciones, saldos, auditoría y recibo idempotente se confirman juntos.
  No se borra un movimiento confirmado para corregirlo.

## Decisiones de negocio que necesitan respuesta

El principal ya consultó las siguientes decisiones. Las opciones propuestas no
están aprobadas mientras no llegue una respuesta explícita.

1. **Corte diario y responsabilidad intradía, D-P04.** Definir si la obligación se
   atribuye según el estado a las00:05, al cierre del día o mediante confirmación
   manual en días con transición. Aclarar el primer día de una asignación iniciada
   después del corte y el efecto de inactivación a mitad del día. Un horario del
   scheduler y una fecha del dispositivo no sustituyen esta regla.
2. **Anticipo, D-P01.** Definir si queda reservado al mismo piloto+línea y sólo se
   aplica por decisión posterior, si se autoriza uso automático para esa misma
   identidad o si se difiere el flujo. Nunca pasa automáticamente al reemplazo.
   Transferencias, reembolso y cambio de propietario permanecen sin autorización
   hasta concretar su contrato; no son una resta silenciosa del saldo.
3. **Exonerar una cuota con aplicaciones.** Definir si se exige reversión explícita
   del pago completo, una corrección que convierta el importe en anticipo o si se
   difiere ese caso. La opción elegida debe conservar dinero recibido, aplicaciones
   históricas y efectos sobre otras cuotas cubiertas por el mismo pago.

D-P02 sobre reconocimiento/redondeo de facturas, D-P03 sobre liquidación, D-P05
rentas, D-P06 offline y D-P07 avisos no deben bloquear indebidamente las cuotas
independientes de esos módulos. Tampoco se cierran implícitamente al iniciar Fase2.
D-P08 mantiene visibilidad mínima: PILOTO sólo su línea vigente y obligaciones
propias, sin exposición de deuda del piloto anterior ni de otras líneas.

## Contratos financieros recomendados, sujetos a arquitectura

### Esquemas y dinero

Usar importes JSON como cadenas decimales y BigDecimal en backend. El helper común
Amounts del principal valida escala2 sin redondeo y límite NUMERIC(12,2); no usar
double/float ni operaciones binarias del navegador para confirmar importes.
Importes de esquema son no negativos; pago y aplicación son positivos. Rechazar
NaN, notación no admitida, exceso de escala/rango y valores negativos.

Definir vigencia con extremos inequívocos y exclusión SQL por línea; no confiar
en una consulta previa sin bloqueo. Cambios sólo futuros. Para sustituir un esquema
abierto, cerrar su vigencia de forma explícita dentro de la operación de reemplazo
sin cambiar importes de cuotas generadas. Guardar siete días o interpretar ausentes
como cero, pero elegir una sola representación en contrato.

### Contexto histórico y generación

La cuota guarda línea, piloto responsable, asignación de piloto, vehículo y esquema
de origen, fecha e importe esperado histórico. La elegibilidad se evalúa según el
corte aprobado usando períodos de asignación y activación, no el estado actual.
Guardar los datos necesarios para explicar por qué se generó o se omitió una fecha.

V2 tiene historial del vehículo y asignaciones, pero usuario.activo sólo actual.
Una V3 debe establecer un historial honesto de identidad activa y actualizarlo al
crear/reactivar/desactivar cuentas. Su baseline empieza en el instante efectivo de
migración; no retroceder a usuario.created_at usando el flag actual. La recuperación
anterior a cobertura fiable no puede inventar deuda: devolver un caso no evaluable
o requerir tratamiento explícito definido por el principal.

Generación automática/manual comparte servicio: unique(línea,fecha), bloqueo
multiinstancia, recuperación con progreso persistido por fecha, registro de fallos
y auditoría SYSTEM. La ausencia de cuota por domingo/cero/inactividad también es
una fecha procesada; el progreso no se deduce sólo de MAX(fecha) en cuota_diaria.
No crear una identidad ADMIN falsa para ejecutar el scheduler ni recibir actorId
desde cliente. Bloqueo/checkpoint/efecto se confirman en orden y transacción coherentes.

### Pagos, selección y anticipos

Entrada recomendada: línea, piloto responsable, fecha real, importe, método,
modo ANTIGUEDAD/SELECCION, cuotas seleccionadas y observación. El servidor deriva
receptor de la sesión. No aceptar aplicaciones ya calculadas como autoridad.

ANTIGUEDAD ordena fecha e id para desempate dentro del mismo piloto+línea.
SELECCION sólo usa cuotas elegidas de ese contexto; no derrama el remanente sobre
cuotas no seleccionadas. Architect debe concretar orden entre seleccionadas y si
el cliente indica sólo ids o importes parciales por destino.

Simular calcula distribución sin reservar ni persistir dinero. Confirmar vuelve
a consultar/bloquear saldos y recalcula; si cambió el contexto, devuelve un resultado
actual o conflicto según el contrato cerrado. Reintentar la confirmación con la
misma clave no crea otro cobro; otro contenido con esa clave produce409.

El pago externo F2 sólo permite EFECTIVO/TRANSFERENCIA. COMPENSACION_TALLER debe
rechazarse en ese endpoint: requiere una decisión real de crédito F4 que origine
el pago dentro de su transacción. No crear crédito o efectivo simulado para aceptarlo.

Conservar por pago la identidad original, importe recibido, aplicaciones y remanente.
Aplicar un anticipo previamente recibido no crea una nueva entrada de efectivo ni
otro pago recibido. Registrar su aplicación con actor/instante y reducir remanente
bajo bloqueo, según la política que confirme el usuario.

### Motivos, exoneraciones y correcciones

Catálogo administrativo con nombre, exonera, cuentaDiaTrabajado y estado de uso.
Cada cuota afectada conserva snapshots de ambos flags y del motivo/nombre para que
editar un catálogo no cambie obligaciones ni futuros contadores históricos.
Un motivo con exonera=false puede explicar no entrega manteniendo deuda; no debe
convertirse en EXONERADA. El calendario distingue ambas acciones.

Rango se valida completo bajo transacción, autoriza todos los recursos y rechaza
cuotas futuras o inexistentes según contrato explícito; no generar obligaciones
ficticias sólo para exonerarlas. Si alguna tiene aplicaciones, aplicar la política
aprobada o rechazar sin cambios parciales. Auditar un lote con identificador estable
permite que el recibo V1 guarde sólo ese id y el replay vuelva a consultar datos actuales.

### Seguridad y consultas

ADMIN global; propietario sólo sus líneas; piloto sólo calendario/saldo propio en
línea vigente. Aplicar rol+ámbito antes de escritura y antes de replay. Un piloto no
ve deudas históricas ajenas aunque correspondan a su número de línea actual.
El cobro de obligaciones de un piloto anterior por ADMIN/propietario conserva al
responsable de esa deuda: no exigir que siga siendo el piloto vigente para cobrarla.

Calendario muestra obligación original, total aplicado, pendiente, estado, motivo
y fecha cubierta. Fecha sin cuota/futura permanece neutra, sin deuda estimada
presentada como generada. Vista flota paginada agrega sólo líneas autorizadas y
distingue totales del mes de deuda acumulada de períodos anteriores.

## Matriz de validación requerida

Este apartado describe pruebas por ejecutar después de implementar; no las da por aprobadas.

- Tres cuotas110.00 suman330.00. Pago250.00 produce aplicaciones110.00/110.00/30.00,
  estados ENTREGADA/ENTREGADA/PARCIAL, saldo final80.00 y remanente0.00.
- Pago mayor a deuda conserva diferencia exacta como anticipo sin saldo negativo;
  su aplicación depende de la respuesta D-P01 y nunca alcanza otro piloto.
- Selección manual no paga destinos no seleccionados; cuota ajena/exonerada ya
  pagada no se vuelve a cobrar. Simulación obsoleta no sobreaplica al confirmar.
- Pago parcial adicional completa una cuota y conserva todas sus aplicaciones;
  fechaCubierta corresponde al hecho efectivo, no a una edición posterior.
- Dos confirmaciones concurrentes no aplican más del saldo; una clave repetida
  ejecuta una vez; misma clave con otro importe/método/contexto produce409.
- Fallo intermedio revierte pago, aplicaciones, acumulados, auditoría y recibo.
- Esquema solapado se rechaza incluso con dos transacciones; cambiar importes
  futuros no altera cuotas históricas. Semana1=lunes, sábado configurable, domingo0.
- Generación repetida/concurrente/apagado/reanudación no duplica; fechas con cero o
  no elegibles avanzan progreso. Años bisiestos y límites UTC/Guatemala se verifican.
- Cambio de piloto/vehículo/inactivación alrededor del corte sigue la respuesta
  aprobada; no usa usuario.activo actual para reescribir elegibilidad anterior.
- Exoneración día/rango exige motivo, no borra pagos, conserva snapshot del catálogo
  y es atómica; cuota abonada sigue el flujo explícito aprobado.
- Motivo no exonera conserva deuda; cuentaDiaTrabajado se guarda para F3 sin crear
  un contador ni día_servicio ficticio en esta fase.
- ADMIN/propietario/piloto: consultas y negativas reales, ids ajenos, responsables
  distintos, revocación, CSRF en todas las escrituras y replay tras perder acceso.
- E2E login→esquema→generación→pago250→saldo80→calendario/roles→exoneración, con
  fixtures sólo en QA aislado y pantallas responsive con API real.

## Resultado de este análisis

Las fuentes sostienen el núcleo F2 y el caso330−250=80 sin ambigüedad. Las tres
respuestas de negocio anteriores son necesarias para cerrar generación/anticipos
y corrección de cuotas abonadas. Se puede continuar con contratos y componentes
independientes sin presentar esas decisiones como aprobadas. Migraciones quedan
centralizadas en database; manifiestos/configuración global/estado, en el principal.
No se modificaron fuentes de código, SQL, reglas existentes ni datos.
