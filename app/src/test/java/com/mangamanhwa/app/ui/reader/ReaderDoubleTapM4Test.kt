package com.mangamanhwa.app.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.doubleClick
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.geometry.Offset
import com.mangamanhwa.app.data.ReaderOption
import com.mangamanhwa.app.data.ReaderPrefs
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.CompletionMode
import com.mangamanhwa.app.data.ReaderMode
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.remote.MangaDexApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * M4, complemento «eliminación del zoom mediante doble toque», con la interfaz real (`ReaderScreen` +
 * `ReaderViewModel`) y una fuente simulada, en los cuatro modos (vertical, derecha a izquierda, izquierda a
 * derecha y doble página): el doble toque, los toques rápidos repetidos y el «doble toque y arrastrar» no
 * amplían; el pellizco sí (hasta 3×) y «Quitar zoom» lo quita; con zoom, arrastrar no cambia de página; y el
 * toque simple llega al momento (sin esperar a un posible segundo toque). Sin peticiones reales.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xhdpi")
class ReaderDoubleTapM4Test {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    private val pagesPerChapter = 5
    private val imageRequests = ConcurrentHashMap<String, AtomicInteger>()
    private val images = ConcurrentHashMap<String, ByteArray>()
    private lateinit var cacheDir: File

    private fun color(c: Int, p: Int): Int = android.graphics.Color.HSVToColor(floatArrayOf(((c * pagesPerChapter + p) * 37f) % 360f, 0.8f, 0.9f))

    private fun image(c: Int, p: Int): ByteArray = images.getOrPut("$c/$p") {
        val bitmap = Bitmap.createBitmap(720, 1000, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawRect(0f, 0f, 720f, 1000f, Paint().apply { color = color(c, p) })
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { bitmap.recycle() }
    }

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val path = url.encodedPath
        if (url.host == "img.test") {
            imageRequests.getOrPut(url.toString()) { AtomicInteger() }.incrementAndGet()
            Thread.sleep(20)
            // /data/c<N>/<p>.png
            val c = url.pathSegments[1].removePrefix("c").toInt()
            val p = url.pathSegments[2].removeSuffix(".png").toInt()
            return@addInterceptor Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(image(c, p).toResponseBody("image/png".toMediaType())).build()
        }
        Thread.sleep(30)
        val body = when {
            path.startsWith("/at-home/server/") -> {
                val chapter = url.pathSegments.last()
                val files = (0 until pagesPerChapter).joinToString(",") { "\"$it.png\"" }
                """{"baseUrl":"https://img.test","chapter":{"hash":"$chapter","data":[$files]}}"""
            }
            path.endsWith("/feed") -> {
                val items = (1..3).joinToString(",") { n -> """{"id":"c$n","attributes":{"chapter":"$n","title":"Capítulo $n","translatedLanguage":"es","pages":$pagesPerChapter}}""" }
                """{"data":[$items],"total":3}"""
            }
            path.startsWith("/manga/") -> """{"data":{"id":"md1","attributes":{"title":{"es":"Obra de prueba"},"originalLanguage":"ja"}}}"""
            else -> "{}"
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private lateinit var settings: SettingsRepository

    @Before fun setUp() {
        NativeGraphics.warmUp()
        cacheDir = File(context.cacheDir, "zoom-m4-${System.nanoTime()}").apply { mkdirs() }
        val loader = ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .memoryCache { MemoryCache.Builder().maxSizeBytes(24L * 1024 * 1024).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.toOkioPath()).maxSizeBytes(64L * 1024 * 1024).build() }
            .build()
        SingletonImageLoader.setUnsafe(loader)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val manager = ExtensionManager(context, ExtensionRepoClient(client, json), client).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(client, json), db, ExtensionCatalog(manager))
        settings = SettingsRepository(context)
        runBlocking {
            settings.setReaderMode(ReaderMode.PAGED_RTL)
            settings.setReaderOption(ReaderOption.DOUBLE_PAGE, null)
            // Los ajustes (DataStore) se conservan entre pruebas del mismo proceso: cada una parte del de serie.
            settings.setCompletion(CompletionMode.AUTO)
        }
    }

    @After fun tearDown() {
        if (!::db.isInitialized) return
        @OptIn(coil3.annotation.DelicateCoilApi::class) SingletonImageLoader.reset()
        val until = System.currentTimeMillis() + 15_000
        while (ProgressWriter.inFlight.get() > 0 && System.currentTimeMillis() < until) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        db.close()
        cacheDir.deleteRecursively()
    }

    private var synced = System.currentTimeMillis()

    /** El reloj de Android en Robolectric no avanza solo: se adelanta lo mismo que el tiempo real. */
    private fun syncClock() {
        val now = System.currentTimeMillis()
        val elapsed = now - synced
        synced = now
        if (elapsed > 0) shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(elapsed))
    }

    private fun waitFor(ms: Long, what: String, done: () -> Boolean) {
        val until = System.currentTimeMillis() + ms
        while (!done()) {
            check(System.currentTimeMillis() < until) { "No llegó: $what" }
            rule.mainClock.advanceTimeBy(16)
            Thread.sleep(8)
            syncClock()
        }
    }

    private fun open(chapterId: String): ReaderViewModel {
        val vm = ReaderViewModel("md1", chapterId, repository, settings, advanceIfRead = false, saved = SavedStateHandle())
        synced = System.currentTimeMillis()
        rule.setContent { ReaderScreen(vm, onBack = {}) }
        waitFor(30_000, "capítulo $chapterId") { vm.state.value.chapter?.id == chapterId && vm.state.value.pages.isNotEmpty() }
        settle()
        return vm
    }

    private fun settle() {
        repeat(20) { rule.mainClock.advanceTimeBy(50); Thread.sleep(10); syncClock() }
        rule.waitForIdle()
    }

    private fun resetShown() = rule.onAllNodesWithTag("quitar-zoom").fetchSemanticsNodes().isNotEmpty()

    /** Pellizco abriendo los dedos en el centro de la pantalla. */
    private fun zoomIn() {
        rule.onRoot().performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(260f, 0f), center + Offset(40f, 0f), center + Offset(260f, 0f), durationMillis = 400)
        }
        settle()
        waitFor(5_000, "zoom") { resetShown() }
    }

    /** Un dedo de [from] a [to] (en proporción al ancho), a media altura. */
    private fun drag(from: Float, to: Float, ms: Long = 500) {
        rule.onRoot().performTouchInput {
            swipe(Offset(width * from, height * 0.5f), Offset(width * to, height * 0.5f), durationMillis = ms)
        }
        settle()
    }

    private fun page(vm: ReaderViewModel) = vm.state.value.currentPage

    private fun setMode(mode: ReaderMode, double: Boolean = false) = runBlocking {
        settings.setReaderMode(mode)
        settings.setReaderOption(ReaderOption.DOUBLE_PAGE, if (double) "ALWAYS" else null)
    }

    /** Doble toque con un dedo en [at] (por defecto, el centro: ni pasa página ni nada más). */
    private fun doubleTap(at: (Offset) -> Offset = { it }) {
        rule.onRoot().performTouchInput { doubleClick(at(center)) }
        settle()
    }

    /** Dos toques muy rápidos y luego el dedo se queda y arrastra (el «quick zoom» de las bibliotecas de zoom). */
    private fun doubleTapAndDrag() {
        rule.onRoot().performTouchInput {
            down(center); advanceEventTime(40); up()
            advanceEventTime(60)
            down(center)
            repeat(10) { advanceEventTime(30); moveBy(Offset(0f, 30f)) }
            advanceEventTime(30); up()
        }
        settle()
    }

    private fun noZoomAfterDoubleTaps(mode: ReaderMode, double: Boolean = false) {
        setMode(mode, double)
        val vm = open("c1")
        assertEquals(mode, vm.state.value.mode)
        val before = page(vm)
        doubleTap()
        assertFalse("el doble toque no amplía ($mode${if (double) ", doble página" else ""})", resetShown())
        // Varios toques rápidos seguidos tampoco.
        rule.onRoot().performTouchInput {
            repeat(5) { down(center); advanceEventTime(30); up(); advanceEventTime(70) }
        }
        settle()
        assertFalse("toques rápidos repetidos no amplían ($mode)", resetShown())
        doubleTapAndDrag()
        assertFalse("doble toque y arrastrar no amplía ($mode)", resetShown())
        assertEquals("nada de eso cambia de página ($mode)", before, page(vm))
        assertEquals("c1", vm.state.value.chapter?.id)
        // El pellizco con dos dedos sigue ampliando y «Quitar zoom» lo quita.
        zoomIn()
        rule.onNodeWithTag("quitar-zoom").performClick()
        settle()
        waitFor(5_000, "sin zoom ($mode)") { !resetShown() }
        assertEquals(before, page(vm))
        // Con la página normal, un doble toque sigue sin ampliar (tras haber usado el zoom).
        doubleTap()
        assertFalse(resetShown())
    }

    @Test fun z01_doubleTapDoesNotZoomRightToLeft() = noZoomAfterDoubleTaps(ReaderMode.PAGED_RTL)

    @Test fun z02_doubleTapDoesNotZoomLeftToRight() = noZoomAfterDoubleTaps(ReaderMode.PAGED_LTR)

    @Test fun z03_doubleTapDoesNotZoomInDoublePage() = noZoomAfterDoubleTaps(ReaderMode.PAGED_RTL, double = true)

    @Test fun z04_doubleTapDoesNotZoomInVertical() = noZoomAfterDoubleTaps(ReaderMode.VERTICAL)

    @Test fun z05_doubleTapOnAZoomedPageDoesNotChangeTheZoomAndPanningKeepsThePage() {
        setMode(ReaderMode.PAGED_LTR)
        val vm = open("c1")
        drag(0.8f, 0.2f, ms = 250)
        waitFor(5_000, "página 2") { page(vm) == 1 }
        zoomIn()
        // Con zoom, el doble toque ni amplía más ni lo quita (antes alternaba entre tamaños).
        doubleTap()
        assertTrue("sigue ampliada", resetShown())
        assertEquals(1, page(vm))
        // Desplazar con un dedo mueve la imagen, no la página.
        drag(0.5f, 0.35f)
        drag(0.4f, 0.55f)
        assertEquals("arrastrar con zoom no pasa de página", 1, page(vm))
        assertTrue(resetShown())
    }

    @Test fun z06_aSingleTapStillTogglesTheControls() {
        setMode(ReaderMode.PAGED_RTL)
        open("c1")
        fun controls() = rule.onAllNodesWithTag("boton-marcador").fetchSemanticsNodes().isNotEmpty()
        // El menú del principio se recoge solo a los 3 s (si se tocara antes, ese aviso lo recogería luego).
        waitFor(10_000, "controles ocultos") { !controls() }
        rule.onRoot().performTouchInput { click(center) }
        settle()
        waitFor(5_000, "controles visibles con un toque") { controls() }
        assertFalse("un toque no amplía", resetShown())
        // Y otro toque los vuelve a ocultar.
        rule.onRoot().performTouchInput { click(center) }
        settle()
        waitFor(5_000, "controles ocultos con otro toque") { !controls() }
    }

    /**
     * El toque simple de las páginas, aislado: llega en cuanto se levanta el dedo, sin esperar al tiempo de
     * doble toque del sistema (antes, con el doble toque activado, el menú tardaba ese tiempo en aparecer).
     */
    @Test fun z07_pageTapArrivesWithoutWaitingForASecondTap() {
        var taps = 0
        rule.setContent { Box(Modifier.fillMaxSize().testTag("pagina").pageTap { taps++ }) }
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("pagina").performTouchInput { down(center); advanceEventTime(40); up() }
        rule.mainClock.advanceTimeByFrame()
        assertEquals("el toque llega en el mismo fotograma", 1, taps)
        // Dos toques rápidos son dos toques (nunca un zoom).
        rule.onNodeWithTag("pagina").performTouchInput { doubleClick(center) }
        rule.mainClock.advanceTimeByFrame()
        assertEquals(3, taps)
        // Un pellizco o un arrastre no son toques.
        rule.onNodeWithTag("pagina").performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(200f, 0f), center + Offset(20f, 0f), center + Offset(200f, 0f), durationMillis = 200)
        }
        rule.onNodeWithTag("pagina").performTouchInput { swipe(center, center + Offset(150f, 0f), durationMillis = 200) }
        rule.mainClock.advanceTimeByFrame()
        assertEquals("ni pellizco ni arrastre cuentan como toque", 3, taps)
        rule.mainClock.autoAdvance = true
    }

    @Test fun z08_quickZoomIsRemovedButPinchAndPanStay() {
        assertTrue("sin «doble toque y arrastrar»", PinchOnlyZoom.quickZoomRemoved)
        assertTrue(PinchOnlyZoom.gestures.zoom)
        assertTrue(PinchOnlyZoom.gestures.pan)
        // El máximo de 3× del lector vertical sigue igual.
        assertEquals(3f, VerticalZoomState.MAX, 0f)
    }
}
