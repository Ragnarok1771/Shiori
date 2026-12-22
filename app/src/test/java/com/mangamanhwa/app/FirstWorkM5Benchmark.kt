package com.mangamanhwa.app

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SortOrder
import com.mangamanhwa.app.ui.detail.FichaOpening
import com.mangamanhwa.app.ui.tutorials.WelcomeGate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
 * M5 §2 — «la primera obra de Leyendo sube a saltos la primera vez». Con la app entera (MainActivity, su contenedor y sus
 * tareas de fondo) y obras INVENTADAS de [DemoServer] (nada sale a la red), se abre desde la Biblioteca la obra que va
 * primera o la segunda, recién arrancada la app o cuando ya terminaron las tareas del arranque, y se apunta en tiempo real
 * cada fotograma (trabajo del hilo principal) y qué tablas de la base de datos se escribieron durante la subida. JVM +
 * Robolectric, no un teléfono: sirve para comparar casos y encontrar el trabajo que coincide con la subida.
 * Solo bajo demanda: `--tests '*FirstWorkM5Benchmark' -Dperf=<archivo.md>`.
 */
@RunWith(RobolectricTestRunner::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FirstWorkM5Benchmark {
    @get:Rule val rule = createEmptyComposeRule()

    private val app: Context = ApplicationProvider.getApplicationContext()
    private val container get() = app.appContainer
    private val server = DemoServer()

    @Before fun setUp() {
        assumeTrue(System.getProperty("perf") != null)
        AppContainer.testInterceptor = server
        runCatching { androidx.work.WorkManager.initialize(app, androidx.work.Configuration.Builder().setExecutor { }.setTaskExecutor { }.build()) }
        WelcomeGate.testInstallTimes = 1L to 2L
        val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
        val caps = org.robolectric.shadows.ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(cm).setNetworkCapabilities(cm.activeNetwork, caps)
        val client = container.httpClient
        SingletonImageLoader.setUnsafe { ctx ->
            ImageLoader.Builder(ctx).components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
                .allowHardware(false).diskCache(null).build()
        }
    }

    @After fun tearDown() {
        AppContainer.testInterceptor = null
        WelcomeGate.testInstallTimes = null
    }

    /** Todas en «Leyendo», con capítulos leídos; la primera de la lista es la de actividad más reciente. */
    private fun seed(): List<String> = runBlocking {
        val repo = container.repository
        container.settings.setWelcomeSeen()
        val all = repo.search("", emptyList(), ComicKind.ALL, SortOrder.POPULAR, 0).items
        val byTitle = all.associateBy { it.title }
        server.works.map { w ->
            val manga = byTitle.getValue(w.title)
            repo.setStatus(manga, ReadingStatus.READING, notify = false)
            val chapters = repo.chapters(manga.id).sortedBy { it.numberValue }
            repo.setChaptersRead(chapters.take(chapters.size / 2), true, notify = false)
            Thread.sleep(3)
            w.title
        }
    }

    private class Run(val case: String, val title: String, val frames: List<Double>, val riseEnd: Long?, val writes: List<Pair<Long, String>>, val report: String)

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
        while (System.currentTimeMillis() < end) { Thread.sleep(100); rule.waitForIdle() }
    }

    /** Toca la tarjeta de [title] en la Biblioteca y deja la ficha [WINDOW_MS] abierta (tiempo real); luego vuelve. */
    private fun open(case: String, title: String, scenario: ActivityScenario<MainActivity>): Run {
        val writes = java.util.Collections.synchronizedList(ArrayList<Pair<Long, String>>())
        val tables = container.database.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'room_%' AND name NOT LIKE 'android_%'").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        var tapped = 0L
        val observer = object : androidx.room.InvalidationTracker.Observer(tables.toTypedArray()) {
            override fun onInvalidated(tables: Set<String>) {
                if (tapped > 0) writes += (System.nanoTime() - tapped) / 1_000_000 to tables.sorted().joinToString("+")
            }
        }
        container.database.invalidationTracker.addObserver(observer)
        rule.mainClock.autoAdvance = false
        tapped = System.nanoTime()
        rule.onAllNodes(hasText(title) and hasClickAction()).onLast().performClick()
        val frames = ArrayList<Double>()
        while ((System.nanoTime() - tapped) / 1_000_000 < WINDOW_MS) frames += frame()
        container.database.invalidationTracker.removeObserver(observer)
        val opening = FichaOpening.report().lines().firstOrNull { it.contains("fin de la subida") }.orEmpty()
        val riseEnd = Regex("fin de la subida (\\d+) ms").find(opening)?.groupValues?.get(1)?.toLong()
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        repeat(30) { frame() }
        rule.mainClock.autoAdvance = true
        settle(800)
        return Run(case, title, frames, riseEnd, writes.toList(), opening)
    }

    /** Los títulos de la Biblioteca en el orden en que se ven (de arriba abajo y de izquierda a derecha). */
    private fun order(titles: List<String>): List<String> = titles.mapNotNull { t ->
        rule.onAllNodes(hasText(t) and hasClickAction()).fetchSemanticsNodes().lastOrNull()?.let { n -> t to n.positionInRoot }
    }.sortedWith(compareBy({ it.second.y }, { it.second.x })).map { it.first }

    /** Un caso por prueba: cada una arranca la app de cero (proceso nuevo en Robolectric). */
    private fun case(name: String, waitMs: Long, position: Int, swap: Boolean = false, filler: Int = 0) {
        val titles = seed()
        if (filler > 0) runBlocking {
            // Biblioteca grande: obras de relleno inventadas, con actividad más antigua (no pasan delante).
            val dao = container.database.libraryDao()
            val model = dao.getAll().first()
            (1..filler).forEach { i -> dao.upsert(model.copy(mangaId = "w:relleno-$i", sourceId = "relleno-$i", title = "Obra de relleno $i", updatedAt = 1_000L + i, addedAt = 1_000L + i)) }
        }
        if (swap) runBlocking {
            // 3. Se intercambian las dos primeras: la segunda pasa a tener la actividad más reciente.
            val dao = container.database.libraryDao()
            val second = container.repository.observeLibrary().first().sortedByDescending { it.updatedAt }.getOrNull(1)
            second?.let { dao.upsert(it.copy(updatedAt = System.currentTimeMillis() + 60_000)) }
        }
        val s = ActivityScenario.launch(MainActivity::class.java)
        settle(1_500)
        rule.onAllNodesWithText("Biblioteca").onLast().performClick()
        settle(1_500 + waitMs)
        val shown = order(titles)
        val results = listOf(open(name, shown[position], s), open("$name · otra vez", shown[position], s))
        s.close()
        write(results)
    }

    @Test fun a0_warmUp() = case("calentamiento (no cuenta)", 0, 0)
    @Test fun a_startFirst() = case("arranque · 1.ª", 0, 0)
    @Test fun f_bigFirst() = case("2000 obras · arranque · 1.ª", 0, 0, filler = 2_000)
    @Test fun g_bigSecond() = case("2000 obras · arranque · 2.ª", 0, 1, filler = 2_000)
    @Test fun h_bigAfterStartup() = case("2000 obras · tras el arranque (8 s) · 1.ª", 8_000, 0, filler = 2_000)
    @Test fun b_startSecond() = case("arranque · 2.ª", 0, 1)
    @Test fun c_swappedFirst() = case("intercambiadas · 1.ª (antes 2.ª)", 0, 0, swap = true)
    @Test fun d_afterStartupFirst() = case("tras el arranque (8 s) · 1.ª", 8_000, 0)
    @Test fun e_afterStartupSecond() = case("tras el arranque (8 s) · 2.ª", 8_000, 1)

    private fun write(results: List<Run>) {
        fun d(v: Double) = "%.0f".format(java.util.Locale.ROOT, v)
        val file = File(System.getProperty("perf")!!).apply { parentFile?.mkdirs() }
        val out = StringBuilder()
        if (!file.exists() || file.length() == 0L) {
            out.appendLine("# Primera obra de «Leyendo» (simulado, M5 §2)\n")
            out.appendLine("| Caso | Obra | Fin de la subida (ms) | Fotogramas en la subida | Peor en la subida (ms) | P95 en la subida (ms) | > 33 ms | > 50 ms | Escrituras durante la subida |")
            out.appendLine("|---|---|---:|---:|---:|---:|---:|---:|---|")
        }
        results.forEach { r ->
            val end = r.riseEnd ?: 200L
            val riseFrames = r.frames.take(((end / 16.7).toInt() + 1).coerceAtMost(r.frames.size))
            val sorted = riseFrames.sorted()
            val p95 = sorted.getOrElse(((sorted.size - 1) * 0.95).toInt()) { 0.0 }
            val during = r.writes.filter { it.first <= end }.joinToString(", ") { "${it.second} a ${it.first} ms" }.ifEmpty { "ninguna" }
            out.appendLine("| ${r.case} | ${r.title} | ${r.riseEnd ?: "—"} | ${riseFrames.size} | ${d(sorted.lastOrNull() ?: 0.0)} | ${d(p95)} | ${riseFrames.count { it > 33.4 }} | ${riseFrames.count { it > 50 }} | $during |")
            println("${r.case}: ${r.report}")
            println("  escrituras (ventana): " + r.writes.joinToString(", ") { "${it.second} a ${it.first} ms" })
            println("  fotogramas: " + r.frames.take(20).joinToString(" ") { d(it) })
        }
        file.appendText(out.toString())
    }

    companion object {
        const val WINDOW_MS = 1_500L
    }
}
