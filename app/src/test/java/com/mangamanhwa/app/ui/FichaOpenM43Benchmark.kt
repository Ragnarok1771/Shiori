package com.mangamanhwa.app.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.download.DownloadManager
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.ui.detail.DetailScreen
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.theme.MangaTheme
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
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.ceil

/**
 * M4.3 §16 — Apertura de la ficha ENTERA (pantalla de Compose, no solo los datos) con 10 a 1000 capítulos, primera
 * apertura (nada en memoria) y siguiente (lo de la sesión). MangaDex SIMULADO: ninguna petición real. Solo bajo demanda:
 * `./gradlew :app:testDebugUnitTest --tests '*FichaOpenM43Benchmark' -Dperf=<archivo.md>`.
 *
 * Es el ordenador (JVM + Robolectric), no un teléfono: los milisegundos no son los del móvil; sirve para comparar
 * versiones en las mismas condiciones. Por fotograma se mide el trabajo del hilo principal (composición, medida, dibujo y
 * lo que hagan las corrutinas en él); «con tirón» = más de 2 fotogramas (33 ms), el criterio de JankStats.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FichaOpenM43Benchmark {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var chapters = 10

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        fun reply(code: Int, body: String) = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody("application/json".toMediaType())).build()
        if (url.host != "api.mangadex.org") return@addInterceptor reply(500, "{}")
        val id = url.pathSegments.getOrNull(1).orEmpty()
        val path = url.encodedPath
        when {
            path.endsWith("/feed") -> {
                Thread.sleep(FEED_MS)
                val offset = url.queryParameter("offset")?.toIntOrNull() ?: 0
                val limit = url.queryParameter("limit")?.toIntOrNull() ?: 500
                val n = chapters
                val items = (offset + 1..minOf(n, offset + limit)).joinToString(",") { c ->
                    """{"id":"$id-c$c","attributes":{"chapter":"$c","title":"Título del capítulo $c","translatedLanguage":"es","pages":20}}"""
                }
                reply(200, """{"data":[$items],"total":$n,"offset":$offset,"limit":$limit}""")
            }
            path.startsWith("/manga/") -> {
                Thread.sleep(MANGA_MS)
                reply(200, """{"data":{"id":"$id","attributes":{"title":{"es":"Obra $id"},"description":{"es":"${"Sinopsis de prueba. ".repeat(30)}"},"originalLanguage":"ko"}}}""")
            }
            else -> reply(200, "{}")
        }
    }.build()

    private lateinit var db: AppDatabase
    private lateinit var extensions: ExtensionManager
    private lateinit var downloads: DownloadManager

    @Before fun setUp() {
        assumeTrue(System.getProperty("perf") != null)
        runCatching {
            androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().setExecutor { }.setTaskExecutor { }.build())
        }
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        extensions = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { extensions.ready.first { it } } }
        downloads = DownloadManager(context, db)
    }

    @After fun tearDown() {
        if (::db.isInitialized) db.close()
    }

    private fun repository() = MangaRepository(
        MangaDexApi(client, json), db, ExtensionCatalog(extensions), context.filesDir, downloads,
        File(context.cacheDir, "ficha-${System.nanoTime()}").apply { mkdirs() },
    ).also { it.isOnline = { true } }

    private class Result(val name: String, val title: Long?, val list: Long?, val frames: List<Double>, val slow: List<Pair<Long, Double>>) {
        val janky get() = frames.count { it > JANK_MS }
        val worst get() = frames.maxOrNull() ?: 0.0
        val total get() = frames.sum()
        fun p(q: Int): Double = frames.sorted().let { s -> if (s.isEmpty()) 0.0 else s[(ceil(q / 100.0 * s.size).toInt() - 1).coerceIn(0, s.lastIndex)] }
    }

    /** Monta la ficha y la deja abierta [WINDOW_MS] (tiempo real): cada fotograma es el trabajo del hilo principal. */
    private fun open(name: String, show: (DetailViewModel?) -> Unit, repo: MangaRepository, id: String, ref: String, firstChapter: String): Result {
        val started = System.nanoTime()
        fun ms() = (System.nanoTime() - started) / 1_000_000
        val frames = ArrayList<Double>()
        val slow = ArrayList<Pair<Long, Double>>()
        var title: Long? = null
        var list: Long? = null
        val vm = DetailViewModel(id, repo, null, null)
        show(vm)
        while (ms() < WINDOW_MS) {
            val t = System.nanoTime()
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeByFrame()
            val work = (System.nanoTime() - t) / 1e6
            frames += work
            if (work > JANK_MS) slow += ms() to work
            if (title == null && rule.onAllNodes(hasText("Obra $ref")).fetchSemanticsNodes().isNotEmpty()) title = ms()
            if (list == null && rule.onAllNodes(hasText(firstChapter, substring = true)).fetchSemanticsNodes().isNotEmpty()) list = ms()
            val rest = FRAME_MS - work
            if (rest > 0) Thread.sleep(rest.toLong())
        }
        show(null)
        rule.mainClock.advanceTimeByFrame()
        return Result(name, title, list, frames, slow)
    }

    @Test fun openingTheWholeFicha() {
        var current by mutableStateOf<DetailViewModel?>(null)
        rule.mainClock.autoAdvance = false
        rule.setContent { MangaTheme { current?.let { DetailScreen(viewModel = it, onBack = {}, onRead = {}) } } }
        val results = mutableListOf<Result>()
        // Calentamiento (la JVM compila en la primera vuelta): no cuenta.
        run {
            chapters = 10
            val r = repository()
            val w = work(r, "md-calentamiento")
            open("calentamiento", { current = it }, r, w, "md-calentamiento", "Capítulo 10")
        }
        for (n in listOf(10, 50, 100, 300, 500, 1000)) {
            chapters = n
            val r = repository()
            val w = work(r, "md-$n")
            val app = repository() // «recién abierta»: nada en memoria, la misma base de datos
            // Como al tocar una tarjeta de la Biblioteca: por la identidad de Shiori, con la Biblioteca a la vista.
            runBlocking { app.observeLibrary().first() }
            results += open("$n capítulos · primera apertura", { current = it }, app, w, "md-$n", "Capítulo $n")
            results += open("$n capítulos · siguiente apertura", { current = it }, app, w, "md-$n", "Capítulo $n")
        }
        val report = StringBuilder()
        report.appendLine("| Caso | Título a la vista | Lista a la vista | Fotogramas | Con tirón (> ${JANK_MS.toInt()} ms) | P50 | P95 | Peor | Hilo principal total | Fotogramas lentos (instante: duración) |")
        report.appendLine("|---|---:|---:|---:|---:|---:|---:|---:|---:|---|")
        fun f(v: Long?) = v?.let { "$it ms" } ?: "—"
        fun d(v: Double) = "%.1f ms".format(java.util.Locale.ROOT, v)
        results.forEach { r ->
            report.appendLine("| ${r.name} | ${f(r.title)} | ${f(r.list)} | ${r.frames.size} | ${r.janky} | ${d(r.p(50))} | ${d(r.p(95))} | ${d(r.worst)} | ${d(r.total)} | ${r.slow.take(4).joinToString(" · ") { (at, w) -> "$at ms: ${d(w)}" }.ifEmpty { "—" }} |")
        }
        val out = File(System.getProperty("perf")!!)
        out.parentFile?.mkdirs()
        out.writeText(
            "# Apertura de la ficha completa (simulada, M4.3 §16)\n\n" +
                "Se abre como desde la Biblioteca (por la identidad de Shiori). MangaDex simulado: datos $MANGA_MS ms, capítulos $FEED_MS ms. Ventana de ${WINDOW_MS} ms desde que se monta la ficha. " +
                "JVM + Robolectric (no un teléfono).\n\n" + report,
        )
        println(report)
    }

    private fun work(repository: MangaRepository, ref: String): String = runBlocking {
        val manga = Manga(ref, "Obra $ref", null, "", null, null, "ko", listOf("Acción"), emptyList())
        repository.setStatus(manga, ReadingStatus.READING, notify = false)
        repository.works.workIdOf(ref)!!
    }

    companion object {
        const val MANGA_MS = 300L
        const val FEED_MS = 600L
        const val WINDOW_MS = 2_500L
        const val FRAME_MS = 16.7
        const val JANK_MS = 33.4
    }
}
