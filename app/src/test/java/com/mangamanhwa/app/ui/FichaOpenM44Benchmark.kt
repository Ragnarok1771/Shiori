package com.mangamanhwa.app.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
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
import com.mangamanhwa.app.ui.components.NavGuard
import com.mangamanhwa.app.ui.detail.DetailScreen
import com.mangamanhwa.app.ui.detail.DetailViewModel
import com.mangamanhwa.app.ui.detail.trackRise
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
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

@Serializable internal data object BenchShelf
@Serializable internal data class BenchFicha(val id: String)

/**
 * M4.4 §11.6 — Apertura de la ficha CON SU SUBIDA (las transiciones de `MainActivity`), tocando una obra de una lista, con
 * 10 a 1000 capítulos y la lista de capítulos llegando a unos 50, 100, 150 o 200 ms del toque. Se compara, en las mismas
 * condiciones, el comportamiento de 1.0.199 (la lista se compone en cuanto llega, aunque sea a mitad de la subida) con el de
 * M4.4 (se pone al terminar la subida). MangaDex SIMULADO, ninguna petición real; JVM + Robolectric, no un teléfono: los
 * milisegundos no son los del móvil. Solo bajo demanda: `--tests '*FichaOpenM44Benchmark' -Dperf=<archivo.md>`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class FichaOpenM44Benchmark {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var chapters = 10
    @Volatile private var feedMs = 100L

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        fun reply(code: Int, body: String) = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody("application/json".toMediaType())).build()
        if (url.host != "api.mangadex.org") return@addInterceptor reply(500, "{}")
        val id = url.pathSegments.getOrNull(1).orEmpty()
        val path = url.encodedPath
        when {
            path.endsWith("/feed") -> {
                Thread.sleep(feedMs)
                val offset = url.queryParameter("offset")?.toIntOrNull() ?: 0
                val limit = url.queryParameter("limit")?.toIntOrNull() ?: 500
                val n = chapters
                val items = (offset + 1..minOf(n, offset + limit)).joinToString(",") { c ->
                    """{"id":"$id-c$c","attributes":{"chapter":"$c","title":"Título del capítulo $c","translatedLanguage":"es","pages":20}}"""
                }
                reply(200, """{"data":[$items],"total":$n,"offset":$offset,"limit":$limit}""")
            }
            path.startsWith("/manga/") -> reply(200, """{"data":{"id":"$id","attributes":{"title":{"es":"Obra $id"},"description":{"es":"${"Sinopsis de prueba. ".repeat(30)}"},"originalLanguage":"ko"}}}""")
            else -> reply(200, "{}")
        }
    }.build()

    private lateinit var db: AppDatabase
    private lateinit var extensions: ExtensionManager
    private lateinit var downloads: DownloadManager
    private lateinit var nav: NavHostController
    private var shelfEntry: androidx.navigation.NavBackStackEntry? = null
    private lateinit var repo: MangaRepository
    @Volatile private var waitForRise = true
    @Volatile private var riseEnd: Long? = null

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
        File(context.cacheDir, "ficha44-${System.nanoTime()}").apply { mkdirs() },
    ).also { it.isOnline = { true } }

    private fun work(repository: MangaRepository, ref: String): String = runBlocking {
        val manga = Manga(ref, "Obra $ref", null, "", null, null, "ko", listOf("Acción"), emptyList())
        repository.setStatus(manga, ReadingStatus.READING, notify = false)
        repository.works.workIdOf(ref)!!
    }

    private class Result(val name: String, val mode: String, val list: Long?, val riseEnd: Long?, val rise: List<Double>, val after: List<Double>) {
        fun worst(f: List<Double>) = f.maxOrNull() ?: 0.0
    }

    private fun content() {
        rule.setContent {
            MangaTheme {
                nav = rememberNavController()
                val motion = NavGuard.SheetMotion(isSheet = { it.hasRoute(BenchFicha::class) }, isOrigin = { it.hasRoute(BenchShelf::class) })
                NavHost(
                    nav, startDestination = BenchShelf,
                    enterTransition = motion.enter, exitTransition = motion.exit,
                    popEnterTransition = motion.popEnter, popExitTransition = motion.popExit,
                ) {
                    composable<BenchShelf> { entry ->
                        shelfEntry = entry
                        Column(Modifier.fillMaxSize().testTag("estanteria")) { Text("Biblioteca") }
                    }
                    composable<BenchFicha> { entry ->
                        val id = entry.toRoute<BenchFicha>().id
                        val vm = viewModel { DetailViewModel(id, repo, null, null) }
                        trackRise({ with(NavGuard) { moving() } }, {}, {}, { riseEnd = System.nanoTime() })
                        val wait = waitForRise
                        DetailScreen(vm, onBack = {}, onRead = {}, transitionRunning = if (wait) ({ with(NavGuard) { moving() } }) else ({ false }))
                    }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeByFrame()
    }

    private fun frame(): Double {
        val t = System.nanoTime()
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeByFrame()
        val work = (System.nanoTime() - t) / 1e6
        val rest = FRAME_MS - work
        if (rest > 0) Thread.sleep(rest.toLong())
        return work
    }

    /** Toca la obra y deja la ficha abierta [WINDOW_MS] (tiempo real); luego la cierra. */
    private fun open(name: String, mode: String, id: String, firstChapter: String): Result {
        riseEnd = null
        val tapped = System.nanoTime()
        fun ms(at: Long = System.nanoTime()) = (at - tapped) / 1_000_000
        rule.runOnUiThread { NavGuard.navigate(nav, shelfEntry!!, BenchFicha(id)) }
        val rise = ArrayList<Double>()
        val after = ArrayList<Double>()
        var list: Long? = null
        while (ms() < WINDOW_MS) {
            val work = frame()
            if (riseEnd == null) rise += work else after += work
            if (list == null && rule.onAllNodes(hasText(firstChapter, substring = true)).fetchSemanticsNodes().isNotEmpty()) list = ms()
        }
        val end = riseEnd?.let { ms(it) }
        rule.runOnUiThread { nav.popBackStack() }
        repeat(40) { frame() }
        check(rule.onAllNodesWithTag("estanteria").fetchSemanticsNodes().isNotEmpty())
        return Result(name, mode, list, end, rise, after)
    }

    @Test fun openingWithTheRise() {
        content()
        // Calentamiento (la JVM compila en la primera vuelta): no cuenta.
        repeat(2) { i ->
            chapters = 50; feedMs = 100
            repo = repository()
            val w = work(repo, "md-cal$i")
            waitForRise = i == 0
            open("calentamiento", "-", w, "Capítulo 50")
        }
        val results = mutableListOf<Result>()
        for (n in listOf(10, 50, 100, 139, 198, 223, 300, 500, 1000)) {
            for (arrival in listOf(50L, 100L, 150L, 200L)) {
                for ((mode, wait) in listOf("como 1.0.199" to false, "M4.4" to true)) {
                    chapters = n; feedMs = arrival
                    repo = repository()
                    val w = work(repo, "md-$n-$arrival-$wait")
                    repo = repository() // «recién abierta»: nada en memoria
                    runBlocking { repo.observeLibrary().first() }
                    waitForRise = wait
                    results += open("$n caps · lista a ~$arrival ms", mode, w, "Capítulo $n")
                }
            }
        }
        // Aperturas siguientes (lo de la sesión en memoria): 223 capítulos.
        for ((mode, wait) in listOf("como 1.0.199" to false, "M4.4" to true)) {
            chapters = 223; feedMs = 100
            repo = repository()
            val w = work(repo, "md-sig-$wait")
            runBlocking { repo.observeLibrary().first() } // como en la app: la Biblioteca ya se ha visto
            waitForRise = wait
            open("primera", mode, w, "Capítulo 223")
            results += open("223 caps · siguiente apertura", mode, w, "Capítulo 223")
        }
        fun d(v: Double) = "%.0f".format(java.util.Locale.ROOT, v)
        fun f(v: Long?) = v?.toString() ?: "—"
        val report = StringBuilder()
        report.appendLine("| Caso | Comportamiento | Fin de la subida (ms) | Lista a la vista (ms) | Fotogramas en la subida | Peor en la subida (ms) | > 33 ms en la subida | > 50 ms en la subida | Peor después (ms) | > 50 ms después |")
        report.appendLine("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|")
        results.forEach { r ->
            report.appendLine(
                "| ${r.name} | ${r.mode} | ${f(r.riseEnd)} | ${f(r.list)} | ${r.rise.size} | ${d(r.worst(r.rise))} | ${r.rise.count { it > JANK_MS }} | ${r.rise.count { it > HITCH_MS }} | " +
                    "${d(r.worst(r.after))} | ${r.after.count { it > HITCH_MS }} |",
            )
        }
        val summary = StringBuilder()
        for (mode in listOf("como 1.0.199", "M4.4")) {
            val rs = results.filter { it.mode == mode && !it.name.contains("siguiente") }
            val riseWorst = rs.map { it.worst(it.rise) }.sorted()
            summary.appendLine(
                "- **$mode** (${rs.size} aperturas): peor fotograma en la subida, mediana ${d(riseWorst[riseWorst.size / 2])} ms y máximo ${d(riseWorst.last())} ms; " +
                    "aperturas con algún fotograma > 50 ms en la subida: ${rs.count { r -> r.rise.any { it > HITCH_MS } }}; lista a la vista, mediana ${rs.mapNotNull { it.list }.sorted().let { it[it.size / 2] }} ms.",
            )
        }
        val out = File(System.getProperty("perf")!!)
        out.parentFile?.mkdirs()
        out.writeText(
            "# Apertura de la ficha con su subida (simulada, M4.4 §11.6)\n\n" +
                "Se toca una obra de una lista y la ficha sube (${NavGuard.SHEET_OPEN_MS} ms) con las transiciones de la app. La lista de capítulos llega de la fuente simulada a unos 50–200 ms; " +
                "«como 1.0.199»: se compone en cuanto llega; «M4.4»: al terminar la subida. Una sola repetición por caso, en el ordenador (JVM + Robolectric): " +
                "los milisegundos sirven para comparar, no son los del teléfono. Tiempos desde el toque.\n\n" + summary + "\n" + report,
        )
        println(summary)
        println(report)
    }

    companion object {
        const val WINDOW_MS = 1_200L
        const val FRAME_MS = 16.7
        const val JANK_MS = 33.4
        const val HITCH_MS = 50.0
    }
}
