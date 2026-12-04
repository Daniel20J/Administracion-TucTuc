# Trazabilidad de los 23 módulos de TucTuc Manager

Fecha: 2026-12-01. Alcance: análisis completo y contratos de Fase 0. Fuente de numeración: sección 8 de `referencias/PROMPT-MAESTRO.md` y sección 3 del DOCX de análisis. Se incorporan las respuestas confirmadas de `referencias/reque.txt`. Los nombres de servicio son responsabilidades propuestas, no clases ya implementadas.

La instrucción explícita posterior del usuario establece Spring Boot 4.2.0, declarado en el POM original, y sustituye el requisito anterior Spring Boot 3 de las referencias. Se mantienen Java 21, PostgreSQL 16, los 23 módulos, sus reglas y el orden de fases; véase D-015 en [DECISIONS.md](DECISIONS.md).

Todos los endpoints aquí indicados son **futuros**, bajo `/api/v1`; el contrato operativo de fundamentos se limita a salud conforme a [API.md](API.md). En los 23 módulos, **estado de negocio: pendiente de implementación y pruebas**. Las pruebas descritas son criterios futuros, no ejecuciones aprobadas. A = ADMIN, O = PROPIETARIO dentro de su propiedad, P = PILOTO sobre línea vigente. Consultas siempre aplican ámbito; las operaciones de escritura no indicadas están denegadas.

## M01 Autenticación y usuarios

- Requerimiento R01: login real, refresh rotativo, logout, cambio de contraseña, usuario actual, administración sin registro público y revocación inmediata.
- Reglas: BR-04, BR-05, BR-33; entidades usuario, refresh_token, propietario/piloto asociados; AuthService, UsuarioService y autorización central.
- API/pantallas: `/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/me`, `/auth/change-password`, `/usuarios`; Login, Perfil y Usuarios.
- Permisos: login/refresh sujetos a protección de sesión; cada rol gestiona su sesión; solo A administra usuarios. O/P no asignan roles ni amplían propiedad.
- Pruebas T01: login válido/inválido, refresh reutilizado, revocación, usuario desactivado, límites de intentos, CSRF/cookie y ausencia de datos sensibles. Dependencias: F0; fase 1; responsables security y frontend.

## M02 Líneas y flota

- R02: registro separado de línea y vehículo; propietarios y reasignación atómica manteniendo piloto e historial y creando dos trámites.
- Reglas: BR-01/02/26; entidades linea, tuc_tuc, linea_tuc_tuc, propietario, tarjeta_operaciones; LineaService, TucTucService y ReasignacionService.
- API/pantallas: `/lineas`, `/lineas/{id}`, `/lineas/{id}/asignar-tuc-tuc`, `/lineas/{id}/historial`, `/tuc-tucs`; Listado y Ficha de línea/vehículo.
- Permisos: A administra flota/asignación/propietarios; O consulta su ámbito; P consulta línea/vehículo vigentes. O puede activar por M03 sin adquirir permiso de reasignación.
- T02: unicidad número/placa, asignaciones incompatibles, rollback conjunto, cambio de vehículo conserva piloto/cuotas e historial físico separado y crea San Benito/Flores. Depende M01 y modelo F0; fase 1; backend/database.

## M03 Activación e inactivación

- R03: activar/inactivar con fecha/motivo manteniendo vínculos, suspensión de cuota/servicio/avisos y reanudación sin reiniciar conteo.
- Reglas: BR-03/07/18; entidades tuc_tuc y tuc_tuc_activacion_historial; ActivacionService.
- API/pantallas: `PATCH /tuc-tucs/{id}/activo`; interruptor con motivo en ficha y estado de flota.
- Permisos: A y O autorizado modifican; P consulta; no baja lógica del vehículo por este comando.
- T03: vínculos conservados, recuperación de fechas anteriores usa estado histórico, ningún día ni cuota posterior inactiva; reactivar conserva 17 días. Depende M02; fase 1, efectos integrados M06/M09/M10 posteriores; backend/maintenance.

## M04 Pilotos y asignaciones

- R04: alta/baja de piloto, usuario, licencia, contacto y asignación histórica única; conservar responsable de obligaciones.
- Reglas: BR-02/04/05/22; entidades piloto, asignacion_piloto, usuario y futura liquidacion_piloto; PilotoService, AsignacionService, BajaPilotoService.
- API/pantallas: `/pilotos`, `/pilotos/{id}/asignar`, `/pilotos/{id}/baja`, `/pilotos/{id}/saldo`, `/pilotos/{id}/liquidacion`; Pilotos e historial.
- Permisos: solo A administra y da baja; O consulta pilotos de sus líneas; P consulta su propio saldo sin administrar personas.
- T04: una línea por piloto y viceversa, períodos históricos, usuario revocado al cierre y obligaciones del antiguo piloto no cargadas al nuevo. Depende M01/M02; administración fase 1, liquidación M13 fase 4; backend/security/finance.

## M05 Esquemas de cuota

- R05: importe por día y vigencia, sábado configurable, cero sin cuota y cambios solo futuros.
- Reglas: BR-06; entidades cuota_esquema y cuota_esquema_dia; EsquemaCuotaService.
- API/pantallas: `GET/POST /lineas/{id}/esquemas-cuota`; configuración de cuota por línea.
- Permisos: A/O modifican dentro de ámbito; P solo consulta valores aplicables mediante calendario.
- T05: sábado Q0/Q50, domingo sin cuota en escenario base, vigencias sin superposición y esquema nuevo no cambia histórico. Depende M02; fase 2; finance/database/frontend.

## M06 Cuotas diarias pagos y exoneraciones

- R06: generación, estados, pendientes, pagos completos/parciales/manuales, anticipos y exoneración con motivo.
- Reglas: BR-07 a BR-13; entidades cuota_diaria, motivo_no_entrega, pago_cuota, pago_cuota_aplicacion y anticipo; CuotaService, PagoService, ExoneracionService.
- API/pantallas: `/cuotas/pendientes`, `/cuotas/{id}`, `/cuotas/pagos`, `/cuotas/pagos/simular`, `/cuotas/exonerar`; formulario pago y detalle.
- Permisos: A/O registran pagos, selección y exoneración; P consulta, nunca marca cuota entregada. Corrección requiere permiso y auditoría.
- T06: Q330−Q250=Q80, antigüedad, selección manual, ningún cruce de piloto, concurrencia y replay, no genera rentada/inactivo/sin piloto/vehículo; taller genera hasta exonerar; exonerar pagada no elimina movimiento. Depende M01/02/04/05 y contratos M18; fase 2; finance/database/qa. D-P01 bloquea política definitiva de anticipos.

## M07 Calendario de cuotas

- R07: mensual por línea, matriz flota, resumen, detalle día, abonos y fecha cubierta; color más texto/icono.
- Reglas: BR-08/09/30; proyecciones de cuota_diaria/aplicaciones; CalendarioQueryService.
- API/pantallas: `/cuotas/calendario?lineaId=&mes=YYYY-MM`, `/cuotas/flota?mes=`; Calendario y FleetHeatmap.
- Permisos: A global, O sus líneas, P su línea en lectura. No mostrar deuda histórica ajena como deuda del piloto actual.
- T07: pago tardío modifica estado visible preservando fecha cubierta, futuro/sin cuota neutros, totales coinciden con API y filtros por propiedad. Depende M06; fase 2; frontend/finance/qa.

## M08 Reparaciones

- R08: ingreso independiente, detalles dinámicos, costos, pagador, facturas, fechas, revisión y origen web/offline.
- Reglas: BR-14/15/28; entidades taller, ingreso_taller, ingreso_taller_detalle, repuesto, archivo; IngresoTallerService y RevisionService.
- API/pantallas: `/ingresos-taller`, `/{id}`, `/{id}/aprobar`, `/{id}/rechazar`; cards, formulario y bandeja de revisión.
- Permisos: A/O registran y revisan; P crea sobre su unidad en EN_REVISION y consulta registros autorizados; edición de aprobados se restringe a corrección trazable.
- T08: total servidor, fechas coherentes, piloto no aprueba, rechazo con motivo, relación física histórica, offline sin duplicar y archivo fallido no recrea ingreso. Depende M01/02/04, M21 transversal; fase 3 con crédito M12 fase 4; maintenance/pwa/qa.

## M09 Mantenimiento

- R09: programa por días o km, avisos, registro de mantenimiento, recálculo tras rechazo y conservación de contadores mensuales/anuales.
- Reglas: BR-16/17; entidades mantenimiento_programa, ingreso_taller tipo MANTENIMIENTO, lectura_kilometraje; MantenimientoService.
- API/pantallas: `/mantenimientos/proximos`, `/tuc-tucs/{id}/programa-mantenimiento`, `/tuc-tucs/{id}/lecturas-km`; tarjetas de urgencia y ficha.
- Permisos: A/O configuran y registran; P registra servicio/km de unidad vigente y consulta; no configura intervalos.
- T09: 30 días y umbrales 5/3/1/0, km 200/0, recordatorio semanal a O/P, pausa inactivo/sin piloto, reinicio no rechazado y recálculo al rechazar; urgencia separa días y km. Depende M08/M10/M22; fase 3, push fase 6; maintenance.

## M10 Días trabajados

- R10: conteo desde mantenimiento, mensual y anual por vehículo; servicio único diario y corrección auditada.
- Reglas: BR-18/31; entidades dia_servicio e historiales de asignación/estado/activación; DiaServicioService y recuperación de procesos.
- API/pantallas: `/tuc-tucs/{id}/dias-trabajados?anio=`, `PATCH /dias-servicio/{id}`; contadores y detalle de causas.
- Permisos: A corrige con motivo; O consulta su ámbito; P consulta su unidad. O no obtiene permiso de ajuste manual por configurar mantenimiento.
- T10: 17 + 20 varado sigue 17, domingo servicio cuenta, motivo excluyente no cuenta, histórico usa vigencias, dos ejecuciones no duplican, mantenimiento no reinicia anual. Depende M02/03/04/08; fase 3; maintenance/database/qa.

## M11 Historial de repuestos

- R11: fechas de reemplazo, intervalos, precios, variación y frecuencia por vehículo, vínculo a cotizaciones.
- Reglas: BR-19/24; ingreso_taller_detalle, repuesto, proveedor e ingreso_taller; HistorialRepuestoQueryService.
- API/pantallas: `/tuc-tucs/{id}/historial-repuesto/{repuestoId}`, `/repuestos/{id}/frecuencia`; línea de tiempo y enlace comparador.
- Permisos: A/O consultan historial autorizado; P únicamente contexto permitido de unidad vigente, sin comparador global. Alias histórico por línea exige vehículo explícito, véase API.
- T11: dos vehículos sucesivos no se mezclan, porcentaje con base cero no calculable, orden/desempate estable, intervalos correctos. Depende M08; fase 3; maintenance/frontend.

## M12 Créditos por facturas del piloto

- R12: reconocer monto tras revisión y decidir uso parcial entre cuotas, deuda, anticipo, reembolso o mantener.
- Reglas: BR-20/21; entidades credito_piloto, compensacion, reembolso y vínculos a pago/deuda; CreditoService y DecisionCreditoService.
- API/pantallas: `/creditos-piloto`, `/creditos-piloto/{id}/decidir`; Bandeja de revisión y Saldo a favor.
- Permisos: A/O reconocen y deciden; P consulta su saldo y adjunta evidencia, nunca se autoabona.
- T12: aprobar no cambia cuotas, compensación parcial crea método correcto, reembolso parcial, concurrencia no agota dos veces, monto rechazado no crea disponible. Depende M06/08; fase 4; finance/maintenance/qa. D-P02 condiciona límites y corrección.

## M13 Deudas y liquidaciones

- R13: daños/otras deudas, vista previa y cierre histórico de baja, abonos posteriores sin doble cobro.
- Reglas: BR-05/22; deuda_piloto, liquidacion_piloto, liquidacion_abono y aplicaciones de obligación/crédito; LiquidacionService y DeudaService.
- API/pantallas: `/deudas-piloto`, `/pilotos/{id}/liquidacion`, `/pilotos/{id}/baja`, `/liquidaciones/{id}/abonos`; cuentas y liquidación.
- Permisos: A da baja y confirma liquidación; O decide crédito y consulta cuentas de su ámbito, sin adquirir permiso de baja; P consulta deuda propia. Nuevos permisos sobre abonos requieren contrato explícito.
- T13: responsables históricos, crédito excedente no produce negativo, sin compensación implícita, obligación liquidada no cobrable simultáneamente por dos rutas, abono y reversión trazables. Depende M04/06/12; fase 4; finance/security/qa. D-P03 bloquea detalles de liquidación.

## M14 Gastos secundarios

- R14: multas, repuestos fuera de taller y otros cargos con fecha y contexto obligatorio.
- Reglas: BR-23; gasto, categoria_gasto, archivo; GastoService.
- API/pantallas: `/gastos`, `/gastos/{id}`; listado/formulario y comprobantes.
- Permisos: A registra/corrige; O consulta sus recursos; P sin acceso administrativo.
- T14: fecha requerida, montos válidos, atribución histórica, gasto vinculado no duplica taller, DELETE no elimina un movimiento confirmado. Depende M02/M21; fase 5; backend/finance.

## M15 Cotizaciones

- R15: proveedores/repuestos, precios por fecha/vigencia y comparador con última cotización por proveedor.
- Reglas: BR-24; proveedor, repuesto, cotizacion; CotizacionService y ComparadorQueryService.
- API/pantallas: `/cotizaciones`, `/proveedores`, `/repuestos/{id}/comparar-precios`; cotizaciones y comparador.
- Permisos: A administra; O consulta; P solo recibe catálogos mínimos necesarios para taller, sin acceso global a precios comerciales.
- T15: vigente/vencida, último registro por proveedor y desempate, orden precio, filtros y autorización. Depende catálogos M08; fase 5; backend/frontend.

## M16 Impuestos anuales

- R16: cuatro tipos, año, vencimiento/pago y comprobantes, separando entidad línea/vehículo.
- Reglas: BR-25; tipo_impuesto, impuesto_anual, archivo; ImpuestoService.
- API/pantallas: `/impuestos`, `/impuestos/{id}/pagar`; filtros año/tipo/línea/vehículo y estado.
- Permisos: A crea/paga; O consulta sus recursos; P sin administración ni consulta fiscal global.
- T16: tres tipos únicos por línea/año, circulación por vehículo/año, contexto excluyente, reintento de pago no duplica, no tasas legales asumidas. Depende M02/M21; fase 5; finance/database.

## M17 Tarjetas de operaciones

- R17: trámites San Benito/Flores al reasignar, actualización documental, historial y vencimiento anual sin cargo propio.
- Reglas: BR-26; tarjeta_operaciones, linea_tuc_tuc y archivo; TarjetaOperacionesService.
- API/pantallas: `/tarjetas-operaciones`, `/{id}/actualizar`; pendientes/renovación y ficha de línea.
- Permisos: A actualiza; O consulta; P no administra documentos municipales.
- T17: dos trámites por cambio, reintento no duplica, años/reasignaciones distinguidos, vencimiento 31 diciembre, ningún egreso independiente; umbrales configurables. Depende M02/M16/M21; fase 5, creación ligada a reasignación fase 1 según contrato futuro; backend/finance. D-P07 pendiente avisos.

## M18 Renta de permisos

- R18: arrendar permiso, mensualidad/cobro, recordatorios y suspensión de cuotas.
- Reglas: BR-27; renta_permiso, renta_cobro; RentaService y CobroRentaService.
- API/pantallas: `/rentas`, `/{id}/cobros`, `/rentas-cobros/{id}/pagar`; rentas e historial.
- Permisos: A administra/paga; O consulta ámbito; P sin administración.
- T18: cobro único por renta/mes, recordatorios −1/+4 y cancelación al pagar, día 31 ajustado al último de febrero, sin cuota rentada, historial no se borra. Depende M02/M06/M22; fase 5; finance/database. D-P05 bloquea prorrateo.

## M19 Estado operativo de flota

- R19: OPERANDO, EN_TALLER, VARADO, SIN_PERMISO, SIN_PILOTO, SIN_VEHICULO, RENTADA, INACTIVO; causas/historial y resolución central.
- Reglas: BR-29 y reglas distintas BR-07/18; linea_estado_historial y proyección de otras entidades; EstadoFlotaService.
- API/pantallas: `/lineas/estado-flota`, `/lineas/{id}/estado`; panel, filtros y badges.
- Permisos: A modifica causas manuales; O activa/inactiva mediante M03 sin poder falsear causas calculadas; cada rol consulta ámbito.
- T19: causas simultáneas, prioridad determinista, taller abierto, causa calculada no editable directamente y cuota no suprimida solo por estado. Depende M02/03/04 y después M08/16/18; fase 1 con integración incremental; backend/maintenance.

## M20 Reportes y auditoría

- R20: indicadores por línea/vehículo/propietario y período; efectivo vs compensación; estimaciones, auditoría y exportaciones reales.
- Reglas: BR-23/30/35; proyecciones de pagos/rentas/taller/gastos/impuestos/días, audit_log; ReporteService, AuditoriaQueryService y ExportService.
- API/pantallas: `/reportes/linea/{id}`, `/reportes/tuc-tuc/{id}`, `/reportes/flota`, `/reportes/exportar`, `/auditoria`, `/dashboard/resumen`; Dashboard, Reportes y Auditoría.
- Permisos: A global, O consulta reportes propios y auditoría saneada de su ámbito; P sin reportes globales/auditoría. Datos sensibles excluidos incluso en exportaciones.
- T20: no doble egreso taller/impuesto, no ingreso efectivo por compensación, asignación histórica, estimación etiquetada, PDF/XLSX con datos reales y autorización. Depende módulos financieros/operativos; fase 7, auditoría técnica F0 transversal; finance/backend/qa.

## M21 Comprobantes y archivos

- R21: fotos/PDF privados con compresión, límites, visor y carga diferida segura. Por decisión explícita D-016, el proveedor objetivo es bucket privado AWS S3; adaptador de volumen local solo para desarrollo. La integración comienza con taller en Fase 3 y se amplía en Fases 5/6, sin aprovisionar AWS en Fase 0.
- Reglas: BR-28/34 y D-016; archivo y referencia a padre autorizado, metadatos y objectKey en base sin URL pública persistente; ArchivoService/StorageService único y cola de archivos. Acceso mediante backend o firma breve solo después de autorizar padre; TTL y permisos por concretar, sin secretos AWS en frontend.
- API/pantallas: `POST /archivos`, `GET/DELETE /archivos/{id}`; uploader/visor en taller/impuestos/gastos/rentas/tarjetas.
- Permisos: hereda lectura/escritura del padre; P solo sus ingresos/unidad permitidos; ni un UUID conocido ni una URL conceden acceso.
- T21: cinco archivos máximo en concurrencia, 5 MB, MIME/extensión/contenido, traversal, padre ajeno, deduplicación de foto/objeto y lectura privada. Al habilitar S3, verificar bucket privado, objectKey no accesible públicamente, autorización previa y expiración de firma según TTL configurado si se usa; ninguna credencial en frontend. Depende M01 y entidades padre; base con taller fase 3, ampliaciones fase 5/6; backend/pwa/security.

## M22 Notificaciones

- R22: bandeja interna, leídas, contador, enlace contextual, Web Push VAPID por dispositivo y revocación.
- Reglas: BR-16/26/27/32; notificacion, push_subscription y futura cola técnica; NotificacionService y PushService.
- API/pantallas: `/notificaciones`, `/{id}/leer`, `/notificaciones/leer-todas`, `/push/suscribir`; campana/bandeja/perfil.
- Permisos: cada usuario solo sus notificaciones/suscripciones; eventos se derivan de ámbito autorizado. Baja revoca.
- T22: umbral/período no repetido, push rechazado mantiene bandeja, enlace reautoriza, dispositivos revocados, error push no revierte operación financiera. Depende M01 y eventos negocio; fase 6; pwa/security.

## M23 Sincronización offline

- R23: PWA instalable, app shell, caché privada por usuario, outbox comandos, cola fotos, push/pull y conflictos.
- Reglas: BR-33/34; IndexedDB por alcance, idempotency_record técnico, sync_operacion y metadatos de cambios futuros; SyncService, ConflictService y servicios ordinarios.
- API/pantallas: `/sync/push`, `/sync/pull?cursor=`; indicador, badges y Centro de sincronización.
- Permisos: solo comandos que el actor puede ejecutar online; revalidación al sincronizar; pagos solo A/O; sin aprobaciones definitivas offline ni login inicial desconectado.
- T23: reparación persiste recarga offline, vuelve EN_REVISION una sola vez, foto fallida no duplica padre, mismo id/otro payload 409, conflicto conserva ambas versiones, revocación bloquea replay, pull no pierde commits tardíos, aislamiento y limpieza logout. Depende M01/M06/M08/M09/M21; contratos F0, base offline desde primeras fases, integración completa fase 6; pwa/database/security/qa. D-P06 condiciona duración.

## Requisitos transversales y puertas de fase

- **NF01 Seguridad:** denegación por defecto F0; RBAC más propiedad F1; validaciones backend en todos los caminos, exportaciones y sync. Pruebas negativas por rol y recurso ajeno.
- **NF02 Consistencia:** transacciones, idempotencia, restricciones PostgreSQL real, concurrencia, historial y auditoría; no H2 para acreditar integridad crítica.
- **NF03 Experiencia:** español, es-GT, GTQ, DD/MM/YYYY visible e ISO API; CSS personalizado, teclado/foco, texto además de color, controles 44 px, sin overflow desde 320 px. Verificar 360×800, 390×844, 768×1024, 1024×768, 1366×768, 1440×900 y 1920×1080 frente a capturas.
- **NF04 Operación:** Java 21/Spring Boot 4.2.0/PostgreSQL 16/Flyway y React/TS/Vite, builds reproducibles, secretos externos, Docker con persistencia, backups/restore verificables y CI; no despliegue/push sin autorización.
- **NF05 Evidencia:** una funcionalidad terminada exige modelo+migración+backend+validación+seguridad+frontend integrado+pruebas+documentación+compilación. Los planes de prueba T01–T23 no son resultados; su ejecución se registra por fase en estado.

Fase 0 produce arquitectura, estas reglas/contratos/trazabilidad, modelo documentado y migración técnica inicial, base backend y visual frontend, infraestructura y comprobaciones disponibles. No anticipa autenticación, CRUD ni finanzas de Fase 1+. Las dependencias de cada módulo se habilitan por fases conforme a PLANS.md y [ARCHITECTURE.md](ARCHITECTURE.md).
