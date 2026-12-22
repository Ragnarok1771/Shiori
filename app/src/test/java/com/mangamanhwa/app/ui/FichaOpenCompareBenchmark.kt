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


@Serializable internal data object BenchCmpShelf
@Serializable internal data class BenchCmpFicha(val id: String)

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
class FichaOpenCompareBenchmark {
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
        File(context.cacheDir, "fichacmp-${System.nanoTime()}").apply { mkdirs() },
    ).also { it.isOnline = { true } }

    private val cache = File(context.cacheDir, "fichacmp-fijo").apply { deleteRecursively(); mkdirs() }
    private fun fixedRepository() = MangaRepository(
        MangaDexApi(client, json), db, ExtensionCatalog(extensions), context.filesDir, downloads, cache,
    ).also { it.isOnline = { true } }
    @Volatile private var opening: FichaOpening? = null
    @Volatile private var lastVm: java.lang.ref.WeakReference<DetailViewModel>? = null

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
                val motion = NavGuard.SheetMotion(isSheet = { it.hasRoute(BenchCmpFicha::class) }, isOrigin = { it.hasRoute(BenchCmpShelf::class) })
                NavHost(
                    nav, startDestination = BenchCmpShelf,
                    enterTransition = motion.enter, exitTransition = motion.exit,
                    popEnterTransition = motion.popEnter, popExitTransition = motion.popExit,
                ) {
                    composable<BenchCmpShelf> { entry ->
                        shelfEntry = entry
                        Column(Modifier.fillMaxSize().testTag("estanteria")) { Text("Biblioteca") }
                    }
                    composable<BenchCmpFicha> { entry ->
                        val id = entry.toRoute<BenchCmpFicha>().id
                        val vm = viewModel { DetailViewModel(id, repo, null, null) }
                        opening = vm.opening
                        lastVm = java.lang.ref.WeakReference(vm)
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
        rule.runOnUiThread { NavGuard.navigate(nav, shelfEntry!!, BenchCmpFicha(id)) }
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

    /**
     * M5.1 §5.11: la misma prueba en v1.0.214 y en M5.1 (este archivo se copia tal cual en las dos versiones y solo usa lo
     * que existe en ambas). Cinco aperturas de cada caso (P50, P95 y peor), memoria tras cerrar 20 fichas y si la ficha
     * cerrada se libera.
     */
    @Test fun compare() {
        content()
        feedMs = 30
        repo = fixedRepository()
        chapters = 50
        open("calentamiento", work(repo, "md-cmp-cal", 50))
        val rows = StringBuilder()
        rows.appendLine("| Caso | Primer fotograma P50 / P95 / peor | Fin de la subida P50 | Lista P50 | Capítulos en pantalla P50 / P95 / peor | Peor fotograma en la subida (peor) | > 50 ms en la subida (total) | Peor fotograma después (peor) | > 50 ms después (total) |")
        rows.appendLine("|---|---|---:|---:|---|---:|---:|---:|---:|")
        fun p(v: List<Long>, q: Int) = v.sorted().let { it[minOf(it.size - 1, (it.size * q) / 100)] }
        fun trio(v: List<Long>) = if (v.isEmpty()) "—" else "${p(v, 50)} / ${p(v, 95)} / ${v.max()}"
        for (n in listOf(10, 223, 1000)) for (kind in listOf("primera", "siguiente")) {
            val got = mutableListOf<Row>()
            repeat(5) { k ->
                chapters = n
                feedMs = 30
                repo = fixedRepository()
                val w = work(repo, "md-cmp-$n-$kind-$k", n)
                feedMs = 1_500
                repo = fixedRepository()
                runBlocking { repo.observeLibrary().first() }
                if (kind == "siguiente") open("previa", w)
                got += open("$n caps · $kind", w)
            }
            fun l(f: (FichaOpening) -> Long?) = got.mapNotNull { f(it.o) }
            rows.appendLine(
                "| $n caps · $kind | ${trio(l { it.firstFrameMs })} | ${l { it.transitionEndMs }.let { if (it.isEmpty()) "—" else p(it, 50) }} | " +
                    "${l { it.chaptersMs }.let { if (it.isEmpty()) "—" else p(it, 50) }} | ${trio(l { it.chaptersShownMs })} | " +
                    "${"%.0f".format(java.util.Locale.ROOT, got.maxOf { it.rise.maxOrNull() ?: 0.0 })} | ${got.sumOf { r -> r.rise.count { it > HITCH_MS } }} | " +
                    "${"%.0f".format(java.util.Locale.ROOT, got.maxOf { it.after.maxOrNull() ?: 0.0 })} | ${got.sumOf { r -> r.after.count { it > HITCH_MS } }} |",
            )
        }
        // Prueba 22: memoria tras abrir y cerrar 20 fichas de 223 capítulos, y si la última cerrada se libera.
        fun used(): Long { repeat(3) { System.gc(); Thread.sleep(50) }; val rt = Runtime.getRuntime(); return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024) }
        chapters = 223
        feedMs = 30
        repo = fixedRepository()
        val works = (1..20).map { work(repo, "md-cmp-mem-$it", 223) }
        val before = used()
        var peak = 0L
        works.forEach { w -> open("memoria", w).also { peak = maxOf(peak, it.heapMb) } }
        repeat(40) { frame() }
        val after = used()
        val freed = lastVm?.get() == null
        val out = File(System.getProperty("perf")!!)
        out.parentFile?.mkdirs()
        out.writeText(
            rows.toString() + "\nMemoria (MB, tras recolectar): antes ${before} · pico durante ${peak} · tras cerrar 20 fichas ${after} · " +
                "modelo de la última ficha cerrada liberado: ${if (freed) "sí" else "no"}\n",
        )
        println(rows)
    }

    companion object {
        const val WINDOW_MS = 2_000L
        const val FRAME_MS = 16.7
        const val HITCH_MS = 50.0
    }
}

