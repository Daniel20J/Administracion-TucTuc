# Verificación de Fase 2: catálogos y operaciones financieras

Responsable qa. Preparación: 2026-12-02; ejecución financiera: 2026-12-03.
Estado: **catálogos verificados por el principal; recorrido financiero aprobado**.
Esta evidencia no sustituye el resto de criterios de aceptación de Fase 2.

## Entorno de catálogos

`frontend/e2e/phase2-catalogs.spec.ts` requiere exactamente
`E2E_BASE_URL=http://127.0.0.1:8099`, el entorno Docker QA aislado y el archivo
ignorado `.tools/phase1-qa-credentials.json` de credenciales exclusivas QA.
Sin configuración o credenciales válidas falla explícitamente, sin `skip` ni
alternativa con una cuenta personal. El principal debe comprobar la separación
de base/volumen y confirmar imágenes backend/frontend nuevas saludables antes
de autorizar cualquier ejecución. La verificación inicial de F1 por sí sola no acredita V3/V4.

Comando previsto desde `frontend/`, una vez autorizada la ejecución:

```powershell
$env:E2E_BASE_URL = 'http://127.0.0.1:8099'
$env:PLAYWRIGHT_CHANNEL = 'msedge'
npm run test:e2e -- phase2-catalogs.spec.ts
```

La suite estándar contiene once tests al incluir este recorrido independiente.
El principal ejecutó y aprobó los once en QA antes del recorrido financiero.

## Alcance preparado

- Fixtures reales mediante API: dos propietarios con líneas distintas y un piloto
  activo asignado a la línea A. Cada cuenta usa nombre único y contraseña aleatoria.
  Sin inserciones SQL, mocks ni generación de cuotas o cobros.
- ADMIN crea un motivo desde UI con flags explícitos, edita ambos flags y lo
  desactiva/reactiva. La API confirma su identidad, opciones y ausencia de duplicados.
- PROPIETARIO crea un esquema futuro de siete días mediante UI: los importes de
  creación parten vacíos, se completan todos y domingo cero se acepta como dato
  válido. Fecha de negocio derivada del encabezado HTTP Date de QA y convertida a
  America/Guatemala, sin depender del reloj del equipo: inicio +2 días y reemplazo +9.
- Reemplazo explícito por UI: el POST debe llevar `reemplazaId` y
  `versionReemplazada` del esquema seleccionado. La API verifica anterior cerrado
  en nuevoDesde-1, versión incrementada, importes anteriores intactos, nuevo tramo
  abierto y sin modificar el esquema de la otra línea.
- Backend rechaza escritura de esquema por PILOTO con 403, lectura/escritura ajena
  con 404 y reemplazo que apunte al esquema de otra línea con 404. Los intentos
  incluyen CSRF válido, JWT real e Idempotency-Key UUIDv7.
- PROPIETARIO lee motivos pero no puede crearlos, editarlos ni activarlos; PILOTO
  no consulta el catálogo. PILOTO lee sólo los esquemas de su línea vigente y su
  pantalla no contiene formulario ni acciones de creación/reemplazo.
- Capturas de esquemas autenticados a 320, 390 y 1366 px, propietario en catálogo
  a 390 px y piloto en esquema a 320 px; ausencia de overflow y excepciones JS.

## Evidencia y resultados

Catálogos: **11/11 E2E de la suite estándar aprobados**, 39.7 s, según ejecución
y evidencia archivada por el principal en `output/phase2-standard-e2e/`.
Incluye fundamentos, regresiones F1 y recorrido de catálogos. Los resultados
backend/Vitest se conservan por separado en IMPLEMENTATION_STATUS.

El spec fue comprobado con TypeScript estricto (`noEmit`, `strict`,
`noUncheckedIndexedAccess` y `exactOptionalPropertyTypes`): **exit 0**, sin
diagnósticos. Esto verifica sus tipos, no la ejecución ni integración de sus pasos.
Se leyeron los controladores/DTO de `cuotas/catalogos` y las pantallas de frontend
preparadas. Las etiquetas accesibles están coordinadas con su responsable; antes
de ejecutar se contrastarán sus cambios finales y la integración de rutas.
No se modifican
manifests, rutas, código de producto, pruebas F1 ni decisiones de negocio desde QA.
No imprimir cuerpos de login, cookies, contraseñas, access/refresh tokens o el
archivo de credenciales. Las aserciones usan rutas, estados y DTO de dominio.

Los catálogos no prueban generación diaria, pagos, anticipos, exoneraciones,
concurrencia financiera, tarjetas SQL, taller, S3, offline o sincronización.
Las decisiones financieras las confirmó el usuario, como recoge
`PHASE2_CONTRACTS.md`. Las capturas y controles básicos no sustituyen WCAG completa.

## Operaciones financieras con reloj exclusivo de pruebas

Actualización posterior del 2026-12-02: el usuario confirmó las tres decisiones
de negocio y el monto exigible manual por tiempo trabajado. La mención anterior
a decisiones pendientes corresponde a la preparación inicial de los catálogos;
no describe el contrato financiero vigente. Se utiliza el corte de 00:05 de
America/Guatemala, anticipo aplicado sólo por decisión explícita y reversión
completa antes de exonerar una cuota que tenga pagos vigentes.

Responsable qa. Archivo nuevo: `frontend/e2e/phase2-finance.spec.ts`.
Estado: **E2E financiero aprobado: 1/1**. No se modificó el
spec de catálogos ni código de producto para construir este recorrido.

### Guardas y harness requerido

El principal prepara una aplicación Java de prueba sobre testclasspath con un
`Clock` primario controlado por archivo. Mantiene JWT/CSRF, servicios y PostgreSQL
reales. Las clases de reloj de prueba deben quedar fuera del JAR de producción.
La base pertenece al proyecto Docker `tuctuc-phase1-qa`, PostgreSQL16 en puerto
5459; frontend compilado en preview8099 con proxy a backend8098. No se conecta
a la base personal ni requiere endpoints de control de reloj.

Antes de leer credenciales o escribir el reloj, el spec exige:

- `E2E_BASE_URL=http://127.0.0.1:8099`, el mismo `baseURL` de Playwright y
  `E2E_CONTROLLED_CLOCK=true`.
- Marcador `.tools/phase2-clock-harness.json` con `mode=TEST_ONLY`,
  `databaseProject=tuctuc-phase1-qa` y `baseURL` idéntico al autorizado.
- `clockFile` absoluto que coincida exactamente con
  `.tools/phase2-qa-clock.txt` del workspace; directorio y archivo regulares,
  sin enlaces simbólicos, y contenido ISO válido.

Las guardas se repiten antes de cada avance. Sólo se permite avanzar de manera
monotónica hasta D0+4 fechas de negocio. Se escribe primero un archivo temporal
en el mismo directorio y se hace `rename` atómico al archivo exacto autorizado.
D3/D4 se fijan a 00:06 Guatemala, posteriores al corte confirmado. El spec nunca
retrocede el reloj ni lo restaura silenciosamente al terminar. Tras los avances
se autentican otra vez los actores API, respetando la expiración real de JWT.

Faltar cualquiera de las condiciones produce error claro; no hay `skip` ni un
fallback a reloj o credenciales personales. Las credenciales dummy se leen del
archivo ignorado ya usado en QA. No se imprimen tokens, cookies o contraseñas.

### Recorrido financiero preparado

1. D0: crear por API cuentas/perfiles reales de dos propietarios y un piloto,
   dos líneas, vehículo activo y asignaciones antes del primer corte. Crear
   esquema de siete importes `110.00` desde D1 y dos motivos separados:
   exoneración verdadera y no entrega sin exoneración.
2. Avanzar a D3 00:06 y ejecutar generación real ADMIN con Idempotency-Key
   UUIDv7. Verificar en la línea propia tres cuotas reales de `110.00` pendientes.
   El total global del generador puede incluir otras líneas QA y no se confunde
   con el número de cuotas de este fixture.
3. Abrir `/cuotas?lineaId=...` sin mes; la petición UI debe omitir `mes` y usar
   `fechaActual=D3`/mes devueltos por backend. Simular pago `250.00` sin crear
   registros y confirmarlo por UI: aplicaciones `110.00/110.00/30.00`, saldo
   restante `80.00`. Segundo pago UI `100.00`: aplicado `80.00`, anticipo `20.00`.
4. Avanzar a D4 y generar la nueva cuota `110.00`: debe seguir pendiente por
   `110.00` aunque exista anticipo. En historial de pagos aplicar `20.00` por UI
   a D4 mediante selección manual. El pago fuente conserva recibido `100.00`,
   disponible cero y no aparece otro ingreso de dinero; D4 queda con saldo `90.00`.
5. Revertir desde UI los `250.00` completos con motivo y confirmación explícita:
   se conserva recibido y las tres aplicaciones históricas, pero sin efecto
   vigente. D1/D2 vuelven a `110.00` pendientes; D3 tiene pagado `80.00` y saldo
   `30.00`; D4 conserva pagado `20.00` y saldo `90.00`. No hay reembolso automático.
6. Ajustar D1 por UI a exigible `50.00` con motivo de exoneración. Pagar `50.00`
   desde UI usando SELECCION únicamente D1. Debe quedar ENTREGADA, original
   `110.00`, exonerado `60.00` y saldo cero; D2 no recibe ese dinero. Exonerar D2
   completamente por UI: original `110.00`, exigible cero, EXONERADA.
7. Intentar por UI otro lote D1..D3 que contiene cuota pagada: esperar HTTP422
   `QUOTA_OPERATION_NOT_ALLOWED`, mensaje de reversión previa y los cuatro DTO
   idénticos antes/después, demostrando que no se aplicó parte del lote.
8. Anotar D3 con motivo que no exonera por API: conservar su saldo `30.00`.
   Comprobar aplicaciones revertidas en el historial y pagos confirmados totales
   `150.00`, con el registro `250.00` preservado como REVERTIDO.
9. Comprobar PILOTO POST pago403 con CSRF válido, propietario ajeno cuota/pago404,
   piloto calendario ajeno404/flota403, flota del propietario sólo su línea y UI
   del piloto de sólo lectura y flota UI sin líneas ajenas. Cinco capturas:
   financieras320/390/1366, flota1366 y piloto320,
   sin overflow horizontal ni excepciones JavaScript.

Las aserciones finales suman cadenas decimales mediante `BigInt`, sin float:
original `440.00`, exigible `270.00`, exonerado `170.00`, pagado `150.00` y saldo
`120.00`. El spec prepara `finance-exact-totals.json` con DTO de dominio, fechas
y pagos sin secretos; en caso de fallo intentará guardar `finance-failure.png`
sin reemplazar la excepción original.

### Ejecución y evidencia verificadas

Sólo tras confirmación explícita del principal de harness/backend/frontend/QA
saludables, desde `frontend/`:

```powershell
$env:E2E_BASE_URL = 'http://127.0.0.1:8099'
$env:E2E_CONTROLLED_CLOCK = 'true'
$env:PLAYWRIGHT_CHANNEL = 'msedge'
node node_modules/@playwright/test/cli.js test --config playwright.finance.config.ts
```

Hay doce tests en el repositorio al añadir este recorrido. La configuración
central excluye el financiero y ejecuta los once de fundamentos/F1/catálogos
en el entorno estándar. `playwright.finance.config.ts` selecciona exclusivamente
el financiero, que **debe rechazar** la ejecución sin su harness. No se utiliza
la configuración financiera con una base/reloj diferente.

Verificación estática ejecutada: TypeScript estricto del spec, incluyendo tipos
`node,vite/client` y JSX, **exit 0**. Un primer comando sin los tipos de Vite
detectó la importación CSS transitiva y se repitió con la configuración de tipos
correcta; no se cambió código de producto ni se debilitó TypeScript.
Ejecución financiera final: **1 aprobada, 0 fallidas, 0 omitidas**; recorrido
26.1 s, ejecución total 31.7 s, exit 0. Backend8098 y proxy frontend8099
comprobaron salud UP antes de ejecutar. El primer intento se detuvo a los
300 s en el selector de prueba `getByLabel` exacto del método de pago,
antes de crear un pago. El snapshot mostraba el combobox disponible.
Se corrigieron los tres selectores nativos a `getByRole('combobox', ...)`,
sin alterar el producto ni las expectativas financieras. Se añadió timeout
local de 30 s y diagnóstico limitado a método/ruta/estado HTTP, sin cuerpos,
cabeceras, credenciales ni query strings. No se habilitaron trazas con secretos.

El reintento creó fixtures nuevos desde el D3 ya alcanzado; nunca retrocedió
el reloj ni borró datos. Fechas del fixture aprobado: D1=2026-12-07,
D2=2026-12-08, D3=2026-12-09 y D4=2026-12-10. El reloj quedó en
`2026-12-10T06:06:00.000Z` exclusivamente en el harness de pruebas.

Comprobaciones aprobadas: dos pagos UI201, aplicación explícita de anticipo200
sin nuevo ingreso, reversión completa200 con aplicaciones conservadas,
ajuste110→50 y pago seleccionado50, exoneración completa201, lote inválido422
sin mutación parcial, anotación no exonerante, permisos PILOTO403 y propietario
ajeno404, calendario y flota autorizados. El JSON final confirmó:
original440.00, exigible270.00, exonerado170.00, pagado150.00 y saldo120.00.
No hubo excepciones JavaScript; se comprobaron cadenas exactas con BigInt.

Evidencia archivada en `output/phase2-financial-e2e/`: cinco PNG inspeccionados
(cuotas320/390/1366, flota1366 y piloto320), `finance-exact-totals.json`
y resultado Playwright. El primer fallo se conserva aparte en
`output/phase2-finance-attempt1/`. Las capturas financieras no presentan
overflow horizontal. Observación visual no bloqueante: el enlace accesible
«Saltar al contenido» permanece visible en algunas capturas por el estado de
foco del teclado; debe conservarse su función de accesibilidad.

El recorrido no acredita concurrencia financiera exhaustiva, SQL/auditoría de
todos los eventos ni rollback bajo múltiples procesos; esos criterios requieren
las IT PostgreSQL complementarias. No prueba taller, S3, offline, sincronización
o módulos posteriores, ni implica por sí solo que Fase 2 esté terminada.
