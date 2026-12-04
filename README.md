# TucTuc Manager

Fundamentos de un monolito modular para gestión de líneas de transporte público en
Guatemala. Backend Java 21 y **Spring Boot 4.2.0**, conforme al proyecto original
y la decisión del usuario. **Fase 2: cuotas y pagos completada y verificada localmente**.
Incluye autenticación, usuarios, propietarios, pilotos, líneas, vehículos y asignaciones.
Cuotas, pagos, anticipos manuales y ajustes están integrados; su evidencia de cierre
se registra en [IMPLEMENTATION_STATUS.md](docs/IMPLEMENTATION_STATUS.md).
Taller, AWS S3 y sincronización corresponden a fases posteriores.

El código canónico está en `backend/` y `frontend/`. Los proyectos originales de
`Backend Tuc-Tuc/` y `Frontend Tuc-Tuc/` se conservan como referencia sin modificarlos.

## Requisitos

Java 21, Maven 3.9+ o Maven Wrapper, Node 22.12+ (22.x) o Node 24+, npm y Docker
Desktop con motor Linux. PostgreSQL 16 es obligatorio para integración; no se usa H2.
Las versiones resueltas del frontend se conservan en `frontend/package-lock.json`.

## Inicio local con Docker

Consulta [DEPLOYMENT.md](docs/DEPLOYMENT.md). Copia `.env.example` a `.env` y define
una contraseña local propia y `AUTH_JWT_SECRET` (32 bytes aleatorios como mínimo,
codificados en Base64); no los subas a repositorios. Desde la raíz:

```powershell
docker compose -p tuctuc-phase0 up --build -d --wait
```

La interfaz local utiliza `http://127.0.0.1:8088/login`. El diagnóstico de conexión
está en `/estado` y consulta `/api/v1/health` mediante Nginx.
PostgreSQL permanece en la red Docker y los archivos privados no se sirven como estáticos.
Para detener conserva los datos: `docker compose -p tuctuc-phase0 stop`.

## Compilación y pruebas

```powershell
cd backend
.\mvnw.cmd -B -ntp test
.\mvnw.cmd -B -ntp -Pintegration verify
cd ../frontend
npm ci
npm run typecheck
npm test
npm run build
```

El perfil `integration` exige Docker y ejecuta pruebas reales PostgreSQL/Flyway y
arranque de Spring. No omite tests si el motor está ausente. `npm run test:e2e` verifica
el flujo y responsive contra el Compose iniciado; consulta [TESTING.md](docs/TESTING.md).

Para trabajar con Vite: `npm run dev` en `frontend/`. Su proxy `/api` apunta a
`127.0.0.1:8080`; inicia el JAR backend con `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`
configurados contra PostgreSQL local y `AUTH_JWT_SECRET`. La configuración Docker usa el host `postgres`.
No publiques PostgreSQL en una interfaz de red para desarrollar.

## Documentación

- [Estado verificable y criterios de aceptación](docs/IMPLEMENTATION_STATUS.md).
- [Contratos de Fase 1](docs/PHASE1_CONTRACTS.md) y [verificación E2E aislada](docs/PHASE1_TESTING.md).
- [Arquitectura](docs/ARCHITECTURE.md), [reglas](docs/BUSINESS_RULES.md) y
  [23 módulos](docs/REQUIREMENTS.md).
- [Modelo PostgreSQL](docs/DATABASE.md), [API](docs/API.md) y [decisiones pendientes](docs/DECISIONS.md).
- [Diseño visual](docs/DESIGN_SYSTEM.md), [seguridad](docs/SECURITY.md),
  [offline futuro](docs/PWA_OFFLINE.md) y [pruebas](docs/TESTING.md).

No iniciar Fase 2 mientras haya un criterio de aceptación de Fase 1 sin verificar.
No se despliega externamente ni se hace push sin autorización.

AWS S3 privado será el almacenamiento de imágenes y archivos al implementar
comprobantes; se definió StorageService para esa integración. El volumen local solo
sirve al desarrollo. Esta fase no crea recursos AWS ni utiliza credenciales.
