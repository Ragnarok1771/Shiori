package com.mangamanhwa.app.data

import android.content.Context
import android.net.Uri
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * M6 §3: la sesión de MyAnimeList caducada, renovada, revocada o cambiada de cuenta. Todo con MyAnimeList simulado
 * (renovación y API), llaves inventadas y cifrado simulado; nada toca una cuenta real.
 *
 * Se distingue lo temporal (sin conexión, error del servidor, «espera»), que conserva la sesión, de lo que de verdad
 * retira el permiso (la renovación rechazada), que pide volver a conectar. La Biblioteca, el progreso, las
 * vinculaciones y lo pendiente de enviar nunca se borran, ni pasan de una cuenta a otra.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalSessionM6Test : MalTestBase() {
    private val prefs get() = context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE)
    private val tokenCalls = AtomicInteger()
    private val usedTokens = Collections.synchronizedList(mutableListOf<String>())

    /** Una sesión guardada con la llave [access] que caduca dentro de [expiresInMs] (negativo = ya caducó). */
    private fun session(access: String, expiresInMs: Long, userId: Int = 1): Pair<MalClient, MalSync> {
        prefs.edit().clear()
            .putString("access", access).putString("refresh", "renovar-$access").putString("user", "lector$userId")
            .putInt("user_id", userId).putLong("expires", System.currentTimeMillis() + expiresInMs).commit()
        (9701..9711).forEach { byId[it] = node(it, "Obra $it") }
        val client = MalClient(context, http, FakeTokenCipher())
        return client to MalSync(context, client, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
    }

    private fun tokenBody(access: String) =
        """{"token_type":"Bearer","access_token":"$access","refresh_token":"renovar-$access","expires_in":3600}"""

    /** La renovación da [access] (y la cuenta), contando cuántas veces se pide. */
    private fun renewsTo(access: String, code: Int = 200) {
        onToken = { r -> tokenCalls.incrementAndGet(); if (code == 200) respond(r, 200, tokenBody(access)) else respond(r, code, """{"error":"invalid_grant"}""") }
    }

    /** La API acepta solo las llaves de [valid]; a las demás responde 401. Apunta qué llave se usó. */
    private fun apiAccepts(vararg valid: String, userId: (String) -> Int = { 1 }) {
        onApi = { r ->
            val token = r.header("Authorization").orEmpty().removePrefix("Bearer ")
            usedTokens += token
            when {
                token !in valid -> respond(r, 401, """{"error":"invalid_token"}""")
                r.url.encodedPath.endsWith("/users/@me") -> respond(r, 200, """{"id":${userId(token)},"name":"lector${userId(token)}"}""")
                else -> null
            }
        }
    }

    private suspend fun linkedWork(s: MalSync, ref: String, malId: Int): String {
        val w = add(ref, "Obra $ref")
        s.link(w, MalEntry(malId, "Obra $ref", emptyList(), null, 0))
        return w
    }

    // 1 y 2. Llave caducada: se renueva sola antes de la petición y la petición sale con la nueva.
    @Test fun expiredAccessTokenIsRenewedOnce() = runBlocking {
        val (client, _) = session("vieja", expiresInMs = -1_000)
        renewsTo("nueva")
        apiAccepts("nueva")
        assertNotNull(client.byId(9701))
        assertEquals(1, tokenCalls.get())
        assertEquals(listOf("nueva"), usedTokens.toList())
        assertTrue(client.connected)
        // La segunda petición ya no renueva.
        client.byId(9701)
        assertEquals(1, tokenCalls.get())
    }

    // 3. Renovación rechazada (llave de renovación caducada o revocada): pide volver a conectar, sin bucles, y no
    // borra nada local: Biblioteca, vinculación y lo pendiente siguen.
    @Test fun rejectedRenewalAsksToReconnectAndKeepsEverythingLocal() = runBlocking {
        val (client, s) = session("valida", expiresInMs = 3_600_000)
        apiAccepts("valida")
        val w = linkedWork(s, "md-m6s3", 9703)
        db.malLinkDao().setDirty(w, true)
        s.autoSync = false
        // La llave caduca y la renovación se rechaza.
        prefs.edit().putLong("expires", System.currentTimeMillis() - 1_000).commit()
        renewsTo("x", code = 400)
        val error = runCatching { client.byId(9703) }.exceptionOrNull()
        assertTrue("${error?.message}", error?.message.orEmpty().contains("Vuelve a conectar"))
        assertEquals("una sola renovación, sin bucles", 1, tokenCalls.get())
        assertFalse(client.connected)
        assertNotNull(db.libraryDao().get(w))
        assertEquals(9703, malOf(w))
        assertTrue("lo pendiente sigue pendiente", db.malLinkDao().get(w)!!.dirty)
        // Revisión del cierre de M6: cerrar la sesión ya no reinicia «Sincronizar sola» (antes volvía a activarse).
        assertFalse(MalSync(context, client, db, repository, CoroutineScope(Dispatchers.Unconfined)).autoSync)
    }

    // 4. La cuenta retiró el permiso a Shiori: la API responde 401 y la renovación también se rechaza. Una sincronización
    // a mitad no se da por buena y lo que no se envió queda pendiente.
    @Test fun revokedAuthorizationDuringSyncIsNotShownAsSuccess() = runBlocking {
        val (client, s) = session("valida", expiresInMs = 3_600_000)
        apiAccepts("valida")
        val a = linkedWork(s, "md-m6s4a", 9704)
        val b = linkedWork(s, "md-m6s4b", 9705)
        repository.setStatus(listOf(a, b), ReadingStatus.COMPLETED)
        db.malLinkDao().setDirty(a, true)
        db.malLinkDao().setDirty(b, true)
        // Leer la lista funciona; a mitad, al enviar, el permiso ya está retirado y la renovación se rechaza.
        onApi = { r -> if (r.method == "GET") null else { usedTokens += "x"; respond(r, 401, "{}") } }
        renewsTo("x", code = 401)
        val result = runCatching { s.syncAll() }
        assertTrue(result.isFailure)
        val message = s.state.value.message.orEmpty()
        assertTrue(message, message.startsWith("No se pudo sincronizar"))
        assertFalse(client.connected)
        assertEquals(1, tokenCalls.get())
        assertEquals(9704, malOf(a))
        assertEquals(9705, malOf(b))
        assertTrue("lo no enviado queda pendiente", db.malLinkDao().get(a)!!.dirty && db.malLinkDao().get(b)!!.dirty)
    }

    // Error del servidor al enviar algunas obras: la sincronización lo dice y no presume de «al día».
    @Test fun partialFailuresAreReportedAndStayPending() = runBlocking {
        val (_, s) = session("valida", expiresInMs = 3_600_000)
        apiAccepts("valida")
        val a = linkedWork(s, "md-m6s6a", 9706)
        repository.setStatus(listOf(a), ReadingStatus.COMPLETED)
        db.malLinkDao().setDirty(a, true)
        onApi = { r -> if (r.method == "GET") null else respond(r, 503, "{}") }
        // M6.1 §7: era la única obra que tocaba, así que es un fallo total y syncAll lo lanza (las comprobaciones no cambian).
        assertTrue(runCatching { s.syncAll() }.isFailure)
        val message = s.state.value.message.orEmpty()
        assertTrue(message, "no se pudo enviar" in message && "pendiente" in message)
        assertFalse(message, "al día" in message)
        assertTrue(db.malLinkDao().get(a)!!.dirty)
    }

    // 5. Sin conexión durante la renovación: es temporal; la sesión se conserva y se puede volver a intentar.
    @Test fun networkLossDuringRenewalKeepsTheSession() = runBlocking {
        val (client, _) = session("vieja", expiresInMs = -1_000)
        onToken = { tokenCalls.incrementAndGet(); throw java.net.UnknownHostException("sin red") }
        apiAccepts("nueva")
        assertTrue(runCatching { client.byId(9706) }.isFailure)
        assertTrue("la sesión sigue", client.connected)
        // Vuelve la conexión: se renueva y funciona.
        renewsTo("nueva")
        assertNotNull(client.byId(9706))
        assertTrue(client.connected)
    }

    // 6. Error temporal del servidor (al renovar, al consultar y al pedir esperar): no cierra la sesión.
    @Test fun temporaryServerErrorsKeepTheSession() = runBlocking {
        val (client, _) = session("vieja", expiresInMs = -1_000)
        apiAccepts("nueva")
        renewsTo("x", code = 503)
        assertTrue(runCatching { client.byId(9707) }.isFailure)
        assertTrue(client.connected)
        renewsTo("x", code = 429)
        val wait = runCatching { client.byId(9707) }.exceptionOrNull()
        assertTrue("un «espera» no cierra la sesión", client.connected)
        assertFalse("${wait?.message}", wait?.message.orEmpty().contains("Vuelve a conectar"))
        renewsTo("nueva")
        onApi = { r -> respond(r, 500, "{}") }
        val server = runCatching { client.byId(9707) }.exceptionOrNull()
        assertTrue("${server?.message}", server?.message.orEmpty().contains("no responde"))
        assertTrue(client.connected)
    }

    // 7. Varias peticiones a la vez con la llave caducada, o con la llave rechazada (401): una sola renovación.
    @Test fun simultaneousRequestsRenewOnlyOnce() = runBlocking {
        val (client, _) = session("vieja", expiresInMs = -1_000)
        renewsTo("nueva")
        apiAccepts("nueva")
        (1..6).map { async(Dispatchers.IO) { client.byId(9708) } }.awaitAll()
        assertEquals(1, tokenCalls.get())
        // Llave que aún no caducaba pero la API rechaza: los 401 simultáneos comparten una renovación.
        val (client2, _) = session("rechazada", expiresInMs = 3_600_000)
        tokenCalls.set(0)
        renewsTo("otra")
        apiAccepts("otra")
        (1..6).map { async(Dispatchers.IO) { client2.byId(9708) } }.awaitAll()
        assertEquals("una sola renovación para varios 401", 1, tokenCalls.get())
    }

    // 8, 9 y 10. Sesión inválida → volver a conectar; desconectar a mano; conectar otra cuenta: lo pendiente de la
    // primera no se envía a la segunda ni se le asigna.
    @Test fun reconnectingWithAnotherAccountNeverSendsTheFirstAccountsChanges() = runBlocking {
        val (client, s) = session("cuenta1", expiresInMs = 3_600_000, userId = 1)
        apiAccepts("cuenta1", "cuenta2") { if (it == "cuenta2") 2 else 1 }
        val w = linkedWork(s, "md-m6s8", 9710)
        patches.clear()
        db.malLinkDao().setDirty(w, true)
        // 8. La sesión deja de valer y la renovación se rechaza: hay que volver a conectar.
        apiAccepts()
        renewsTo("x", code = 400)
        assertTrue(runCatching { client.byId(9710) }.isFailure)
        assertFalse(client.connected)
        // 9. Desconectar a mano tampoco borra nada local.
        client.logout()
        assertNull(prefs.getString("access_sealed", null))
        assertEquals(9710, malOf(w))
        assertTrue(db.malLinkDao().get(w)!!.dirty)
        // 10. Se conecta otra cuenta (la vuelta de MyAnimeList con su permiso).
        apiAccepts("cuenta1", "cuenta2") { if (it == "cuenta2") 2 else 1 }
        renewsTo("cuenta2")
        val state = Uri.parse(client.authorizeUrl()).getQueryParameter("state")
        client.handleCallback(Uri.parse("${MalClient.REDIRECT_URI}?code=permiso&state=$state"))
        assertTrue(client.connected)
        assertEquals(2, client.knownAccountId)
        patches.clear()
        s.pushPending()
        s.syncAll()
        assertTrue("nada de la cuenta 1 va a la cuenta 2: $patches", patches.none { "/9710/" in it })
        assertEquals("la vinculación sigue siendo de la cuenta 1", 1, db.malLinkDao().get(w)!!.account)
        assertTrue("y sigue pendiente para cuando vuelva la cuenta 1", db.malLinkDao().get(w)!!.dirty)
    }

    // Ninguna llave aparece en los mensajes, los errores ni el diagnóstico de vínculos.
    @Test fun credentialsNeverAppearInMessagesOrDiagnostics() = runBlocking {
        val (client, s) = session("llave-secreta-1", expiresInMs = -1_000)
        renewsTo("x", code = 400)
        apiAccepts()
        val error = runCatching { client.byId(9711) }.exceptionOrNull()?.message.orEmpty()
        runCatching { s.syncAll() }
        val (client2, s2) = session("llave-secreta-2", expiresInMs = 3_600_000)
        apiAccepts("llave-secreta-2")
        val report = s2.review().toString() + client2.storageReport() + s2.state.value.toString()
        val all = error + s.state.value.toString() + report
        listOf("llave-secreta", "renovar-").forEach { secret -> assertFalse("«$secret» en: $all", secret in all) }
    }
}
