package com.mangamanhwa.app

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import coil3.request.allowHardware
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SortOrder
import com.mangamanhwa.app.ui.tutorials.WelcomeGate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * M5 §5 — la app entera (MainActivity) con 2000 obras en la Biblioteca (12 de [DemoServer] y el resto de relleno
 * inventado): cambio rápido entre todas las pestañas, primera y segunda vez en Explorar y Descubrir, lo mismo sin
 * conexión, y la memoria tras una sesión larga de vueltas. Por cada fotograma se apunta el trabajo del hilo principal.
 * JVM + Robolectric: compara versiones (se corre igual sobre la v1.0.208), no dice cuánto tarda en un teléfono.
 * Solo bajo demanda: `--tests '*NavPerfM5Benchmark' -Dperf=<archivo.md>`.
 */
@RunWith(RobolectricTestRunner::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NavPerfM5Benchmark {
    @get:Rule val rule = createEmptyComposeRule()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val container get() = app.appContainer
    private val server = DemoServer()
    @Volatile private var offline = false

    /** Sin conexión: toda petición falla como cuando no hay red. */
    private val net = Interceptor { chain ->
        if (offline) throw java.net.UnknownHostException("sin conexión (simulada)")
        server.intercept(chain)
    }

    @Before fun setUp() {
        assumeTrue(System.getProperty("perf") != null)
        AppContainer.testInterceptor = net
        runCatching { androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().setExecutor { }.setTaskExecutor { }.build()) }
        WelcomeGate.testInstallTimes = 1L to 2L
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        val client = container.httpClient
        coil3.SingletonImageLoader.setUnsafe { ctx ->
            coil3.ImageLoader.Builder(ctx).components { add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { client })) }
                .allowHardware(false).diskCache(null).build()
        }
    }

    @After fun tearDown() {
        AppContainer.testInterceptor = null
        WelcomeGate.testInstallTimes = null
    }

    private fun seed() = runBlocking {
        val repo = container.repository
        container.settings.setWelcomeSeen()
        val all = repo.search("", emptyList(), ComicKind.ALL, SortOrder.POPULAR, 0).items
        all.take(6).forEachIndexed { i, m -> repo.setStatus(m, if (i % 2 == 0) ReadingStatus.READING else ReadingStatus.COMPLETED, notify = false) }
        val dao = container.database.libraryDao()
        val model = dao.getAll().first()
        (1..1_994).forEach { i ->
            dao.upsert(model.copy(mangaId = "w:relleno-$i", sourceId = "relleno-$i", title = "Obra de relleno $i", updatedAt = 1_000L + i, addedAt = 1_000L + i,
                genres = listOf("Fantasy", "Action", "Romance", "Drama", "Comedy")[i % 5]))
        }
    }

    private fun frame(): Double {
        val t = System.nanoTime()
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeByFrame()
        val work = (System.nanoTime() - t) / 1e6
        val rest = 16.7 - work
        if (rest > 0) Thread.sleep(rest.toLong())
        return work
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { Thread.sleep(50); shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() }
    }

    private fun tab(label: String): Boolean {
        val nodes = rule.onAllNodes(hasClickAction() and (hasContentDescription(label) or hasText(label)))
        if (nodes.fetchSemanticsNodes().isEmpty()) return false
        nodes.onFirst().performClick()
        return true
    }

    private class Stat(val case: String, val frames: List<Double>, val extra: String = "") {
        fun row(): String {
            if (frames.isEmpty()) return "| $case | — | — | — | — | — | $extra |"
            val sorted = frames.sorted()
            val p95 = sorted[((sorted.size - 1) * 0.95).toInt()]
            return "| $case | ${frames.size} | ${"%.1f".format(frames.average())} | ${"%.1f".format(p95)} | ${"%.1f".format(sorted.last())} | ${frames.count { it > 33.4 }} | $extra |"
        }
    }

    /** Toca [label] y mide [ms] de fotogramas; [done] = cuándo hay contenido (ms desde el toque) o null. */
    private fun measure(case: String, label: String, ms: Long, done: (() -> Boolean)? = null): Stat {
        rule.mainClock.autoAdvance = false
        val t0 = System.nanoTime()
        if (!tab(label)) { rule.mainClock.autoAdvance = true; return Stat(case, emptyList(), "no existe en esta versión") }
        val frames = ArrayList<Double>()
        var ready: Long? = null
        while ((System.nanoTime() - t0) / 1_000_000 < ms) {
            frames += frame()
            if (ready == null && done?.invoke() == true) ready = (System.nanoTime() - t0) / 1_000_000
        }
        rule.mainClock.autoAdvance = true
        return Stat(case, frames, done?.let { ready?.let { "contenido a $it ms" } ?: "sin contenido en $ms ms" }.orEmpty())
    }

    private fun has(text: String) = rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun usedMb(): Long {
        repeat(3) { System.gc(); Thread.sleep(100) }
        val r = Runtime.getRuntime()
        return (r.totalMemory() - r.freeMemory()) / (1024 * 1024)
    }

    @Test fun a0_warmUp() { seed(); ActivityScenario.launch(MainActivity::class.java).use { settle(2_000); measure("x", "Biblioteca", 500) } }

    @Test fun b_navigation() {
        seed()
        val stats = ArrayList<Stat>()
        val notes = ArrayList<String>()
        ActivityScenario.launch(MainActivity::class.java).use { s ->
            settle(2_500)
            val probe = server.works[0].title
            stats += measure("Explorar · 1.ª vez", "Explorar", 2_500) { has(probe) }
            stats += measure("Descubrir · 1.ª vez", "Descubrir", 2_500) { has("Basado en tus géneros") || has("Porque te gustó") }
            stats += measure("Biblioteca (2000 obras)", "Biblioteca", 1_200)
            stats += measure("Explorar · 2.ª vez", "Explorar", 1_200) { has(probe) }
            stats += measure("Descubrir · 2.ª vez", "Descubrir", 1_200) { has("Basado en tus géneros") || has("Porque te gustó") }
            // Cambio rápido: una pestaña cada 150 ms, tres vueltas.
            rule.mainClock.autoAdvance = false
            val fast = ArrayList<Double>()
            repeat(3) {
                listOf("Inicio", "Biblioteca", "Explorar", "Descubrir", "Calendario", "Ajustes").forEach { label ->
                    val t0 = System.nanoTime()
                    tab(label)
                    while ((System.nanoTime() - t0) / 1_000_000 < 150) fast += frame()
                }
            }
            rule.mainClock.autoAdvance = true
            stats += Stat("Cambio rápido de pestañas (150 ms cada una, 3 vueltas)", fast)
            settle(1_000)

            // Sesión larga: 15 vueltas más; memoria antes y después.
            val before = usedMb()
            repeat(15) { listOf("Inicio", "Biblioteca", "Explorar", "Descubrir", "Calendario", "Ajustes").forEach { tab(it); settle(120) } }
            val after = usedMb()
            notes += "Memoria (montón de la JVM tras recolectar): $before MB antes de 15 vueltas, $after MB después."

            // Sin conexión.
            offline = true

            stats += measure("Sin conexión · Inicio", "Inicio", 1_200)
            stats += measure("Sin conexión · Explorar (ya visto)", "Explorar", 1_200) { has(probe) }
            stats += measure("Sin conexión · Descubrir (ya visto)", "Descubrir", 1_200) { has("Basado en tus géneros") || has("Porque te gustó") }
            stats += measure("Sin conexión · Biblioteca", "Biblioteca", 1_200)
            offline = false
            s.onActivity { }
        }
        val out = File(System.getProperty("perf")!!)
        out.parentFile?.mkdirs()
        out.writeText(buildString {
            appendLine("# Navegación con 2000 obras (JVM + Robolectric, obras inventadas)")
            appendLine()
            appendLine("Trabajo del hilo principal por fotograma, en ms. No son tiempos de un teléfono: sirven para comparar versiones en la misma máquina.")
            appendLine()
            appendLine("| Caso | Fotogramas | Media | P95 | Peor | > 33 ms | Notas |")
            appendLine("|---|---|---|---|---|---|---|")
            stats.forEach { appendLine(it.row()) }
            appendLine()
            notes.forEach { appendLine("- $it") }
        })
    }
}
