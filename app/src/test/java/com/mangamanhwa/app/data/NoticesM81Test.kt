package com.mangamanhwa.app.data

import android.Manifest
import android.app.NotificationManager
import androidx.room.Room
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.notices.NoticePrefs
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.data.update.PublicationNotifier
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * M8.1 §1.1–1.2 y §1.10: el estado de cada aviso va por capítulo, por el camino real: la revisión detecta, el repartidor
 * avisa, el lector guarda el progreso (o lo marcas a mano) y solo se resuelve lo leído. La identidad del capítulo es la
 * narrativa (partes, decimales, otras traducciones y otra fuente). Datos ficticios; red simulada.
 */
@RunWith(RobolectricTestRunner::class)
class NoticesM81Test {
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java))

    /** Capítulos de cada obra: (número, título). */
    private val feeds = HashMap<String, List<Pair<String, String?>>>()

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val id = url.pathSegments.getOrNull(1).orEmpty()
        val items = feeds[id].orEmpty().joinToString(",") { (n, title) ->
            val t = title?.let { ""","title":"$it"""" } ?: ""
            """{"id":"$id-$n","attributes":{"chapter":"$n"$t,"translatedLanguage":"es","pages":20,"readableAt":"2030-01-01T10:00:00+00:00"}}"""
        }
        val body = if (url.pathSegments.lastOrNull() == "feed") """{"data":[$items],"total":${feeds[id].orEmpty().size}}""" else "{}"
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val manager = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(client, json), db, ExtensionCatalog(manager))
        // Como en la app: leer un capítulo actualiza el aviso de Android.
        repository.onSeen = { PublicationNotifier.refresh(context, repository.publications, it) }
    }

    @After fun tearDown() = db.close()

    private suspend fun work(source: String, title: String, chapters: List<String>): String {
        val workId = repository.works.ensure(source, title)
        db.libraryDao().upsert(LibraryEntity(workId, title, null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = source))
        feeds[source] = chapters.map { it to null }
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC) // punto de partida
        return workId
    }

    private suspend fun publish(source: String, vararg numbers: String) {
        feeds[source] = feeds[source]!! + numbers.map { it to null }
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC)
    }

    private fun chapter(source: String, n: String) = Chapter("$source-$n", source, n, null, null, "es", emptyList(), 20, null)

    private suspend fun deliver(prefs: NoticePrefs = NoticePrefs()) =
        PublicationNotifier.deliver(context, repository.publications, repository.notices, prefs, info = { PublicationNotifier.WorkInfo() })

    /** Abre el capítulo en el lector (primera página): como el lector, pide la lista de la fuente y guarda el progreso. */
    private suspend fun open(source: String, n: String, workId: String) {
        repository.chapters(source)
        repository.saveProgress(chapter(source, n), 0, 20, workId = workId)
    }

    private suspend fun notices(workId: String): List<NoticeEntity> = db.noticeDao().all().filter { it.workId == workId }.sortedBy { it.chapters }

    private fun shownText(workId: String) =
        notifications.getNotification(PublicationNotifier.idFor(workId))?.extras?.getCharSequence("android.text")?.toString()

    private suspend fun pending(n: NoticeEntity) = repository.notices.pendingKeys(listOf(n))[n.id].orEmpty()

    // ---- §1.1: dos avisos independientes ----

    @Test fun readingOneChapterResolvesOnlyItsNotice() = runBlocking {
        val w = work("m81-a", "Faro de papel", (1..100).map { "$it" })
        publish("m81-a", "101")
        assertEquals(1, deliver())
        publish("m81-a", "102")
        assertEquals(1, deliver())
        val (n101, n102) = notices(w)
        assertEquals(listOf("101"), n101.chapterKeys)
        assertEquals(listOf("102"), n102.chapterKeys)
        // Abrir la ficha no resuelve nada.
        repository.markSeen("m81-a", 102.0, (1..102).map { chapter("m81-a", "$it") })
        assertTrue(notices(w).all { it.readAt == null })
        // Leer el 101 resuelve el 101; el 102 sigue pendiente y el aviso de Android lo dice.
        open("m81-a", "101", w)
        val after = notices(w)
        assertNotNull(after[0].readAt)
        assertNull(after[1].readAt)
        assertEquals("Capítulo 102 nuevo", shownText(w))
        // Leer el 102: todo leído y el aviso de Android se quita.
        open("m81-a", "102", w)
        assertTrue(notices(w).all { it.readAt != null })
        assertNull(shownText(w))
        // Otra revisión no vuelve a avisar.
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC)
        assertEquals(0, deliver())
    }

    // ---- §1.1: aviso agrupado con varios capítulos ----

    @Test fun groupedNoticeShowsWhatIsLeftAndIsReadWithTheLast() = runBlocking {
        val w = work("m81-b", "Jardín de sal", (1..10).map { "$it" })
        publish("m81-b", "11", "12", "13")
        assertEquals(1, deliver())
        val n = notices(w).single()
        assertEquals(listOf("11", "12", "13"), n.chapterKeys)
        open("m81-b", "12", w)
        assertNull(notices(w).single().readAt)
        assertEquals(listOf("11", "13"), pending(notices(w).single()))
        assertEquals("Hay 2 capítulos nuevos disponibles: 11, 13", shownText(w))
        open("m81-b", "11", w)
        assertEquals("Capítulo 13 nuevo", shownText(w))
        open("m81-b", "13", w)
        assertNotNull(notices(w).single().readAt)
        assertNull(shownText(w))
    }

    // ---- §1.1: otra obra no se toca ----

    @Test fun readingAnotherWorkTouchesNothing() = runBlocking {
        val a = work("m81-c", "Brújula lunar", (1..5).map { "$it" })
        val b = work("m81-d", "Brújula solar", (1..5).map { "$it" })
        publish("m81-c", "6")
        publish("m81-d", "6")
        assertEquals(2, deliver())
        open("m81-d", "6", b)
        assertNull(notices(a).single().readAt)
        assertNotNull(notices(b).single().readAt)
        assertEquals("Capítulo 6 nuevo", shownText(a))
        assertNull(shownText(b))
    }

    // ---- §1.1: sin aviso de Android (desactivado) el historial también se resuelve ----

    @Test fun historyOnlyNoticeIsResolvedByReading() = runBlocking {
        val w = work("m81-e", "Río de tinta", (1..3).map { "$it" })
        publish("m81-e", "4")
        val prefs = NoticePrefs().let { it.copy(kinds = it.kinds - NoticeKind.CHAPTERS) }
        assertEquals(0, deliver(prefs))
        assertEquals(Delivery.NOT_POSTED.name, notices(w).single().delivery)
        open("m81-e", "4", w)
        assertNotNull(notices(w).single().readAt)
        // El motivo de que no se avisara se conserva.
        assertEquals(PublicationLog.SEEN, repository.publications.recent().single { it.workId == w }.state)
    }

    // ---- §1.1: marcar a mano como leído ----

    @Test fun markingByHandResolvesOnlyThoseChapters() = runBlocking {
        val w = work("m81-f", "Torre de nubes", (1..20).map { "$it" })
        publish("m81-f", "21", "22")
        deliver()
        repository.setChaptersRead(listOf(chapter("m81-f", "21")), read = true)
        assertEquals(listOf("22"), pending(notices(w).single()))
        repository.setChaptersRead(listOf(chapter("m81-f", "22")), read = true)
        assertNotNull(notices(w).single().readAt)
    }

    // ---- §1.2: identidad narrativa ----

    @Test fun splitPartsAreOneChapter() = runBlocking {
        val w = work("m81-g", "Puente de cristal", (1..139).map { "$it" })
        publish("m81-g", "140.1", "140.2")
        deliver()
        assertEquals(listOf("140"), notices(w).single().chapterKeys)
        open("m81-g", "140.1", w)
        assertNotNull(notices(w).single().readAt)
    }

    @Test fun aLooseDecimalIsItsOwnChapter() = runBlocking {
        val w = work("m81-h", "Faro de arena", (1..139).map { "$it" })
        publish("m81-h", "140", "140.5")
        deliver()
        assertEquals(listOf("140", "140.5"), notices(w).single().chapterKeys)
        open("m81-h", "140", w)
        assertEquals(listOf("140.5"), pending(notices(w).single()))
        open("m81-h", "140.5", w)
        assertNotNull(notices(w).single().readAt)
    }

    @Test fun anotherTranslationOrAnotherSourceResolvesTheSameChapter() = runBlocking {
        val w = work("m81-i", "Mar de papel", (1..30).map { "$it" })
        publish("m81-i", "31", "32")
        deliver()
        // Otra traducción del 31 (otro capítulo de la misma fuente, mismo número).
        repository.saveProgress(Chapter("m81-i-31-en", "m81-i", "31", null, null, "en", emptyList(), 20, null), 0, 20, workId = w)
        assertEquals(listOf("32"), pending(notices(w).single()))
        // El 32 leído en otra fuente (sin su lista guardada) cuenta para la misma obra.
        repository.saveProgress(chapter("otra-fuente", "32"), 0, 20, workId = w)
        assertNotNull(notices(w).single().readAt)
    }

    @Test fun anExcludedEntryResolvesNothing() = runBlocking {
        val w = work("m81-j", "Isla de cobre", (1..8).map { "$it" })
        publish("m81-j", "9")
        deliver()
        repository.saveProgress(Chapter("m81-j-aviso", "m81-j", "9", null, "Aviso: hiatus", "es", emptyList(), 2, null), 0, 2, workId = w)
        assertNull(notices(w).single().readAt)
    }

    // ---- §1.3: historial completo (sin el límite de 500) ----

    private suspend fun fill(count: Int, unreadEvery: Int = 1) {
        val base = 1_800_000_000_000L
        (0 until count).chunked(500).forEach { chunk ->
            repository.notices.add(
                chunk.map { i ->
                    val kind = if (i % 2 == 0) NoticeKind.RETURN else NoticeKind.ENDED
                    NoticeEntity("H|$i", kind.name, "w$i", "Obra ficticia $i", "x", createdAt = base + i,
                        readAt = if (i % unreadEvery == 0) null else base, delivery = Delivery.POSTED.name)
                },
            )
        }
    }

    @Test fun historyFiltersAndCountsCoverEverything() = runBlocking {
        for (count in listOf(499, 500, 501, 1_000, 5_000)) {
            db.clearAllTables()
            fill(count)
            val center = repository.notices
            // La campana y el filtro «Sin leer» cuentan lo mismo, aunque haya más de una página.
            assertEquals(count, center.observeUnread().first())
            assertEquals(count, center.observeCount(null, true).first())
            assertEquals(minOf(100, count), center.observePage(null, true, 100).first().size)
            // El filtro por tipo mira todo el historial (el más antiguo también).
            val returns = (count + 1) / 2
            assertEquals(returns, center.observeCount(NoticeKind.RETURN.name, false).first())
            assertTrue(center.observePage(NoticeKind.RETURN.name, false, count).first().any { it.id == "H|0" })
            // «Marcar todos» llega más allá de la primera página.
            center.markAllRead()
            assertEquals(0, center.observeUnread().first())
            assertTrue(center.observePage(null, true, 100).first().isEmpty())
            // Borrar respeta el filtro: solo los finales, todos.
            assertEquals(count - returns, center.deleteWhere(NoticeKind.ENDED.name, false))
            assertEquals(returns, center.observeCount(null, false).first())
        }
    }

    @Test fun deletingOnlyUnreadKeepsTheRead() = runBlocking {
        fill(1_000, unreadEvery = 2)
        assertEquals(500, repository.notices.deleteWhere(null, unread = true))
        assertEquals(500, repository.notices.observeCount(null, false).first())
        assertEquals(0, repository.notices.observeUnread().first())
    }

    // ---- §1.4: borrar un aviso en espera ----

    private val quiet = NoticePrefs(quiet = true, quietStart = 0, quietEnd = 0).let { it.copy(quietStart = 0, quietEnd = 24 * 60 - 1) }

    private fun events(w: String) = runBlocking { repository.publications.recent().filter { it.workId == w }.associateBy { it.chapterKey } }

    @Test fun deletingAWaitingNoticeResolvesItsChapters() = runBlocking {
        val w = work("m81-k", "Nube de hierro", (1..5).map { "$it" })
        publish("m81-k", "6")
        deliver(quiet) // en espera (horas de silencio)
        val waiting = notices(w).single()
        assertEquals(Delivery.WAITING.name, waiting.delivery)
        repository.notices.delete(listOf(waiting.id))
        assertEquals(PublicationLog.SKIPPED, events(w)["6"]!!.state)
        assertEquals(PublicationLog.NOTE_DELETED, events(w)["6"]!!.note)
        // Al acabar el silencio no sale nada, ni se agrupa con lo nuevo; lo nuevo sí sale.
        publish("m81-k", "7")
        assertEquals(1, deliver())
        assertEquals(listOf("7"), notices(w).single().chapterKeys)
        // Otra revisión no vuelve a avisar del 6.
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC)
        assertEquals(0, deliver())
        assertTrue(repository.publications.pending().isEmpty())
    }

    @Test fun orphansLeftByV1_0_229AreRepairedAndLegitWaitingIsKept() = runBlocking {
        val a = work("m81-l", "Ancla de vidrio", (1..5).map { "$it" })
        val b = work("m81-m", "Ancla de sal", (1..5).map { "$it" })
        publish("m81-l", "6")
        publish("m81-m", "6")
        deliver(quiet)
        // Como en la v1.0.229: se borraba la fila del aviso y su capítulo se quedaba en espera para siempre.
        db.noticeDao().delete(listOf(notices(a).single().id))
        assertEquals(PublicationLog.QUEUED, events(a)["6"]!!.state)
        deliver(quiet) // la reparación va en cada pasada del repartidor
        assertEquals(PublicationLog.SKIPPED, events(a)["6"]!!.state)
        // El de la otra obra, con su aviso en espera, no se toca y sale al terminar el silencio.
        assertEquals(PublicationLog.QUEUED, events(b)["6"]!!.state)
        assertEquals(1, deliver())
        assertEquals(PublicationLog.DELIVERED, events(b)["6"]!!.state)
    }

    @Test fun pruningNeverDropsWhatIsStillWaiting() = runBlocking {
        val w = work("m81-n", "Faro de nieve", (1..5).map { "$it" })
        publish("m81-n", "6")
        deliver(quiet)
        fill(5_000)
        // Más que el máximo y una conservación de 0 días: lo que espera se queda.
        repository.notices.prune(0, System.currentTimeMillis() + 86_400_000L)
        assertEquals(Delivery.WAITING.name, notices(w).single().delivery)
        assertEquals(1, deliver())
    }

    // ---- §1.7: «Leer» abre el primer capítulo pendiente que exista, en la fuente elegida ----

    @Test fun readOpensTheFirstPendingAvailableChapter() = runBlocking {
        val w = work("m81-o", "Bahía de papel", (1..10).map { "$it" })
        publish("m81-o", "11", "12", "13")
        deliver()
        val n = notices(w).single()
        open("m81-o", "11", w)
        // Desde el historial: el primero pendiente (el 12), en la fuente elegida.
        val target = com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, notices(w).single(), read = true, fromHistory = true)
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Reader("m81-o", "m81-o-12"), target)
        // Desde Android (lo que dice su aviso: 12 y 13), lo mismo. Tocar el aviso: la ficha, sin darlo por leído.
        assertEquals(target, com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = true))
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Detail(w), com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = false))
        assertNull(notices(w).single().readAt)
        // El 12 desaparece de la fuente: se salta al 13.
        feeds["m81-o"] = feeds["m81-o"]!!.filter { it.first != "12" }
        repository.chapters("m81-o", refresh = true)
        assertEquals(
            com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Reader("m81-o", "m81-o-13"),
            com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = true, fromHistory = true),
        )
        // Ninguno disponible: la ficha, explicándolo.
        feeds["m81-o"] = feeds["m81-o"]!!.filter { it.first != "13" }
        repository.chapters("m81-o", refresh = true)
        val none = com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = true, fromHistory = true)
        assertTrue(none is com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Detail && none.note!!.contains("12, 13"))
    }

    @Test fun androidTextAndReadMatchAcrossChecks() = runBlocking {
        val w = work("m81-p", "Río de cobre", (1..10).map { "$it" })
        publish("m81-p", "11")
        deliver()
        publish("m81-p", "12")
        deliver()
        // El aviso de Android (uno por obra) dice 11 y 12 y lleva el aviso del 12; «Leer» abre el 11, el primero que dice.
        assertEquals("Hay 2 capítulos nuevos disponibles: 11, 12", shownText(w))
        repository.chapters("m81-p")
        val second = notices(w).last()
        assertEquals(listOf("12"), second.chapterKeys)
        assertEquals(
            com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Reader("m81-p", "m81-p-11"),
            com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, second, read = true),
        )
    }

    // ---- §1.8: traducción completada ----

    @Test fun translationCompleteIsDeliveredOpensTheDetailAndHasNoRead() = runBlocking {
        val w = work("m81-q", "Puerto de tinta", (1..5).map { "$it" })
        val n = com.mangamanhwa.app.data.notices.NoticeCenter.translationComplete(w, "Puerto de tinta", "ya están todos en español", System.currentTimeMillis())
        repository.notices.add(listOf(n))
        assertEquals(0, deliver()) // no es de capítulos
        val stored = db.noticeDao().get(n.id)!!
        assertEquals(Delivery.POSTED.name, stored.delivery)
        val shown = notifications.allNotifications.single { it.extras.getCharSequence("android.title") == "Puerto de tinta" && !it.isGroupSummary() }
        assertTrue(shown.actions.isNullOrEmpty())
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Detail(w), com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, stored, read = true))
        // Leer un capítulo de la obra no lo toca (no es un aviso de capítulos).
        repository.saveProgress(chapter("m81-q", "5"), 0, 20, workId = w)
        assertEquals(Delivery.POSTED.name, db.noticeDao().get(n.id)!!.delivery)
    }

    // ---- §1.9: canales y grupos ----

    private fun summaries() = notifications.allNotifications.filter { it.isGroupSummary() }

    private fun android.app.Notification.isGroupSummary() = (flags and android.app.Notification.FLAG_GROUP_SUMMARY) != 0

    @Test fun summariesFollowTheirChannel() = runBlocking {
        val w = work("m81-r", "Cometa de sal", (1..5).map { "$it" })
        val now = System.currentTimeMillis()
        val all = NoticePrefs().let { it.copy(kinds = it.kinds + NoticeKind.GOAL + NoticeKind.SOURCE) }
        // Solo un cambio editorial: su resumen es el de cambios de publicación, no «Capítulos nuevos».
        repository.notices.add(listOf(NoticeEntity("E|1", NoticeKind.ENDED.name, w, "Cometa de sal", "Finalizada.", createdAt = now, delivery = Delivery.NEW.name)))
        deliver(all)
        assertEquals(listOf(PublicationNotifier.CHANNEL_NEWS), summaries().map { it.channelId })
        assertEquals("Cambios de publicación", summaries().single().extras.getCharSequence("android.title"))
        assertNull(notifications.getNotification(PublicationNotifier.SUMMARY_ID))
        context.getSystemService(NotificationManager::class.java).cancelAll()
        // Solo un objetivo: su canal.
        repository.notices.add(listOf(com.mangamanhwa.app.data.notices.NoticeCenter.goal("g1", "Meta ficticia", "Llevas 1 de 3.", "d1", now)))
        deliver(all.copy(quiet = false))
        assertEquals(listOf(PublicationNotifier.CHANNEL_GOALS), summaries().map { it.channelId })
        context.getSystemService(NotificationManager::class.java).cancelAll()
        // Agrupados con capítulos y un tipo desactivado: un resumen por canal; lo desactivado no aparece en ninguno.
        publish("m81-r", "6")
        repository.notices.add(
            listOf(
                NoticeEntity("E|2", NoticeKind.RETURN.name, w, "Cometa de sal", "Vuelve.", createdAt = now, delivery = Delivery.NEW.name),
                NoticeEntity("S|1", NoticeKind.SCHEDULE.name, w, "Cometa de sal", "Cambia de ritmo (oculto).", createdAt = now, delivery = Delivery.NEW.name),
            ),
        )
        deliver(NoticePrefs(mode = com.mangamanhwa.app.data.notices.DeliveryMode.GROUPED))
        assertEquals(setOf(PublicationNotifier.CHANNEL_ID, PublicationNotifier.CHANNEL_NEWS), summaries().map { it.channelId }.toSet())
        val texts = summaries().joinToString { it.extras.getCharSequence("android.text").toString() }
        assertTrue(texts.contains("Vuelve."))
        assertTrue(!texts.contains("oculto"))
        assertEquals("Capítulos nuevos (1)", notifications.getNotification(PublicationNotifier.SUMMARY_ID)!!.extras.getCharSequence("android.title"))
    }

    // ---- §1.11: «Probar notificaciones» ----

    @Test fun testNoticesShowOpenAndClearWithoutTouchingAnything() = runBlocking {
        val w = work("m81-t", "Linterna de nieve", (1..5).map { "$it" })
        db.historyDao().upsert(com.mangamanhwa.app.data.local.HistoryEntity("m81-t-3", w, "Linterna de nieve", null, "ko", "3", 4, 20, 1_000L, sourceId = "m81-t"))
        val events = repository.publications.recent().size
        val activity = repository.observeActivity().first()
        val tracking = repository.tracking.observeAll().first()
        val progress = db.historyDao().get("m81-t-3")
        val prefs = NoticePrefs()
        val msg = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, prefs, com.mangamanhwa.app.data.notices.NoticeTest.What.SINGLE)
        assertTrue(msg, msg.startsWith("Aviso de prueba enviado"))
        val n = notices(w).single()
        assertTrue(n.title.startsWith("[Prueba]"))
        assertEquals(Delivery.POSTED.name, n.delivery)
        val shown = notifications.getNotification(PublicationNotifier.testIdOf(n.id))!!
        assertEquals(PublicationNotifier.CHANNEL_ID, shown.channelId)
        assertEquals(listOf("Leer"), shown.actions.map { it.title.toString() })
        // «Leer» abre el último capítulo que abriste, sin cambiarlo; la tarjeta, la ficha.
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Reader("m81-t", "m81-t-3"), com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = true))
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Detail(w), com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, n, read = false))
        // Nada más cambia: ni eventos de publicación, ni actividad, ni programación, ni progreso.
        assertEquals(events, repository.publications.recent().size)
        assertEquals(activity, repository.observeActivity().first())
        assertEquals(tracking, repository.tracking.observeAll().first())
        assertEquals(progress, db.historyDao().get("m81-t-3"))
        // Leer no la resuelve sola (no es un capítulo nuevo) y no deja el resumen real colgado.
        open("m81-t", "3", w)
        assertNull(notices(w).single().readAt)
        assertEquals(0, db.noticeDao().unreadPostedChapters())
        // Agrupado y recordatorio.
        com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, prefs.copy(kinds = prefs.kinds + NoticeKind.GOAL), com.mangamanhwa.app.data.notices.NoticeTest.What.GROUPED)
        assertNotNull(notifications.getNotification(PublicationNotifier.TEST_SUMMARY_ID))
        com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, prefs.copy(kinds = prefs.kinds + NoticeKind.GOAL), com.mangamanhwa.app.data.notices.NoticeTest.What.GOAL)
        val goal = db.noticeDao().all().single { it.kindOf == NoticeKind.GOAL }
        assertEquals(com.mangamanhwa.app.ui.notices.NoticeTargets.Target.Goals(null), com.mangamanhwa.app.ui.notices.NoticeTargets.resolve(repository, goal, read = false))
        // Se borran todas, del historial y de Android; los avisos reales no se tocan.
        db.noticeDao().insert(listOf(NoticeEntity("REAL|1", NoticeKind.ENDED.name, w, "Linterna de nieve", "Finalizada.", createdAt = 1L, delivery = Delivery.POSTED.name)))
        assertEquals(4, com.mangamanhwa.app.data.notices.NoticeTest.clear(context, repository))
        assertEquals(listOf("REAL|1"), db.noticeDao().all().map { it.id })
        assertNull(notifications.getNotification(PublicationNotifier.testIdOf(n.id)))
        assertNull(notifications.getNotification(PublicationNotifier.TEST_SUMMARY_ID))
    }

    @Test fun testNoticesRespectSettingsAndExplainTheBlock() = runBlocking {
        work("m81-u", "Puente de tiza", (1..3).map { "$it" })
        val what = com.mangamanhwa.app.data.notices.NoticeTest.What.SINGLE
        val off = NoticePrefs().let { it.copy(kinds = it.kinds - NoticeKind.CHAPTERS) }
        val msg = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, off, what)
        assertTrue(msg, msg.contains("está desactivado"))
        assertEquals(Delivery.NOT_POSTED.name, db.noticeDao().all().single().delivery)
        assertTrue(notifications.allNotifications.isEmpty())
        // Sin permiso: lo explica y no pide nada.
        shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), what).contains("permiso"))
        // Horas de silencio que cubren todo el día.
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val quiet = NoticePrefs(quiet = true, quietStart = 0, quietEnd = 24 * 60 - 1)
        assertTrue(com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, quiet, what).contains("silencio"))
        assertTrue(notifications.allNotifications.isEmpty())
        // Sin obras: lo dice.
        db.libraryDao().getAll().forEach { db.libraryDao().delete(it.mangaId) }
        assertTrue(com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), what).contains("Añade"))
    }

    /** Revisión independiente: la prueba sigue las mismas reglas que un aviso real (obra silenciada, resumen diario, canal). */
    @Test fun testNoticesFollowTheWorkAndTheDeliveryMode() = runBlocking {
        val w = work("m81-v", "Faro de papel", (1..3).map { "$it" })
        val what = com.mangamanhwa.app.data.notices.NoticeTest.What.SINGLE
        // Agrupado con una sola obra: los dos avisos son de capítulos (el canal del resumen), no de otro tipo.
        com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), com.mangamanhwa.app.data.notices.NoticeTest.What.GROUPED)
        assertEquals(listOf(NoticeKind.CHAPTERS, NoticeKind.CHAPTERS), db.noticeDao().all().map { it.kindOf })
        assertNotNull(notifications.getNotification(PublicationNotifier.TEST_SUMMARY_ID))
        com.mangamanhwa.app.data.notices.NoticeTest.clear(context, repository)
        // Resumen diario: los avisos reales esperan, así que la prueba tampoco sale y lo explica.
        val daily = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(mode = com.mangamanhwa.app.data.notices.DeliveryMode.DAILY), what)
        assertTrue(daily, daily.contains("resumen diario"))
        assertTrue(notifications.allNotifications.isEmpty())
        // Obra silenciada: tampoco, y dice dónde se cambia.
        repository.tracking.setNoticePrefs(w, null, com.mangamanhwa.app.data.notices.NoticePolicy.MUTED_FOREVER)
        val muted = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), what)
        assertTrue(muted, muted.contains("Obra silenciada") && muted.contains("Avisos de esta obra"))
        assertTrue(notifications.allNotifications.isEmpty())
        // «Todos los avisos» en la obra: sale aunque el tipo esté apagado en general (como un aviso real).
        repository.tracking.setNoticePrefs(w, com.mangamanhwa.app.data.notices.WorkNoticeMode.ALL, null)
        val off = NoticePrefs().let { it.copy(kinds = it.kinds - NoticeKind.CHAPTERS) }
        val all = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, off, what)
        assertTrue(all, all.startsWith("Aviso de prueba enviado"))
    }

    // ---- §1.13: «Borrar todos tus datos de una obra» también borra sus avisos ----

    @Test fun erasingAllTheDataOfAWorkClearsItsNotices() = runBlocking {
        val w = work("m81-e", "Velero de cartón", (1..10).map { "$it" })
        val other = work("m81-f", "Molino de cobre", (1..3).map { "$it" })
        publish("m81-e", "11")
        publish("m81-f", "4")
        deliver()
        publish("m81-e", "12")
        deliver(NoticePrefs(quiet = true, quietStart = 0, quietEnd = 24 * 60 - 1)) // el 12 espera
        assertNotNull(shownText(w))
        val removal = repository.removal(null)
        assertTrue(removal.data(w).personalLines().any { it.contains("avisos del historial") })
        removal.eraseAll(w)
        assertTrue(notices(w).isEmpty())
        assertEquals(1, notices(other).size)
        assertNull("su aviso de Android se quita", shownText(w))
        // El que esperaba no sale después.
        assertEquals(PublicationLog.SKIPPED, events(w)["12"]?.state)
        assertEquals(0, deliver())
    }
}
