package com.mangamanhwa.app.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.room.Room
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
import com.mangamanhwa.app.data.notices.NoticePrefs
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.update.PublicationEventEntity
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.data.update.PublicationNotifier
import com.mangamanhwa.app.ui.notices.NoticeTargets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * M9.1 §2.1–2.2 (auditoría externa de la v1.0.231): borrar un aviso es definitivo y cada aviso apunta lo que de verdad pasó
 * en Android. Por el camino real: la revisión detecta, el repartidor avisa, se borra desde el historial y llega otro
 * capítulo. Datos ficticios; red simulada; Android simulado (Robolectric).
 */
@RunWith(RobolectricTestRunner::class)
class NoticesM91Test {
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private val notifications get() = shadowOf(manager)
    private val defaultShow = PublicationNotifier.show

    private val feeds = HashMap<String, List<String>>()

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val id = url.pathSegments.getOrNull(1).orEmpty()
        val items = feeds[id].orEmpty().joinToString(",") { n ->
            """{"id":"$id-$n","attributes":{"chapter":"$n","translatedLanguage":"es","pages":20,"readableAt":"2030-01-01T10:00:00+00:00"}}"""
        }
        val body = if (url.pathSegments.lastOrNull() == "feed") """{"data":[$items],"total":${feeds[id].orEmpty().size}}""" else "{}"
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // Otras pruebas de la batería dejan WorkManager iniciado con ejecutores que no hacen nada (sus consultas no
        // volverían nunca): se empieza de cero con uno que sí trabaja, como en NoticeRescheduleM81Test.
        listOf("sDelegatedInstance", "sDefaultInstance").forEach { name ->
            androidx.work.impl.WorkManagerImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, null)
        }
        androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().setExecutor(java.util.concurrent.Executors.newSingleThreadExecutor()).build())
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val extensions = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { extensions.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(client, json), db, ExtensionCatalog(extensions))
        // Como en la app (MangaApp): leer actualiza el aviso de Android y borrar lo quita o lo rehace.
        repository.onSeen = { PublicationNotifier.refresh(context, repository.publications, it) }
        NoticeCenter.onDeleted = { PublicationNotifier.afterDelete(context, repository.publications, it) }
    }

    @After fun tearDown() {
        PublicationNotifier.show = defaultShow
        NoticeCenter.onDeleted = null
        db.close()
    }

    private suspend fun work(source: String, title: String, last: Int = 100): String {
        val workId = repository.works.ensure(source, title)
        db.libraryDao().upsert(LibraryEntity(workId, title, null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = source))
        feeds[source] = (1..last).map { "$it" }
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC) // punto de partida
        return workId
    }

    private suspend fun publish(source: String, vararg numbers: String) {
        feeds[source] = feeds[source]!! + numbers
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC)
    }

    private suspend fun deliver(prefs: NoticePrefs = NoticePrefs(), now: Long = System.currentTimeMillis()) =
        PublicationNotifier.deliver(context, repository.publications, repository.notices, prefs, info = { PublicationNotifier.WorkInfo() }, now = now, zone = ZoneOffset.UTC)

    private suspend fun notices(workId: String): List<NoticeEntity> = db.noticeDao().all().filter { it.workId == workId }.sortedBy { it.createdAt }

    private fun shownText(workId: String) =
        notifications.getNotification(PublicationNotifier.idFor(workId))?.extras?.getCharSequence("android.text")?.toString()

    private fun events(w: String) = runBlocking { repository.publications.all().filter { it.workId == w }.associateBy { it.chapterKey } }

    /** Adónde lleva «Leer» del aviso desde Android (el camino del toque en la barra). */
    private suspend fun readTarget(n: NoticeEntity) = NoticeTargets.resolve(repository, n, read = true, fromHistory = false)

    private suspend fun assertOnly102(w: String, source: String) {
        publish(source, "102")
        assertEquals(1, deliver())
        val fresh = notices(w).single()
        assertEquals(listOf("102"), fresh.chapterKeys)
        assertEquals("Capítulo 102 nuevo", shownText(w))
        assertEquals(NoticeTargets.Target.Reader(source, "$source-102"), readTarget(fresh))
        // Borrar no es leer: el 101 no tiene progreso y sigue sin leer.
        assertNull(db.progressDao().get("$source-101"))
        assertEquals(PublicationLog.SKIPPED, events(w)["101"]!!.state)
    }

    // ---- §2.1: el escenario de la auditoría, por cada forma de borrar ----

    @Test fun deletingADeliveredNoticeKeepsItsChapterOutOfTheNextOne() = runBlocking {
        val w = work("m91-a", "Faro de papel")
        publish("m91-a", "101")
        assertEquals(1, deliver())
        assertEquals("Capítulo 101 nuevo", shownText(w))
        repository.notices.delete(listOf(notices(w).single().id))
        // También se quita de la barra de Android.
        assertNull(shownText(w))
        assertEquals(PublicationLog.NOTE_DELETED, events(w)["101"]!!.note)
        assertOnly102(w, "m91-a")
    }

    @Test fun deletingWithFiltersOrTheWholeHistoryIsAlsoDefinitive() = runBlocking {
        val byFilter = work("m91-b", "Nube de hierro")
        publish("m91-b", "101")
        deliver()
        assertEquals(1, repository.notices.deleteWhere(NoticeKind.CHAPTERS.name, unread = true))
        assertOnly102(byFilter, "m91-b")

        val all = work("m91-c", "Jardín de tinta")
        publish("m91-c", "101")
        deliver()
        repository.notices.deleteWhere(null, unread = false)
        assertOnly102(all, "m91-c")
    }

    @Test fun groupedAndPartlyReadNoticesOnlyDismissWhatIsUnread() = runBlocking {
        val w = work("m91-d", "Río de cristal")
        publish("m91-d", "101", "102")
        deliver()
        val both = notices(w).single()
        assertEquals(listOf("101", "102"), both.chapterKeys)
        // Lee el 101 de verdad (lector); luego borra el aviso, que aún tenía el 102 sin leer.
        repository.chapters("m91-d")
        repository.saveProgress(Chapter("m91-d-101", "m91-d", "101", null, null, "es", emptyList(), 20, null), 19, 20, workId = w)
        repository.notices.delete(listOf(both.id))
        assertEquals(PublicationLog.SEEN, events(w)["101"]!!.state)
        assertEquals(PublicationLog.SKIPPED, events(w)["102"]!!.state)
        assertNull(db.progressDao().get("m91-d-102"))
        publish("m91-d", "103")
        deliver()
        assertEquals(listOf("103"), notices(w).single().chapterKeys)
        assertEquals("Capítulo 103 nuevo", shownText(w))
    }

    @Test fun deletingOneWorkKeepsTheOthersAndRebuildsTheSummary() = runBlocking {
        val a = work("m91-e", "Alba de sal")
        val b = work("m91-f", "Brisa de lata")
        publish("m91-e", "101")
        publish("m91-f", "101")
        deliver()
        assertTrue(notifications.getNotification(PublicationNotifier.SUMMARY_ID) != null)
        repository.notices.delete(listOf(notices(a).single().id))
        assertNull(shownText(a))
        assertEquals("Capítulo 101 nuevo", shownText(b))
        val summary = notifications.getNotification(PublicationNotifier.SUMMARY_ID)!!.extras.getCharSequence("android.text").toString()
        assertTrue(summary, "Brisa de lata" in summary && "Alba de sal" !in summary)
        repository.notices.delete(listOf(notices(b).single().id))
        assertNull(notifications.getNotification(PublicationNotifier.SUMMARY_ID))
    }

    @Test fun deletingWhileItIsBeingPostedWinsOnceThePassEnds() = runBlocking {
        val w = work("m91-g", "Campana de hielo")
        publish("m91-g", "101")
        var deleting: Deferred<Unit>? = null
        // Al mostrarse el aviso en Android (la pasada aún tiene el cerrojo) se borra desde el historial.
        PublicationNotifier.show = { c, id, n ->
            defaultShow(c, id, n)
            if (deleting == null && id == PublicationNotifier.idFor(w)) {
                val ids = runBlocking { notices(w).map { it.id } }
                deleting = CoroutineScope(Dispatchers.Default).async { repository.notices.delete(ids) }
            }
        }
        assertEquals(1, deliver())
        withTimeout(10_000) { deleting!!.await() }
        assertTrue(notices(w).isEmpty())
        assertNull(shownText(w))
        assertEquals(PublicationLog.SKIPPED, events(w)["101"]!!.state)
        PublicationNotifier.show = defaultShow
        assertOnly102(w, "m91-g")
    }

    @Test fun deletingAWaitingNoticeDuringQuietHoursNeverPostsIt() = runBlocking {
        val w = work("m91-h", "Torre de musgo")
        val quiet = NoticePrefs(quiet = true, quietStart = 0, quietEnd = 24 * 60 - 1)
        publish("m91-h", "101")
        deliver(quiet)
        assertEquals(Delivery.WAITING.name, notices(w).single().delivery)
        repository.notices.delete(listOf(notices(w).single().id))
        // Acaba el silencio: no sale nada.
        assertEquals(0, deliver())
        assertNull(shownText(w))
        assertOnly102(w, "m91-h")
    }

    /** Lo que espera al resumen diario no sale antes de tiempo dentro del aviso de otro capítulo de la misma obra. */
    @Test fun chaptersHeldForTheDailyDigestDoNotLeakIntoAnotherNotice() = runBlocking {
        val w = work("m91-i", "Puente de arena")
        val daily = NoticePrefs(mode = DeliveryMode.DAILY, digestMinute = 8 * 60)
        fun at(h: Int, m: Int = 0) = LocalDateTime.of(2031, 3, 10, h, m).toInstant(ZoneOffset.UTC).toEpochMilli()
        publish("m91-i", "101")
        assertEquals(0, deliver(daily, at(7))) // espera al resumen de las 8:00
        publish("m91-i", "102")
        // A las 9:00 sale el 101 (llegó antes del resumen); el 102 llegó después y espera al de mañana.
        assertEquals(1, deliver(daily, at(9)))
        assertEquals("Capítulo 101 nuevo", shownText(w))
        val (n101, n102) = notices(w)
        assertEquals(Delivery.POSTED.name, n101.delivery)
        assertEquals(Delivery.WAITING.name, n102.delivery)
        assertEquals(NoticeTargets.Target.Reader("m91-i", "m91-i-101"), readTarget(n101))
    }

    /** Lo que dejaron las versiones anteriores: avisados cuyo aviso ya no está en el historial. */
    @Test fun deliveredChaptersWithoutANoticeFromOlderVersionsAreRepaired() = runBlocking {
        val w = work("m91-j", "Sombra de cobre")
        db.publicationEventDao().upsertAll(
            listOf(PublicationEventEntity("$w|101", w, "Sombra de cobre", "101", 101.0, null, 1L, PublicationLog.VIA_PERIODIC, PublicationLog.DELIVERED, 2L)),
        )
        assertOnly102(w, "m91-j")
        assertEquals(PublicationLog.NOTE_ORPHAN, events(w)["101"]!!.note)
    }

    // ---- §2.2: lo rechazado no consta como avisado ----

    @Test fun aRejectedGroupedSummaryLeavesItsNoticesNotPosted() = runBlocking {
        val a = work("m91-k", "Lluvia de cobre")
        val b = work("m91-l", "Viento de papel")
        publish("m91-k", "101")
        publish("m91-l", "101")
        // Se retira el permiso justo al mostrar el resumen (el único aviso del modo agrupado).
        PublicationNotifier.show = { _, _, _ -> throw SecurityException("sin permiso") }
        assertEquals(0, deliver(NoticePrefs(mode = DeliveryMode.GROUPED)))
        for (w in listOf(a, b)) {
            val n = notices(w).single()
            assertEquals(Delivery.NOT_POSTED.name, n.delivery)
            assertEquals(PublicationLog.NOTE_SECURITY, n.note)
            assertEquals(PublicationLog.SKIPPED, events(w)["101"]!!.state)
        }
    }

    @Test fun aPartialFailureOnlyAffectsTheRejectedNotice() = runBlocking {
        val a = work("m91-m", "Isla de tiza")
        val b = work("m91-n", "Valle de humo")
        publish("m91-m", "101")
        publish("m91-n", "101")
        // Android acepta el primero y rechaza el de la otra obra (permiso retirado a mitad).
        PublicationNotifier.show = { c, id, n -> if (id == PublicationNotifier.idFor(b)) throw SecurityException("sin permiso") else defaultShow(c, id, n) }
        assertEquals(1, deliver())
        assertEquals(Delivery.POSTED.name, notices(a).single().delivery)
        assertEquals(PublicationLog.DELIVERED, events(a)["101"]!!.state)
        assertEquals(Delivery.NOT_POSTED.name, notices(b).single().delivery)
        assertEquals(PublicationLog.SKIPPED, events(b)["101"]!!.state)
    }

    @Test fun aDisabledChannelIsNotRecordedAsPosted() = runBlocking {
        val w = work("m91-o", "Mar de lino")
        // Desactivado por el usuario en los ajustes de Android (Shiori no lo cambia al crear sus canales).
        manager.createNotificationChannel(NotificationChannel(PublicationNotifier.CHANNEL_ID, "Capítulos nuevos", NotificationManager.IMPORTANCE_NONE))
        publish("m91-o", "101")
        assertEquals(0, deliver())
        val n = notices(w).single()
        assertEquals(Delivery.NOT_POSTED.name, n.delivery)
        assertTrue(n.note!!, "desactivada" in n.note!!)
        assertEquals(NotificationManager.IMPORTANCE_NONE, manager.getNotificationChannel(PublicationNotifier.CHANNEL_ID).importance)
        assertNull(shownText(w))
    }

    // ---- §2.3: «Probar notificaciones» ----

    private fun opened(w: String, source: String, n: String, at: Long) = runBlocking {
        db.historyDao().upsert(com.mangamanhwa.app.data.local.HistoryEntity("$source-$n", w, "Prueba", null, "ko", n, 19, 20, at, sourceId = source))
    }

    private fun testText(n: NoticeEntity) =
        notifications.getNotification(PublicationNotifier.testIdOf(n.id))?.extras?.getCharSequence("android.text")?.toString()

    private suspend fun read(source: String, n: String, w: String) {
        repository.chapters(source)
        repository.saveProgress(Chapter("$source-$n", source, n, null, null, "es", emptyList(), 20, null), 19, 20, workId = w)
    }

    @Test fun aTestNoticeWithTwoChaptersFollowsWhatYouOpen() = runBlocking {
        val w = work("m91-p", "Cometa de lana", last = 6)
        opened(w, "m91-p", "3", 1_000L)
        opened(w, "m91-p", "4", 2_000L)
        val events = repository.publications.all()
        val tracking = repository.tracking.observeAll().first()
        val msg = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), com.mangamanhwa.app.data.notices.NoticeTest.What.TWO_CHAPTERS)
        assertTrue(msg, msg.startsWith("Aviso de prueba enviado"))
        val n = notices(w).single()
        assertEquals(listOf("3", "4"), n.chapterKeys)
        assertEquals(NoticeTargets.Target.Reader("m91-p", "m91-p-3"), readTarget(n))
        // Abres el primero: el segundo sigue pendiente, el aviso de Android lo dice y «Leer» lleva a él.
        read("m91-p", "3", w)
        assertNull(notices(w).single().readAt)
        assertTrue(testText(n)!!, "Queda el capítulo 4" in testText(n)!!)
        assertEquals(NoticeTargets.Target.Reader("m91-p", "m91-p-4"), readTarget(notices(w).single()))
        // Abres el segundo: la prueba queda leída y se quita de Android.
        read("m91-p", "4", w)
        assertTrue(notices(w).single().readAt != null)
        assertNull(testText(n))
        // No ha tocado capítulos nuevos ni la programación (lo de leer es tuyo: lo hiciste en el lector).
        assertEquals(events, repository.publications.all())
        assertEquals(tracking, repository.tracking.observeAll().first())
        // Sin dos capítulos abiertos de una obra, lo explica.
        db.historyDao().clear()
        val none = com.mangamanhwa.app.data.notices.NoticeTest.send(context, repository, NoticePrefs(), com.mangamanhwa.app.data.notices.NoticeTest.What.TWO_CHAPTERS)
        assertTrue(none, none.contains("dos capítulos"))
    }

    @Test fun aScheduledTestWaitsInTheHistoryAndDeletingItStopsIt() = runBlocking {
        val w = work("m91-q", "Ancla de vidrio", last = 3)
        opened(w, "m91-q", "2", 1_000L)
        val tool = com.mangamanhwa.app.data.notices.NoticeTest
        val msg = tool.schedule(context, repository, now = 5_000L)
        assertTrue(msg, msg.startsWith("Programado"))
        val waiting = notices(w).single()
        assertEquals(Delivery.WAITING.name, waiting.delivery)
        // El repartidor de avisos reales no la toca (no es un aviso retenido de verdad).
        assertEquals(0, deliver())
        assertEquals(Delivery.WAITING.name, notices(w).single().delivery)
        // Llega su hora (con la app cerrada lo hace el trabajo programado): sale y queda como avisada.
        assertTrue(tool.runScheduled(context, repository, NoticePrefs(), listOf(waiting.id), grouped = false)!!.startsWith("Aviso de prueba enviado"))
        assertEquals(Delivery.POSTED.name, notices(w).single().delivery)
        assertTrue(testText(waiting) != null)
        // Otra programada, borrada del historial antes de su hora: no sale.
        tool.clear(context, repository)
        tool.schedule(context, repository, now = 6_000L)
        val second = notices(w).single()
        repository.notices.delete(listOf(second.id))
        assertNull(tool.runScheduled(context, repository, NoticePrefs(), listOf(second.id), grouped = false))
        assertTrue(notifications.allNotifications.isEmpty())
        // «Borrar avisos de prueba» también la cancela antes de su hora.
        tool.schedule(context, repository, now = 7_000L)
        val work = androidx.work.WorkManager.getInstance(context)
        assertEquals(androidx.work.WorkInfo.State.ENQUEUED, work.getWorkInfosForUniqueWork("notice-test").get().single().state)
        assertEquals(1, tool.clear(context, repository))
        assertTrue(db.noticeDao().all().isEmpty())
        assertEquals(androidx.work.WorkInfo.State.CANCELLED, work.getWorkInfosForUniqueWork("notice-test").get().single().state)
    }

    @Test fun aScheduledTestDuringQuietHoursExplainsTheBlock() = runBlocking {
        val w = work("m91-r", "Remo de seda", last = 3)
        opened(w, "m91-r", "2", 1_000L)
        val tool = com.mangamanhwa.app.data.notices.NoticeTest
        tool.schedule(context, repository, now = 5_000L)
        val quiet = NoticePrefs(quiet = true, quietStart = 0, quietEnd = 24 * 60 - 1)
        val msg = tool.runScheduled(context, repository, quiet, listOf(notices(w).single().id), grouped = false)!!
        assertTrue(msg, msg.contains("silencio"))
        assertEquals(Delivery.NOT_POSTED.name, notices(w).single().delivery)
        assertTrue(notifications.allNotifications.isEmpty())
    }

    // ---- Revisión independiente de M9.1 ----

    @Test fun aGapAndANewChapterFoundTogetherBothShowOnAndroid() = runBlocking {
        val src = "m91-s"
        val w = repository.works.ensure(src, "Puente de arena")
        db.libraryDao().upsert(LibraryEntity(w, "Puente de arena", null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = src))
        feeds[src] = (1..100).filter { it != 50 }.map { "$it" }
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC) // punto de partida, sin el 50
        repository.checkUpdates(via = PublicationLog.VIA_PERIODIC) // ya consta que falta el 50
        publish(src, "50", "101")
        deliver()
        assertEquals(setOf(NoticeKind.TRANSLATION.name, NoticeKind.CHAPTERS.name), notices(w).map { it.kind }.toSet())
        // Los dos avisos comparten el aviso de Android de la obra: el segundo no puede ocultar los capítulos del primero.
        val text = shownText(w)!!
        assertTrue(text, "50" in text && "101" in text)
    }

    @Test fun afterDeletingTheNewestNoticeAndroidOpensTheOneThatIsLeft() = runBlocking {
        val w = work("m91-t", "Cometa de lino")
        publish("m91-t", "101")
        deliver()
        val first = notices(w).single()
        publish("m91-t", "102")
        deliver()
        val second = notices(w).single { it.id != first.id }
        repository.notices.delete(listOf(second.id))
        assertEquals("Capítulo 101 nuevo", shownText(w))
        val shown = notifications.getNotification(PublicationNotifier.idFor(w))!!
        assertEquals(first.id, shadowOf(shown.contentIntent).savedIntent.getStringExtra(PublicationNotifier.EXTRA_NOTICE))
        val leer = shown.actions.single { it.title == "Leer" }
        assertEquals(first.id, shadowOf(leer.actionIntent).savedIntent.getStringExtra(PublicationNotifier.EXTRA_NOTICE))
    }

    @Test fun deletingAScheduledTestFromTheHistoryCancelsItsWork() = runBlocking {
        val w = work("m91-u", "Faro de lana", last = 3)
        opened(w, "m91-u", "2", 1_000L)
        val tool = com.mangamanhwa.app.data.notices.NoticeTest
        tool.schedule(context, repository, now = 5_000L)
        val work = androidx.work.WorkManager.getInstance(context)
        assertEquals(androidx.work.WorkInfo.State.ENQUEUED, work.getWorkInfosForUniqueWork("notice-test").get().single().state)
        repository.notices.delete(listOf(notices(w).single().id))
        assertEquals(androidx.work.WorkInfo.State.CANCELLED, work.getWorkInfosForUniqueWork("notice-test").get().single().state)
    }

    @Test fun aScheduledTestDeletedWhileItGoesOutDoesNotComeBack() = runBlocking {
        val w = work("m91-v", "Vela de cobre", last = 3)
        opened(w, "m91-v", "2", 1_000L)
        val tool = com.mangamanhwa.app.data.notices.NoticeTest
        tool.schedule(context, repository, now = 5_000L)
        val waiting = notices(w).single()
        // Se borra del historial justo mientras sale (entre leerlo y apuntar cómo salió).
        PublicationNotifier.show = { c, id, n -> runBlocking { db.noticeDao().delete(listOf(waiting.id)) }; defaultShow(c, id, n) }
        tool.runScheduled(context, repository, NoticePrefs(), listOf(waiting.id), grouped = false)
        assertTrue(notices(w).isEmpty())
    }

    @Test fun schedulingASecondTestDoesNotStrandTheFirst() = runBlocking {
        val w = work("m91-x", "Brújula de miel", last = 3)
        opened(w, "m91-x", "2", 1_000L)
        val tool = com.mangamanhwa.app.data.notices.NoticeTest
        tool.schedule(context, repository, now = 5_000L)
        tool.schedule(context, repository, now = 6_000L)
        // Solo la última sigue «en espera» (su trabajo sustituyó al de la primera, que ya no saldría nunca).
        assertEquals(listOf(Delivery.NOT_POSTED.name, Delivery.WAITING.name), notices(w).map { it.delivery })
    }
}
