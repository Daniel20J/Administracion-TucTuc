# Contratos REST de TucTuc Manager

Fecha: 2026-12-01. Este documento define el contrato general del sistema. Fase 0 entregó únicamente salud y fundamentos. **Fase 1 está autorizada para seguridad y flota; su contrato concreto es [PHASE1_CONTRACTS.md](PHASE1_CONTRACTS.md)** y prevalece sobre los esbozos generales de esas capacidades en este documento. Autorizar un contrato no acredita endpoints ya implementados: existencia efectiva, pruebas y exposición se verifican en [IMPLEMENTATION_STATUS.md](IMPLEMENTATION_STATUS.md). Las demás rutas de negocio continúan futuras y no deben simularse en frontend.

La plataforma backend acordada por instrucción explícita del usuario es Java 21 con Spring Boot 4.2.0 y PostgreSQL 16; D-015 en [DECISIONS.md](DECISIONS.md) sustituye las referencias previas a Boot 3. La adaptación del framework conserva los contratos HTTP, DTO, errores ProblemDetail y permisos aquí definidos. La compilación y las pruebas de integración deben acreditar la compatibilidad efectiva antes de declararla verificada.

## Convenciones comunes

Base `/api/v1`. JSON UTF-8; nombres de campos camelCase y enums mayúsculos. Fechas de negocio `YYYY-MM-DD`, mes `YYYY-MM`, instantes ISO 8601 con offset/Z; fechas visibles DD/MM/YYYY y zona de negocio America/Guatemala. Moneda GTQ y importes como cadenas decimales exactas con dos posiciones, por ejemplo `"250.00"`; el servidor valida escala y rango NUMERIC(12,2). Los identificadores de negocio y operaciones serán UUIDv7 generados por una implementación compatible, sin inferir autorización del identificador ni de su timestamp.

DTO de entrada y salida separados de entidades JPA; no se aceptan roles/propiedad/usuario registrador del cliente como autoridad. Un POST de creación devuelve 201 con Location y DTO; una acción puede devolver 200 con resultado o 204 sin cuerpo. Los listados usan `{items, page, size, totalElements, totalPages}`; `page` empieza en 0, `size` por defecto 20 y máximo 100. Filtros según recurso: `q`, `estado`, `lineaId`, `tucTucId`, `pilotoId`, `desde`, `hasta`, `anio`, `mes`. Rango inclusivo de fechas para usuario; implementación normaliza límites. Orden `sort=campo,asc|desc` sobre lista permitida y desempate por id. Rechazar tamaños, campos y filtros inválidos, no interpolarlos en SQL.

Las escrituras mutables incluyen `version` en el DTO de acción/actualización; el servidor compara versión y devuelve nueva versión. CREATE no exige versión base. No se permite PATCH genérico para modificar saldos, actor, aplicaciones o estados calculados. DELETE significa baja lógica/finalización cuando corresponda; para transacciones confirmadas se exige una acción explícita de corrección/reversión, todavía no implementada.

En acciones monetarias o susceptibles de reintento, cabecera `Idempotency-Key: <clientOpId>` obligatoria. El actor se deriva de sesión; clave efectiva actor+operationId, hash canónico de método/ruta/payload/version y resultado mínimo seguro. Mismo id/mismo contenido: resultado ya confirmado; distinto contenido: 409 `IDEMPOTENCY_KEY_REUSED`; comando concurrente aún en proceso: 409 `OPERATION_IN_PROGRESS`, reintentable sin cambiar id. Se autoriza también antes de devolver replay. No hay otra ejecución de negocio al pasar por sync. No se confirma idempotencia en una transacción diferente de su efecto monetario.

## Errores y seguridad

Errores `application/problem+json`, basados en ProblemDetail, con campos `type`, `title`, `status`, `detail`, `instance` y extensiones compatibles con el maestro: `codigo`, `mensaje`, `errores`, `traceId`. `errores` es un mapa de campo a mensaje en español. No se publican stack traces, SQL, tokens ni existencia de registros privados fuera del ámbito. 401 sin sesión válida; 403 operación de rol prohibida; 404 recurso inexistente o fuera del ámbito cuando revelar su existencia sería inapropiado; 409 versión/duplicado; 400 DTO inválido; 422 regla de negocio; 413 archivo excedido; 429 límite de solicitudes. 500 solo error inesperado con traceId.

```json
{
  "type": "about:blank",
  "title": "Solicitud inválida",
  "status": 400,
  "detail": "Existen campos inválidos",
  "instance": "/api/v1/cuotas/pagos",
  "codigo": "VALIDATION_ERROR",
  "mensaje": "Existen campos inválidos",
  "errores": {"monto": "El monto debe ser mayor que cero"},
  "traceId": "identificador-generado-por-servidor"
}
```

En rutas de negocio se exige Bearer access token salvo los flujos públicos explícitos de autenticación, con comprobación de usuario activo, sesión, rol y propiedad en cada petición. ADMIN = A, propietario autorizado = O, piloto sobre línea vigente = P. Ningún permiso listado elimina la comprobación de propiedad. El contrato F1 fija JWT HS256 10 minutos, refresh opaco/hash 7 días configurable y cookie tuctuc_refresh HttpOnly/Strict/Path `/api/v1/auth`, Secure salvo desarrollo HTTP explícito. `GET /auth/csrf` público devuelve token/headerName y se exige X-XSRF-TOKEN en toda ruta unsafe, incluyendo login/refresh/logout. La implementación debe mantener la denegación para capacidades de fases posteriores.

## Salud de Fase 0

`GET /api/v1/health`, público, devuelve 200 `{"status":"UP"}` cuando la aplicación está disponible. No devuelve módulos ficticios, usuarios, montos, credenciales ni datos de la base. La disponibilidad de PostgreSQL y migraciones se comprueba separadamente; salud de proceso no acredita persistencia ni negocio. Si el principal habilita `/actuator/health`, solo expone salud mínima, sin detalles sensibles. El comportamiento se valida en pruebas reales de Fase 0 antes de declararlo operativo.

## Autenticación usuarios y personas

Contrato F1 implementable, DTO exactos, interfaz compartida de identidad y permisos en [PHASE1_CONTRACTS.md](PHASE1_CONTRACTS.md). No hay registro público, cambio de rol ni cambio de usuarioId vinculado. La baja con liquidación permanece F4; F1 diferencia desactivación de cuenta y cierre administrativo de asignación sin cálculos monetarios.

- `POST /auth/login`: `{identificador,password}` → `{accessToken,tokenType,expiresIn,usuario}` más cookie refresh. Respuesta genérica de credenciales inválidas; sin selector de rol cliente.
- `POST /auth/refresh`: cookie y CSRF aplicable → access token/cookie rotados; reutilización detectada revoca según política.
- `POST /auth/logout`: revoca sesión y limpia cookie; `GET /auth/me` → usuario mínimo y permisos efectivos; `PUT /auth/change-password`: contraseña actual/nueva sin eco de secretos.
- CRUD autorizado `GET/POST /usuarios`, `GET/PUT /usuarios/{id}` y `PATCH /usuarios/{id}/activo`: A. No registro público. La administración de propietario usa `GET/POST /propietarios`, `GET/PUT /propietarios/{id}`: A; consulta individual O sobre sí mismo cuando proceda.
- `GET/POST /pilotos`, `GET/PUT /pilotos/{id}`: A administra, O consulta sus asignados, P solo perfil/saldo permitidos. DTO: nombre, teléfono, licencia, fechaIngreso, usuarioId y version; credenciales por flujo seguro separado.
- `POST /pilotos/{id}/asignar`: A, `{lineaId,motivo,version}`. Cierra/abre vigencias atómicamente a instante servidor y rechaza incompatibilidad. F1 no acepta `desde` ni retroactividad de cliente. `POST /pilotos/{id}/desasignar`: A, motivo/version; cierra y desactiva cuenta/revoca mediante frontera de seguridad, sin simular liquidación.
- `POST /pilotos/{id}/baja`: A, `{fecha,motivo,version,...decisionesLiquidacion}`. Su contrato financiero final depende D-P03, no se confirma hasta cerrar esa decisión; no autoaplica crédito. Revoca acceso y conserva historial.

## Líneas vehículos y estados

F1 usa JDBC, versiones y auditoría/idempotencia V1; perfiles y propiedad son inmutables según su contrato específico. Los endpoints de mantenimiento, días y demás fases listados aquí siguen futuros.

- `GET/POST /lineas`, `GET/PUT /lineas/{id}`: A administra; O/P consultan ámbito. DTO línea: id, numero, propietarioId, observacion, piloto/vehículo vigentes, estadoOperativo, causasEstado y version.
- `GET /lineas/{id}/historial`: historial autorizado con vigencias, actor y causas saneadas.
- `POST /lineas/{id}/asignar-tuc-tuc`: solo A; `{tucTucId,motivo,version}` → recibo con nueva asignación y dos referencias de trámites. Instante servidor sin `desde` cliente; F1 exige propietario igual y vehículo no ligado a otra línea. Conserva piloto e historial, sin implementar cuotas. `POST /lineas/{id}/desasignar-tuc-tuc`: solo A, motivo/version, conserva historial y piloto.
- `PATCH /lineas/{id}/estado`: A, `{causaManual,motivo,version}`; F1 solo null/VARADO/SIN_PERMISO y hora servidor. No permite imponer RENTADA/SIN_PILOTO/SIN_VEHICULO ni invalidar causas calculadas. Activación O usa endpoint de vehículo.
- `GET /lineas/estado-flota`: A/O y P en alcance mínimo → estado principal y causas. Debe resolver ruta literal antes que `{id}`.
- `GET/POST /tuc-tucs`, `GET/PUT /tuc-tucs/{id}`: A administra; O/P consultan ámbito. DTO: placa, marca, modelo, anio, color, propietarioId, activo y version.
- `PATCH /tuc-tucs/{id}/activo`: A/O, `{activo,motivo,version}` con instante servidor. No desvincula piloto/línea. No acepta fecha efectiva retroactiva de cliente en F1.
- `GET /tuc-tucs/{id}/dias-trabajados?anio=`: A/O/P en ámbito → desdeMantenimiento, mensual y anual, referencia al mantenimiento y fecha de cálculo.

## Esquemas, cuotas y pagos de Fase 2

Contrato vigente y DTO completos: [PHASE2_CONTRACTS.md](PHASE2_CONTRACTS.md).
Todas las rutas usan `/api/v1`, dinero string exacto, permisos en backend y
`Idempotency-Key` UUIDv7 en escrituras. No admitir compensación de taller externa.

- Catálogos: esquemas semanales por línea con vigencia/versionado y motivos.
- Lecturas: `/cuotas/calendario`, `/cuotas/flota`, `/cuotas/pendientes`,
  `/cuotas/responsables`, `/cuotas/{id}` plano y `/{id}/aplicaciones` paginado.
- Pagos: POST `/cuotas/pagos/simular` y `/cuotas/pagos`; GET listado/detalle;
  POST `/cuotas/pagos/{id}/aplicar-anticipo` y `/{id}/revertir`.
- Correcciones: POST `/cuotas/exonerar`, GET `/cuotas/exoneraciones/{id}`,
  PATCH `/cuotas/{id}` para anotación y POST `/{id}/ajustar-monto` para monto exigible.
- Generación: POST `/cuotas/generar` y GET `/cuotas/generaciones/{id}` autorizados
  para ADMIN. Calendario nunca genera deuda por el hecho de consultarlo.

ADMIN/propietario autorizado escriben operaciones financieras; el piloto consulta
sólo su ámbito. Exonerar o ajustar exige revertir primero pagos vigentes. El ajuste
conserva original y permite cerrar Q110 original con Q50 exigible y Q50 pagado.
El anticipo no se aplica automáticamente ni se traslada a otro piloto/línea.
La evidencia de cada operación consta en IMPLEMENTATION_STATUS y PHASE2_TESTING.

## Taller mantenimiento e historial futuros

- `GET/POST /ingresos-taller`, `GET/PUT /ingresos-taller/{id}`: A/O registran y consultan; P registra sobre su unidad y edita solo registros permitidos aún sin aprobación. DTO de creación: id UUID cliente, lineaId, tucTucId, tipo, tallerId, fechaIngreso, fechaSalida opcional, descripcion, detalles con repuestoId o nombreLibre/cantidad/precioUnitario/proveedorId, manoObra, otrosGastos, pagador y montoPagadoPorPiloto. Totales son de salida, recalculados. Origen se valida según canal, no concede derechos.
- `POST /ingresos-taller/{id}/aprobar`: A/O, `{version,montoReconocido,observacion}` idempotente; crea crédito únicamente si procede factura del piloto. No compensa cuota. `POST /ingresos-taller/{id}/rechazar`: A/O, `{version,motivo}`; recalcula mantenimiento cuando aplica y mantiene historial.
- `GET /mantenimientos/proximos`: ámbito A/O/P, devuelve modo, urgencia, días o km restantes y causa de pausa; sin ordenar días contra km como una sola magnitud.
- `PUT /tuc-tucs/{id}/programa-mantenimiento`: A/O, modo, intervalo y avisos configurables con version; no P.
- `POST /tuc-tucs/{id}/lecturas-km`: A/O/P autorizado, `{id,fecha,km}` con clave; `GET` mismo recurso consulta lecturas. Valores/correcciones se validan en servidor.
- `PATCH /dias-servicio/{id}`: solo A, `{cuenta,motivo,version}`; auditoría y recálculo necesario.
- `GET /tuc-tucs/{id}/historial-repuesto/{repuestoId}`: historial físico filtrado; `GET /repuestos/{id}/frecuencia?tucTucId=`: requiere vehículo autorizado.
- Se conserva el endpoint del análisis `GET /lineas/{id}/historial-repuesto/{repuestoId}` como alias futuro **exigiendo tucTucId** y verificando que perteneció a esa línea en el intervalo solicitado. No agrega todos los vehículos de la línea como un único historial físico. Falta de parámetro produce 400.

## Cuentas liquidaciones y crédito futuros

- `GET /creditos-piloto?pilotoId=`: A/O, P solo propio. Devuelve reconocido, compensado, reembolsado, saldo, estado y referencias autorizadas.
- `POST /creditos-piloto/{id}/decidir`: A/O, idempotente, `{version,decision,monto,destinoId,observacion}`. Decisiones CUOTAS, ANTICIPO, DEUDA, REEMBOLSO, MANTENER; campos obligatorios dependen decisión. MANTENER no mueve dinero; las demás exigen monto positivo. CUOTAS genera pago COMPENSACION_TALLER y aplicaciones en misma transacción. ANTICIPO espera D-P01. No aceptar un crédito ajeno al piloto destino.
- `GET/POST /deudas-piloto`: A administra; O/P consultan ámbito. Alta contiene pilotoId, lineaId, fecha, concepto, descripcion y monto. Cualquier permiso adicional de O para crear o cobrar deuda requiere aprobación explícita de contrato.
- `GET /pilotos/{id}/saldo`: saldo de cuotas, deuda adicional y crédito separados, sin netear automáticamente.
- `GET /pilotos/{id}/liquidacion`: vista previa/histórico identificado en respuesta. A confirma mediante baja según D-P03. `POST /liquidaciones/{id}/abonos`: inicialmente solo A; `{fecha,monto,observacion}` con clave y trazabilidad de aplicación a obligación. No duplica cobro por ruta de cuota ordinaria.

## Gastos cotizaciones y catálogos futuros

- `GET/POST /gastos`, `PUT/DELETE /gastos/{id}`: A escribe, O consulta; DTO fechaGasto, categoriaId, contexto lineaId/tucTucId, descripcion, monto, comprobante y version. DELETE no elimina movimiento confirmado; obliga corrección/reversión.
- `GET/POST /cotizaciones`: A escribe, O consulta; DTO repuestoId, proveedorId, precio, fechaCotizacion, vigenteHasta y observacion.
- `GET /repuestos/{id}/comparar-precios`: A/O, última cotización por proveedor, vigencia explícita, sin mezclar vencida con menor vigente.
- CRUD administrativo en `/proveedores`, `/talleres`, `/repuestos`, `/categorias-gasto`, `/motivos-no-entrega`: A. O lectura necesaria; P solo catálogos mínimos para registrar taller. Motivo contiene nombre, exonera y cuentaDiaTrabajado. Bajas de catálogo no destruyen referencias históricas.

## Impuestos tarjetas y rentas futuros

- `GET/POST /impuestos`: A crea y O consulta; filtros anio/lineaId/tucTucId/tipo/estado. Entrada tipoImpuestoId, **uno** de lineaId/tucTucId según tipo, anio, monto y fechaVencimiento; no doble ámbito contradictorio.
- `PATCH /impuestos/{id}/pagar`: A, `{fechaPago,version}` con clave y referencias de archivos; idempotente. Sin tasas legales por defecto.
- `GET /tarjetas-operaciones`: A/O consulta. `PATCH /tarjetas-operaciones/{id}/actualizar`: A, `{fechaActualizacion,version}` más evidencias; conserva municipio, asignación/año y vencimiento 31 diciembre. No monto propio.
- `GET/POST /rentas`, `GET/PUT/DELETE /rentas/{id}`: A escribe, O consulta. DTO lineaId, arrendatarioNombre/Telefono, fechaInicio/Fin, montoMensual, diaPago y observacion. DELETE finaliza lógicamente sin eliminar cobros; vigencias incompatibles se rechazan.
- `GET /rentas/{id}/cobros`: A/O consulta; `PATCH /rentas-cobros/{id}/pagar`: A, fechaPago/version y clave. Cobro único renta+mes; corrección posterior requiere reversión.

## Archivos reportes y notificaciones futuros

- `POST /archivos`: multipart `file`, `id`, `entidad`, `entidadId`, `clientOpId` y hash validado; autorización por padre confirmado, nunca por texto entidad libre sin whitelist. Retorna metadatos e id, no URL pública. Límite cinco y 5 MB también bajo concurrencia. Entidad y fotografía tienen idempotencia independiente. El único `StorageService` almacenará el objeto en bucket privado AWS S3 según D-016; la base conserva metadatos y objectKey interno, sin URL pública persistente ni credenciales en el cliente. Una carga reintentada no crea un segundo objeto ni recrea el registro padre.
- `GET /archivos/{id}`: tras autorizar el registro padre, streaming privado con tipo seguro mediante backend; alternativamente podrá entregarse acceso mediante URL firmada breve cuando se concrete ese contrato. La URL firmada es efímera y no se persiste como identificador del archivo; TTL y permisos siguen por definir antes de habilitarlo. Un objectKey no concede acceso. `DELETE /archivos/{id}`: según permiso padre y política de evidencia; no elimina comprobante de movimiento confirmado sin gestión auditada.

La integración S3 comienza con comprobantes de taller en Fase 3 y se amplía en Fases 5/6. El adaptador local en volumen queda reservado a desarrollo. Estos contratos no autorizan crear recursos AWS ni utilizar credenciales en Fase 0; no se requiere conexión a AWS para inicializar los fundamentos.
- `GET /reportes/linea/{id}`, `/reportes/tuc-tuc/{id}`, `/reportes/flota`, `/dashboard/resumen`: A/O ámbito, filtros desde/hasta y `agrupar=semana|mes|trimestre|anio`. DTO separa ingresos por método, efectivo y compensación, egresos por fuente, resultado financiero y estimación identificada.
- `GET /reportes/exportar?formato=pdf|xlsx`: mismos filtros/permisos y fuente real; content-type y nombre descarga seguros. `GET /auditoria`: A; O solo registros saneados de sus recursos conforme BR-04 y sin secretos.
- `GET /notificaciones`: solo usuario actual; `PATCH /notificaciones/{id}/leer`, `PATCH /notificaciones/leer-todas`: solo propias. `POST /push/suscribir`: endpoint/keys/dispositivo validados; `DELETE /push/suscribir`: revoca únicamente dispositivo/suscripción propia. URL de notificación no concede acceso al destino.

## Sincronización futura

`POST /sync/push` recibe `{operations:[{clientOpId,entityId,entity,operation,payload,baseVersion,createdAt}]}`. `entity` y comando son whitelist de capacidades offline: ingresos taller, lecturas y pagos por actores autorizados; no despacho arbitrario a entidades. Lote máximo inicial propuesto 50 comandos, configurable; payload limitado y archivos fuera de lote. Comandos dependientes se envían en orden y no se confirman si falla su dependencia. El tamaño definitivo se valida con pruebas antes de habilitar.

Respuesta 200 por lote válido con resultados individuales `{clientOpId,status,entityId,version,result,error}`; status APPLIED, REPLAYED, CONFLICT, REJECTED o RETRYABLE. Un fallo individual no implica que todas las operaciones fallaron ni revierte comandos previos ya confirmados. Cada comando se procesa transaccionalmente con idénticas reglas a su endpoint online. Si la sesión del lote es inválida se responde 401 global; por comando se valida de nuevo ámbito/version. Los conflictos no sobrescriben local ni servidor y no se reintentan infinitamente.

`GET /sync/pull?cursor=&limit=` devuelve `{changes,nextCursor,hasMore,revocations}`. Cursor opaco por usuario/ámbito; orden estable y protocolo que no pierde commits tardíos. Incluye versión y tombstones, nunca datos fuera de permisos; ante revocación se purga caché autorizada por protocolo. El mecanismo exacto y límites de retención quedan por probar en Fase 6; no se declara cursor correcto solo por usar timestamp o secuencia. Cambiar de usuario invalida cursores locales anteriores. La continuidad offline y el descarte/sincronización en logout requieren D-P06.

## Validación antes de habilitar contratos

Cada grupo debe producir OpenAPI de rutas efectivamente implementadas, parámetros/DTO, ejemplos válidos, errores y seguridad; no publicar un Swagger que aparenta implementar todos estos contratos futuros. Se añade spec versionada al implementar la fase correspondiente. Verificar tests de ámbito, concurrencia e idempotencia junto con T01–T23 de [REQUIREMENTS.md](REQUIREMENTS.md). Las ampliaciones respecto de fuentes (salud, DTO decimal, version, idempotency y errores ProblemDetail) son decisiones documentadas, no módulos completos.
