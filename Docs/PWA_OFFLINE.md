# Contrato de operación offline

Fase 0 fija la arquitectura, pero no registra un Service Worker ni crea cachés privadas,
colas de negocio o sincronización simulada. Roboto se empaqueta localmente mediante
`@fontsource/roboto`, conservando su licencia en la dependencia; no se consulta un CDN
de fuentes al abrir la página. Esto no acredita que la aplicación sea instalable u offline.

La única instancia HTTP está en `frontend/src/api/http.ts`. Las futuras carpetas
`offline/` y features utilizarán el contrato de ARCHITECTURE.md y API.md: Dexie por
usuario, outbox independiente de archivos, UUIDv7, versión base y recibo idempotente.
Workbox solo precacheará shell público; nunca respuestas privadas indiscriminadas.

Antes de habilitar datos privados offline deben resolverse D-P06, la duración de sesión
offline y el tratamiento de pendientes al cerrar sesión. El servidor reautorizará cada
operación y cada replay; la tabla técnica V1 no equivale a un sincronizador implementado.
