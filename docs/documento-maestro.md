# Documento maestro de Shiori

Empezado al aprobarse el cierre funcional de la etapa C (v1.0.80, revisión externa con 8,8/10). Ordena
en bloques lo que queda por hacer. **Esta numeración organiza los bloques, pero no sustituye ni elimina
los requisitos aprobados antes** (ver «Aprobado para fases posteriores» en `docs/hoja-de-ruta.md`).
Cada bloque necesita la autorización del usuario. Con «SHIORI — Autorización de inicio de M1 y anexos
complementarios» quedan autorizados, **en este orden**: la **fase previa a M1** (Anexo I: fluidez del
lector e integridad del progreso), **M1** (descargas automáticas) y **M1.1** (Anexo II: calendario,
publicaciones y notificaciones). M2 se autorizó después («Cierre funcional de M1.2 e inicio de M2», su
complemento y la autorización de cierre). M3 se autorizó con «Aprobación funcional de M2 e inicio de M3» y su cierre con «Aprobación de M3-5 y autorización
del cierre M3-6». M4 se autorizó con su especificación, los complementos C1–C9 y «Auditoría previa al cierre de M4». M5 (con
el cierre de M4.4 en el mismo ciclo) se autorizó completo, con su publicación final. M6 se autorizó con «Cierre de
M5.1 e inicio de M6» y su cierre con «Cierre de M6» (alternativa A: AniList descartado por sus condiciones; ver M6). M7 se autorizó completo, con su publicación final,
en la auditoría que aprueba M6.1. M8 (con la corrección M7.1) se autorizó completo, con su publicación final, en la
auditoría que acepta M7. **M9 y los siguientes no se empiezan hasta recibir la autorización expresa**, después de la revisión en el teléfono y de la auditoría externa. Los
requisitos no se reducen por los límites de uso; si algo queda pendiente o bloqueado, se documenta.

## Orden de los bloques

| Bloque | Contenido | Estado |
|---|---|---|
| Previa | Fluidez del lector e integridad del progreso (Anexo I) | **Autorizada** — ver `docs/fase-previa-m1.md` |
| M1 | Descargas automáticas por obra | **Implementado** — ver `docs/m1-descargas-automaticas.md` (pendiente de comprobar en el móvil) |
| M1.1 | Calendario, publicaciones y notificaciones (Anexo II) | **Implementado** (pendiente de comprobar en el móvil; `docs/m1-1-calendario.md`) |
| M2 | Lector avanzado (con el cierre funcional de M1.2 y su complemento) | **Implementado** (pendiente de comprobar en el móvil; `docs/m2-lector-avanzado.md`, matriz en `docs/m2-matriz-pruebas.md`) |
| M3 | Biblioteca avanzada, valoraciones y reseñas (con las correcciones iniciales de M2) | **Implementado** (pendiente de comprobar en el móvil; `docs/m3-biblioteca-avanzada.md`, matriz en `docs/m3-matriz-pruebas.md`) |
| M4 | Colecciones manuales e inteligentes, portadas, estado de publicación, autores (complementos C1–C9 y auditoría previa al cierre) | **Implementado** (pendiente de comprobar en el móvil; `docs/m4-colecciones-portadas-y-publicacion.md`, matriz en `docs/m4-matriz-cumplimiento.md`, guía en `docs/m4-checklist-telefono.md`) |
| M5 | Inicio, Explorar y Descubrir (con el cierre de M4.4) | **Implementado** (pendiente de comprobar en el móvil; matriz en `docs/m5-matriz-cumplimiento.md`, rendimiento en `docs/m5-rendimiento.md`). Descubrir, retirado en M5.1 |
| M5.1 | Corrección de M5: retirar Descubrir, cinco pestañas, iconos en la Biblioteca, panel MyAnimeList con tres operaciones y apertura de fichas | **Implementado** (pendiente de comprobar en el móvil; matriz en `docs/m5.1-matriz-cumplimiento.md`, rendimiento en `docs/m5.1-rendimiento.md`) |
| M6 | AniList (y corrección de la búsqueda manual de MyAnimeList) | **Evaluación de viabilidad completada; integración de AniList descartada** por las condiciones actuales del proveedor (`docs/m6-viabilidad-anilist.md`). Correcciones de MyAnimeList publicadas; cierre administrativo tras verificarlas en el teléfono |
| M7 | Estadísticas y objetivos de lectura (con el cierre de M6.1) | **Implementado** (pendiente de comprobar en el móvil; especificación y matriz en `docs/m7-especificacion.md`, rendimiento en `docs/m7-rendimiento.md`, revisión en `docs/m7-informe-plugins.md`) |
| M8 | Calendario y notificaciones avanzadas (con la corrección M7.1) | **Implementado** (pendiente de comprobar en el móvil; especificación y matriz en `docs/m8-especificacion.md`, rendimiento en `docs/m8-rendimiento.md`, revisión en `docs/m8-informe-plugins.md`) |
| M9 | Personalización (con la corrección M8.1) | **Implementado** (pendiente de comprobar en el móvil; especificación y matriz en `docs/m9-especificacion.md`, rendimiento en `docs/m9-rendimiento.md`, revisión en `docs/m9-informe-plugins.md`; correcciones de M8.1 en `docs/m81-correcciones.md`) |
| M10 | Bienvenida y centro de tutoriales | Adelantado en la revisión de la v1.0.89 (hecho para las funciones actuales); en adelante, al día según la regla permanente de mantenimiento (abajo) |
| M11 | Presentación pública en GitHub | Adelantado en la revisión de la v1.0.89 (README y guías); en adelante, mantenerlo al día |
| — | Auditoría final | — |

Forma de trabajo: un bloque cada vez, en cambios diferenciados, con sus pruebas, su documentación y una
compilación publicada propia. Al terminar un bloque se entrega: resumen de cambios, archivos
modificados, pruebas automáticas, Lint, compilación release, capturas de las funciones nuevas,
limitaciones y comprobaciones pendientes para el móvil; y se detiene el trabajo. Si el límite de uso
interrumpe un bloque, se deja documentado su estado real, sin dar por hecho lo que no se ha probado.

## Regla permanente: mantenimiento de tutoriales y documentación

Recibida con «SHIORI — Regla permanente de mantenimiento de tutoriales y documentación» (durante M3). Es
**obligatoria para M3 y para todos los bloques, correcciones y actualizaciones futuras**, y forma parte de los
criterios de aceptación de cada uno. No sustituye ni reduce ninguna especificación ya autorizada.

**1. Mantenimiento de tutoriales.** Todo cambio que afecte a la experiencia del usuario incluye la
actualización del centro de tutoriales:

| Cambio | Qué se hace en los tutoriales |
|---|---|
| Funcionalidad nueva | Se crea su tutorial. |
| Funcionalidad modificada | Se actualiza el tutorial existente. |
| Rediseño completo de una pantalla | Se rehace su tutorial y se sustituyen instrucciones y capturas obsoletas. |
| Funcionalidad eliminada | Se eliminan los tutoriales que queden obsoletos. |
| Controles que cambian de sitio | Se actualizan instrucciones, capturas y accesos directos. |
| Corrección interna sin cambios visibles | No se crean tutoriales innecesarios. |

Nunca se acumulan tutoriales duplicados de versiones antiguas de una misma funcionalidad: hay un tema por
funcionalidad, con lo que hace la última versión.

**2. Conservación del centro de tutoriales.** Se mantienen la organización por categorías, el buscador, el
acceso sin conexión, las capturas al día, los accesos directos que funcionan, el seguimiento de temas
completados y la compatibilidad con los temas visuales. Un retoque menor conserva el estado de completado.
Un rediseño sustancial se señala como actualizado y el usuario puede volver a consultarlo; nunca se reinicia
todo el progreso por una actualización.

Cómo se aplica en Shiori (desde M3): cada tema tiene una **revisión** (`revision`, 1 de serie, en
`Tutorials.kt`). Los retoques menores no la cambian. Un rediseño sustancial la sube y explica qué cambió
(`changes`, obligatorio en ese caso). Quien ya había completado el tema lo sigue teniendo completado (cuenta
en «Completados»), pero lo ve marcado como **«Actualizado»** —en su fila, en su categoría y en «Actualizados
desde que los completaste» al principio del centro—, con el aviso de lo que cambió dentro del tema. Al volver
a abrirlo deja de señalarse. La revisión vista de cada tema se guarda en `tutorials_revisions`, que va en
las copias de seguridad con los temas completados; una copia antigua sin ese dato no borra nada. Primer caso:
«Zoom» del lector (revisión 2, por «Quitar zoom» y el desplazamiento con zoom en los modos de páginas).

**3. Documentación pública.** El mismo criterio vale para el README de GitHub, el manual de usuario
(`docs/usuario/`), las capturas y la documentación pública. El historial de versiones se conserva como
registro histórico; los manuales describen siempre la última versión publicada.

**4. Criterio obligatorio de entrega.** Antes de publicar cualquier versión se comprueba:

- que las funcionalidades nuevas están documentadas (tutorial y manual);
- que los tutoriales existentes siguen siendo correctos;
- que no quedan instrucciones obsoletas;
- capturas, enlaces y accesos directos;
- el índice de búsqueda y los contadores de temas.

Comprobaciones automáticas que lo apoyan (`TutorialsTest`): contenido real en cada tema, nada sin
implementar presentado como disponible, capturas y accesos directos existentes, búsqueda local, progreso
con revisiones, y que el índice público `docs/usuario/tutoriales.md` coincide con la app (mismos temas,
títulos, resúmenes, orden y contadores). Las pruebas no sustituyen la revisión del contenido: se revisa a
mano en cada entrega. El centro de tutoriales evoluciona junto con Shiori, no es una colección de
instrucciones de versiones anteriores.

## Regla permanente: guía de comprobación y resumen de cambios en cada entrega

Recibida con «SHIORI — Aprobación de M3-5 y autorización del cierre M3-6». Se aplica a **todas las versiones
finales y actualizaciones futuras**, junto con la regla de tutoriales y documentación.

**1. Guía de comprobación en el teléfono** (`checklist-telefono.md`; en M3, `docs/m3-checklist-telefono.md`), aparte
del informe técnico. Cada comprobación lleva:

1. el nombre de la funcionalidad;
2. si es nueva, modificada o corregida;
3. su ubicación exacta en Shiori;
4. los pasos concretos;
5. el resultado esperado;
6. el resultado incorrecto que cuenta como fallo;
7. el tiempo aproximado o las condiciones necesarias;
8. espacio para marcar Correcto, Error o Pendiente, con observaciones.

Con capturas reales donde ayuden y sin frases genéricas. Se organiza en: **A. Prioritarias** (cortas, para
evaluar y autorizar el bloque siguiente), **B. Completas** (todo lo nuevo o modificado), **C. Regresión** y **D. Uso
prolongado** (fallos intermitentes, sesiones largas y publicaciones futuras). No se pide repetir lo que ya
prueban las pruebas automáticas. No se obliga a borrar datos importantes: para operaciones destructivas o
remotas se recomienda una obra de prueba y una copia previa. Nada modifica la cuenta de MyAnimeList sin
autorización del usuario: esos puntos se marcan como opcionales.

**2. Resumen de cambios** (en M3, `docs/m3-novedades.md`), comprensible para el usuario: funcionalidades añadidas,
modificadas, rediseños, errores corregidos, limitaciones conocidas, lo pendiente de comprobar y dónde están los
controles nuevos. Distingue lo nuevo de lo que ya existía y no se limita a nombres de archivos.

Se conserva en todos los bloques: identidad permanente, progreso sin conexión, restauración del
lector, precarga, gestión de proveedores, MyAnimeList, notificaciones, copias de seguridad, seguridad
y contención de extensiones, compatibilidad ABI, R8 y modo seguro. No se cambia nada aprobado sin una
causa justificada. Sin servidores de pago, root, Shizuku ni dependencias de aplicaciones externas.
Shiori sigue siendo una app para teléfonos Android. El nombre y el icono no cambian.

## M1 — Descargas automáticas por obra (autorizado; implementado)

Cómo se ha hecho, pruebas y comprobaciones pendientes: `docs/m1-descargas-automaticas.md`.

### Botón en la ficha

- Botón de descarga automática en la ficha de cada obra, junto a «Orden» y «Localizar capítulo
  actual». Dice claramente si está activada o desactivada: icono reconocible, color de estado y
  descripción accesible. No se confunde con la descarga manual de un capítulo.
- Se activa obra por obra. En una instalación nueva, ninguna obra la tiene activada.
- Al activarla por primera vez se informa de la modalidad configurada y se pide confirmación antes de
  empezar una descarga grande.

### Ajustes → Descargas automáticas

- Solo dos modalidades (sin «solo nuevos» ni «próximos 3/5/10/20»):
  - **Obra completa**: todos los capítulos de la historia compatibles disponibles y los que se
    publiquen.
  - **Capítulos pendientes**: los capítulos de la historia disponibles que aún no se han terminado, y
    los que se publiquen.
- La modalidad general se aplica a las obras con la descarga automática activada.
- «Solo Wi-Fi», activado por defecto; al desactivarlo se permiten datos móviles.
- Las preferencias se conservan al cerrar Shiori, reiniciar el teléfono y actualizar la app.

### Publicaciones nuevas

- Se usa el registro existente (`PublicationLog`, `publication_events`). Un capítulo nuevo de una obra
  con descarga automática entra en la cola, la detecte la revisión periódica, la actualización manual
  de la Biblioteca, Inicio, Calendario o la ficha.
- Tres consecuencias independientes: etiqueta «Nuevo», notificación y descarga automática. Un evento
  visto (p. ej. detectado al abrir la ficha) también descarga: no depende del estado PENDING de la
  notificación. Desactivar las notificaciones, abrir la ficha, consultar la publicación o quitar la
  notificación no impiden la descarga.
- Además de reaccionar a lo nuevo, se **reconcilia** lo pendiente al activar la función y al
  recuperarse las condiciones (conexión, espacio): los capítulos que ya existían también se descargan
  según la modalidad.

### Cola y condiciones

- Se reutiliza el sistema de descargas existente (sin una segunda arquitectura si no hace falta), con
  WorkManager y las restricciones de Android en segundo plano.
- Cola persistente que sobrevive al reinicio; concurrencia limitada; respeto de los límites de cada
  proveedor; reintentos acotados; pausa sin conexión y reanudación con una conexión permitida; pausa si
  falta espacio; sin duplicados; se conservan las descargas completas y el progreso.
- No se promete descarga instantánea: ocurre cuando Shiori detecta la novedad y puede ejecutar la tarea.
- Con «Solo Wi-Fi», si se pierde el Wi-Fi se pausan las descargas automáticas: nunca datos móviles sin
  permiso. No se descarga de proveedores que no lo permitan.

### Qué se descarga

- Solo capítulos de la adaptación ilustrada compatible y en el idioma que corresponde.
- Se excluyen avisos, comunicados, anuncios, reseñas, capítulos de novela (texto) identificados y
  duplicados. Capítulos partidos y especiales con su tratamiento de siempre: la deduplicación
  narrativa no impide descargar las partes de un capítulo partido. Un capítulo no cuenta como
  descargado si le faltan partes o imágenes.
- Se usa la fuente elegida por el usuario; nunca se cambia de proveedor en silencio. Si el usuario
  cambia de fuente, la cola se reevalúa sin mezclar traducciones ni ediciones.

### Pantalla de Descargas

- Las automáticas se ven en la pantalla de Descargas existente, con su estado: pendiente, descargando,
  pausada por conexión, pausada por espacio, completada o error. Se pueden consultar y cancelar.
- Desactivar la descarga automática de una obra cancela sus trabajos automáticos pendientes, conserva
  los archivos ya descargados y no toca las descargas manuales.
- Leer un capítulo no borra su descarga. Si el usuario borra a mano un capítulo descargado, no se
  vuelve a descargar de inmediato: queda **excluido** hasta que el usuario pida descargarlo otra vez.
- El progreso sigue compartido entre Biblioteca, Descargas e Historial. Las descargas permanentes se
  distinguen claramente de la caché temporal de la precarga.

### Copias de seguridad

- Incluyen las obras con descarga automática, la modalidad, la preferencia de conexión y las
  exclusiones manuales. Compatibles con las copias anteriores. Sin migraciones destructivas.
- No incluyen los archivos descargados (salvo una opción que lo habilite).
- Al restaurar, se avisa antes de empezar descargas grandes derivadas de las preferencias recuperadas.

### Pruebas de aceptación

Con datos de prueba controlados y fuentes autorizadas; nunca pruebas masivas contra proveedores reales.

1. Activar y desactivar por obra.
2. Descarga de obra completa.
3. Descarga de capítulos pendientes.
4. Publicación futura detectada.
5. Publicación detectada al abrir la ficha.
6. Notificaciones desactivadas con la descarga automática activa.
7. Reinicio de la app.
8. Recuperación de la conexión.
9. Pérdida del Wi-Fi.
10. Sin duplicados.
11. Falta de espacio.
12. Capítulos partidos.
13. Avisos y novelas excluidos.
14. Cancelación de las automáticas.
15. Las descargas manuales se conservan.
16. Borrado manual sin redescarga inmediata.
17. Preferencias restauradas desde una copia.

### Integración con la fase previa (Anexo I §9)

Orden de prioridad del trabajo con imágenes: 1) lo que se ve en el lector; 2) las siguientes páginas
del capítulo actual; 3) la precarga de capítulos siguientes; 4) las descargas automáticas en segundo
plano. Las descargas ceden el paso al lector, pero no se detienen. La modalidad «Capítulos pendientes»
depende de que los capítulos leídos queden registrados: si eso no estuviera resuelto, se documenta el
bloqueo antes de aprobarla. No hay modalidades «Solo capítulos nuevos» ni «Próximos capítulos»
(descartadas).

## M1.1 — Calendario, publicaciones y notificaciones (implementado, Anexo II)

Estado: implementado y probado automáticamente (30 pruebas de aceptación simuladas), con su **cierre
correctivo** (revisión de la v1.0.87: 25 pruebas de regresión y 5 de avisos, simuladas). Diseño,
decisiones y comprobaciones pendientes en el móvil: `docs/m1-1-calendario.md` (§16 para el cierre).
Pendiente de verificar en el dispositivo.

Problema de partida (56 obras en Biblioteca): en el Calendario salen obras ya finalizadas, terminadas de
leer, abandonadas o en «Plan para leer»; algunas activas salen como «Sin día fijo»; algunas
publicaciones avisan y otras no (una obra con el día bien puesto en el Calendario no avisó; otra avisó
pero sigue «Sin día fijo»). Se investigan esos casos sin suponer la causa. **Sin excepciones por título**:
la solución vale para todas las obras.

- **Tres estados separados**: publicación original, lectura personal y disponibilidad de la traducción.
- **Estado de publicación**: en publicación, finalizada, hiatus, entre temporadas, cancelada, pendiente
  de publicación o desconocida. Prioridad a MyAnimeList con identidad confirmada; fuentes oficiales y
  metadatos fiables; MangaDex complementario; arquitectura preparada para AniList (sin adelantar M6).
  Un fin de temporada no es el fin de la obra; meses sin capítulos no prueban que haya terminado. Se
  guarda la procedencia y la fecha de comprobación, y se puede corregir a mano.
- **Por estado personal** (predeterminado): Leyendo, sí; En pausa, sí y configurable; Plan para leer,
  no (ajuste para incluirlo, desactivado por defecto); Terminado y Abandonado, excluidos. Cambia al
  cambiar el estado. Nunca se borran obras, historial, progreso, valoraciones, descargas ni
  vinculaciones, ni se cambia MyAnimeList por excluir una obra del Calendario.
- **Finalizadas**: sin seguimiento si la traducción está completa (cobertura narrativa, adaptación,
  idioma, edición, capítulos partidos, extras, faltantes; no solo el número más alto). Con traducción
  pendiente se sigue si el estado personal lo permite. Sin pruebas suficientes, se conserva la duda.
- **Días de publicación**: los menos «Sin día fijo» posibles, con calendarios oficiales, fechas
  anunciadas, metadatos fiables, historial original y en español, fechas de los proveedores y
  configuración manual. Fuentes públicas y autorizadas, sin servidores de pago (comprobar condiciones y
  fiabilidad antes de añadir una API). Se distingue fecha original confirmada, de traducción
  confirmada, estimada, manual y desconocida. Nunca se inventan fechas.
- **Patrones** (local): semanal, quincenal, mensual, varios días por semana o irregular; de 4 a 8
  publicaciones fiables para uno semanal; una sola publicación no fija un día; fuera avisos, reseñas y
  duplicados; fecha real ≠ primera detección (menos confianza si solo hay detección); las importaciones
  masivas de capítulos antiguos no cuentan; zona horaria, medianoche y temporadas; se reevalúa.
- **Manual en la ficha**: automático o manual, uno o varios días, frecuencia, fecha de referencia,
  volver a automático; se muestra procedencia y confianza; lo manual manda sobre lo estimado pero no
  prueba que haya salido nada; va en las copias.
- **Calendario**: se distingue confirmada, estimada, disponible en español, pendiente, hiatus y
  desconocida (sección aparte, sin días inventados); motivos de inclusión, exclusión o falta de día; una
  fecha prevista no es un capítulo disponible; coherencia con Inicio y Biblioteca.
- **Fuentes vinculadas**: primero la fuente activa; si no hay novedad, las alternativas compatibles ya
  vinculadas (acotado: nunca cientos de extensiones por obra), con cachés, concurrencia, cancelación y
  reintentos acotados; sin cambiar de proveedor en silencio (se dice cuál lo tiene); sin novelas ni
  adaptaciones incompatibles; sin duplicados. Las descargas automáticas solo desde la fuente elegida.
- **Frecuencia inteligente**: el día previsto cada 1, 3 o 6 horas (configurable); los demás días, la
  habitual; hiatus, menos; finalizadas completas y excluidas, sin comprobaciones periódicas. Agrupado en
  el sistema que ya existe (ningún trabajo por obra), respetando Android y los proveedores, sin prometer
  horas exactas, con la actualización manual intacta.
- **Avisos que no llegan**: revisar PublicationEvent, PublicationLog, PublicationNotifier y
  LibraryUpdateWorker (detección, identidad, registro, estado anterior y personal, preferencias, permisos
  y canales, tareas retrasadas, entrega, deduplicación, supresión, fecha real y detección, manual frente
  a automática). Son independientes: detección, «Nuevo» hasta medianoche, notificación y descarga
  automática. Una fecha prevista no avisa por sí sola; toda publicación real y elegible puede avisar;
  abrir fichas o actualizar no pierde avisos pendientes; política clara si ya se está leyendo ese
  capítulo (sin perder el evento ni la descarga); no se sustituyen avisos de otras obras.
- **Diagnóstico por obra** (ficha o Calendario, copiable, sin credenciales): identidad, estados,
  inclusión y motivo, día y frecuencia, procedencia y confianza, última y próxima comprobación, fuentes
  consultadas y pendientes, último capítulo conocido y detectado, fecha real y detección, estado del
  evento, de la notificación, motivo de supresión y descarga automática.
- **Ajustes**: obras en pausa, Plan para leer (desactivado), fuentes alternativas, fechas estimadas,
  frecuencia del día previsto y avisos; se conservan al cerrar, reiniciar y actualizar.
- **Con M1**: excluir una obra del Calendario no borra descargas, no toca el progreso ni desactiva en
  silencio una descarga automática (se mantienen las comprobaciones mínimas para ella); se reutiliza el
  registro de publicaciones de la v1.0.80; sin peticiones duplicadas; la lectura va primero.
- **Copias**: configuración, preferencias, correcciones de estado, programaciones manuales, historial
  para los patrones y lo necesario para no repetir avisos; compatibles con las anteriores; restaurar no
  provoca una avalancha de avisos; sin migraciones destructivas.
- **30 pruebas de aceptación** (Anexo II §27), con datos controlados, separando simulaciones de pruebas
  reales: finalizada con traducción completa e incompleta, activa, hiatus, fin de temporada, Terminado,
  Abandonado, Plan para leer sin y con seguimiento, cambio de estado, patrón semanal, quincenal y
  mensual, cambio de día, publicación aislada, avisos y reseñas fuera del patrón, importación masiva,
  corrección manual, restauración, publicación prevista que no llega, original sin traducción, en la
  fuente activa, en una alternativa, duplicada entre proveedores, actualización manual, automática,
  aviso pendiente tras reiniciar, con descargas automáticas, con lectura larga, sin conexión, cambio de
  día y de zona horaria.

## M1.2 — Revisión de la v1.0.97: descargas, avisos de descarga y lector (implementado)

Autorizado como corrección antes de M2, con dos anexos en la misma compilación: Play Protect y la
auditoría integral del lector (P0, que sustituye al anexo de las páginas negras). Detalle, matriz de
requisitos B.1 → M1.2, pruebas y comprobaciones para el móvil: `docs/m1-2-descargas-y-lector.md`;
Play Protect: `docs/play-protect.md`.

- Descargas: hasta 3 imágenes a la vez (1 con el lector abierto), CBZ sin comprimir con CRC, menos
  escrituras, lista del siguiente capítulo por adelantado. Simulado: 46 → 97 capítulos/min.
- Un aviso por lote (silencioso, id fijo) con Pausar/Reanudar/Cancelar y resumen final; ajustes de avisos
  en Descargas (copias incluidas, canales propios). Sin servicio en primer plano ni permisos nuevos.
- Lector: páginas troceadas que se guardan ya troceadas, aviso de carga siempre visible, límite de 45 s
  con acciones; precarga que prepara las imágenes desde la primera imagen del capítulo y reaprovecha las
  ya guardadas cuando la lista caduca; diagnóstico integral.
- Actualizador: huella SHA-256 de GitHub, solo HTTPS, firma ilegible rechazada.
- Base de datos v20 (sin cambios). Implementado y probado automáticamente; **pendiente de verificar en
  el dispositivo**. Las páginas negras siguen abiertas hasta comprobarlo en el teléfono. Play Protect: no
  resuelto (no depende solo de la app). **M2 no empieza sin autorización.**

## M2 — Lector avanzado (implementado)

Autorizado con «SHIORI — Cierre funcional de M1.2 e inicio de M2», el complemento tras la auditoría de la
v1.0.120 y la autorización de cierre de M2. Detalle: `docs/m2-lector-avanzado.md`; matriz de las 36
pruebas con su nivel real: `docs/m2-matriz-pruebas.md`; medición antes/después: `docs/m2-rendimiento.md`.

- Descargas: un capítulo con imágenes que faltan nunca queda como descargado; queda «con error» con su
  motivo y páginas; reintentos automáticos espaciados y limitados (404 sin bucles); validación de las
  imágenes por su contenido y del CBZ completo. Base de datos v22.
- Lector: modo automático explicado (fuente, formato, idioma; nunca por título), doble página, ajuste de
  página, orientación, brillo, pantalla completa, zoom vertical hasta 3×, tarjeta de fin de capítulo y
  ajustes en tres niveles (solo ahora, obra, general) incluidos en las copias.
- Marcadores y notas de capítulo, locales, en las copias. Base de datos v23 (solo añade tablas).
- Tutoriales (122 temas), README y guías al día.
- Implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Siguen **abiertas**
  hasta comprobarlas en él: páginas negras, tirones en sesiones largas, capítulos que no quedan leídos,
  rendimiento real de la precarga y descargas automáticas de publicaciones futuras.
- **M3 no empieza sin autorización.**

## M3 — Biblioteca avanzada, valoraciones y reseñas (implementado)

Autorizado con «SHIORI — Aprobación funcional de M2 e inicio de M3» (con las correcciones iniciales de M2), las
aprobaciones de M3-4 y M3-5 y la autorización del cierre M3-6. Detalle: `docs/m3-biblioteca-avanzada.md`; matriz
de las 36 pruebas: `docs/m3-matriz-pruebas.md`; guía para el teléfono: `docs/m3-checklist-telefono.md`; resumen
para el usuario: `docs/m3-novedades.md`.

- Correcciones de M2: «Quitar zoom» en todos los modos, gestos con zoom en los modos de páginas, memoria al
  guardar lo bajado de un capítulo fallido, descargas fallidas de antes de M2, formatos de imagen por versión de
  Android.
- Biblioteca: recuentos por estado, búsqueda por títulos alternativos y alias, filtros combinables, orden en los
  dos sentidos recordado y en las copias, tarjetas con valoración, pendientes y descargas.
- Historial con «Leído» real, búsqueda y filtro; Resumen con datos de la Biblioteca y accesos a cada grupo.
- Valoraciones rápida y avanzada con pesos e historial de pesos (base de datos v24); reseñas con spoilers
  (base de datos v25). Locales y privadas.
- Quitar de Shiori, de MyAnimeList o de los dos, conservando los datos; borrar los datos personales solo con
  consentimiento aparte; protección frente a reimportaciones; todo en las copias.
- Decisiones confirmadas en la aprobación de M3-5: identidad permanente y vínculo con MyAnimeList conservados al
  borrar; spoilers que se vuelven a ocultar al salir de la ficha (también el título); eliminación múltiple solo
  local; restaurar una copia antigua puede devolver una obra a la Biblioteca sin pisar lo más reciente ni
  provocar descargas o sincronizaciones.
- Tutoriales (131 temas), README y manual al día.
- Implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Siguen **abiertas** hasta
  comprobarlas en él: páginas negras, tirones en sesiones largas, capítulos que no quedan leídos, rendimiento
  real de la precarga y descargas automáticas de publicaciones futuras.
- M4 se autorizó después (ver abajo).

## M4 — Colecciones, portadas, estado de publicación y autores

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Detalle en
`docs/m4-colecciones-portadas-y-publicacion.md`; resumen para el usuario en `docs/m4-novedades.md`; matriz en
`docs/m4-matriz-cumplimiento.md`; recorridos en emulador en `docs/m4-recorridos-emulador.md`; rendimiento en
`docs/m4-rendimiento.md`; guía para el teléfono en `docs/m4-checklist-telefono.md`.

- Colecciones manuales e inteligentes (condiciones, vista previa, exclusiones, orden, copias); base de datos v26
  (añade seis tablas y dos columnas de `mal_meta`; corregido en M4.1).
- Portadas que no se pierden, elegidas a mano o recuperadas sin cambiar la fuente de lectura.
- Estado de publicación en tarjetas, filtros, colecciones y Calendario; pendientes solo con capítulos narrativos.
- Complementos C1–C9: identificación multilingüe con MyAnimeList, «Revisar vinculaciones», «Volver a buscar
  coincidencias», portadas perdidas (Lector XD), zoom solo con dos dedos, cierre rápido de fichas, búsqueda y
  filtros por autor o dibujante, Calendario según el estado de publicación (C9 aprobado).
- Auditoría previa al cierre: revisión de código con Agent Skills y Ponytail, recorridos con Android CLI en un
  emulador, rendimiento M3/M4 y correcciones.
- Tutoriales (142 temas), README, manual y capturas al día.
- Siguen **abiertas** hasta comprobarlas en el teléfono: las de M1–M3 y las de larga duración de M4 (Calendario con
  publicaciones reales, portadas que se completan con los días, sesiones largas de lectura).
- **M5 no empieza sin autorización expresa**, después de la revisión en el teléfono y de la auditoría externa (se autorizó después: ver la sección M5).

## M4.1 — Actualización correctiva (auditoría externa de M4)

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Autorizada con
«Shiori — Auditoría externa de M4 y actualización correctiva M4.1». Base de datos v27 (`mal_identify` ampliada y
`work_tracking.scheduleChange`; sin borrar nada).

- Identificación con MyAnimeList por todos los títulos e idiomas, búsqueda progresiva, sin falsos negativos por
  búsquedas incompletas, conflictos sin pisar otra obra; botón MyAnimeList en la Biblioteca solo con cuenta, con
  panel de revisión y diagnóstico copiable (sin credenciales).
- Calendario: se conserva el ritmo demostrado, «finalizada» solo si lo dice un catálogo o el usuario; cambio de
  programación visible.
- Portadas buscadas con todos los títulos (sin depender de MyAnimeList), «Volver a buscar portadas» y motivos
  distinguidos en el selector.
- Editor de condiciones con tarjetas desplegables y «Añadir condición» arriba; «Añadir obras» en las manuales.
- Fichas que suben y bajan (240/200 ms) desde las listas.
- **Retirada** la búsqueda por autor o dibujante (Explorar, Biblioteca, colecciones, «Obras de…»). Los datos de
  autores se conservan; las colecciones con condición de autor la siguen aplicando. Candidata futura, **no en M5**.
- Créditos de la ficha como dato secundario, por función y sin repetidos.
- Copia previa a la migración al abrir la base de datos (fuera del hilo principal), con integridad comprobada y
  fallo distinguido de «no hacía falta».
- Tutoriales (140 temas) y documentación al día. La guía del teléfono y los informes de auditoría de M4.1 van solo
  en el paquete privado de entrega.

## M4.2 — Corrección de M4.1 (revisión en el teléfono de la v1.0.190)

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Sin cambios en la
base de datos (v27). Ninguna regla depende de títulos concretos ni de la biblioteca del usuario.

- Identificación con MyAnimeList: nombres alternativos de la descripción de la fuente en cualquier formato
  (etiquetas, listas, separadores, líneas en otros alfabetos), sin sinopsis, géneros ni autores; MangaDex en todos
  los idiomas y sin límite de títulos; MangaUpdates; puente al título original aceptado solo con autores
  coincidentes; búsquedas cortadas por palabra (64 caracteres) y con 50 resultados; «búsqueda incompleta» mientras
  quedan títulos o puentes por consultar; búsqueda manual y «Volver a buscar» sin caché.
- Un solo criterio de «vinculada» (Biblioteca, revisión, diagnóstico); reparación de vínculos de cuenta
  inequívocos; conflictos con obras quitadas: ver la otra, recuperarla, dejarlo o pasar la vinculación con
  confirmación (en ese momento no se envía nada a MyAnimeList; después se sincroniza como cualquier obra
  vinculada). Revisión de código de M4.2: reanudación sin repetir puentes, autores solo por nombre completo,
  « - » solo entre alfabetos distintos y sinopsis por idiomas excluidas.
- Pruebas de identificación de principio a fin (conjunto de control y reservado, datos ficticios): 0 vínculos
  erróneos.
- Botón MyAnimeList arriba a la derecha de la barra «Biblioteca».
- Calendario: un ritmo fiable y vivo conserva su día con el estado por confirmar; «Sin día fijo» con motivo, lo
  que falta y la próxima comprobación.
- Pestañas sin salto vertical (margen superior fijo por pestaña); fichas de 160/140 ms medidos.
- «Volver a buscar portadas» vuelve a pedir la ficha de la fuente y distingue «solo la actual», «ninguna» y «no se
  pudo recargar»; la portada elegida a mano no cambia.
- Tutoriales (141 temas) y documentación al día.

## M4.3 — Identificación multilingüe y regresiones de la v1.0.194

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Sin cambios en la
base de datos (v27). Ninguna regla depende de títulos concretos, identificadores fijos ni de la biblioteca del
usuario: las obras del usuario solo sirvieron como muestras de diagnóstico y quedan fuera del repositorio.

- Analizador de nombres alternativos: una lista larga (decenas de nombres en una línea, varios separadores,
  alfabetos mezclados) ya no se toma por una frase de la sinopsis por su longitud; se divide antes de validar cada
  nombre. Las protecciones de sinopsis, personajes, géneros y editorial siguen.
- Fichas: una ficha que solo traía el resultado básico de la búsqueda (o cuya conversión falló) ya no cuenta como
  leída; se vuelve a pedir antes de identificar. Motor de identificación 4: los «sin coincidencias» del motor
  anterior se pueden revisar de nuevo sin esperar a que caduquen; se conservan vínculos, elecciones y rechazos.
- Idioma de cada título con estado (seguro, probable, desconocido): solo ordena y explica, nunca descarta. Un
  título breve con un nombre propio y una palabra acentuada ya no se da por español.
- MyAnimeList: consulta escrita primero tal cual; varias páginas de resultados (2 en la búsqueda automática, 4 en
  la manual) y descartes desglosados (título distinto, formato, novela, adaptación, secuela o temporada, autor,
  rechazada por ti, evidencia insuficiente). Sin bajar los umbrales.
- Obras con solo títulos en español: si los catálogos no dan el original, la búsqueda que pides prueba como mucho
  3 extensiones más; sus nombres son pistas y lo que se halle así, igual que lo que solo apoyan los autores, queda
  **por confirmar**, nunca vinculado solo. MyAnimeList no busca por autor y la búsqueda pública por autor sigue
  retirada de Explorar.
- **Traducción local evaluada y descartada:** las bibliotecas gratuitas en el móvil (por ejemplo ML Kit) descargan
  modelos de terceros, que el proyecto no permite instalar solos, y una traducción literal rara vez coincide con
  el título oficial. En su lugar se usan los nombres de las fuentes, los catálogos y las pistas de otras
  extensiones.
- Diagnóstico de la operación actual (no el guardado): versión del motor, tipo de búsqueda, origen y estado de la
  ficha, nombres válidos y descartados, consultas, páginas y descartes; limpio de credenciales, cookies, correos
  y direcciones.
- Revisión global por etapas: espera de un minuto si MyAnimeList pide calma, hasta 2 pasadas más a las
  incompletas, «Reanudar»/«Empezar de nuevo» y un solo resumen con grupos plegables.
- Búsqueda manual: el buscador empieza con el título internacional u original y ofrece los demás nombres conocidos.
- Pestañas: cada una lleva su barra superior dentro de su pantalla (entra y sale con ella); Inicio sigue sin barra.
- Fichas abiertas desde la Biblioteca: el primer fotograma ya tiene la obra (antes, una rueda y la ficha entera a
  mitad de la animación). «Medición de apertura» en Información técnica para medirlo en el teléfono.
- Calendario: con 2 o 3 publicaciones, «Sin datos suficientes» (no irregular); los capítulos sin número no marcan
  el ritmo si hay al menos 3 numerados.
- Tutoriales (141 temas, 5 actualizados) y documentación al día.

## M4.4 — Vinculaciones con MyAnimeList fiables y apertura de fichas sin tirones

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Base de datos v28
(`MIGRATION_27_28` solo añade dos tablas: `work_title_refs` y `mal_history`). Ninguna regla depende de títulos
concretos, identificadores fijos ni de la biblioteca del usuario; las pruebas usan obras inventadas.

- **Procedencia de cada título** (biblioteca, cada fuente, cada ficha de MyAnimeList, alias del usuario). Al cambiar
  o retirar una vinculación se retiran los títulos, autores, catálogos y la portada automática que solo traía esa
  entrada; se conservan los alias, los títulos que también aporta una fuente, la portada elegida a mano, la lectura
  y la vinculación vigente. Los títulos de MyAnimeList no sirven de prueba para confirmar su propia vinculación.
- **Reparación de datos heredados** al abrir la versión nueva, repetible y sin duplicar: retira restos de
  vinculaciones anteriores sin tocar lo válido ni exigir reinstalar o volver a añadir obras.
- **Confianza:** un solo título igual sin nada más no basta; formato, país o autores contradictorios llevan a
  «por confirmar» aunque el título sea idéntico; un apellido compartido o las mismas letras en otro orden no son el
  mismo autor; una homónima débil en la primera página no detiene la búsqueda en las siguientes.
- **Gestionar una vinculación** desde la ficha: «Abrir en MyAnimeList», «Cambiar por otra» y «Esta no es mi obra»
  (retira la vinculación y lo suyo; no toca la lista de MyAnimeList, que se puede limpiar aparte con su propia
  confirmación).
- **Comprobar las vinculadas** (panel MAL; desde M5 «Comprobar vinculaciones existentes»): señala posibles errores (formato, país, autores, títulos, secuelas,
  número repetido) con lo guardado y solo consulta las que no tienen ficha; no cambia ninguna vinculación.
- **Propuestas persistentes:** «Sí, vincular», «No es esta», «Elegir otra», «Revisar después»; ya no se sustituyen
  solas a los pocos segundos (la identificación automática al abrir la ficha respeta la propuesta pendiente) y no se
  vincula una distinta de la que se mostró.
- **Sincronización inmediata** tras una vinculación automática segura o confirmada, con la sincronización automática
  activada y respetando «Añadir obras nuevas», lo que ya hay en tu lista y las obras que quitaste; cola guardada en
  el móvil, sin duplicados, nada a otra cuenta, nunca una propuesta sin confirmar.
- **Panel MAL** con «Más detalles» (por confirmar, pendientes, última sincronización, en tu lista, para revisar) e
  **historial técnico** por obra en el diagnóstico (últimos 12 pasos, sin datos de la cuenta).
- **Apertura de fichas:** «Medición de apertura» cuenta desde el toque y separa la subida de lo demás. La lista de
  capítulos que llega a mitad de la subida se pone al terminarla (como mucho 400 ms de espera), sin rueda durante la
  subida; la ya vista en la sesión está desde el primer fotograma. Comparación simulada en el
  paquete privado de entrega (no son medidas del teléfono).
- Analizador de nombres alternativos: una lista con separadores que termina en punto ya no se descarta entera.
- Privacidad: los títulos reales de la biblioteca del usuario que quedaban en pruebas y documentos se sustituyeron
  por obras inventadas (sin reescribir el historial de git).
- Tutoriales (143 temas: 2 nuevos y 5 actualizados) y documentación al día.
- Revisión independiente del código (Agent Skills): 4 hallazgos importantes y 8 menores. Corregidos los 4
  importantes (una sincronización completa en curso deshacía «Esta no es mi obra»; restaurar una copia antigua
  devolvía una vinculación rechazada; datos de catálogos obsoletos seguían usándose para buscar; la reparación
  borraba los autores de la vinculación vigente) y 6 menores, cada uno con su prueba (`MalReviewFixesM44Test`);
  2 menores documentados en `limitaciones.md`.

## M5 — Inicio, Explorar y Descubrir (con el cierre de M4.4)

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Sin cambios en la
base de datos (sigue en v28): lo nuevo se guarda en las preferencias y va en las copias de seguridad. Ninguna regla
depende de títulos concretos ni de la biblioteca del usuario; las pruebas usan obras inventadas. Matriz:
`docs/m5-matriz-cumplimiento.md`; rendimiento: `docs/m5-rendimiento.md`.

- **M5-1, cierre de M4.4.** La primera obra de «Leyendo» se abría a saltos porque cada apertura escribía en la base
  de datos durante la subida y la Biblioteca de debajo se recalculaba entera en el hilo de la pantalla. Ahora lo que
  la ficha apunta al abrirse se hace al terminar la subida, «marcar vistos» no escribe si no hay cambios, la
  Biblioteca prepara sus tarjetas fuera del hilo de la pantalla y la app lleva un perfil de referencia (Android compila de
  antemano su código). «Medición de apertura» dice qué tablas se escribieron durante la subida. Sin esperas
  artificiales ni excepciones por posición u obra; la subida y el cierre no cambian.
- **Panel MyAnimeList con dos operaciones:** «Buscar coincidencias (N pendientes)» (obras sin vincular) y
  «Comprobar vinculaciones existentes (N vinculadas)» (todas las vinculadas, sin filtros; nunca cambia una
  vinculación ni envía nada a tu lista), cada una con su progreso y su resultado. El aviso de sincronización dice
  lo que pasará según esté activada o no.
- Títulos nativos (coreano, japonés, chino) de menos de 4 caracteres ya no bastan solos para vincular.
- **Inicio:** «Empieza aquí» con la Biblioteca vacía (Explorar, Descubrir, Extensiones, Tutoriales); «Ver más» en
  Descubrimiento inteligente lleva a Descubrir.
- **Explorar:** su propia visualización (2, 3 o 4 columnas o lista) con un botón junto al buscador. Lo demás de §4.2
  ya existía y se comprobó (búsqueda y resultados que se conservan al volver, cancelación, fuentes lentas).
- **Descubrir (pestaña nueva):** recomendaciones calculadas en el móvil a partir de la Biblioteca (géneros, notas,
  estados, formatos y lecturas recientes), en grupos con su motivo; como mucho cuatro búsquedas en MangaDex por
  tanda, guardadas una hora; sin +18, sin obras propias ni ocultadas; «No me interesa» con «Deshacer»; «Tus gustos»
  (formatos y géneros, y la lista de obras ocultas); visualización propia. Sin servidores, cuentas ni IA externa.
- **Barra inferior de seis pestañas**; en pantallas de menos de 400 dp solo la elegida lleva su nombre.
- **Visualización por pantalla** (Biblioteca, Explorar, Descubrir) en Ajustes › Biblioteca › Visualización.
- Tutoriales (148 temas en 13 categorías: categoría Descubrir con 4 temas, 1 tema nuevo en Explorar y 4
  actualizados) y documentación al día.
- **Revisión independiente** (agent-skills, solo lectura): 10 hallazgos, 8 corregidos (búsqueda de la Biblioteca
  que perdía letras, consultas de Descubrir acotadas a 4 búsquedas y 40 comprobaciones, obras añadidas que dejan de
  salir, caché sin grupos fallidos, zona táctil, TalkBack, «Deshacer»), 2 que se dejan con motivo. Plugins:
  `docs/m5-informe-plugins.md`.
- **Compilación**: las ejecuciones 210 a 213 fallaron en GitHub (pruebas que contaban consultas de más o esperaban
  un estado anterior, y una cuadrícula que no mostraba las tarjetas nuevas con filtros, Historial y Resumen calculados
  fuera del hilo de la pantalla; ahora solo van fuera las tarjetas). La publicación válida es la v1.0.214.
- **Comprobaciones reales de M4.4 pendientes** (sin provocar vinculaciones incorrectas ni tocar obras importantes):
  propuestas que se quedan, sincronización inmediata tras vincular y limpieza completa de metadatos heredados.

## M5.1 — Corrección de M5

**Estado:** implementado y probado automáticamente; **pendiente de verificar en el teléfono**. Base de datos sin
cambios (v28) y sin migraciones destructivas; las copias de la v1.0.214 se siguen restaurando (los ajustes de
Descubrir que traigan se ignoran). Matriz: `docs/m5.1-matriz-cumplimiento.md`; rendimiento: `docs/m5.1-rendimiento.md`;
plugins: `docs/m5.1-informe-plugins.md`.

- **Descubrir queda descartado por decisión expresa del usuario. No debe trasladarse a una fase posterior ni volver
  a implementarse sin una nueva solicitud.** Se retiraron la pestaña, su pantalla y rutas, el motor de
  recomendaciones, «Tus gustos», «No me interesa»/«Deshacer», «Otras recomendaciones», sus preferencias (las que
  quedaban en el móvil se borran una vez), sus consultas, los accesos de Inicio, su visualización, sus tutoriales
  y sus recursos. Lo compartido con otras pantallas (búsqueda de MangaDex, visualización de Explorar) se conserva.
- **Aclaración (M6):** la sección «Descubrimiento inteligente» de **Inicio** (Para ti, Gemas ocultas, Recién llegadas, Sorpréndeme, con sus preferencias y datos de MangaDex) **se mantiene**: existe desde antes de M5 y no forma parte de lo retirado. Lo descartado en M5.1 es solo la **pestaña Descubrir** (sexta pestaña, con su motor de recomendaciones locales, «Tus gustos» y «No me interesa»).
- **Cinco pestañas abajo**, en el orden Inicio, Biblioteca, Explorar, Calendario y Ajustes, con las proporciones de
  antes de M5; quien dejó la app en Descubrir vuelve a Inicio.
- **Biblioteca con iconos arriba** (libro, carpeta, reloj, flecha de descarga y barras escalonadas), del mismo ancho,
  el tercero centrado, sin desplazamiento, iconos de 24 dp y zonas táctiles de al menos 48 dp; el elegido en el color
  de acento con su indicador; nombre al mantener pulsado y en TalkBack, con el estado de seleccionado; se mantiene el
  deslizamiento entre apartados.
- **Panel MyAnimeList con tres operaciones independientes**, más compacto: «N obras · N vinculadas · N pendientes» y,
  para cada operación, su título con recuento, «▸ Más detalles» plegado y su botón. **Vincular automáticamente** usa
  el motor de siempre y solo vincula lo seguro. **Buscar coincidencias** › «Revisar pendientes» lista las obras sin
  vincular con su motivo (Sin coincidencias, Información insuficiente, Coincidencia probable, Búsqueda incompleta,
  Conflicto de vinculación, Pendiente de revisión) y abre la búsqueda manual de la ficha (título, alternativos,
  texto libre, número o enlace), que ahora pide confirmación con la obra a la vista y «Abrir en MyAnimeList» antes de
  vincular. **Comprobar vinculaciones** nunca cambia números, quita obras ni toca la lista remota. Abrir la lista de
  pendientes no consulta MyAnimeList.
- **Apertura de fichas:** la medición separa lista local leída, lista preparada, ficha con lista, primera fila
  compuesta, primera fila visible (o «por debajo de la pantalla») y el origen de la portada; el capítulo actual no se
  busca al abrir. Los datos de la fuente que no cambian ya no se vuelven a escribir al abrir (provocaban que la
  Biblioteca de debajo se recalculara durante la subida). En pruebas simuladas no se reproduce el retraso del teléfono
  por el tamaño de la lista (10 a 2000 capítulos); la explicación más probable de los 930 ms es que la primera fila
  quedaba por debajo de la cabecera y se dibujaba al desplazar. Pendiente de confirmar con la nueva medición en el
  teléfono.

## M6 — AniList y corrección de la búsqueda manual de MyAnimeList

**Estado:** M6 — Evaluación de viabilidad completada. Integración de AniList descartada por las condiciones actuales del proveedor.

- Decisión del usuario (alternativa A, «Cierre de M6»): no se desarrolla, no se registra ninguna aplicación ni cuenta,
  no se pide autorización, no se usan intermediarios ni otros proveedores, y no hay credenciales, dependencias,
  consultas ni opciones de conexión de AniList. Se conservan las abstracciones internas útiles.
- M6 **no** figura como integración implementada ni como bloqueo indefinido. Se cierra administrativamente cuando las
  correcciones de MyAnimeList estén publicadas y verificadas en el teléfono.
- AniList solo se reconsidera con una nueva petición expresa si cambian sus condiciones. Por ahora no hay proveedor
  sustituto.

- **M6-0, viabilidad:**
  - La cláusula 5 de las condiciones de AniList prohíbe usar su API, con datos de cuentas y también de obras, en
    servicios de listas o seguimiento que compitan con el suyo.
  - El 17 de agosto de 2026 AniList retiró la vía de autorización a petición.
  - No se construye ninguna integración operativa, no se contacta con AniList y no se crea ninguna aplicación.
  - Se dejan documentadas las alternativas, un borrador opcional y la correspondencia de estados Shiori, MyAnimeList
    y AniList.
- **M6-1, búsqueda manual de MyAnimeList:**
  - «Buscar coincidencias» y «Volver a buscar coincidencias» ya no vinculan solas: una coincidencia segura queda
    «por confirmar» hasta que eliges un resultado y confirmas, y nada se sincroniza antes.
  - Mientras la búsqueda de una obra está abierta, la identificación automática de fondo y la revisión de la
    Biblioteca no la vinculan: la dejan propuesta.
  - Al confirmar, se respeta «Sincronizar sola». Antes, una vinculación hecha a mano se enviaba aunque estuviera
    desactivada.
  - «Vincular automáticamente» sigue vinculando lo seguro.
  - «Comprobar vinculaciones» no retira una vinculación cambiada mientras trabaja: la comprobación y la retirada de
    restos antiguos van en un solo paso, que no se cruza con vincular o sustituir (prueba de concurrencia). Repetirla
    no cambia nada más. Nunca cambia la vinculación vigente; los textos distinguen la limpieza interna de los cambios
    de vinculación, que siempre decides tú.
- **Sesión de MyAnimeList (cierre de M6):**
  - Varias peticiones rechazadas a la vez comparten una sola renovación de la sesión.
  - Un «espera» (429) o un tiempo agotado (408) al renovar ya no cierran la sesión; solo la cierra una renovación
    rechazada de verdad.
  - Una sincronización cortada por una sesión revocada se muestra como fallo, no como hecha, y no cuenta como «última
    sincronización».
  - Las sincronizaciones con obras que no se pudieron enviar lo dicen y esas obras siguen pendientes.
  - 10 situaciones probadas con MyAnimeList simulado (`MalSessionM6Test`).
  - Tras la revisión independiente (`docs/m6-informe-plugins.md`): una vinculación hecha a mano con «Sincronizar sola» y
    «Añadir obras nuevas» desactivadas llega a la lista al sincronizar (antes se marcaba como enviada sin enviarse); la
    sincronización se detiene si la sesión se cierra o cambia la cuenta a mitad; cerrar la sesión ya no reinicia
    «Sincronizar sola»; la retención de la búsqueda manual se suelta siempre al cerrar el diálogo; «Volver a buscar»
    vuelve a avisar del conflicto cuando el número ya es de otra obra; y el final de la reparación también va protegido.
- Base de datos sin cambios (v28).
- **M6.1 (corrección tras la auditoría de la v1.0.219):** estrictamente correctiva, sin funciones nuevas.
  - Con «Sincronizar sola» apagada, una vinculación a mano no se envía por ningún camino automático (envío de lo
    pendiente, WorkManager al volver la conexión, comprobación al abrir la app, envío agrupado de cambios de la obra,
    sincronización periódica): solo «Sincronizar ahora» o volver a activar «Sincronizar sola». Al pulsar «Sincronizar
    ahora» queda autorizada y, si falla sin conexión, se reintenta. Ajustes muestra aparte las que esperan.
  - La preferencia `manual_add` guarda obra, número, cuenta y tipo («espera»/«autorizada»), sin tablas ni migraciones;
    las entradas de la v1.0.219 se completan al leerlas. Quitar de la lista (también sin conexión), «Esta no es mi
    obra», cambiar o pasar el número, quitar la obra de Shiori o borrar sus datos la anulan: manda la última decisión.
  - Aislamiento de cuentas en el cliente de MyAnimeList: cada sesión tiene un número de generación; una petición o una
    renovación de una sesión anterior nunca se repite con las llaves de la nueva, ni la cierra, ni la sobrescribe.
  - Un 403 al renovar la sesión ya no la cierra (solo 400/401, RFC 6749 §5.2): la documentación pública de MyAnimeList
    no distingue una revocación de una denegación pasajera.
  - Los datos públicos y la portada tras vincular se piden fuera del cerrojo del identificador.
  - Una sincronización en la que fallan todas las obras intentadas ya no cuenta como hecha.
  - Prueba de interfaz real (Compose) del recorrido manual completo, con «Cancelar» y «Vincular» pulsados de verdad.
  - Detalle y pruebas: `docs/m6-matriz-cumplimiento.md` (sección M6.1) y `docs/myanimelist.md`.
- **Aclaración de M5.1:** «Descubrimiento inteligente» de Inicio se mantiene; solo se retiró la pestaña Descubrir.

## M7 — Estadísticas y objetivos de lectura (con el cierre de M6.1)

- **Cierre de M6.1:** la lista de MyAnimeList se lee después de autorizar los envíos manuales (antes, si esa primera
  lectura fallaba, lo autorizado se quedaba esperando); pruebas de la lectura inicial fallida y de «Sincronizar ahora»
  pulsado durante otra sincronización. Uso prolongado y servicio real: pendientes, documentados.
- **Dónde:** Biblioteca › Resumen, con un selector Resumen / Actividad / Objetivos. Se mantienen las cinco pestañas de
  abajo, los cinco iconos de la Biblioteca, la navegación y «Descubrimiento inteligente» de Inicio.
- **Resumen:** obras, terminadas, al día, pendientes, sin dato, descargas, valoradas y sin valorar, con reseña, con
  marcadores; capítulos leídos (cada uno una vez), tiempo con media diaria y semanal, días y rachas; origen de los
  capítulos; estados de lectura y de publicación, formatos, géneros y distribución de notas. Cada grupo abre la
  Biblioteca solo con esas obras y al volver se recuperan los filtros anteriores.
- **Actividad:** ocho periodos (también fechas elegidas) comparados con el periodo anterior equivalente, sin
  porcentajes engañosos; barras de capítulos o tiempo por día, semana o mes con su valor exacto (accesible); mapa de
  actividad; rachas; clasificaciones con las reglas de M3 (sin valorar fuera, nota principal, tamaño de la muestra).
- **Ficha:** «Tus estadísticas», plegada; se calcula al desplegarla, fuera del hilo principal.
- **Objetivos:** capítulos, minutos, días u obras; diario, semanal, mensual, anual o personalizado; crear, editar,
  pausar, reanudar, finalizar y eliminar (con confirmación, sin tocar datos de lectura); historial. Ninguno por
  defecto, sin notificaciones (M8).
- **Precisión:** cada capítulo leído sabe su origen (lector, a mano, MyAnimeList, copia, relectura, sin conexión);
  solo el lector cuenta como actividad de un día; el tiempo se reparte a medianoche con la zona del teléfono (cambio
  de horario de Chile y año nuevo incluidos); nada se duplica. Lo anterior a M7 se conserva sin inventar el reparto.
- **Base de datos v29:** columna `offline` en `chapter_reads` y tablas `reading_time_work`, `activity_events` y
  `reading_goals`; migración desde la v28 que solo añade. Las copias incluyen todo; las antiguas se restauran;
  restaurar dos veces no duplica.
- Todo local: sin cuentas, servidores, analíticas, AniList ni envío de estadísticas a MyAnimeList.

## M8 — Calendario y notificaciones avanzadas (con la corrección M7.1)

- **M7.1:** tiempo de lectura desde la última interacción y con reloj monotónico, guardado periódico; los saltos con
  la barra no cuentan; pausa de objetivos inmediata y finalizar conservando el resultado; los envíos a MyAnimeList
  usan la autorización vigente al pedir la sincronización.
- **Calendario:** «Otros» separa hiatus o pausa indefinida, entre temporadas, próxima temporada anunciada (fecha de
  regreso puesta a mano en la ficha, marcada como tuya), publicación irregular, sin datos suficientes, sin día fijo,
  estado por confirmar y pendientes de revisar. Las finalizadas o canceladas confirmadas siguen fuera, con todo lo
  demás intacto. La corrección manual manda.
- **Avisos con evidencia:** capítulos nuevos (agrupados por obra y revisión), traducidos pendientes (obra terminada,
  intermedios que faltaban, traducción completa), regresos, temporadas, finales y cancelaciones (solo con un catálogo
  de identidad confirmada; la primera observación solo se apunta; nunca por un tiempo sin capítulos), cambios de
  ritmo fiables (estimados, desactivados de serie), fuentes encontradas para obras sin fuente (solo se proponen) y
  recordatorios de objetivos (desactivados de serie, sin presión).
- **Historial (tabla `notices`):** campana en el Calendario; portada, tipo, fecha, capítulos, fuente, evidencia,
  leído/sin leer y por qué no salió en Android; filtros, marcar todo, borrar (sin tocar el progreso ni reenviar) y
  conservación de 30 a 365 días (máximo 5.000).
- **Entrega:** un único repartidor para todas las vías; individuales, agrupados o resumen diario; horas de silencio
  (también cruzando la medianoche, con la zona y los cambios de horario del teléfono); excepciones y silencio por
  obra; los capítulos ya leídos se quitan antes de salir; abrir la ficha no quita un aviso, leer el capítulo sí; sin
  avalanchas tras restaurar o migrar. Accesos directos a la ficha, el capítulo, Objetivos o una explicación.
- **Base de datos v30:** tabla `notices` y columnas `lastPub`, `gaps`, `returnDate`, `noticeMode` y `mutedUntil` en
  `work_tracking`; migración desde la v29 que solo añade. Las preferencias y excepciones van en las copias.
- Todo local: sin permisos nuevos, sin servidores ni cuentas, sin tareas nuevas por obra (reutiliza la revisión
  periódica; un temporizador único solo si hay avisos en espera o recordatorios activos).

## M10 — Bienvenida y centro de tutoriales (adelantado en la revisión de la v1.0.89)

**Estado:** hecho para todas las funciones actuales (detalle en `docs/revision-v1.0.89.md` §6):
bienvenida de primera instalación, acceso desde Inicio y Ajustes, 114 temas en 12 categorías (107 en la v1.0.89; 3 de Descargas en M1.2; 4 de borrado y recuperación en su cierre),
búsqueda, progreso, capturas reales y funcionamiento sin conexión. **Tarea futura:** mantener y
ampliar los tutoriales a la vez que cada función nueva (AniList, valoraciones, colecciones,
estadísticas… cuando se aprueben e implementen), sin describir nada que no exista.

Requisitos registrados originalmente:

- Objetivo: que alguien que nunca ha visto Shiori pueda usarla bien.
- Primera instalación: un mensaje de bienvenida que presenta el centro de tutoriales, con «Abrir» u
  «Omitir». No se repite al abrir, reiniciar ni actualizar.
- Acceso permanente desde Inicio y Ajustes.
- Por categorías, cada apartado se puede consultar por separado: primeros pasos y configuración;
  extensiones, fuentes y repositorios compatibles; búsqueda rápida, ampliada y exhaustiva; géneros,
  formatos y filtros; selector +18 y modos; Biblioteca, estados y vistas; agrupación y comparación de
  proveedores; vincular y cambiar de fuente; ordenar y localizar capítulos; lector, gestos y
  navegación; terminar capítulos; precarga y recuperación de errores; descargas manuales y automáticas;
  lectura sin conexión; MyAnimeList; Calendario y notificaciones; copias de seguridad y restauración;
  personalización; diagnóstico y solución de problemas; actualizaciones de Shiori. Más adelante:
  AniList, valoraciones, colecciones, estadísticas y lo demás que se apruebe (Descubrir se descartó en M5.1).
- Capturas reales, pasos uno a uno y accesos directos a las pantallas cuando se pueda. Funciona sin
  conexión. Se actualiza junto con las funciones.
- No se hace durante M1: se desarrolla poco a poco cuando se autorice.

## M11 — Presentación pública en GitHub (adelantado en la revisión de la v1.0.89)

**Estado:** README rediseñado con capturas reales (tema oscuro y rosa, obras ficticias), descarga
destacada, funciones, primeros pasos, galería y documentación; guías de usuario de tutoriales y hoja de
ruta pública (`docs/revision-v1.0.89.md` §7). **Sin hacer:** el apartado de fuentes recomendadas,
porque ningún repositorio se ha podido comprobar de forma verificable (se explica en el tutorial).
**Tarea futura:** mantener el README, las capturas y las guías al día con cada versión.

Requisitos registrados originalmente:

- GitHub como presentación oficial para usuarios nuevos. El README principal presenta: nombre Shiori,
  icono definitivo, descripción, funciones reales, capturas actuales, descarga de la última versión,
  instalación, primeros pasos, tutoriales, configuración de fuentes, preguntas frecuentes, privacidad
  e historial de versiones.
- La documentación técnica y las auditorías, separadas de lo dirigido a usuarios; se conservan todos
  los informes de auditoría.
- Un apartado de fuentes recomendadas por el creador, con idioma, compatibilidad, estabilidad y
  disponibilidad autorizada del contenido; sin presentarlo como garantía absoluta de seguridad. Nunca
  se instalan repositorios automáticamente.
- Nunca datos personales, tokens, claves privadas, archivos de firma ni la biblioteca del usuario: las
  capturas públicas con datos ficticios o anonimizados. El nombre y el icono no cambian.
- Se puede hacer una reorganización preliminar más adelante; no hace falta durante M1.
- Reorganización preliminar hecha en el cierre correctivo de M1.1 (README nuevo, guías en `docs/usuario/`,
  índice en `docs/README.md`, capturas con datos de ejemplo). Quedan para M11: tutoriales y el apartado
  de fuentes recomendadas por el creador (sin recomendar ninguna hasta comprobarla).

## Notas para revisiones futuras (de la aprobación de la v1.0.80)

- `ProviderEligibility`: mantener visibles las incompatibilidades o discrepancias detectadas aunque
  haya una confirmación manual o coincida el número de MyAnimeList.
- Una advertencia por cantidad de capítulos no es prueba definitiva de que una fuente sea la novela.
- MyAnimeList sin cuenta: los metadatos públicos no deben exigir cuenta; sin credenciales privadas ni
  servidores de pago; la app sigue funcionando si MyAnimeList no está disponible.
