# M7 — Estadísticas y objetivos de lectura: especificación

Escrita antes de programar, como pide la autorización de M7 (§11). Al final, la matriz de aceptación
relaciona cada requisito con su prueba; la columna «Resultado» se rellena al cerrar M7.

## 1. Qué guardaba Shiori hasta la v1.0.221 (inventario)

| Registro | Qué guarda | Qué NO permite saber |
|---|---|---|
| `chapter_reads` | Un registro por capítulo terminado **en el lector**, con el momento de la **primera** vez. Incluye lo leído sin conexión (mismo lector). | Relecturas (no se apuntaban). Capítulos marcados a mano o importados de MyAnimeList (no crean registro). Si se leyó sin conexión. |
| `reading_time` | Milisegundos leídos **por día** (todas las obras juntas), sumados al día en que se guardaban (cada minuto o al salir del lector). | De qué obra era ese tiempo. Qué parte de una lectura que cruzaba la medianoche era de cada día (se apuntaba toda al día del guardado). |
| `chapter_progress` | Por capítulo: página, si está terminado y la fecha del último cambio. Los marcados a mano y los importados de MyAnimeList también constan como terminados. | Cómo se terminó (lector, a mano, MyAnimeList, copia). La fecha es la del último cambio, no la de lectura. |
| `history` | Última vez que se abrió cada capítulo. | Las aperturas anteriores. |
| Biblioteca | Estado de lectura, sin fecha de cambio. | Cuándo terminaste una obra. |

Detección de inactividad del lector (se conserva, corregida en M7.1): solo cuenta mientras el lector se ve;
cualquier interacción (pasar página, deslizar dentro de una misma imagen, mover una imagen ampliada, tocar) es
leer, y una pausa sin tocar nada cuenta como mucho 3 minutos **desde la última interacción** (antes se contaban
hacia el final de la pausa: una pausa de 23:58 a 00:10 caía entera en el día siguiente). La duración se mide con
el reloj monotónico del sistema (no salta al cambiar la hora, la zona o el horario de verano) y el reparto entre
días con la fecha local. Al salir, bloquear la pantalla o pasar a segundo plano deja de contar. Mientras el lector
se ve se guarda lo contado cada minuto aunque no se toque nada (sin contar la espera como interacción), así que en
el uso normal un cierre de golpe pierde aproximadamente el último minuto; si falla la escritura en el
almacenamiento, ese tramo se pierde (nunca se cuenta de más). El lector no tiene desplazamiento automático.

## 2. Qué no se inventa

- El tiempo anterior a M7 se queda como estaba: total por día. **No** se reparte entre obras.
- Los capítulos marcados a mano, importados o restaurados antes de M7 constan como «sin origen
  registrado»: cuentan como leídos, pero no como actividad de ningún día.
- Las obras terminadas antes de M7 no tienen fecha: no cuentan para objetivos de «terminar obras».
- Cada dato nuevo dice desde cuándo existe («desde el 22 de diciembre de 2026»): Shiori guarda la
  fecha en que empezó a registrarlo.

## 3. Qué se registra desde M7

Migración 28 → 29 (copia previa automática, como en todas las migraciones), **sin tocar** ninguna tabla
existente salvo una columna nueva:

1. `chapter_reads.offline` (nueva columna; vacía = no se sabe, para lo anterior): el capítulo se leyó
   desde una descarga.
2. `reading_time_work (day, mangaId, millis)`: tiempo por obra y día. Cada tramo de lectura se reparte
   entre los días que cruza (medianoche local; con los cambios de hora de Chile se usa el inicio real
   del día, aunque las 0:00 no existan). Se sigue sumando también al total del día (`reading_time`).
3. `activity_events (chapterId, mangaId, at, kind, offline)`, sin duplicados por (tipo, obra, capítulo,
   momento):
   - `REREAD`: capítulo que ya constaba leído y que vuelves a leer hasta el final sin saltos (una vez
     por apertura). Si constaba leído solo a mano, esa primera lectura real va a `chapter_reads`.
   - `MANUAL`: marcado como leído a mano (no es actividad de lectura).
   - `MAL`: marcado como leído al importar o sincronizar con MyAnimeList (no es actividad).
   - `RESTORE`: terminado por una copia de seguridad antigua que no traía su origen (no es actividad).
   - `WORK_DONE`: tú pasaste una obra a «Completado» en Shiori (no al importar de MyAnimeList ni al
     restaurar). Si la devuelves a otro estado el mismo día, se quita (corrección de un error).
4. `reading_goals`: objetivos (id propio, nombre, tipo, cantidad, periodo, fechas, estado, pausas).

Qué es actividad de lectura: capítulos terminados en el lector (primera vez y relecturas) y tiempo.
Una importación de 200 capítulos de MyAnimeList **no** crea actividad.

## 4. Pantallas

- **Biblioteca › Resumen** (icono de gráfico): selector compacto *Resumen · Actividad · Objetivos*.
  Las cinco pestañas inferiores y los cinco iconos superiores no cambian.
  - Resumen: lo que ya había y además estado de publicación, terminadas, tiempo medio diario y semanal,
    obras con reseña y con marcadores, capítulos leídos por origen y distribución de valoraciones.
    Tocar un grupo abre la Biblioteca con él; al volver, el Resumen sigue donde estaba y la Biblioteca
    recupera sus filtros anteriores.
  - Actividad: periodos (hoy, esta semana, este mes, este año, últimos 7 y 30 días, todo, personalizado)
    con comparación equivalente; gráficos de capítulos y de tiempo por día, semana o mes; mapa de
    actividad; rachas; clasificaciones personales (abren la ficha).
  - Objetivos: crear, editar, pausar, reanudar, finalizar y eliminar (con confirmación); historial.
- **Ficha**: apartado plegado «Tus estadísticas»; solo consulta la base de datos al desplegarlo.

## 5. Reglas de cálculo

- Periodos: semana de lunes a domingo; meses y años naturales; zona horaria del teléfono.
- Comparación: el periodo anterior con la misma duración transcurrida (este mes hasta el día 22 frente
  al mes anterior hasta el día 22; este año hasta el 22 de diciembre frente al año anterior hasta el
  22 de diciembre). «Hoy» se compara con ayer completo y se dice así, sin porcentaje. Sin porcentaje si
  el anterior es 0, y «sin datos» si el periodo anterior es anterior al primer dato guardado.
- Valoraciones: las de M3 (la principal elegida en cada obra); las obras sin valorar no cuentan en
  medias; se muestra cuántas obras hay detrás de cada media.
- Objetivos: el progreso es el del periodo natural en curso (toda la semana, aunque lo crees el
  miércoles). Pausar y reanudar tienen efecto en el momento (M7.1; antes la pausa empezaba al día siguiente) y
  finalizar congela el resultado en ese momento. Los capítulos y las obras terminadas tienen su hora; el tiempo se
  guarda por días, así que la pausa apunta el tiempo leído ese día al pausar y al reanudar. Las pausas hechas en la
  v1.0.223 se siguen leyendo por días (empezaban al día siguiente) y un objetivo finalizado en la v1.0.223 cuenta
  todo el día en que se finalizó. Un periodo en que el objetivo estuvo pausado entero no aparece en el historial. «Días de
  lectura» no admite periodo diario. Ningún objetivo viene creado de serie. Sin notificaciones (M8).
- Rendimiento: todo se calcula fuera del hilo principal a partir de unas pocas consultas agregadas;
  ninguna consulta por tarjeta.

## 6. Copias de seguridad y borrado

- Las copias incluyen los registros nuevos y los objetivos (sin cambiar el número de formato, como en
  M2–M4: las versiones anteriores los ignoran y las copias anteriores se restauran igual).
- Restaurar dos veces no duplica nada (claves naturales; el tiempo se fusiona con el máximo por día y
  obra, como el total diario).
- Los identificadores de obra de la copia se traducen a los del teléfono, como el resto de datos.
- «Borrar todos tus datos de la obra» borra también sus relecturas, orígenes y tiempo por obra; el
  total diario baja en lo que se registró de esa obra desde M7 (lo anterior no se puede separar).
- Eliminar un objetivo no toca ningún dato de lectura.

## 7. Matriz de aceptación

| # | Requisito (autorización M7) | Prueba o comprobación | Resultado |
|---|---|---|---|
| 0.1 | Primera consulta fallida a MyAnimeList: lo autorizado se reintenta, una vez, solo esta cuenta | `MalPendingM61Test.anAuthorizedSyncWhoseFirstListReadFailsIsRetriedAfterRestart` (fallaba antes del arreglo) | Pasa (automática) |
| 0.2 | «Sincronizar ahora» pulsado durante otra sincronización | `MalPendingM61Test.syncNowPressedDuringAnotherSyncRunsAfterIt` (fallaba antes del arreglo) | Pasa (automática) |
| 2 | Selector Resumen / Actividad / Objetivos en Biblioteca › Resumen; cinco pestañas e iconos intactos | `StatsM7UiTest.*`, `LibraryScreenM3Test`, `NavM5Test` | Pasa (automática) |
| 3 | Indicadores del Resumen (vacía, conocida), rachas, origen de los capítulos | `StatsM7Test.summaryNumbersAndStreaks`, `StatsM7Test.emptyLibraryAndNoActivity`, `StatsM7UiTest.summaryGroupsOpenTheLibraryAndComeBackWithThePreviousFilters` | Pasa (automática) |
| 3 | Pulsar un grupo y volver recupera los filtros anteriores | `StatsM7UiTest.summaryGroupsOpenTheLibraryAndComeBackWithThePreviousFilters`, `StatsM7Test.groupFilterShowsOnlyThoseWorks` | Pasa (automática). La posición de desplazamiento del Resumen se conserva porque su pantalla no se destruye al cambiar de apartado (no medido en el teléfono) |
| 4 | Periodos y comparaciones equivalentes, sin % engañosos | `PeriodsM7Test.*` (incluye `worksDoneAreNotComparedWithDaysBeforeTheyWereRecorded`), `StatsM7Test.comparisonNeedsDataBefore` | Pasa (automática) |
| 5 | Gráficos con valores exactos y accesibles, sin animaciones | `PeriodsM7Test.bucketsHaveExactValues`, `StatsM7UiTest.activityChartHasExactValuesAndRankingsOpenTheFicha` (descripción de cada barra) | Pasa (automática). Contraste: colores del tema; sin medir con herramienta |
| 6 | Clasificaciones (reglas M3, muestra) que abren la ficha | `StatsM7Test.rankingsOpenWorksAndShowSamples`, `StatsM7UiTest.activityChartHasExactValuesAndRankingsOpenTheFicha` | Pasa (automática) |
| 7 | Estadísticas por obra: resultados conocidos y sin consultas al abrir la ficha | `WorkStatsM7Test.*`, `StatsM7UiTest.workStatsLoadOnlyWhenExpanded` | Pasa (automática) |
| 8 | Objetivos: tipos y periodos, simultáneos, pausados, historial, final anticipado, intervalo personalizado, sin actividad = 0 | `GoalsM7Test.*` (incluye `daysInPauseDoNotCount`) | Pasa (automática) |
| 8b | Pausa, reanudación y final en el momento (M7.1 §1.5): 10 + pausa + 5 + reanudar + 3 = 13 de 30 (actividad general 18); minutos, días y obras; varias pausas en un día; pausa que cruza el fin de un periodo; finalizar congela; pausas de la v1.0.223; copia restaurada dos veces | `GoalsPauseM71Test` (10) | Pasa (automática) |
| 8 | Objetivos en la interfaz: crear (con validación), pausar, reanudar, finalizar y eliminar con confirmación; ninguno por defecto; los datos de lectura no cambian | `GoalsM7UiTest.createPauseResumeFinishAndDelete`, `ActivityM7Test.deletingAGoalKeepsReadingData` | Pasa (automática) |
| 9 | Sesión de 10 min desde las 23:55 → 5 + 5 min | `ReadingTimeM7Test.sessionAcrossMidnightIsSplit` | Pasa (automática) |
| 9 | Cambio de hora de Chile (abril y septiembre) y fin de año | `ReadingTimeM7Test.chileSpringForwardMidnightDoesNotExist`, `ReadingTimeM7Test.chileFallBackRepeatedHourCountsRealTime`, `ReadingTimeM7Test.newYearSessionGoesToBothYears`, `ReadingTimeM7Test.multiDaySpanIsSplitPerDay` | Pasa (automática) |
| 9 | Importar capítulos de MyAnimeList no crea actividad | `ActivityM7Test.malImportIsNotActivity` | Pasa (automática) |
| 9 | Origen: lector, a mano, MyAnimeList, copia, relectura, sin conexión | `ActivityM7Test.readerReadsAreActivityAndCountOnce`, `manualMarksAreNotActivityAndReaderWinsLater`, `rereadsAreCountedApart`, `markingReadAfterAJumpIsByHandNotActivity`, `downloadedChaptersAreMarkedOffline`, `oldBackupProgressIsMarkedAsRestoredNotActivity` | Pasa (automática) |
| 9b | Saltos con la barra en todos los modos, recorrido completo desde el lector (M7.1 §1.4) | `ReaderJumpM71Test` (8): doble página con 21 páginas (último par 19–20) saltando al final y pasando a la tarjeta → «Marcar como leído» queda a mano y «Siguiente» no lo marca; leer par a par (impar, par y con una panorámica sola) cuenta; última página sola en capítulos pares; salto cerca del final en horizontal; avanzar tras un salto vuelve a contar; vertical con la barra; reabrir un capítulo olvida la lectura de la apertura anterior. Antes de la corrección fallaban 4 | Pasa (automática). En el teléfono: A |
| 9 | Reabrir, cambiar de fuente o restaurar no duplica | `ActivityM7Test.readerReadsAreActivityAndCountOnce`, `noDuplicatesAfterSourceChange`, `backupRoundTripRestoresTwiceWithoutDuplicates` | Pasa (automática) |
| 9 | Obra terminada solo por decisión tuya, deshecha el mismo día | `ActivityM7Test.workDoneOnlyByYouAndUndoneTheSameDay` | Pasa (automática) |
| 9 | Cierre inesperado o inactividad: no cuenta de más | `ReadingTimerM71Test` (reloj controlable, M7.1): pausa 23:58→00:10 = 2 + 1 min, margen desde la última interacción, desplazamiento dentro de una imagen, guardado cada minuto sin repetir ni pasar del margen, pantalla bloqueada, cambio de obra, cambios del reloj del teléfono y de hora de Chile | OK (JVM). Cierre de golpe real: pendiente en el teléfono |
| 10 | Migración 28 → 29 conserva todo y solo añade | `MigrationM7Test.migration28To29OnlyAdds` y las pruebas de migración anteriores (v18 → 29) | Pasa (automática) |
| 10 | Copias nuevas, antiguas y restauración repetida | `ActivityM7Test.backupRoundTripRestoresTwiceWithoutDuplicates`, `ActivityM7Test.oldBackupProgressIsMarkedAsRestoredNotActivity`, `BackupM4Test` | Pasa (automática) |
| 10 | Borrar los datos de una obra | `ActivityM7Test.eraseWorkRemovesItsActivityButKeepsOlderDailyTime`, `ActivityM7Test.eraseNeverTakesTimeFromOtherWorks` | Pasa (automática) |
| 11 | Biblioteca vacía, 1, 200, 2.000 y 10.000 obras (200.000 capítulos) | `StatsM7SizesTest.everySizeGivesExactTotals` (tiempos en `docs/m7-rendimiento.md`) | Pasa (automática) |
| 11 | Sin regresiones frente a la v1.0.221 (Biblioteca, Inicio, ficha, lector) | Mediciones simuladas en `docs/m7-rendimiento.md` | Ver `docs/m7-rendimiento.md`; en el teléfono, pendiente |
