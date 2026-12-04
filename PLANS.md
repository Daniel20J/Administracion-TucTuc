# PLANS.md — Plan de implementación multiagente

## Fase 0: Fundamentos

Stack confirmado por el usuario el 2026-12-01: Java 21 y Spring Boot 4.2.0,
la versión del proyecto original. Adaptar dependencias y pruebas a Boot 4;
las referencias históricas que indican Boot 3 se conservan como fuentes.

Responsables: architect, database, ui_ux y devops.

- Analizar documentos.
- Diseñar arquitectura.
- Crear contratos API.
- Crear modelo de datos.
- Inicializar proyectos.
- Crear sistema de diseño.
- Preparar infraestructura local.

## Fase 1: Seguridad y flota

Responsables: security, backend, frontend y database.

- Autenticación.
- Roles y permisos.
- Usuarios.
- Propietarios.
- Pilotos.
- Líneas.
- Tuc tucs.
- Asignaciones.
- Estados operativos.

## Fase 2: Cuotas

Responsables: finance, database, frontend y qa.

- Esquemas.
- Generación diaria.
- Pagos.
- Abonos.
- Exoneraciones.
- Calendario.
- Vista general de flota.

## Fase 3: Taller y mantenimiento

Responsables: maintenance, database, frontend y qa.

- Reparaciones.
- Mantenimiento.
- Repuestos.
- Talleres.
- Facturas.
- Días trabajados.
- Kilometraje.

## Fase 4: Cuentas del piloto

Responsables: finance, maintenance, frontend y reviewer.

- Aprobaciones.
- Rechazos.
- Créditos.
- Compensaciones.
- Reembolsos.
- Deudas.
- Liquidaciones.

## Fase 5: Finanzas y permisos

Responsables: finance, backend, frontend y database.

- Gastos.
- Cotizaciones.
- Impuestos.
- Tarjetas de operaciones.
- Rentas.

## Fase 6: PWA

Responsables: pwa, security, frontend y qa.

- Manifest.
- Service Worker.
- IndexedDB.
- Outbox.
- Cola de archivos.
- Sincronización.
- Conflictos.
- Web Push.

## Fase 7: Reportes

Responsables: finance, frontend, ui_ux y qa.

- Dashboard.
- Reportes financieros.
- Auditoría.
- Exportación PDF.
- Exportación Excel.

## Fase 8: Entrega

Responsables: qa, devops, reviewer y agente principal.

- Pruebas de integración.
- Pruebas E2E.
- Revisión de seguridad.
- Revisión visual.
- Docker.
- CI/CD.
- Documentación.

## Dependencias

La arquitectura y los contratos deben existir antes de implementar módulos dependientes.

Las migraciones deben coordinarse antes de persistir nuevas entidades.

La implementación del frontend puede realizarse en paralelo cuando los contratos estén definidos.

Las pruebas independientes deben revisar el código después de integrar las funcionalidades.

La infraestructura offline debe diseñarse desde la primera fase.

No iniciar una fase dependiente cuando su predecesora tenga bloqueos críticos.

## Estado

2026-12-01: Fase 0 completada y verificada con Spring Boot 4.2.0/Java 21,
PostgreSQL 16/Flyway, frontend React/TypeScript, Compose saludable y revisión
independiente sin hallazgos críticos/altos pendientes. Evidencia: 14 pruebas backend,
8 frontend y 9 E2E aprobadas; detalle en docs/IMPLEMENTATION_STATUS.md.
Fase 1 completada y verificada localmente: seguridad y flota con contratos
PHASE1_CONTRACTS.md y migración V2. Evidencia final: 53 pruebas backend (9 unitarias,
44 integración PostgreSQL), 31 frontend y 10 E2E aprobadas; builds y Compose saludables.
Revisión independiente aprobada sin críticos/altos abiertos, administrador real
inicializado y verificado. Detalle en IMPLEMENTATION_STATUS y PHASE1_REVIEW.
2026-12-03: Fase 2 completada y verificada localmente. Decisiones de corte 00:05, anticipos manuales, reversión previa y cuota parcial confirmadas. V3–V6, API, calendario y operaciones integrados. Evidencia: 139 casos únicos backend (suite completa137 más dos nuevos dirigidos), 67 frontend, 11 E2E estándar y 1 financiero aprobados. Ambas imágenes compiladas, tres contenedores healthy, respaldo validado y datos conservados. Revisión independiente sin críticos/altos/medios abiertos. Detalle en docs/IMPLEMENTATION_STATUS.md y PHASE2_REVIEW.md. Fase 3 no iniciada; esperar instrucción del usuario.
AWS S3 privado se integrará en fases de comprobantes, sin crear recursos ahora.

Utilizar docs/IMPLEMENTATION_STATUS.md para registrar el progreso real.

Una fase solamente se considera completada cuando sus criterios de aceptación y pruebas han sido verificados.
