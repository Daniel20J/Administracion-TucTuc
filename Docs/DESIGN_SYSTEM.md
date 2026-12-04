# Sistema de diseño TucTuc Manager

La Fase 0 establece los tokens, los componentes básicos y el contenedor responsive del producto. La Fase 1 incorpora autenticación, formularios y flota conectados. La sincronización corresponde a su fase posterior. No se incluyen métricas, usuarios ni operaciones simuladas.

## Ampliación visual de Fase 1

`styles/phase1.css` extiende los tokens existentes para login, navegación por rol,
tarjetas de registros, búsqueda y paginación, formularios, selectores remotos,
diálogos y cronologías. Las acciones administrativas se muestran por rol; el
backend mantiene la autorización efectiva. Los diálogos incluyen cierre y manejo
de foco; las operaciones muestran carga y errores reales. No se muestran saldos
ni indicadores financieros ficticios. La evidencia visual y sus límites se registran
en IMPLEMENTATION_STATUS y PHASE1_TESTING.

## Referencias revisadas

- `docs/referencias/capturas/imagen 1.png`: encabezado móvil con degradado, logo blanco sobre rojo, contenido compacto y tarjetas claras.
- `docs/referencias/capturas/imagen 2.png`: barra horizontal grafito, navegación superior, título azul petróleo, acción destacada roja, tarjetas blancas y bordes discretos. Las cifras mostradas en la referencia no son datos para producción.
- `docs/referencias/Guia_diseno_interfaz_PWA.docx`: concepto visual, paleta, tipografía, medidas, navegación, estados y accesibilidad.
- `docs/referencias/Sistema de Gestión de Cuotas y Seguimiento de Reparaciones Tuc Tuc.docx`: pantallas por rol y semántica de estados operativos, financieros y de revisión.
- `docs/referencias/reque.txt` y `docs/referencias/PROMPT-MAESTRO.md`, especialmente secciones 11 a 16 y 22.
- `AGENTS.md` y `PLANS.md` delimitan la Fase 0 y el stack obligatorio.

Los documentos Word se leyeron mediante extracción de su XML y ambas capturas se inspeccionaron visualmente. La guía declara que sus HEX y medidas son recomendaciones, no una extracción certificada del CSS de la referencia externa. Se adoptan como contrato interno por instrucción del prompt maestro. Las sugerencias Material UI, ASP.NET, TanStack Query y Zustand de la guía no sustituyen el stack acordado: React, TypeScript, Vite, CSS propio, Lucide React y backend Spring Boot.

## Identidad y tokens

`frontend/src/styles/tokens.css` centraliza el contrato visual. `frontend/src/styles/index.css` importa los tokens y define los estilos globales, los componentes y las reglas responsive. Se importa una vez desde `main.tsx` por el agente principal.

- Marca: TucTuc Manager y subtítulo GESTIÓN DE LÍNEAS. `TucTucMark` es un SVG propio de trazos blancos, compatible con la iconografía lineal, sobre un cuadrado rojo de 36 px y radio de 4 px. No se utilizan marcas de terceros.
- Navegación escritorio: grafito `#4B4C4E`; color principal `#032940`; secundario `#06586B`; acento `#00B3B5`; rojo corporativo `#EB0A1E`.
- Superficies: fondo `#F3F4F5`, tarjeta `#FFFFFF`, alternativa `#EDF2F5`, borde `#E0E2E5`.
- Texto: principal `#17242D`, secundario `#637580`, color deshabilitado de referencia `#8097A5`.
- Semántica: correcto `#409B45`, advertencia `#FF9000`, error `#E53935`, información `#2786C5`, neutral `#CACCC8`, categoría `#BA68C8`.
- Tipografía: Roboto, Arial, sans-serif. Texto 14 px, título 24 px, sección 18 px, tarjeta 16 px, KPI reservado 32 px. Se usan rem para respetar el tamaño base del navegador.
- Espacios: 4, 8, 12, 16, 24, 32, 48 y 64 px. Radios 2/4/8 px; el radio habitual es 4 px.
- Tarjeta: borde 1 px, padding 16 px, sombra `0 1px 3px rgba(0,0,0,.08)`.
- Encabezado y navegación inferior: 64 px. Entradas y botones: mínimo 44 px.

El texto pequeño de etiquetas semánticas utiliza variantes oscuras derivadas y fondos suaves para mantener legibilidad; los HEX de marca se conservan como tokens. No se coloca texto blanco sobre turquesa como acción principal. Los estados siempre incluyen texto visible, y el componente no infiere estados de dominio a partir del color.

Se adoptó `@fontsource/roboto` versión `5.3.0` como dependencia del frontend. `main.tsx` importa los subconjuntos latinos de pesos 400, 500, 600 y 700 para empaquetar y servir la fuente desde el propio proyecto, sin depender de un CDN al abrir la aplicación. Arial se conserva como fallback. El build emitió los ocho archivos `.woff`/`.woff2` correspondientes en `frontend/dist/assets/`, comprobados durante la revisión visual. La licencia SIL Open Font License 1.1 está conservada en `frontend/public/fonts/LICENSE-Roboto.txt` para su distribución por Vite. La disponibilidad offline del producto requiere además la estrategia PWA de su fase correspondiente; emitir fuentes locales no demuestra por sí mismo el funcionamiento sin conexión.

## Componentes implementados

Todos tienen exports nombrados, propiedades TypeScript y ninguna dependencia de servicios HTTP, autenticación o reglas financieras. Se pueden importar directamente desde cada archivo para mantener dependencias claras. `components/index.ts` también ofrece exports de conveniencia.

- `Button`: variantes `primary`, `secondary` y `danger`; icono Lucide opcional; comportamiento de botón nativo; `type="button"` por defecto. `loading` bloquea activaciones repetidas, comunica `aria-busy` y permite `loadingLabel`. El consumidor proporciona el manejador real o el envío de formulario. La confirmación de acciones destructivas corresponde a la pantalla que las ejecuta.
- `Card`: sección nombrada por su título; admite descripción, icono, acciones y nivel de encabezado 2 o 3 para conservar la jerarquía del documento.
- `FormField`: etiqueta visible, marca textual de obligatorio, asociación estable mediante `useId`, ayudas y errores enlazados con `aria-describedby`; conserva descripciones aportadas por el consumidor. El error activa `aria-invalid`. No reemplaza las validaciones del servidor.
- `StatusBadge`: texto y marca visual, con variantes `success`, `warning`, `error`, `info`, `neutral` y `category`. Las actualizaciones que necesiten anunciarse pueden recibir atributos ARIA del consumidor; una etiqueta estática no se convierte en una alerta.
- `EmptyState`: icono, título, explicación y acción opcional. No inventa registros ni presenta ceros como si provinieran del servidor.
- `AppShell`: identidad, encabezado, enlace para saltar al contenido y región principal enfocable. Recibe `navigation`, `activeHref` y `headerAside` opcionales. Los destinos se renderizan como enlaces nativos reales y el actual se identifica con `aria-current="page"`.

En Fase 0 `AppShell` funciona sin opciones de módulos; no genera enlaces vacíos ni acceso fingido a login, cuotas o taller. Solo debe recibir destinos existentes, autorizados por el backend cuando corresponda. El consumidor debería limitar a cinco los accesos primarios móviles y proveer el menú compacto de módulos secundarios en una fase posterior.

## Responsive y accesibilidad

- Desde 320 hasta 599 px: una columna, margen 16 px y encabezado con el degradado exacto petróleo a turquesa. Los KPI compactos de fases futuras podrán usar dos columnas solo con espacio suficiente.
- Desde 600 hasta 899 px: dos columnas en `.tt-grid`; margen 16 px y navegación inferior si existen destinos funcionales.
- Desde 900 px: barra grafito y navegación superior horizontal; margen 24 px. El contenedor central limita su ancho a 1488 px. Las clases de grid son una base de dos columnas; cada pantalla futura decide si necesita tres o cuatro según su contenido.
- La navegación inferior reserva espacio y respeta `safe-area-inset-bottom`. No tapa el contenido. La navegación extensa conserva desplazamiento dentro del contenedor; no fuerza el ancho de la página.
- Foco visible de 3 px, objetivos táctiles mínimos de 44 px, etiquetas y nombres de regiones presentes, iconos decorativos con `aria-hidden`, separación de semántica y color y animaciones reducidas con `prefers-reduced-motion`.
- El logo es estático, no un enlace engañoso. Las tarjetas no son controles interactivos a menos que incluyan acciones explícitas.

No se instala sidebar permanente, framework CSS, tema oscuro, glassmorphism, neumorphism ni sombras decorativas. La navegación secundaria, menú de perfil, notificaciones y breadcrumb conectado a rutas se incorporarán al existir pantallas reales.

## Contrato para la pantalla de fundamentos

El principal puede integrar `AppShell`, `Card`, `Button`, `StatusBadge` y `EmptyState` con una consulta real al endpoint operativo acordado. El estado inicial debe decir que aún no se ha consultado el servicio. Solo una respuesta comprobada puede mostrar el servicio disponible; errores y carga tienen sus propios textos. No se confunde conectividad del navegador con disponibilidad del backend ni con sincronización persistida.

No se muestran los valores de ejemplo de las capturas, pagos, datos de flota ni botones de registro en esta fase. La interfaz informa el alcance disponible sin implementar funciones de Fase 1.

## Verificación y pendientes

El principal ejecutó correctamente el build estricto y las ocho pruebas Vitest del frontend. Cinco pertenecen a `frontend/src/components/foundations.test.tsx`: relaciones accesibles del campo; bloqueo de botón durante carga; nombre accesible de tarjeta; ausencia de navegación ficticia y enlace de salto; destino actual de navegación. La primera ejecución detectó que el nombre accesible del campo concatenaba los nodos de la etiqueta sin el espacio esperado. Se corrigió `FormField` para emitir un único nodo de texto con el nombre completo; se conservó la prueba y pasó al repetirla.

Se revisaron los componentes conforme a la habilidad `react-best-practices`: tipos sin `any`, hooks incondicionales, IDs estables, sin efectos ni listeners innecesarios, sin peticiones duplicadas ni decisiones financieras en presentación. El CSS sigue la instrucción del proyecto de no usar Tailwind ni bibliotecas de componentes.

La compilación TypeScript del principal pasó con `strict`, `noUncheckedIndexedAccess` y `exactOptionalPropertyTypes`. Los componentes propios reciben sus propiedades opcionales omitidas o con valores concretos; los atributos nativos y ARIA conservan los tipos de React, que permiten `undefined` cuando corresponde.

### Evidencia visual de Fase 0

El principal ejecutó ocho casos responsive de Playwright sobre la aplicación compilada, servida mediante preview en el puerto 4173 y Microsoft Edge. Pasaron en 320×800, 360×800, 390×844, 768×1024, 1024×768, 1366×768, 1440×900 y 1920×1080. Cada caso comprueba que el botón de consulta existe y es visible, que el ancho del documento no excede el viewport y, desde 900 px, que el fondo del encabezado es grafito. Las capturas de página completa se guardaron en `frontend/test-results/foundations-fundamentos-legibles-a-{ancho}×{alto}/fundamentos-{ancho}.png`.

El agente `ui_ux` abrió e inspeccionó las ocho imágenes individualmente y las comparó con el lenguaje visual de las dos capturas de referencia. Resultado:

- 320×800: título, descripciones y estado vacío se distribuyen en varias líneas sin recortes; botón completo y tarjetas dentro de los márgenes de 16 px. El contenido mantiene una columna.
- 360×800 y 390×844: identidad legible, encabezado degradado, una columna y separación uniforme entre tarjetas. Las variaciones de altura responden al ajuste natural del texto.
- 768×1024: dos columnas, encabezado degradado y margen de 16 px; títulos y descripción conservan jerarquía y no se solapan.
- 1024×768, 1366×768 y 1440×900: encabezado grafito, márgenes de 24 px, dos tarjetas alineadas, borde fino, sombra suave y tipografía compacta. No se observan superposiciones ni cortes.
- 1920×1080: el contenedor se centra y conserva su límite de ancho; logo, título y tarjetas mantienen la misma alineación. El espacio restante corresponde al alcance reducido de la pantalla de fundamentos, sin rellenarlo con datos ficticios.

El resultado preserva grafito/petróleo/turquesa, marca blanca sobre rojo, fondo gris, tarjetas blancas y radios discretos del prototipo. No reproduce el dashboard operativo ni las cifras de ejemplo de las referencias porque todavía no existen módulos de negocio. No se detectaron hallazgos visuales críticos que exigieran modificar los componentes.

Ninguna captura muestra un control con foco activo; por tanto, estas imágenes no verifican navegación por teclado ni la apariencia real del foco. Las pruebas semánticas comprueban nombres y relaciones accesibles, pero no reemplazan revisión con lector de pantalla, zoom de 200–400 %, estados de error/carga en todos los tamaños, alto contraste, movimiento reducido ni dispositivos físicos con áreas seguras. No se afirma comparación pixel a pixel ni cumplimiento WCAG exhaustivo.

Quedan fuera de esta entrega: formularios operativos, tablas con datos, gráficos, calendarios, modales transaccionales, login y permisos por rol, persistencia offline, notificaciones e instalación PWA. Son trabajo de sus fases, no componentes simulados para producción. El empaquetado local de Roboto ya fue comprobado en los archivos emitidos por el build.

## Componentes integrados en Fases 1 y 2

El alcance anterior describe la entrega histórica de fundamentos. La aplicación
actual incorpora login, formularios y selectores remotos accesibles, diálogos de
confirmación, tablas paginadas, calendario de cuotas y vistas financieras con API.
El calendario combina texto, símbolos y color para distinguir pendiente, parcial,
entregada y exonerada. Días sin cuota no aparentan deuda; el mes y fecha actuales
proceden del servidor. Original, exigible, dispensado, pagado y saldo se distinguen.
Las operaciones monetarias muestran vista previa cuando corresponde, motivo en
correcciones y confirmación expresa en reversión completa. Piloto sólo consulta.
La evidencia visual y sus límites se registran en PHASE2_TESTING. No se afirma
verificación exhaustiva WCAG ni se habilita offline o instalación PWA todavía.