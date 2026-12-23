package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.calendar.Confidence
import com.mangamanhwa.app.data.calendar.DayBits
import com.mangamanhwa.app.data.calendar.Frequency
import com.mangamanhwa.app.data.calendar.Origin
import com.mangamanhwa.app.data.calendar.PatternResult
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.calendar.PublicationPattern
import com.mangamanhwa.app.data.calendar.PublicationTracker
import com.mangamanhwa.app.data.calendar.ReleaseEntity
import com.mangamanhwa.app.data.calendar.TrackedWork
import com.mangamanhwa.app.data.calendar.TrackingPolicy
import com.mangamanhwa.app.data.calendar.TrackingPrefs
import com.mangamanhwa.app.data.calendar.TranslationState
import com.mangamanhwa.app.data.calendar.WorkTrackingEntity
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.works.WorkRefEntity
import com.mangamanhwa.app.ui.calendar.CalendarViewModel
import com.mangamanhwa.app.ui.detail.publicationSummary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * M4.1 §5 (pruebas 17–20 de §13 y lo que las rodea): el ritmo demostrado no se pierde por una revisión con menos
 * datos; el fin de la publicación solo lo confirman orígenes explícitos; la misma etiqueta en Biblioteca, ficha y
 * Calendario; el Calendario se rehace al vincular con MyAnimeList. Datos ficticios, sin red.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CalendarM41Test {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var tracker: PublicationTracker
    private val zone: ZoneId = ZoneOffset.UTC
    private val now: Instant = Instant.parse("2026-12-21T12:00:00Z")
    private val today = LocalDate.now()
    private val prefs = TrackingPrefs()
    private val day = 86_400_000L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        tracker = PublicationTracker(db) { prefs }
    }

    @After fun tearDown() = db.close()

    private fun proven(last: Instant = now.minusSeconds(5 * 86_400L), samples: Int = 8) =
        PatternResult(Frequency.WEEKLY, setOf(DayOfWeek.MONDAY), Confidence.HIGH, Origin.TRANSLATION_DATES, samples, "8 publicaciones, la mayoría en lunes.", last, 7)

    private val nothing = PatternResult(Frequency.UNKNOWN, emptySet(), Confidence.NONE, Origin.NONE, 0, "No hay fechas de publicación recientes.", null)

    private fun entry(id: String) = LibraryEntity(id, "Obra ficticia $id", null, "ko", ReadingStatus.READING.name, 1L, 1L, latestChapter = 40.0, sourceId = "src-$id", lastCheckedAt = 1L)

    // ---- §5.3: fin confirmado solo con orígenes explícitos ----

    @Test fun endConfirmedOnlyWithExplicitOrigins() {
        listOf(Origin.MANUAL, Origin.MAL, Origin.MANGAUPDATES, Origin.ANILIST, Origin.MANGADEX).forEach { assertTrue(it.name, TrackingPolicy.endConfirmed(it)) }
        listOf(Origin.SOURCE, Origin.NONE, Origin.CATALOGS, Origin.DETECTED, Origin.TRANSLATION_DATES, Origin.PREVIOUS).forEach {
            assertFalse(it.name, TrackingPolicy.endConfirmed(it))
        }
        // Terminada sin origen (ausente): no sale del Calendario, va a «Estado por confirmar».
        val inclusion = TrackingPolicy.decide(ReadingStatus.READING, prefs, PubStatus.FINISHED, TranslationState.UNKNOWN, false, Origin.NONE)
        assertTrue(inclusion.included)
        assertTrue(inclusion.review)
    }

    // ---- §5.2 / prueba 18: el ritmo demostrado se conserva ----

    @Test fun provenRhythmSurvivesARevisionWithLessData() {
        val kept = PublicationPattern.keepProven(proven(), nothing, now)
        assertEquals(Frequency.WEEKLY, kept.frequency)
        assertEquals(setOf(DayOfWeek.MONDAY), kept.days)
        assertTrue(kept.reason, kept.reason.contains("se conserva"))
        // Con tantas publicaciones o más manda lo nuevo (un cambio real de ritmo).
        val newer = PatternResult(Frequency.WEEKLY, setOf(DayOfWeek.FRIDAY), Confidence.HIGH, Origin.TRANSLATION_DATES, 8, "nuevo", now)
        assertEquals(newer, PublicationPattern.keepProven(proven(), newer, now))
        // Sin salir nada en más de 45 días no se inventan fechas: se deja de usar.
        assertEquals(nothing, PublicationPattern.keepProven(proven(last = now.minusSeconds(60 * 86_400L)), nothing, now))
        // Un ritmo que no estaba demostrado (confianza baja) no se conserva.
        assertEquals(nothing, PublicationPattern.keepProven(proven().copy(confidence = Confidence.LOW), nothing, now))
    }

    @Test fun refreshKeepsTheDayWhenTheHistoryGivesNothingNew() = runBlocking {
        db.trackingDao().upsert(
            listOf(
                WorkTrackingEntity(
                    "w:r1", frequency = "WEEKLY", days = DayBits.of(listOf(DayOfWeek.MONDAY)), confidence = "HIGH",
                    scheduleOrigin = Origin.TRANSLATION_DATES.name, samples = 8, scheduleReason = "8 publicaciones", lastRelease = now.minusSeconds(5 * 86_400L).toEpochMilli(),
                ),
            ),
        )
        // Revisión fallida o incompleta: nada nuevo en el historial (aquí, vacío).
        tracker.refresh("w:r1", null, null, PubStatus.ONGOING, now, zone)
        val row = db.trackingDao().get("w:r1")!!
        assertEquals("WEEKLY", row.frequency)
        assertEquals(setOf(DayOfWeek.MONDAY), DayBits.days(row.days))
        assertEquals(null, row.scheduleChange)
    }

    /** Prueba 19: la programación se recupera tras llegar datos (y si cambia, la ficha dice cuándo y de qué a qué). */
    @Test fun scheduleIsRecoveredAndChangesAreExplained() = runBlocking {
        db.trackingDao().upsert(listOf(WorkTrackingEntity("w:r2")))
        // Cinco viernes seguidos con fecha real de la fuente.
        val fridays = (0 until 5).map { i -> Instant.parse("2026-12-18T10:00:00Z").minusSeconds(7L * 86_400 * i) }
        db.trackingDao().upsertReleases(fridays.mapIndexed { i, at -> ReleaseEntity("w:r2|${50 - i}", "w:r2", "${50 - i}", 50.0 - i, at.toEpochMilli(), at.toEpochMilli(), false) })
        val p = tracker.refresh("w:r2", null, null, PubStatus.ONGOING, now, zone)
        assertEquals(Frequency.WEEKLY, p.frequency)
        assertEquals(setOf(DayOfWeek.FRIDAY), p.days)
        // Pasa a otro ritmo con más datos: queda apuntado el cambio.
        val change = PublicationPattern.change(p, p.copy(days = setOf(DayOfWeek.TUESDAY)), now, zone)
        assertNotNull(change)
        assertTrue(change!!, change.contains("viernes") && change.contains("martes"))
        assertTrue(PublicationPattern.change(p, nothing, now, zone)!!.contains("se perdió"))
    }

    // ---- Etiquetas coherentes y prueba 17 ----

    @Test fun sourceOnlyFinishedIsToConfirmEverywhere() {
        val tracking = WorkTrackingEntity(
            "w:l1", sourceStatus = "completed", sourceOrigin = Origin.SOURCE.name, sourceStatusAt = 1L,
            frequency = "WEEKLY", days = DayBits.of(listOf(today.plusDays(2).dayOfWeek)), confidence = "HIGH", samples = 8,
            lastRelease = System.currentTimeMillis() - 5 * day, computedAt = 1L,
        )
        // Biblioteca y colecciones inteligentes.
        assertEquals(PubStatus.UNKNOWN, tracker.pubStatuses(listOf(tracking), emptyList(), emptyList())["w:l1"])
        // M4.2 §4.1 (cambio de regla): con un ritmo fiable y vivo (confianza alta, último capítulo hace 5 días) conserva
        // su día en la ficha y el Calendario, aunque el estado siga por confirmar.
        val w = TrackedWork.build(entry("w:l1"), tracking, null, null, false, prefs, today)
        assertTrue(w.keepsDay)
        assertTrue(publicationSummary(w), publicationSummary(w).endsWith("· estado por confirmar"))
        val kept = CalendarViewModel.build(listOf(w), prefs, today)
        assertTrue(kept.weeks.values.flatten().any { d -> d.items.any { it.work.workId == "w:l1" } })
        assertTrue(kept.others.none { g -> g.items.any { it.first.workId == "w:l1" } })
        // Sin ritmo vivo (nada en 60 días): fuera de los días, en «Estado por confirmar» (no se inventa una fecha).
        val quiet = TrackedWork.build(entry("w:l1"), tracking.copy(lastRelease = System.currentTimeMillis() - 60 * day), null, null, false, prefs, today)
        assertEquals("Estado por confirmar", publicationSummary(quiet))
        val state = CalendarViewModel.build(listOf(quiet), prefs, today)
        assertTrue(state.others.first { it.title == "Estado por confirmar" }.items.any { it.first.workId == "w:l1" })
        assertFalse(state.weeks.values.flatten().any { d -> d.items.any { it.work.workId == "w:l1" } })
        // Confirmada por MyAnimeList: «Finalizada» en todas partes y fuera del Calendario y de «Otros».
        val malRow = com.mangamanhwa.app.data.works.MalStatusRow("w:l1", 0, 1L, "finished", 1L)
        assertEquals(PubStatus.FINISHED, tracker.pubStatuses(listOf(tracking), listOf(malRow), emptyList())["w:l1"])
        val done = TrackedWork.build(entry("w:l1"), tracking, "finished", 1L, true, prefs, today)
        assertFalse(done.inclusion.included)
        val after = CalendarViewModel.build(listOf(done), prefs, today)
        assertFalse(after.weeks.values.flatten().any { d -> d.items.any { it.work.workId == "w:l1" } })
        assertTrue(after.others.none { g -> g.items.any { it.first.workId == "w:l1" } })
        // La descarga automática y la traducción se siguen comprobando aunque salga del Calendario.
        assertNotEquals(com.mangamanhwa.app.data.calendar.CheckLevel.NONE, done.inclusion.level)
    }

    /** Prueba 20 (sin parpadeo): el Calendario se rehace cuando cambia la vinculación con MyAnimeList, sin esperar. */
    @Test fun calendarFlowReactsToANewMalLink() = runBlocking {
        val first = withTimeout(5_000) { tracker.observeChanges().first() }
        db.malMetaDao().upsert(MalMetaEntity(4242, "Obra ficticia", "", "manhwa", "", "white", "", 80, "finished", 1L))
        db.workDao().upsertRef(WorkRefEntity(ref = "mal:4242", workId = "w:m1", provider = "mal", kind = "mal", addedAt = 1L))
        val next = withTimeout(5_000) { tracker.observeChanges().first { it != first } }
        assertNotEquals(first, next)
    }

    // ---- M4.2 §4.1 ----

    private fun weekly(id: String, confidence: String, lastDaysAgo: Long, status: String? = null) = WorkTrackingEntity(
        id, sourceStatus = status, sourceOrigin = Origin.SOURCE.name, sourceStatusAt = 1L,
        frequency = "WEEKLY", days = DayBits.of(listOf(today.plusDays(2).dayOfWeek)), confidence = confidence, samples = 8,
        scheduleReason = "8 publicaciones", lastRelease = System.currentTimeMillis() - lastDaysAgo * day, computedAt = 1L,
    )

    /** Catálogos en desacuerdo: el ritmo de confianza alta conserva el día; uno de confianza media va a «Estado por confirmar». */
    @Test fun m42_disputedStatusKeepsOnlyAReliableDay() {
        val mu = com.mangamanhwa.app.data.calendar.StatusClaim(Origin.MANGAUPDATES, PubStatus.ONGOING, Confidence.HIGH)
        val w = TrackedWork.build(entry("w:d1"), weekly("w:d1", "HIGH", 4), "finished", 1L, false, prefs, today, listOf(mu))
        assertEquals(PubStatus.DISPUTED, w.pub)
        assertTrue(w.keepsDay)
        assertTrue(CalendarViewModel.build(listOf(w), prefs, today).weeks.values.flatten().any { d -> d.items.any { it.work.workId == "w:d1" } })
        val medium = TrackedWork.build(entry("w:d2"), weekly("w:d2", "MEDIUM", 4), "finished", 1L, false, prefs, today, listOf(mu))
        assertFalse(medium.keepsDay)
        val state = CalendarViewModel.build(listOf(medium), prefs, today)
        assertTrue(state.others.first { it.title == "Estado por confirmar" }.items.any { it.first.workId == "w:d2" })
        assertTrue(medium.noDay(prefs.showEstimated)!!.first.contains("contradicen"))
    }

    /** Terminada confirmada por MyAnimeList: fuera aunque tenga un ritmo fiable; en hiatus, en su apartado sin fecha. */
    @Test fun m42_confirmedEndAndHiatusNeverGetADay() {
        val done = TrackedWork.build(entry("w:f1"), weekly("w:f1", "HIGH", 3), "finished", 1L, false, prefs, today)
        assertEquals(null, done.next)
        assertFalse(done.inclusion.included)
        val paused = TrackedWork.build(entry("w:h1"), weekly("w:h1", "HIGH", 3), "on_hiatus", 1L, false, prefs, today)
        assertEquals(null, paused.next)
        val state = CalendarViewModel.build(listOf(done, paused), prefs, today)
        assertTrue(state.others.first { it.title == "Hiatus o pausa indefinida" }.items.any { it.first.workId == "w:h1" })
        assertTrue(state.others.none { g -> g.items.any { it.first.workId == "w:f1" } })
        assertTrue(paused.noDay(prefs.showEstimated)!!.first.contains("no se inventa"))
    }

    /** «Sin día fijo» dice por qué y qué falta; con día no hay motivo. */
    @Test fun m42_noDayExplainsWhatIsMissing() {
        val irregular = TrackedWork.build(entry("w:i1"), weekly("w:i1", "LOW", 3, "ongoing").copy(frequency = "IRREGULAR", days = 0), null, null, false, prefs, today)
        val (why, missing) = irregular.noDay(prefs.showEstimated)!!
        assertTrue(why, why.contains("irregulares"))
        assertTrue(missing, missing.contains("ritmo estable"))
        val few = TrackedWork.build(entry("w:u1"), WorkTrackingEntity("w:u1", sourceStatus = "ongoing", sourceOrigin = Origin.SOURCE.name, scheduleReason = "Solo hay 1 publicación: no basta para fijar un día.", computedAt = 1L), null, null, false, prefs, today)
        assertTrue(few.noDay(prefs.showEstimated)!!.second.contains("Revisar programación"))
        val fine = TrackedWork.build(entry("w:ok"), weekly("w:ok", "HIGH", 3), "currently_publishing", 1L, false, prefs, today)
        assertEquals(null, fine.noDay(prefs.showEstimated))
        val calendar = CalendarViewModel.build(listOf(irregular, few, fine), prefs, today)
        // M8 §2.1: irregular y sin datos suficientes, cada una en su grupo.
        val irregularGroup = calendar.others.first { it.title == "Publicación irregular" }.items.toMap()
        assertEquals(listOf("w:i1"), irregularGroup.keys.map { it.workId })
        assertEquals("Publica a intervalos irregulares", irregularGroup.values.single())
        assertEquals(listOf("w:u1"), calendar.others.first { it.title == "Sin datos suficientes" }.items.map { it.first.workId })
    }
}
