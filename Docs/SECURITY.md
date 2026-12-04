# Seguridad de TucTuc Manager

## Alcance implementado de Fase 1

Java21/Spring Boot4.2.0/Spring Security7 con JDBC parametrizado y PostgreSQL16.
La autenticación real sustituye la denegación total de fundamentos únicamente para
los endpoints de Fase1. Cuotas, taller, archivos/S3, reportes y sincronización siguen
sin habilitarse; conocer un UUID o enviar un rol no concede acceso.

Security posee auth/, usuarios/ y common/security/. AccessActor, CurrentActor,
Role y UserDirectory son la frontera compartida; no hay otro filtro o cliente de
identidad por módulo. Backend aplica además propiedad y asignación en sus servicios:
rol autorizado no equivale a permiso sobre cualquier recurso.

## Credenciales y primer administrador

BCrypt con coste12. Contraseñas nuevas de al menos12 puntos de código Unicode y
como máximo72 bytes UTF-8, sin recorte ni
normalización del secreto; se rechazan valores superiores al límite de BCrypt.
Username normalizado lower/trim, patrón [a-z0-9._-] de3 a80 caracteres, sin @.
Email normalizado lower/trim. Esto evita la ambigüedad entre username y correo de
cuentas diferentes. Login inválido no diferencia cuenta ausente, inactiva o contraseña
incorrecta; se realiza una comparación BCrypt también para identidades inexistentes.

No existe registro público, cuenta de demostración, contraseña por defecto ni seed
automático. El perfil CLI explícito bootstrap toma BOOTSTRAP_ADMIN_USERNAME,
BOOTSTRAP_ADMIN_EMAIL y BOOTSTRAP_ADMIN_PASSWORD mediante configuración del principal.
BootstrapAdminService comprueba dentro de lock transaccional que nunca se creó un
ADMIN; si ya existe, rechaza la operación sin cambiar credenciales. Registra un evento
SYSTEM sin contraseña y SpringApplication.exit cierra el contexto sin dejar servidor.
Las credenciales se introducen por el mecanismo privado del principal, no en argv,
documentos, repositorios o logs.

Administración de usuarios solo ADMIN. Rol e identidad vinculada son inmutables en F1.
PUT modifica username/email con versión optimista; PATCH activo revoca sesiones y
audita USER_DISABLED/USER_ENABLED. No hay DELETE destructivo. El último ADMIN activo
se protege mediante un lock advisory PostgreSQL compartido por las operaciones
administrativas. La baja de un piloto utiliza UserDirectory.deactivate, restringida a
PILOTO y coordinada con la transacción de asignación; no crea liquidación financiera.

## Access JWT y comprobación efectiva

HS256 mediante Nimbus/Spring Security, sin implementación criptográfica propia.
AUTH_JWT_SECRET es Base64 de al menos32 bytes aleatorios, obligatoria y sin default.
No se imprime ni se transmite al frontend. Emisor y audiencia son configurados;
el receptor valida firma, algoritmo HS256, expiración (tolerancia30 segundos), issuer
y audiencia. El access token dura10 minutos inicialmente, configurable hasta30.

Cada JWT incluye sub, sid y tv (versión de tokens), además de fechas y audiencia.
En cada petición, SessionJwtAuthenticationConverter consulta la sesión y usuario:
activo, token_version actual, sid de ese usuario, sesión no revocada y no vencida.
Las autoridades se derivan del rol de la base, no del rol solicitado por cliente.
Desactivar o cambiar contraseña invalida tokens sin esperar su expiración.

El navegador mantiene access solo en memoria. No se almacena access/refresh en
localStorage, IndexedDB o una caché de respuestas. Las respuestas de autenticación y
la configuración Nginx utilizan no-store. No se habilitan HTTP Basic ni formulario
automático de Spring y se mantiene excluido el usuario generado por auto-configuración.

## Refresh rotatorio y revocación

Refresh opaco de256 bits de SecureRandom, Base64URL sin relleno. auth_refresh_token
solo conserva SHA-256 hexadecimal, nunca el token. auth_session identifica una sesión
estable y vence7 días después del login; rotar no extiende indefinidamente ese límite.
Cada hash consumido se conserva para detectar replay de cualquier generación anterior.

Rotación bloquea usuario, sesión y token en ese orden; genera el reemplazo, consume el
anterior y audita dentro de la misma transacción. Un refresh ya consumido revoca de
forma durable la sesión antes de responder401; se usa TransactionTemplate y el fallo
se emite después del commit. Así un rollback de la respuesta no deshace la revocación.
Replays posteriores de una sesión ya revocada no generan auditoría ilimitada.

Cookie tuctuc_refresh: HttpOnly, SameSite=Strict, Path=/api/v1/auth, sin dominio
amplio y Secure=true por defecto. Secure=false solo para configuración explícita
HTTP local; no representa una opción válida para un despliegue público sin TLS.
Logout identifica por refresh o, si falta, por Bearer válido, revoca y borra cookies;
no requiere access vigente si se presenta refresh sin un Bearer expirado.
Change-password verifica contraseña actual, incrementa token_version y revoca todas
las sesiones, incluida la actual. Después el cliente vuelve a login.

## CSRF CORS y proxy

CSRF sigue activo en todas las rutas unsafe, incluyendo login, refresh y logout;
tener Bearer no exceptúa una escritura. GET /api/v1/auth/csrf retorna token y
headerName=X-XSRF-TOKEN, con cookie XSRF-TOKEN legible, SameSite Strict y Secure
según configuración local/TLS. El handler valida el valor raw entregado por esa
respuesta, no un token incompatible con el header.

Resource Server agrega por defecto una exclusión CSRF para Bearer incluso al
configurar el repositorio. Se restablece explícitamente DEFAULT_CSRF_MATCHER en
un ObjectPostProcessor del CsrfFilter, usando la API pública de Security7.
AuthenticationIT verifica esta condición con un JWT real en una escritura sin CSRF;
un usuario simulado con WithMockUser no comprobaría esa exclusión implícita.

Después de login, refresh, logout y cambio de contraseña se borra la cookie CSRF
anterior. El frontend debe renovar GET/auth/csrf antes de la siguiente escritura;
el reintento tras refresh pasa por ese mismo cliente central. Nunca enviar un Bearer
expirado en las rutas públicas de autenticación. El flujo single-flight y la limpieza
de identidad pertenecen al único cliente HTTP frontend.

CORS usa lista explícita de orígenes y credenciales, sin wildcard; vacía por defecto
para mismo origen mediante Nginx/Vite proxy. Backend no se publica directamente.
Con forwarded headers, Nginx sobrescribe X-Forwarded-For con su peer real, limpia
Forwarded y fija Host/X-Forwarded-Host y protocolo; no se confía en cabeceras de IP
propuestas arbitrariamente por el cliente.

Referencia de la API utilizada: [CSRF de Spring Security](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)
y [NimbusJwtEncoder](https://docs.spring.io/spring-security/reference/api/java/org/springframework/security/oauth2/jwt/NimbusJwtEncoder.html).

## Limitación de login y auditoría

Cinco fallos por quince minutos para identificador normalizado+origen, con contador
persistente PostgreSQL y actualización atómica. Al iniciar sesión correctamente se
limpia ese contador. Otro bucket independiente limita100 intentos totales de la IP
por la misma ventana para no eludir el primer límite variando nombres de usuario.
Ambos umbrales y ventana son configurables en tuctuc.security. Los buckets contienen
solo SHA-256 de material con prefijo de tipo, dirección e identificador, sin contraseña.

La limitación por IP queda bajo la política de proxy documentada. Los NAT compartidos
pueden requerir ajustar el límite total; no se confunde con un WAF ni protección
distribuida de infraestructura. No se modifica seguridad para hacer pasar tests.

Auditoría solo metadatos: login exitoso, rotación, replay revocado, logout, alta/edición
o activación de cuenta y cambio de contraseña. No incluye cuerpos, hash de contraseña,
tokens, secretos, contenido de facturas ni credenciales. Cambios y auditoría usan la
misma transacción. Los recibos idempotentes V1 no almacenan payloads de contraseñas
ni respuestas con access tokens; autenticación usa su propio protocolo de sesión.

## Verificación y límites de entrega

AuthenticationIT prepara nueve casos con PostgreSQL16 real y MockMvc con filtros
reales: BCrypt/cookies, credenciales inválidas/throttle durable, CSRF, rotación/replay,
desactivación inmediata, cambio de contraseña/todas las sesiones, logout, firma y
expiración/roles, y creación ADMIN/último ADMIN. Su ejecución y resultado se registran
por el principal en IMPLEMENTATION_STATUS; no se afirman aprobados antes de ejecutarse.
Las pruebas de propiedad sobre flota y asignación corresponden a backend/QA integrados.

AWS S3 privado sigue como destino futuro de archivos; no se crean recursos ni utilizan
credenciales AWS en F1. TLS, roles PostgreSQL separados para ejecución/migraciones,
retención/purga de sesiones, mecanismos de recuperación de cuenta, monitorización y
operación pública requieren su verificación antes de producción. La interfaz no
presenta una autenticación ficticia o una función offline todavía no implementada.

## Permisos de cuotas de Fase 2

Todas las rutas /api/v1/cuotas requieren sesión válida; los servicios aplican rol,
propiedad y responsable. ADMIN/propietario autorizado operan pagos y correcciones;
piloto consulta únicamente su ámbito. Generación manual sólo ADMIN. Esquemas,
catálogos y exoneraciones tienen permisos específicos en PHASE2_CONTRACTS.
Simular no reserva saldo ni concede autorización al confirmar. Confirmación
revalida contexto dentro de la transacción y comparte idempotencia/auditoría F1.
Las pruebas cubren propietario ajeno, piloto, sesión anónima y reintentos.
El Clock del navegador financiero existe sólo en test; no se distribuye en JAR ni
expone endpoint para cambiar hora. QA utiliza cuenta y base separadas de la personal.