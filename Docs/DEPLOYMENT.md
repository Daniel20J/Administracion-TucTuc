# Infraestructura local y arranque de Fase 1

Docker Compose prepara PostgreSQL 16, el backend Java 21/Spring Boot 4.2.0 y la SPA
React/Vite servida por Nginx. Es una configuración local verificable; no constituye
un despliegue externo ni una instalación lista para producción.

## Contratos y fuentes

- `docker-compose.yml` define los tres servicios. Solo Nginx publica un puerto,
  por defecto `127.0.0.1:8088`. PostgreSQL y Java no publican puertos en el host.
- PostgreSQL y backend usan la red `application`, marcada `internal: true`.
  Nginx comparte esa red y la red `edge`; el proxy conserva `/api/` al enviar
  solicitudes a `http://backend:8080`.
- `postgres_data` conserva la base y `private_uploads` reserva almacenamiento
  local de desarrollo bajo `/app/uploads`. Nginx no monta ese volumen ni lo expone.
  El proveedor objetivo de archivos e imágenes es un bucket privado AWS S3,
  conforme a la decisión del usuario del 2026-12-01. La integración se realizará
  mediante un único `StorageService` en las fases de comprobantes; Fase 0 no crea
  recursos AWS, no configura credenciales ni efectúa llamadas a S3.
- PostgreSQL requiere `POSTGRES_PASSWORD` no vacía. `POSTGRES_DB` y
  `POSTGRES_USER` se propagan a la conexión del backend. El cambio de estas
  variables no cambia las credenciales de una base ya inicializada.
- `TZ`, `PGTZ`, timezone PostgreSQL y la JVM se fijan en `America/Guatemala`.
- Backend y Nginx se ejecutan con usuarios sin privilegios. El contenedor oficial
  PostgreSQL conserva su arranque normal, que prepara permisos y baja privilegios.
  No se usan contenedores privilegiados ni se monta el socket Docker.

Los Dockerfile son multietapa. BuildKit conserva las descargas Maven en un cache
mount de `/root/.m2`; se ejecuta directamente `package` sin `dependency:go-offline`,
para no resolver plugins heredados que el build no utiliza. Maven compila y ejecuta pruebas unitarias dentro
de la imagen de construcción; las pruebas Testcontainers se ejecutan antes y
fuera del build con `verify -Pintegration`. El frontend ejecuta `npm ci` usando
el lockfile del principal y `npm run build`; la imagen final solo contiene Nginx
y `dist`. El contexto raíz del frontend permite usar un único archivo Nginx bajo
`infrastructure/nginx`; `.dockerignore` excluye originales, secretos y artefactos.
Los tags acotan familias compatibles; antes de producción se deben fijar digests
y automatizar revisión de actualizaciones de imágenes y dependencias.

## Inicio local

Se necesitan Docker Desktop con motor Linux disponible, Docker Compose, acceso a
los registros Maven/npm/Docker y puertos locales libres. Desde la raíz:

```powershell
Copy-Item .env.example .env
```

Editar `.env` y establecer una contraseña aleatoria propia en `POSTGRES_PASSWORD`
y `AUTH_JWT_SECRET` con al menos32 bytes aleatorios codificados en Base64.
`AUTH_COOKIE_SECURE=false` se permite exclusivamente para HTTP local; el valor
predeterminado es true y debe mantenerse con HTTPS.
No copiar secretos a documentos, commits, argumentos de comandos o informes.
El archivo `.env` está excluido de Git. Luego:

```powershell
docker compose -p tuctuc-phase0 config --quiet
docker compose -p tuctuc-phase0 up -d --build --wait --wait-timeout 240
docker compose -p tuctuc-phase0 ps
```

Abrir `http://127.0.0.1:8088/login`. En `/estado`, **Comprobar conexión** consulta
`GET /api/v1/health` a través de Nginx; solo presenta éxito después de una respuesta
real. Salud de proceso no demuestra disponibilidad de persistencia. El healthcheck
interno del backend usa `/actuator/health`, que comprueba también el datasource
sin publicar detalles. Las rutas de Fase 1 exigen identidad y permisos del backend.
OpenAPI está disponible en `/api/v1/openapi` exclusivamente con JWT ADMIN.

## Administrador inicial

No existe registro público ni una contraseña predeterminada. La inicialización
es explícita y sólo funciona si nunca ha existido un administrador. Desde la raíz:

```powershell
node infrastructure/scripts/bootstrap-admin.mjs tuctuc-phase0
```

El proceso recibe una línea JSON con `username`, `email` y `password` por stdin
oculto; no poner esa línea en argumentos, historial de shell, archivos ni documentación.
Ejecuta el perfil no web `bootstrap`, registra auditoría y finaliza. Un segundo
intento no cambia credenciales existentes. Los contenedores normales no leen
credenciales bootstrap ni crean usuarios automáticamente.

## QA aislado de Fase 1

Usar un proyecto diferente `tuctuc-phase1-qa`, `.env.phase1-qa` privado con secretos
independientes y `FRONTEND_PORT=8099`. El override
`infrastructure/docker-compose.qa.yml` reutiliza las imágenes ya compiladas;
los nombres de proyecto aíslan redes y volúmenes. No compartir los datos del
proyecto `tuctuc-phase0`. Consultar [PHASE1_TESTING.md](PHASE1_TESTING.md).

El helper bootstrap acepta opcionalmente el archivo de entorno y el override
después del nombre de proyecto. Las credenciales QA deben ser aleatorias y
exclusivas del entorno de pruebas. No usar la cuenta real en el recorrido E2E.

Para detener sin eliminar los volúmenes:

```powershell
docker compose -p tuctuc-phase0 stop
```

No ejecutar `down -v`, `volume rm`, limpiezas de volúmenes o restauraciones sobre
datos existentes. No se cambian los proyectos originales del starter.

## Desarrollo con Java ejecutado en el host

El override opcional publica PostgreSQL exclusivamente en loopback. No se usa en
producción ni se necesita para la aplicación completa con Compose:

```powershell
docker compose -p tuctuc-phase0 -f docker-compose.yml -f infrastructure/docker-compose.dev.yml up -d postgres
```

Configurar `DB_URL=jdbc:postgresql://127.0.0.1:5432/tuctuc_db`, `DB_USERNAME` y
`DB_PASSWORD` solo en el proceso local antes de ejecutar el backend. No se cambia
`application.yml` para introducir contraseñas. El puerto puede ajustarse mediante
`POSTGRES_PORT`. Vite mantiene su proxy `/api` al backend local `127.0.0.1:8080`.

## Salud caché y seguridad HTTP

PostgreSQL usa `pg_isready`; backend espera a PostgreSQL sano y Nginx espera al
backend sano. Estos checks coordinan el arranque; Compose no reinicia por sí solo
un contenedor únicamente porque marque unhealthy. Las políticas de restart
atienden salidas del proceso. [Orden de arranque de Docker Compose](https://docs.docker.com/compose/how-tos/startup-order/).

Nginx escucha 8080 sin root. `/healthz` es una prueba local mínima de Nginx y no
afirma que la API esté operativa. `index.html`, rutas SPA, futuras referencias
manifest/service worker y API usan `no-store`; `/assets/` contiene nombres
versionados por Vite y usa caché immutable. El proxy no almacena respuestas API.
No se agregan endpoints ficticios para PWA. Las cabeceras CSP, anti-sniffing,
anti-frame, política de referente y permisos se incluyen también en locations con
caché propia para no perderlas por herencia de `add_header`. La política de
visualización de documentos se ampliará al existir el visor privado real.

## Integración continua

`.github/workflows/ci.yml` verifica backend con PostgreSQL real/Testcontainers,
frontend con tipos/pruebas/build y construcción de imágenes sin publicarlas.
Usa `contents: read`, no hay job de despliegue y no contiene credenciales reales.
El runner Linux debe tener Docker operativo. El lockfile frontend debe existir y
el wrapper Maven debe apuntar a una distribución válida antes de ejecutar CI.
La definición del workflow no prueba que haya corrido en GitHub: los resultados
locales y los pendientes se registran en `IMPLEMENTATION_STATUS.md`.

## Respaldo y restauración

`infrastructure/scripts/backup-postgres.ps1` genera un `pg_dump` custom dentro del
contenedor y lo copia como binario al directorio `backups/` del proyecto. No usa
redirección de binarios en PowerShell, no publica contraseña ni pisa archivos.
Solo acepta un destino dentro del proyecto y no borra base ni volúmenes:

```powershell
./infrastructure/scripts/backup-postgres.ps1 -ProjectName tuctuc-phase0
```

Los respaldos son privados, están ignorados por Git y deben protegerse en el
sistema operativo. No se ha instalado una tarea programada: el respaldo diario,
retención, cifrado y destino externo siguen pendientes. La restauración se debe
ensayar primero en una base nueva y aislada, verificando `pg_restore --list`,
integridad, versión de migraciones y acceso antes de reemplazar datos. No se
incluye una restauración automática que pueda sobrescribir información.

## Puertas de producción

Esta fase no autoriza exponer el servicio a Internet. Antes de producción deben
configurarse dominio y TLS en un proxy confiable, red de acceso restringido,
secretos gestionados, roles PostgreSQL separados de migración y ejecución,
backups diarios con restauración probada, monitorización, límites y revisión de
imágenes por digest. El usuario PostgreSQL inicial creado por la imagen oficial
es propietario administrativo local: no presentarlo como credencial de runtime
de mínimo privilegio. Login/JWT/roles están implementados en Fase 1; su evidencia
actual se registra en IMPLEMENTATION_STATUS.
No se simula HTTPS ni se declara una PWA instalable antes de su implementación.

## Evidencia de esta entrega

DevOps entregó archivos y validación estática de Compose. El principal completó
posteriormente ambas imágenes, el inicio conjunto de tres servicios healthy y
la suite Playwright contra Nginx (9/9 aprobadas), además de comprobar V1 aplicada,
zona Guatemala y Actuator interno UP. El revisor independiente confirmó el cierre
de fundamentos el 2026-12-01. El detalle reproducible, las 14 pruebas backend y
8 frontend, y los límites de producción constan en IMPLEMENTATION_STATUS.md.
No se ejecutó el workflow en GitHub ni se desplegó externamente.

## Operación de cuotas desde Fase 2

El generador usa America/Guatemala y corte diario 00:05. Está habilitado por defecto
en ejecución ordinaria; `QUOTAS_SCHEDULER_ENABLED=false` lo deshabilita en pruebas.
Revisa al iniciar y cada cinco minutos las fechas pendientes con cursor persistido;
cada fecha se confirma transaccionalmente y línea/fecha impide duplicados.
La cobertura comienza en el instante real de instalación de V3/V6: no inventa deuda
de días anteriores. Es necesario configurar un esquema vigente y las asignaciones
elegibles para generar cuotas; no se cargan importes ni obligaciones de muestra.
La generación manual autorizada admite hasta 366 fechas y confirma el lote de forma
atómica. Los fallos registrados no suponen que se haya cobrado una cuota.

Antes de actualizar la base local ejecutar `infrastructure/scripts/backup-postgres.ps1`.
Conservar el volumen y `.env`; nunca usar `down -v` como paso de actualización.
El override `docker-compose.clock-qa.yml` es sólo para el proyecto aislado
`tuctuc-phase1-qa`; no debe aplicarse al proyecto personal. Los servidores de reloj
controlado viven en el classpath de test y no forman parte de la imagen productiva.
