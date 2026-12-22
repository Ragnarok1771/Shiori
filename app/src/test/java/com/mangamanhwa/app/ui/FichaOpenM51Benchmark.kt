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
import com.mangamanhwa.app.ui.detail.FichaOpening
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


@Serializable internal data object Bench51Shelf
@Serializable internal data class Bench51Ficha(val id: String)

/**
 * M5.1 §5.9–5.11: apertura de la ficha por partes con obras FICTICIAS de 10 a 2000 capítulos, como en el móvil: la lista
 * guardada en el móvil (de una sesión anterior) y la fuente lenta (~1,5 s; la del móvil tardó 4 s), con parte leída. Se
 * apuntan los indicadores de «Medición de apertura» (los mismos que ve el usuario) y los fotogramas. Primera apertura de la
 * sesión (la app recién abierta: repositorio nuevo) y la siguiente de la misma obra. MangaDex SIMULADO, ninguna petición
 * real; JVM + Robolectric, no un teléfono: los milisegundos sirven para comparar tamaños, no son los del móvil.
 * Solo bajo demanda: `--tests '*FichaOpenM51Benchmark' -Dperf=<archivo.md>`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
open class FichaOpenM51Benchmark {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile private var chapters = 10
    @Volatile private var feedMs = 100L
    /** M5.1 §5.7: cuánto tarda la ficha de la fuente (para probar con la actualización de los datos bloqueada). */
    @Volatile private var detailsMs = 0L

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
            path.startsWith("/manga/") -> { Thread.sleep(detailsMs); reply(200, """{"data":{"id":"$id","attributes":{"title":{"es":"Obra $id"},"description":{"es":"${"Sinopsis de prueba. ".repeat(30)}"},"originalLanguage":"ko"}}}""") }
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
        File(context.cacheDir, "ficha51-${System.nanoTime()}").apply { mkdirs() },
    ).also { it.isOnline = { true } }

    private val cache = File(context.cacheDir, "ficha51-fijo").apply { deleteRecursively(); mkdirs() }
    private fun fixedRepository() = MangaRepository(
        MangaDexApi(client, json), db, ExtensionCatalog(extensions), context.filesDir, downloads, cache,
    ).also { it.isOnline = { true } }
    @Volatile private var opening: FichaOpening? = null

    private fun work(repository: MangaRepository, ref: String, n: Int): String = runBlocking {
        val manga = Manga(ref, "Obra $ref", null, "", null, null, "ko", listOf("Acción"), emptyList())
        repository.setStatus(manga, ReadingStatus.READING, notify = false)
        // Como en una sesión anterior: la lista ya pedida a la fuente (queda guardada en el móvil) y un tercio leído.
        val list = repository.chapters(ref, refresh = false)
        check(list.size == n) { "${list.size} != $n" }
        repository.setChaptersRead(list.take(n / 3), read = true, notify = false)
        repository.works.workIdOf(ref)!!
    }

    private fun content() {
        rule.setContent {
            MangaTheme {
                nav = rememberNavController()
                val motion = NavGuard.SheetMotion(isSheet = { it.hasRoute(Bench51Ficha::class) }, isOrigin = { it.hasRoute(Bench51Shelf::class) })
                NavHost(
                    nav, startDestination = Bench51Shelf,
                    enterTransition = motion.enter, exitTransition = motion.exit,
                    popEnterTransition = motion.popEnter, popExitTransition = motion.popExit,
                ) {
                    composable<Bench51Shelf> { entry ->
                        shelfEntry = entry
                        Column(Modifier.fillMaxSize().testTag("estanteria")) { Text("Biblioteca") }
                    }
                    composable<Bench51Ficha> { entry ->
                        val id = entry.toRoute<Bench51Ficha>().id
                        val vm = viewModel { DetailViewModel(id, repo, null, null) }
                        opening = vm.opening
                        DetailScreen(vm, onBack = {}, onRead = {}, transitionRunning = { with(NavGuard) { moving() } })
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

    private class Row(val name: String, val o: FichaOpening, val rise: List<Double>, val after: List<Double>, val heapMb: Long)

    private fun open(name: String, id: String): Row {
        opening = null
        val tapped = System.nanoTime()
        fun ms() = (System.nanoTime() - tapped) / 1_000_000
        rule.runOnUiThread { NavGuard.navigate(nav, shelfEntry!!, Bench51Ficha(id)) }
        val rise = ArrayList<Double>()
        val after = ArrayList<Double>()
        while (ms() < WINDOW_MS) {
            val work = frame()
            if (opening?.transitionEndMs == null) rise += work else after += work
        }
        val o = opening!!
        rule.runOnUiThread { nav.popBackStack() }
        repeat(40) { frame() }
        check(rule.onAllNodesWithTag("estanteria").fetchSemanticsNodes().isNotEmpty())
        val rt = Runtime.getRuntime()
        return Row(name, o, rise, after, (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024))
    }

    @Test fun openingBySize() {
        content()
        val results = mutableListOf<Row>()
        feedMs = 30
        // Calentamiento (la JVM compila en la primera vuelta): no cuenta.
        repo = fixedRepository()
        chapters = 50
        open("calentamiento", work(repo, "md-m51-cal", 50))
        // §5.9: dos pasadas en orden contrario, para separar el tamaño de la posición (la JVM se calienta con las primeras).
        val sizes = listOf(10, 50, 100, 250, 500, 1000, 2000)
        for ((pass, order) in listOf("A" to sizes, "B" to sizes.reversed())) for (n in order) {
            chapters = n
            feedMs = 30
            repo = fixedRepository()
            val w = work(repo, "md-m51-$pass-$n", n)
            feedMs = 1_500 // la fuente, lenta: la lista que se ve es la guardada
            repo = fixedRepository() // la app recién abierta: nada en memoria
            runBlocking { repo.observeLibrary().first() }
            results += open("$n caps · primera ($pass)", w)
            results += open("$n caps · siguiente ($pass)", w)
        }
        // §5.7: los datos de la ficha (sinopsis, estado…) llegan a los 0 ms o no llegan durante la apertura (bloqueados 3 s).
        for (n in listOf(10, 223)) for ((label, wait) in listOf("datos al momento" to 0L, "datos bloqueados" to 3_000L)) {
            chapters = n
            feedMs = 30
            detailsMs = 0
            repo = fixedRepository()
            val w = work(repo, "md-m51-d$wait-$n", n)
            feedMs = 1_500
            detailsMs = wait
            repo = fixedRepository()
            runBlocking { repo.observeLibrary().first() }
            results += open("$n caps · $label", w)
        }
        detailsMs = 0
        fun d(v: Double) = "%.0f".format(java.util.Locale.ROOT, v)
        fun f(v: Long?) = v?.toString() ?: "—"
        val report = StringBuilder()
        report.appendLine("| Caso | Primer fotograma | Fin de la subida | Lista leída | Lista preparada | Ficha con lista | 1ª fila compuesta | 1ª fila visible | Peor en la subida | > 50 ms en la subida | Peor después | > 50 ms después | Memoria usada (MB) |")
        report.appendLine("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|")
        results.forEach { r ->
            val o = r.o
            report.appendLine(
                "| ${r.name} | ${f(o.firstFrameMs)} | ${f(o.transitionEndMs)} | ${f(o.localListMs)} | ${f(o.listReadyMs)} | ${f(o.stateReadyMs)} | ${f(o.chaptersShownMs)} | " +
                    "${if (o.rowBelowScreen) "por debajo" else f(o.rowVisibleMs)} | ${d(r.rise.maxOrNull() ?: 0.0)} | ${r.rise.count { it > HITCH_MS }} | " +
                    "${d(r.after.maxOrNull() ?: 0.0)} | ${r.after.count { it > HITCH_MS }} | ${r.heapMb} |",
            )
        }
        val out = File(System.getProperty("perf")!!)
        out.parentFile?.mkdirs()
        out.writeText(
            "# Apertura de la ficha por partes (simulada, M5.1 §5.9)\n\n" +
                "Obras ficticias; lista guardada en el móvil y fuente lenta (~1,5 s). Tiempos en ms desde el toque, en el ordenador " +
                "(JVM + Robolectric): sirven para comparar, no son los del teléfono. Una repetición por caso.\n\n" + report +
                "\n## Detalle (texto de «Medición de apertura»)\n\n" + results.joinToString("\n") { "- ${it.name}: ${it.o.describe()}" } + "\n",
        )
        println(report)
    }

    companion object {
        const val WINDOW_MS = 2_000L
        const val FRAME_MS = 16.7
        const val HITCH_MS = 50.0
    }
}

/** M5.1 §5.9: lo mismo en un móvil pequeño (360 × 640 dp): la cabecera puede dejar los capítulos por debajo de la pantalla. */
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class FichaOpenM51SmallBenchmark : FichaOpenM51Benchmark()
