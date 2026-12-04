# Verificación E2E de Fase 1

Responsable: qa. Actualización: 2026-12-02. Alcance: autenticación, autorización y flota.

## Entorno y protección de datos

`frontend/e2e/phase1.spec.ts` crea registros reales únicamente en el entorno Docker
aislado `tuctuc-phase1-qa`, publicado mediante Nginx en `http://127.0.0.1:8099`.
La prueba rechaza otro `baseURL` y requiere que `E2E_BASE_URL` declare esa dirección.
El principal debe comprobar que backend y PostgreSQL de ese entorno usan su propia
base y volumen; la comprobación de dirección del navegador no sustituye esa separación.

El ADMIN inicial se obtiene de `.tools/phase1-qa-credentials.json`, fuera del control
de versiones, con `username`, `email` y `password`. El archivo se lee desde el proceso
Playwright en `frontend/`. Si falta o tiene formato incorrecto, la prueba falla;
no se omite ni utiliza otra cuenta. Nunca se utiliza la cuenta real del usuario.
Cada ejecución crea cuatro cuentas de dominio nuevas con nombres únicos y contraseñas
aleatorias, dos propietarios, dos pilotos, dos líneas y tres vehículos.

Las altas se realizan a través de la API autenticada y los formularios reales de
vehículo y línea del navegador. No hay inserciones SQL, mocks ni semillas en producción.
Las solicitudes de escritura incluyen cookie/header CSRF reales e Idempotency-Key
UUIDv7 para dominio. Las versiones se vuelven a consultar antes de cada comando API.
Los tokens permanecen en memoria y no se imprimen en mensajes de aserción.

## Recorrido preparado

- Regresión de selectores remotos: completar alta de vehículo sin propietario,
  enviar y comprobar error visible sin POST; elegir propietario, limpiar el error
  y crear exactamente una vez. El vehículo A1 del recorrido se obtiene de esa alta
  UI real, verificando propietario persistido y una sola coincidencia por placa.
- Alta de línea: enviar datos válidos sin propietario, comprobar error sin POST,
  corregir la selección y crear exactamente una vez.
- Asignación A1: escribir motivo y enviar sin vehículo, comprobar error sin POST,
  seleccionar vehículo y confirmar exactamente una vez. Las selecciones usan sus
  etiquetas accesibles y los contadores observan solicitudes reales del navegador.
- Login real ADMIN y consulta OpenAPI autorizada.
- Alta UI de línea, búsqueda/selección remota de propietario y verificación persistida.
- Asignación y reasignación de vehículo desde el detalle UI; conserva piloto,
  cierra la asignación física anterior y expone ambas en el historial real.
- Dos propietarios y dos pilotos consultan únicamente su ámbito; detalles ajenos
  devuelven 404 y usuarios/OpenAPI quedan prohibidos para ambos roles.
- El piloto sólo consulta su vehículo actual, pierde acceso al anterior y no puede
  escribir flota, usuarios ni pagos; sus negativas se envían con CSRF válido.
- El propietario inactiva/reactiva su vehículo conservando línea y piloto, y no puede
  actuar sobre un vehículo ajeno.
- Recarga restaura la sesión mediante refresh HttpOnly, rota su cookie y conserva
  el detalle. Logout real invalida el JWT de esa sesión y elimina la cookie.
- Las interfaces de propietario y piloto muestran su ámbito y ocultan acciones
  administrativas. Desactivar la cuenta piloto revoca JWT y refresh inmediatamente;
  la UI vuelve a login y las asignaciones quedan conservadas.
- Capturas de login y detalle autenticado a 320, 390 y 1366 px; además propietario
  a 390 px y piloto a 320 px. Se comprueba ausencia de overflow horizontal y
  excepciones JavaScript. Las capturas no contienen contraseñas ni tokens.

La prueba es un recorrido único con pasos nombrados para evitar dependencias entre
tests separados. Un fallo identifica el paso y detiene las operaciones posteriores;
no hay `skip`, reintentos silenciosos ni aserciones debilitadas.

## Ejecución

Desde `frontend/`, con el entorno QA saludable y el ADMIN de prueba creado:

```powershell
$env:E2E_BASE_URL = 'http://127.0.0.1:8099'
$env:PLAYWRIGHT_CHANNEL = 'msedge'
npm run test:e2e
```

Para ejecutar únicamente el recorrido F1, usar `npm run test:e2e -- phase1.spec.ts`.

El canal y modo headless proceden de la configuración central de Playwright. Los
artefactos se guardan en `frontend/test-results/`; no activar trazas/HAR de sesiones
reales ni publicar archivos locales de credenciales. El comando completo y el
resultado deberán registrarse después de ejecutar, distinguiendo fallos de pruebas
y errores de infraestructura.

## Resultados y límites

Verificación actual, **2026-12-02**, con la nueva imagen frontend corregida y backend
F1 estable del entorno QA: **10/10 E2E aprobadas, 0 fallidas y 0 omitidas**, `exit 0`,
**55.0 segundos**. El recorrido F1 con las tres nuevas regresiones aprobó en **31.0
segundos**. Se ejecutó la suite completa con el comando anterior, Microsoft Edge
headless y `E2E_BASE_URL=http://127.0.0.1:8099`. Se utilizó ejecución autorizada fuera
del sandbox por el bloqueo `spawn EPERM` ya conocido; no hubo otro intento fallido.
El archivo actual `frontend/test-results/.last-run.json` confirma `status: passed`
y `failedTests: []`. TypeScript estricto del spec finalizó además con `exit 0`.

La regresión de la selección remota quedó comprobada con observación real de eventos
`request` del navegador, sin interceptar ni simular respuestas:

- Vehículo: todos los datos completos salvo propietario; error visible y **0 POST**
  a `/api/v1/tuc-tucs`. Después de elegir propietario desaparece el error, el envío
  devuelve **201** y el contador es **exactamente 1 POST**. Una consulta posterior
  confirma su propietario y una sola coincidencia por placa.
- Línea: error visible por propietario vacío y **0 POST** a `/api/v1/lineas`;
  corregir selección elimina el error y permite **201 con exactamente 1 POST**.
- ActionForm A1: motivo válido y vehículo vacío produce error y **0 POST** al
  comando `asignar-tuc-tuc`; seleccionar vehículo elimina el error y permite
  **200 con exactamente 1 POST**. La reasignación posterior también pasa.

Estas aserciones están en `frontend/e2e/phase1.spec.ts`, mediante `observePosts`
y los pasos «Vehículo UI: corregir propietario obligatorio permite una sola alta»,
«Alta de línea mediante formulario UI conectado a API» y «Asignación y reasignación
UI preservan piloto e historial». La aprobación del recorrido incluye tanto el
bloqueo inicial como la recuperación del formulario, sin cerrar ni reabrir el diálogo.
El defecto original correspondía al error manual de un selector sin registro en
React Hook Form; el E2E verifica el resultado observable de la corrección realizada
por el responsable frontend, sin editar código de producto desde QA.

Se regeneraron las 14 capturas descritas abajo y se inspeccionaron visualmente las
actuales de detalle ADMIN a 320 px y lista PROPIETARIO a 390 px: contenido legible y
sin cambios visuales inesperados. No hubo overflow horizontal ni excepciones JS en
el recorrido. Esta ejecución utiliza el backend F1 estable y **no acredita Fase 2**
ni su migración financiera V3.

Verificación anterior, 2026-12-01, después de reconstruir el frontend con la corrección
CSRF y comprobar el entorno QA saludable: **10/10 E2E aprobadas, 0 fallidas y 0
omitidas**, `exit 0`, **28.7 segundos**. El recorrido Fase 1 aprobó en **16.6
segundos** y las nueve pruebas de fundamentos también aprobaron. Se ejecutó el
comando completo de la sección anterior con `E2E_BASE_URL=http://127.0.0.1:8099`
y `PLAYWRIGHT_CHANNEL=msedge`. `frontend/test-results/.last-run.json` registra
`status: passed` y `failedTests: []`.

El recorrido final ejecutó todos los pasos preparados: alta/asignación/reasignación
UI, conservación de piloto e historial, los cuatro ámbitos independientes de
propietarios/pilotos y sus negativas HTTP, inactivación/reactivación conservando
vínculos, refresh con rotación de cookie HttpOnly, logout con JWT invalidado,
ocultación de acciones por rol y revocación inmediata del piloto desactivado.
No hubo excepciones JavaScript ni overflow horizontal en las medidas comprobadas.
La comprobación estática independiente del spec con TypeScript estricto también
finalizó con `exit 0`.

Se generaron **14 capturas PNG**, ocho de fundamentos y seis de Fase 1. Las de F1
están en `frontend/test-results/phase1-Fase-1-real-altas-f-09aa0-ión-tres-roles-y-revocación/`:

- `fase1-login.png`.
- `fase1-detalle-320.png`, `fase1-detalle-390.png`, `fase1-detalle-1366.png`.
- `fase1-propietario-390.png` y `fase1-piloto-320.png`.

Se inspeccionaron visualmente las capturas de detalle 320/1366, propietario 390 y
piloto 320: tipografía y tarjetas legibles, historial visible en ADMIN y acciones
administrativas ausentes en PILOTO. La barra inferior fija observada en la captura
de página completa no acredita por sí sola la navegación con teclado ni una
auditoría de superposiciones en todos los estados.

### Hallazgo CSRF encontrado y corregido

Primera ejecución real, 2026-12-01, Edge headless sobre QA aislado:
**9 aprobadas y 1 fallida, 0 omitidas**, 35.9 segundos. Las nueve pruebas de
fundamentos aprobaron. El recorrido Fase 1 creó la línea desde UI y realizó la
primera asignación, pero la segunda escritura UI (reasignación al vehículo A2)
devolvió **403**, esperado 200. El piloto y el vehículo A1 permanecían visibles;
el diálogo de reasignación mostró «Acceso denegado». Los pasos posteriores no se
ejecutaron en ese intento. Se informó al principal sin modificar producción ni
relajar la aserción. La corrección de producto fue realizada por frontend y
validada en la ejecución final indicada arriba.

El primer intento quedó impedido antes de ejecutar tests por `spawn EPERM` del
sandbox; se repitió con la autorización de ejecución correspondiente. Ese bloqueo
no se contabiliza como fallo funcional. El principal debe consolidar el resultado
y la resolución del hallazgo en `IMPLEMENTATION_STATUS.md` antes de cerrar Fase 1.

Dos repeticiones dirigidas de `phase1.spec.ts` reprodujeron el mismo 403
(9.4 y 8.7 segundos). En la última se conservó un diagnóstico JSON seguro:
Authorization presente, header CSRF presente, cookie CSRF **ausente** en la
petición A2 y ninguna eliminación de esa cookie por la propia respuesta fallida.
La prueba no llama `page.request` ni comparte cookies de los actores API con el
navegador: entre A1 y A2 sólo hay interacción UI. El principal y frontend recibieron
el hallazgo. El diagnóstico sólo contenía estados y booleanos. Playwright limpia
`test-results/` al iniciar cada ejecución: el contexto/JSON de los intentos fallidos
fue sustituido por las capturas y el resultado final aprobado. Los conteos y el
diagnóstico histórico quedan registrados aquí y fueron comunicados al principal.

La creación transaccional de las dos tarjetas municipales y sus restricciones SQL
corresponde a `FleetOperationsIT`; el historial E2E no equivale a una consulta de esas
tablas. PostgreSQL/Flyway, concurrencia, exclusiones, rollback, replay idempotente,
JWT alterado/expirado y último ADMIN deben verificarse en las suites backend reales.
La negativa de `/pagos` comprueba la frontera de permisos de Fase 1; no acredita
existencia ni funcionamiento del módulo financiero de fases posteriores.
No se prueban pagos, créditos, mantenimiento, archivos S3, offline o sincronización
porque sus funcionalidades aún no pertenecen a esta fase. Las comprobaciones
responsive y etiquetas accesibles no equivalen a una auditoría WCAG exhaustiva.

Ante un fallo: conservar el nombre del paso, el estado HTTP o la aserción y la captura
disponible; reproducir con el mismo comando en QA. No copiar cuerpos de login,
cookies, contraseñas ni tokens al informe. No borrar volúmenes ni datos para ocultar
fallos: las siguientes ejecuciones generan identidades nuevas.
