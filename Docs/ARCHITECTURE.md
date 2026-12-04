# Arquitectura de TucTuc Manager

Fecha de definición: 2026-12-01. Responsable: architect. Fundamentos F0 entregados; Fase 1 autorizada para seguridad y flota conforme a [PHASE1_CONTRACTS.md](PHASE1_CONTRACTS.md). El resto de módulos se describe para implementación posterior. La presencia de un contrato o un modelo en estos documentos no acredita que exista una funcionalidad operativa. El estado verificable se registra en [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md).

## Fuentes y precedencia

Se revisaron AGENTS.md, PLANS.md, `referencias/reque.txt`, `referencias/PROMPT-MAESTRO.md`, ambos DOCX de análisis y diseño, y las capturas `imagen 1.png` e `imagen 2.png`. Las respuestas explícitas del negocio y las instrucciones vigentes prevalecen sobre recomendaciones tentativas. El maestro concreta el stack y los 23 módulos. Las discrepancias se resuelven en [DECISIONS.md](DECISIONS.md); no se presume aprobación de reglas financieras ambiguas.

La guía DOCX propone tecnologías alternativas; se toma como referencia visual, conservando Java 21 y CSS personalizado. Por instrucción explícita posterior del usuario, el backend utiliza **Spring Boot 4.2.0**, versión declarada en el POM del proyecto original. Esta decisión D-015 sustituye las referencias anteriores a Spring Boot 3 en las fuentes, que se conservan sin editar. Las capturas son referencia de composición e identidad, sin adoptar sus cifras de ejemplo como datos del producto.

## Estructura y límites

Un monolito modular Java 21 con Spring Boot 4.2.0 atiende una SPA React y una base PostgreSQL 16. El código ejecutable canónico residirá en `backend/` y `frontend/`. Los directorios iniciales `Backend Tuc-Tuc/SistemaTucTuc/` y `Frontend Tuc-Tuc/Sistema-TucTuc-PWA/` se conservan mientras el principal prepara y verifica la normalización; no se ejecutan dos aplicaciones canónicas paralelas.

```mermaid
flowchart LR
  UI[React TypeScript Vite] --> HTTP[Cliente HTTP central]
  UI --> LOCAL[IndexedDB por usuario y outbox futura]
  HTTP --> API[REST /api/v1]
  API --> AUTH[Autorización por rol y propiedad]
  AUTH --> FEATURES[Servicios del monolito por feature]
  FEATURES --> PG[(PostgreSQL 16)]
  FEATURES --> FILES[StorageService único]
  FILES --> S3[Bucket AWS S3 privado futuro]
  FEATURES --> OUTBOX[Eventos y notificaciones futuras]
```

Backend: paquete raíz `com.tuctuc`; módulos `auth`, `usuarios`, `personas`, `lineas`, `tuctucs`, `cuotas`, `taller`, `mantenimiento`, `cuentas`, `gastos`, `cotizaciones`, `impuestos`, `tarjetas`, `rentas`, `archivos`, `reportes`, `notificaciones`, `auditoria`, `sync` y `common`. Los 23 módulos funcionales de [REQUIREMENTS.md](REQUIREMENTS.md) no exigen 23 proyectos Maven ni 23 bases de datos.

Cada feature organiza controller, service, repository, entity, dto, mapper y validaciones según necesidad. Un controller valida entrada y llama a un servicio; la transacción y las reglas pertenecen al servicio. Los repositorios y entidades de un módulo no se consumen directamente desde controllers de otros módulos. Las llamadas entre módulos pasan por interfaces de servicio y DTO internos. `common` contiene infraestructura, errores, reloj, paginación e identidad técnica; no se convierte en un contenedor de reglas de todos los dominios.

En Fase 1 se concreta persistencia JDBC mediante JdbcTemplate y repositorios parametrizados, con transacciones y versiones explícitas, sin duplicar agregados en JPA/JDBC. Security publica Role, AccessActor, CurrentActor y UserDirectory; backend consume esa frontera y no crea autenticación paralela. Un generador UUIDv7 común y la infraestructura V1 de auditoría/idempotencia se comparten entre servicios. El principal integra dependencias/configuración global.

Frontend: `src/api/` mantiene una única instancia Axios; `auth/` mantiene sesión y guards; `features/` contiene páginas, servicios y esquemas por módulo; `components/`, `layouts/` y `styles/` pertenecen al sistema visual; `offline/` contiene una sola estrategia de persistencia y sincronización. No se duplican clientes HTTP, refresh ni gestores de colas por feature. Las dependencias de negocio se añaden al implementar su fase, evitando instalar toda la lista futura sin uso.

## Propiedad del dominio

- `lineas` controla línea, historial de estado y asignación línea–vehículo; `personas` controla pilotos, propietarios y asignaciones piloto–línea. Cambiar vehículo no traslada el piloto ni las cuotas a otra identidad.
- `tuctucs` controla el vehículo físico, activación e historial. `mantenimiento` controla programa, lecturas y días de servicio; su historial sigue al vehículo aunque cambie de línea.
- `cuotas` controla esquemas con vigencia, obligación diaria, pagos, aplicación y anticipos. Cada cuota conserva piloto responsable y monto de su fecha.
- `taller` controla ingreso, detalles, revisión y costos recalculados; `cuentas` controla crédito reconocido, deuda, compensación, reembolso y liquidación. La aprobación crea crédito; otra decisión expresa lo consume.
- `impuestos` diferencia tres obligaciones de línea y circulación de vehículo. `tarjetas` mantiene dos trámites municipales por reasignación, sin costo propio. `rentas` controla permiso arrendado y cobros mensuales.
- `archivos` valida acceso al registro padre y contenido; `reportes` consulta sin alterar saldos. `sync` reutiliza los servicios ordinarios, permisos y transacciones; no constituye un segundo backend con reglas propias.

Por decisión explícita del usuario D-016, el proveedor objetivo para imágenes y archivos es un **bucket privado de AWS S3**, detrás de un único `StorageService`. PostgreSQL conserva metadatos, asociación al registro padre, hash, estado de carga y `objectKey`; no persiste una URL pública ni una URL firmada como identidad del archivo. El adaptador local con volumen queda limitado al desarrollo y no define el almacenamiento objetivo de producción.

La lectura exige primero autorización backend sobre el registro padre; luego se entrega el contenido mediante el backend o mediante una URL firmada de corta duración. TTL, permisos AWS y política operativa se concretarán antes de habilitar la integración. No se distribuyen credenciales ni secretos AWS al frontend. Se conservan validación de MIME/contenido, máximo 5 MB por archivo, cinco archivos por registro y carga de fotografías idempotente, independiente del comando de entidad.

La integración de S3 se realizará inicialmente con comprobantes de taller en Fase 3 y se ampliará a los demás documentos en Fase 5 y sincronización en Fase 6. En Fase 0 solo se fija este contrato: no se crean buckets, políticas ni recursos AWS, ni se utilizan credenciales. Una firma o un objectKey conocido nunca sustituye la comprobación previa del ámbito autorizado.

## Transacciones e historial

La base usa esquema `tuctuc`, migraciones exclusivas de database y Hibernate `ddl-auto=validate`. Dinero: `BigDecimal` y `NUMERIC(12,2)`; JSON utiliza importes decimales como cadenas, sin depender de coma flotante JavaScript para confirmar saldos. Identificadores UUIDv7 generados en aplicación, almacenados como `uuid`; no se presupone generador UUIDv7 nativo en Java 21 ni PostgreSQL 16.

Las fechas de cuota, servicio, gasto e impuesto son fechas de negocio `DATE`. Los instantes de auditoría son `TIMESTAMPTZ` y se transmiten en ISO 8601. El calendario y los procesos usan `America/Guatemala`, moneda GTQ e interfaz es-GT. Un `Clock` inyectable permite fijar el tiempo en pruebas.

Los períodos de asignación y esquema se modelan sin superposición; los extremos se definen en [DATABASE.md](DATABASE.md). En F1 asignaciones/activación/estado usan TIMESTAMPTZ `[desde,hasta)` a instante servidor y sin fecha efectiva futura o retroactiva enviada por cliente. Cada consulta histórica usa la vigencia de esa fecha, sin sustituirla por el estado actual. Para Fase 2, D-P04 queda resuelto por el usuario: corte diario 00:05 Guatemala; los cambios posteriores no trasladan ni cancelan la obligación. Ajuste parcial o exoneración son decisiones explícitas y auditadas de ADMIN/propietario; el monto original se conserva. Los detalles de mantenimiento permanecen para su fase.

Un servicio transaccional confirma simultáneamente efecto monetario, aplicaciones, decisión de crédito, auditoría e idempotencia. Las restricciones únicas protegen duplicados incluso con varias instancias; bloqueo optimista mediante `version` detecta ediciones y bloqueo transaccional protege saldos concurrentes. El orden de bloqueo debe ser estable. Nunca se confía en una vista previa enviada por el navegador para determinar el resultado final.

Los movimientos confirmados se corrigen con reversión trazable; no desaparecen por DELETE. Los registros mutables admiten borrado lógico según dominio. Auditoría y movimientos inmutables no heredan mecánicamente un CRUD genérico.

## Seguridad por fase

Fase 0 prepara una política de denegación por defecto: solo comprobación de salud pública mínima, sin datos personales ni secretos. La ruta operativa acordada es `GET /api/v1/health`; si se habilita Actuator, su exposición queda limitada a salud mínima y documentada por el principal. No hay usuarios semilla, login ficticio, endpoint de negocio simulado ni bypass de Spring Security.

El contrato F1 fija ADMIN, PROPIETARIO y PILOTO, JWT HS256 inicialmente 10 minutos y refresh opaco inicialmente 7 días configurables con hash/rotación y sesión revocable. Cada request valida usuario activo, versión de tokens y sesión BD además de firma/expiración. Access token solo en memoria; cookie refresh HttpOnly/SameSite Strict/Path auth, Secure por defecto salvo desarrollo HTTP explícito. CSRF se exige en todas las rutas unsafe, incluyendo login/refresh/logout, con endpoint público de entrega de token. Refresh frontend single-flight. Bootstrap ADMIN exclusivamente CLI/perfil explícito con variables requeridas, bloqueo y ausencia de ADMIN; sin credenciales por defecto ni registro público. Los detalles compilables e interfaces están en PHASE1_CONTRACTS.

El propietario opera solo sobre sus recursos; el piloto solo sobre su línea vigente y operaciones permitidas. F1 prohíbe transferencias de propietario/rol/usuarioId y exige propietario coincidente al asignar vehículo. Cerrar asignación de piloto sin reemplazo desactiva/revoca, sin liquidación ficticia; reasignar atómicamente conserva cuenta y pierde acceso a línea anterior por ámbito. La baja financiera y push permanecen sus fases. Los filtros de interfaz complementan estas reglas, sin sustituirlas. Una decisión sobre acceso histórico de un piloto reasignado requiere confirmación antes de ampliar la visibilidad.

## Offline desde fundamentos

Fase 0 define contratos y separación de almacenamiento; no declara sincronización operativa. Los recursos estáticos públicos pueden precachearse con Workbox. Los datos privados se almacenarán en Dexie/IndexedDB con alcance por usuario, jamás mediante caché indiscriminada de respuestas autenticadas.

Cada comando offline contiene `clientOpId`, `entityId`, tipo permitido, payload, `baseVersion`, fecha local y estado de cola. La hora local del dispositivo no autoriza operaciones ni decide el orden financiero del servidor. La cola de archivos es independiente: primero se confirma la entidad, después sus archivos, sin recrear la entidad cuando falla una foto.

`idempotency_record` es infraestructura técnica común: identidad autenticada más operación, hash de solicitud y resultado mínimo seguro. La futura `sync_operacion` aporta trazabilidad de sincronización y reutiliza esa garantía, sin ejecutar por una segunda ruta. Antes de devolver un resultado ya procesado se vuelve a autorizar al solicitante. Reutilizar identificador con otro contenido produce conflicto. Una transacción abortada no deja un comando bloqueado indefinidamente. No se purgan claves financieras por un TTL arbitrario.

Push procesa resultados individuales en orden de dependencias; conflictos de versión conservan ambas versiones. Pull usará un cursor opaco con garantía contra pérdidas en commits concurrentes, no solo `updated_at`: una secuencia asignada antes del commit tampoco basta por sí sola. Debe diseñarse una ventana confirmada o protocolo de solapamiento con deduplicación y probarse antes de Fase 6. Incluye tombstones y revocaciones; limita los cambios al ámbito vigente del usuario.

Las operaciones locales son provisionales hasta confirmación. Reparación, mantenimiento, kilometraje y pagos autorizados pueden encolarse; aprobaciones definitivas, revocaciones y reasignaciones críticas requieren conexión. No hay primer login offline. La duración permitida de continuidad offline está pendiente de negocio/seguridad; no se inventa una duración ni se habilita acceso indefinido. Al cerrar sesión se gestionan explícitamente pendientes y se limpian datos privados.

## Procesos y estados

Los schedulers futuros tendrán zona Guatemala, horarios configurables, exclusión entre instancias, watermark y recuperación de fechas faltantes. Cada fecha se confirma de forma idempotente usando información histórica. Propuestas del maestro: cuotas 00:05; servicio del día anterior y rentas 00:10; avisos 07:00; lectura semanal; estados por hora. Fase 0 no arranca procesos de negocio.

El resolver central conserva causas simultáneas y presenta un estado determinista según D-008. La elegibilidad de cuota se evalúa con sus condiciones propias: taller/varado/sin permiso no exoneran automáticamente. La elegibilidad de día trabajado exige servicio efectivo y excluye esas causas.

La base M19 de F1 evalúa solo hechos existentes: SIN_VEHICULO, INACTIVO, SIN_PILOTO, VARADO, SIN_PERMISO u OPERANDO, conservando causas y prioridad relativa D-008. No inventa rentas ni taller ni vencimientos tributarios. SIN_PERMISO puede declararse manualmente por ADMIN; la automatización documental se integra cuando existan sus módulos. Desactivar usuario impide acceso y afecta piloto efectivo sin generar deuda o falsa liquidación.

## Infraestructura y aceptación de fundamentos

Objetivo local: Docker Compose PostgreSQL/backend/frontend, Nginx con SPA y proxy `/api`, volumen de base y adaptador de archivos privados en volumen solo para desarrollo. El almacenamiento objetivo de archivos de producción será AWS S3 privado según D-016. Variables sin secretos reales y puertos de base no públicos en producción. HTTPS y respaldos son requisitos de despliegue; no se declaran activos sin evidencia. Los originales del starter se conservan. Solo el principal modifica configuración global, manifests y lockfiles.

Fase 0 requiere builds backend/frontend, pruebas de seguridad mínima y salud, validación de configuración, aplicación de V1 en PostgreSQL 16 y documentación de resultados reales. La falta de Docker, red, JDK o servicios se registra como bloqueo; un análisis estático no sustituye una prueba ejecutada. Los 23 módulos mantienen estado de negocio pendiente hasta cumplir modelo, migración, backend, validación, seguridad, frontend, pruebas y documentación.

Antes de Fase 1 deben revisarse esta arquitectura, [BUSINESS_RULES.md](BUSINESS_RULES.md), [API.md](API.md), la trazabilidad y los hallazgos independientes. Las ambigüedades D-P01 a D-P08 bloquean exclusivamente las operaciones afectadas, no la preparación reversible de fundamentos.
