# M9 (con M8.1) — Informe de plugins (Agent Skills, Ponytail y Android CLI)

## Agent Skills: revisión independiente

Un revisor independiente (`agent-skills:code-reviewer`, sin acceso a las conversaciones previas) leyó todos los
cambios desde la v1.0.229 y el código conectado. Encontró 1 problema importante, 2 medios y 1 menor. Los cuatro están
corregidos.

| # | Hallazgo | Gravedad | Qué se hizo |
| --- | --- | --- | --- |
| 1 | Un perfil escrito a mano con colores de 6 cifras (`ff0000`, sin transparencia) se guardaba como color invisible: el texto podía quedar transparente y Ajustes, ilegible | Importante | **Corregido.** Todo color guardado se lee siempre opaco. `AppearanceM9Test.importedColorsWithoutAlphaStayOpaque`; se comprobó que **falla sin la corrección** (se deshizo, falló y se restauró) |
| 2 | Con los valores de serie, la tarjeta «capítulos terminados sin marcar» quedaba después de «Marcadores y notas» y no antes, como en la v1.0.229 | Medio | **Corregido.** Vuelve justo antes de «Marcadores y notas» (aunque esa sección se mueva u oculte). **Sin prueba automática** de la ficha completa con las dos cosas a la vez; pendiente de mirar en el teléfono |
| 3 | «Probar notificaciones» podía mostrar un aviso que de verdad no saldría: el agrupado con una sola obra mezclaba un aviso de otro canal, y no miraba si la obra estaba silenciada ni el resumen diario | Medio | **Corregido.** El agrupado solo usa avisos de capítulos, y la prueba sigue las mismas reglas que un aviso real (excepción y silencio de la obra, tipo, canal, horas de silencio y resumen diario), explicando el bloqueo. `NoticesM81Test.testNoticesFollowTheWorkAndTheDeliveryMode` |
| 4 | Si borrabas un aviso en espera justo mientras se repartían los avisos, sus capítulos podían quedar como «avisados» después de borrarlo | Menor | **Corregido.** Borrar toma el mismo cerrojo que el reparto: o se borra antes (y no sale) o el reparto termina antes (y queda como avisado, que es lo que pasó). **Sin prueba automática** (es una carrera de tiempos); un aviso que ya salió en Android sigue allí tras borrarlo del historial (ver limitaciones) |

Lo que el revisor comprobó y dio por correcto: estado por capítulo y reparación de restos de la v1.0.229 (dentro del
cerrojo, sin tocar avisos pendientes legítimos), toque del aviso y reintento tras girar el móvil, «Leer» con la fuente
elegida, un resumen por canal con su número propio, avisos de prueba aislados del historial normal y de las
estadísticas, `onPastEnd` por la acción real del usuario, y que los valores de serie de M9 dan el mismo aspecto que la
v1.0.229 (tarjetas, colores, barras, Inicio, Calendario y transiciones). También que ocultar o plegar secciones de la
ficha no salta ningún efecto secundario y que «Restablecer» solo toca las preferencias visuales.

## Ponytail (revisión de calidad y complejidad)

Revisión propia del diff con los criterios de Ponytail (modo «full» activo en todo el ciclo: el cambio más pequeño
que resuelve, nada sin usar, pruebas en la lógica con riesgo). Carga supuesta: una persona en su teléfono, con
bibliotecas de hasta 10.000 obras.

| # | Hallazgo | Qué se hizo |
| --- | --- | --- |
| 1 | Los colores «Etiquetas», «Progreso» y «Gráficos» se podían elegir pero ninguna pantalla los usaba | **Corregido.** Píldoras de formato, barras de progreso (Inicio, Objetivos) y gráficos del Resumen los usan; sin elegir, el color principal de siempre |
| 2 | Con «Mostrar título» apagado, TalkBack no decía qué obra era cada portada | **Corregido.** La portada lleva el título como descripción. `AppearanceM9Test.libraryCardsShowOnlyWhatIsChosen` |
| 3 | La prueba de reprogramar avisos se colgaba si otra prueba había dejado WorkManager iniciado | **Corregido** en la prueba (cada una arranca su propio WorkManager); no afecta a la app |

Revisado sin hallazgos: un perfil importado se recorta (nombre 40 caracteres, colores y orden de Inicio con límite) y
lo que no se entiende se ignora; la ficha con los valores de serie no añade ningún nivel nuevo; el nombre de la fuente
en las tarjetas es una búsqueda en un mapa ya cargado; tema y escala de texto se calculan al cambiar el ajuste, no en
cada fotograma. Sin dependencias, tablas, migraciones ni permisos nuevos.

## Android CLI (análisis del APK de publicación)

`android analyze --analysis=basic,permissions` sobre el APK de publicación compilado en local con el código de M9,
comparado con el APK publicado de la v1.0.229:

| | v1.0.229 | M9 |
| --- | --- | --- |
| Paquete | com.mangamanhwa.app | com.mangamanhwa.app |
| Permisos declarados | 8 | Los mismos 8 (ninguno nuevo) |
| Dex sin comprimir | 13,76 MB | 13,98 MB (+0,22 MB: centro de Apariencia, perfiles y correcciones de M8.1) |
| Tamaño del APK | 10,63 MB | 10,81 MB |

La comprobación de la API compartida con las extensiones pasa igual que antes («el APK conserva la API original»).

## Lint

Compilación de publicación: 0 errores, 36 avisos y 1 sugerencia, **los mismos tipos y en el mismo número** que en la
v1.0.229 (22 UseKtx, 5 ApplySharedPref, 2 GradleDependency, 2 NewerVersionAvailable y uno de cada: ChromeOsAbiSupport,
EmptySuperCall, ObsoleteSdkInt, QueryPermissionsNeeded). Ninguno es de código nuevo de M9. No se han ocultado ni se
han actualizado dependencias.

## Suite completa

1343 pruebas, 0 fallos, 2 omitidas (las mismas 2 de siempre, que necesitan la red real). En la v1.0.229 eran 1292.
