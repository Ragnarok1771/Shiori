# M5: matriz de cumplimiento

Cada fila relaciona un requisito de M5 (autorización de M5, documento maestro y hoja de ruta) con lo que había antes,
lo que se hizo y lo que lo comprueba. Las pruebas están en `app/src/test/java/com/mangamanhwa/app/` y se ejecutan
con `./gradlew :app:testDebugUnitTest`.

**Niveles**: *Automatizada* (lógica en la JVM, datos inventados y servicios simulados) · *Interfaz* (pantalla real
de Compose en Robolectric, se toca y se comprueba; no es un teléfono) · *Simulada* (medición en la JVM, compara
versiones) · *Teléfono* (**ninguna fila lo está**: es la lista de comprobación del paquete privado). No había
emulador en este entorno para M5.

**Estado de partida**: *Existía* (ya estaba antes de M5 y se comprobó) · *Mejorado* · *Nuevo* · *Pendiente*.

## M5-1: cierre de M4.4

| Requisito | Partida | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| La primera obra de «Leyendo» se abre a saltos | Defecto | Ninguna escritura en la base de datos durante la subida; «marcar vistos» no escribe sin cambios; la Biblioteca prepara sus tarjetas fuera del hilo de la pantalla; perfil de referencia | `FirstWorkM5Benchmark` (casos 1–5 de §2: primera/segunda, intercambiadas, recién arrancada/tras el arranque, 12 y 2000 obras); `LibraryDao.markSeen` cubierto por las pruebas de Biblioteca existentes | Simulada |
| Dos operaciones MAL separadas con recuentos | Mejorado | «Buscar coincidencias (N pendientes)» y «Comprobar vinculaciones existentes (N vinculadas)», con qué grupo se revisó, cuántas y cuáles necesitan intervención | `MalPanelM5Test.eachButtonRunsItsOwnOperationWithLiveCounts`, `withNothingToDoTheButtonsAreOff` | Interfaz |
| La comprobación revisa todas las vinculadas sin filtros y no cambia nada | Existía | Se comprueba | `MalFixesM5Test.theCheckCoversEveryLinkedWorkAndChangesNothing` | Automatizada |
| Dos toques rápidos no lanzan dos comprobaciones | Existía | Se comprueba con hilos reales | `MalFixesM5Test.twoQuickTapsStartOneCheck` | Automatizada |
| Errores al confirmar o rechazar una propuesta se ven en la tarjeta | Existía | Se comprueba (propuesta que cambió mientras tanto) | `MalFixesM5Test.aFailedConfirmationShowsItsErrorOnTheCard`, `aStaleRejectionShowsItsErrorOnTheCard` | Interfaz |
| Texto de sincronización según esté activada o no | Defecto | El texto cambia con la sincronización automática; protecciones intactas | `MalPanelM5Test.theSyncNoteFollowsAutomaticSync` | Interfaz |
| Títulos nativos cortos | Mejorado | Un título coreano, japonés o chino de menos de 4 caracteres ya no basta solo; con otro dato (idioma de origen) sí | `MalFixesM5Test.shortNativeTitlesNeedSomethingMore` y las 254 pruebas MAL/títulos alternativos | Automatizada |
| Fragmentos de sinopsis tomados como nombre alternativo | Revisado | Sin cambio: cualquier regla nueva quitaba nombres reales; un nombre suelto solo cuenta con coincidencia de título completo en otro catálogo (ver limitaciones) | Pruebas existentes de nombres alternativos | Automatizada |
| Comprobaciones reales de M4.4 (propuestas persistentes, sincronización inmediata, limpieza de metadatos heredados) | Pendiente | Documentadas para el teléfono, sin provocar vinculaciones incorrectas | — | Teléfono (pendiente) |

## M5-2: Inicio (§4.1)

| Requisito | Partida | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| Continuar en la posición exacta | Existía | «Continuar leyendo» abre el capítulo y la página guardados (etapa B.1 y M2); M5 no cambia el lector | Pruebas del lector de B.1/M2 (sin pruebas nuevas en M5) | Automatizada (anterior) |
| Leído recientemente, capítulos nuevos, continuidad entre sesiones | Existía | Secciones de Inicio sobre la base de datos (sobreviven al cierre de la app) | Sin prueba nueva en M5; recorridos de capturas (`DemoTour`) | Interfaz (anterior) |
| Accesos rápidos y estado vacío para usuarios nuevos | Nuevo | «Empieza aquí» con Explorar, Descubrir, Extensiones y Tutoriales mientras la Biblioteca está vacía | `NavM5Test.emptyLibraryStartCardAndSixTabsOnASmallScreen` | Interfaz |
| Sin conexión con lo guardado | Existía | Se mide | `NavPerfM5Benchmark` («Sin conexión · Inicio») | Simulada |
| Acceso a extensiones, tutoriales y ajustes | Existía | Botones de la cabecera; además en «Empieza aquí» | `TutorialAccessTest`, `NavM5Test` | Interfaz |
| No recargar al volver de una pestaña o ficha | Existía | Pestañas con estado guardado | `NavM5Test` (Inicio conserva la tarjeta al volver), `TabTopM43Test` | Interfaz |
| «Ver más» de Descubrimiento lleva a Descubrir | Nuevo | Enlace en la cabecera de la sección | Revisión de código | — |

## M5-3: Explorar (§4.2)

| Requisito | Partida | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| Búsqueda multilingüe, fuentes instaladas y activadas, modalidades | Existía | — | `StageBTest.searchModesPickTheRightSources` y pruebas de títulos alternativos | Automatizada |
| Agrupación segura, elegir proveedor, filtros de formato/idioma/contenido, portadas | Existía | — | Pruebas de etapas B y C, `AdultV062Test`, `CoversM4Test` | Automatizada |
| Conservar búsqueda, resultados y posición al volver | Existía | Se comprueba que al volver de otra pestaña no se busca otra vez | `NavM5Test.exploreKeepsQueryAndResultsAcrossTabs` | Interfaz |
| Progreso y errores comprensibles | Existía | Recuento por fuente (con resultados, sin resultados, con error, sin respuesta) | `StageBTest.countDescriptionNeverCallsATimeoutAnEmptyResult` | Automatizada |
| Cancelar búsquedas anteriores; una fuente lenta o rota no bloquea | Existía | — | `StageBTest.cancellingASearchCancelsPendingQueries`, `fanOutDeliversProgressivelyAndCountsEveryOutcome` | Automatizada |
| +18, formatos incompatibles; sin búsqueda por autor | Existía | Sin cambios | `StageBTest.incompatibleFormatsNeverShowEvenWithAdult`, `AuthorRetirementM41Test` | Automatizada |

## M5-4: Descubrir (§4.3)

| Requisito | Partida | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| Recomendaciones por géneros frecuentes, obras bien valoradas, formatos, similares e historial, con variedad | Nuevo | `Recommender.taste` (pesos por nota y estado) y cuatro grupos | `DiscoverM5Test.tasteWeighsRatingsStatusAndChoices`, `screenShowsReasonsSkipsOwnedAndUndoesHide` | Automatizada / Interfaz |
| Motivo a la vista | Nuevo | «Porque te gustó «…»», «Similar a tus lecturas recientes», «Basado en tus géneros favoritos», «Descubre nuevos manhwas/mangas/manhuas» | `DiscoverM5Test.screenShowsReasonsSkipsOwnedAndUndoesHide` | Interfaz |
| No repetir obras propias, ni ocultadas; «No me interesa» con deshacer | Nuevo | `Recommender.mix`; obras ocultas guardadas (máximo 500) | `DiscoverM5Test.mixNeverRepeatsAndDropsExcluded`, `screenShowsReasonsSkipsOwnedAndUndoesHide` | Automatizada / Interfaz |
| No repetir obras completadas | Nuevo | Las completadas están en la Biblioteca y quedan fuera como el resto de las propias | Igual que la fila anterior | Automatizada |
| Inicio útil para usuarios nuevos y preferencias | Nuevo | Con la Biblioteca vacía, las más valoradas; «Tus gustos» (formatos y géneros) | `PresentationM5Test` (se guardan), revisión de código | Automatizada |
| Proceso local; sin servidores de pago, cuentas ni IA externa | Nuevo | Todo en el móvil; solo MangaDex público | Revisión de código | — |
| Respetar catálogos: sin consultas masivas | Nuevo | Como mucho 4 búsquedas y 40 comprobaciones de capítulos por tanda, guardadas una hora (una tanda con fallos no se guarda); sin +18 (`SAFE_RATINGS`) | `DiscoverM5Test.fewQueriesNoCachedFailuresAndAddedWorksLeave`, `NavPerfM5Benchmark` (2.ª visita sin consultas) | Automatizada y simulada |
| Navegación cómoda con seis pestañas, también en pantallas pequeñas | Nuevo | Pestaña Descubrir; en menos de 400 dp solo la elegida lleva nombre | `NavM5Test.emptyLibraryStartCardAndSixTabsOnASmallScreen` (360 dp) | Interfaz |

## M5-5: presentación y rendimiento (§4.4 y §5)

| Requisito | Partida | Qué se hizo | Pruebas | Nivel |
|---|---|---|---|---|
| 2/3 (de serie)/4 columnas y lista en Explorar y Descubrir, cambio rápido y en Ajustes | Nuevo | Botón en cada pantalla y Ajustes › Biblioteca › Visualización | `PresentationM5Test.layoutsAreIndependentPersistentAndBackedUp` | Automatizada |
| Independiente por pantalla, persistente, en las copias | Nuevo | Preferencias propias | `PresentationM5Test` | Automatizada |
| Tema oscuro con detalles rosas | Existía | Las pantallas nuevas usan el tema | Revisión visual de capturas | — |
| 2000 obras, cambio rápido de pestañas, primera y siguientes aperturas, sin conexión, memoria | Nuevo | Medido contra la v1.0.208 | `NavPerfM5Benchmark`, `FirstWorkM5Benchmark` (`docs/m5-rendimiento.md`) | Simulada |
| 210 extensiones, fuentes lentas, rotas o sin conexión | Existía | Simulación repetida | `StageBPerformanceTest` | Simulada |
| Vuelta desde el lector | Existía | No se volvió a medir (M5 no toca el lector) | — | Pendiente |
| Medidas en teléfono | — | No se presentan: «Medición de apertura» las da | — | Teléfono (pendiente) |

## M5-6: tutoriales y documentación (§7)

| Requisito | Pruebas |
|---|---|
| Tutoriales nuevos: Descubrir (4 temas) y presentación de Explorar; actualizados: navegación, Inicio, cuadrículas, revisión MAL | `TutorialsTest` (el índice público coincide con la app; nada no implementado se describe como disponible) |
| Capturas reales de la app con obras inventadas (Descubrir, «Empieza aquí», Explorar en lista y las del recorrido con la barra de seis pestañas) | `DemoTour` (`-Dscreenshots`) |
| Revisión independiente y plugins | `docs/m5-informe-plugins.md` (10 hallazgos, 8 corregidos) |
