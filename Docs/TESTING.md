# Verificación de fundamentos y Fase 1

Los resultados ejecutados, cantidades y limitaciones se registran en
`IMPLEMENTATION_STATUS.md`. Esta guía describe cómo reproducirlos, no afirma éxito.

## Ampliación Fase 1

La suite backend añade autenticación real, revocación y replay de refresh, roles,
CSRF con JWT, restricciones relacionales V2, autorización por propiedad,
asignaciones concurrentes, rollback de tarjetas y recibos idempotentes. Las pruebas
unitarias comprueban UUIDv7 y la política Unicode/bytes de contraseñas.

Vitest añade cliente HTTP/CSRF, renovación concurrente, carreras de sesión,
contraseña actual incorrecta, rutas por rol y formularios de dominio.
`npm run build` también comprueba TypeScript estricto, incluyendo los tests.

El recorrido de negocio E2E necesita el entorno QA independiente descrito en
[PHASE1_TESTING.md](PHASE1_TESTING.md). No ejecutar toda la suite contra la base
de uso personal. Con QA saludable y credenciales exclusivas ya inicializadas:

```powershell
$env:E2E_BASE_URL = 'http://127.0.0.1:8099'
npm run test:e2e
```

Las pruebas de fundamentos por sí solas se seleccionan con
`npm run test:e2e -- foundations.spec.ts`; `/estado` conserva ese diagnóstico.
La evidencia vigente se registra en IMPLEMENTATION_STATUS; las descripciones
siguientes conservan la cobertura original de fundamentos.

## Backend

En `backend/`, `mvn -B -ntp test` compila y ejecuta `HealthSecurityTest` con Spring
Security real en un slice MVC. Comprueba salud pública mínima, rutas futuras denegadas,
ausencia de exposición de Actuator env y CSRF activo. El usuario ADMIN de prueba existe
solo en el contexto del test, nunca se crea en aplicación ni base de datos.

`mvn -B -ntp -Pintegration verify` ejecuta además Failsafe `*IT` con PostgreSQL 16
Testcontainers: arranque de Spring/JPA/Flyway, salud de base sin detalles, revalidación
de migración, identidad idempotente concurrente, consistencia de recibos, rollback,
auditoría inmutable y actor requerido. No se sustituyen restricciones con H2 ni se
silencian fallos de Docker. Los contenedores de prueba son efímeros y no utilizan
volúmenes existentes del usuario.

## Frontend

En `frontend/`: `npm ci`, `npm run typecheck`, `npm test`, `npm run build`.
Vitest/jsdom/Testing Library comprueban semántica accesible, bloqueo durante carga,
destinos reales del shell y respuesta de la pantalla al éxito/fallo de salud.
Los mocks se limitan a tests; la aplicación siempre consulta la API real.

## Flujo local completo

Levanta el Compose aislado según `DEPLOYMENT.md`. `npm run test:e2e` usa Microsoft
Edge instalado (o Chromium de Playwright si se configura `PLAYWRIGHT_CHANNEL=chromium`).
`E2E_BASE_URL` permite cambiar la URL, por defecto `http://127.0.0.1:8088`.
No se lanzan navegadores visibles. Comprueba HTML → Nginx → backend → respuesta,
denegación de API de negocio, salud de proceso y ausencia de desbordamiento
en los siete tamaños requeridos, más 320 px. Guarda capturas en `frontend/test-results/`.
La salud real de PostgreSQL se verifica separadamente con `StartupIT` y con
`/actuator/health` desde el healthcheck interno de Compose; Playwright no la infiere
de la respuesta de salud de proceso.

Fase 2 añade pruebas reales de pagos, permisos, generación y ajustes sobre PostgreSQL.
Los comandos, harness de reloj exclusivo de test y resultados del navegador constan
en [PHASE2_TESTING.md](PHASE2_TESTING.md) y [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md).
Mantenimiento, archivos y offline siguen pendientes de sus fases.
