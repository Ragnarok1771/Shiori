# M4: matriz de cumplimiento (auditoría previa al cierre)

Cada fila relaciona un requisito de M4 (especificación principal, complementos C1–C9 y auditoría previa al
cierre) con lo que lo comprueba y hasta dónde llega esa comprobación. Las pruebas están en
`app/src/test/java/com/mangamanhwa/app/` y se ejecutan con `./gradlew :app:testDebugUnitTest`; los informes
(XML de JUnit) van en la entrega.

## Niveles de verificación

| Nivel | Qué significa aquí |
|---|---|
| **Automatizada** | Prueba de la lógica en la JVM con Room en memoria y fuentes, MyAnimeList o MangaDex simulados (ninguna petición real). |
| **Interfaz** | Prueba con la pantalla real de Compose en Robolectric: se dibuja, se toca y se comprueba. No es un teléfono. |
| **Simulada** | Medición en la JVM con datos inventados (100, 500 y 2000 obras). Compara versiones; no dice cuánto tarda en el teléfono. |
| **Emulador** | Recorrido con el APK en el emulador de este entorno (ver «Emulador» abajo), con Android CLI y `adb`. Sin aceleración por hardware: los tiempos no valen como medida. |
| **Teléfono** | Comprobado en el Galaxy A53. **Ninguna fila lo está todavía**: es lo que recoge `m4-checklist-telefono.md`. |

**Estado**: *Implementado y comprobado* (con los niveles indicados; nunca en teléfono) · *Parcial* · *Pendiente de
comprobación* (hecho, sin prueba suficiente) · *Pendiente* · *Bloqueado* (no se puede hacer desde aquí).

Todas las filas: **Teléfono: pendiente**.

## Especificación principal: las 43 pruebas de aceptación (§30)

| # | Requisito | Pruebas | Nivel | Estado |
|---|---|---|---|---|
| 1 | Recuperar una portada faltante de una fuente compatible | `CoversM4Test.t01_coverRecoveredFromAnotherOrigin` | Automatizada | Comprobado |
| 2 | Conservar la fuente de lectura | `CoversM4Test.t02_readingSourceIsKept` | Automatizada | Comprobado |
| 3 | Recuperar una portada inválida | `CoversM4Test.t03_invalidCoversAreDetected` | Automatizada | Comprobado |
| 4 | Conservar portadas elegidas a mano | `CoversM4Test.t04_manualCoverIsKept`, `t08_manualChoiceDuringAutomaticCheckIsKept` (defecto hallado en la revisión de código y corregido); `CoversFlowM4Test.f09_manualCoversAreKept` | Automatizada | Comprobado |
| 5 | Rechazar portadas de adaptaciones incompatibles | `CoversM4Test.t05_incompatibleAdaptationIsRejected` | Automatizada | Comprobado |
| 6 | Sin conexión, con portadas guardadas | `CoversM4Test.t06_offlineChangesNothing`; `CoversFlowM4Test.f05`, `f08` | Automatizada | Comprobado |
| 7 | Sin consultas masivas ni repetidas | `CoversM4Test.t07_noMassQueries`; `CoversFlowM4Test.f10_noRepeatedLookups` | Automatizada | Comprobado |
| 8 | Calendario estable durante la actualización | `CalendarM4Test.t08`, `t13_slowUpdateKeepsTheCalendarOnScreen` | Interfaz | Comprobado |
| 9 | Conservar datos en actualizaciones parciales | `CalendarM4Test.t09_partialFailureKeepsTheLastValidCalendar`, `t14_cancelledOrTimedOutUpdateKeepsTheCalendarAndRecovers` (defecto hallado en esta auditoría y corregido) | Interfaz | Comprobado |
| 10 | Pérdida y recuperación de conexión | `CalendarM4Test.t10_offlineRefreshKeepsSavedData` | Interfaz | Comprobado |
| 11 | Biblioteca vacía frente a cargando | `CalendarM4Test.t11_loadingIsNotEmpty`, `t11b_trulyEmptyLibrarySaysSo` | Interfaz | Comprobado |
| 12 | Conservar semana y desplazamiento | `CalendarM4Test.t12_selectedWeekIsKeptDuringUpdates`, `t15_scrollPositionIsKeptDuringUpdates` | Interfaz | Comprobado |
| 13 | Etiquetas de publicación en cuadrícula y lista | `LibraryPubM4Test.t13_t15_labelsInGridAndList`; `LibraryCardsLayoutTest` (2, 3 y 4 columnas, lista, pantalla estrecha y letra grande) | Interfaz, Visual | Comprobado |
| 14 | Etiquetas coherentes con los filtros | `LibraryPubM4Test.t14_labelsMatchTheFilter` | Interfaz | Comprobado |
| 15 | Estado de publicación desconocido | `LibraryPubM4Test.t13_t15_labelsInGridAndList`; `CalendarEligibilityM4Test.e07_unknownGoesToItsOwnGroup` | Interfaz, Automatizada | Comprobado |
| 16 | Estado personal frente a publicación | `LibraryPubM4Test.t16_personalStatusIsNotPublicationStatus` | Interfaz | Comprobado |
| 17 | Crear y editar colecciones manuales | `CollectionsM4Test.t17_createAndEditManualCollections` | Automatizada | Comprobado |
| 18 | Añadir y quitar obras | `CollectionsM4Test.t18_addingAndRemovingChangesNothingElse`, `t19b_reorderingVisibleWorksKeepsHiddenOnesInPlace` (defecto de la revisión, corregido) | Automatizada | Comprobado |
| 19 | Selección múltiple | `CollectionsM4Test.t19_multiSelectAddsSeveralWorks` | Automatizada | Comprobado |
| 20 | Una obra en varias colecciones | `CollectionsM4Test.t20_oneWorkInSeveralCollections` | Automatizada | Comprobado |
| 21 | Sin duplicados | `CollectionsM4Test.t21_noDuplicates` | Automatizada | Comprobado |
| 22 | Borrar una colección sin borrar obras | `CollectionsM4Test.t22_deletingACollectionKeepsTheWorks` | Automatizada | Comprobado |
| 23 | Crear colecciones inteligentes | `CollectionsM4Test.t23_createAndEditSmartCollections` | Automatizada | Comprobado |
| 24 | Reglas individuales y combinadas | `CollectionsM4Test.t24_individualAndCombinedRules` | Automatizada | Comprobado |
| 25 | Todas o cualquiera | `CollectionsM4Test.t25_allVersusAny` | Automatizada | Comprobado |
| 26 | Vista previa coherente | `CollectionsM4Test.t26_previewMatchesTheSavedCollection` | Automatizada | Comprobado |
| 27 | Colecciones sin resultados | `CollectionsM4Test.t27_emptyCollectionsSayWhy` | Automatizada | Comprobado |
| 28–30 | Actualización automática por progreso, valoración y publicación | `CollectionsM4Test.t28_t29_t30_smartCollectionsUpdateThemselves` | Automatizada | Comprobado |
| 31 | Recuentos con numeración incompleta (solo capítulos narrativos) | `CollectionsM4Test.t31_pendingWithIncompleteNumbering`; `LibraryScreenM3Test` («≈N por leer» cuando el recuento es estimado) | Automatizada, Interfaz | Comprobado |
| 32–33 | Exclusiones y su recuperación | `CollectionsM4Test.t32_t33_exclusionsAndRecovery` | Automatizada | Comprobado |
| 34 | Orden y filtros temporales | `CollectionsM4Test.t34_sortAndTemporaryFilters` | Automatizada | Comprobado |
| 35 | Cambio de proveedor | `CollectionsM4Test.t35_changingProviderKeepsCollections`; `CoversFlowM4Test.f07` | Automatizada | Comprobado |
| 36 | Retirar y volver a añadir obras | `CollectionsM4Test.t36_removeFromLibraryAndAddBack` | Automatizada | Comprobado |
| 37 | Borrado permanente limitado a la obra | `CollectionsM4Test.t37_eraseOnlyTouchesThatWork` | Automatizada | Comprobado |
| 38 | Persistencia tras reiniciar | `CollectionsM4Test.t38_persistsAfterRestart` (base de datos en archivo, cerrada y abierta) | Automatizada | Comprobado |
| 39 | Restaurar copias antiguas | `BackupM4Test.t39_oldBackupsStillRestore`; la copia ficticia se restauró con el código de M3 (en la JVM) y esos datos pasaron intactos a M4 en el emulador (E2–E7). La restauración desde la pantalla no se hizo en el emulador | Automatizada, Emulador | Comprobado |
| 40 | Restaurar colecciones y reglas (también con otros identificadores internos) | `BackupM4Test.t40_backupRestoresCollectionsAndRules` | Automatizada | Comprobado |
| 41 | Sin duplicados al restaurar | `BackupM4Test.t41_restoreNeverDuplicatesNorOverwritesNewer` | Automatizada | Comprobado |
| 42 | Rendimiento con bibliotecas grandes | `CollectionsM4Test.t42_largeLibraries`; `LibraryBenchmark` (100/500/2000; ver `m4-rendimiento.md`) | Automatizada, Simulada | Comprobado |
| 43 | Regresiones de Biblioteca, lector y descargas | Suite completa (todas las pruebas de M1–M3 siguen) | Automatizada, Interfaz | Comprobado |
| — | Migración 25 → 26 solo añade (no destructiva) | `BackupM4Test.migration25To26OnlyAdds`; 7 pruebas de migración antiguas ampliadas hasta la 26; emulador E5: Android 16, 6 tablas nuevas, ninguna perdida, obras y progreso idénticos fila a fila, copia previa v25 guardada | Automatizada, Emulador | Comprobado |

## Complementos

| Complemento | Requisito | Pruebas | Nivel | Estado |
|---|---|---|---|---|
| C1–C2 / §4 | Identificación multilingüe con MyAnimeList (todos los títulos, romanizaciones, acentos; caso «Nigromante») | `MalIdentifyM4Test.c01`–`c21` | Automatizada | Comprobado |
| §4 | Ambiguos sin vincular; novela frente a cómic; original frente a remake; obra que no está en MAL | `MalIdentifyM4Test.c07`–`c10` | Automatizada | Comprobado |
| §4 | Nunca borrar un vínculo que funciona; número MAL borrado; caché con títulos aprendidos | `MalIdentifyM4Test.k01`–`k03` (defectos de la revisión, corregidos) | Automatizada | Comprobado |
| C3 / §5 | «Volver a buscar coincidencias» con estados (vinculada, por confirmar, sin coincidencias, error) | `MalIdentifyM4Test.c21_failedQueryIsNotNoMatchAndManualRetryBypassesCache`, `r05`, `k04` | Automatizada | Comprobado |
| C3 / §6 | «Revisar vinculaciones con MyAnimeList»: oculto sin cuenta, toda la Biblioteca, cancelar y reanudar, sin cambios remotos | `MalIdentifyM4Test.r01`–`r12`; `MalReviewCardM4Test` | Automatizada, Interfaz | Comprobado |
| §6 | El resumen cuadra (vinculadas + pendientes + sin coincidencia + errores = revisadas) | `MalReviewCardM4Test.summaryNumbersAddUp` | Interfaz | Comprobado |
| C3 / §7 | Estados editoriales (en publicación, finalizada, cancelada, en hiatus, en pausa indefinida, entre temporadas, pendiente de publicación, por confirmar) y etiqueta compacta | `CalendarEligibilityM4Test.e04b_indefinitePauseIsItsOwnState`; `LibraryPubM4Test`; `LibraryCardsLayoutTest` | Automatizada, Interfaz | Comprobado |
| C5 / §8 | Portadas entre Explorar, ficha y Biblioteca (caso Lector XD) | `CoversFlowM4Test.f01`–`f10` | Automatizada | Comprobado |
| C6 / §9 | Sin zoom por doble toque en los cuatro modos; pinza, arrastre y «Quitar zoom» siguen | `ReaderDoubleTapM4Test.z01`–`z08` | Interfaz | Comprobado (gestos de dos dedos no reproducibles con `adb input` en el emulador) |
| C7 / §10 | Cierre de ficha de ~150 ms con botón y gesto, posición y filtro conservados, doble atrás seguro | `FichaCloseM4Test.k01`–`k05` (medido con el reloj de Compose) | Interfaz | Comprobado en pruebas; tiempo real en teléfono pendiente |
| §10 | Todos los orígenes (Biblioteca, Explorar, Inicio, Calendario, Historial, Descargas, Colecciones, búsquedas) | Todas las pantallas cuelgan del mismo `NavHost` con las mismas transiciones (`NavGuard`). En el emulador solo se abrió y cerró desde la Biblioteca (E11), sin medir tiempos | Revisión de código | Comprobado por código; en cada origen, pendiente en el teléfono |
| §10 | Movimiento reducido | Los fundidos son animaciones de Compose, que Android escala con «Escala de duración de animación» (0 = sin animación). No se llegó a probar en el emulador | Revisión de código | Pendiente de comprobación (teléfono) |
| C8 / §11 | Búsqueda por autor y dibujante (Explorar con selector Título/Autor/Dibujante, Biblioteca, ficha, colecciones) | `AuthorSearchM4Test.a01`–`a18` | Automatizada, Interfaz | Comprobado |
| §11 | Caso Takehiko Inoue (Slam Dunk, REAL, Vagabond) con catálogos reales | — | — | **Bloqueado**: desde este entorno no se consultan catálogos reales; queda en la lista del teléfono |
| C9 / §12 | Calendario según el estado real; sin parpadeo con respuestas lentas, parciales, fallidas y canceladas | `CalendarEligibilityM4Test.e01`–`e16`; `CalendarM4Test.t08`–`t15`. Las capturas sucesivas en el emulador no se pudieron hacer (E12) | Automatizada, Interfaz | Comprobado; en el teléfono, pendiente |
| §14 | Actualización desde 1.0.150 conservando datos | Pruebas de migración; emulador E4–E7: APK de M3 con datos ficticios y el de M4 encima con `adb install -r`, sin desinstalar | Automatizada, Emulador | Comprobado (con firma de depuración; con la firma de publicación, en el teléfono) |
| §15 | Pruebas antiguas, suite completa, Lint, compilación de publicación y rendimiento frente a la versión anterior | Suite completa: 929 pruebas, 0 fallos, 2 omitidas (antes de añadir la guía del teléfono fallaba solo la comprobación de enlaces, que apuntaba a esa guía; en la penúltima ejecución falló una vez `AdultFilterTest`, que leía el filtro +18 sin esperar a que la app aplicase los ajustes en segundo plano: ahora espera como mucho 2 s, como las demás pruebas del archivo, y comprueba lo mismo). Lint: 0 errores, 35 avisos (los mismos tipos que en M3). `assembleRelease` con R8 correcto. Rendimiento M3/M4 en `m4-rendimiento.md` (se halló y corrigió un arranque más lento con 2000 obras) | Automatizada, Simulada | Comprobado |
| §16 | Tutoriales y documentación con capturas reales de datos inventados | 142 temas; capturas regeneradas con `DemoTour` (tema oscuro y rosa, obras inventadas); README, manual, documento maestro, hoja de ruta, funciones, limitaciones, historial y documento técnico de M4 | Automatizada (enlaces y tutoriales) | Comprobado |
| §2.4 | Informe del uso de plugins | `m4-informe-plugins.md` | — | Hecho |

## Incidencias anteriores que siguen abiertas

No se dan por resueltas hasta verlas en el teléfono durante un tiempo suficiente: páginas negras, tirones en
sesiones largas y capítulos que no quedan como leídos.

## Emulador

Ver `m4-recorridos-emulador.md` (resultados, capturas y límites de lo comprobado allí).
