package com.mangamanhwa.app.data

import android.content.Context
import android.net.Uri
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalPushWorker
import com.mangamanhwa.app.data.mal.MalSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * M6.1 §4: una operación empezada para la cuenta A nunca termina con las llaves de la cuenta B, una respuesta antigua no
 * cierra la sesión nueva y lo pendiente de A sigue siendo de A. Cuentas, llaves y obras inventadas; MyAnimeList simulado
 * (renovación, conexión y API). Se mira qué peticiones recibe el servidor simulado y con qué llave (= qué cuenta).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalAccountsM61Test : MalTestBase() {
    private val prefs get() = context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE)

    /** Llave → cuenta. Las que no están aquí, la API las rechaza (401). */
    private val accountOf = Collections.synchronizedMap(mutableMapOf("llaveA" to 1, "llaveA2" to 1, "llaveB" to 2))

    /** Lo que recibió el servidor: «MÉTODO ruta llave». */
    private val served = Collections.synchronizedList(mutableListOf<String>())

    /** Se llama al recibir cada petición de la API (antes de responder); si devuelve algo, es la respuesta. */
    private var during: ((Request, String) -> Response?)? = null

    /** La llave que da MyAnimeList al conectar (código de permiso) y lo que responde al renovar. */
    private var nextLogin = "llaveB"
    private var onRenew: (Request) -> Response = { r -> respond(r, 200, tokenBody("llaveA2")) }

    private fun tokenBody(access: String) =
        """{"token_type":"Bearer","access_token":"$access","refresh_token":"renovar-$access","expires_in":3600}"""

    private fun setUpServer() {
        (9670..9689).forEach { byId[it] = node(it, "Obra inventada $it") }
        onToken = { r ->
            val grant = (r.body as FormBody).let { f -> (0 until f.size).first { f.name(it) == "grant_type" }.let(f::value) }
            if (grant == "authorization_code") respond(r, 200, tokenBody(nextLogin)) else onRenew(r)
        }
        onApi = { r ->
            val token = r.header("Authorization").orEmpty().removePrefix("Bearer ")
            served += "${r.method} ${r.url.encodedPath} $token"
            during?.invoke(r, token) ?: when {
                accountOf[token] == null -> respond(r, 401, """{"error":"invalid_token"}""")
                r.url.encodedPath.endsWith("/users/@me") -> respond(r, 200, """{"id":${accountOf[token]},"name":"lector${accountOf[token]}"}""")
                r.url.encodedPath.endsWith("/users/@me/mangalist") -> respond(r, 200, """{"data":[]}""")
                else -> null
            }
        }
    }

    /** La cuenta A conectada con «llaveA» (caduca dentro de [expiresInMs]). */
    private fun accountA(expiresInMs: Long = 3_600_000, autoSync: Boolean = true): Pair<MalClient, MalSync> {
        setUpServer()
        prefs.edit().clear().putString("access", "llaveA").putString("refresh", "renovar-llaveA").putString("user", "lector1")
            .putInt("user_id", 1).putLong("expires", System.currentTimeMillis() + expiresInMs).putBoolean("auto_sync", autoSync).commit()
        val client = MalClient(context, http, FakeTokenCipher())
        return client to MalSync(context, client, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
    }

    /** Conectar una cuenta (la vuelta de MyAnimeList con su permiso), como hace la app. */
    private fun connect(client: MalClient, access: String) = runBlocking {
        nextLogin = access
        val state = Uri.parse(client.authorizeUrl()).getQueryParameter("state")
        client.handleCallback(Uri.parse("${MalClient.REDIRECT_URI}?code=permiso&state=$state"))
    }

    /**
     * Desconectar la cuenta A y conectar la B (lo que hace el usuario para cambiar de cuenta). Desconectar a mano olvida
     * qué estaba por enviar (al volver se compara todo de nuevo); con [expired] la sesión de A caduca sola (se conserva).
     */
    private fun switchToB(client: MalClient, sync: MalSync, expired: Boolean = false) {
        if (expired) client.logout() else sync.disconnect()
        connect(client, "llaveB")
    }

    private fun writes(token: String, malId: Int) = served.count { it.startsWith("PATCH") && "/$malId/" in it && it.endsWith(" $token") }

    private suspend fun pendingWork(sync: MalSync, ref: String, malId: Int): String {
        val w = add(ref, "Obra $ref")
        sync.autoSync = false
        sync.link(w, MalEntry(malId, "Obra inventada $malId", emptyList(), null, 0))
        sync.syncAll()
        // Ya en la lista de A; un cambio nuevo queda por enviar.
        db.libraryDao().setStatus(listOf(w), ReadingStatus.COMPLETED.name, System.currentTimeMillis())
        db.malLinkDao().setDirty(w, true)
        served.clear()
        return w
    }

    private fun assertStillB(client: MalClient) {
        assertTrue("la cuenta B se desconectó", client.connected)
        assertEquals(2, client.knownAccountId)
    }

    // 1. Cambio de cuenta durante un envío individual: la petición ya enviada es de A (y A la recibe); nada va a B.
    @Test fun accountChangeDuringASingleSend() = runBlocking {
        val (client, sync) = accountA()
        val w = pendingWork(sync, "md-a1", 9670)
        during = { r, token -> if (r.method == "PATCH" && token == "llaveA") { during = null; switchToB(client, sync) }; null }
        runCatching { sync.pushNow(w) }
        assertEquals(1, writes("llaveA", 9670))
        assertEquals("se envió con la cuenta B: $served", 0, writes("llaveB", 9670))
        assertStillB(client)
        assertEquals(1, db.malLinkDao().get(w)!!.account)
    }

    // 2. Cambio de cuenta después de preparar el envío (lista leída, cuenta decidida) y antes de enviarlo: no sale.
    @Test fun accountChangeAfterPreparingAndBeforeSending() = runBlocking {
        val (client, sync) = accountA()
        val w = pendingWork(sync, "md-a2", 9671)
        during = { r, _ -> if (r.url.encodedPath.endsWith("/mangalist")) { during = null; switchToB(client, sync, expired = true) }; null }
        assertTrue(runCatching { sync.syncAll() }.isFailure)
        assertEquals("se envió con la cuenta B: $served", 0, writes("llaveB", 9671))
        assertTrue("sigue pendiente para A", db.malLinkDao().get(w)!!.dirty)
        assertEquals(1, db.malLinkDao().get(w)!!.account)
        assertStillB(client)
    }

    // 3. Cambio de cuenta durante una renovación de A: las llaves renovadas de A no pisan las de B.
    @Test fun accountChangeDuringARenewal() = runBlocking {
        val (client, sync) = accountA(expiresInMs = -1_000)
        val w = pendingWork(sync, "md-a3", 9672)
        prefs.edit().putLong("expires", System.currentTimeMillis() - 1_000).commit()
        onRenew = { r -> switchToB(client, sync); respond(r, 200, tokenBody("llaveA2")) }
        runCatching { sync.pushNow(w) }
        assertEquals(0, writes("llaveB", 9672))
        assertEquals(0, writes("llaveA2", 9672))
        assertStillB(client)
        // La sesión de B sigue con su llave: lo siguiente que pide B sale con «llaveB», no con la renovada de A.
        served.clear()
        client.byId(9690.also { byId[it] = node(it, "Obra inventada $it") })
        assertTrue("B usa una llave de A: $served", served.all { it.endsWith(" llaveB") })
    }

    // 4. Cambio de cuenta después de recibir un 401: el reintento no se hace con las llaves de B.
    @Test fun accountChangeAfterA401() = runBlocking {
        val (client, sync) = accountA()
        val w = pendingWork(sync, "md-a4", 9673)
        during = { r, token ->
            if (r.method == "PATCH" && token == "llaveA") { during = null; switchToB(client, sync, expired = true); respond(r, 401, """{"error":"invalid_token"}""") } else null
        }
        runCatching { sync.pushNow(w) }
        assertEquals("se reintentó con la cuenta B: $served", 0, writes("llaveB", 9673))
        assertStillB(client)
        assertTrue("sigue pendiente para A", db.malLinkDao().get(w)!!.dirty)
    }

    // 5. Desconectar a mano durante una sincronización: se detiene, no se da por buena y lo que faltaba queda pendiente.
    @Test fun voluntaryDisconnectDuringASync() = runBlocking {
        val (client, sync) = accountA()
        val a = pendingWork(sync, "md-a5a", 9674)
        val b = pendingWork(sync, "md-a5b", 9675)
        db.malLinkDao().setDirty(a, true)
        val before = prefs.getLong("last_sync", 0)
        during = { r, _ -> if (r.method == "PATCH") { during = null; sync.disconnect() }; null }
        assertTrue(runCatching { sync.syncAll() }.isFailure)
        assertFalse(client.connected)
        assertEquals("siguió enviando tras desconectar: $served", 1, served.count { it.startsWith("PATCH") })
        assertTrue(db.libraryDao().get(a) != null && db.libraryDao().get(b) != null)
        assertTrue(prefs.getLong("last_sync", 0) <= before)
        assertFalse(sync.state.value.message.orEmpty().contains("sincronizada"))
    }

    // 6. Reconectar la misma cuenta: lo pendiente de A se envía a A (con su llave nueva), una vez.
    @Test fun reconnectingTheSameAccountSendsItsPendingChanges() = runBlocking {
        val (client, sync) = accountA()
        val w = pendingWork(sync, "md-a6", 9676)
        sync.disconnect()
        connect(client, "llaveA2")
        assertEquals(1, client.knownAccountId)
        // Al conectar se sincroniza (lo que hace la app): se compara todo de nuevo y lo cambiado en Shiori llega a A.
        sync.syncAll(userAsked = false)
        sync.pushPending()
        assertEquals(1, writes("llaveA2", 9676))
        assertEquals(0, writes("llaveA", 9676))
        assertFalse(db.malLinkDao().get(w)!!.dirty)
    }

    // 7 y 8. Reconectar otra cuenta y procesar lo pendiente (también el trabajo de WorkManager): nada de A va a B.
    @Test fun anotherAccountNeverReceivesThePreviousAccountsPendingChanges() = runBlocking {
        val (client, sync) = accountA()
        val w = pendingWork(sync, "md-a7", 9677)
        switchToB(client, sync)
        sync.pushPending()
        MalPushWorker.run(sync, MalOptions(), 0)
        sync.syncAll()
        assertEquals("lo de A fue a B: $served", 0, writes("llaveB", 9677))
        assertEquals("la vinculación sigue siendo de A", 1, db.malLinkDao().get(w)!!.account)
    }

    // 9. Respuestas antiguas que llegan con la cuenta nueva ya conectada: ni se reintentan con B ni la desconectan.
    @Test fun lateResponsesOfTheOldSessionDoNotTouchTheNewOne() = runBlocking {
        val (client, sync) = accountA()
        // Una consulta empezada con A recibe su 401 cuando ya está conectada B.
        during = { r, token -> if (token == "llaveA") { during = null; switchToB(client, sync); respond(r, 401, "{}") } else null }
        assertTrue(runCatching { client.byId(9678) }.isFailure)
        assertTrue("se reintentó con B: $served", served.none { "/9678" in it && it.endsWith(" llaveB") })
        assertStillB(client)
        // La renovación de A rechazada (400) llega cuando ya está conectada B.
        val (client2, sync2) = accountA(expiresInMs = -1_000)
        onRenew = { r -> switchToB(client2, sync2); respond(r, 400, """{"error":"invalid_grant"}""") }
        assertTrue(runCatching { client2.byId(9679) }.isFailure)
        assertStillB(client2)
    }

    // 10. Cambiar la vinculación mientras se sincroniza: nunca se envía el número anterior.
    @Test fun changingTheLinkWhileSyncingNeverSendsTheOldNumber() = runBlocking {
        val (_, sync) = accountA(autoSync = false)
        val w = add("md-a10", "Obra md-a10")
        sync.link(w, MalEntry(9680, "Obra inventada 9680", emptyList(), null, 0))
        during = { r, _ ->
            if (r.url.encodedPath.endsWith("/mangalist")) { during = null; runBlocking { sync.link(w, MalEntry(9681, "Obra inventada 9681", emptyList(), null, 0)) } }
            null
        }
        sync.syncAll()
        assertTrue("se envió el número anterior: $served", served.none { "/9680/" in it && it.startsWith("PATCH") })
        // M7.1 §4: lo vinculado después de pedir la sincronización espera a la siguiente (no se envía en esta).
        assertEquals(0, writes("llaveA", 9681))
        sync.syncAll()
        assertTrue(served.none { "/9680/" in it && it.startsWith("PATCH") })
        assertEquals(1, writes("llaveA", 9681))
    }
}
