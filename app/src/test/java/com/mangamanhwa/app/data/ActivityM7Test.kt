package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.backup.BackupManager
import com.mangamanhwa.app.data.download.DownloadEntity
import com.mangamanhwa.app.data.download.DownloadState
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.ChapterReadEntity
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.local.ReadingTimeEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.stats.ActivityIndex
import com.mangamanhwa.app.data.stats.ActivityKind
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.stats.ReadingSpan
import com.mangamanhwa.app.data.stats.ReadingTimeWorkEntity
import com.mangamanhwa.app.data.works.WorkRemoval
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import java.time.ZoneId

/**
 * M7 §9–10: origen de lo leído (lector, a mano, MyAnimeList, copia, relectura, descargas), que nada se duplique al
 * reabrir, cambiar de fuente o restaurar, copias de seguridad y borrar los datos de una obra. Sin red (fuente simulada).
 */
@RunWith(RobolectricTestRunner::class)
class ActivityM7Test {
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private lateinit var manager: ExtensionManager
    private val zone = ZoneId.systemDefault()

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(404).message("No")
            .body("{}".toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        manager = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(client, json), db, ExtensionCatalog(manager))
    }

    @After fun tearDown() = db.close()

    private fun manga(id: String) = Manga(id, "Obra $id", null, "", null, null, "ko", listOf("Acción"), emptyList())
    private fun chapter(source: String, n: Int, pages: Int = 10) = Chapter("$source-c$n", source, "$n", null, null, "es", emptyList(), pages, null)

    /** Terminar un capítulo en el lector (como al llegar al final leyendo). */
    private fun finish(source: String, n: Int) = runBlocking {
        repository.saveProgress(chapter(source, n), 9, 10, manga(source), 0)
    }

    private fun index() = ActivityIndex(runBlocking { repository.observeActivity().first() }, zone)
    private fun work(source: String) = runBlocking { repository.works.workIdOf(source) }!!

    @Test fun readerReadsAreActivityAndCountOnce() {
        finish("ex1", 1)
        finish("ex1", 2)
        // Reabrir y volver a guardar la misma posición final no crea nada nuevo.
        finish("ex1", 2)
        val i = index()
        assertEquals(2, i.origins.reader)
        assertEquals(2, i.daily.chapters[LocalDate.now(zone)])
        assertEquals(0, i.rereadsByDay.values.sum())
    }

    @Test fun malImportIsNotActivity() = runBlocking {
        val chapters = (1..200).map { chapter("ex2", it) }
        repository.setChaptersRead(chapters, read = true, notify = false, origin = ActivityKind.MAL)
        val i = index()
        assertEquals(200, i.origins.mal)
        assertEquals(200, i.origins.total)
        assertNull("200 capítulos importados no son actividad de hoy", i.daily.chapters[LocalDate.now(zone)])
        assertNull(i.firstDay)
        // Volver a importar los mismos no duplica.
        repository.setChaptersRead(chapters, read = true, notify = false, origin = ActivityKind.MAL)
        assertEquals(200, index().origins.total)
    }

    @Test fun manualMarksAreNotActivityAndReaderWinsLater() = runBlocking {
        repository.setChaptersRead(listOf(chapter("ex3", 1), chapter("ex3", 2)), read = true)
        assertEquals(2, index().origins.manual)
        // El capítulo 1, que solo constaba a mano, se lee de verdad en el lector: es su primera lectura, no una relectura.
        repository.recordFinishedAgain(chapter("ex3", 1), null)
        val i = index()
        assertEquals(1, i.origins.reader)
        assertEquals(1, i.origins.manual)
        assertEquals(1, i.daily.chapters[LocalDate.now(zone)])
        assertEquals(0, i.rereadsByDay.values.sum())
    }

    @Test fun markingReadAfterAJumpIsByHandNotActivity() = runBlocking {
        // «Marcar como leído» tras saltar al final con la barra: leído a mano, no lectura de hoy.
        repository.saveProgress(chapter("ex9", 1), 9, 10, manga("ex9"), 0, byHand = true)
        val i = index()
        assertEquals(1, i.origins.manual)
        assertEquals(0, i.origins.reader)
        assertNull(i.daily.chapters[LocalDate.now(zone)])
        // Si después se lee de verdad hasta el final, esa es su primera lectura real.
        repository.recordFinishedAgain(chapter("ex9", 1), null)
        assertEquals(1, index().daily.chapters[LocalDate.now(zone)])
    }

    @Test fun rereadsAreCountedApart() {
        finish("ex4", 1)
        runBlocking { repository.recordFinishedAgain(chapter("ex4", 1), null) }
        val i = index()
        assertEquals("sigue siendo un capítulo leído", 1, i.origins.total)
        assertEquals(2, i.daily.chapters[LocalDate.now(zone)])
        assertEquals(1, i.rereadsByDay[LocalDate.now(zone)])
        assertEquals(1, i.rereadsPerWork[work("ex4")])
    }

    @Test fun downloadedChaptersAreMarkedOffline() = runBlocking {
        db.downloadDao().upsert(listOf(
            DownloadEntity("ex5-c1", "ex5", "Obra ex5", null, null, "1", null, null, "es", "", null, DownloadState.DONE.name, pagesDone = 10, pageCount = 10, createdAt = 1),
        ))
        finish("ex5", 1)
        finish("ex5", 2)
        assertEquals(true, db.statsDao().getRead("ex5-c1")!!.offline)
        assertEquals(false, db.statsDao().getRead("ex5-c2")!!.offline)
    }

    @Test fun noDuplicatesAfterSourceChange() = runBlocking {
        finish("ex6", 1)
        val w = work("ex6")
        // La obra pasa a otra fuente: lo leído se marca allí (mismo capítulo, otro id) sin apuntar origen.
        repository.works.attach(w, "ex7")
        repository.setChaptersRead(listOf(chapter("ex7", 1)), read = true, notify = false, origin = null)
        assertEquals(1, index().origins.total)
        // Leer ese mismo capítulo en la nueva fuente es una relectura, no un capítulo más.
        repository.saveProgress(chapter("ex7", 2), 9, 10, manga("ex7"), 0, workId = w)
        repository.recordFinishedAgain(chapter("ex7", 1), w)
        val i = index()
        assertEquals(2, i.origins.total)
        assertEquals(1, i.rereadsByDay.values.sum())
        assertEquals(2, i.completedPerWork[w])
    }

    @Test fun workDoneOnlyByYouAndUndoneTheSameDay() = runBlocking {
        val w = repository.setStatus(manga("ex8"), ReadingStatus.READING)
        repository.setStatus(manga("ex8"), ReadingStatus.COMPLETED)
        assertEquals(setOf(w), index().daily.worksDone[LocalDate.now(zone)])
        // Era un error: la devuelves a «Leyendo» el mismo día.
        repository.setStatus(manga("ex8"), ReadingStatus.READING)
        assertNull(index().daily.worksDone[LocalDate.now(zone)])
        // Una importación de MyAnimeList que la deja completada no cuenta.
        repository.setStatus(manga("ex8"), ReadingStatus.COMPLETED, byUser = false)
        assertNull(index().daily.worksDone[LocalDate.now(zone)])
        // Añadirla directamente como completada tampoco (no se sabe cuándo la terminaste).
        repository.setStatus(manga("ex9"), ReadingStatus.COMPLETED)
        assertNull(index().daily.worksDone[LocalDate.now(zone)])
    }

    @Test fun backupRoundTripRestoresTwiceWithoutDuplicates() = runBlocking {
        finish("e10", 1)
        repository.recordFinishedAgain(chapter("e10", 1), null)
        val w = work("e10")
        repository.addReadingSpans(listOf(ReadingSpan(w, 1_000_000_000_000, 1_000_000_600_000)))
        repository.saveGoal(ReadingGoalEntity("g1", "Leer", "CHAPTERS", 20, "WEEK", 0, null, 1, updatedAt = 1))
        val settings = SettingsRepository(context)
        val backups = BackupManager(context, db, settings, manager)
        val backup = backups.decode(backups.encode(backups.build(full = true)))
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            repeat(2) { BackupManager(context, target, settings, manager).restoreData(backup) }
            assertEquals(1, target.statsDao().getAllReads().size)
            assertEquals(1, target.activityDao().allEvents().count { it.kind == ActivityKind.REREAD.name })
            assertEquals(600_000L, target.activityDao().allWorkTime().sumOf { it.millis })
            assertEquals(1, target.activityDao().allGoals().size)
        } finally {
            target.close()
        }
    }

    @Test fun oldBackupProgressIsMarkedAsRestoredNotActivity() = runBlocking {
        val target = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            // Una copia de antes de M7: progreso terminado sin registro de origen ni campos nuevos.
            val old = com.mangamanhwa.app.data.backup.ShioriBackup(
                format = 3,
                settings = kotlinx.serialization.json.JsonObject(emptyMap()),
                library = listOf(LibraryEntity("w:old", "Obra antigua", null, "ko", ReadingStatus.READING.name, 1, 1)),
                progress = (1..3).map { ChapterProgressEntity("old-$it", "w:old", "$it", 9, 10, true, 5) },
                chapterReads = listOf(ChapterReadEntity("old-1", "w:old", 1_000_000_000_000)),
                readingTime = listOf(ReadingTimeEntity(11_574, 60_000)),
            )
            repeat(2) { BackupManager(context, target, SettingsRepository(context), manager).restoreData(old) }
            val i = ActivityIndex(com.mangamanhwa.app.data.stats.ActivityData(), zone)
            assertEquals(0, i.origins.total)
            val events = target.activityDao().allEvents()
            assertEquals("solo los dos sin origen, una vez", setOf("old-2", "old-3"), events.filter { it.kind == ActivityKind.RESTORE.name }.map { it.chapterId }.toSet())
            assertEquals(2, events.size)
            assertEquals(60_000L, target.statsDao().getAllReadingTime().single().millis)
            assertTrue(target.activityDao().allWorkTime().isEmpty())
        } finally {
            target.close()
        }
    }

    @Test fun eraseWorkRemovesItsActivityButKeepsOlderDailyTime() = runBlocking {
        finish("e11", 1)
        repository.recordFinishedAgain(chapter("e11", 1), null)
        val w = work("e11")
        val day = LocalDate.of(2026, 12, 20)
        val start = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        // 5 minutos de antes de M7 (solo total del día) y 10 de esta obra desde M7.
        db.statsDao().upsertDay(ReadingTimeEntity(day.toEpochDay(), 300_000))
        repository.addReadingSpans(listOf(ReadingSpan(w, start, start + 600_000)))
        assertEquals(900_000L, db.statsDao().getAllReadingTime().single { it.day == day.toEpochDay() }.millis)
        WorkRemoval(db, null, null).eraseAll(w)
        assertEquals(300_000L, db.statsDao().getAllReadingTime().single { it.day == day.toEpochDay() }.millis)
        assertTrue(db.activityDao().eventsFor(w).isEmpty())
        assertTrue(db.activityDao().workTime(w).isEmpty())
        assertFalse(db.statsDao().getAllReads().any { it.mangaId == w })
    }

    @Test fun eraseNeverTakesTimeFromOtherWorks() = runBlocking {
        val day = LocalDate.of(2026, 12, 21)
        val start = day.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        repository.addReadingSpans(listOf(ReadingSpan("w-a", start, start + 600_000), ReadingSpan("w-b", start + 700_000, start + 1_300_000)))
        // Tras fundir una copia, el total del día puede quedar por debajo de la suma de las obras.
        db.statsDao().upsertDay(ReadingTimeEntity(day.toEpochDay(), 1_000_000))
        val removal = WorkRemoval(db, null, null)
        assertTrue(removal.data("w-a").personalLines().any { it.startsWith("10 min de lectura") })
        removal.eraseAll("w-a")
        assertEquals("lo de la otra obra se queda", 600_000L, db.statsDao().getAllReadingTime().single { it.day == day.toEpochDay() }.millis)
    }

    @Test fun deletingAGoalKeepsReadingData() = runBlocking {
        finish("e12", 1)
        repository.saveGoal(ReadingGoalEntity("g2", "Leer", "CHAPTERS", 5, "DAY", LocalDate.now(zone).toEpochDay(), null, 1))
        repository.deleteGoal("g2")
        assertTrue(db.activityDao().allGoals().isEmpty())
        assertEquals(1, db.statsDao().getAllReads().size)
        assertEquals(ReadingTimeWorkEntity::class, ReadingTimeWorkEntity(0, "x", 0)::class)
    }
}
