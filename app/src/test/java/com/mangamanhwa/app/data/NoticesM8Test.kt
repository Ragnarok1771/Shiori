package com.mangamanhwa.app.data

import android.Manifest
import android.app.NotificationManager
import androidx.room.Room
import com.mangamanhwa.app.data.calendar.Origin
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.calendar.ReleaseEntity
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.notices.NoticeWorker
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.DeliveryMode
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.notices.NoticePolicy
import com.mangamanhwa.app.data.notices.NoticePrefs
import com.mangamanhwa.app.data.notices.ReminderFrequency
import com.mangamanhwa.app.data.notices.WorkNoticeMode
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.stats.DailyActivity
import com.mangamanhwa.app.data.stats.GoalPeriod
import com.mangamanhwa.app.data.stats.GoalState
import com.mangamanhwa.app.data.stats.GoalType
import com.mangamanhwa.app.data.stats.ReadingGoalEntity
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.data.update.PublicationNotifier
import com.mangamanhwa.app.ui.notices.NoticeTargets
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * M8 — Calendario y notificaciones avanzadas: escenarios de aceptación (docs/m8-especificacion.md §Matriz).
 * Un solo registro de avisos (historial) y un solo repartidor: silencio, resumen, agrupación, silencios por obra,
 * permiso de Android, capítulos ya leídos, restauraciones, cambios editoriales con evidencia y recordatorios.
 * Datos ficticios; base de datos en memoria y sin red.
 */
@RunWith(RobolectricTestRunner::class)
class NoticesM8Test {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val log get() = repository.publications
    private val center get() = repository.notices
    private val dao get() = db.noticeDao()
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val santiago = ZoneId.of("America/Santiago")

    @Before fun setUp() = runBlocking {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager))
    }

    @After fun tearDown() = db.close()

    // ---- Ayudas ----

    private fun at(local: String, zone: ZoneId = santiago) = LocalDateTime.parse(local).atZone(zone).toInstant().toEpochMilli()

    private fun chapter(source: String, n: String) = Chapter("$source-$n", source, n, null, null, "es", emptyList(), 20, null)

    private fun chapters(source: String, numbers: List<String>) = numbers.map { chapter(source, it) }

    private suspend fun work(id: String, title: String = "Obra ficticia $id") {
        db.libraryDao().upsert(LibraryEntity(id, title, null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = id))
    }

    /** Apunta capítulos nuevos de [id] posteriores a [after] (la revisión). */
    private suspend fun detect(id: String, after: Double, numbers: List<String>, foundIn: String? = null) =
        log.record(id, "Obra ficticia $id", chapters(id, numbers), after, PublicationLog.VIA_PERIODIC, foundIn = foundIn)

    private suspend fun deliver(
        prefs: NoticePrefs = NoticePrefs(),
        now: Long = at("2026-06-10T12:00"),
        info: suspend (String) -> PublicationNotifier.WorkInfo? = { PublicationNotifier.WorkInfo() },
    ) = PublicationNotifier.deliver(context, log, center, prefs, info, now, santiago)

    private suspend fun only(): NoticeEntity = dao.all().single()

    // ---- 1. Publicación semanal regular: un aviso por capítulo, una sola vez ----

    @Test fun s01_weeklyChapterNotifiesOnce() = runBlocking {
        work("w1")
        detect("w1", 10.0, listOf("11"))
        assertEquals(1, deliver())
        assertEquals(0, deliver())
        detect("w1", 10.0, listOf("11")) // la misma detección otra vez (otra vía): nada nuevo
        assertEquals(0, deliver())
        val n = only()
        assertEquals(Delivery.POSTED.name, n.delivery)
        assertEquals("Capítulo 11 nuevo.", n.body)
        assertNotNull(notifications.getNotification(PublicationNotifier.idFor("w1")))
    }

    // ---- 4, 6, 7, 8, 10, 11. Estado editorial: solo con evidencia, una vez, sin avalanchas ----

    @Test fun s04_contradictoryOrUnconfirmedNeverNotifies() {
        val now = at("2026-06-10T12:00")
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|MAL", PubStatus.DISPUTED, Origin.MAL, now))
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|MAL", PubStatus.UNKNOWN, Origin.MAL, now))
        // Solo lo dice la fuente de lectura (una extensión): no es una confirmación.
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|SOURCE", PubStatus.ONGOING, Origin.SOURCE, now))
        // Tu corrección a mano (o quitarla) tampoco avisa.
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|MANUAL", PubStatus.ONGOING, Origin.MAL, now))
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|MAL", PubStatus.ONGOING, Origin.MANUAL, now))
    }

    /** Revisión M8 #1: la primera vez que un catálogo da el estado (antes solo la fuente o nada) solo se apunta. */
    @Test fun firstCatalogAnswerAfterAnUnconfirmedStatusIsSilent() {
        val now = at("2026-06-10T12:00")
        assertNull(NoticeCenter.editorial("w", "T", "UNKNOWN|SOURCE", PubStatus.FINISHED, Origin.MAL, now))
        assertNull(NoticeCenter.editorial("w", "T", "ONGOING|SOURCE", PubStatus.FINISHED, Origin.MAL, now))
        assertNull(NoticeCenter.editorial("w", "T", "HIATUS|SOURCE", PubStatus.ONGOING, Origin.MANGAUPDATES, now))
        assertNull(NoticeCenter.editorial("w", "T", "UNKNOWN|NONE", PubStatus.CANCELLED, Origin.MAL, now))
        assertNull(NoticeCenter.editorial("w", "T", "DISPUTED|CATALOGS", PubStatus.FINISHED, Origin.MAL, now))
        // Confirmado antes y ahora: sí avisa.
        assertEquals(NoticeKind.ENDED.name, NoticeCenter.editorial("w", "T", "ONGOING|MANGADEX", PubStatus.FINISHED, Origin.MAL, now)!!.kind)
    }

    @Test fun s06_s07_s10_s11_confirmedChangesNotifyWithTheirKind() {
        val now = at("2026-06-10T12:00")
        val back = NoticeCenter.editorial("w", "T", "HIATUS|MAL", PubStatus.ONGOING, Origin.MAL, now)!!
        assertEquals(NoticeKind.RETURN.name, back.kind)
        assertEquals("CONFIRMED", back.evidence)
        assertTrue(back.body, back.body.contains("MyAnimeList"))
        assertEquals(NoticeKind.RETURN.name, NoticeCenter.editorial("w", "T", "INDEFINITE_PAUSE|MANGAUPDATES", PubStatus.ONGOING, Origin.MANGAUPDATES, now)!!.kind)
        assertEquals(NoticeKind.SEASON.name, NoticeCenter.editorial("w", "T", "SEASON_BREAK|MANGAUPDATES", PubStatus.ONGOING, Origin.MANGAUPDATES, now)!!.kind)
        val cancelled = NoticeCenter.editorial("w", "T", "ONGOING|MAL", PubStatus.CANCELLED, Origin.MAL, now)!!
        assertEquals(NoticeKind.ENDED.name, cancelled.kind)
        assertTrue(cancelled.body.contains("cancelado"))
        // Ir a hiatus no avisa (no lo pide M8 y un tiempo sin capítulos nunca se convierte solo en hiatus).
        assertNull(NoticeCenter.editorial("w", "T", "ONGOING|MAL", PubStatus.HIATUS, Origin.MAL, now))
    }

    @Test fun s06_returnIsNotifiedOnceAndTheFirstObservationIsSilent() = runBlocking {
        work("md-r")
        repository.tracking.recordSourceStatus("md-r", "md-r", "hiatus")
        val library = repository.libraryEntries()
        assertEquals(0, repository.tracking.observeEditorial(library)) // primera vez: solo se apunta
        assertEquals(0, repository.tracking.observeEditorial(library))
        repository.tracking.recordSourceStatus("md-r", "md-r", "ongoing")
        assertEquals(1, repository.tracking.observeEditorial(library))
        assertEquals(0, repository.tracking.observeEditorial(library)) // no se repite
        assertEquals(NoticeKind.RETURN.name, only().kind)
    }

    @Test fun s08_s23_s24_restoringOldHistoryNeverNotifies() = runBlocking {
        work("w8")
        val old = detect("w8", 10.0, listOf("11", "12", "13"))
        // Una copia restaurada en otro teléfono: lo pendiente de la copia queda como no avisado.
        val fresh = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            val restored = PublicationLog(fresh)
            assertEquals(3, restored.restore(old, emptyMap()))
            assertEquals(0, restored.restore(old, emptyMap())) // la misma copia otra vez: nada repetido
            assertTrue(restored.pending().isEmpty())
            assertEquals(0, PublicationNotifier.deliver(context, restored, NoticeCenter(fresh), NoticePrefs(), { PublicationNotifier.WorkInfo() }))
            assertTrue(fresh.noticeDao().all().isEmpty())
        } finally {
            fresh.close()
        }
        // El estado editorial de una copia (o tras actualizar) es una primera observación: solo se apunta.
        assertNull(NoticeCenter.editorial("w8", "T", null, PubStatus.FINISHED, Origin.MAL, 1L))
    }

    // ---- 5, 9. Capítulos de obras en pausa o terminadas ----

    @Test fun s05_chaptersOfAPausedWorkAreChaptersAndKeepTheStatus() {
        val events = runBlocking { work("w5"); detect("w5", 3.0, listOf("4")) }
        val n = NoticeCenter.chapters("w5", "T", events, NoticeCenter.Companion.WorkContext(pub = PubStatus.HIATUS), 1L).single()
        assertEquals(NoticeKind.CHAPTERS.name, n.kind)
        assertTrue(n.body, n.body.contains("no se cambia su estado"))
    }

    @Test fun s09_chaptersOfAFinishedWorkAreTranslations() {
        val events = runBlocking { work("w9"); detect("w9", 3.0, listOf("4", "5")) }
        val n = NoticeCenter.chapters("w9", "T", events, NoticeCenter.Companion.WorkContext(pub = PubStatus.FINISHED, ended = true), 1L).single()
        assertEquals(NoticeKind.TRANSLATION.name, n.kind)
        assertEquals("Hay 2 capítulos traducidos disponibles: 4, 5. La obra original ya terminó.", n.body)
    }

    // ---- 14, 15, 16. Intermedios, repetidos entre proveedores, especiales y decimales ----

    @Test fun s16_missingChaptersArriveAsGapsAndDecimalsKeepTheirNumber() = runBlocking {
        work("w16")
        val first = (1..10).map { "$it" }.filter { it != "7" } + "10.5"
        log.record("w16", "T", chapters("w16", first), null, PublicationLog.VIA_PERIODIC)
        log.pending().values.flatten().let { log.markDelivered(it) } // punto de partida
        // Llega el 7 que faltaba y el 11 nuevo.
        val events = log.record("w16", "T", chapters("w16", first + "7" + "11"), 10.5, PublicationLog.VIA_PERIODIC)
        assertEquals(setOf("7", "11"), events.map { it.chapterKey }.toSet())
        assertEquals(PublicationLog.KIND_GAP, events.single { it.chapterKey == "7" }.kind)
        assertNull(events.single { it.chapterKey == "11" }.kind)
        val list = NoticeCenter.chapters("w16", "T", events, NoticeCenter.Companion.WorkContext(), 1L)
        assertEquals(listOf(NoticeKind.TRANSLATION.name, NoticeKind.CHAPTERS.name), list.map { it.kind })
        assertEquals("Ha llegado el capítulo 7, que faltaba.", list.first().body)
        // Los decimales no son huecos.
        assertEquals(listOf(3), PublicationLog.gapsOf(chapters("x", listOf("1", "2", "2.5", "4"))))
    }

    @Test fun s14_changingTheSourceInventsNoGaps() = runBlocking {
        work("w14")
        log.record("w14", "T", chapters("src-a", listOf("1", "2", "4")), null, PublicationLog.VIA_PERIODIC)
        // Otra fuente (cambio manual) que sí tiene el 3: no es un «capítulo que faltaba».
        val events = log.record("w14", "T", chapters("src-b", listOf("1", "2", "3", "4")), 4.0, PublicationLog.VIA_PERIODIC)
        assertTrue(events.isEmpty())
    }

    @Test fun s15_sameChapterFromTwoProvidersIsOneNotice() = runBlocking {
        work("w15")
        detect("w15", 10.0, listOf("11"))
        assertTrue(detect("w15", 10.0, listOf("11"), foundIn = "Otra fuente").isEmpty())
        assertEquals(1, deliver())
        assertEquals(1, dao.all().size)
    }

    // ---- 17. Individuales o agrupadas ----

    @Test fun s17_groupedModeShowsOnlyTheSummary() = runBlocking {
        work("a"); work("b")
        detect("a", 1.0, listOf("2")); detect("b", 1.0, listOf("2"))
        deliver(NoticePrefs(mode = DeliveryMode.GROUPED))
        assertNull(notifications.getNotification(PublicationNotifier.idFor("a")))
        assertNull(notifications.getNotification(PublicationNotifier.idFor("b")))
        assertNotNull(notifications.getNotification(PublicationNotifier.SUMMARY_ID))
        assertTrue(dao.all().all { it.delivery == Delivery.POSTED.name })
    }

    @Test fun s17_individualModeShowsOnePerWork() = runBlocking {
        work("a"); work("b")
        detect("a", 1.0, listOf("2")); detect("b", 1.0, listOf("2", "3"))
        assertEquals(2, deliver())
        assertNotNull(notifications.getNotification(PublicationNotifier.idFor("a")))
        assertNotNull(notifications.getNotification(PublicationNotifier.idFor("b")))
    }

    // ---- 18, 19. Horas de silencio que cruzan la medianoche y cambios de horario (Chile) ----

    @Test fun s18_quietHoursAcrossMidnightWaitAndGoOutAfter() = runBlocking {
        val prefs = NoticePrefs(quiet = true, quietStart = 23 * 60, quietEnd = 8 * 60)
        assertTrue(NoticePolicy.inQuiet(23 * 60 + 30, prefs.quietStart, prefs.quietEnd))
        assertTrue(NoticePolicy.inQuiet(3 * 60, prefs.quietStart, prefs.quietEnd))
        assertFalse(NoticePolicy.inQuiet(8 * 60, prefs.quietStart, prefs.quietEnd))
        assertFalse(NoticePolicy.inQuiet(22 * 60 + 59, prefs.quietStart, prefs.quietEnd))
        work("q")
        detect("q", 1.0, listOf("2"))
        assertEquals(0, deliver(prefs, at("2026-06-10T23:30")))
        assertEquals(Delivery.WAITING.name, only().delivery)
        assertEquals(0, deliver(prefs, at("2026-06-11T07:59")))
        assertEquals(1, deliver(prefs, at("2026-06-11T08:01")))
        assertEquals(Delivery.POSTED.name, only().delivery)
        // Despertar: justo al final del silencio.
        assertEquals(at("2026-06-11T08:00"), NoticePolicy.nextWake(prefs, at("2026-06-10T23:30"), santiago, hasWaiting = true, reminders = false))
    }

    @Test fun s19_quietEndFollowsTheLocalClockAcrossChileanDst() {
        // 2026: el reloj se atrasa el 5 de abril (00:00 → 23:00 del 4) y se adelanta el 6 de septiembre (00:00 → 01:00).
        for (night in listOf("2026-04-04T23:30", "2026-09-05T23:30")) {
            val now = at(night)
            val end = NoticePolicy.nextAt(8 * 60, now, santiago)
            val local = Instant.ofEpochMilli(end).atZone(santiago)
            assertEquals(night, 8, local.hour)
            assertEquals(night, 0, local.minute)
            assertEquals(night, LocalDate.parse(night.take(10)).plusDays(1), local.toLocalDate())
        }
        // La noche del atraso dura una hora más; la del adelanto, una menos.
        assertEquals(9 * 60 + 30L, Duration.ofMillis(NoticePolicy.nextAt(480, at("2026-04-04T23:30"), santiago) - at("2026-04-04T23:30")).toMinutes())
        assertEquals(7 * 60 + 30L, Duration.ofMillis(NoticePolicy.nextAt(480, at("2026-09-05T23:30"), santiago) - at("2026-09-05T23:30")).toMinutes())
        // Medianoche no existe el 6 de septiembre: pasa a la primera hora que sí existe.
        val midnight = Instant.ofEpochMilli(NoticePolicy.nextAt(0, at("2026-09-05T23:30"), santiago)).atZone(santiago)
        assertEquals(ZonedDateTime.ofLocal(LocalDateTime.parse("2026-09-06T01:00"), santiago, null).toInstant(), midnight.toInstant())
    }

    @Test fun dailyDigestWaitsForItsHourAndSkipsWhatWasRead() = runBlocking {
        val prefs = NoticePrefs(mode = DeliveryMode.DAILY, digestMinute = 20 * 60)
        work("d")
        detect("d", 1.0, listOf("2", "3"))
        assertEquals(0, deliver(prefs, at("2026-06-10T10:00")))
        assertEquals(0, deliver(prefs, at("2026-06-10T19:59")))
        log.markRead("d", 2.0) // leíste el 2 entretanto
        assertEquals(1, deliver(prefs, at("2026-06-10T20:01")))
        val n = only()
        assertEquals("3", n.chapters)
        assertEquals("Capítulo 3 nuevo.", n.body)
        // Lo detectado después de la hora espera al día siguiente.
        detect("d", 3.0, listOf("4"))
        assertEquals(0, deliver(prefs, at("2026-06-10T20:30")))
        assertEquals(1, deliver(prefs, at("2026-06-11T20:00")))
    }

    // ---- 20, 21, 22. Sin permiso, obra silenciada y capítulo ya leído ----

    @Test fun s20_withoutPermissionTheHistoryKeepsItWithTheReason() = runBlocking {
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        work("p")
        detect("p", 1.0, listOf("2"))
        assertEquals(0, deliver())
        val n = only()
        assertEquals(Delivery.NOT_POSTED.name, n.delivery)
        assertEquals(NoticePolicy.NOTE_NO_PERMISSION, n.note)
        assertNull(n.readAt) // sigue sin leer en el historial
        assertTrue(log.pending().isEmpty()) // no se acumula para más tarde
    }

    @Test fun s21_mutedWorkIsKeptInTheHistoryAndUnmutingNotifiesAgain() = runBlocking {
        work("m")
        val now = at("2026-06-10T12:00")
        var muted: Long? = now + 7 * 86_400_000L
        val info: suspend (String) -> PublicationNotifier.WorkInfo = { PublicationNotifier.WorkInfo(mutedUntil = muted) }
        detect("m", 1.0, listOf("2"))
        assertEquals(0, deliver(now = now, info = info))
        assertTrue(only().note!!.startsWith("Obra silenciada hasta"))
        muted = NoticePolicy.MUTED_FOREVER
        detect("m", 2.0, listOf("3"))
        assertEquals(0, deliver(now = now, info = info))
        assertEquals("Obra silenciada", dao.all().single { it.chapters == "3" }.note)
        muted = null
        detect("m", 3.0, listOf("4"))
        assertEquals(1, deliver(now = now, info = info))
    }

    @Test fun perWorkExceptionsBeatTheGeneralSwitches() {
        val prefs = NoticePrefs(kinds = setOf(NoticeKind.ENDED))
        assertEquals("Avisos de capítulos desactivados en Ajustes", NoticePolicy.blockedReason(NoticeKind.CHAPTERS, prefs, null, null, 0))
        assertNull(NoticePolicy.blockedReason(NoticeKind.CHAPTERS, prefs, WorkNoticeMode.CHAPTERS_ONLY, null, 0))
        assertEquals("Esta obra solo avisa de capítulos", NoticePolicy.blockedReason(NoticeKind.ENDED, prefs, WorkNoticeMode.CHAPTERS_ONLY, null, 0))
        assertNull(NoticePolicy.blockedReason(NoticeKind.SCHEDULE, prefs, WorkNoticeMode.ALL, null, 0))
        // De serie: capítulos, traducciones, regresos, temporadas y finales sí; ritmo, fuentes y objetivos no.
        assertEquals(setOf(NoticeKind.CHAPTERS, NoticeKind.TRANSLATION, NoticeKind.RETURN, NoticeKind.SEASON, NoticeKind.ENDED), NoticePrefs().kinds)
    }

    @Test fun s22_waitingNoticeOfAChapterAlreadyReadIsDropped() = runBlocking {
        val prefs = NoticePrefs(quiet = true)
        work("r")
        detect("r", 1.0, listOf("2"))
        deliver(prefs, at("2026-06-10T23:30"))
        assertTrue(log.markRead("r", 2.0))
        assertEquals(0, deliver(prefs, at("2026-06-11T09:00")))
        val n = only()
        assertEquals(Delivery.OBSOLETE.name, n.delivery)
        assertNotNull(n.readAt)
        assertNull(notifications.getNotification(PublicationNotifier.idFor("r")))
    }

    // ---- §2.10: abrir la ficha no quita el aviso; leer el capítulo sí ----

    @Test fun openingTheDetailKeepsTheNoticeAndReadingClearsIt() = runBlocking {
        work("f")
        detect("f", 1.0, listOf("2"))
        deliver()
        assertNull(only().readAt)
        // M8.1: leer el capítulo (no abrir la ficha) lo resuelve.
        log.markReadKey("f", "2")
        center.resolveChapters("f")
        assertNotNull(only().readAt)
    }

    // ---- Historial: borrar y conservación ----

    @Test fun deletingFromTheHistoryNeverResends() = runBlocking {
        work("h")
        detect("h", 1.0, listOf("2"))
        deliver()
        center.delete(listOf(only().id))
        assertEquals(0, deliver())
        assertTrue(dao.all().isEmpty())
    }

    @Test fun retentionForgetsOldNotices() = runBlocking {
        val now = at("2026-06-10T12:00")
        center.add(
            listOf(
                NoticeCenter.goal("g", "Meta", "x", "old", now - 40L * 86_400_000L),
                NoticeCenter.goal("g", "Meta", "x", "new", now - 5L * 86_400_000L),
            ),
        )
        assertEquals(1, center.prune(30, now))
        assertEquals("GOAL|g|new", only().id)
    }

    // ---- 27. Lo que espera sigue guardado (reinicio) ----

    @Test fun s27_waitingNoticesSurviveAndWakeAtTheEndOfQuietHours() = runBlocking {
        val prefs = NoticePrefs(quiet = true)
        work("z")
        detect("z", 1.0, listOf("2"))
        deliver(prefs, at("2026-06-10T23:30"))
        // Otro proceso (tras reiniciar) con la misma base de datos: sigue en espera.
        assertEquals(1, dao.waitingCount())
        assertNull(NoticePolicy.nextWake(prefs, at("2026-06-11T12:00"), santiago, hasWaiting = false, reminders = false))
    }

    // ---- 28. Accesos desde un aviso ----

    @Test fun s28_linksExplainWhatNoLongerExists() = runBlocking {
        work("l")
        val events = detect("l", 1.0, listOf("2"))
        val chapterNotice = NoticeCenter.chapters("l", "Obra ficticia l", events, NoticeCenter.Companion.WorkContext(), 1L).single()
        center.add(listOf(chapterNotice))
        // «Leer» sin el capítulo cargado: la ficha, explicándolo. Tocar el aviso: la ficha.
        val read = NoticeTargets.resolve(repository, chapterNotice, read = true)
        assertTrue(read is NoticeTargets.Target.Detail && read.note != null)
        assertEquals(NoticeTargets.Target.Detail("l"), NoticeTargets.resolve(repository, chapterNotice, read = false))
        // M8.1 §1.1/§1.10: abrirlo (la ficha) no lo da por leído: sigue pendiente hasta que leas el capítulo.
        assertNull(center.get(chapterNotice.id)!!.readAt)
        // Obra quitada de la Biblioteca.
        db.libraryDao().delete("l")
        assertTrue(NoticeTargets.resolve(repository, chapterNotice, read = false) is NoticeTargets.Target.Unavailable)
        // Recordatorio de un objetivo borrado.
        val goal = NoticeCenter.goal("borrado", "Meta", "x", "d", 1L)
        assertTrue(NoticeTargets.resolve(repository, goal, read = false) is NoticeTargets.Target.Unavailable)
    }

    // ---- 29. Recordatorios de objetivos ----

    @Test fun s29_remindersAreOffByDefaultAndOnlyForActiveUnmetGoals() {
        val now = at("2026-06-10T19:30") // miércoles
        val today = LocalDate.parse("2026-06-10")
        fun goal(id: String, state: GoalState = GoalState.ACTIVE, target: Int = 5) = ReadingGoalEntity(
            id, "Meta $id", GoalType.CHAPTERS.name, target, GoalPeriod.DAY.name, today.toEpochDay(), createdAt = 1L, state = state.name,
        )
        val activity = DailyActivity(chapters = mapOf(today to 2))
        val goals = listOf(goal("activa"), goal("pausa", GoalState.PAUSED), goal("fin", GoalState.FINISHED), goal("cumplida", target = 2))
        assertTrue(NoticeCenter.reminders(goals, activity, NoticePrefs(), now, santiago).isEmpty()) // desactivados de serie
        val on = NoticePrefs(kinds = NoticePrefs().kinds + NoticeKind.GOAL)
        val list = NoticeCenter.reminders(goals, activity, on, now, santiago)
        assertEquals(listOf("activa"), list.map { it.goalId })
        assertEquals("Llevas 2 capítulos de 5 capítulos; queda hoy.", list.single().body)
        // Antes de su hora, nada; semanal, solo los lunes.
        assertTrue(NoticeCenter.reminders(goals, activity, on, at("2026-06-10T18:00"), santiago).isEmpty())
        assertTrue(NoticeCenter.reminders(goals, activity, on.copy(reminderFrequency = ReminderFrequency.WEEKLY), now, santiago).isEmpty())
        // Un recordatorio que cae en el silencio no sale en Android.
        assertEquals(
            NoticePolicy.Decision.Skip("x"),
            NoticePolicy.decide(NoticeKind.GOAL, on, true, "x", now, santiago),
        )
    }

    // ---- Correcciones de la revisión independiente de M8 (una prueba por corrección) ----

    /** #2: leer el capítulo mientras se reparte (el lector no espera al cerrojo) no lo deshace ni avisa. */
    @Test fun readingDuringDeliveryIsNotUndoneAndDoesNotNotify() = runBlocking {
        work("c")
        detect("c", 1.0, listOf("2"))
        deliver(info = { log.markRead("c", 2.0); PublicationNotifier.WorkInfo() })
        assertEquals(PublicationLog.SEEN, log.latestOf("c").single().state)
        assertTrue(log.unseen("c").isEmpty())
        assertEquals(Delivery.OBSOLETE.name, only().delivery)
        assertNull(notifications.getNotification(PublicationNotifier.idFor("c")))
    }

    /** #3: lo que esperaba se decide otra vez al salir: obra silenciada o quitada de noche, tipo apagado. */
    @Test fun waitingNoticesAreDecidedAgainWhenQuietHoursEnd() = runBlocking {
        val prefs = NoticePrefs(quiet = true)
        work("m"); work("g"); work("k")
        detect("m", 1.0, listOf("2")); detect("g", 1.0, listOf("2")); detect("k", 1.0, listOf("2"))
        deliver(prefs, at("2026-06-10T23:30"))
        assertEquals(3, dao.waitingCount())
        val info: suspend (String) -> PublicationNotifier.WorkInfo? = { id ->
            when (id) {
                "m" -> PublicationNotifier.WorkInfo(mutedUntil = NoticePolicy.MUTED_FOREVER)
                "k" -> PublicationNotifier.WorkInfo()
                else -> null // «g» ya no está en la Biblioteca
            }
        }
        val off = prefs.copy(kinds = prefs.kinds - NoticeKind.CHAPTERS)
        assertEquals(0, deliver(off, at("2026-06-11T09:00"), info))
        val byWork = dao.all().associateBy { it.workId }
        assertEquals("Obra silenciada", byWork["m"]!!.note)
        assertEquals("La obra ya no está en tu biblioteca", byWork["g"]!!.note)
        assertEquals("Avisos de capítulos desactivados en Ajustes", byWork["k"]!!.note)
        assertTrue(dao.all().all { it.delivery == Delivery.NOT_POSTED.name })
        assertTrue(notifications.allNotifications.isEmpty())
    }

    /** #4: apuntar el estado editorial solo toca esa columna (no pisa un silencio guardado en la fila). */
    @Test fun observingTheStatusKeepsWhatElseTheRowHolds() = runBlocking {
        work("e")
        repository.tracking.recordSourceStatus("e", "e", "ongoing")
        repository.tracking.setNoticePrefs("e", WorkNoticeMode.ALL, NoticePolicy.MUTED_FOREVER)
        repository.tracking.observeEditorial(repository.libraryEntries())
        val row = db.trackingDao().get("e")!!
        assertNotNull(row.lastPub)
        assertEquals(NoticePolicy.MUTED_FOREVER, row.mutedUntil)
        assertEquals(WorkNoticeMode.ALL.name, row.noticeMode)
        assertEquals("ongoing", row.sourceStatus)
    }

    /** Ponytail #2: si no se pudo guardar el aviso, el cambio no queda como visto (se avisa en la próxima pasada). */
    @Test fun editorialChangeIsNotMarkedSeenWhenItsNoticeCouldNotBeSaved() = runBlocking {
        work("md-f")
        repository.tracking.recordSourceStatus("md-f", "md-f", "hiatus")
        val library = repository.libraryEntries()
        repository.tracking.observeEditorial(library)
        val seen = db.trackingDao().get("md-f")!!.lastPub
        repository.tracking.recordSourceStatus("md-f", "md-f", "ongoing")
        db.openHelper.writableDatabase.execSQL("ALTER TABLE notices RENAME TO notices_off") // guardar avisos falla
        assertTrue(runCatching { repository.tracking.observeEditorial(library) }.isFailure)
        assertEquals(seen, db.trackingDao().get("md-f")!!.lastPub)
        db.openHelper.writableDatabase.execSQL("ALTER TABLE notices_off RENAME TO notices")
        assertEquals(1, repository.tracking.observeEditorial(library))
        assertEquals(NoticeKind.RETURN.name, only().kind)
    }

    /** #5: cambiar de zona horaria mueve los días, pero no es un cambio de programación. */
    @Test fun changingTimeZoneIsNotAScheduleChange() = runBlocking {
        work("tz")
        val utc = ZoneId.of("UTC")
        val tokyo = ZoneId.of("Asia/Tokyo")
        val now = Instant.parse("2026-06-10T12:00:00Z")
        val base = LocalDate.parse("2026-06-09")
        db.trackingDao().upsertReleases(
            (0L..9L).map { i ->
                val t = base.minusDays(i * 7).atTime(23, 30).atZone(utc).toInstant().toEpochMilli()
                ReleaseEntity("tz|${10 - i}", "tz", "${10 - i}", (10 - i).toDouble(), t, t, false, datePrecision = "INSTANT")
            },
        )
        repository.tracking.refresh("tz", null, null, PubStatus.ONGOING, now, utc)
        repository.tracking.refresh("tz", null, null, PubStatus.ONGOING, now, utc)
        val before = db.trackingDao().get("tz")!!
        assertEquals("HIGH", before.confidence)
        repository.tracking.refresh("tz", null, null, PubStatus.ONGOING, now, tokyo)
        val after = db.trackingDao().get("tz")!!
        assertTrue("los días se movieron", after.days != before.days)
        assertEquals(before.scheduleChange, after.scheduleChange)
        assertTrue(dao.all().none { it.kind == NoticeKind.SCHEDULE.name })
    }

    /** #6: un recordatorio borrado del historial no vuelve a salir en su periodo. */
    @Test fun deletedReminderIsNotAddedAgainTheSameDay() = runBlocking {
        val today = LocalDate.parse("2026-06-10")
        val r = NoticeCenter.goal("meta", "Meta", "x", today.toString(), at("2026-06-10T19:00"))
        assertEquals(listOf(r), NoticeWorker.unsent(context, listOf(r)))
        center.add(listOf(r))
        NoticeWorker.markSent(context, listOf(r), today)
        center.delete(listOf(r.id))
        assertTrue(NoticeWorker.unsent(context, listOf(r)).isEmpty())
        // Otro día, sí.
        val next = NoticeCenter.goal("meta", "Meta", "x", today.plusDays(1).toString(), at("2026-06-11T19:00"))
        assertEquals(listOf(next), NoticeWorker.unsent(context, listOf(next)))
    }

    /** #7: lo que el repartidor sabe de cada obra se calcula de una vez (y respeta los silencios por obra). */
    @Test fun noticeInfoForTheWholeLibraryAtOnce() = runBlocking {
        work("i1"); work("i2")
        repository.tracking.setNoticePrefs("i2", WorkNoticeMode.CHAPTERS_ONLY, null)
        val infos = repository.noticeInfos()
        assertEquals(setOf("i1", "i2"), infos.keys)
        assertEquals(WorkNoticeMode.CHAPTERS_ONLY, infos["i2"]!!.mode)
        assertNull(infos["no-esta"])
    }

    /**
     * #8: un capítulo que ya consta leído, quitado y vuelto a subir por la fuente, no es «uno que faltaba». Marcado a
     * mano (sin lectura en el lector), que es el caso que la primera corrección no cubría.
     */
    @Test fun readChapterReuploadedIsNotAGap() = runBlocking {
        work("w8b")
        db.progressDao().upsert(ChapterProgressEntity("w8b-7", "w8b", "7", 0, 20, true, 1L))
        val first = (1..10).map { "$it" }.filter { it != "7" }
        log.record("w8b", "T", chapters("w8b", first), null, PublicationLog.VIA_PERIODIC)
        log.pending().values.flatten().let { log.markDelivered(it) }
        val events = log.record("w8b", "T", chapters("w8b", first + "7"), 10.0, PublicationLog.VIA_PERIODIC)
        assertTrue(events.isEmpty())
    }

    /** #9: el aviso agrupado tiene su propio PendingIntent (no el 0 del aviso «Shiori se actualizó»). */
    @Test fun groupedSummaryHasItsOwnRequestCode() = runBlocking {
        work("p1"); work("p2")
        detect("p1", 1.0, listOf("2")); detect("p2", 1.0, listOf("2"))
        deliver(NoticePrefs(mode = DeliveryMode.GROUPED))
        val summary = notifications.getNotification(PublicationNotifier.SUMMARY_ID)!!
        assertTrue(shadowOf(summary.contentIntent).requestCode != 0)
    }
}

