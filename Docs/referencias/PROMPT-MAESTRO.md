# PROMPT MAESTRO — TUCTUC MANAGER FULL STACK

## 1. Rol y objetivo

Actúa como un ingeniero de software senior Full Stack, arquitecto de software, especialista en bases de datos PostgreSQL, seguridad informática, diseño UI/UX, aplicaciones PWA y DevOps.

Tu responsabilidad es diseñar, desarrollar, integrar y verificar un sistema completo denominado:

**TucTuc Manager — Sistema de Gestión de Cuotas y Seguimiento de Reparaciones Tuc Tuc.**

El sistema estará destinado a administrar una flota de tuc tucs dedicados al transporte público colectivo en Guatemala.

No quiero únicamente un prototipo visual, código de ejemplo, pantallas estáticas o una demostración con datos quemados. Quiero una aplicación funcional Full Stack, mantenible, segura, escalable, responsive e instalable como PWA.

Los documentos de análisis, requerimientos y diseño que se encuentren en el proyecto serán la fuente principal de información.

Antes de programar:

1. Analiza todos los documentos proporcionados.
2. Inspecciona los archivos y carpetas existentes.
3. Identifica las reglas de negocio.
4. Identifica las entidades y sus relaciones.
5. Diseña la arquitectura general.
6. Establece un plan de implementación por fases.
7. Crea los archivos de documentación técnica.
8. Ejecuta la implementación por módulos.
9. Realiza pruebas después de cada módulo.
10. Corrige los errores antes de continuar.

No te limites a explicar cómo desarrollar el proyecto. Debes crear, editar y organizar los archivos directamente.

Si existe código previamente desarrollado, analízalo antes de modificarlo. No elimines funcionalidades existentes sin una razón técnica justificada.

---

## 2. Contexto del negocio

El sistema administra tuc tucs de transporte colectivo identificados mediante números de línea.

La entidad central del negocio es la línea, no el vehículo físico.

Una línea puede tener:

- Un propietario.
- Un piloto asignado.
- Un tuc tuc físico asignado.
- Un esquema de cuotas.
- Historial de cuotas.
- Historial de asignaciones.
- Historial de estados.
- Gastos.
- Impuestos.
- Tarjetas de operaciones.
- Rentas de permisos.
- Reportes financieros.

Un tuc tuc físico puede reemplazarse por otro sin perder el historial financiero y operativo de la línea.

El mantenimiento, el kilometraje, la tarjeta de circulación y el historial físico de reparaciones pertenecen al tuc tuc correspondiente.

Cuando se cambia el tuc tuc asignado a una línea, el piloto permanece asociado a la línea, salvo que el administrador decida cambiarlo.

No confundir línea, vehículo físico, piloto y permiso de operación.

El sistema utilizará:

- Idioma español.
- Moneda GTQ, representada visualmente con Q.
- Configuración regional es-GT.
- Zona horaria America/Guatemala.
- Formato visual de fechas DD/MM/YYYY.
- Formato ISO 8601 para comunicación con la API.

---

## 3. Stack tecnológico obligatorio

### Backend

Utilizar:

- Java 21.
- Spring Boot 3.
- Maven y Maven Wrapper.
- Spring Web.
- Spring Data JPA.
- Hibernate.
- Spring Security.
- JWT.
- Refresh Tokens revocables.
- BCrypt.
- Jakarta Bean Validation.
- PostgreSQL Driver.
- Flyway.
- Spring Boot Actuator.
- Spring Scheduling.
- Swagger mediante SpringDoc OpenAPI.
- Web Push mediante VAPID.
- JUnit 5.
- Mockito.
- Testcontainers con PostgreSQL.

Utilizar BigDecimal para todos los cálculos monetarios.

No utilizar float ni double para dinero.

Seleccionar versiones estables y compatibles entre sí. No instalar indiscriminadamente versiones latest si generan incompatibilidades.

### Frontend

Utilizar:

- React.
- TypeScript en modo estricto.
- Vite.
- React Router DOM.
- Axios.
- AuthContext.
- React Hook Form.
- Zod.
- Lucide React.
- Recharts.
- SweetAlert2.
- React Toastify.
- CSS plano personalizado.
- Vite Plugin PWA.
- Workbox.
- Dexie.js.
- IndexedDB.
- Vitest.
- React Testing Library.
- Playwright para pruebas E2E.

No utilizar Tailwind CSS, Bootstrap ni plantillas administrativas genéricas.

No utilizar Material UI para imponer un tema predeterminado. Reproducir el diseño mediante componentes propios y CSS personalizado.

Evitar dependencias innecesarias.

### Base de datos

- PostgreSQL 16.
- UUID v7 como identificadores.
- NUMERIC(12,2) para valores monetarios.
- Migraciones versionadas con Flyway.
- Restricciones de integridad.
- Claves primarias y foráneas.
- Índices compuestos.
- Índices únicos parciales.
- Auditoría.
- Control de versiones para sincronización.
- Borrado lógico cuando corresponda.

Java 21 no debe depender de una función inexistente para generar UUID v7. Utilizar una implementación compatible y comprobada tanto en backend como frontend.

### Infraestructura

- Docker.
- Docker Compose.
- Nginx.
- Variables de entorno.
- GitHub Actions.
- HTTPS en producción.
- Almacenamiento persistente de comprobantes.
- Respaldos de PostgreSQL.

---

## 4. Arquitectura del proyecto

Utilizar una arquitectura de monolito modular con separación clara de responsabilidades.

No utilizar microservicios en esta primera implementación.

La estructura general será:

```text
tuctuc-manager/
├── backend/
├── frontend/
├── database/
├── infrastructure/
│   ├── nginx/
│   └── scripts/
├── docs/
├── .github/
│   └── workflows/
├── docker-compose.yml
├── .env.example
├── .gitignore
├── AGENTS.md
└── README.md
```

Crear AGENTS.md con las reglas de desarrollo, convenciones del proyecto, comandos, restricciones arquitectónicas y decisiones técnicas relevantes.

Crear dentro de docs:

```text
docs/
├── REQUIREMENTS.md
├── BUSINESS_RULES.md
├── ARCHITECTURE.md
├── DATABASE.md
├── API.md
├── DESIGN_SYSTEM.md
├── SECURITY.md
├── PWA_OFFLINE.md
├── TESTING.md
├── DEPLOYMENT.md
├── DECISIONS.md
└── IMPLEMENTATION_STATUS.md
```

Estos documentos deben mantenerse actualizados durante la implementación.

---

## 5. Arquitectura del backend

Utilizar una organización Package by Feature.

```text
backend/
├── pom.xml
├── Dockerfile
├── mvnw
├── mvnw.cmd
└── src/
    ├── main/
    │   ├── java/com/tuctuc/
    │   │   ├── TucTucApplication.java
    │   │   ├── auth/
    │   │   ├── usuarios/
    │   │   ├── lineas/
    │   │   ├── tuctucs/
    │   │   ├── personas/
    │   │   ├── cuotas/
    │   │   ├── taller/
    │   │   ├── mantenimiento/
    │   │   ├── cuentas/
    │   │   ├── gastos/
    │   │   ├── cotizaciones/
    │   │   ├── impuestos/
    │   │   ├── tarjetas/
    │   │   ├── rentas/
    │   │   ├── archivos/
    │   │   ├── reportes/
    │   │   ├── notificaciones/
    │   │   ├── auditoria/
    │   │   ├── sync/
    │   │   └── common/
    │   └── resources/
    │       ├── application.yml
    │       ├── application-dev.yml
    │       ├── application-prod.yml
    │       └── db/migration/
    └── test/
```

Cada módulo debe contener, cuando corresponda:

```text
modulo/
├── controller/
├── service/
├── repository/
├── entity/
├── dto/
├── mapper/
├── enums/
├── validation/
└── exception/
```

Responsabilidades:

- Controller: recibir solicitudes HTTP, validar DTO y responder.
- Service: implementar reglas de negocio y transacciones.
- Repository: consultas y persistencia.
- Entity: representación del modelo persistente.
- DTO: contratos de entrada y salida.
- Mapper: transformar entidades y DTO.
- Validation: validaciones específicas.
- Exception: excepciones del dominio.

Aplicar principios SOLID, separación de responsabilidades, inyección de dependencias por constructor y composición.

No colocar lógica financiera en los controladores.

No exponer entidades JPA directamente como respuestas de la API.

No devolver información sensible en los DTO.

Evitar consultas N+1 y relaciones EAGER innecesarias.

Utilizar @Transactional en operaciones que deben ser atómicas.

Utilizar bloqueo optimista mediante version y bloqueos transaccionales cuando sea necesario para proteger operaciones monetarias concurrentes.

---

## 6. Roles y seguridad

Crear los roles:

```text
ADMIN
PROPIETARIO
PILOTO
```

### ADMIN

Puede administrar:

- Usuarios.
- Propietarios.
- Pilotos.
- Líneas.
- Tuc tucs.
- Asignaciones.
- Estados operativos.
- Activaciones.
- Esquemas de cuotas.
- Pagos.
- Exoneraciones.
- Reparaciones.
- Mantenimientos.
- Gastos.
- Cotizaciones.
- Impuestos.
- Tarjetas de operaciones.
- Rentas.
- Créditos.
- Deudas.
- Liquidaciones.
- Reportes.
- Catálogos.
- Auditoría.

### PROPIETARIO

Puede únicamente sobre sus líneas y vehículos autorizados:

- Consultar sus líneas.
- Consultar sus pilotos asignados.
- Registrar pagos de cuotas.
- Exonerar días.
- Configurar el esquema de cuotas conforme a su propiedad.
- Activar o inactivar tuc tucs.
- Configurar mantenimiento.
- Registrar reparaciones y mantenimientos.
- Registrar kilometraje.
- Aprobar o rechazar registros de pilotos.
- Decidir sobre el saldo a favor.
- Consultar impuestos.
- Consultar gastos.
- Consultar cotizaciones.
- Consultar rentas.
- Consultar tarjetas de operaciones.
- Consultar reportes.

Los módulos administrativos globales de personas, asignaciones y catálogos quedan bajo control del administrador.

### PILOTO

Puede únicamente sobre su línea vigente:

- Consultar la línea asignada.
- Consultar el vehículo asignado.
- Consultar su calendario de cuotas.
- Consultar su saldo pendiente.
- Consultar su saldo a favor.
- Consultar sus deudas.
- Consultar el próximo mantenimiento.
- Registrar mantenimiento.
- Registrar reparación.
- Adjuntar facturas.
- Indicar que pagó una factura.
- Registrar kilometraje cuando corresponda.
- Consultar el estado de revisión de sus registros.
- Consultar el estado de sincronización.
- Recibir notificaciones.

No puede registrar cuotas entregadas, aprobar facturas, exonerar días ni administrar otras líneas.

### Requisitos de autenticación

Implementar:

- Login.
- Logout.
- Refresh Token.
- Cambio de contraseña.
- Consulta del usuario autenticado.
- Activación y desactivación de usuarios.
- Revocación de sesiones.
- Protección contra intentos excesivos de autenticación.
- Validación de usuarios activos.
- CORS configurable.
- Gestión segura de secretos.

Utilizar Access Tokens de corta duración y Refresh Tokens rotativos y revocables.

Guardar los Refresh Tokens de forma segura en el servidor, preferentemente mediante hash.

En el navegador, mantener el Access Token en memoria cuando sea posible y utilizar una cookie HttpOnly, Secure y SameSite apropiada para el Refresh Token. Implementar protección CSRF cuando corresponda.

No guardar contraseñas ni Refresh Tokens en localStorage o IndexedDB.

Implementar autorización por rol y propiedad.

No confiar en el lineaId, propietarioId, pilotoId o tucTucId enviados por el cliente sin verificar que el usuario autenticado tenga acceso.

Proteger consultas, detalles, modificaciones, exportaciones, archivos y endpoints de sincronización.

Al dar de baja un piloto:

- Cerrar su asignación.
- Desactivar su usuario.
- Revocar tokens y sesiones.
- Desactivar suscripciones push.
- Impedir nuevas operaciones desde la API.

La desactivación debe verificarse en solicitudes autenticadas, sin depender únicamente del vencimiento del JWT.

Los controles del frontend son complementarios. La seguridad real se implementa en el backend.

---

## 7. Modelo de base de datos

Implementar todas las entidades contempladas en el documento de análisis.

No reducir el sistema a unas pocas tablas genéricas.

### Seguridad y personas

```text
usuario
propietario
piloto
asignacion_piloto
push_subscription
refresh_token
```

### Líneas y flota

```text
linea
tuc_tuc
linea_tuc_tuc
linea_estado_historial
tuc_tuc_activacion_historial
```

### Cuotas

```text
cuota_esquema
cuota_esquema_dia
cuota_diaria
motivo_no_entrega
pago_cuota
pago_cuota_aplicacion
```

### Taller y mantenimiento

```text
taller
repuesto
ingreso_taller
ingreso_taller_detalle
mantenimiento_programa
dia_servicio
lectura_kilometraje
```

### Créditos y deudas

```text
credito_piloto
deuda_piloto
compensacion
liquidacion_piloto
liquidacion_abono
```

### Gastos y cotizaciones

```text
categoria_gasto
gasto
proveedor
cotizacion
```

### Impuestos y permisos

```text
tipo_impuesto
impuesto_anual
tarjeta_operaciones
renta_permiso
renta_cobro
```

### Archivos, notificaciones y sincronización

```text
archivo
notificacion
audit_log
sync_operacion
```

Agregar las tablas técnicas adicionales estrictamente necesarias para sesiones, ejecución de procesos programados, reembolsos, aplicación de créditos en liquidaciones, idempotencia y trazabilidad.

Documentar cualquier ampliación del modelo original.

### Convenciones

Las entidades de negocio deberán incluir según corresponda:

```text
id UUID PRIMARY KEY
created_at TIMESTAMPTZ
updated_at TIMESTAMPTZ
deleted_at TIMESTAMPTZ NULL
version BIGINT
```

Las tablas de auditoría y operaciones inmutables deben utilizar una estrategia apropiada para su naturaleza y no permitir modificación arbitraria de su historial.

### Restricciones fundamentales

- Número de línea único.
- Placa única.
- Username y correo electrónico únicos.
- Un piloto solo puede tener una asignación vigente.
- Una línea solo puede tener un piloto vigente.
- Un tuc tuc solo puede tener una asignación vigente a una línea.
- Una línea solo puede tener un tuc tuc vigente.
- Una cuota diaria única por línea y fecha.
- Un día de servicio único por tuc tuc y fecha.
- Un cobro mensual único por renta y período.
- Un impuesto anual único por tipo, entidad correspondiente y año.
- Un client_op_id no puede ejecutar dos veces una misma operación.
- Los montos no pueden ser negativos.
- Las cantidades de repuestos deben ser mayores que cero.
- Evitar esquemas de cuota vigentes que se superpongan.
- Evitar períodos de asignación históricos incompatibles.

Crear índices parciales para asignaciones vigentes.

Crear restricciones CHECK, claves foráneas e índices para consultas por línea, vehículo, piloto, estado y fecha.

No utilizar Hibernate ddl-auto=update en producción.

Utilizar:

```yaml
spring:
  jpa:
    hibernate:
      ddl-auto: validate
  flyway:
    enabled: true
```

Crear migraciones Flyway ordenadas, reproducibles y no destructivas.

Generar un diagrama ER actualizado en docs/DATABASE.md mediante Mermaid u otro formato textual mantenible.

---

## 8. Módulos y reglas de negocio

### Módulo 1. Autenticación y usuarios

Implementar autenticación real con JWT y refresh tokens.

Crear interfaces y endpoints de administración de usuarios.

No permitir registro público de administradores, propietarios o pilotos.

El administrador crea las cuentas según corresponda.

### Módulo 2. Líneas y flota

Registrar líneas con:

- Número de línea.
- Propietario.
- Estado.
- Observación.
- Piloto asignado.
- Tuc tuc asignado.

Registrar tuc tucs con:

- Placa.
- Marca.
- Modelo.
- Año.
- Color.
- Propietario.
- Estado activo o inactivo.

Mantener separadas las entidades línea y tuc_tuc.

Al reasignar un tuc tuc:

1. Cerrar la asignación anterior.
2. Crear la nueva asignación.
3. Mantener el piloto vinculado a la línea.
4. Mantener las cuotas históricas.
5. Mantener el historial financiero de la línea.
6. No trasladar el historial físico de mantenimiento al vehículo nuevo.
7. Crear dos trámites pendientes de tarjeta de operaciones.
8. Notificar al administrador y propietario.

Toda la operación debe ser transaccional.

### Módulo 3. Activación e inactivación

Permitir activar o inactivar un tuc tuc indicando motivo y fecha.

Un tuc tuc inactivo:

- Conserva su número de línea.
- Conserva su piloto.
- No genera nuevas cuotas.
- No acumula días trabajados.
- No recibe avisos de mantenimiento.

Al reactivarlo, el conteo de mantenimiento continúa desde su valor anterior.

No reiniciar el conteo por reactivación.

Diferenciar un tuc tuc inactivo de un tuc tuc activo sin piloto.

### Módulo 4. Pilotos y asignaciones

Registrar:

- Nombre completo.
- Teléfono.
- Licencia.
- Fecha de ingreso.
- Usuario.
- Estado.
- Historial de líneas asignadas.

Un piloto solo puede estar asignado a una línea vigente.

Implementar alta, asignación, reasignación, historial y baja.

Conservar el historial de pilotos anteriores.

Las cuotas generadas deben conservar el piloto responsable de ese día.

### Módulo 5. Esquemas de cuota

Permitir definir un monto independiente para cada día de la semana.

Ejemplo A:

```text
Lunes: Q110
Martes: Q110
Miércoles: Q110
Jueves: Q110
Viernes: Q110
Sábado: Q0
Domingo: Q0
```

Ejemplo B:

```text
Lunes: Q100
Martes: Q100
Miércoles: Q100
Jueves: Q100
Viernes: Q100
Sábado: Q50
Domingo: Q0
```

Cada esquema tendrá vigencia desde y hasta.

Los cambios de esquema solo afectarán las cuotas futuras.

No modificar cuotas históricas automáticamente.

Los días con monto cero no generan cuota.

El sábado es configurable por línea.

El domingo normalmente no genera cuota, pero puede contar como día trabajado.

### Módulo 6. Cuotas diarias

Generar automáticamente una cuota diaria para cada línea elegible.

Condiciones:

- Tener piloto asignado.
- Tener tuc tuc asignado y activo.
- Tener esquema vigente con monto mayor a cero.
- No estar rentada.

Una línea cuyo vehículo esté en taller, varado o sin permiso puede generar cuota si cumple las condiciones anteriores. Posteriormente deberá poder exonerarse con el motivo correspondiente.

Estados:

```text
PENDIENTE
PARCIAL
ENTREGADA
EXONERADA
```

Reglas:

- PENDIENTE: no existe pago aplicado.
- PARCIAL: existe un abono menor al esperado.
- ENTREGADA: cuota cubierta completamente.
- EXONERADA: cuota no exigible por motivo registrado.

Fórmula:

```text
Saldo pendiente =
SUM(monto_esperado - monto_pagado)
```

Incluir únicamente cuotas PENDIENTE y PARCIAL.

Implementar pagos por antigüedad.

Ejemplo obligatorio:

```text
Lunes:     Q110 pendientes
Martes:    Q110 pendientes
Miércoles: Q110 pendientes

Deuda total: Q330
Pago recibido: Q250

Aplicación:

Lunes: Q110 — ENTREGADA
Martes: Q110 — ENTREGADA
Miércoles: Q30 — PARCIAL

Saldo restante: Q80
```

Registrar una fila independiente por cada aplicación del pago.

Permitir seleccionar manualmente las cuotas a cubrir cuando el administrador o propietario lo indique.

Conservar:

- Fecha original de cuota.
- Fecha real del pago.
- Fecha en que se cubrió.
- Usuario que recibió el pago.
- Método de pago.
- Monto aplicado.
- Monto adelantado.
- Observaciones.

Métodos:

```text
EFECTIVO
TRANSFERENCIA
COMPENSACION_TALLER
```

Si existe un excedente, conservarlo como saldo de pago adelantado y aplicarlo a futuras cuotas según la regla de negocio correspondiente.

No confundir un pago adelantado autorizado con un crédito por factura todavía no compensado.

No aplicar automáticamente los pagos de un piloto a deudas históricas de otro piloto. Mantener la responsabilidad histórica individual y documentar cualquier transferencia autorizada.

Implementar exoneraciones por día y por rango de fechas.

Toda exoneración debe incluir un motivo.

Cada motivo tendrá:

```text
nombre
exonera
cuenta_dia_trabajado
```

No eliminar pagos previamente registrados al exonerar una cuota. Si existe un pago aplicado, requerir una corrección financiera explícita, transaccional y auditada.

No permitir saldos negativos ni duplicación de pagos.

### Módulo 7. Calendario de cuotas

Crear:

- Calendario mensual por línea.
- Calendario general de flota.
- Resumen de pagos.
- Detalle por día.
- Historial de abonos.
- Filtros por mes, año y línea.

Los días deben visualizar:

- Entregada: verde.
- Parcial: amarillo.
- Pendiente: rojo.
- Exonerada: gris.
- Sin cuota o futuro: neutro.

Mostrar íconos o letras además del color.

Si un día se pagó posteriormente, debe visualizarse como entregado e indicar cuándo se cubrió.

El piloto podrá consultar su calendario, pero no modificarlo.

### Módulo 8. Reparaciones

Registrar cada ingreso al taller como una entidad independiente.

Campos:

- Línea.
- Tuc tuc físico.
- Tipo de ingreso.
- Taller.
- Fecha de ingreso.
- Fecha de salida.
- Descripción.
- Repuestos.
- Mano de obra.
- Otros gastos.
- Total de repuestos.
- Total general.
- Pagador.
- Monto pagado por piloto.
- Facturas.
- Usuario que registra.
- Estado de aprobación.
- Origen WEB u OFFLINE.

Cada detalle de repuesto tendrá:

- Repuesto de catálogo o nombre libre.
- Cantidad.
- Precio unitario.
- Subtotal.
- Proveedor opcional.

Cálculos:

```text
Subtotal = cantidad × precio unitario

Total repuestos = suma de subtotales

Total general =
total repuestos + mano de obra + otros gastos
```

El frontend muestra cálculos en tiempo real.

El backend recalcula todos los valores antes de persistirlos.

Estados:

```text
EN_REVISION
APROBADO
RECHAZADO
```

Los registros creados por pilotos quedan EN_REVISION.

Implementar aprobación, rechazo con motivo e historial.

Un ingreso abierto sin fecha de salida debe influir en el estado operativo EN_TALLER conforme a las reglas del sistema.

### Módulo 9. Mantenimiento

Separar las reparaciones del mantenimiento mediante el tipo de ingreso:

```text
REPARACION
MANTENIMIENTO
```

El mantenimiento pertenece al tuc tuc físico.

Modos:

```text
DIAS_TRABAJADOS
KILOMETRAJE
```

Por días trabajados:

- Intervalo predeterminado: 30 días.
- Avisos cuando falten 5, 3 y 1 días.
- Aviso al alcanzar el intervalo.
- Intervalos y avisos configurables.

Por kilometraje:

- Kilometraje actual.
- Kilometraje del último mantenimiento.
- Próximo cambio de aceite.
- Intervalo de mantenimiento.
- Aviso predeterminado a 200 km.
- Aviso al alcanzar el próximo cambio.
- Recordatorio semanal de lectura.

Enviar avisos al piloto y propietario.

No enviar avisos de mantenimiento a vehículos inactivos o sin piloto cuando no corresponda.

Al registrar un mantenimiento no rechazado, reiniciar el conteo según la fecha real del servicio.

Si posteriormente se rechaza, recalcular el conteo desde el último mantenimiento válido.

No reiniciar los contadores mensuales o anuales por un mantenimiento.

### Módulo 10. Días trabajados

Implementar tres contadores independientes:

1. Días trabajados desde el último mantenimiento.
2. Días trabajados durante el mes.
3. Días trabajados durante el año.

Registrar un dia_servicio por cada tuc tuc y fecha.

Un día cuenta cuando:

- El tuc tuc está activo.
- Tiene línea asignada.
- Tiene piloto asignado.
- Se encuentra prestando servicio.
- No existe motivo que impida contabilizarlo.

No contar días:

- En taller.
- Varado.
- Sin permiso.
- Inactivo.
- Sin piloto.
- Sin vehículo asignado a la línea.
- Exonerados con un motivo configurado para no contar.
- Sin prestación efectiva del servicio conforme a su estado.

El domingo cuenta si trabajó.

Ejemplo obligatorio:

```text
Días trabajados acumulados: 17
Días varado: 20
Conteo después de estar varado: 17

Al volver a operar:
Continúa desde 17 hasta alcanzar 30.
```

El administrador puede corregir manualmente un día indicando motivo.

Registrar auditoría de toda corrección.

Los procesos históricos deben consultar los estados y asignaciones vigentes en la fecha correspondiente, no únicamente el estado actual.

### Módulo 11. Historial de repuestos

Consultar el historial de un repuesto específico por tuc tuc.

Mostrar:

- Fecha de reemplazo.
- Repuesto.
- Taller.
- Proveedor.
- Precio anterior.
- Precio actual.
- Variación monetaria.
- Variación porcentual cuando sea calculable.
- Días transcurridos entre reemplazos.
- Frecuencia promedio de cambio.

Crear una línea de tiempo visual.

Permitir navegar al comparador de cotizaciones.

No mezclar historial de dos vehículos físicos aunque hayan utilizado la misma línea.

### Módulo 12. Créditos por facturas pagadas por el piloto

Cuando el piloto pague una factura:

1. Registrar el ingreso al taller.
2. Indicar que el piloto pagó.
3. Registrar el monto.
4. Adjuntar factura.
5. Dejar el registro EN_REVISION.
6. Notificar al propietario.
7. Permitir aprobar o rechazar.
8. Crear el saldo a favor únicamente cuando se apruebe el importe reconocido.

El propietario puede ajustar el monto reconocido dentro de los límites válidos.

Opciones del crédito:

- Abonar a cuotas pendientes.
- Registrar pago adelantado de cuotas.
- Abonar a otra deuda.
- Reembolsar en efectivo.
- Mantener saldo disponible.

El sistema nunca deberá convertir automáticamente un crédito aprobado en una cuota pagada.

La decisión corresponde al propietario o administrador.

Fórmula:

```text
Saldo a favor =
monto reconocido
- monto compensado
- monto reembolsado
```

Estados:

```text
PENDIENTE_REVISION
VIGENTE
AGOTADO
RECHAZADO
```

Permitir decisiones parciales.

Proteger la operación contra concurrencia y doble compensación.

Si se abona a cuotas, crear un pago_cuota con método COMPENSACION_TALLER.

Registrar cada decisión, fecha, monto, destino y usuario responsable.

### Módulo 13. Deudas y liquidaciones

Registrar deudas adicionales del piloto:

- Daños.
- Otros conceptos.
- Fecha.
- Monto original.
- Saldo.
- Estado.
- Descripción.

Al dar de baja un piloto:

1. Calcular cuotas pendientes que le corresponden.
2. Calcular deudas adicionales.
3. Permitir registrar daños.
4. Calcular créditos disponibles.
5. Generar vista previa de liquidación.
6. Confirmar el cierre.
7. Cerrar asignación.
8. Desactivar usuario.
9. Revocar acceso.
10. Crear liquidación histórica.

Permitir abonos posteriores.

Evitar que una obligación incluida en una liquidación se cobre dos veces por rutas diferentes.

Si el crédito supera la deuda, no crear deuda negativa. Conservar el remanente como saldo a favor pendiente de resolución.

La liquidación debe registrar los importes históricos al momento de la baja.

### Módulo 14. Gastos secundarios

Registrar:

- Multas.
- Compra de repuestos fuera del taller.
- Llantas.
- Cargos adicionales.
- Otros gastos.

Cada gasto debe tener:

- Fecha obligatoria.
- Categoría.
- Línea o vehículo según corresponda.
- Descripción.
- Monto.
- Comprobante opcional.
- Usuario responsable.

Evitar duplicar gastos previamente incluidos en un ingreso al taller.

### Módulo 15. Cotizaciones

Administrar proveedores y repuestos.

Registrar:

- Repuesto.
- Proveedor.
- Precio.
- Fecha.
- Vigencia.
- Observación.

Crear un comparador de cotizaciones.

Mostrar:

- Precio más bajo.
- Precio más alto.
- Diferencia.
- Proveedor.
- Fecha de cotización.
- Estado de vigencia.

Ordenar por precio y utilizar la cotización más reciente de cada proveedor. Distinguir cotizaciones vencidas.

### Módulo 16. Impuestos anuales

Crear cuatro tipos de impuestos:

```text
PERMISO_BENITO
PERMISO_FLORES
ASOCIACION
TARJETA_CIRCULACION
```

Los primeros tres pertenecen a la línea.

La tarjeta de circulación pertenece al tuc tuc físico.

Registrar:

- Tipo.
- Línea o tuc tuc.
- Año.
- Monto.
- Fecha de vencimiento.
- Estado.
- Fecha de pago.
- Comprobantes.

Estados:

```text
PENDIENTE
PAGADO
```

Mostrar indicadores visuales de vencimiento cuando corresponda.

Permitir consultar el historial por año.

No asumir montos legales o tasas reales. Los montos serán registrados o configurados por los usuarios autorizados.

### Módulo 17. Tarjetas de operaciones

Gestionar las tarjetas correspondientes a:

```text
SAN_BENITO
FLORES
```

Estados:

```text
VIGENTE
PENDIENTE_ACTUALIZACION
VENCIDA
```

Cada vez que una línea cambia de tuc tuc, crear dos trámites pendientes con referencia al nuevo vehículo.

Mantener historial de trámites anteriores.

La tarjeta vence el 31 de diciembre de cada año.

Configurar avisos predeterminados de 30 y 7 días antes del vencimiento. Estos valores todavía están sujetos a confirmación del negocio, por lo que no deben quedar codificados de forma rígida.

No registrar un costo independiente para la tarjeta de operaciones.

Su costo ya está incluido en el pago de servicios.

Permitir adjuntar fotografías del documento actualizado.

### Módulo 18. Renta de permisos

Permitir rentar el permiso de una línea sin necesariamente rentar el vehículo físico.

Registrar:

- Línea.
- Arrendatario.
- Teléfono.
- Fecha de inicio.
- Fecha de finalización.
- Monto mensual.
- Día de pago.
- Estado.
- Observaciones.

Estados de renta:

```text
VIGENTE
FINALIZADA
```

Estados de cobros:

```text
PENDIENTE
PAGADO
```

Generar un cobro mensual por cada renta vigente.

Enviar avisos:

- Un día antes del vencimiento.
- Cuatro días después del vencimiento si no se ha registrado el pago.

Al registrar el pago, detener los avisos de ese período.

Las líneas rentadas no generan cuotas diarias.

Resolver explícitamente los días de pago 29, 30 y 31 en meses más cortos. Como política técnica inicial, utilizar el último día del mes y documentarla.

### Módulo 19. Estado operativo de flota

Implementar los estados:

```text
OPERANDO
EN_TALLER
VARADO
SIN_PERMISO
SIN_PILOTO
SIN_VEHICULO
RENTADA
INACTIVO
```

Diferenciar estados calculados de estados asignados manualmente.

- EN_TALLER: ingreso al taller abierto.
- VARADO: avería sin ingreso abierto.
- SIN_PERMISO: documentos vencidos o condición manual autorizada.
- SIN_PILOTO: no existe asignación vigente.
- SIN_VEHICULO: no existe vehículo vigente.
- RENTADA: renta vigente.
- INACTIVO: vehículo desactivado.
- OPERANDO: condiciones normales de servicio.

Centralizar la resolución de estados en un servicio del dominio.

Si coinciden varias condiciones, definir una prioridad determinista, conservar las causas subyacentes y documentar la política.

Registrar historial con fecha, motivo y usuario.

### Módulo 20. Reportes y auditoría

Crear reportes por:

- Línea.
- Tuc tuc físico.
- Propietario.
- Período semanal.
- Período mensual.
- Período trimestral.
- Período anual.
- Rango personalizado.

Indicadores:

- Cuotas esperadas.
- Cuotas cobradas.
- Cuotas pendientes.
- Rentas cobradas.
- Gastos en repuestos.
- Mano de obra.
- Gastos de mantenimiento.
- Gastos de reparación.
- Multas.
- Impuestos.
- Otros gastos.
- Resultado neto.
- Cantidad de ingresos al taller.
- Repuesto más costoso.
- Repuesto más frecuente.
- Días trabajados.
- Ingresos anuales estimados.
- Ingresos realmente cobrados.

Evitar duplicar egresos de taller y gastos vinculados.

Contabilizar los impuestos desde impuesto_anual.

La tarjeta de operaciones no debe aparecer como egreso separado.

Cuando se compensa una factura contra cuotas, mostrar el gasto de taller y el pago de cuota correspondiente.

Distinguir claramente:

- Ingresos por cuotas.
- Ingresos por rentas.
- Ingresos mediante compensación.
- Entradas efectivas de dinero.
- Resultado financiero.

No confundir una compensación con una entrada de efectivo.

Registrar la atribución histórica de gastos y documentos al vehículo y línea que correspondían en la fecha de la operación.

Calcular ingresos anuales estimados según los días trabajados y las cuotas históricas correspondientes, indicando que se trata de una estimación.

Exportar:

- PDF.
- Excel XLSX.

Implementar exportaciones reales, no botones decorativos.

Utilizar una librería Java compatible para PDF y Apache POI para Excel o equivalentes justificados.

### Módulo 21. Comprobantes y archivos

Permitir subir:

- JPG.
- PNG.
- WebP.
- PDF.

Restricciones:

- Máximo 5 archivos por registro.
- Máximo 5 MB por archivo.
- Validar extensión, MIME y contenido real.
- Validar tamaño en backend y frontend.
- Generar nombres internos seguros.
- Impedir acceso a archivos de otras líneas.

Comprimir imágenes en el frontend:

- Lado mayor aproximado de 1600 px.
- Calidad aproximada del 70%.
- Conservar legibilidad de la factura.
- No comprimir PDF como imagen.

Permitir tomar fotografías desde dispositivos móviles.

Crear visor de fotografías y documentos.

Implementar una abstracción StorageService.

Crear inicialmente almacenamiento local persistente mediante volumen Docker y permitir futuras implementaciones compatibles con S3.

No exponer públicamente archivos privados mediante URLs predecibles.

### Módulo 22. Notificaciones

Implementar:

- Bandeja interna.
- Notificaciones leídas y no leídas.
- Contador.
- Navegación hacia el registro relacionado.
- Web Push mediante VAPID.
- Suscripciones por dispositivo.
- Revocación de suscripciones.

Eventos:

- Mantenimiento próximo.
- Mantenimiento vencido.
- Recordatorio de kilometraje.
- Registro del piloto pendiente de revisión.
- Factura aprobada.
- Factura rechazada.
- Crédito compensado.
- Reembolso registrado.
- Impuesto próximo a vencer.
- Renta próxima a vencer.
- Renta atrasada.
- Tarjeta de operaciones pendiente.
- Tarjeta de operaciones próxima a vencer.
- Tarjeta de operaciones vencida.

Evitar enviar notificaciones duplicadas por una misma condición.

Si el usuario rechaza Web Push, conservar la bandeja interna.

### Módulo 23. Sincronización offline

Implementar una PWA real, no únicamente una interfaz que diga que funciona offline.

La implementación detallada se especifica en una sección posterior.

---

## 9. Procesos automáticos del backend

Utilizar Spring Scheduling con zona horaria America/Guatemala.

Implementar los siguientes procesos:

| Proceso | Frecuencia |
|---|---|
| Generación de cuotas | Diario 00:05 |
| Registro de días trabajados del día anterior | Diario 00:10 |
| Generación de cobros de renta | Diario 00:10 |
| Avisos de mantenimiento por días | Diario 07:00 |
| Avisos por kilometraje | Al registrar lectura |
| Recordatorio de kilometraje | Semanal |
| Avisos de impuestos | Diario 07:00 |
| Avisos previos de renta | Diario 07:00 |
| Avisos por renta atrasada | Diario 07:00 |
| Trámites pendientes de operaciones | Semanal |
| Recálculo de estados operativos | Cada hora |

Los horarios y umbrales deben ser configurables.

Todos los procesos deben ser idempotentes.

Si un proceso se ejecuta dos veces, no debe duplicar cuotas, cobros, días trabajados ni notificaciones.

Implementar mecanismos de exclusión cuando existan varias instancias del backend, utilizando bloqueo en PostgreSQL o una solución equivalente compatible.

Si el servidor estuvo apagado, recuperar los días faltantes desde el último procesamiento exitoso.

El procesamiento histórico debe utilizar asignaciones, esquemas y estados correspondientes a cada fecha.

Registrar ejecuciones, errores y resultados.

Utilizar una abstracción Clock o equivalente para facilitar pruebas de fechas.

---

## 10. Diseño de la API REST

Todas las rutas estarán bajo:

```text
/api/v1
```

Mantener los endpoints del documento de análisis.

### Autenticación

```http
POST /auth/login
POST /auth/refresh
POST /auth/logout
GET  /auth/me
PUT  /auth/change-password
```

### Líneas

```http
GET   /lineas
POST  /lineas
GET   /lineas/{id}
PUT   /lineas/{id}
PATCH /lineas/{id}/estado
POST  /lineas/{id}/asignar-tuc-tuc
GET   /lineas/estado-flota
GET   /lineas/{id}/historial
GET   /lineas/{id}/esquemas-cuota
POST  /lineas/{id}/esquemas-cuota
```

### Tuc tucs

```http
GET   /tuc-tucs
POST  /tuc-tucs
GET   /tuc-tucs/{id}
PUT   /tuc-tucs/{id}
PATCH /tuc-tucs/{id}/activo
GET   /tuc-tucs/{id}/dias-trabajados
GET   /tuc-tucs/{id}/historial-repuesto/{repuestoId}
```

### Pilotos

```http
GET  /pilotos
POST /pilotos
GET  /pilotos/{id}
PUT  /pilotos/{id}
POST /pilotos/{id}/asignar
POST /pilotos/{id}/baja
GET  /pilotos/{id}/saldo
GET  /pilotos/{id}/liquidacion
POST /liquidaciones/{id}/abonos
```

### Cuotas

```http
GET   /cuotas/calendario
GET   /cuotas/flota
GET   /cuotas/pendientes
GET   /cuotas/{id}
POST  /cuotas/pagos
POST  /cuotas/pagos/simular
POST  /cuotas/exonerar
PATCH /cuotas/{id}
```

La simulación permite mostrar cómo se distribuirá un pago antes de confirmarlo.

El resultado definitivo debe recalcularse de forma transaccional al registrar el pago.

### Taller

```http
GET  /ingresos-taller
POST /ingresos-taller
GET  /ingresos-taller/{id}
PUT  /ingresos-taller/{id}
POST /ingresos-taller/{id}/aprobar
POST /ingresos-taller/{id}/rechazar
```

### Mantenimiento

```http
GET   /mantenimientos/proximos
PUT   /tuc-tucs/{id}/programa-mantenimiento
POST  /tuc-tucs/{id}/lecturas-km
GET   /tuc-tucs/{id}/lecturas-km
PATCH /dias-servicio/{id}
```

### Cuentas

```http
GET  /creditos-piloto
POST /creditos-piloto/{id}/decidir
GET  /deudas-piloto
POST /deudas-piloto
```

### Gastos y cotizaciones

```http
GET    /gastos
POST   /gastos
PUT    /gastos/{id}
DELETE /gastos/{id}

GET    /cotizaciones
POST   /cotizaciones
GET    /repuestos/{id}/comparar-precios
GET    /repuestos/{id}/frecuencia
```

Crear CRUD autorizados para proveedores, talleres, repuestos, categorías, motivos de no entrega, propietarios y usuarios.

### Impuestos y tarjetas

```http
GET   /impuestos
POST  /impuestos
PATCH /impuestos/{id}/pagar

GET   /tarjetas-operaciones
PATCH /tarjetas-operaciones/{id}/actualizar
```

### Rentas

```http
GET    /rentas
POST   /rentas
GET    /rentas/{id}
PUT    /rentas/{id}
DELETE /rentas/{id}
GET    /rentas/{id}/cobros
PATCH  /rentas-cobros/{id}/pagar
```

No permitir borrar rentas con historial financiero mediante eliminación destructiva.

### Archivos

```http
POST   /archivos
GET    /archivos/{id}
DELETE /archivos/{id}
```

### Reportes

```http
GET /reportes/linea/{id}
GET /reportes/tuc-tuc/{id}
GET /reportes/flota
GET /reportes/exportar
GET /auditoria
GET /dashboard/resumen
```

### Notificaciones

```http
GET    /notificaciones
PATCH  /notificaciones/{id}/leer
PATCH  /notificaciones/leer-todas
POST   /push/suscribir
DELETE /push/suscribir
```

### Sincronización

```http
POST /sync/push
GET  /sync/pull
```

Agregar endpoints necesarios sin eliminar los contratos establecidos.

Documentar los parámetros, permisos, DTO, ejemplos de solicitudes y respuestas en OpenAPI.

### Respuestas y errores

Utilizar códigos HTTP apropiados:

```text
200 OK
201 Created
204 No Content
400 Bad Request
401 Unauthorized
403 Forbidden
404 Not Found
409 Conflict
413 Payload Too Large
422 Unprocessable Content
429 Too Many Requests
500 Internal Server Error
```

Crear manejo global de excepciones mediante @RestControllerAdvice.

Ejemplo de error:

```json
{
  "codigo": "VALIDATION_ERROR",
  "mensaje": "Existen campos inválidos",
  "errores": {
    "monto": "El monto debe ser mayor que cero"
  },
  "traceId": "identificador-de-trazabilidad"
}
```

Los listados deben permitir:

- Paginación.
- Búsqueda.
- Ordenamiento.
- Filtros.
- Rango de fechas.
- Estado.
- Línea.

Validar los campos permitidos para ordenamiento y establecer un tamaño máximo de página.

---

## 11. Arquitectura del frontend

Crear una arquitectura modular por funcionalidades.

```text
frontend/
├── public/
│   ├── icons/
│   ├── images/
│   └── fonts/
├── src/
│   ├── api/
│   ├── assets/
│   ├── auth/
│   ├── components/
│   │   ├── ui/
│   │   ├── cards/
│   │   ├── charts/
│   │   ├── tables/
│   │   ├── forms/
│   │   ├── calendar/
│   │   ├── documents/
│   │   └── feedback/
│   ├── layouts/
│   ├── features/
│   │   ├── auth/
│   │   ├── dashboard/
│   │   ├── lineas/
│   │   ├── tuctucs/
│   │   ├── pilotos/
│   │   ├── propietarios/
│   │   ├── cuotas/
│   │   ├── taller/
│   │   ├── mantenimiento/
│   │   ├── repuestos/
│   │   ├── cuentas/
│   │   ├── gastos/
│   │   ├── cotizaciones/
│   │   ├── impuestos/
│   │   ├── tarjetas-operaciones/
│   │   ├── rentas/
│   │   ├── reportes/
│   │   ├── revision/
│   │   ├── usuarios/
│   │   ├── catalogos/
│   │   ├── notificaciones/
│   │   ├── sincronizacion/
│   │   └── perfil/
│   ├── hooks/
│   ├── offline/
│   ├── routes/
│   ├── styles/
│   ├── types/
│   ├── utils/
│   ├── App.tsx
│   └── main.tsx
├── tests/
├── package.json
├── vite.config.ts
├── tsconfig.json
├── Dockerfile
└── .env.example
```

Cada feature debe contener sus componentes, páginas, hooks, esquemas de validación, tipos y servicios cuando corresponda.

Crear Axios centralizado.

Configurar:

- Base URL.
- Credenciales.
- Access Token.
- Interceptores.
- Refresh Token.
- Reintento controlado de solicitudes.
- Exclusión de ciclos infinitos de refresh.
- Manejo de errores HTTP.
- Cancelación de solicitudes cuando corresponda.

Evitar múltiples refresh simultáneos mediante un mecanismo single-flight.

Crear AuthContext, ProtectedRoute y RoleGuard.

No utilizar datos de ejemplo en producción.

Los datos visibles deben provenir de la API o de la caché offline autorizada.

Implementar rutas con carga diferida cuando sea conveniente.

---

## 12. Diseño visual obligatorio

El sistema debe mantener exactamente el lenguaje visual del prototipo TucTuc Manager proporcionado.

El estilo será:

- Empresarial.
- Minimalista.
- Flat Design.
- Influencia Material Design.
- Compacto.
- Limpio.
- Profesional.
- Orientado al control operativo y financiero.

No rediseñar libremente la aplicación.

No sustituir la identidad visual por una plantilla de dashboard genérica.

No utilizar glassmorphism.

No utilizar neumorphism.

No utilizar sombras exageradas.

No utilizar fondos con ruido o texturas decorativas.

No utilizar degradados en todas las tarjetas.

No utilizar bordes excesivamente redondeados.

### Design tokens

Crear:

```text
src/styles/tokens.css
```

Contenido base:

```css
:root {
  --color-primary: #032940;
  --color-primary-dark: #021D2E;
  --color-secondary: #06586B;
  --color-accent: #00B3B5;
  --color-brand: #EB0A1E;
  --color-navbar: #4B4C4E;

  --color-background: #F3F4F5;
  --color-surface: #FFFFFF;
  --color-surface-alt: #EDF2F5;
  --color-border: #E0E2E5;

  --color-text: #17242D;
  --color-text-secondary: #637580;
  --color-disabled: #8097A5;

  --color-success: #409B45;
  --color-warning: #FF9000;
  --color-error: #E53935;
  --color-info: #2786C5;
  --color-neutral: #CACCC8;
  --color-purple: #BA68C8;

  --font-family: 'Roboto', Arial, sans-serif;

  --font-xs: 11px;
  --font-sm: 12px;
  --font-base: 14px;
  --font-md: 16px;
  --font-lg: 18px;
  --font-xl: 24px;
  --font-kpi: 32px;

  --font-regular: 400;
  --font-medium: 500;
  --font-semibold: 600;
  --font-bold: 700;

  --line-height: 1.5;

  --space-1: 4px;
  --space-2: 8px;
  --space-3: 12px;
  --space-4: 16px;
  --space-5: 24px;
  --space-6: 32px;
  --space-7: 48px;
  --space-8: 64px;

  --radius-sm: 2px;
  --radius-md: 4px;
  --radius-lg: 8px;

  --shadow-card: 0 1px 3px rgba(0,0,0,.08);
  --shadow-dropdown: 0 4px 12px rgba(0,0,0,.12);
  --shadow-modal: 0 8px 24px rgba(0,0,0,.15);

  --header-height: 64px;
  --bottom-nav-height: 64px;
  --input-height: 44px;
  --button-height: 44px;

  --transition-fast: 150ms ease;
  --transition-normal: 250ms ease;

  --gradient-header: linear-gradient(
    90deg,
    #032940 0%,
    #00B3B5 100%
  );
}

* {
  box-sizing: border-box;
}

body {
  margin: 0;
  font-family: var(--font-family);
  font-size: var(--font-base);
  line-height: var(--line-height);
  background: var(--color-background);
  color: var(--color-text);
}
```

Alojar Roboto localmente para que esté disponible offline, respetando su licencia.

Crear estilos globales y responsive.

### Identidad

Nombre visual:

```text
TucTuc Manager
GESTIÓN DE LÍNEAS
```

Crear un logotipo propio y sencillo con un icono lineal de tuc tuc.

Utilizar un símbolo blanco sobre un cuadrado rojo corporativo de aproximadamente 35 px con radio de 4 px.

No utilizar logos de Toyota ni marcas ajenas.

### Iconografía

Utilizar exclusivamente Lucide React o componentes SVG propios compatibles con su lenguaje visual.

Tamaños:

- Tablas: 18 px.
- Navegación: 20–24 px.
- KPI: 24–32 px.
- Grosor: 1.5–2 px.

No mezclar emojis con la iconografía de producción.

### Botones

- Acción destacada: rojo corporativo.
- Guardar o confirmar: azul petróleo.
- Secundario: blanco con borde gris.
- Cancelar: blanco con texto oscuro.
- Destructivo: rojo, con confirmación.
- Deshabilitado: gris azulado.

Altura: 40–44 px.

Radio: 4 px.

Tipografía: 13 px, peso 500.

Mantener estados hover, focus, active, disabled y loading.

### Tarjetas

- Fondo blanco.
- Borde de 1 px.
- Radio de 4 px.
- Padding de 16–20 px.
- Sombra ligera.
- Títulos alineados a la izquierda.
- Iconografía azul petróleo.
- Separadores discretos.

### Tablas

Implementar un componente reutilizable DataTable con:

- Encabezado gris azulado.
- Filas blancas.
- Separadores de 1 px.
- Búsqueda.
- Filtros.
- Ordenamiento.
- Paginación.
- Menú de acciones.
- Estado vacío.
- Estado de carga.
- Exportación cuando corresponda.

En móvil convertir registros a tarjetas cuando sea apropiado.

Las tablas financieras extensas pueden utilizar desplazamiento horizontal.

### Formularios

- Etiquetas visibles.
- Inputs de 44 px.
- Bordes de 1 px.
- Radio de 4 px.
- Validación en línea.
- Mensajes de error en español.
- Campos requeridos claramente identificados.
- Separación de 16 px.
- Estados de carga.
- Bloqueo contra envíos duplicados.

### Estados visuales

Utilizar texto, iconos y color.

No depender únicamente del color.

Ejemplos:

```text
OPERANDO              Verde
EN_TALLER             Naranja
VARADO                Rojo
SIN_PERMISO           Rojo
SIN_PILOTO            Gris azulado
SIN_VEHICULO          Gris
RENTADA               Azul o morado
INACTIVO              Gris
APROBADO              Verde
EN_REVISION           Azul
RECHAZADO             Rojo
```

Utilizar fondos semánticos suaves y textos con contraste suficiente.

---

## 13. Distribución responsive

### Escritorio

Utilizar barra superior horizontal grafito:

```text
#4B4C4E
```

Altura: 64 px.

Distribución:

```text
LOGO | Inicio | Líneas | Cuotas | Taller | Reportes | Notificaciones | Perfil
```

Crear una segunda navegación horizontal para los módulos secundarios:

```text
Mantenimiento | Pilotos | Propietarios | Cuentas | Gastos |
Cotizaciones | Impuestos | Tarjetas | Rentas | Revisión |
Usuarios | Catálogos | Sincronización
```

Mostrar únicamente las opciones autorizadas por rol.

No utilizar una barra lateral permanente como navegación principal.

Debajo de la navegación:

- Breadcrumb.
- Indicador de conexión.
- Título de página.
- Descripción.
- Acciones principales.
- Tarjetas KPI.
- Gráficos.
- Tablas o tarjetas.

### Móvil

Utilizar encabezado:

```css
background: linear-gradient(
  90deg,
  #032940 0%,
  #00B3B5 100%
);
```

Crear navegación inferior fija o sticky de 64 px, respetando las áreas seguras del dispositivo.

Administrador y propietario:

```text
Inicio | Líneas | Cuotas | Taller | Perfil
```

Piloto:

```text
Inicio | Cuotas | Taller | Servicio | Perfil
```

Proporcionar acceso a los demás módulos autorizados mediante un menú compacto.

Los formularios largos deben utilizar pantallas completas o paneles adaptados para móvil.

Evitar desbordamiento horizontal de la pantalla.

### Breakpoints

```text
320–599 px: una columna principal.
600–899 px: dos columnas.
900–1199 px: tres columnas cuando sea adecuado.
1200 px o superior: tres o cuatro columnas.
```

En móviles permitir dos columnas para KPI compactos si existe suficiente espacio.

Margen de escritorio: 24 px.

Margen móvil: 16 px.

Separación de componentes: 16 px.

Controles táctiles de al menos 44 × 44 px.

---

## 14. Pantallas obligatorias

### Login

Crear una interfaz centrada con:

- Logotipo.
- Nombre TucTuc Manager.
- Campo usuario o correo.
- Campo contraseña.
- Mostrar u ocultar contraseña.
- Botón Iniciar sesión.
- Mensajes de error.
- Indicador de carga.

Estilo sobrio y empresarial.

No incluir selector público de roles en producción.

El rol debe provenir de la respuesta de autenticación.

### Dashboard del administrador

Incluir:

- Líneas operando.
- Líneas en taller.
- Líneas varadas.
- Líneas sin piloto.
- Líneas inactivas.
- Saldo total pendiente.
- Cuotas del día.
- Facturas por revisar.
- Próximos mantenimientos.
- Impuestos pendientes.
- Rentas por cobrar.
- Tarjetas de operaciones pendientes.

Distribución:

1. Título Panel de control.
2. Botón rojo REGISTRAR PAGO.
3. Primera fila de KPI.
4. Alertas operativas.
5. Gráfico de estado de flota.
6. Tarjeta de próximos mantenimientos.
7. Resumen de impuestos, rentas y documentos.
8. Tabla de cuotas del día.

Utilizar gráficos de anillo y barras planos.

Los valores deben obtenerse de la API.

### Dashboard del propietario

Conservar el mismo lenguaje visual, pero únicamente con sus líneas.

Priorizar:

- Cuotas pendientes.
- Ingresos.
- Gastos.
- Mantenimientos próximos.
- Facturas pendientes de aprobación.
- Créditos de pilotos.

### Dashboard del piloto

Diseñar mobile-first.

Debe incluir:

1. Encabezado degradado.
2. Saludo.
3. Estado de conexión.
4. Tarjeta principal azul petróleo.
5. Número de línea destacado.
6. Marca, modelo y placa.
7. Estado operativo.
8. Próximo mantenimiento.
9. Barra de progreso.
10. Saldo de cuotas pendientes.
11. Saldo a favor.
12. Acceso a calendario.
13. Botón REGISTRAR REPARACIÓN.
14. Botón REGISTRAR MANTENIMIENTO.
15. Botón REGISTRAR KILOMETRAJE cuando corresponda.
16. Últimos registros.
17. Estado de revisión y sincronización.

Ejemplo visual:

```text
TUCTUC MANAGER

Mi unidad

LÍNEA 12
Bajaj RE — M-128ABC
OPERANDO

Próximo mantenimiento

27 / 30 días trabajados
[█████████░]
Faltan 3 días

Cuotas pendientes
Q300.00

VER CALENDARIO

REGISTRAR REPARACIÓN

REGISTRAR MANTENIMIENTO
```

No mostrar funciones administrativas.

### Listado de líneas

Incluir:

- Número de línea.
- Piloto.
- Propietario.
- Vehículo asignado.
- Estado operativo.
- Cuota diaria.
- Saldo pendiente.
- Próximo mantenimiento.
- Menú de acciones.

Filtros por estado, propietario, línea y texto.

### Ficha de línea

Crear pestañas:

```text
Resumen
Cuotas
Taller
Mantenimiento
Gastos
Impuestos
Reporte
Historial
```

Mostrar el vehículo actualmente asignado y permitir consultar los anteriores.

Incluir reasignación autorizada.

### Ficha de tuc tuc

Mostrar:

- Datos físicos.
- Estado activo.
- Línea vigente.
- Piloto.
- Kilometraje.
- Programa de mantenimiento.
- Días desde mantenimiento.
- Días trabajados del mes.
- Días trabajados del año.
- Historial de servicios.
- Historial de repuestos.
- Tarjeta de circulación.

Crear interruptor Activo/Inactivo con motivo obligatorio.

### Calendario de cuotas

Utilizar siete columnas de lunes a domingo.

Mostrar un resumen superior:

```text
Esperado del mes
Entregado
Pendiente acumulado
Cuotas atrasadas
```

Cada celda incluirá:

- Número del día.
- Estado.
- Letra o icono.
- Monto relevante.
- Marca de pago tardío cuando corresponda.

Al seleccionar una fecha, abrir un modal o panel con el detalle.

Crear una vista mensual individual y una matriz de flota con una fila por línea y una columna por día.

### Formulario de pago

Incluir:

- Línea.
- Piloto.
- Fecha.
- Monto.
- Método.
- Observación.
- Modo automático o selección manual.
- Vista previa de aplicación.
- Saldo antes del pago.
- Saldo después del pago.
- Excedente adelantado.

Solicitar confirmación antes de ejecutar.

### Taller

Crear tarjetas independientes por ingreso.

Cada tarjeta mostrará:

- Número de línea.
- Vehículo.
- Tipo de ingreso.
- Taller.
- Fecha.
- Total.
- Pagador.
- Estado.
- Cantidad de comprobantes.
- Indicador de sincronización.

Al expandir, mostrar repuestos, costos, facturas, descripción e historial de aprobación.

### Formulario de reparación y mantenimiento

Crear un formulario dinámico.

Permitir agregar y eliminar filas de repuestos.

Campos:

- Línea autorizada.
- Vehículo correspondiente.
- Fecha.
- Taller.
- Tipo.
- Descripción.
- Repuesto.
- Cantidad.
- Precio unitario.
- Subtotal.
- Mano de obra.
- Otros gastos.
- Total.
- Casilla Yo pagué la factura.
- Monto pagado por piloto.
- Fotografías.
- Datos de kilometraje cuando corresponda.

Los totales se actualizan inmediatamente.

Permitir guardar offline.

### Bandeja de revisión

Mostrar registros pendientes de aprobación.

Permitir:

- Visualizar la factura.
- Revisar repuestos.
- Revisar costos.
- Ajustar el importe reconocido.
- Aprobar.
- Rechazar con motivo.
- Consultar historial.

Después de aprobar, ofrecer acceso a la gestión del saldo a favor.

No compensar automáticamente.

### Mantenimiento

Mostrar tarjetas por vehículo.

Modo días:

```text
Línea 12
27 de 30 días trabajados
Faltan 3 días
```

Modo kilometraje:

```text
Kilometraje actual: 18,300 km
Próximo servicio: 18,500 km
Restan: 200 km
```

Mostrar vencidos primero.

Como días y kilómetros no son magnitudes directamente comparables, organizar por nivel de urgencia y por modo de mantenimiento, con orden consistente dentro de cada grupo.

Mostrar motivo cuando el conteo esté pausado.

### Cuentas del piloto

Mostrar:

- Cuotas pendientes.
- Deudas adicionales.
- Créditos disponibles.
- Compensaciones.
- Reembolsos.
- Liquidaciones.

Crear historial cronológico de operaciones.

### Cotizaciones

Crear un comparador visual de proveedores.

Destacar con texto e iconografía la opción de menor precio vigente.

Permitir consultar historial de precios.

### Impuestos y permisos

Crear listados con filtros por:

- Año.
- Línea.
- Vehículo.
- Tipo.
- Estado.

Mostrar vencimientos y comprobantes.

Separar claramente impuestos anuales de tarjetas de operaciones.

### Rentas

Mostrar:

- Línea rentada.
- Arrendatario.
- Monto mensual.
- Fecha de pago.
- Estado.
- Historial de cobros.
- Próximo vencimiento.

### Reportes

Incluir:

- Filtros.
- Tarjetas de ingresos.
- Tarjetas de egresos.
- Resultado neto.
- Gráfica de barras ingresos vs. egresos.
- Gráfico de días trabajados por mes.
- Tabla de gastos por categoría.
- Tabla por línea o vehículo.
- Exportación PDF.
- Exportación Excel.

Los gráficos deben tener ejes, unidades, etiquetas y leyendas claras.

### Notificaciones

Crear bandeja con:

- Icono por tipo.
- Título.
- Descripción.
- Fecha.
- Leído o no leído.
- Navegación al módulo correspondiente.

### Centro de sincronización

Crear pantalla específica para:

- Estado de conexión.
- Última sincronización.
- Cantidad de operaciones pendientes.
- Fotografías pendientes.
- Operaciones fallidas.
- Conflictos.
- Reintentar.
- Sincronizar manualmente.
- Detalle de cada operación.

---

## 15. Componentes reutilizables

Crear como mínimo:

```text
AppButton
IconButton
Input
Select
Textarea
Checkbox
Switch
DatePicker
CurrencyInput
SearchInput
Card
KpiCard
StatusBadge
ProgressBar
DataTable
Pagination
Tabs
Modal
ConfirmDialog
Drawer
Breadcrumb
EmptyState
ErrorState
LoadingSpinner
Skeleton
Alert
Toast
FileUploader
ImagePreview
DocumentViewer
Calendar
CalendarDay
FleetHeatmap
LineCard
WorkshopCard
MaintenanceCard
OnlineIndicator
SyncBadge
ProtectedRoute
RoleGuard
```

Utilizar composición, propiedades tipadas y estilos reutilizables.

Evitar repetir estructuras completas en diferentes páginas.

---

## 16. Implementación PWA real

Configurar Vite Plugin PWA y Workbox.

Crear manifest con:

```text
name: TucTuc Manager
short_name: TucTuc
description: Sistema de gestión de líneas y cuotas
display: standalone
theme_color: #032940
background_color: #F3F4F5
start_url: /
scope: /
lang: es-GT
```

Crear iconos:

- 192 × 192.
- 512 × 512.
- Maskable.
- Apple touch icon.

Implementar:

- Service Worker.
- Precache de recursos estáticos.
- App shell.
- Pantalla offline.
- Detección de actualización.
- Aviso de nueva versión.
- Instalación de PWA.
- Soporte de áreas seguras móviles.

No almacenar indiscriminadamente todas las respuestas autenticadas en Cache Storage.

Utilizar estrategias de caché apropiadas para recursos públicos y gestionar los datos privados mediante IndexedDB con alcance por usuario.

### Funcionalidades offline

Piloto:

- Consultar su línea previamente descargada.
- Consultar calendario.
- Consultar saldo pendiente.
- Consultar mantenimiento.
- Registrar reparación.
- Registrar mantenimiento.
- Registrar kilometraje.
- Adjuntar fotografías.

Administrador y propietario:

- Consultar calendarios previamente descargados.
- Consultar datos offline autorizados.
- Registrar pagos de cuotas en una cola.

No permitir offline operaciones administrativas sensibles que requieran validación inmediata, como aprobaciones financieras definitivas, revocación de usuarios o cambios críticos de asignaciones, salvo que se diseñe explícitamente un flujo seguro.

Los registros offline deben aparecer como provisionales hasta que el servidor confirme su persistencia.

No presentar una simulación local de un pago como confirmación definitiva del servidor.

### IndexedDB

Crear:

```text
src/offline/
├── db.ts
├── repositories/
├── outbox.ts
├── fileQueue.ts
├── syncService.ts
├── conflictService.ts
├── compressionService.ts
├── useOnlineStatus.ts
└── useSync.ts
```

Tablas locales:

```text
userScope
lineas
tucTucs
cuotas
mantenimientos
repuestos
talleres
motivos
ingresosTaller
lecturasKilometraje
outbox
fileQueue
syncMetadata
conflicts
```

Guardar únicamente información autorizada.

Cada operación offline tendrá:

```ts
interface OfflineOperation {
  clientOpId: string;
  entityId: string;
  entity: string;
  operation: 'CREATE' | 'UPDATE' | 'DELETE';
  payload: unknown;
  baseVersion?: number;
  createdAt: string;
  status: 'PENDING' | 'SYNCING' | 'SYNCED' |
          'FAILED' | 'CONFLICT';
  retries: number;
  lastError?: string;
}
```

Utilizar UUID generados por el cliente.

### Proceso de sincronización

1. Detectar conexión disponible.
2. Verificar acceso efectivo al servidor.
3. Validar la sesión.
4. Enviar las operaciones pendientes en orden.
5. Procesar cada resultado individual.
6. Confirmar operaciones exitosas.
7. Mantener operaciones fallidas.
8. Sincronizar fotografías después de confirmar la entidad.
9. Descargar cambios desde el servidor.
10. Actualizar IndexedDB.
11. Actualizar la interfaz.
12. Registrar conflictos.

Usar:

```http
POST /api/v1/sync/push
GET /api/v1/sync/pull?cursor=...
```

El cursor debe ser estable y no perder cambios que compartan timestamp.

Incluir actualizaciones, eliminaciones lógicas y revocaciones de acceso.

El backend debe procesar cada clientOpId una sola vez.

Los reintentos deben devolver el resultado de la operación ya procesada.

Verificar que un mismo clientOpId no se reutilice con contenido diferente.

Implementar idempotencia para las fotografías.

Si falla la carga de una imagen, no volver a crear el ingreso al taller.

Utilizar reintentos con backoff y evitar bucles infinitos.

Implementar sincronización al recuperar la conexión, al abrir la aplicación y mediante Background Sync cuando el navegador lo soporte.

No depender exclusivamente de Background Sync.

### Conflictos

Utilizar version para detectar modificaciones concurrentes.

Si la versión del servidor es diferente:

- Responder con conflicto.
- Conservar la versión local.
- Mostrar datos locales.
- Mostrar datos del servidor.
- Permitir resolver de manera controlada.
- Revalidar la operación en el backend.

No sobrescribir automáticamente información financiera.

### Seguridad offline

No permitir login inicial sin conexión.

Permitir continuidad offline únicamente después de una autenticación válida y conforme a una política de duración offline documentada.

Reconocer que una revocación remota no puede conocerse inmediatamente mientras el dispositivo permanece desconectado.

Al recuperar conexión:

- Validar usuario activo.
- Validar rol.
- Validar asignación.
- Validar propiedad.
- Rechazar operaciones no autorizadas.

Aislar datos locales por usuario.

Antes de cerrar sesión, advertir si existen operaciones pendientes y ofrecer sincronizarlas o gestionar explícitamente su descarte.

Al cerrar sesión, limpiar datos privados, tokens y cachés asociados conforme a la política de seguridad.

No compartir información almacenada entre usuarios de un mismo dispositivo.

---

## 17. Auditoría y consistencia financiera

Registrar en audit_log:

- Usuario.
- Entidad.
- Identificador.
- Acción.
- Datos anteriores.
- Datos posteriores.
- Fecha.
- Origen.
- Identificador de trazabilidad.

Auditar especialmente:

- Pagos de cuotas.
- Exoneraciones.
- Correcciones financieras.
- Compensaciones.
- Reembolsos.
- Liquidaciones.
- Aprobaciones.
- Rechazos.
- Impuestos.
- Rentas.
- Reasignaciones.
- Activaciones.
- Correcciones de días trabajados.

No registrar contraseñas, tokens, secretos o contenido sensible innecesario en auditoría.

Las transacciones financieras confirmadas no deben desaparecer mediante borrado simple.

Implementar operaciones de corrección o reversión auditadas cuando sea necesario.

Evitar:

- Pagos duplicados.
- Créditos duplicados.
- Compensaciones superiores al saldo.
- Deudas negativas.
- Cuotas históricas modificadas por esquemas nuevos.
- Gastos duplicados.
- Liquidaciones inconsistentes.
- Registros offline ejecutados dos veces.

---

## 18. Datos iniciales

Crear un perfil de desarrollo con datos ficticios.

Incluir:

- Un administrador.
- Dos propietarios.
- Varios pilotos.
- Al menos ocho líneas.
- Varios tuc tucs.
- Distintos estados operativos.
- Esquemas de cuotas.
- Cuotas entregadas.
- Cuotas parciales.
- Cuotas pendientes.
- Cuotas exoneradas.
- Reparaciones.
- Mantenimientos.
- Facturas pendientes de revisión.
- Créditos.
- Deudas.
- Proveedores.
- Cotizaciones.
- Impuestos.
- Rentas.

Crear un escenario reproducible de tres cuotas de Q110 con un pago de Q250.

Utilizar fechas coherentes con el calendario de demostración.

No crear cuotas para líneas inactivas, rentadas o sin piloto en fechas donde no eran elegibles.

Los datos de demostración no deben ejecutarse en producción.

Las contraseñas iniciales deben configurarse de manera segura y documentarse únicamente para desarrollo.

No incluir fotografías personales o comprobantes reales.

---

## 19. Pruebas obligatorias

### Backend

Implementar pruebas unitarias y de integración para:

1. Login válido e inválido.
2. Refresh Token y revocación.
3. Usuario desactivado.
4. Acceso no autorizado a otras líneas.
5. Restricción por rol.
6. Asignación única de piloto.
7. Asignación única de vehículo.
8. Reasignación conservando historial.
9. Creación de dos trámites municipales.
10. Generación idempotente de cuotas.
11. Esquema con sábado configurable.
12. Domingo sin cuota.
13. Pago completo.
14. Pago parcial.
15. Pago por antigüedad.
16. Pago adelantado.
17. Pago manual por fechas.
18. Exoneración individual y masiva.
19. No generación para líneas rentadas.
20. No generación para tuc tucs inactivos.
21. No generación para líneas sin piloto.
22. Conteo correcto de días trabajados.
23. Domingo trabajado.
24. Pausa y reanudación del conteo.
25. Reinicio por mantenimiento.
26. Recálculo después de rechazar mantenimiento.
27. Mantenimiento por kilometraje.
28. Aprobación de factura.
29. Rechazo con motivo.
30. Crédito sin compensación automática.
31. Compensación parcial.
32. Reembolso parcial.
33. Protección contra doble compensación.
34. Baja y liquidación del piloto.
35. Reportes sin doble contabilización.
36. Generación de renta mensual.
37. Avisos de renta.
38. Vencimiento anual de tarjetas.
39. Validación de archivos.
40. Idempotencia de sincronización.
41. Conflictos de versiones.
42. Recuperación de procesos históricos.
43. Concurrencia de pagos.

Utilizar PostgreSQL real mediante Testcontainers para comprobar restricciones y transacciones.

No depender exclusivamente de H2 para las pruebas de persistencia.

### Frontend

Implementar pruebas de:

- Formularios.
- Validaciones.
- Calendario.
- Cálculo de repuestos.
- Vista previa de pagos.
- Componentes reutilizables.
- Rutas protegidas.
- Renderizado por rol.
- Estado offline.
- Cola de sincronización.
- Resolución de conflictos.

### Pruebas E2E

Crear escenarios Playwright:

**Escenario 1: pago parcial**

- Iniciar sesión como propietario.
- Abrir la línea.
- Consultar Q330 pendientes.
- Registrar Q250.
- Verificar dos cuotas entregadas.
- Verificar una cuota parcial.
- Verificar Q80 pendientes.

**Escenario 2: reparación offline**

- Iniciar sesión como piloto.
- Descargar los datos autorizados.
- Simular pérdida de conexión.
- Registrar reparación.
- Adjuntar factura.
- Verificar persistencia local.
- Recargar la aplicación offline.
- Recuperar conexión.
- Sincronizar registro y archivo.
- Verificar EN_REVISION.
- Verificar que no se duplique.

**Escenario 3: compensación**

- Iniciar sesión como propietario.
- Revisar factura.
- Aprobar monto reconocido.
- Verificar saldo a favor.
- Confirmar que las cuotas no cambian automáticamente.
- Aplicar una compensación.
- Verificar actualización de saldos.

**Escenario 4: mantenimiento**

- Verificar 17 días trabajados.
- Registrar 20 días varado.
- Confirmar que el conteo sigue en 17.
- Reanudar servicio.
- Alcanzar 30 días.
- Registrar mantenimiento.
- Verificar reinicio del contador.
- Verificar conservación de contadores mensual y anual.

**Escenario 5: seguridad**

- Iniciar sesión como piloto.
- Intentar consultar otra línea.
- Intentar registrar pagos.
- Intentar aprobar una factura.
- Verificar rechazo del backend.
- Desactivar al piloto.
- Verificar revocación de acceso.

**Escenario 6: reasignación**

- Cambiar el tuc tuc de una línea.
- Verificar que el piloto permanece.
- Verificar cuotas históricas.
- Verificar historial físico separado.
- Verificar trámites de San Benito y Flores pendientes.

---

## 20. Docker e infraestructura

Crear Dockerfile multietapa para backend.

Crear Dockerfile multietapa para frontend con Nginx.

Crear docker-compose.yml con servicios:

```text
postgres
backend
frontend
```

Configurar:

- Red interna.
- Volúmenes persistentes.
- Healthchecks.
- Variables de entorno.
- Dependencias entre servicios.
- Reinicio controlado.
- Puertos configurables.

Utilizar un volumen para PostgreSQL y otro para comprobantes.

No exponer PostgreSQL públicamente en producción.

Configurar Nginx para:

- Servir React.
- Resolver rutas SPA.
- Enviar solicitudes /api al backend.
- Permitir carga de comprobantes.
- Aplicar límites de solicitudes.
- Aplicar encabezados de seguridad.
- Gestionar correctamente la caché de index.html, manifest y Service Worker.

Preparar HTTPS para producción.

Crear archivos .env.example.

Variables orientativas:

```env
POSTGRES_DB=tuctuc_db
POSTGRES_USER=tuctuc
POSTGRES_PASSWORD=

JWT_SECRET=
JWT_ACCESS_EXPIRATION=
JWT_REFRESH_EXPIRATION=

VAPID_PUBLIC_KEY=
VAPID_PRIVATE_KEY=
VAPID_SUBJECT=

STORAGE_PATH=/app/uploads
APP_TIMEZONE=America/Guatemala

VITE_API_URL=/api/v1
```

No utilizar secretos reales en archivos versionados.

Validar las variables requeridas durante el arranque.

Crear scripts de respaldo y restauración de PostgreSQL.

Documentar cómo programar respaldos diarios.

No afirmar que existe un respaldo automático si no se encuentra configurado y comprobado.

---

## 21. CI/CD

Crear GitHub Actions para:

- Compilar backend.
- Ejecutar pruebas.
- Validar migraciones.
- Instalar dependencias frontend.
- Ejecutar lint.
- Ejecutar TypeScript typecheck.
- Ejecutar pruebas frontend.
- Generar build.
- Construir imágenes Docker.

Preparar un flujo de despliegue configurable mediante secretos.

No desplegar automáticamente en servidores de producción ni utilizar credenciales sin autorización.

No realizar push a repositorios remotos sin solicitud explícita.

---

## 22. Accesibilidad y calidad UI

Cumplir buenas prácticas WCAG AA.

Implementar:

- Contraste suficiente.
- Navegación mediante teclado.
- Focus visible.
- Etiquetas de formularios.
- Mensajes accesibles.
- Modales con gestión del foco.
- Iconos con nombres accesibles.
- Estados que no dependan solo del color.
- Controles táctiles adecuados.
- Respeto a prefers-reduced-motion.
- Responsive desde 320 px.

Verificar visualmente al menos:

```text
360 × 800
390 × 844
768 × 1024
1024 × 768
1366 × 768
1440 × 900
1920 × 1080
```

No permitir textos cortados, modales inaccesibles, menús superpuestos ni desplazamiento horizontal accidental.

Generar capturas de las pantallas principales mediante Playwright cuando el entorno lo permita.

Compararlas con el diseño de referencia proporcionado.

Corregir diferencias importantes en colores, tamaños, espaciados, bordes y jerarquías.

---

## 23. Plan obligatorio de implementación

No intentar implementar todos los módulos sin orden ni verificaciones intermedias.

### Fase 0 — Fundamentos

- Analizar documentos.
- Crear arquitectura.
- Inicializar backend.
- Inicializar frontend.
- Crear configuración Docker.
- Crear PostgreSQL.
- Configurar Flyway.
- Crear design tokens.
- Crear componentes básicos.
- Crear AGENTS.md.
- Crear documentación y matriz de requerimientos.

### Fase 1 — Seguridad y flota

- Autenticación.
- Usuarios.
- Roles.
- Propietarios.
- Pilotos.
- Líneas.
- Tuc tucs.
- Asignaciones.
- Activación.
- Estados.
- Login.
- Layouts por rol.

### Fase 2 — Cuotas

- Esquemas.
- Generación diaria.
- Pagos.
- Abonos.
- Exoneraciones.
- Calendario.
- Mapa de calor de flota.
- Saldos.

### Fase 3 — Taller y mantenimiento

- Talleres.
- Repuestos.
- Ingresos.
- Facturas.
- Reparaciones.
- Mantenimiento por días.
- Mantenimiento por kilometraje.
- Conteo mensual y anual.
- Historial de repuestos.

### Fase 4 — Cuentas del piloto

- Bandeja de revisión.
- Aprobaciones.
- Rechazos.
- Créditos.
- Compensaciones.
- Reembolsos.
- Deudas.
- Liquidaciones.

### Fase 5 — Finanzas y permisos

- Gastos.
- Proveedores.
- Cotizaciones.
- Impuestos.
- Tarjetas de operaciones.
- Rentas.
- Cobros mensuales.

### Fase 6 — PWA y sincronización

- Manifest.
- Service Worker.
- IndexedDB.
- Outbox.
- Cola de fotografías.
- Sincronización.
- Conflictos.
- Web Push.
- Notificaciones.

La infraestructura offline básica debe quedar preparada desde las primeras fases y no añadirse como un parche al final.

### Fase 7 — Reportes y auditoría

- Dashboard con datos reales.
- Reportes.
- Gráficos.
- Exportaciones.
- Auditoría.
- Ingresos estimados.

### Fase 8 — Verificación final

- Pruebas unitarias.
- Pruebas de integración.
- Pruebas E2E.
- Pruebas offline.
- Revisión de seguridad.
- Validación responsive.
- Compilación.
- Docker.
- Documentación.
- Corrección de errores.

---

## 24. Criterios de aceptación

El proyecto se considerará funcional cuando se compruebe que:

- El backend inicia sin errores.
- PostgreSQL contiene las tablas y restricciones requeridas.
- Flyway aplica todas las migraciones.
- Swagger documenta los endpoints.
- El frontend compila sin errores de TypeScript.
- Los tres roles pueden autenticarse.
- Las restricciones se aplican en el servidor.
- Los módulos utilizan datos reales.
- Los pagos se aplican correctamente.
- Las cuotas históricas se conservan.
- Los créditos no se compensan automáticamente.
- Los mantenimientos siguen al vehículo físico.
- Los días trabajados se contabilizan correctamente.
- Los registros offline sobreviven a una recarga.
- La sincronización no duplica operaciones.
- Los archivos pueden subirse y visualizarse.
- Los reportes no duplican gastos.
- Las exportaciones PDF y Excel funcionan.
- La PWA puede instalarse en navegadores compatibles.
- La aplicación se adapta a móviles y computadoras.
- La interfaz conserva el diseño visual especificado.
- Las pruebas relevantes se ejecutan correctamente.
- Docker Compose permite iniciar los servicios.
- El README explica la instalación y configuración.

No considerar terminado un módulo únicamente porque existe su controlador o su interfaz visual.

Un módulo terminado requiere base de datos, backend, seguridad, frontend integrado, validaciones y pruebas.

---

## 25. Reglas de trabajo para Codex

Cumple las siguientes instrucciones durante toda la implementación:

1. No generar únicamente explicaciones.
2. Crear los archivos directamente.
3. No dejar funcionalidades esenciales como TODO.
4. No crear botones sin comportamiento.
5. No utilizar endpoints ficticios.
6. No devolver respuestas simuladas en producción.
7. No ocultar errores para conseguir que compile.
8. No desactivar Spring Security para resolver problemas.
9. No desactivar validaciones de TypeScript.
10. No utilizar any de manera injustificada.
11. No utilizar contraseñas o secretos quemados.
12. No eliminar restricciones de base de datos para resolver errores.
13. No destruir datos existentes.
14. No ejecutar migraciones destructivas sin autorización.
15. No generar código duplicado innecesariamente.
16. No mezclar responsabilidades entre capas.
17. No modificar las reglas de negocio sin documentarlo.
18. No cambiar la identidad visual.
19. No sustituir PostgreSQL por una base de datos en memoria.
20. No afirmar que una prueba pasó si no fue ejecutada.
21. Ejecutar las pruebas después de cada fase.
22. Registrar los errores y bloqueos reales.
23. Mantener actualizado IMPLEMENTATION_STATUS.md.
24. Documentar decisiones técnicas adicionales.
25. Usar nombres consistentes en entidades, DTO y endpoints.

Si existe una ambigüedad de negocio que pueda afectar saldos, acceso, integridad financiera o historial, documentarla y evitar implementar una decisión irreversible sin confirmación.

Para decisiones técnicas menores, seleccionar la alternativa más mantenible, documentarla y continuar.

Al finalizar cada fase, registrar:

- Funcionalidades implementadas.
- Archivos creados.
- Migraciones creadas.
- Endpoints disponibles.
- Pantallas implementadas.
- Pruebas ejecutadas.
- Resultado de pruebas.
- Errores pendientes.
- Decisiones técnicas.
- Próxima fase.

Si no es posible completar todo el proyecto en una sola ejecución, dejar el código en un estado coherente y compilable, actualizar el documento de progreso y continuar desde ese punto en la siguiente ejecución.

No declarar completadas funcionalidades pendientes.

---

## 26. Instrucción final

Comienza ahora.

Primero analiza los documentos y el contenido del repositorio.

Genera una matriz de trazabilidad que relacione los 23 módulos con:

- Requerimientos.
- Reglas de negocio.
- Entidades.
- Servicios.
- Endpoints.
- Pantallas.
- Permisos.
- Pruebas.
- Estado de implementación.

Crea la arquitectura base y ejecuta las fases en orden.

Prioriza inicialmente un MVP funcional que permita:

1. Autenticarse.
2. Administrar líneas.
3. Administrar tuc tucs.
4. Administrar pilotos.
5. Registrar cuotas.
6. Visualizar calendario.
7. Registrar reparaciones.
8. Registrar mantenimientos.
9. Guardar registros básicos offline.

Después completa todos los módulos restantes de este prompt.

El resultado final debe ser un sistema Full Stack real, con PostgreSQL, Spring Boot, React, TypeScript, PWA, seguridad, auditoría, sincronización, documentación y pruebas.

Mantén en todo momento el diseño visual empresarial de TucTuc Manager proporcionado como referencia.