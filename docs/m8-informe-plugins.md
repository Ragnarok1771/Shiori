# M8 — Informe de plugins (Agent Skills, Ponytail y Android CLI)

## Agent Skills: revisión independiente

Un revisor independiente (`agent-skills:code-reviewer`, sin acceso a las conversaciones previas) leyó el diff de M8
desde la v1.0.223 y el código conectado. Encontró 3 problemas importantes, 4 medios y 3 menores. Cada corrección tiene
su prueba en `NoticesM8Test`, y se comprobó que esa prueba **falla sin la corrección** (se deshizo la corrección, se vio
fallar la prueba y se restauró).

| # | Hallazgo | Gravedad | Qué se hizo |
| --- | --- | --- | --- |
| 1 | Cuando un catálogo confirmaba por primera vez un estado que antes solo decía la fuente (o nadie), salía un aviso de «terminó» o «regresó» en muchas obras a la vez | Importante | **Corregido.** Solo avisa si el estado anterior también estaba confirmado. `firstCatalogAnswerAfterAnUnconfirmedStatusIsSilent` |
| 2 | Si leías un capítulo justo mientras se repartían los avisos, el reparto lo volvía a marcar como «avisado» y salía en Android | Importante | **Corregido.** El cambio de estado solo toca capítulos aún pendientes, y antes de mostrar se mira otra vez qué se leyó. `readingDuringDeliveryIsNotUndoneAndDoesNotNotify` |
| 3 | Lo que esperaba a que acabaran las horas de silencio salía aunque, mientras tanto, silenciaras la obra, apagaras ese tipo de aviso o quitaras la obra | Importante | **Corregido.** Al salir del silencio se vuelve a decidir cada aviso; los que ya no tocan quedan en el historial como «no mostrados» con el motivo. `waitingNoticesAreDecidedAgainWhenQuietHoursEnd` |
| 4 | Guardar el estado editorial o los capítulos que faltaban reescribía la fila entera de la obra con una copia leída antes, y podía pisar un silencio o una fecha guardados entretanto | Medio | **Corregido.** Se cambia solo esa columna. `observingTheStatusKeepsWhatElseTheRowHolds` |
| 5 | Cambiar de zona horaria (un viaje) movía el día de todas las obras y se avisaba de un «cambio de ritmo» en cada una | Medio | **Corregido.** Con la zona cambiada no se apunta cambio de ritmo ni sale ese aviso. `changingTimeZoneIsNotAScheduleChange` |
| 6 | Un recordatorio de objetivo borrado del historial volvía a salir ese mismo día | Medio | **Corregido.** Se recuerda aparte (en las preferencias de la app, 8 días como mucho) qué recordatorio ya salió en su periodo. `deletedReminderIsNotAddedAgainTheSameDay` |
| 7 | Para cada obra con avisos se recalculaba el estado de toda la Biblioteca | Medio | **Corregido.** Se calcula una vez por pasada y solo si hay avisos. `noticeInfoForTheWholeLibraryAtOnce` |
| 8 | Avisaba de «llegó el capítulo que faltaba» aunque ya lo hubieras leído (la fuente lo quitó y lo volvió a subir) | Menor | **Corregido.** No avisa de los que ya constan leídos, de cualquier forma. `readChapterReuploadedIsNotAGap` |
| 9 | El aviso agrupado compartía el identificador interno del aviso «Shiori se actualizó» y uno podía abrir el destino del otro | Menor | **Corregido.** Tiene el suyo propio. `groupedSummaryHasItsOwnRequestCode` |
| 10 | Cambiar las horas de silencio, el resumen diario o los recordatorios no reprogramaba la tarea hasta la siguiente revisión | Menor | **Corregido.** Al cambiar esos ajustes se reprograma en el momento. **Sin prueba automática** (es una pantalla que programa una tarea de Android); queda pendiente comprobarlo en el teléfono |

## Ponytail (revisión de calidad y complejidad)

Dos revisiones con `ponytail:ponytail-review`. Carga supuesta: una persona en su teléfono, con bibliotecas de hasta
10.000 obras.

**Primera revisión (antes de la independiente):** el repartidor guardaba cada aviso con una escritura propia. Con 20 obras
hacía 727 consultas, frente a 185 en la v1.0.223. Se agruparon las escrituras y ahora son 115–119 (ver
`docs/m8-rendimiento.md`).

**Segunda revisión (sobre las correcciones de la tabla anterior):**

| # | Hallazgo | Qué se hizo |
| --- | --- | --- |
| 1 | La corrección 8 solo miraba los capítulos terminados en el lector. Uno marcado a mano, por MyAnimeList o por una copia volvía a avisar como «capítulo que faltaba» | **Corregido.** Se miran los capítulos que constan leídos, sin importar cómo. `readChapterReuploadedIsNotAGap` (ahora con un capítulo marcado a mano) |
| 2 | La pasada editorial guardaba el estado visto antes de apuntar los avisos. Si Android cerraba la app justo entre las dos escrituras, el aviso se perdía para siempre | **Corregido.** Primero el aviso (su identificador lleva el día, así que repetirlo no lo duplica) y después el estado. `editorialChangeIsNotMarkedSeenWhenItsNoticeCouldNotBeSaved` |

Revisado sin hallazgos:
- nada se muestra dos veces entre los avisos nuevos y los que esperaban;
- los capítulos leídos durante el reparto no vuelven;
- la limpieza por fecha de los recordatorios ya enviados;
- las consultas de la pantalla de ajustes no van en el hilo principal.

## Fallo en la compilación de main (CI 225)

La primera publicación en main (ejecución 225) falló en una prueba de M4.4 que M8 no toca:
`MalSyncNowM44Test.safeAutoLinkSyncsRightAway`. En local había pasado. Hubo dos causas:

- **La prueba:** esperaba solo a que la obra quedara vinculada y enseguida vaciaba la cola de envío. En una máquina lenta,
  la obra aún no había entrado en la cola, así que no se enviaba nada. Ahora espera a que termine la vinculación entera
  (vínculo, cola e historial). Lo que comprueba la prueba no ha cambiado.
- **La app (fallo real, anterior a M8):** la cola de obras recién vinculadas se vacía desde dos sitios (la pasada de
  pendientes y la programada). Si coincidían, la misma obra se enviaba dos veces a MyAnimeList. El envío daba el mismo
  resultado, pero se repetía. Ahora cada pasada comprueba, dentro del cerrojo, que la obra sigue en la cola. Prueba
  nueva: `MalSyncNowM44Test.twoDrainsAtOnceSendOnce`. Sin la corrección falla, con 2 envíos en vez de 1.

No se añadieron tablas, migraciones, dependencias ni permisos para estas correcciones.

## Android CLI (análisis del APK de publicación)

`android analyze --analysis=permissions,basic` sobre el APK de publicación compilado en local con el código de M8,
comparado con el APK publicado de la v1.0.223:

| | v1.0.223 | M8 |
| --- | --- | --- |
| Paquete | com.mangamanhwa.app | com.mangamanhwa.app |
| Permisos declarados | 8 | Los mismos 8 (ninguno nuevo) |
| Dex sin comprimir | 12,88 MB | 13,12 MB (+0,24 MB: historial de avisos, ajustes y reglas de M8) |
| Tamaño del APK | 10,00 MB | 10,14 MB |

La comprobación de la API compartida con las extensiones (2.896 clases públicas y 18.866 miembros) pasa igual que antes.

**Lint de la compilación de publicación:** 0 errores, 36 avisos y 1 sugerencia. Los avisos del código son los mismos
32 que en la v1.0.223, de los mismos tipos y en los mismos sitios. Hay 4 más de tipo «hay una versión más nueva de esta
biblioteca» (core-ktx, activity-compose y coil). Salen porque esas versiones se publicaron después, no por el código de
M8. No se han actualizado en este ciclo (no se cambian dependencias sin necesidad) ni se han ocultado.
