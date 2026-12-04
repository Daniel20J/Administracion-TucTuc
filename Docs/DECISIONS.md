# Decisiones técnicas y pendientes de TucTuc Manager

Registro inicial de Fase 0, 2026-12-01. Responsable architect, acuerdos técnicos coordinados con principal y database. **Aceptado técnicamente** significa contrato para implementación; no afirma funcionalidad ni pruebas ejecutadas. Los asuntos de negocio pendientes no quedan aprobados por aparecer aquí.

## Decisiones aceptadas

### D-001 Monolito modular y fuentes canónicas

Aceptado y actualizado por D-015: Java 21/Spring Boot 4.2.0, PostgreSQL 16/Flyway, React/TypeScript/Vite y CSS personalizado. Paquete `com.tuctuc` por feature y rutas `/api/v1`. Canonizar `backend/` y `frontend/` reutilizando starters existentes y conservando originales, bajo control del principal. La guía de diseño ofrece alternativas MaterialUI/ASP.NET/TanStack/Zustand; no desplaza el stack vigente ni autoriza dependencias sin uso.

### D-002 Fase 0 sin negocio simulado

Aceptado. Documentación completa del objetivo, scaffold ejecutable y seguridad de denegación por defecto. Solo salud mínima `/api/v1/health` como ruta pública de aplicación; sin login, CRUD o finanzas de Fase1+, usuarios semilla, métricas con cifras ficticias ni procesos programados de negocio. La inicialización de proyectos compete al principal tras recibir propuestas y respetar la instrucción de esperar esas propuestas. Salud no prueba base disponible ni migraciones correctas.

### D-003 Identificadores dinero y fechas

Aceptado. UUIDv7 se genera en aplicación backend/cliente con implementación probada cuando exista dominio; PostgreSQL16 almacena uuid, sin exigir función generadora nativa. BigDecimal/NUMERIC(12,2) y JSON decimal como string evitan usar binary floating point para confirmar saldos. Date de negocio Guatemala, instantes auditoría TIMESTAMPTZ/ISO8601, Clock inyectable. La estrategia de redondeo de multiplicaciones no queda decidida sin D-P02.

### D-004 Modelo separado e historial

Aceptado por requisitos confirmados. Línea es identidad financiera; vehículo es identidad de mantenimiento/circulación; piloto responsable se guarda en cuota histórica. Reasignar no mueve piloto ni historial físico y crea dos trámites municipales. Fechas históricas consultan vigencias, no estado actual. Períodos de BD se definirán con extremos consistentes en DATABASE.md; no introducir cambios retroactivos que recalculen deuda sin permiso/auditoría.

### D-005 V1 solo infraestructura técnica

Aceptado en coordinación database. Esquema `tuctuc`, `audit_log` como nombre exigido por maestro y `idempotency_record` como ampliación técnica. Modelo completo de 23 módulos en DATABASE.md, migraciones de negocio por fase posterior. V1 no crea usuario/línea/piloto ni semillas. actor_id UUID técnico sin FK prematura a dominio; FK/identidad se integra en migración posterior cuando exista usuario. No es una concesión de identidad enviada por cliente: el futuro servicio deriva actor de sesión.

`audit_log` inicial guarda metadatos seguros; snapshots saneados se añaden cuando haga falta. `idempotency_record` usa actor+operation_id, hash, estado/resultado mínimo y consistencia temporal. Es infraestructura compartida; la futura `sync_operacion` añade trazabilidad y no implementa una garantía de reintentos independiente. V1 documenta esquema, no contiene un ejecutor de comandos ni autoriza endpoints de sync.

### D-006 Transacción idempotente y auditoría

Aceptado. El efecto de negocio, auditoría y resultado de operación se confirman en la misma transacción. Reintento idéntico no repite; otro contenido mismo id produce 409; autorización ocurre antes de replay. Un aborto no deja IN_PROGRESS sin recuperación. Claves monetarias no se eliminan por TTL arbitrario. Control optimista de versiones y bloqueos para operaciones financieras; restricciones SQL constituyen última barrera concurrente, no sustituyen permisos. No guardar secretos en hash material expuesto ni en response_body.

### D-007 Errores DTO y permisos

Aceptado. ProblemDetail con extensiones codigo/mensaje/errores/traceId preserva intención del maestro y añade estándar de Spring. Paginación con límites y orden permitido. DTO sin entidades ni secretos. El backend deniega por defecto, autoriza rol y propiedad en todas las rutas, archivos/exportación/sync. ADMIN administra personas/asignaciones/catálogos; propietario no adquiere permisos globales por ver un botón. OpenAPI debe distinguir operación real de propuesta futura.

### D-008 Prioridad de estado y elegibilidad

Aceptado como política técnica inicial de presentación determinista: RENTADA > SIN_VEHICULO > INACTIVO > SIN_PILOTO > EN_TALLER > VARADO > SIN_PERMISO > OPERANDO. Se conservan todas las causas y su historial, no solo la etiqueta ganadora. La prioridad no redefine negocio: cuota requiere asignaciones/activo/esquema/renta; taller, varado o sin permiso pueden generar y luego exonerarse. Día trabajado exige servicio efectivo y excluye esas causas. Cambiar prioridad visual no altera obligaciones históricas.

### D-009 Offline único y privado

Aceptado. Workbox para shell público; Dexie/IndexedDB por usuario para datos privados. Outbox de comandos y otra cola de archivos. UUIDs y versiones; provisional hasta confirmar; reautorizar al reconectar. No cachear indiscriminadamente respuestas autenticadas ni almacenar refresh en navegador persistente. Crear ingreso no es inmune a conflictos/duplicados por ser nuevo: se valida idempotencia, asociación y permisos. Se rechaza afirmación simplificada del DOCX de que registros nuevos «no chocan con nada».

### D-010 Crédito y liquidación explícitos

Regla confirmada. El análisis DOCX dice descontar crédito al dar baja; las respuestas de negocio y AGENTS exigen decisión del propietario/ADMIN y prohíben compensación automática. La vista previa puede mostrar escenarios, pero cierre no aplica crédito sin selección expresa, auditable y transaccional. El saldo excedente nunca se convierte en deuda negativa. No modificar saldos para resolver esta contradicción antes de implementar el flujo aprobado.

### D-011 Endpoint de historial por línea

Aceptado como conciliación de fuentes. Endpoint principal por vehículo `/tuc-tucs/{id}/historial-repuesto/{repuestoId}` según maestro. Se conserva ruta del DOCX por línea como alias futuro con `tucTucId` obligatorio y validación de pertenencia histórica. Nunca agrupar vehículos diferentes como si un repuesto fuera el mismo historial físico.

### D-012 Cobro al final de mes

Aceptado técnicamente según instrucción explícita del maestro: día pactado 29/30/31 que no existe en mes se ajusta al último día de ese mes. Se conserva día pactado para el próximo mes. No define prorrateo ni autoriza un cargo extra. Probar febrero bisiesto/no bisiesto.

### D-013 Cursor con commits concurrentes

Requisito de diseño aceptado; implementación diferida. `updated_at` por sí solo pierde empates y una secuencia asignada antes del commit puede perder commits tardíos si el cliente avanza más allá. Antes de Fase6 se define protocolo de cambios confirmados, ventana o solapamiento deduplicado con prueba de commits fuera de orden, tombstones y revocaciones. No marcar sync listo hasta probarlo.

### D-014 Evidencia y alcance de documentación

Aceptado. Todos los módulos M01–M23 quedan trazados y pendientes de negocio. No se convierte plan de prueba en resultado ni se declara compilación o migración verificada sin ejecutarla. Principales documentos del objetivo se crean ahora; SECURITY/PWA_OFFLINE/TESTING/DEPLOYMENT se completan por sus responsables cuando se concrete esa capacidad, preservando contratos de arquitectura. La documentación financiera y de acceso puede ampliarse, no relajarse para facilitar builds.

### D-015 Spring Boot 4 por instrucción explícita del usuario

Aceptado por instrucción explícita del usuario del 2026-12-01: utilizar Spring Boot 4, tal como fue creado el proyecto original; `Backend Tuc-Tuc/SistemaTucTuc/pom.xml` declara parent `org.springframework.boot:spring-boot-starter-parent:4.2.0`. Se fija por ello **Spring Boot 4.2.0** como objetivo del backend canónico. Esta instrucción posterior prevalece sobre las referencias a Spring Boot 3 en AGENTS y los documentos de origen. Se conservan los archivos de `docs/referencias/` como evidencia histórica y se explica aquí su sustitución parcial.

Java 21, monolito modular, PostgreSQL 16, Flyway, los contratos REST y las fases continúan vigentes. La adaptación de POM, starters, configuración, seguridad y pruebas debe realizarse con dependencias y APIs compatibles con Boot 4.2.0, manteniendo denegación por defecto y validaciones. No autoriza relajar seguridad, alterar reglas financieras ni adelantar módulos de negocio. El principal coordina la implementación y registra la evidencia real de compilación, pruebas y arranque; esta decisión documental no acredita por sí sola esa compatibilidad ejecutada.

### D-016 Bucket privado AWS S3 para imágenes y archivos

Aceptado por instrucción explícita del usuario: utilizar un bucket AWS para alojar imágenes y archivos en las fases posteriores. El proveedor objetivo es **AWS S3 privado**, detrás de un único `StorageService`; el adaptador local en volumen queda limitado al desarrollo. PostgreSQL conserva metadatos, asociación autorizada, hash, estado y `objectKey`, sin URL pública persistente. Una URL firmada, si se utiliza, es un mecanismo efímero de acceso y nunca el identificador almacenado del documento.

El backend valida sesión, rol y acceso al registro padre antes de entregar el contenido o generar una firma breve. Ningún secreto o credencial AWS se expone en frontend. TTL de firmas, permisos AWS, retención y operación se definirán antes de la integración; esta decisión no inventa valores ni concede acceso público. Se mantienen formatos/MIME/contenido permitidos, máximo 5 MB y cinco archivos por registro, compresión, idempotencia de fotografías y cola de archivos independiente de la entidad.

La integración inicial corresponde a comprobantes de taller en Fase 3, con ampliación documental en Fase 5 y sincronización en Fase 6. En Fase 0 se actualiza el contrato exclusivamente: no crear buckets, políticas ni otros recursos AWS, no utilizar credenciales y no implementar un adaptador que simule almacenamiento productivo. Se mantiene autorización sobre evidencia y no se eliminan documentos financieros confirmados por adoptar otro proveedor.

### D-017 Persistencia y frontera de identidad para Fase 1

Aceptado por principal: JdbcTemplate y repositorios SQL parametrizados por feature, servicios transaccionales y versionado explícito para identidad/flota, sin duplicar agregados en JPA. Security exporta Role, AccessActor, CurrentActor y UserDirectory; backend controla ámbito de flota sin otro sistema de autenticación. UUIDv7, auditoría e idempotencia V1 son infraestructura común. Los tipos, rutas y DTO exactos se fijan en [PHASE1_CONTRACTS.md](PHASE1_CONTRACTS.md); el principal integra manifests/configuración y evidencia de build.

### D-018 Protocolo concreto de sesión y bootstrap

Aceptado: JWT HS256 10 minutos, refresh opaco 7 días configurables con hash, sesión estable y rotación conservando hashes consumidos; reuso revoca sesión durablemente. Validar usuario activo, tokenVersion y sesión en cada request; access solo en memoria. Cookie refresh HttpOnly/Strict/Path auth, Secure por defecto excepto desarrollo HTTP explícito. CSRF en todas las unsafe, incluido login/refresh/logout. Bootstrap inicial solo CLI/perfil explícito y sin ADMIN existente, con bloqueo y variables sin defaults; no crea cuentas al arranque normal. Contraseña nueva mínimo12 caracteres y máximo72 bytes UTF8 BCrypt; username lower/trim regex sin@ para login inequívoco. El contrato incluye throttle persistente, cambio de contraseña revocando sesiones y protección de último ADMIN.

### D-019 Tiempo y ámbito restringidos de operaciones Fase 1

Aceptado: asignación, activación y estado a TIMESTAMPTZ servidor `[desde,hasta)`, sin programación ni retroactividad por cliente. No resuelve corte de cuota/servicio intradía D-P04. Propiedad y usuarioId/rol quedan inmutables; vehículo y línea de igual propietario al asignar. Reasignación conserva piloto y crea dos trámites mínimos; gestión de tarjetas sigue F5. Desasignar piloto sin reemplazo cierra vínculo y desactiva/revoca; desactivar cuenta no liquida ni borra vínculo. `/pilotos/{id}/baja` financiero permanece F4. El resolver F1 usa únicamente causas implementadas, sin RENTADA/EN_TALLER simulados. No se implementa cuota, saldo, mantenimiento ni AWS para completar esta fase.

## Decisiones pendientes con impacto acotado

### D-P01 Anticipos y cambios de piloto

Resuelto para Fase 2 por el usuario: anticipo reservado al mismo piloto y línea,
aplicado únicamente por decisión explícita de ADMIN o propietario autorizado.
El excedente se conserva y no paga deuda ajena ni se convierte en crédito de taller.
Reembolsos, transferencias y liquidaciones de fases posteriores siguen pendientes.

### D-P02 Reconocimiento redondeo y correcciones

Pendiente antes de aprobar facturas/pagos de taller: límite reconocido frente a monto pagado y total de factura, cantidades fraccionarias y escala admitida, modo/momento de redondeo y reversión de factura ya aprobada con crédito utilizado. Confirmado: dinero exacto no negativo, servidor recalcula, ninguna decisión excede saldo. Hasta cerrar esta decisión, no implementar reconocimiento que pueda producir o retirar crédito incorrecto.

### D-P03 Liquidación y aplicación a obligaciones

Pendiente antes de M13: esquema de ítems/orígenes y asignación de abonos posteriores a cuotas/otras deudas ya incluidas; permisos de propietario para abonar liquidaciones; reversión de cierre; decisión explícita de crédito al liquidar. Aplicar una sola ruta de cobro por obligación, sin crear doble deuda ni auto-neteo.

### D-P04 Granularidad temporal y mantenimiento

Resuelto para cuotas Fase 2 por el usuario: corte diario a las 00:05 Guatemala.
El piloto y vehículo elegibles en ese instante determinan la obligación del día;
reasignar o inactivar después no cancela ni traslada esa cuota automáticamente.
ADMIN o propietario autorizado puede exonerar o fijar manualmente un monto
exigible parcial con motivo y auditoría, conservando el original. Q110 original,
Q50 exigible y Q50 pagado deja saldo Q0, sin deuda residual de Q60.
Antes de modificar una cuota con aplicaciones vigentes se exige reversión
explícita completa del pago con motivo. No supone devolución automática de efectivo.
El cómputo de intervalos de mantenimiento y cambios retroactivos siguen pendientes
de sus fases; no se introduce prorrateo automático por horas.

### D-P05 Prorrateo de renta

Pendiente antes de primer cobro M18: mes inicial/final incompleto, inicio después del vencimiento pactado, cambios de precio, suspensión o abonos parciales. Confirmado: renta mensual, cobro único por mes y avisos −1/+4. Último día de mes D-012 no resuelve prorrateo.

### D-P06 Continuidad y salida offline

Pendiente de negocio/seguridad antes de habilitar caché privada offline: duración autorizada desde última validación, equipos compartidos, operaciones pendientes al salir/cambiar usuario, y retención/borrado. Confirmado: no login inicial offline, no datos entre usuarios, sesión/rol/propiedad/asignación revalidados online. Una revocación remota no se conoce instantáneamente sin conexión; la UI no debe prometer revocación inmediata en dispositivo aislado.

### D-P07 Avisos municipales

Pendiente explícita en DOCX/maestro: confirmar 30 y 7 días antes del 31 diciembre. Mantener configuración y pruebas parametrizadas; no fijarlos como única regla irrevocable. No bloquea modelado de tarjeta y vencimiento confirmado.

### D-P08 Propiedad histórica y acceso a recursos antiguos

Pendiente antes de transferencias de propiedad o ampliación de lectura: acceso de anterior/nuevo propietario a registros económicos del otro, piloto reasignado a registros propios antiguos y vehículos de propietarios distintos asignados a línea. Mantener por defecto ámbito vigente y consultas mínimas seguras; no inferir permiso histórico global de una FK antigua. No bloquea F0 ni flota inicial con propietario consistente.

## Validación documental realizada

Se contrastaron nombres/numeración de los 23 módulos con ambas fuentes; las reglas confirman separación línea/vehículo, no compensación automática y permisos de backend. Se revisaron ambas capturas y el texto XML de ambos DOCX, sin modificar originales. Los contratos futuros mantienen rutas del maestro y explican alias del análisis. Esta revisión es documental; builds, SQL y pruebas de aplicación corresponden al principal y responsables, con resultado en estado de implementación.
