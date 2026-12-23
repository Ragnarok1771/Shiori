# M8 — Calendario y notificaciones avanzadas: especificación

Escrita antes de programar, como pide la autorización de M8 (§2). Al final, la matriz de aceptación relaciona
cada escenario con su prueba. La columna «Resultado» se rellena al cerrar M8.

## 1. Lo que ya había (inventario de M1.1 y M4)

| Pieza | Dónde | Qué hace | Qué le faltaba para M8 |
|---|---|---|---|
| Seguimiento por obra (`work_tracking`) | `data/calendar/Tracking.kt`, `PublicationTracker.kt` | Separa estado editorial (`PubStatus`), traducción (`TranslationState`) y lectura personal. Corrección manual con prioridad. Ritmo estimado con confianza y procedencia. | No recuerda el estado anterior: no puede avisar de un cambio. No guarda fechas de regreso. |
| Resolución del estado | `PubStatusResolver` | Manual > catálogos con identidad confirmada (MyAnimeList, MangaUpdates, MangaDex) > fuente de lectura. Si se contradicen, «Por confirmar». | Nada. Se reutiliza tal cual. |
| Política del Calendario | `TrackingPolicy` | Las terminadas o canceladas confirmadas no salen en el Calendario ni en «Otros». Si falta traducción, se siguen buscando capítulos una vez al día. | Nada. Se conserva. |
| Registro de capítulos detectados (`publication_events`) | `data/update/PublicationLog.kt` | Uno por obra y capítulo de la historia (`NarrativeKey`), venga de la revisión periódica, la manual, la ficha o la recuperación de conexión. Estados PENDING, DELIVERED, SEEN y SKIPPED. Restaurar una copia no repite avisos. Abrir la ficha no quita lo pendiente; leer el capítulo sí. | Solo apunta capítulos **posteriores** al último conocido: los intermedios que faltaban no se detectaban. No hay historial visible ni leído/pendiente. |
| Avisos de Android | `PublicationNotifier` | Un aviso por obra, agrupados bajo un resumen. Si los avisos están desactivados o sin permiso, lo pendiente se marca como no avisado (no se acumula). | Un solo tipo de aviso. Sin horas de silencio ni resumen diario. Al tocarlo solo abría la app. |
| Revisión en segundo plano | `LibraryUpdateWorker` | Una única tarea periódica (cada hora) que revisa solo las obras a las que les toca. | Nada. Se reutiliza; M8 no añade ninguna tarea por obra. |

## 2. Decisiones de diseño

### 2.1 Un único motor y un único registro

- Los capítulos siguen detectándose **solo** en `PublicationLog.record` (todas las vías pasan por ahí). M8 no
  añade otro motor de detección ni otra consulta a los proveedores.
- Los cambios editoriales se detectan comparando el estado resuelto (el mismo `PubStatusResolver`) con el último
  observado, en una pasada sobre lo ya guardado: sin peticiones de red y sin una consulta por obra.
- Todo aviso entra en **un** historial nuevo (`notices`), que es lo que lee el centro de notificaciones.

### 2.2 Datos nuevos (migración 29 → 30, solo añade)

Con copia previa automática, como todas las migraciones. No cambia ni borra ningún dato.

- Tabla `notices` (el historial): tipo, obra, título, texto, capítulos, procedencia, evidencia (confirmada,
  observada o estimada), fecha, leído, y si se mostró en Android, espera (horas de silencio o resumen diario) o no
  se mostró y por qué. Es imprescindible: el centro debe enseñar avisos que ya no están en Android, de tipos que
  `publication_events` (solo capítulos) no puede guardar, y con su estado leído o pendiente.
- `work_tracking`: `lastPub` (último estado editorial observado y su procedencia, para detectar cambios), `gaps`
  (capítulos que faltaban en medio, con la fuente activa en que se vieron), `returnDate` (fecha de regreso
  anunciada, puesta a mano), `noticeMode` y `mutedUntil` (excepciones y silencio por obra).
- `publication_events.kind`: vacío = capítulo nuevo; `GAP` = capítulo intermedio que faltaba.

Las preferencias generales van en el almacén de ajustes que ya existía (sin migración). La de «Avisar de
capítulos nuevos» se conserva con su valor.

### 2.3 Tipos de aviso

| Tipo | Cuándo | Evidencia | De serie |
|---|---|---|---|
| Capítulos nuevos | Capítulos posteriores al último conocido en la fuente elegida (o en otra vinculada, diciéndolo). | Observada | Activado (como antes) |
| Capítulos traducidos pendientes | Capítulos nuevos de una obra cuyo original ya terminó (confirmado), capítulos intermedios que faltaban y traducción completa comprobada. | Observada | Activado |
| Regresos de hiatus | El estado confirmado pasa de hiatus o pausa indefinida a «En publicación». | Confirmada | Activado |
| Nuevas temporadas | El estado confirmado pasa de «Entre temporadas» a «En publicación». | Confirmada | Activado |
| Finalizaciones y cancelaciones | El estado confirmado pasa a «Finalizada» o «Cancelada». | Confirmada | Activado |
| Cambios de programación | El ritmo estimado cambia de días con confianza alta (antes media o alta). | Estimada | Desactivado |
| Nuevas fuentes encontradas | El seguimiento opcional de obras «Sin fuente» encuentra una fuente comprobada. | Observada | Desactivado (y el seguimiento también) |
| Recordatorios de objetivos | A la hora elegida, si un objetivo activo aún no se ha cumplido en su periodo. | — | Desactivado |

Reglas que evitan avisos falsos:

- «Confirmada» solo es un catálogo con la identidad confirmada (MyAnimeList, MangaUpdates o MangaDex). Lo que
  diga solo una extensión, catálogos en desacuerdo o una corrección tuya no avisan (la corrección la hiciste tú).
- Un periodo largo sin capítulos **nunca** se convierte en hiatus ni en cancelación.
- Capítulos nuevos de una obra en hiatus: es un aviso de capítulos, no de regreso. El texto dice que el catálogo
  sigue diciendo hiatus y que puede ser una traducción atrasada. El estado no cambia.
- Una tanda de capítulos antiguos (detectados de golpe o ya conocidos) no es un regreso ni una temporada nueva.
- La primera vez que se observa el estado de una obra (tras actualizar, restaurar o añadirla) solo se apunta:
  no avisa. Por eso una restauración o una migración no provoca una avalancha.
- No hay ningún catálogo integrado que publique fechas oficiales de regreso. La fecha se puede poner a mano en
  la ficha y se muestra como «anunciada (puesta por ti)». No se avisa de algo que escribiste tú.

### 2.4 Entrega

- **Individual** (de serie, lo de antes): un aviso de Android por obra y tipo; los capítulos de una obra en la
  misma revisión van juntos («Hay 5 capítulos nuevos disponibles», con los números al desplegar).
- **Agrupada**: un solo aviso con todo lo de esa revisión («Novedades en 3 obras»). Al tocarlo se abre el centro.
- **Resumen diario**: los avisos esperan y sale uno solo a partir de la hora elegida.
- **Horas de silencio** (desactivadas de serie): se siguen revisando capítulos y haciendo las descargas
  autorizadas, pero los avisos esperan. Al terminar el intervalo salen agrupados. Se descarta lo que ya no sirve
  (capítulos que leíste mientras tanto). El intervalo puede cruzar la medianoche. Se calcula con la hora local
  del teléfono, también en los cambios de horario de Chile.
- Una única tarea puntual («entregar avisos en espera») se programa solo cuando hay algo esperando, resumen
  diario o recordatorios activados. Android puede retrasarla: no se promete una hora exacta.
- Sin permiso de Android, o con el tipo desactivado o la obra silenciada, el aviso queda en el historial con el
  motivo. Nunca se acumula para salir de golpe después.

### 2.5 Duplicados (prioritario)

- Un capítulo es uno por obra y capítulo de la historia (`workId|chapterKey`): da igual qué vía lo detecte, en
  qué fuente o con qué traducción. Los duplicados entre fuentes y las partes del mismo capítulo no repiten aviso.
- Un aviso de capítulos sale de los pendientes de `publication_events`, que pasan a avisados en la misma
  operación (con un cerrojo). Ninguna vía los vuelve a dejar pendientes.
- Los cambios editoriales se apuntan con el estado nuevo (`lastPub`): el mismo cambio no avisa dos veces.
- Borrar un aviso del historial no cambia el progreso ni lo vuelve a enviar: la protección contra duplicados no
  depende del historial.
- Abrir la ficha no quita un aviso pendiente ni lo marca como leído. Leer el capítulo sí lo descarta si aún no
  había salido (horas de silencio o resumen).
- Restaurar una copia (una o varias veces) no avisa de nada antiguo. El historial de avisos no va en las copias.
- Cambio de fuente (a mano o al encontrar una): los capítulos intermedios se comparan solo con la misma fuente,
  así que cambiar de fuente no hace parecer «intermedios» los capítulos de la nueva.

### 2.6 Accesos directos

| Aviso | Al tocarlo | Si ya no existe |
|---|---|---|
| Capítulos | Ficha de la obra. Botón «Leer» (en Android y en el centro): el primer capítulo nuevo. | Si el capítulo ya no está en la fuente, se abre la ficha y se explica. Si la obra ya no está en la Biblioteca, el centro lo explica y ofrece buscarla en Explorar. |
| Regreso, temporada, finalización, cancelación, programación | Ficha › Publicación (estado y procedencia). | Igual que arriba. |
| Fuente encontrada | Ficha, donde se ven las coincidencias y se elige (nunca se cambia sola). | Si ya tiene fuente, la ficha lo dice. |
| Objetivo | Biblioteca › Resumen › Objetivos. | Si se borró el objetivo, el centro lo explica. |

Funciona con Shiori abierta, en segundo plano o cerrada: el aviso abre la actividad principal con el número del
aviso y la app decide adónde ir.

### 2.7 Obras sin fuente (seguimiento opcional)

- Desactivado de serie (Ajustes › Calendario y avisos).
- En la revisión en segundo plano, como mucho **una** obra «Sin fuente» por vuelta y cada obra como mucho una vez
  por semana. Usa la misma búsqueda multilingüe y comprobada de «Buscar fuente» (títulos de todos los idiomas,
  mismos autores y país, con capítulos), con las extensiones instaladas y habilitadas y MangaDex solo si tu
  prioridad lo permite («Solo extensiones» lo excluye).
- Si encuentra una fuente comprobada, la **propone** en la ficha y avisa. Nunca la asigna sola ni propone una
  dudosa. La misma propuesta no avisa dos veces.

### 2.8 Recordatorios de objetivos

- Desactivados de serie. Frecuencia: una vez al día o una vez a la semana (lunes), a la hora elegida.
- Solo objetivos activos que aún no se han cumplido en su periodo. Nunca los cumplidos, en pausa, finalizados o
  borrados. Texto neutro («Llevas 3 de 5 capítulos esta semana»), sin rachas perdidas ni penalizaciones.
- Los objetivos funcionan igual con los recordatorios apagados.

### 2.9 Calendario

Se conserva su estructura. «Otros» separa ahora:

- En hiatus o pausa indefinida.
- Entre temporadas.
- Próxima temporada anunciada (con la fecha; también sale ese día en el Calendario con la marca «Anunciada»).
- Publicación irregular.
- Sin día fijo.
- Sin datos suficientes.
- Estado por confirmar.
- Pendientes de revisar.

Las finalizadas y canceladas confirmadas siguen fuera, con todo lo suyo intacto en la Biblioteca (historial,
progreso, estadísticas, valoraciones, reseñas, marcadores, colecciones y descargas), y siguen buscando
traducciones pendientes y descargándolas según tus preferencias.

### 2.10 Conservación del historial

De serie, 90 días (se puede elegir 30, 90, 180 o 365), con un máximo de 5.000 avisos. Se limpia en la revisión
en segundo plano. Borrar avisos no toca nada más.

### 2.11 Privacidad y batería

Todo local. Sin servidores, cuentas, analítica ni permisos nuevos (el de notificaciones ya existía). No se tocan
los ajustes del teléfono. Ninguna tarea por obra: la revisión periódica de siempre y, solo cuando hace falta, una
tarea puntual sin red para entregar lo que espera.

## 3. Matriz de aceptación

Leyenda de «Tipo»: **A** = prueba automática (Robolectric, base de datos real en memoria); **S** = simulación
(datos ficticios, proveedores falsos); **E** = emulador (CI); **T** = pendiente en el teléfono.

| # | Escenario | Qué se comprueba | Prueba | Tipo | Resultado |
|---|---|---|---|---|---|
| 1 | Publicación semanal regular | Sale en su día con su marca; el capítulo avisa una vez. | `NoticesM8Test`.s01; `CalendarEligibilityM4Test`.e01 | Unitaria (Robolectric) | Pasa |
| 2 | Obra sin día fijo | Va a «Publicación irregular» o «Sin día fijo», sin fecha inventada. | `CalendarM41Test`.m42_noDayExplainsWhatIsMissing (grupos «Publicación irregular» y «Sin día fijo») | Unitaria (Robolectric) | Pasa |
| 3 | Información insuficiente | Va a «Sin datos suficientes». | `CalendarM41Test`.m42_noDayExplainsWhatIsMissing (grupo «Sin datos suficientes») | Unitaria (Robolectric) | Pasa |
| 4 | Catálogos contradictorios | «Estado por confirmar»; ningún aviso editorial. | `NoticesM8Test`.s04; `CalendarEligibilityM4Test`.e07, e08 | Unitaria (Robolectric) | Pasa |
| 5 | Obra en hiatus | «En hiatus o pausa indefinida»; capítulos nuevos avisan como capítulos, sin cambiar el estado. | `NoticesM8Test`.s05; `CalendarEligibilityM4Test`.e02 | Unitaria (Robolectric) | Pasa |
| 6 | Regreso confirmado de hiatus | Un aviso de regreso (confirmado), una sola vez. | `NoticesM8Test`.s06_s07_s10_s11 y s06_returnIsNotifiedOnce… (integración: primera observación silenciosa) | Unitaria (Robolectric) | Pasa |
| 7 | Nueva temporada confirmada | Un aviso de temporada nueva. | `NoticesM8Test`.s06_s07_s10_s11; `CalendarEligibilityM4Test`.e03 | Unitaria (Robolectric) | Pasa |
| 8 | Capítulos antiguos en bloque | Ni regreso ni temporada; sin avalancha. | `NoticesM8Test`.s08_s23_s24 | Unitaria (Robolectric) | Pasa |
| 9 | Finalizada con traducción pendiente | Fuera del Calendario; los capítulos traducidos avisan como «traducidos pendientes». | `NoticesM8Test`.s09; `CalendarEligibilityM4Test`.e12; `CalendarAcceptanceTest`.t02 | Unitaria (Robolectric) | Pasa |
| 10 | Obra cancelada | Aviso de cancelación confirmado; fuera del Calendario. | `NoticesM8Test`.s06_s07_s10_s11; `CalendarEligibilityM4Test`.e06 | Unitaria (Robolectric) | Pasa |
| 11 | Recupera publicación activa | De pausa a «En publicación» confirmado: aviso; vuelve a sus días. | `NoticesM8Test`.s06_s07_s10_s11; `CalendarEligibilityM4Test`.e10 | Unitaria (Robolectric) | Pasa |
| 12 | Fuente encontrada para obra sin proveedor | Se propone y avisa; no se asigna sola. | `MalSyncTest`.unsourcedWorkGetsASuggestionNeverASwitch | Unitaria (Robolectric) | Pasa |
| 13 | Coincidencia dudosa | No se propone ni avisa. | `MalSyncTest`.doubtfulMatchForAnUnsourcedWorkIsNotNotified | Unitaria (Robolectric) | Pasa |
| 14 | Cambio manual de fuente | No aparecen capítulos «intermedios» falsos. | `NoticesM8Test`.s14 | Unitaria (Robolectric) | Pasa |
| 15 | Capítulos repetidos entre proveedores | Un solo aviso por capítulo. | `NoticesM8Test`.s15; `PublicationsTest`.samePublicationOnSeveralProviders… | Unitaria (Robolectric) | Pasa |
| 16 | Especiales y decimales | Conservan su número (10.5, especiales); intermedios solo enteros que faltaban. | `NoticesM8Test`.s16 | Unitaria (Robolectric) | Pasa |
| 17 | Individuales y agrupadas | Un aviso por obra o uno para todas, según el ajuste. | `NoticesM8Test`.s17_grouped… y s17_individual… | Unitaria (Robolectric) | Pasa |
| 18 | Silencio que cruza medianoche | 23:00–08:00: espera de noche, sale después agrupado. | `NoticesM8Test`.s18 | Unitaria (Robolectric) | Pasa |
| 19 | Horario de verano e invierno (Chile) | El fin del silencio se calcula con la hora local en ambos cambios. | `NoticesM8Test`.s19 (America/Santiago, 4–5 de abril y 5–6 de septiembre de 2026) | Unitaria (Robolectric) | Pasa |
| 20 | Notificaciones desactivadas en Android | La app funciona; los avisos quedan en el historial con el motivo. | `NoticesM8Test`.s20; `PublicationsTest`.disabledNotificationsAreNotQueuedForLater | Unitaria (Robolectric); teléfono pendiente | Pasa (simulado) |
| 21 | Obra silenciada | Sin aviso de Android; en el historial con el motivo; al quitar el silencio vuelve a avisar. | `NoticesM8Test`.s21 | Unitaria (Robolectric) | Pasa |
| 22 | Aviso pendiente de un capítulo ya leído | Se descarta antes de salir. | `NoticesM8Test`.s22; `NoticesM8Test`.openingTheDetailKeepsTheNoticeAndReadingClearsIt | Unitaria (Robolectric) | Pasa |
| 23 | Restaurar una copia antigua | Ningún aviso antiguo; el estado editorial solo se apunta. | `NoticesM8Test`.s08_s23_s24 | Unitaria (Robolectric) | Pasa |
| 24 | Restaurar la misma copia otra vez | Igual: nada repetido. | `NoticesM8Test`.s08_s23_s24 | Unitaria (Robolectric) | Pasa |
| 25 | Pérdida y recuperación de conexión | Lo detectado al volver avisa una vez. | `CalendarAcceptanceTest`.t29_lossOfConnection | Unitaria (Robolectric) | Pasa |
| 26 | Proveedor no disponible | No se pierde nada ni se inventa un cambio; se reintenta. | `CierreM11Test`.r16_metadataServiceUnavailable; `LibraryUpdateTest`.offlineKeepsStoredData | Unitaria (Robolectric) | Pasa |
| 27 | Reinicio del teléfono | Lo que esperaba sigue en el historial y sale después (tarea guardada por Android). | `NoticesM8Test`.s27 (la tarea queda programada en WorkManager); reinicio real pendiente | Unitaria (Robolectric); teléfono pendiente | Pasa (simulado) |
| 28 | Abrir desde un aviso con Shiori cerrada | Lleva a la pantalla de ese aviso. | `NoticesM8Test`.s28 (destinos y explicaciones); apertura en frío desde Android sin prueba automática | Unitaria; teléfono/emulador pendiente | Parcial: pendiente en el teléfono |
| 29 | Objetivo cumplido, en pausa y borrado | Ningún recordatorio. | `NoticesM8Test`.s29 | Unitaria (Robolectric) | Pasa |
| 30 | Biblioteca de 200, 2.000 y 10.000 obras | Tiempo y número de consultas de la pasada editorial y de la entrega, comparados con la v1.0.223. | `NoticesBenchmark`, `NoticesEditorialBenchmark` (ver `docs/m8-rendimiento.md`) | Simulación en la JVM (no es un teléfono) | Sin regresión frente a la v1.0.223 tras la corrección |

Además: historial en pantalla (filtros, abrir, marcar todos, borrar con confirmación) en `NoticesM8UiTest`; retención, borrar
sin reenviar, excepciones por obra y resumen diario en `NoticesM8Test`. De las 12 correcciones de la revisión (10 de la
independiente y 2 de Ponytail), 11 tienen su prueba propia en `NoticesM8Test`; la reprogramación al cambiar los ajustes
queda pendiente de comprobar en el teléfono. Ver `docs/m8-informe-plugins.md`. Los resultados de la tabla son de pruebas automáticas
y simulaciones; nada de esto se ha comprobado aún en un teléfono.

