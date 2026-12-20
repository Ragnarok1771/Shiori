package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.covers.CoverCandidate
import com.mangamanhwa.app.data.covers.CoverCheck
import com.mangamanhwa.app.data.covers.CoverOrigin
import com.mangamanhwa.app.data.covers.CoverOutcome
import com.mangamanhwa.app.data.covers.CoverResolver
import com.mangamanhwa.app.data.covers.CoverSources
import com.mangamanhwa.app.data.covers.CoverUrls
import com.mangamanhwa.app.data.covers.ExtCovers
import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.extensions.ExtImages
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.extensions.toManga
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.works.WorkEntity
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * M4 (complemento de portadas, 10 pruebas): una obra que se ve con portada en Explorar la conserva al abrir su ficha
 * y al añadirla a la Biblioteca, aunque la ficha de la fuente no traiga portada o traiga una imagen de relleno.
 * La fuente es una extensión simulada con una web ficticia (sin red); el caso que lo motivó solo es un ejemplo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoversFlowM4Test {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val json = Json { ignoreUnknownKeys = true }
    private val offlineHttp = OkHttpClient.Builder().addInterceptor { chain ->
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(503).message("No").body("".toResponseBody()).build()
    }.build()

    /** Una extensión web cualquiera (solo hace falta su nombre, su número y su web). */
    private val source = object : HttpSource() {
        override val name = "Fuente de prueba"
        override val lang = "es"
        override val baseUrl = "https://lector.example.test"
        override val supportsLatest = false
        override val id: Long = 77
    }

    private fun smanga(url: String, title: String, thumb: String?) = SManga.create().also {
        it.url = url
        it.title = title
        it.thumbnail_url = thumb
    }

    private val listingRaw = "https://lector.example.test/uploads/obra-a.jpg"

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offlineHttp, json), offlineHttp).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(offlineHttp, json), db, ExtensionCatalog(manager))
    }

    @After fun tearDown() = db.close()

    private fun listing() = smanga("/obra/a", "Obra A", listingRaw).toManga(source)

    // ---- 1: búsqueda con portada y ficha sin portada ----
    @Test fun f01_detailsWithoutCoverKeepTheSearchCover() {
        val fromSearch = listing()
        val details = smanga("/obra/a", "Obra A", null).toManga(source, fallback = fromSearch)
        assertEquals(fromSearch.coverUrl, details.coverUrl)
        val blank = smanga("/obra/a", "Obra A", "   ").toManga(source, fallback = fromSearch)
        assertEquals(fromSearch.coverUrl, blank.coverUrl)
    }

    // ---- 2: búsqueda con portada y ficha con una dirección que no sirve ----
    @Test fun f02_detailsWithAnInvalidCoverKeepTheSearchCover() {
        val fromSearch = listing()
        listOf(
            "data:image/gif;base64,R0lGODlhAQABAAAAACw=",
            "https://lector.example.test/wp-content/themes/x/img/lazy.gif",
            "https://lector.example.test/img/placeholder.png",
            "https://lector.example.test/img/no-image-available.png",
            "https://lector.example.test/img/loading@2x.svg",
            "about:blank",
        ).forEach { bad ->
            val details = smanga("/obra/a", "Obra A", bad).toManga(source, fallback = fromSearch)
            assertEquals("con $bad", fromSearch.coverUrl, details.coverUrl)
        }
        // Una portada distinta pero válida en la ficha no sustituye a la que se veía: queda como alternativa.
        val other = smanga("/obra/a", "Obra A", "https://lector.example.test/uploads/obra-a-grande.jpg").toManga(source, fallback = fromSearch)
        val (shown, alternative) = ExtCovers.pick(fromSearch.coverUrl, other.coverUrl)
        assertEquals(fromSearch.coverUrl, shown)
        assertEquals(other.coverUrl, alternative)
        // Una portada real cuyo nombre empieza igual que una de relleno no se descarta.
        assertTrue(ExtCovers.plausibleRaw("https://lector.example.test/covers/lazy-prince.jpg"))
    }

    // ---- 3: se conserva lo necesario para cargarla (fuente, web y cabeceras de la fuente) ----
    @Test fun f03_coverKeepsItsSourceAndAbsoluteAddress() {
        val m = listing()
        // La portada sigue siendo de esa fuente: se pide con su cliente y sus cabeceras (Referer…).
        assertTrue(m.coverUrl!!.startsWith("${ExtImages.SCHEME}://cover/77"))
        assertEquals(listingRaw, ExtImages.originalCover(m.coverUrl))
        // Direcciones relativas se completan con la web de la fuente (antes se perdían).
        val relative = smanga("/obra/b", "Obra B", "/uploads/obra-b.jpg").toManga(source)
        assertEquals("https://lector.example.test/uploads/obra-b.jpg", ExtImages.originalCover(relative.coverUrl))
        val protocolRelative = smanga("/obra/c", "Obra C", "//cdn.example.test/c.webp").toManga(source)
        assertEquals("https://cdn.example.test/c.webp", ExtImages.originalCover(protocolRelative.coverUrl))
    }

    // ---- 4: al añadir a la Biblioteca ----
    @Test fun f04_addingToLibraryKeepsTheCover() = runBlocking {
        val m = listing()
        val workId = repository.setStatus(m, ReadingStatus.PLANNED, notify = false)
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
        // Cambiar el estado desde una ficha con otra portada (sin comprobar) no cambia la guardada.
        repository.setStatus(m.copy(coverUrl = ExtImages.cover(77, "https://lector.example.test/otra.jpg")), ReadingStatus.READING, notify = false)
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
        // Ni una sin portada.
        repository.setStatus(m.copy(coverUrl = null), ReadingStatus.PAUSED, notify = false)
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
    }

    // ---- 5: después de reiniciar Shiori (otra instancia sobre la misma base de datos) ----
    @Test fun f05_coverSurvivesARestartAndOffline() = runBlocking {
        val m = listing()
        val workId = repository.setStatus(m, ReadingStatus.READING, notify = false)
        val manager = ExtensionManager(context, ExtensionRepoClient(offlineHttp, json), offlineHttp).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        val restarted = MangaRepository(MangaDexApi(offlineHttp, json), db, ExtensionCatalog(manager))
        restarted.isOnline = { false }
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
        // Sin conexión (y sin la extensión cargada), la ficha usa lo guardado: con su portada.
        assertEquals(m.coverUrl, restarted.manga(workId).coverUrl)
    }

    // ---- 6: recuperación de obras que ya la habían perdido ----
    @Test fun f06_existingWorksRecoverTheirCover() = runBlocking {
        val good = ExtImages.cover(77, listingRaw)
        val placeholder = ExtImages.cover(77, "https://lector.example.test/img/lazy.gif")
        db.workDao().insertWork(WorkEntity("w:a", "Obra A", null, "ko", 1))
        db.libraryDao().upsert(LibraryEntity("w:a", "Obra A", null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = ExtIds.of(77, "/obra/a")))
        db.workDao().insertWork(WorkEntity("w:b", "Obra B", placeholder, "ko", 1))
        db.libraryDao().upsert(LibraryEntity("w:b", "Obra B", placeholder, "ko", ReadingStatus.READING.name, 1, 1, sourceId = ExtIds.of(77, "/obra/b")))
        assertFalse(CoverUrls.usable(placeholder))
        var searches = 0
        val sources = object : CoverSources {
            override suspend fun active(workId: String): CoverCandidate? = null // su ficha no trae portada válida
            override suspend fun activeAlternatives(workId: String) = listOf(CoverCandidate(good.replace("obra-a", workId.removePrefix("w:").let { "obra-$it" }), CoverOrigin.READ, "ext", "Fuente de prueba")).also { searches++ }
            override suspend fun mal(workId: String): CoverCandidate? = error("No debe llegar: ya hay una válida conocida")
            override suspend fun linked(workId: String) = emptyList<CoverCandidate>()
            override suspend fun mangaDex(workId: String, broad: Boolean) = emptyList<CoverCandidate>()
        }
        val resolver = CoverResolver(db, sources, verify = { CoverCheck.VALID })
        assertEquals(2, resolver.repairMissing(mapOf("w:a" to null, "w:b" to placeholder)))
        assertEquals(ExtImages.cover(77, "https://lector.example.test/uploads/obra-a.jpg"), db.libraryDao().get("w:a")!!.coverUrl)
        assertEquals(ExtImages.cover(77, "https://lector.example.test/uploads/obra-b.jpg"), db.libraryDao().get("w:b")!!.coverUrl)
        assertEquals(2, searches)
        // Una segunda pasada no vuelve a buscar (una vez por obra y sesión).
        assertEquals(0, resolver.repairMissing(mapOf("w:a" to null, "w:b" to placeholder)))
        assertEquals(2, searches)
    }

    // ---- 7: cambio de proveedor sin perder la portada ----
    @Test fun f07_changingProviderKeepsAValidCover() = runBlocking {
        val m = listing()
        val workId = repository.setStatus(m, ReadingStatus.READING, notify = false)
        val other = smanga("/otra/a", "Obra A", null).toManga(source.let {
            object : HttpSource() {
                override val name = "Otra fuente"
                override val lang = "es"
                override val baseUrl = "https://otra.example.test"
                override val supportsLatest = false
                override val id: Long = 78
            }
        })
        assertNull(other.coverUrl)
        assertTrue(repository.moveToSource(workId, other, notify = false))
        assertEquals(ExtIds.of(78, "/otra/a"), db.libraryDao().get(workId)!!.sourceId)
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
    }

    // ---- 8: sin conexión, con las portadas guardadas ----
    @Test fun f08_offlineNeverChangesStoredCovers() = runBlocking {
        val m = listing()
        val workId = repository.setStatus(m, ReadingStatus.READING, notify = false)
        val resolver = CoverResolver(db, object : CoverSources {
            override suspend fun active(workId: String): CoverCandidate? = error("sin red no se consulta")
            override suspend fun mal(workId: String): CoverCandidate? = error("sin red no se consulta")
            override suspend fun linked(workId: String) = emptyList<CoverCandidate>()
            override suspend fun mangaDex(workId: String, broad: Boolean) = emptyList<CoverCandidate>()
        }, verify = { CoverCheck.UNREACHABLE }, online = { false })
        assertEquals(CoverOutcome.KEPT, resolver.resolve(workId))
        assertEquals(null, resolver.reportBroken(workId, m.coverUrl!!, java.io.IOException("sin red")))
        assertEquals(m.coverUrl, db.libraryDao().get(workId)!!.coverUrl)
    }

    // ---- 9: las elegidas a mano no se tocan ----
    @Test fun f09_manualCoversAreKept() = runBlocking {
        val m = listing()
        val workId = repository.setStatus(m, ReadingStatus.READING, notify = false)
        val mine = "https://img.example.test/mia.jpg"
        repository.covers.choose(workId, CoverCandidate(mine, CoverOrigin.USER))
        repository.setStatus(m, ReadingStatus.PAUSED, notify = false)
        assertEquals(mine, db.libraryDao().get(workId)!!.coverUrl)
        val details = smanga("/obra/a", "Obra A", "https://lector.example.test/uploads/nueva.jpg").toManga(source, fallback = m)
        repository.setStatus(details, ReadingStatus.READING, notify = false)
        assertEquals(mine, db.libraryDao().get(workId)!!.coverUrl)
    }

    // ---- 10: sin consultas repetitivas ----
    @Test fun f10_noRepeatedLookups() = runBlocking {
        db.workDao().insertWork(WorkEntity("w:z", "Obra Z", null, "ko", 1))
        db.libraryDao().upsert(LibraryEntity("w:z", "Obra Z", null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = ExtIds.of(77, "/obra/z")))
        var calls = 0
        val resolver = CoverResolver(db, object : CoverSources {
            override suspend fun active(workId: String): CoverCandidate? { calls++; return null }
            override suspend fun activeAlternatives(workId: String): List<CoverCandidate> { calls++; return emptyList() }
            override suspend fun mal(workId: String): CoverCandidate? { calls++; return null }
            override suspend fun linked(workId: String): List<CoverCandidate> { calls++; return emptyList() }
            override suspend fun mangaDex(workId: String, broad: Boolean): List<CoverCandidate> { calls++; return emptyList() }
        }, verify = { CoverCheck.VALID })
        resolver.repairMissing(mapOf("w:z" to null))
        val first = calls
        assertEquals(5, first)
        repeat(3) { resolver.repairMissing(mapOf("w:z" to null)) }
        assertEquals(first, calls)
    }
}
