# Reglas de negocio de TucTuc Manager

Definición documental de Fase 0, 2026-12-01. Estas reglas proceden de `referencias/reque.txt`, el análisis DOCX y el prompt maestro, conciliados con AGENTS.md. No acreditan implementación. Las decisiones pendientes y discrepancias están en [DECISIONS.md](DECISIONS.md).

La decisión explícita del usuario D-015 establece Spring Boot 4.2.0 en lugar de la versión 3 indicada en las fuentes. Este cambio técnico conserva Java 21, PostgreSQL 16 y todas las reglas de negocio siguientes; no modifica importes, permisos, contratos ni fases.

## Identidad y autorización

- **BR-01 Línea central.** Cuotas, rentas e historial financiero pertenecen a la línea. Vehículo, piloto y permiso son identidades distintas. Reasignar vehículo conserva piloto e historial de línea; el historial físico permanece en su vehículo.
- **BR-02 Vigencias.** Solo hay una asignación vigente por línea/piloto y una por línea/vehículo; no se admiten períodos históricos incompatibles. Cada proceso histórico consulta las asignaciones y estados de su fecha. Las cuotas conservan piloto responsable histórico.
- **BR-03 Activación.** Inactivar requiere motivo y fecha, conserva vínculos de línea y piloto, detiene nuevas cuotas, días y avisos de mantenimiento. Reactivar continúa el contador; activo sin piloto es condición distinta.
- **BR-04 Permisos efectivos.** ADMIN administra globalmente; PROPIETARIO solo sus recursos; PILOTO solo su línea vigente. El piloto no registra cuotas, exonera ni aprueba facturas. Administración global de personas, catálogos y asignaciones corresponde a ADMIN. Backend aplica reglas también a archivos, reportes, exportaciones y sync.
- **BR-05 Baja.** La baja administrativa cierra asignación, desactiva usuario, revoca sesiones/tokens y push. La API comprueba desactivación sin esperar a que venza JWT. Se conserva historial.

## Cuotas y saldos

- **BR-06 Esquemas.** Monto por día de semana y vigencia; cero no genera cuota. Sábado configurable; domingo normalmente cero, independiente del conteo de servicio. Un nuevo esquema solo afecta cuotas futuras; no altera importes históricos. No se superponen vigencias.
- **BR-07 Generación.** Requiere línea no rentada, piloto asignado y vehículo asignado activo, esquema vigente y monto positivo. Unique línea+fecha; repetición o recuperación histórica no duplica. EN_TALLER, VARADO o SIN_PERMISO por sí solos no impiden generar si las condiciones anteriores se cumplen; la exoneración es explícita.
- **BR-08 Estados.** PENDIENTE sin pago aplicado; PARCIAL con abono inferior a esperado; ENTREGADA cubierta totalmente; EXONERADA no exigible con motivo. Saldo = suma de esperado menos aplicado solo en PENDIENTE/PARCIAL. Nunca saldo negativo.
- **BR-09 Aplicación.** ADMIN o propietario autorizado recibe pago. Se aplica por fecha de cuota más antigua, salvo selección manual autorizada. Nunca se cruza deuda de pilotos diferentes de forma implícita. Se conserva fila por aplicación, fecha original de obligación, fecha real de pago, fecha cubierta, método, receptor y remanente.
- **BR-10 Caso monetario.** Tres cuotas Q110 = Q330. Q250 cubre Q110 + Q110 + Q30; quedan dos ENTREGADA y una PARCIAL, saldo Q80. El servidor recalcula dentro de transacción aunque una simulación previa indicara otra distribución.
- **BR-11 Exoneración.** Individual o rango, siempre con motivo. El motivo declara si exonera y si cuenta día trabajado. No elimina pagos existentes: si hay aplicaciones requiere corrección financiera explícita auditada. No convierte taller automáticamente en exoneración.
- **BR-12 Anticipos.** Excedente de un pago se conserva como anticipo autorizado, separado de crédito por factura. No se confunde con efectivo nuevo al aplicarlo. La política detallada de aplicación futura y reasignación está pendiente D-P01; no se implementa transferencia implícita.
- **BR-13 Atomicidad.** BigDecimal/NUMERIC(12,2), operaciones monetarias transaccionales y auditadas, protección contra concurrencia y duplicados. Métodos EFECTIVO, TRANSFERENCIA y COMPENSACION_TALLER. No hay edición libre o borrado de movimientos confirmados; usar reversión auditada.

## Taller y mantenimiento

- **BR-14 Ingresos.** Cada ingreso independiente conserva línea de contexto y vehículo físico, tipo REPARACION/MANTENIMIENTO, taller, fechas, detalles, pagador, origen y revisión. Cantidad positiva y costos no negativos. Backend recalcula cantidad×precio, suma repuestos, mano de obra y otros gastos. No confía en totales del cliente.
- **BR-15 Revisión.** Registros de PILOTO quedan EN_REVISION. ADMIN o propietario autorizado aprueba importe reconocido o rechaza con motivo e historial. No se acepta una autoaprobación por rol PILOTO. Los límites del importe reconocido y correcciones posteriores requieren D-P02.
- **BR-16 Mantenimiento físico.** Programa por vehículo, DIAS_TRABAJADOS o KILOMETRAJE. Días: intervalo inicial 30, avisos cuando faltan 5/3/1 y al alcanzar, todos configurables. Km: aviso inicial 200 km antes y al alcanzar, recordatorio semanal a piloto y propietario. No avisar mantenimiento improcedente a inactivos o sin piloto.
- **BR-17 Reinicio.** Mantenimiento no rechazado reinicia el contador según fecha real del servicio. Rechazarlo posteriormente recalcula desde último mantenimiento válido. No reinicia conteos mensual/anual. El tratamiento del propio día de servicio y servicios múltiples queda pendiente D-P04.
- **BR-18 Servicio.** Una fila por vehículo+fecha. Cuenta servicio efectivo con activo, línea y piloto, incluso domingo. No cuenta taller, varado, sin permiso, inactivo, sin piloto/vehículo ni motivo que excluya. Diecisiete días trabajados más veinte varado conservan 17; al reanudar continúa hacia 30. ADMIN puede corregir con motivo y auditoría.
- **BR-19 Historial físico.** Repuestos y kilometraje se consultan por vehículo, con fecha, proveedor/taller, precios, variación y frecuencia. Nunca se mezclan vehículos por compartir número de línea. No calcular porcentaje respecto de precio anterior cero. Corregir lecturas históricas requiere política, no borrado silencioso.

## Crédito, deuda y liquidación

- **BR-20 Crédito explícito.** Factura pagada por piloto y evidencia pasan por revisión. Solo el monto reconocido aprobado genera saldo disponible. No cambia automáticamente cuotas. ADMIN/propietario decide parcial o totalmente: mantener, compensar cuotas, compensar otra deuda o reembolsar. Se guardan monto, destino, fecha y decisor.
- **BR-21 Crédito disponible.** Saldo = reconocido − compensado − reembolsado; ninguna decisión excede crédito disponible ni deuda destino. COMPENSACION_TALLER crea pago de cuota vinculado y aplicaciones usando BR-09. Reintentos y decisiones simultáneas no duplican efectos. Crédito no equivale a entrada de efectivo.
- **BR-22 Deudas y baja.** Otras deudas registran concepto, fecha, original y saldo. La liquidación presenta cuotas responsables, otras deudas, créditos y daños agregados por ADMIN; se confirma una foto histórica y admite abonos posteriores. Un crédito excedente conserva saldo a favor, nunca deuda negativa. No se compensa automáticamente al liquidar: la selección explícita prevalece sobre frase contradictoria del DOCX. Cada obligación se cobra por una sola ruta y toda aplicación mantiene trazabilidad a origen.

## Gastos, documentos y rentas

- **BR-23 Egresos únicos.** Gasto secundario exige fecha, categoría, monto y línea/vehículo según naturaleza. Taller se cuenta desde ingreso, impuestos desde impuesto_anual; no volver a sumar gastos vinculados ni créditos/reembolsos como si fueran nuevos costos del mismo taller. Correcciones financieras son trazables.
- **BR-24 Cotizaciones.** Repuesto, proveedor, precio, fecha y vigencia. Comparar la más reciente por proveedor y distinguir vencidas; ordenar por precio comparable y conservar historial. Catálogos globales administrados por ADMIN.
- **BR-25 Impuestos.** PERMISO_BENITO, PERMISO_FLORES y ASOCIACION son anuales por línea; TARJETA_CIRCULACION anual por vehículo. Unique tipo+entidad correspondiente+año, estados PENDIENTE/PAGADO, vencimiento, fecha de pago y comprobantes. Importes configurados por usuarios autorizados; no se inventan tasas legales.
- **BR-26 Tarjetas operaciones.** SAN_BENITO y FLORES; cambiar vehículo crea dos trámites referidos a la nueva asignación, con historial. Vencen 31 diciembre; VIGENTE/PENDIENTE_ACTUALIZACION/VENCIDA. Sin costo separado. Avisos 30/7 días son propuesta pendiente configurable, no regla aprobada rígida.
- **BR-27 Renta.** Permiso de línea puede rentarse sin vehículo, renta VIGENTE/FINALIZADA. Cobro único renta+mes, PENDIENTE/PAGADO. No genera cuotas durante renta vigente. Recordar un día antes y cuatro después si falta pago, detener al pagar. Para día 29/30/31 inexistente se propone último día de mes según maestro; prorrateo sigue pendiente D-P05. No borrar historial financiero.
- **BR-28 Archivos.** Hasta cinco por registro, JPG/PNG/WebP/PDF, máximo 5 MB por archivo. Validar tamaño, extensión, MIME y contenido real; nombres seguros, acceso privado por entidad padre. Comprimir imágenes aproximadamente a 1600 px lado mayor y 70% conservando legibilidad; no convertir PDF en imagen. Cola independiente idempotente.

## Proyecciones, automatización y offline

- **BR-29 Estado de flota.** Conservar causas y resolver estado principal determinista: RENTADA, SIN_VEHICULO, INACTIVO, SIN_PILOTO, EN_TALLER, VARADO, SIN_PERMISO, OPERANDO, en ese orden de presentación inicial. No usarlo como sustituto de condiciones de cuota/día. Historial de cambios manuales con fecha, motivo y usuario.
- **BR-30 Reportes.** Línea/vehículo/propietario y período semanal/mensual/trimestral/anual/rango. Distinguir cuota esperada, aplicada, pendiente, renta, efectivo, transferencia y compensación; gasto taller una sola vez y operaciones sin costo excluidas. Atribuir cada operación a contexto histórico. Ingreso anual estimado se identifica como estimación basada en días y esquemas históricos, separado de lo cobrado. Exportación real PDF/XLSX.
- **BR-31 Procesos.** Idempotentes y configurables en Guatemala, exclusión multiinstancia, recuperación desde último período exitoso, registro de errores/resultados y consultas históricas. No duplicar cuotas, servicio, renta ni avisos. Frecuencia temporal usa Clock de pruebas.
- **BR-32 Notificaciones.** Bandeja interna y push por dispositivo para mantenimiento/km, revisión, decisión de crédito, vencimientos y rentas. Deduplicar por destinatario/evento/entidad/umbral/período según condición; bandeja funciona aunque se rechace push. Revocar suscripciones al dar baja. Un rechazo de push no autoriza restringir funciones de negocio.
- **BR-33 Offline provisional.** Tras sesión válida puede consultarse caché autorizada y encolarse taller/km y pagos de ADMIN/PROPIETARIO. Primer login exige conexión. Aprobaciones y cambios administrativos críticos no se confirman offline. Datos privados aislados por usuario; sin tokens sensibles en IndexedDB/localStorage. Duración offline pendiente D-P06.
- **BR-34 Sincronización.** UUID de operación y entidad, versión base, hash de contenido y resultados por comando. Revalidar sesión, usuario activo, rol, asignación y propiedad antes de ejecutar o devolver replay. Mismo id y contenido no repite; contenido diferente produce conflicto. Archivos suben después de entidad sin volver a crearla. Pull incluye borrados lógicos/revocaciones y cursor sin pérdidas; conflicto financiero no se sobrescribe automáticamente.
- **BR-35 Auditoría.** Actor, entidad/id, acción, fecha, origen y traceId; antes/después saneados cuando proceda. No contraseñas, tokens, secretos ni contenido privado innecesario. Auditoría y operación monetaria se confirman juntas. No modificar historial arbitrariamente.

## Criterio de aplicación

### Decisiones confirmadas para cuotas de Fase 2

El corte de responsabilidad es 00:05 America/Guatemala. Una reasignación o
inactivación posterior no cancela ni traslada la cuota de ese día. ADMIN o
propietario autorizado decide si exonerar o reducir manualmente el monto exigible,
con motivo y auditoría, conservando el original. Q110 original, Q50 exigible y
Q50 pagado deja saldo Q0; los Q60 dispensados no son deuda ni efectivo cobrado.
Una cuota con aplicaciones vigentes requiere reversión completa explícita del
pago antes de ajuste/exoneración. El anticipo queda reservado al mismo piloto y
línea y sólo se aplica mediante decisión expresa, sin compensación automática.
Los detalles vigentes y límites de cronología constan en PHASE2_CONTRACTS.md.

La trazabilidad por módulo, permisos y pruebas figura en [REQUIREMENTS.md](REQUIREMENTS.md). Ninguna regla pendiente se resuelve mediante datos ficticios o decisiones irreversibles. Fase 0 documenta estas reglas; su ejecución corresponde a fases posteriores y requiere pruebas reales.
