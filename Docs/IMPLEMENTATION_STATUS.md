# Estado de implementación TucTuc Manager

Fase actual: **2 — Cuotas, completada y verificada localmente (2026-12-03)**.
Fases 0, 1 y 2 verificadas. No se inicia taller, integración AWS ni Fase 3.

## Corrección prioritaria de formulario F1 (2026-12-02)

- Usuario aportó `referencias/capturas/bug.png`: después de enviar un vehículo sin
  propietario, seleccionar una opción válida no permite crear y queda el error.
- Principal revisó captura y formularios: los selectores remotos usaban valores
  controlados sin registrar sus campos en React Hook Form; errores manuales
  persistían bloqueando handleSubmit. Reproducción y corrección entregadas.
- frontend corrigió EntityForm/ActionForm con zodResolver y Controller; RemoteSelect
  propaga nombre, ref y blur. Se conserva validación de UUID y campos inmutables,
  payloads y la misma clave de idempotencia al reintentar una escritura fallida.
- Reproducción antes del fix: 8 fallidas/3 aprobadas (incluye timeouts bajo carga);
  comprobado saved=0 después de corregir el selector. Después del fix: 11/11
  formularios aprobadas, suite frontend completa 44/44 aprobada y TypeScript/Vite
  compilado. Un ajuste de tipos posterior se verificó con 11/11 y build nuevamente.
- QA preparó regresión real de vehículo, línea y asignación: envío sin selección
  no escribe; elegir una opción válida permite una sola escritura sin cerrar el diálogo.
  Ejecución E2E actual: **10/10 aprobadas**, cero fallidas/omitidas,55.0s;
  recorrido con tres regresiones31.0s. Verificado0POST inválido→corrección→1POST
  válido (201 vehículo/línea,200 asignación), propietario persistido y sin duplicados.
  Imagen frontend compilada e instalada en8088; tres servicios locales healthy.
- La cancelación del comando npm fue accidental según el usuario; se retomó y
  completó la verificación. Los cambios de F2 se conservan; sus decisiones fueron confirmadas posteriormente.
- El límite de uso interrumpió los últimos dictámenes; al restablecerse se confirmó
  la instalación local y se retomó el cierre independiente, sin repetir pruebas ya aprobadas.
- Reviewer confirmó el cierre independiente con fuentes y artefactos: sin críticos
  o altos abiertos comprobados en el arreglo. Dictamen actualizado en PHASE1_REVIEW.

## Fase 2: entrega verificada (2026-12-03)

- Decisiones del usuario confirmadas: corte 00:05 Guatemala; anticipo reservado
  al mismo piloto/línea y aplicado explícitamente por ADMIN/propietario; reversión
  completa con motivo antes de exonerar o ajustar una cuota con pagos vigentes.
- Cuota parcial manual: original Q110, exigible Q50 y pago Q50 deja saldo Q0.
  Original, diferencia, motivo, actor e historial se conservan; sin cálculo por horas.
- Agentes utilizados: architect y finance (contratos), database (V3–V6), finance
  (catálogos y operaciones), backend (generación y consultas), frontend (UI),
  qa (navegador) y reviewer (revisión independiente). Principal integra y verifica.
- Migraciones aditivas: V3 actividad histórica honesta desde instalación; V4
  esquemas semanales y motivos; V5 ledger/pagos/aplicaciones/ajustes; V6 cursor
  y ejecución del generador. V1/V2 intactas, sin borrar datos ni inferir el pasado.
- Backend: importes exactos, esquemas versionados, generación diaria recuperable,
  pagos por antigüedad o selección autorizada, anticipos manuales, reversión íntegra,
  exoneración por rango atómica, anotaciones y ajuste de monto exigible; consultas
  paginadas de calendario, aplicaciones, pagos y flota con permisos en servidor.
- Frontend integrado con API real: calendario, esquemas, motivos, pagos, anticipos,
  correcciones, historial y resumen de flota. Piloto sólo lectura dentro de su ámbito.
  Los formularios conservan idempotencia y descartan vistas previas desactualizadas.
- Hallazgos corregidos: N+1 en esquemas; carrera de actividad del piloto al generar;
  persistencia de fallos después de rollback diferido al commit. El error del test
  anónimo se corrigió declarando explícitamente anonymous() en su request.
- Verificación completa backend: Maven clean verify con perfil integration,
  **137/137 aprobadas: 11 unitarias y 126 integración PostgreSQL**, cero fallos,
  errores u omitidas. Frontend **67/67 aprobadas** y build TypeScript/Vite exitoso.
  Advertencia no bloqueante: chunk inicial 505.36 kB; páginas F2 separadas por carga diferida.
- E2E estándar: **11/11 aprobadas**, fundamentos, regresión F1 y catálogos;
  evidencia archivada en output/phase2-standard-e2e. E2E financiero **1/1 aprobado**,
  26.1s, 31.7s total: pagos, anticipo, reversión, ajuste parcial, exoneración,
  rechazo atómico 422 y permisos 403/404. Totales exactos Q440 original, Q270
  exigible, Q170 dispensado, Q150 pagado, Q120 saldo. Cinco capturas y JSON en
  output/phase2-financial-e2e. Primer intento falló por selector de prueba exacto
  de método de pago; corregido sin cambios de producto y sin retroceder reloj QA.
- Revisión independiente final: sin críticos/altos nuevos comprobados; MEDIO N+1
  en consulta de exoneración por lote corregido con una consulta autorizada y
  ordenada. Nueva unitaria de 366 resultados y nueva IT de lote/aislamiento;
  ejecución dirigida 1 unitaria + 7 IT aprobadas. Total único **139 pruebas
  backend: 12 unitarias y 127 IT**, entre suite completa y ejecución dirigida.
  Reviewer cerró el hallazgo: sin críticos, altos ni medios abiertos comprobados.
- Harness financiero exclusivo de test: Clock en src/test, ausente del JAR;
  PostgreSQL QA separado, puertos loopback 5459/8098/8099, seguridad real. Nunca
  modificar el reloj de producción ni usar la cuenta personal para estas pruebas.
- Respaldo privado previo creado y validado con pg_restore --list (128 entradas).
  Ambas imágenes Docker compiladas; backend ejecutó 12 unitarias aprobadas.
  JAR comprobado sin clases del harness. Instalación local finalizada en
  http://127.0.0.1:8088: PostgreSQL, backend y frontend saludables.
  Flyway V1–V6 exitosas; antes/después: 6 usuarios y 5 líneas, sin pérdida de datos.
  Cuotas personales generadas: 0, sin semillas ni deuda anterior inventada.
  Salud pública UP y ruta /cuotas HTTP200 comprobadas. QA y sus servidores de
  reloj/preview quedaron apagados conservando volúmenes y evidencia; puertos
  8098/8099 sin listeners. El entorno personal permanece activo en 8088.
- Criterios F2 satisfechos: modelo/migraciones, backend, validaciones, permisos,
  UI real, pruebas, documentación, compilación y revisión independiente cerradas.
  No quedan bloqueos de F2. Advertencias no bloqueantes: chunk inicial 505.36 kB
  y enlace de salto visible con foco en capturas; se conserva acceso por teclado.
  La evidencia local no acredita TLS, AWS, CI remoto ni despliegue público.
- No se inicia Fase 3 ni se crean recursos AWS. Rentas, taller y offline siguen
  pendientes de sus fases; futuras rentas deberán integrar elegibilidad del generador.

## Fase 1: entrega verificada

- Autorizada por el usuario; stack vigente Java 21/Spring Boot 4.2.0, PostgreSQL 16.
- architect cerró PHASE1_CONTRACTS y D-017–D-019: JDBC por feature, interfaces de
  identidad comunes, JWT/refresh/CSRF y asignaciones históricas sin retroactividad.
- database entregó V2 aditiva e IT PostgreSQL; V1 permanece inmutable. btree_gist
  explícita para exclusiones históricas; sin tablas financieras ni semillas.
- security entregó sesiones revocables, usuarios, CSRF, tokens y bootstrap
  administrativo explícito; backend entregó personas y flota según contrato.
- frontend entregó login, guards, sesión en memoria, formularios/listados paginados,
  búsqueda, asignaciones, historial, estados y perfil conectado a la API real.
- qa ejecutó el recorrido real de tres roles sobre Compose aislado en 8099,
  sin usar la cuenta real ni poblar la base de uso personal con fixtures.
- Principal agregó UUIDv7 real, auditoría compartida transaccional, errores
  ProblemDetail, paginación, idempotencia de recibo mínimo y configuración de JWT.
- Script bootstrap por stdin oculto, sin credenciales en argumentos o código.
  Administrador real solicitado creado en la base local; login, identidad ADMIN
  y logout verificados. No se guardó su contraseña en archivos del repositorio.
- Inicialmente los tres subagentes se interrumpieron por límite de uso; el usuario
  indicó continuar y retomaron sin reiniciar Fase 0.
- Verificación final: frontend **31 pruebas aprobadas**, TypeScript/Vite build
  exitoso; backend **9 unitarias y 44 de integración aprobadas** mediante
  `mvn -B -ntp -Pintegration verify`, sin fallos ni omisiones. Imágenes Docker
  backend/frontend compiladas y Compose local saludable. **10 E2E aprobados**, cero
  omitidos, Edge headless en QA8099 (28.7s): nueve fundamentos y recorrido completo
  F1 (16.6s). Alta UI, reasignación conservando piloto/historial, ámbitos de dos
  propietarios/dos pilotos, negativas, activación, refresh/logout y revocación.
- reviewer detectó un ALTO por acceso directo a campos de repositorios proxificados:
  corregido con acceso por método. Se corrigieron además ciclo de vida Testcontainers,
  mínimo Unicode de contraseña y 401 de contraseña actual sin expulsión de sesión.
  Revisión final independiente: puerta F1 aprobada, sin CRÍTICOS/ALTOS abiertos
  comprobados. Dictamen y límites en PHASE1_REVIEW.md.
- Regresiones aprobadas para rollback real al fallar segunda tarjeta municipal,
  asignaciones concurrentes, refresh tardío tras logout y cambio de cuenta.
- QA reprodujo header CSRF cacheado con cookie ausente en segunda escritura.
  Corregido cliente: cache sólo vigente si coincide con cookie, nuevo GET CSRF
  compartido antes de escribir cuando falta/cambia. Dos regresiones aprobadas;
  no se desactiva CSRF ni se reintentan 403. Reviewer revisó el ajuste sin nuevos
  CRÍTICOS/ALTOS. Ambas imágenes frontend y entornos actualizados, datos conservados.

### Archivos y decisiones de Fase 1

- Backend: `pom.xml`, configuración application por entorno; módulos auth/usuarios/
  personas/lineas/tuctucs, infraestructura común API/seguridad/auditoría/idempotencia/
  UUIDv7/OpenAPI; V2 y pruebas unitarias e integración. Spring Boot **4.2.0** vigente.
- Frontend: manifiesto/lockfile, App, cliente HTTP, auth/rutas/tipos/features/estilos,
  pruebas Vitest/E2E; diagnóstico F0 conservado en `/estado`.
- Infraestructura: Compose, Nginx, entorno de ejemplo y helper de bootstrap por stdin;
  override QA con redes/volúmenes independientes. `.env` y `.tools` siguen privados.
- Documentos: contratos F1, arquitectura/API/decisiones/database/seguridad, pruebas,
  README/despliegue y este estado. Originales del starter y V1 no se reemplazan.
- CI adaptado al secreto JWT obligatorio mediante generación efímera sin imprimirlo;
  workflow preparado, no ejecutado en GitHub. Sin push ni despliegue externo.
- No hay desarrollo F2, integración S3, cuotas, liquidaciones, taller ni offline.

### Puerta de aceptación Fase 1

- Modelo relacional, restricciones e índices V2; actualización V1→V2 PostgreSQL16: verificados.
- API, validaciones y operaciones de identidad/personas/flota: implementadas y probadas.
- JWT revocable, refresh/replay, CSRF, roles y propiedad: verificados con casos negativos.
- Asignaciones históricas, piloto conservado, dos tarjetas, versiones y recibos: verificados.
- Atomicidad ante fallo intermedio y concurrencia: verificadas en PostgreSQL real.
- Frontend integrado y compilación Java/TypeScript/Vite/Docker: verificados.
- Pruebas: **53 backend (9 unitarias+44 IT), 31 frontend, 10 E2E**, todas aprobadas.
- Catorce capturas generadas; principal inspeccionó las seis F1 (login, detalle
  1366/390/320, propietario390 y piloto320). Sin overflow/errores JS en el recorrido;
  se conservan marca, colores, navegación y acciones por rol. No es auditoría WCAG completa.
- Documentación y revisión independiente: completadas, sin críticos/altos pendientes.

Entorno personal disponible en **http://127.0.0.1:8088/login**, tres servicios healthy.
Administrador solicitado inicializado y comprobado; datos de prueba sólo en QA8099
y contenedores Testcontainers. QA quedó detenido después de las pruebas, conservando
sus datos; el entorno personal sigue activo. No se borraron datos ni volúmenes. Para detener sin
borrar: `docker compose -p tuctuc-phase0 stop`; QA se detiene por separado con
`docker compose -p tuctuc-phase1-qa --env-file .env.phase1-qa -f docker-compose.yml -f infrastructure/docker-compose.qa.yml stop`.

**Fase 2 no iniciada.** Antes de desarrollar cuotas se deben cerrar las decisiones
financieras D-P01–D-P08 aplicables y concretar el historial de identidad activa para
reprocesos, según PHASE1_CONTRACTS. AWS S3 privado permanece para fases de archivos.
La aceptación local F1 no acredita despliegue público, recuperación de cuenta,
respaldos restaurados, offline ni módulos de negocio posteriores.

## Archivo de Fase 0: evidencias de la entrega anterior

Las siguientes secciones documentan el cierre anterior de fundamentos y sus límites,
no describen como actual el estado de implementación de Fase 1.

### Alcance y decisiones vigentes

Backend canónico Java 21, Spring Boot **4.2.0**, Maven y JAR ejecutable; frontend
React 19.3.1, TypeScript 6 estricto y Vite 8.4. PostgreSQL 16, Flyway y esquema tuctuc.
La elección de Boot 4.2.0 reproduce el parent del proyecto original y prevalece por
instrucción explícita del usuario sobre referencias históricas a Boot 3. Se adaptaron
Jackson 3, módulos de pruebas de Boot 4 y Testcontainers 2, no solo la versión del POM.

AWS S3 privado es el proveedor objetivo de imágenes y archivos por decisión del usuario.
StorageService único, objectKey y metadatos en base, autorización del padre y acceso
privado o firma breve. Integración desde comprobantes de taller (F3), ampliaciones F5/F6.
Fase 0 no crea recursos AWS, usa credenciales ni publica archivos. El volumen local
es únicamente para desarrollo. D-015 y D-016 registran estas instrucciones.

Los starters originales en Backend Tuc-Tuc/ y Frontend Tuc-Tuc/ permanecen intactos.
El código ejecutable canónico está en backend/ y frontend/. No hay funcionalidades
simuladas, semillas, login, usuarios de negocio, cuotas, pagos ni sincronización operativa.

### Agentes y tareas realizadas

- architect: leyó todas las referencias, ambos DOCX y capturas; entregó ARCHITECTURE,
  REQUIREMENTS, BUSINESS_RULES, API y DECISIONS. Trazó 23 módulos, 35 reglas,
  16 decisiones y ocho asuntos pendientes. Coordinó acuerdos con database.
- database: después de acuerdos arquitectónicos, diseñó el modelo relacional futuro,
  restricciones, índices, ER, historial y estrategia Flyway en DATABASE. Entregó V1
  técnica, SQL de inspección y ocho pruebas reales de PostgreSQL.
- ui_ux: analizó guía y capturas en paralelo con arquitectura, sin depender del modelo.
  Entregó DESIGN_SYSTEM, tokens, shell, símbolo SVG propio y cinco componentes.
  Inspeccionó las ocho capturas responsive; no halló defectos visuales críticos.
- Principal: revisó los resultados de los tres antes de inicializar los proyectos;
  reutilizó el Wrapper original y fijó Maven 3.9.10. Integró Spring Security de
  denegación por defecto, salud mínima, Clock Guatemala, cliente Axios único,
  pantalla con consulta real, Roboto local, pruebas MVC, arranque, frontend y E2E.
- devops: delegado después de inicializar los proyectos; entregó Compose, PostgreSQL,
  Dockerfiles multietapa, Nginx, redes, volúmenes, variables, CI y respaldo manual.
  Eliminó dependency:go-offline tras detectar descargas innecesarias de plugins;
  package ejecuta pruebas y utiliza caché BuildKit.
- reviewer: revisión independiente de fuentes y reportes, sin hallazgos CRÍTICO/ALTO.
  Hallazgo BAJO corregido: TESTING atribuía salud PostgreSQL al E2E de proceso;
  ahora distingue Playwright de StartupIT y Actuator interno. Relectura final completada:
  reviewer confirmó que Fase 0 puede marcarse verificada, sin hallazgos CRÍTICO/ALTO.

No hubo edición simultánea de archivos compartidos. Principal controló manifests,
lockfile, configuración global, App/main/Vite, AGENTS, PLANS y este estado.
Migraciones exclusivamente database.

### Archivos creados o modificados

- Gobierno: AGENTS.md (Boot4/S3), PLANS.md (Boot4), README.md y .gitignore.
- Backend: pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/maven-wrapper.properties;
  src/main/java/com/tuctuc/TucTucApplication.java, common/config/TimeConfiguration,
  common/health/HealthController, common/security/SecurityConfiguration;
  application.yml y perfiles dev/prod; db/migration/V1__technical_foundations.sql.
- Pruebas backend: HealthSecurityTest, StartupIT y database/TechnicalFoundationsIT.
- Frontend: package.json y package-lock.json, index.html, tsconfig.json, vite.config.ts,
  playwright.config.ts, src/App.tsx y main.tsx, api/http y tests, assets/TucTucMark,
  components/{Button,Card,FormField,StatusBadge,EmptyState,index,foundations.test},
  layouts/AppShell, styles/{tokens,index}.css y public/fonts/LICENSE-Roboto.txt.
- E2E: frontend/e2e/foundations.spec.ts. Artefactos generados ignorados:
  frontend/dist y frontend/test-results, backend/target.
- Infraestructura: docker-compose.yml, .env.example, .dockerignore raíz,
  backend y frontend Dockerfile/.dockerignore, infrastructure/docker-compose.dev.yml,
  nginx/default.conf y snippets/security-headers.conf, scripts/backup-postgres.ps1,
  .github/workflows/ci.yml.
- Datos y documentos: database/README.md, verify_foundations.sql y todos los documentos
  técnicos bajo docs/ (sin modificar docs/referencias/).
- .env local privado creado con contraseña aleatoria no impresa; ignorado por Git
  y excluido del contexto Docker. No contiene credenciales AWS.

### Funcionalidades de fundamentos completadas

- Monolito inicial Java21/Boot4 y SPA React/TS compilables, estructura modular acordada.
- GET /api/v1/health público de proceso; GET /actuator/health mínimo con datasource.
  Toda otra ruta denegada, incluso con ADMIN de prueba; CSRF activo. No usuario generado.
- JPA ddl-auto=validate, Flyway habilitado y clean deshabilitado; sin DDL automático.
- V1 aditiva: audit_log append-only e idempotency_record con identidad/hash/estado;
  no tablas de dominio ni extensión UUIDv7 supuesta.
- Roboto empaquetada y licencia distribuida, CSS corporativo, componentes accesibles
  básicos y pantalla que solo declara servicio disponible tras una respuesta real.
- Compose aislado tuctuc-phase0 con tres servicios healthy. Solo Nginx publica
  127.0.0.1:8088; ni PostgreSQL ni backend tienen puerto host en la configuración base.
  Healthchecks, redes y persistencia configurados; volumen privado no accesible por Nginx.
- CI definida para build/pruebas/contenedores sin publicar ni desplegar.

### Pruebas ejecutadas y resultados

1. Backend: mvn -B -ntp -Pintegration verify — **BUILD SUCCESS** con Boot4.2.0.
   **14 pruebas aprobadas**, cero fallos/errores/saltos: 5 MVC/seguridad, 8 PostgreSQL/
   Flyway/restricciones/concurrencia/rollback/auditoría y 1 arranque completo.
   Testcontainers2.0.5, PostgreSQL16.16, Hibernate7.4.15. Reportes locales en
   backend/target/surefire-reports y failsafe-reports.
2. Frontend: npm run typecheck y npm run build — **aprobados**.
   npm test — **8/8 aprobadas**; npm ls --depth=0 — árbol compatible sin errores.
   Roboto emitida en ocho archivos WOFF/WOFF2; licencia presente también en dist/fonts.
3. Docker: construcción de ambas imágenes — **aprobada**. El build backend también
   ejecutó sus cinco pruebas unitarias en Linux/Java21; no se omitieron.
   Compose base y override dev config --quiet — **aprobados**.
   up -d --no-build --wait — **exit 0**, postgres/backend/frontend healthy.
4. Persistencia local: flyway_schema_history versión1 technical foundations success=true;
   tablas audit_log, idempotency_record y flyway_schema_history solamente;
   SHOW timezone devuelve America/Guatemala. Actuator interno devuelve status UP.
5. Navegador: npm run test:e2e contra Nginx Docker en 127.0.0.1:8088 —
   **9/9 aprobadas**. Consulta real UI→Nginx→API→UI, proceso UP, ruta futura401 y
   cero excepciones JavaScript. Responsive sin overflow a 320×800, 360×800,
   390×844, 768×1024, 1024×768, 1366×768, 1440×900 y 1920×1080.
   También se realizó inspección previa de ocho capturas sobre preview local;
   las capturas finales están en frontend/test-results.
6. Documentación: **23 módulos únicos**, enlaces locales sin destinos faltantes;
   acuerdos de negocio y dependencias revisados por architect/database.
7. Revisión independiente final: **aceptada para fundamentos**, sin CRÍTICO/ALTO;
   hallazgo documental BAJO corregido. Reviewer releyó reportes, estado y TESTING,
   inspeccionó capturas finales 390/1366 px y confirmó el cierre de Fase 0.

### Hallazgos corregidos y límites

Se corrigieron el uso inicial de HttpStatusCode, el nombre accesible de FormField
sin eliminar su test y la atribución documental de salud de proceso/base.
npm10.9.2 falló internamente con edgesOut al resolver el primer árbol; una ejecución
temporal npm11.6.2 generó el lockfile sin alterar la instalación global ni saltar peers.
npm ci funcionó dentro de Docker. El sandbox bloqueó procesos auxiliares con EPERM
y accesos de caché: se ejecutaron los comandos afectados con autorización.
Docker Desktop fue iniciado con autorización; no se desactivó seguridad para compilar.

Fase 0 no acredita los 23 módulos, autorización por propiedad, pagos, login/JWT,
carga S3, offline/instalación PWA ni Web Push: corresponden a fases posteriores.
La revisión visual no equivale a auditoría WCAG exhaustiva ni prueba de foco en todos
los componentes. CI no se ejecutó en GitHub, ni se hizo push o despliegue externo.
TLS, roles PostgreSQL separados, digests, respaldo diario y restauración probada
son puertas de producción; el script de respaldo manual solo tiene sintaxis verificada.

### Puerta de Fase 0 y siguientes tareas

- Requerimientos, arquitectura, dependencias y contratos de los 23 módulos: verificados.
- Modelo relacional futuro y V1 técnica PostgreSQL real: verificados dentro del alcance.
- Backend y frontend inicializados, builds y pruebas disponibles: verificados.
- Tokens/componentes y revisión responsive: verificados.
- Compose/PostgreSQL/Flyway/Nginx saludables e integración real: verificados.
- Revisión independiente sin críticos y corrección de hallazgos: verificados;
  cierre final confirmado por reviewer.
- Registro de avances y limitaciones: actualizado.

La puerta de aceptación de fundamentos queda cerrada con evidencia. No hay desarrollo
de Fase 1 en esta entrega. Al comenzar esa fase se deben mantener D-P01–D-P08 como puertas
de las operaciones afectadas. El próximo trabajo será seguridad real y flota según
PLANS, sin adelantar cuotas/taller ni integración AWS.

### Estado local al entregar

Interfaz disponible en http://127.0.0.1:8088 con el Compose local tuctuc-phase0.
Los tres contenedores quedan activos y saludables para inspección del usuario;
la vista previa temporal de Vite fue detenida. Para detener sin borrar datos:
docker compose -p tuctuc-phase0 stop. No eliminar volúmenes.
