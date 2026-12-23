# M8.1 — Correcciones de la auditoría de la v1.0.229 (matriz)

Pruebas en la JVM (Robolectric, base de datos real en memoria) con obras inventadas. «Teléfono» significa que falta
verlo en un móvil real. Sin cambios en la base de datos (sigue en la v30) ni permisos nuevos.

| § | Qué se pidió | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| 1.1 | Estado de cada aviso por capítulo | Leer un capítulo resuelve solo los avisos de ese capítulo; un aviso agrupado dice qué capítulos quedan y se da por leído con el último. Abrir la ficha no lo resuelve | `NoticesM81Test`: `readingOneChapterResolvesOnlyItsNotice`, `groupedNoticeShowsWhatIsLeftAndIsReadWithTheLast`, `readingAnotherWorkTouchesNothing`, `historyOnlyNoticeIsResolvedByReading`, `markingByHandResolvesOnlyThoseChapters` | Automatizada |
| 1.2 | Misma identidad narrativa en avisos, lectura y fuentes | Partes de un capítulo (10.1, 10.2) son uno; un decimal suelto es el suyo; otra traducción o fuente resuelve el mismo; una entrada excluida no resuelve nada | `splitPartsAreOneChapter`, `aLooseDecimalIsItsOwnChapter`, `anotherTranslationOrAnotherSourceResolvesTheSameChapter`, `anExcludedEntryResolvesNothing` | Automatizada |
| 1.3 | Historial sin el tope de 500 | Se carga por páginas; filtros, recuentos y «marcar todo» cubren todo el historial | `historyFiltersAndCountsCoverEverything` (499, 500, 501, 1.000 y 5.000), `deletingOnlyUnreadKeepsTheRead` | Automatizada |
| 1.4 | Borrar un aviso en espera no deja eventos colgados; reparar los restos | Sus capítulos quedan como «no avisados» con el motivo; al actualizar se reparan los restos de la v1.0.229 sin tocar lo que espera legítimamente; la limpieza nunca quita lo que espera. Borrar toma el cerrojo del reparto | `deletingAWaitingNoticeResolvesItsChapters`, `orphansLeftByV1_0_229AreRepairedAndLegitWaitingIsKept`, `pruningNeverDropsWhatIsStillWaiting` | Automatizada |
| 1.5 | Tocar un aviso lleva siempre a su destino | Con la app cerrada, abierta, dos toques seguidos (gana el último) y girando el móvil a mitad; un aviso o un objetivo borrado se explica | `NoticeLaunchM81Test`: `coldStartOpensTheGoal`, `appOpenAndTwoTapsInARowTheLastWins`, `rotationWhileHandlingStillArrives`, `aNoticeThatNoLongerExistsIsExplained`, `aDeletedGoalIsExplained` | Automatizada (actividad real en Robolectric); en un Android real: Teléfono |
| 1.6 | Recordatorio de objetivo abre Objetivos | Abre Biblioteca › Resumen › Objetivos con ese objetivo señalado | `coldStartOpensTheGoal`, `testNoticesShowOpenAndClearWithoutTouchingAnything` | Automatizada |
| 1.7 | «Leer» respeta la fuente elegida | Abre el primer capítulo pendiente que exista en la fuente que elegiste; nunca cambia de fuente | `readOpensTheFirstPendingAvailableChapter`, `androidTextAndReadMatchAcrossChecks`, `NoticesM8UiTest` | Automatizada |
| 1.8 | Traducción completada | Sale como aviso propio, abre la ficha y no tiene «Leer» si no hay capítulos | `translationCompleteIsDeliveredOpensTheDetailAndHasNoRead` | Automatizada |
| 1.9 | Canales y agrupación | Un resumen por categoría, con su número; lo que silencias en una categoría no aparece en el resumen de otra | `summariesFollowTheirChannel` | Automatizada |
| 1.10 | Pruebas por el camino real | Las de §1.5 arrancan la actividad con el aviso; las demás usan el repartidor y la base de datos reales | — | Automatizada |
| 1.11 | «Probar notificaciones» | Individual, agrupado, recordatorio y dentro de un minuto; marcados como prueba, sin tocar estadísticas, programación, MyAnimeList ni descargas; se borran aparte; siguen las mismas reglas que un aviso real y explican el bloqueo | `testNoticesShowOpenAndClearWithoutTouchingAnything`, `testNoticesRespectSettingsAndExplainTheBlock`, `testNoticesFollowTheWorkAndTheDeliveryMode` | Automatizada; en Android: Teléfono |
| 1.12 | Saltos del lector según la acción real | Un salto con la barra nunca cuenta como leído; lo que lees a mano después sí, sin tiempos mínimos | `ChapterReadTrackerM81Test` (5 pruebas) | Automatizada |
| 1.13 | Documentación y capturas | Manual, tutoriales («Probar notificaciones»), capturas `avisos`, `avisos-pendientes` y `ficha-publicacion` con datos inventados; borrar todos los datos de una obra borra sus avisos | `erasingAllTheDataOfAWorkClearsItsNotices`, `TutorialsTest` | Automatizada |

Además: cambiar los ajustes de avisos reprograma la tarea al momento (`NoticeRescheduleM81Test`).

Pendiente en el teléfono: todo lo anterior con avisos reales de Android (sobre todo §1.5 con la app cerrada y tras
reiniciar, y §1.11).
