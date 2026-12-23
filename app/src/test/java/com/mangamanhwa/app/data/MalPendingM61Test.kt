package com.mangamanhwa.app.data

import androidx.work.ListenableWorker
import com.mangamanhwa.app.data.backup.BackupManager
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalLinkEntity
import com.mangamanhwa.app.data.mal.MalPushWorker
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.works.WorkRemoval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap

/**
 * M6.1 §1–§3: una obra vinculada a mano con «Sincronizar sola» apagada se queda en Shiori hasta que sincronices tú, por
 * cualquier camino (envío de pendientes, vuelta de la conexión, arranque, cambios de la obra); una ya autorizada que no se
 * pudo enviar sí se reintenta; y quitarla de tu lista, «Esta no es mi obra» o cambiar el número anulan lo que estaba por
 * enviar. MyAnimeList simulado con una lista que recuerda lo añadido; obras y números inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalPendingM61Test : MalTestBase() {
    /** La lista simulada de MyAnimeList: número → estado. Lo que se añade (PATCH) entra; lo que se quita (DELETE) sale. */
    private val remoteList = ConcurrentHashMap<Int, String>()
    private var offline = false
    /** Números cuyo envío MyAnimeList rechaza (500). */
    private val failing = ConcurrentHashMap.newKeySet<Int>()
    private var queued = 0
    /** Sin ninguna conexión: también falla la lectura de tu lista. */
    @Volatile private var listOffline = false
    /** Mientras no se abra, la lectura de tu lista espera (una sincronización «en marcha»). */
    @Volatile private var listGate: java.util.concurrent.CountDownLatch? = null
    /** Números que MyAnimeList ya no tiene (404). */
    private val gone = ConcurrentHashMap.newKeySet<Int>()
    /** Lo que pasa en Shiori mientras MyAnimeList recibe el envío de ese número. */
    private val duringSend = ConcurrentHashMap<Int, () -> Unit>()

    @Before fun fakeList() {
        ((9650..9669) + (9670..9679) + (9693..9699)).forEach { byId[it] = node(it, "Obra inventada $it") }
        onApi = { r ->
            val id = Regex("/v2/manga/(\\d+)/my_list_status").find(r.url.encodedPath)?.groupValues?.get(1)?.toInt()
            when {
                // Sin conexión justo al enviar (la cuenta ya se conocía).
                offline && id != null -> throw java.net.UnknownHostException("sin conexión")
                id != null && id in failing && r.method == "PATCH" -> respond(r, 500, "{}")
                id != null && id in gone && r.method == "PATCH" -> respond(r, 404, "{}")
                id != null && r.method == "PATCH" && duringSend.containsKey(id) -> { duringSend.remove(id)!!.invoke(); remoteList[id] = "reading"; null }
                id != null && r.method == "PATCH" -> { remoteList[id] = "reading"; null }
                id != null && r.method == "DELETE" -> { remoteList.remove(id); null }
                listOffline && r.url.encodedPath.endsWith("/users/@me/mangalist") -> throw java.net.UnknownHostException("sin conexión")
                r.url.encodedPath.endsWith("/users/@me/mangalist") && listGate != null -> {
                    listGate!!.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    null
                }
                r.url.encodedPath.endsWith("/users/@me/mangalist") -> respond(
                    r, 200,
                    "{\"data\":[" + remoteList.entries.joinToString(",") { (k, v) ->
                        "{\"node\":${node(k, "Obra inventada $k")},\"list_status\":{\"status\":\"$v\",\"num_chapters_read\":0}}"
                    } + "]}",
                )
                else -> null
            }
        }
    }

    private fun newSync(autoAdd: Boolean = true, client: MalClient = mal) = MalSync(
        context, client, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0,
        optionsOf = { MalOptions(autoAdd = autoAdd) }, onPending = { queued++ },
    )

    /** Cerrar Shiori y volver a abrirla: sesión, preferencias y base de datos se conservan; lo demás empieza de cero. */
    private fun restart(autoAdd: Boolean) = newSync(autoAdd, MalClient(context, http, FakeTokenCipher()))

    private fun sendsTo(id: Int) = patches.count { it.startsWith("PATCH") && "/$id/" in it }

    private fun entry(id: Int) = MalEntry(id, "Obra inventada $id", emptyList(), null, 0)

    /** §2: cada etapa por separado, con «Añadir obras nuevas» apagado y encendido. */
    @Test fun manualLinkWithAutoSyncOffWaitsForYourSyncWithoutAutoAdd() = staged(autoAdd = false, ref = "md-m61a", id = 9650)

    @Test fun manualLinkWithAutoSyncOffWaitsForYourSyncWithAutoAdd() = staged(autoAdd = true, ref = "md-m61b", id = 9651)

    private fun staged(autoAdd: Boolean, ref: String, id: Int) = runBlocking {
        val s = newSync(autoAdd)
        // 1–2. «Sincronizar sola» apagada; «Añadir obras nuevas» según el caso.
        s.autoSync = false
        val w = add(ref, "Obra $ref")
        // 3. Vincular a mano.
        s.link(w, entry(id))
        // 4. Nada enviado.
        assertEquals(0, sendsTo(id))
        // 5–6. El envío de pendientes no la envía.
        s.pushPending()
        assertEquals("pushPending la envió", 0, sendsTo(id))
        // 7–8. La vuelta de la conexión (el trabajo de WorkManager) tampoco.
        assertEquals(ListenableWorker.Result.success(), MalPushWorker.run(s, MalOptions(autoAdd = autoAdd), 0))
        assertEquals("la vuelta de la conexión la envió", 0, sendsTo(id))
        // Cambiar su estado o leer un capítulo (el envío agrupado de los cambios de la obra) tampoco.
        repository.onLibraryChanged = { ids -> s.schedulePush(ids) }
        repository.setStatus(listOf(w), ReadingStatus.COMPLETED)
        delay(5_000)
        assertEquals("un cambio de la obra la envió", 0, sendsTo(id))
        repository.onLibraryChanged = null
        // 9–10. Cerrar y volver a abrir Shiori (con lo que hace al arrancar): sigue esperando.
        val again = restart(autoAdd)
        again.afterAppStart()
        again.pushPending()
        assertEquals("el arranque la envió", 0, sendsTo(id))
        assertTrue(db.malLinkDao().get(w)!!.dirty)
        assertEquals("la vinculación sigue en Shiori", id, malOf(w))
        // 11–12. «Sincronizar ahora»: llega una vez.
        again.syncAll()
        assertEquals(1, sendsTo(id))
        assertTrue(remoteList.containsKey(id))
        assertFalse(db.malLinkDao().get(w)!!.dirty)
        // 13–14. Repetir no la duplica.
        again.syncAll()
        again.pushPending()
        assertEquals("se volvió a enviar", 1, sendsTo(id))
    }

    /** §1.1: una vinculación que autorizaste (con «Sincronizar sola») y no salió por falta de conexión sí se reintenta. */
    @Test fun authorizedLinkThatFailedOfflineIsSentWhenTheConnectionReturns() = runBlocking {
        val s = newSync(autoAdd = false)
        val w = add("md-m61c", "Obra md-m61c")
        offline = true
        s.link(w, entry(9652))
        assertEquals(0, sendsTo(9652))
        assertTrue(db.malLinkDao().get(w)!!.dirty)
        assertEquals("se programó para cuando vuelva la conexión", 1, queued)
        // Aunque después apagues «Sincronizar sola» y cierres Shiori, lo que ya autorizaste sigue por enviar.
        s.autoSync = false
        val again = restart(autoAdd = false)
        offline = false
        assertEquals(ListenableWorker.Result.success(), MalPushWorker.run(again, MalOptions(autoAdd = false), 0))
        assertEquals(1, sendsTo(9652))
        assertFalse(db.malLinkDao().get(w)!!.dirty)
        again.pushPending()
        assertEquals(1, sendsTo(9652))
    }

    /** §1.1: volver a activar «Sincronizar sola» deja que la sincronización automática la envíe (comportamiento documentado). */
    @Test fun turningAutoSyncBackOnLetsItGo() = runBlocking {
        val s = newSync()
        s.autoSync = false
        val w = add("md-m61d", "Obra md-m61d")
        s.link(w, entry(9653))
        s.afterAppStart()
        assertEquals(0, sendsTo(9653))
        s.autoSync = true
        restart(autoAdd = true).afterAppStart()
        assertEquals(1, sendsTo(9653))
        s.autoSync = true
    }

    // ---- §3.3 ----

    /** 1. Vinculada a mano sin enviar, la quitas de tu lista de MyAnimeList: sincronizar no la vuelve a añadir. */
    @Test fun removedFromTheListBeforeSyncingIsNeverAddedBack() = runBlocking {
        val s = newSync(autoAdd = true)
        s.autoSync = false
        val w = add("md-m61e", "Obra md-m61e")
        s.link(w, entry(9654))
        assertTrue(WorkRemoval(db, null, s).removeFromMal(w).isSuccess)
        repeat(3) { s.syncAll(); s.pushPending() }
        assertEquals("se volvió a añadir: $patches", 0, sendsTo(9654))
        assertFalse(remoteList.containsKey(9654))
        s.autoSync = true
    }

    /** 2 y 6. «Esta no es mi obra» anula el envío pendiente; repetir la sincronización no recupera el número rechazado. */
    @Test fun notMineCancelsThePendingAddEvenIfTheWorkIsLinkedAgainLater() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val w = add("md-m61f", "Obra md-m61f")
        s.link(w, entry(9655))
        s.notMine(w)
        repeat(3) { s.syncAll() }
        assertEquals(0, sendsTo(9655))
        // Más tarde la obra queda vinculada sola con otro número (identificación segura), con «Añadir obras nuevas» apagado:
        // lo que elegiste a mano antes ya no vale para esta otra vinculación.
        repository.works.attach(w, MalIds.of(9656))
        db.malLinkDao().upsert(MalLinkEntity(w, 9656, "Obra inventada 9656", 0, System.currentTimeMillis(), account = 1))
        s.autoSync = true
        repeat(2) { s.syncAll(); s.pushPending() }
        assertEquals("se añadió sin pedirlo: $patches", 0, sendsTo(9656))
        assertEquals(0, sendsTo(9655))
    }

    /** 3. Cambiar el número antes de sincronizar: nunca se envía el anterior. */
    @Test fun replacedNumberIsNeverSent() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val w = add("md-m61g", "Obra md-m61g")
        s.link(w, entry(9657))
        s.link(w, entry(9658))
        s.syncAll()
        assertEquals(0, sendsTo(9657))
        assertEquals(1, sendsTo(9658))
        s.autoSync = true
    }

    /** 4. Quitar la obra de los dos sitios (o borrar todos sus datos) con un envío pendiente ya autorizado: no se envía. */
    @Test fun removingAWorkWithAPendingSendCancelsIt() = runBlocking {
        val s = newSync(autoAdd = false)
        val removal = WorkRemoval(db, null, s)
        val a = add("md-m61h", "Obra md-m61h")
        val b = add("md-m61i", "Obra md-m61i")
        offline = true
        s.link(a, entry(9659))
        s.link(b, entry(9660))
        offline = false
        // a: de Shiori y de MyAnimeList; b: borrar todos sus datos y quitarla de MyAnimeList.
        assertTrue(removal.remove(a, shiori = true, fromMal = true).malDone)
        assertTrue(removal.remove(b, shiori = true, fromMal = true, erase = true).malDone)
        MalPushWorker.run(s, MalOptions(autoAdd = false), 0)
        s.syncAll()
        // Si vuelven a la Biblioteca, lo que estaba por enviar no revive.
        db.libraryDao().upsert(com.mangamanhwa.app.data.local.LibraryEntity(a, "Obra md-m61h", null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = "md-m61h"))
        s.syncAll()
        s.pushPending()
        assertEquals(0, sendsTo(9659))
        assertEquals(0, sendsTo(9660))
    }

    /** 5. Quitarla de tu lista sin conexión falla y lo dice, pero tu decisión se conserva: no se añade al volver la conexión. */
    @Test fun removingOfflineKeepsYourLastDecision() = runBlocking {
        val s = newSync(autoAdd = true)
        s.autoSync = false
        val w = add("md-m61j", "Obra md-m61j")
        s.link(w, entry(9661))
        offline = true
        val result = WorkRemoval(db, null, s).remove(w, shiori = false, fromMal = true)
        assertFalse("debe decir que no se pudo", result.malDone)
        assertTrue(result.malError != null)
        offline = false
        s.autoSync = true
        restart(autoAdd = true).afterAppStart()
        MalPushWorker.run(s, MalOptions(), 0)
        s.syncAll()
        assertEquals("se añadió pese a quitarla: $patches", 0, sendsTo(9661))
    }

    /** 7. Volver a vincularla a mano después de quitarla funciona (y, con «Sincronizar sola», sale al momento). */
    @Test fun linkingItAgainOnPurposeWorks() = runBlocking {
        val s = newSync(autoAdd = false)
        val w = add("md-m61k", "Obra md-m61k")
        s.link(w, entry(9662))
        assertEquals(1, sendsTo(9662))
        assertTrue(s.removeFromList(w).isSuccess)
        s.syncAll()
        assertEquals(1, sendsTo(9662))
        s.link(w, entry(9662))
        assertEquals(2, sendsTo(9662))
        assertTrue(remoteList.containsKey(9662))
    }

    /** §3.1 Restaurar una copia: no revive una vinculación rechazada ni anula una elegida después de la copia. */
    @Test fun restoringABackupKeepsYourLatestDecisions() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val backups = BackupManager(context, db, SettingsRepository(context), manager)
        val a = add("md-m61l", "Obra md-m61l")
        val b = add("md-m61m", "Obra md-m61m")
        s.link(a, entry(9663))
        val copy = backups.build(full = true)
        s.notMine(a)
        s.link(b, entry(9664))
        backups.restoreData(copy)
        s.syncAll()
        assertEquals("revivió la rechazada", 0, sendsTo(9663))
        assertEquals("la copia devolvió la vinculación rechazada", 0, db.malLinkDao().get(a)?.malId ?: 0)
        assertEquals("la elegida después de la copia se envía al sincronizar", 1, sendsTo(9664))
        s.autoSync = true
    }

    /** §7: si fallan todas las obras que tocaba enviar, no es una sincronización: ni mensaje de éxito ni «última sincronización». */
    @Test fun aSyncWhereEverythingFailsIsNotASuccess() = runBlocking {
        val s = newSync()
        s.autoSync = false
        val a = add("md-m61f1", "Obra f1").also { s.link(it, entry(9693)) }
        val b = add("md-m61f2", "Obra f2").also { s.link(it, entry(9694)) }
        failing += setOf(9693, 9694)
        val result = runCatching { s.syncAll() }
        assertTrue("se dio por buena", result.isFailure)
        assertTrue(s.state.value.message.orEmpty(), s.state.value.message.orEmpty().startsWith("No se pudo sincronizar: ninguna de las 2 obras"))
        assertEquals("cuenta como la última sincronización", 0L, s.state.value.lastSync)
        assertTrue(db.malLinkDao().get(a)!!.dirty && db.malLinkDao().get(b)!!.dirty)
        // Pediste sincronizar: ya están autorizadas, así que cuentan como pendientes (se reintentan) y no como «esperando».
        assertEquals(2, s.state.value.pending)
        assertEquals(0, s.state.value.waiting)
        failing.clear()
        s.pushPending()
        assertEquals("se reintentan al volver", 2, remoteList.keys.count { it in setOf(9693, 9694) })
    }

    /** §7: una sincronización parcial lo dice: cuántas fueron y cuáles quedan pendientes. */
    @Test fun aPartialSyncSaysSo() = runBlocking {
        val s = newSync()
        s.autoSync = false
        add("md-m61p1", "Obra p1").also { s.link(it, entry(9695)) }
        val b = add("md-m61p2", "Obra p2").also { s.link(it, entry(9696)) }
        failing += 9696
        assertEquals(1, s.syncAll())
        val message = s.state.value.message.orEmpty()
        assertTrue(message, message.startsWith("1 obra sincronizada.") && "1 obra no se pudo enviar y queda pendiente" in message)
        assertTrue(s.state.value.lastSync > 0)
        assertTrue(db.malLinkDao().get(b)!!.dirty)
        assertEquals(1, s.state.value.pending)
    }

    /** Revisión Ponytail: tras «Desconectar» y volver a conectar, la que esperaba se sigue contando y sigue sin enviarse. */
    @Test fun aWaitingLinkIsStillShownAfterDisconnectingAndReconnecting() = runBlocking {
        val s = newSync()
        s.autoSync = false
        add("md-m61d1", "Obra d1").also { s.link(it, entry(9697)) }
        s.refreshQueue()
        assertEquals(1, s.state.value.waiting)
        db.malLinkDao().forgetSyncState() // lo que hace «Desconectar» con lo pendiente
        s.syncAll(userAsked = false) // la sincronización de la reconexión
        assertEquals(0, sendsTo(9697))
        s.refreshQueue()
        assertEquals("ya no se veía en «Pendiente»", 1, s.state.value.waiting)
        assertEquals(0, s.state.value.pending)
        s.syncAll()
        assertEquals(1, sendsTo(9697))
    }

    /** Revisión: la elección a mano vale solo para su número; si la obra acaba con otro, no se añade sin pedirlo. */
    @Test fun aPendingAddOnlyCountsForTheNumberYouChose() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val w = add("md-m61n1", "Obra n1")
        s.link(w, entry(9670))
        // Otro número por un camino que no es una decisión tuya (p. ej. una corrección interna), sin borrar la elección.
        repository.works.attach(w, MalIds.of(9671))
        db.malLinkDao().upsert(db.malLinkDao().get(w)!!.copy(malId = 9671, malTitle = "Obra inventada 9671", dirty = true))
        s.autoSync = true
        repeat(2) { s.syncAll(); s.pushPending() }
        assertEquals("se añadió sin pedirlo: $patches", 0, sendsTo(9671))
        assertEquals(0, sendsTo(9670))
    }

    /** Revisión (§3): «Esta no es mi obra» mientras se envía esa obra: el envío no devuelve la vinculación rechazada. */
    @Test fun notMineWhileSendingIsNotUndone() = runBlocking {
        val s = newSync()
        s.autoSync = false
        val w = add("md-m61n2", "Obra n2")
        s.link(w, entry(9672))
        duringSend[9672] = { runBlocking { s.notMine(w) } }
        s.syncAll()
        assertEquals(1, sendsTo(9672)) // ya había salido cuando la rechazaste
        assertEquals("revivió la vinculación rechazada", 0, db.malLinkDao().get(w)?.malId ?: 0)
        s.autoSync = true
        repeat(2) { s.syncAll(); s.pushPending() }
        assertEquals("se volvió a enviar", 1, sendsTo(9672))
    }

    /** Revisión (§3): otra vinculación a mano mientras se envía la anterior: manda la nueva, que llega al sincronizar. */
    @Test fun linkingAgainWhileSendingKeepsTheNewChoice() = runBlocking {
        val s = newSync(autoAdd = false)
        val w = add("md-m61n3", "Obra n3")
        s.link(w, entry(9673)) // «Sincronizar sola» encendida: sale enseguida
        assertEquals(1, sendsTo(9673))
        db.malLinkDao().setDirty(w, true) // un cambio de la obra por enviar
        // Con «Sincronizar sola» encendida, vincular esperaría a que acabe este envío (mismo cerrojo); apagada, guarda ya la elección.
        duringSend[9673] = { s.autoSync = false; runBlocking { s.link(w, entry(9674)) } }
        s.pushPending()
        assertEquals("volvió al número anterior", 9674, db.malLinkDao().get(w)?.malId)
        s.syncAll()
        assertEquals("la nueva elección no llegó", 1, sendsTo(9674))
        s.autoSync = true
    }

    /** Revisión (§7): una obra que MyAnimeList ya no tiene no hace fallar cada sincronización. */
    @Test fun aWorkGoneFromMalDoesNotFailEverySync() = runBlocking {
        val s = newSync()
        s.autoSync = false
        add("md-m61n4", "Obra n4").also { s.link(it, entry(9675)) }
        gone += 9675
        val result = runCatching { s.syncAll() }
        assertTrue("falló por una obra que ya no existe: ${result.exceptionOrNull()}", result.isSuccess)
        assertTrue("no cuenta como sincronización", s.state.value.lastSync > 0)
    }

    /** Revisión (§1): lo autorizado que no salió dentro de «Sincronizar ahora» se programa para cuando vuelva la conexión. */
    @Test fun anAuthorizedSendThatFailsInsideASyncIsScheduled() = runBlocking {
        val s = newSync()
        s.autoSync = false
        add("md-m61f9", "Obra f9").also { s.link(it, entry(9699)) }
        failing += 9699
        queued = 0
        runCatching { s.syncAll() }
        assertTrue("no se programó el reintento", queued > 0)
        failing -= 9699
        s.pushPending()
        assertEquals(1, remoteList.count { it.key == 9699 })
        s.autoSync = true
    }

    /**
     * Auditoría de M6.1 (M7): sin ninguna conexión, «Sincronizar ahora» falla ya al leer tu lista. Lo que esperaba a que
     * sincronizaras queda autorizado igual: tras cerrar y abrir Shiori se envía al volver la conexión, una sola vez y
     * solo a esta cuenta. Lo vinculado después y lo que decides después mandan.
     */
    @Test fun anAuthorizedSyncWhoseFirstListReadFailsIsRetriedAfterRestart() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val a = add("md-m70a", "Obra m70a").also { s.link(it, entry(9676)) }
        val b = add("md-m70b", "Obra m70b").also { s.link(it, entry(9677)) }
        // Una obra seguida por otra cuenta, con cambios: nunca se toca.
        val other = add("md-m70o", "Obra m70o")
        db.malLinkDao().upsert(MalLinkEntity(other, 9678, "Obra inventada 9678", 0, System.currentTimeMillis(), account = 2, dirty = true))
        listOffline = true
        queued = 0
        assertTrue("se dio por buena", runCatching { s.syncAll() }.isFailure)
        assertEquals(0, patches.count { it.startsWith("PATCH") })
        assertTrue("no se programó el reintento", queued > 0)
        // Después de pulsar: vinculas otra (espera a la próxima vez) y dices «Esta no es mi obra» de b.
        val c = add("md-m70c", "Obra m70c").also { s.link(it, entry(9679)) }
        s.notMine(b)
        // Cerrar y abrir Shiori; vuelve la conexión.
        val again = restart(autoAdd = false)
        again.afterAppStart()
        listOffline = false
        assertEquals(ListenableWorker.Result.success(), MalPushWorker.run(again, MalOptions(autoAdd = false), 0))
        again.afterAppStart()
        again.pushPending()
        assertEquals("la autorizada no llegó o llegó dos veces", 1, sendsTo(9676))
        assertEquals("se envió la que rechazaste después", 0, sendsTo(9677))
        assertEquals("se envió la vinculada después de pulsar", 0, sendsTo(9679))
        assertEquals("se tocó la de otra cuenta", 0, sendsTo(9678))
        assertFalse(db.malLinkDao().get(a)!!.dirty)
        again.refreshQueue()
        assertEquals(1, again.state.value.waiting)
        assertEquals(c, db.malLinkDao().get(c)!!.mangaId)
        s.autoSync = true
    }

    /** M6.1 (sin prueba propia hasta M7): «Sincronizar ahora» pulsado durante otra sincronización se hace al acabar esa. */
    @Test fun syncNowPressedDuringAnotherSyncRunsAfterIt() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        add("md-m70d", "Obra m70d").also { s.link(it, entry(9665)) }
        val gate = java.util.concurrent.CountDownLatch(1)
        listGate = gate
        s.syncNow(userAsked = false) // la de conectar la cuenta: no autoriza lo que espera
        val start = System.currentTimeMillis()
        while (!s.state.value.running && System.currentTimeMillis() - start < 5_000) delay(10)
        assertTrue("no arrancó la primera", s.state.value.running)
        s.syncNow() // la pulsas tú mientras tanto
        listGate = null
        gate.countDown()
        while ((s.state.value.running || sendsTo(9665) == 0) && System.currentTimeMillis() - start < 10_000) delay(20)
        assertEquals("se perdió la pulsación", 1, sendsTo(9665))
        s.autoSync = true
    }

    /** Espera a que termine la sincronización en marcha (y la que esperaba detrás). */
    private suspend fun idleSync(s: MalSync, done: () -> Boolean = { true }) {
        val start = System.currentTimeMillis()
        delay(50)
        while ((s.state.value.running || !done()) && System.currentTimeMillis() - start < 10_000) delay(20)
    }

    /**
     * M7.1 §1.6: «Sincronizar ahora» autoriza lo que esperaba al pulsarlo. Una obra vinculada mientras se lee tu lista
     * (respuesta retenida) sigue esperando y sale en la siguiente sincronización que pidas.
     */
    @Test fun aWorkLinkedDuringYourSyncWaitsForTheNextOne() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        add("md-m71a", "Obra m71a").also { s.link(it, entry(9668)) }
        val gate = java.util.concurrent.CountDownLatch(1)
        listGate = gate
        s.syncNow() // pulsas «Sincronizar ahora»
        val start = System.currentTimeMillis()
        while (!s.state.value.running && System.currentTimeMillis() - start < 5_000) delay(10)
        assertTrue("no arrancó", s.state.value.running)
        val b = add("md-m71b", "Obra m71b").also { s.link(it, entry(9669)) } // vinculada mientras tanto
        listGate = null
        gate.countDown()
        idleSync(s) { sendsTo(9668) > 0 }
        assertEquals("A, que esperaba al pulsar, sale", 1, sendsTo(9668))
        assertEquals("B, vinculada después, no", 0, sendsTo(9669))
        assertTrue("B sigue pendiente", db.malLinkDao().get(b)!!.dirty)
        assertEquals(1, s.state.value.waiting)
        s.syncAll() // la siguiente que pides
        assertEquals(1, sendsTo(9669))
        assertEquals("A no se repite", 1, sendsTo(9668))
        s.autoSync = true
    }

    /** Lo mismo cuando tu sincronización espera detrás de otra (la de conectar la cuenta). */
    @Test fun aWorkLinkedWhileYourSyncWaitsBehindAnotherWaitsForTheNextOne() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        add("md-m71c", "Obra m71c").also { s.link(it, entry(9670)) }
        val gate = java.util.concurrent.CountDownLatch(1)
        listGate = gate
        s.syncNow(userAsked = false) // otra operación en marcha
        val start = System.currentTimeMillis()
        while (!s.state.value.running && System.currentTimeMillis() - start < 5_000) delay(10)
        s.syncNow() // la pulsas tú: espera detrás
        add("md-m71d", "Obra m71d").also { s.link(it, entry(9671)) } // vinculada después de pulsar
        listGate = null
        gate.countDown()
        idleSync(s) { sendsTo(9670) > 0 }
        assertEquals(1, sendsTo(9670))
        assertEquals("vinculada después de pulsar: no la autoriza esa pulsación", 0, sendsTo(9671))
        s.syncAll()
        assertEquals(1, sendsTo(9671))
        s.autoSync = true
    }

    /** Una decisión posterior a pulsar (otro número) no se envía con la autorización de antes. */
    @Test fun aChangeAfterPressingIsNotAuthorizedByThatPress() = runBlocking {
        val s = newSync(autoAdd = false)
        s.autoSync = false
        val w = add("md-m71e", "Obra m71e").also { s.link(it, entry(9672)) }
        val gate = java.util.concurrent.CountDownLatch(1)
        listGate = gate
        s.syncNow(userAsked = false)
        val start = System.currentTimeMillis()
        while (!s.state.value.running && System.currentTimeMillis() - start < 5_000) delay(10)
        s.syncNow()
        s.link(w, entry(9673)) // cambias de opinión mientras espera
        listGate = null
        gate.countDown()
        idleSync(s)
        delay(300)
        assertEquals("el número anterior no se envía", 0, sendsTo(9672))
        assertEquals("el nuevo espera a que lo pidas", 0, sendsTo(9673))
        s.syncAll()
        assertEquals(1, sendsTo(9673))
        assertEquals(0, sendsTo(9672))
        s.autoSync = true
    }
}
