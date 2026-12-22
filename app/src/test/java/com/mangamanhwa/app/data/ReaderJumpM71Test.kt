package com.mangamanhwa.app.data

import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.stats.ActivityKind
import com.mangamanhwa.app.ui.reader.ProgressWriter
import com.mangamanhwa.app.ui.reader.ReaderViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * M7.1 §1.4: el recorrido completo desde los gestos del lector (barra de páginas, pares de la doble página, pasar a la
 * tarjeta del final, «Siguiente», «Marcar como leído») hasta el registro estadístico. Un salto al final seguido de
 * marcarlo queda como marcado a mano (sin lectura de ese día); leer pasando páginas, a la velocidad que sea, cuenta.
 * Sin tiempos mínimos. Fuente simulada sin red: c1 con 21 páginas (impar), c2 con 20 (par), c3 con 21.
 */
@RunWith(RobolectricTestRunner::class)
class ReaderJumpM71Test {
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private lateinit var settings: SettingsRepository
    private val opened = mutableListOf<ReaderViewModel>()
    private val pagesOf = mapOf("c1" to 21, "c2" to 20, "c3" to 21)

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val path = url.encodedPath
        val body = when {
            path.startsWith("/at-home/server/") -> {
                val chapter = url.pathSegments.last()
                val files = (1..pagesOf.getValue(chapter)).joinToString(",") { "\"$it.jpg\"" }
                """{"baseUrl":"https://img.test","chapter":{"hash":"$chapter","data":[$files]}}"""
            }
            path.endsWith("/feed") -> {
                val items = pagesOf.entries.joinToString(",") { (id, n) ->
                    """{"id":"$id","attributes":{"chapter":"${id.drop(1)}","translatedLanguage":"es","pages":$n}}"""
                }
                """{"data":[$items],"total":${pagesOf.size}}"""
            }
            path.startsWith("/manga/") ->
                """{"data":{"id":"md1","attributes":{"title":{"es":"Obra de prueba"},"originalLanguage":"ja"}}}"""
            else -> "{}"
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val manager = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(client, json), db, ExtensionCatalog(manager))
        settings = SettingsRepository(context)
        runBlocking { settings.setCompletion(CompletionMode.AUTO) }
    }

    @After fun tearDown() {
        opened.forEach { vm -> runCatching { androidx.lifecycle.ViewModelStore().apply { put("r", vm) }.clear() } }
        val until = System.currentTimeMillis() + 15_000
        while (ProgressWriter.inFlight.get() > 0 && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        db.close()
    }

    private fun reader(chapter: String) =
        ReaderViewModel("md1", chapter, repository, settings, advanceIfRead = false, saved = SavedStateHandle()).also { opened += it }

    private fun waitFor(what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + 15_000
        while (!done()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.currentTimeMillis() < until) { "No llegó: $what" }
            Thread.sleep(10)
        }
    }

    private fun settle() {
        waitFor("guardados") { ProgressWriter.inFlight.get() == 0 }
        repeat(5) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) }
    }

    private fun ReaderViewModel.awaitChapter(id: String) =
        waitFor("capítulo $id") { state.value.chapter?.id == id && !state.value.loading }

    /** Pares de la doble página: la portada sola y luego de dos en dos (con [alone], páginas panorámicas solas). */
    private fun spreads(total: Int, alone: Set<Int> = emptySet()): List<IntRange> {
        val out = mutableListOf(0..0)
        var p = 1
        while (p < total) {
            if (p in alone || p + 1 >= total || p + 1 in alone) { out += p..p; p += 1 } else { out += p..p + 1; p += 2 }
        }
        return out
    }

    /** Lo que llama la pantalla de doble página al mostrar un par. */
    private fun ReaderViewModel.show(spread: IntRange) = onPageChanged(spread.last, lastVisible = spread.last, firstVisible = spread.first)

    private fun completed(id: String) = runBlocking { repository.progress(id) }?.completed == true
    /** Lectura real en el lector (cuenta como actividad de ese día). */
    private fun readInReader(id: String) = runBlocking { db.statsDao().getRead(id) } != null
    private fun markedByHand(id: String) = runBlocking { db.activityDao().countFor(id, ActivityKind.MANUAL.name) } > 0

    @Test fun doublePageJumpToTheEndThenMarkIsByHand() {
        val r = reader("c1")
        r.awaitChapter("c1")
        val s = spreads(21)
        assertEquals(19..20, s.last()) // las dos últimas páginas van juntas
        r.show(s.first())
        r.onSeek(20) // barra de páginas hasta la última
        r.show(s.last())
        r.onPastEnd() // pasar a la tarjeta del final
        settle()
        assertFalse("un salto no se da por leído solo", completed("c1"))
        r.markCurrentRead()
        settle()
        assertTrue(completed("c1"))
        assertFalse("un salto no es lectura de ese día", readInReader("c1"))
        assertTrue(markedByHand("c1"))
    }

    @Test fun doublePageJumpToTheEndThenNextLeavesItUnread() {
        val r = reader("c1")
        r.awaitChapter("c1")
        val s = spreads(21)
        r.show(s.first())
        r.onSeek(20)
        r.show(s.last())
        r.onPastEnd()
        r.openNext()
        r.awaitChapter("c2")
        settle()
        assertFalse(completed("c1"))
        assertFalse(readInReader("c1"))
        assertFalse(markedByHand("c1"))
    }

    @Test fun doublePageReadingSpreadBySpreadCountsWhateverTheSpeed() {
        for ((chapter, alone) in listOf("c1" to emptySet(), "c2" to setOf(7))) { // impar; par con una panorámica sola
            val r = reader(chapter)
            r.awaitChapter(chapter)
            spreads(pagesOf.getValue(chapter), alone).forEach { r.show(it) } // sin esperar nada entre pares
            r.onPastEnd()
            settle()
            assertTrue(chapter, completed(chapter))
            assertTrue(chapter, readInReader(chapter))
            assertFalse(chapter, markedByHand(chapter))
        }
    }

    @Test fun evenChapterWithTheLastPageAloneJumpIsStillAJump() {
        val r = reader("c2")
        r.awaitChapter("c2")
        val s = spreads(20)
        assertEquals(19..19, s.last()) // con 20 páginas la última va sola
        r.show(s.first())
        r.onSeek(19)
        r.show(s.last())
        r.onPastEnd()
        r.markCurrentRead()
        settle()
        assertFalse(readInReader("c2"))
        assertTrue(markedByHand("c2"))
    }

    @Test fun singlePageJumpNearTheEndThenOnePageIsStillAJump() {
        // Horizontal (izquierda a derecha o derecha a izquierda: el lector recibe lo mismo).
        val r = reader("c1")
        r.awaitChapter("c1")
        r.onPageChanged(0)
        r.onSeek(19)
        r.onPageChanged(19)
        r.onPageChanged(20)
        r.onPastEnd()
        r.markCurrentRead()
        settle()
        assertFalse(readInReader("c1"))
        assertTrue(markedByHand("c1"))
    }

    @Test fun afterAJumpReadingEnoughPagesCountsAgain() {
        // La regla de siempre: tras un salto, avanzar leyendo unas páginas (3 en un capítulo de 21) vuelve a contar.
        val r = reader("c1")
        r.awaitChapter("c1")
        r.onPageChanged(0)
        r.onSeek(10)
        r.onPageChanged(10)
        (11..20).forEach { r.onPageChanged(it) }
        settle()
        assertTrue(completed("c1"))
        assertTrue(readInReader("c1"))
    }

    @Test fun verticalBarJumpToTheBottomThenMarkIsByHand() {
        val r = reader("c1")
        r.awaitChapter("c1")
        r.onPageChanged(0, 0, lastVisible = 0, endVisible = false, userDriven = false)
        r.onSeek(20)
        r.onPageChanged(20, 0, lastVisible = 20, endVisible = true, userDriven = false)
        settle()
        assertFalse(completed("c1"))
        r.markCurrentRead()
        settle()
        assertFalse(readInReader("c1"))
        assertTrue(markedByHand("c1"))
    }

    @Test fun reopeningAChapterForgetsTheEarlierNaturalEnd() {
        runBlocking { settings.setCompletion(CompletionMode.MANUAL) }
        val r = reader("c1")
        r.awaitChapter("c1")
        (0..20).forEach { r.onPageChanged(it) } // leído hasta el final, pero en modo manual no se marca
        r.openNext()
        r.awaitChapter("c2")
        r.openChapter("c1")
        r.awaitChapter("c1")
        r.onPageChanged(0)
        r.onSeek(20)
        r.onPageChanged(20)
        r.markCurrentRead()
        settle()
        assertTrue(completed("c1"))
        assertFalse("la lectura de la apertura anterior no cuenta para esta", readInReader("c1"))
        assertTrue(markedByHand("c1"))
    }
}
