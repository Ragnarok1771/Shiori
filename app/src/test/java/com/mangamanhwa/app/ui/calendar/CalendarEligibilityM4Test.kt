package com.mangamanhwa.app.ui.calendar

import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.room.Room
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.calendar.CheckLevel
import com.mangamanhwa.app.data.calendar.Confidence
import com.mangamanhwa.app.data.calendar.DayBits
import com.mangamanhwa.app.data.calendar.Origin
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.calendar.StatusClaim
import com.mangamanhwa.app.data.calendar.TrackedWork
import com.mangamanhwa.app.data.calendar.TrackingPolicy
import com.mangamanhwa.app.data.calendar.TrackingPrefs
import com.mangamanhwa.app.data.calendar.TranslationState
import com.mangamanhwa.app.data.calendar.WorkTrackingEntity
import com.mangamanhwa.app.data.download.AutoDownloadEntity
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.meta.ExternalMetaEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * Complemento C9 de M4: el Calendario según el estado real de publicación. Las obras terminadas o canceladas
 * (confirmadas) salen del Calendario y de «Otros» sea cual sea el estado personal; las que siguen, están en hiatus
 * o entre temporadas se quedan; las de estado desconocido o contradictorio van aparte («Estado por confirmar»).
 * Salir del Calendario no toca la biblioteca, el progreso, las valoraciones ni la descarga automática.
 * Datos ficticios; base de datos en memoria y sin red.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class CalendarEligibilityM4Test {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val now = System.currentTimeMillis()
    private val today = LocalDate.now()
    private val prefs = TrackingPrefs()
    private val day = DayBits.of(listOf(today.plusDays(2).dayOfWeek))

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager))
    }

    @After fun tearDown() = db.close()

    // ---- Ayudas ----

    private fun entry(id: String, status: ReadingStatus = ReadingStatus.READING, checkedAt: Long = now) =
        LibraryEntity(id, "Obra ficticia $id", null, "ko", status.name, now, now, latestChapter = 40.0, sourceId = "src-$id", lastCheckedAt = checkedAt)

    /** Seguimiento revisado con un día semanal fijo, y el estado que diga la fuente de lectura. */
    private fun tracking(id: String, source: PubStatus? = null, translation: TranslationState? = null, manual: PubStatus? = null) =
        WorkTrackingEntity(
            workId = id,
            sourceStatus = source?.let { sourceText(it) }, sourceOrigin = source?.let { Origin.SOURCE.name }, sourceStatusAt = source?.let { now },
            manualStatus = manual?.name, manualStatusAt = manual?.let { now },
            frequency = "WEEKLY", days = day, confidence = Confidence.HIGH.name, scheduleOrigin = Origin.SOURCE.name,
            samples = 8, lastRelease = now - 5 * 86_400_000L, computedAt = now, translation = translation?.name,
        )

    /** Cómo lo dice una extensión (ongoing, completed, hiatus, cancelled). */
    private fun sourceText(status: PubStatus) = when (status) {
        PubStatus.FINISHED -> "completed"
        PubStatus.CANCELLED -> "cancelled"
        PubStatus.HIATUS -> "hiatus"
        else -> "ongoing"
    }

    private fun mu(status: PubStatus, at: Long = now) = StatusClaim(Origin.MANGAUPDATES, status, Confidence.HIGH, checkedAt = at)

    private fun work(
        id: String,
        personal: ReadingStatus = ReadingStatus.READING,
        source: PubStatus? = null,
        mal: String? = null,
        catalogs: List<StatusClaim> = emptyList(),
        translation: TranslationState? = null,
        auto: Boolean = false,
    ): TrackedWork = TrackedWork.build(entry(id, personal), tracking(id, source, translation), mal, mal?.let { now }, auto, prefs, today, catalogs)

    private fun calendar(vararg works: TrackedWork) = CalendarViewModel.build(works.toList(), prefs, today)

    private fun CalendarState.dayIds() = weeks.values.flatten().flatMap { d -> d.items.map { it.work.workId } }.toSet()
    private fun CalendarState.group(title: String) = others.firstOrNull { it.title == title }?.items?.map { it.first.workId }.orEmpty()
    private fun CalendarState.otherIds() = others.flatMap { g -> g.items.map { it.first.workId } }.toSet()

    // ---- 1–4: lo que sigue publicándose o está en pausa se queda ----

    @Test fun e01_ongoingStaysOnItsDay() {
        val w = work("w:e1", mal = "currently_publishing")
        assertTrue(w.inclusion.included)
        assertFalse(w.inclusion.review)
        assertEquals(CheckLevel.FULL, w.inclusion.level)
        assertTrue("w:e1" in calendar(w).dayIds())
    }

    @Test fun e02_hiatusStaysInOthersWithFewerChecks() {
        val w = work("w:e2", mal = "on_hiatus")
        assertTrue(w.inclusion.included)
        assertEquals(CheckLevel.REDUCED, w.inclusion.level)
        assertNull(w.next)
        assertEquals(listOf("w:e2"), calendar(w).group("Hiatus o pausa indefinida")) // M8 §2.1: grupos separados
    }

    @Test fun e03_betweenSeasonsStays() {
        val w = work("w:e3", catalogs = listOf(mu(PubStatus.SEASON_BREAK)))
        assertEquals(PubStatus.SEASON_BREAK, w.pub)
        assertTrue(w.inclusion.included)
        assertEquals(listOf("w:e3"), calendar(w).group("Entre temporadas")) // M8 §2.1: grupos separados
    }

    @Test fun e04_indefinitePauseIsNotFinished() {
        // Hiatus indefinido (y un hueco largo sin capítulos): sigue en el Calendario, no se da por terminada.
        val w = TrackedWork.build(
            entry("w:e4"), tracking("w:e4").copy(lastRelease = now - 400L * 86_400_000L), "on_hiatus", now, false, prefs, today,
        )
        assertEquals(PubStatus.HIATUS, w.pub)
        assertTrue(w.inclusion.included)
        assertTrue("w:e4" in calendar(w).otherIds())
        // Un hueco largo sin estado de catálogo tampoco la da por terminada.
        val quiet = TrackedWork.build(entry("w:e4b"), tracking("w:e4b", PubStatus.ONGOING).copy(lastRelease = now - 400L * 86_400_000L), null, null, false, prefs, today)
        assertEquals(PubStatus.ONGOING, quiet.pub)
        assertTrue(quiet.inclusion.included)
    }

    /** Auditoría M4 §7: «En pausa indefinida» es un estado propio (MangaUpdates o a mano) y sigue en el Calendario. */
    @Test fun e04b_indefinitePauseIsItsOwnState() {
        assertEquals(PubStatus.INDEFINITE_PAUSE, PubStatus.fromMangaUpdates("120 Chapters (Indefinite Hiatus)"))
        assertEquals(PubStatus.HIATUS, PubStatus.fromMangaUpdates("120 Chapters (Hiatus)"))
        val w = work("w:e4c", catalogs = listOf(mu(PubStatus.INDEFINITE_PAUSE)))
        assertEquals(PubStatus.INDEFINITE_PAUSE, w.pub)
        assertTrue(w.inclusion.included)
        assertEquals(listOf("w:e4c"), calendar(w).group("Hiatus o pausa indefinida")) // M8 §2.1: grupos separados
    }

    // ---- 5–6: terminada o cancelada sale, aunque la sigas leyendo ----

    @Test fun e05_finishedButStillReadingLeavesTheCalendar() {
        val w = work("w:e5", mal = "finished", translation = TranslationState.COMPLETE)
        assertEquals(ReadingStatus.READING, w.personal)
        assertFalse(w.inclusion.included)
        assertNull(w.next)
        val state = calendar(w, work("w:otra", mal = "currently_publishing"))
        assertFalse("w:e5" in state.dayIds())
        assertFalse("w:e5" in state.otherIds())
    }

    @Test fun e06_cancelledButStillReadingLeavesTheCalendar() {
        val w = work("w:e6", mal = "discontinued", translation = TranslationState.COMPLETE)
        assertEquals(PubStatus.CANCELLED, w.pub)
        assertFalse(w.inclusion.included)
        val state = calendar(w)
        assertFalse("w:e6" in state.dayIds() + state.otherIds())
        assertTrue(state.noneFollowed)
    }

    // ---- 7–8: desconocida y contradictoria van aparte ----

    /** Revisada, pero sin ritmo calculable (sin día fijo). */
    private fun noSchedule(id: String) = TrackedWork.build(
        entry(id), tracking(id).copy(frequency = "UNKNOWN", days = 0, confidence = null, samples = 0), null, null, false, prefs, today,
    )

    @Test fun e07_unknownGoesToItsOwnGroup() {
        val w = noSchedule("w:e7")
        assertEquals(PubStatus.UNKNOWN, w.pub)
        assertTrue(w.inclusion.included)
        assertTrue(w.inclusion.review)
        assertEquals(CheckLevel.FULL, w.inclusion.level)
        val state = calendar(w, work("w:hiatus", mal = "on_hiatus"))
        assertFalse("w:e7" in state.dayIds())
        assertEquals(listOf("w:e7"), state.group("Estado por confirmar"))
        // No se mezcla con las que están en pausa ni con las que no tienen día fijo.
        assertFalse("w:e7" in state.others.flatMap { g -> g.items.map { it.first.workId }.takeIf { g.title != "Estado por confirmar" }.orEmpty() })
        // Sin revisar todavía: va a «Pendientes de revisar», no a sus días.
        val unchecked = TrackedWork.build(entry("w:e7b"), null, null, null, false, prefs, today)
        assertEquals(listOf("w:e7b"), calendar(unchecked).group("Pendientes de revisar"))
        // Estado desconocido pero con un ritmo real de capítulos: el Calendario muestra cuándo llegan, se queda en su día.
        val rhythm = work("w:e7c")
        assertEquals(PubStatus.UNKNOWN, rhythm.pub)
        assertTrue("w:e7c" in calendar(rhythm).dayIds())
    }

    @Test fun e08_contradictoryIsResolvedByReliabilityAndRecency() {
        // MAL dice terminada (consultada hace un año) y MangaUpdates, de hoy, también terminada: no hay disputa.
        val agree = work("w:e8a", mal = "finished", catalogs = listOf(mu(PubStatus.FINISHED)), translation = TranslationState.COMPLETE)
        assertFalse(agree.inclusion.included)
        // Un catálogo dice terminada y otro, igual de reciente, que sigue: por confirmar, aparte.
        val disputed = TrackedWork.build(
            entry("w:e8b"), tracking("w:e8b"), "finished", now, false, prefs, today, listOf(mu(PubStatus.ONGOING, now)),
        )
        if (disputed.pub == PubStatus.DISPUTED) {
            assertTrue(disputed.inclusion.review)
            assertEquals(CheckLevel.REDUCED, disputed.inclusion.level)
            // M4.2 §4.1 (cambio de regla): con un ritmo fiable y vivo conserva su día aunque el estado esté por confirmar.
            assertTrue(disputed.keepsDay)
            assertTrue("w:e8b" in calendar(disputed).dayIds())
            val quiet = TrackedWork.build(
                entry("w:e8b"), tracking("w:e8b").copy(lastRelease = now - 60 * 86_400_000L), "finished", now, false, prefs, today, listOf(mu(PubStatus.ONGOING, now)),
            )
            assertEquals(listOf("w:e8b"), calendar(quiet).group("Estado por confirmar"))
        } else {
            // Si la resolución da prioridad a uno (fiable y más reciente), se aplica sin inventar nada.
            assertTrue(disputed.pub == PubStatus.FINISHED || disputed.pub == PubStatus.ONGOING)
        }
        // «Terminada» solo según la extensión de lectura (que a menudo indica el fin de su traducción): sin confirmar.
        // M4.2 §4.1 (cambio de regla): con un ritmo fiable y vivo conserva su día; sin él, aparte (sin fecha inventada).
        val sourceOnly = work("w:e8c", source = PubStatus.FINISHED)
        assertEquals(PubStatus.FINISHED, sourceOnly.pub)
        assertTrue(sourceOnly.inclusion.included)
        assertTrue(sourceOnly.inclusion.review)
        assertTrue("w:e8c" in calendar(sourceOnly).dayIds())
        val stale = TrackedWork.build(
            entry("w:e8c"), tracking("w:e8c", PubStatus.FINISHED).copy(lastRelease = now - 60 * 86_400_000L), null, null, false, prefs, today,
        )
        assertEquals(null, stale.next)
        assertEquals(listOf("w:e8c"), calendar(stale).group("Estado por confirmar"))
        // Una corrección manual manda.
        val manual = TrackedWork.build(entry("w:e8d"), tracking("w:e8d", manual = PubStatus.ONGOING), "finished", now, false, prefs, today)
        assertTrue(manual.inclusion.included)
        assertFalse(manual.inclusion.review)
    }

    // ---- 9–10: cambios de estado ----

    @Test fun e09_activeToFinishedLeavesAndStopsCatalogQueries() = runBlocking {
        db.libraryDao().upsert(entry("w:e9"))
        db.trackingDao().upsert(listOf(tracking("w:e9")))
        db.externalMetaDao().upsert(meta("w:e9", PubStatus.ONGOING))
        assertEquals(listOf("w:e9"), repository.followedIds())
        // El catálogo pasa a «terminada».
        db.externalMetaDao().upsert(meta("w:e9", PubStatus.FINISHED, total = 40))
        db.trackingDao().upsert(listOf(tracking("w:e9", translation = TranslationState.COMPLETE)))
        val w = repository.tracking.tracked(db.libraryDao().getAll(), today).single()
        assertEquals(PubStatus.FINISHED, w.pub)
        assertFalse(w.inclusion.included)
        assertEquals(CheckLevel.NONE, w.inclusion.level)
        assertTrue(repository.followedIds().isEmpty())
        assertNotNull(repository.notFollowedReason("w:e9"))
        // Se conserva el historial de publicaciones (no se borra la fila de seguimiento).
        assertNotNull(db.trackingDao().get("w:e9")?.lastRelease)
    }

    @Test fun e10_returnFromHiatusComesBackOnItsDay() {
        val paused = work("w:e10", mal = "on_hiatus")
        assertTrue("w:e10" in calendar(paused).group("Hiatus o pausa indefinida"))
        val back = work("w:e10", mal = "currently_publishing")
        val state = calendar(back)
        assertTrue("w:e10" in state.dayIds())
        assertFalse("w:e10" in state.otherIds())
    }

    // ---- 11–13 ----

    @Test fun e11_othersIsNotADumpForFinishedOrUnknownWorks() {
        val state = calendar(
            work("w:fin", mal = "finished", translation = TranslationState.COMPLETE),
            work("w:can", mal = "discontinued"),
            noSchedule("w:unk"),
            work("w:hia", mal = "on_hiatus"),
            work("w:ong", mal = "currently_publishing"),
        )
        assertFalse("w:fin" in state.otherIds())
        assertFalse("w:can" in state.otherIds())
        assertEquals(listOf("w:hia"), state.group("Hiatus o pausa indefinida"))
        assertEquals(listOf("w:unk"), state.group("Estado por confirmar"))
        assertTrue("w:ong" in state.dayIds())
    }

    @Test fun e12_finishedOriginalWithIncompleteTranslationKeepsTranslationChecks() = runBlocking {
        val w = work("w:e12", mal = "finished", translation = TranslationState.PENDING)
        assertFalse(w.inclusion.included)
        assertEquals(CheckLevel.TRANSLATION, w.inclusion.level)
        assertEquals(TrackingPolicy.REDUCED_HOURS, TrackingPolicy.intervalHours(w.inclusion.level, false, prefs))
        assertFalse("w:e12" in calendar(w).dayIds() + calendar(w).otherIds())
        // En la base de datos: se siguen avisando sus capítulos traducidos (no se calla como «no seguida»).
        db.libraryDao().upsert(entry("w:e12"))
        db.trackingDao().upsert(listOf(tracking("w:e12", translation = TranslationState.PENDING, manual = PubStatus.FINISHED)))
        assertNull(repository.notFollowedReason("w:e12"))
        // Sin saber si la traducción está completa, también se siguen buscando capítulos traducidos.
        assertEquals(CheckLevel.TRANSLATION, work("w:e12b", mal = "finished").inclusion.level)
    }

    @Test fun e13_autoDownloadsAreKept() = runBlocking {
        db.libraryDao().upsert(entry("w:e13", checkedAt = now - 25 * 3_600_000L))
        db.trackingDao().upsert(listOf(tracking("w:e13", translation = TranslationState.COMPLETE, manual = PubStatus.FINISHED).copy(historyImportedAt = now, datesReviewedAt = now)))
        db.autoDownloadDao().upsert(listOf(AutoDownloadEntity("w:e13", enabledAt = now)))
        val w = repository.tracking.tracked(db.libraryDao().getAll(), today).single()
        assertFalse(w.inclusion.included)
        assertEquals(CheckLevel.MINIMAL, w.inclusion.level)
        // Se sigue comprobando una vez al día por su descarga automática; la suscripción no se toca.
        assertEquals(listOf("w:e13"), repository.tracking.duePeriodic(db.libraryDao().getAll(), now).map { it.mangaId })
        assertEquals(listOf("w:e13"), db.autoDownloadDao().all().map { it.workId })
    }

    // ---- 14: biblioteca y progreso intactos ----

    @Test fun e14_libraryAndProgressAreUntouched() = runBlocking {
        val before = entry("w:e14").copy(knownChapter = 31.0, newCount = 2)
        db.libraryDao().upsert(before)
        db.trackingDao().upsert(listOf(tracking("w:e14", translation = TranslationState.COMPLETE, manual = PubStatus.FINISHED)))
        db.autoDownloadDao().upsert(listOf(AutoDownloadEntity("w:e14", enabledAt = now)))
        val vm = CalendarViewModel(repository)
        rule.setContent { MangaTheme { androidx.compose.material3.Surface { CalendarScreen(vm, onOpenManga = {}) } } }
        rule.waitUntil(10_000) { rule.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.state.value != null }
        assertFalse("w:e14" in vm.state.value!!.dayIds() + vm.state.value!!.otherIds())
        repository.followedIds()
        repository.tracking.duePeriodic(db.libraryDao().getAll(), now)
        // Sigue en la biblioteca, con el mismo estado personal, progreso y novedades; la descarga automática sigue.
        assertEquals(before, db.libraryDao().get("w:e14"))
        assertEquals(1, db.autoDownloadDao().all().size)
        assertEquals(PubStatus.FINISHED.name, db.trackingDao().get("w:e14")?.manualStatus)
        Unit
    }

    // ---- 15: sin parpadeo al pasar a terminada ----

    @Test fun e15_noFlickerWhenAWorkFinishes() = runBlocking {
        db.libraryDao().upsert(entry("w:a"))
        db.libraryDao().upsert(entry("w:b"))
        db.trackingDao().upsert(listOf(tracking("w:a", manual = PubStatus.ONGOING), tracking("w:b", manual = PubStatus.ONGOING)))
        val vm = CalendarViewModel(repository)
        rule.setContent { MangaTheme { androidx.compose.material3.Surface { CalendarScreen(vm, onOpenManga = {}) } } }
        rule.waitUntil(10_000) { rule.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.state.value?.dayIds()?.size == 2 }
        db.trackingDao().upsert(listOf(tracking("w:b", translation = TranslationState.COMPLETE, manual = PubStatus.FINISHED)))
        repeat(10) { round ->
            db.libraryDao().upsert(entry("w:a").copy(updatedAt = now + round))
            rule.waitForIdle()
            assertTrue(rule.onAllNodesWithTag(CALENDAR_LOADING_TAG).fetchSemanticsNodes().isEmpty())
            assertTrue(rule.onAllNodesWithText("Añade obras a tu biblioteca", substring = true).fetchSemanticsNodes().isEmpty())
            assertTrue("w:a" in vm.state.value!!.dayIds())
        }
        rule.waitUntil(10_000) { rule.onAllNodes(isRoot()).fetchSemanticsNodes(); vm.state.value?.dayIds() == setOf("w:a") }
        assertFalse("w:b" in vm.state.value!!.otherIds())
        Unit
    }

    // ---- 16: menos consultas ----

    @Test fun e16_finishedWorksAreQueriedLess() = runBlocking {
        val old = now - 7 * 3_600_000L
        db.libraryDao().upsert(entry("w:act", checkedAt = old))
        db.libraryDao().upsert(entry("w:done", checkedAt = old))
        db.libraryDao().upsert(entry("w:tr", checkedAt = old))
        db.trackingDao().upsert(
            listOf(
                tracking("w:act", manual = PubStatus.ONGOING),
                tracking("w:done", translation = TranslationState.COMPLETE, manual = PubStatus.FINISHED),
                tracking("w:tr", translation = TranslationState.PENDING, manual = PubStatus.FINISHED),
            ).map { it.copy(historyImportedAt = now, datesReviewedAt = now) },
        )
        // Los catálogos (MangaUpdates) solo se consultan para las obras que siguen en el Calendario.
        assertEquals(listOf("w:act"), repository.followedIds())
        // A las 7 horas solo toca la activa; la terminada completa ya no se comprueba nunca.
        assertEquals(listOf("w:act"), repository.tracking.duePeriodic(db.libraryDao().getAll(), now).map { it.mangaId })
        val dayLater = now + 18 * 3_600_000L
        assertEquals(setOf("w:act", "w:tr"), repository.tracking.duePeriodic(db.libraryDao().getAll(), dayLater).map { it.mangaId }.toSet())
        val monthLater = now + 30L * 86_400_000L
        assertFalse("w:done" in repository.tracking.duePeriodic(db.libraryDao().getAll(), monthLater).map { it.mangaId })
    }

    private fun meta(id: String, status: PubStatus, total: Int? = null) = ExternalMetaEntity(
        workId = id, service = Origin.MANGAUPDATES.name, externalId = "mu-$id", url = null, title = "Obra ficticia $id", type = null, year = null,
        status = status.name, statusText = status.name, totalChapters = total, authors = "", altTitles = "", identity = Confidence.HIGH.name,
        matchNote = null, dataUpdatedAt = null, fetchedAt = now, error = null,
    )

}
