package com.mangamanhwa.app.data

import androidx.room.Room
import com.mangamanhwa.app.data.covers.CoverCandidate
import com.mangamanhwa.app.data.covers.CoverCheck
import com.mangamanhwa.app.data.covers.CoverCompat
import com.mangamanhwa.app.data.covers.CoverOrigin
import com.mangamanhwa.app.data.covers.CoverResolver
import com.mangamanhwa.app.data.covers.CoverSearch
import com.mangamanhwa.app.data.covers.CoverSources
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import com.mangamanhwa.app.ui.detail.coverNotice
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * M4.1 §6 (pruebas 14–16 de §13): portadas de MangaDex buscadas con todos los títulos de la obra (también sin
 * MyAnimeList), el selector distingue «no hay compatibles» de «no se pudo buscar», y la portada elegida a mano se
 * conserva. Datos ficticios; MangaDex simulado (sin red).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoversM41Test {
    private val context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private val mdByTitle = HashMap<String, String>()
    private val mdQueries = Collections.synchronizedList(mutableListOf<String>())
    private var mdMode = 200 // 200, 503 o -1 (sin conexión)

    private fun respond(request: okhttp3.Request, code: Int, body: String = "") = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message(if (code == 200) "OK" else "No")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        if (url.encodedPath == "/manga" && url.queryParameter("title") != null) {
            val t = url.queryParameter("title")!!
            mdQueries += t
            when (mdMode) {
                -1 -> throw java.net.UnknownHostException("sin red")
                503 -> return@addInterceptor respond(request, 503)
            }
            return@addInterceptor respond(request, 200, mdByTitle[t] ?: """{"result":"ok","data":[],"total":0}""")
        }
        respond(request, 404, "{}")
    }.build()

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val manager = ExtensionManager(context, ExtensionRepoClient(http, json), http).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(http, json), db, ExtensionCatalog(manager))
        repository.isOnline = { true }
    }

    @After fun tearDown() = db.close()

    private fun md(id: String, title: String, lang: String = "ko", malId: Int? = null, alts: List<String> = emptyList()) =
        "{\"id\":\"$id\",\"type\":\"manga\",\"attributes\":{\"title\":{\"en\":\"$title\"}," +
            "\"altTitles\":[${alts.joinToString(",") { "{\"ko\":\"$it\"}" }}],\"originalLanguage\":\"$lang\"" +
            (malId?.let { ",\"links\":{\"mal\":\"$it\"}" } ?: "") + "}," +
            "\"relationships\":[{\"id\":\"c-$id\",\"type\":\"cover_art\",\"attributes\":{\"fileName\":\"$id.jpg\"}}]}"

    private fun list(vararg items: String) = "{\"result\":\"ok\",\"data\":[${items.joinToString(",")}],\"total\":${items.size}}"

    /** Una obra de la Biblioteca leída en una extensión no instalada (su fuente no da portada) con un título español. */
    private suspend fun work(title: String, vararg others: String): String {
        val id = repository.works.ensure("ext:99:obra-${title.hashCode()}", title)
        db.libraryDao().upsert(LibraryEntity(id, title, null, "ko", ReadingStatus.READING.name, 1, 1, sourceId = "ext:99:obra-${title.hashCode()}"))
        db.workTitleDao().upsertAll(others.map { WorkTitleEntity(id, TitleQueries.norm(it), it, WorkTitleEntity.PROVIDER, 1) })
        return id
    }

    /** Prueba 14 y 15: sin MyAnimeList, la portada sale buscando por el título en inglés (no solo por el español). */
    @Test fun coverFoundByAlternativeTitleWithoutMal() = runBlocking {
        val id = work("La espada del rey caído", "Sword of the Fallen King")
        mdByTitle["Sword of the Fallen King"] = list(md("md-1", "Sword of the Fallen King"), md("md-2", "Sword of the Fallen King (Novel)"))
        val found = repository.covers.candidates(id)
        val mdCover = found.candidates.single { it.origin == CoverOrigin.MANGADEX }
        assertEquals("md-1", mdCover.ref)
        assertTrue(mdCover.note!!, mdCover.note!!.contains("idioma original"))
        assertTrue(found.problems.isEmpty())
        // Primero el título no español; el español también se consulta.
        assertEquals("Sword of the Fallen King", mdQueries.first())
        assertTrue("La espada del rey caído" in mdQueries)
    }

    @Test fun automaticAcceptsTitleAndLanguageButNotNovelsOrOtherWorks() {
        fun m(title: String, malId: Int?, lang: String = "ko") =
            Manga("md-$title", title, "https://uploads.mangadex.org/c/${title.hashCode()}.jpg", "", null, null, lang, emptyList(), emptyList(), malId = malId)
        val asian = setOf("ja", "ko", "zh")
        val norm = com.mangamanhwa.app.ui.explore.normalizeTitle("La espada del rey caído")
        val others = setOf(com.mangamanhwa.app.ui.explore.normalizeTitle("Sword of the Fallen King"))
        // Automático (no amplio) sin MyAnimeList: título alternativo + mismo idioma original.
        assertNotNull(CoverCompat.mangaDex(m("Sword of the Fallen King", null), null, norm, false, asian, others, "ko"))
        // Otro idioma original: no automático.
        assertNull(CoverCompat.mangaDex(m("Sword of the Fallen King", null, "ja"), null, norm, false, asian, others, "ko"))
        // La novela o una obra con otro número de MyAnimeList: nunca.
        assertNull(CoverCompat.mangaDex(m("Sword of the Fallen King (Novel)", null), null, norm, true, asian, others, "ko"))
        assertNull(CoverCompat.mangaDex(m("Sword of the Fallen King", 77), 76, norm, true, asian, others, "ko"))
    }

    /** El selector dice por qué no hay portadas: catálogo inaccesible o sin conexión no es «ninguna compatible». */
    @Test fun chooserTellsErrorsApartFromNothingFound() = runBlocking {
        val id = work("Obra sin portadas", "Coverless Work")
        val none = repository.covers.candidates(id)
        assertTrue(none.candidates.isEmpty())
        assertEquals("No hay portadas compatibles en las fuentes consultadas.", coverNotice(true, none))
        mdMode = 503
        val down = repository.covers.candidates(id)
        assertTrue(down.problems.toString(), down.problems.any { it.startsWith("MangaDex: catálogo inaccesible") })
        assertTrue(coverNotice(true, down)!!.contains("no se pudo buscar en todo"))
        mdMode = -1
        val offline = repository.covers.candidates(id)
        assertTrue(offline.problems.toString(), offline.problems.any { it == "MangaDex: error de conexión." })
        repository.isOnline = { false }
        assertEquals(listOf("Sin conexión: no se pudo buscar en las fuentes."), repository.covers.candidates(id).problems)
        assertEquals("No se pudo identificar la obra.", coverNotice(false, null))
        assertTrue(coverNotice(true, null)!!.contains("Volver a buscar portadas"))
    }

    /** Prueba 16: la elegida a mano se conserva aunque «Volver a buscar portadas» encuentre otras. */
    @Test fun manualCoverIsKept() = runBlocking {
        var mdCalls = 0
        val sources = object : CoverSources {
            override suspend fun active(workId: String): CoverCandidate? = null
            override suspend fun mal(workId: String): CoverCandidate? = null
            override suspend fun linked(workId: String): List<CoverCandidate> = emptyList()
            override suspend fun mangaDex(workId: String, broad: Boolean) = listOf(CoverCandidate("https://uploads.mangadex.org/otra.jpg", CoverOrigin.MANGADEX)).also { mdCalls++ }
            override suspend fun identityNote(workId: String) = "Identidad con MyAnimeList por confirmar"
        }
        val resolver = CoverResolver(db, sources, verify = { CoverCheck.VALID })
        val id = work("Obra elegida")
        resolver.choose(id, CoverCandidate("https://ejemplo.test/mia.jpg", CoverOrigin.READ))
        val wide: CoverSearch = resolver.candidates(id, wider = true)
        assertTrue(wide.candidates.any { it.url == "https://uploads.mangadex.org/otra.jpg" })
        assertTrue(wide.problems.contains("Identidad con MyAnimeList por confirmar"))
        assertEquals(com.mangamanhwa.app.data.covers.CoverOutcome.KEPT_MANUAL, resolver.resolve(id, force = true))
        assertEquals("https://ejemplo.test/mia.jpg", db.libraryDao().get(id)!!.coverUrl)
        assertTrue(resolver.isManual(id))
        assertEquals(1, mdCalls)
    }

    /**
     * M4.2 §8: «Volver a buscar portadas» recarga de verdad la ficha de la fuente (la normal no), con lo nuevo que traiga;
     * distingue «solo la actual» de «ninguna» y de «no se pudo recargar»; la elegida a mano no cambia.
     */
    @Test fun m42_widerSearchReloadsTheSourceAndKeepsTheManualCover() = runBlocking {
        val id = work("Obra con portada propia")
        var refreshed = 0
        var fresh: String? = null
        var refreshFails = false
        val sources = object : CoverSources {
            override suspend fun active(workId: String) = fresh?.let { CoverCandidate(it, CoverOrigin.READ, "ext:99:x") }
            override suspend fun mal(workId: String): CoverCandidate? = null
            override suspend fun linked(workId: String) = emptyList<CoverCandidate>()
            override suspend fun mangaDex(workId: String, broad: Boolean) = emptyList<CoverCandidate>()
            override suspend fun refresh(workId: String) {
                refreshed++
                if (refreshFails) throw java.net.SocketTimeoutException("sin respuesta")
                fresh = "https://example.org/nueva.jpg"
            }
        }
        val resolver = CoverResolver(db, sources, { CoverCheck.VALID })
        resolver.choose(id, CoverCandidate("https://example.org/mia.jpg", CoverOrigin.READ))
        // La búsqueda normal no recarga nada: solo está la elegida.
        val normal = resolver.candidates(id)
        assertEquals(0, refreshed)
        assertEquals(listOf("https://example.org/mia.jpg"), normal.candidates.map { it.url })
        assertTrue(coverNotice(true, normal)!!, coverNotice(true, normal)!!.startsWith("No hay otras portadas compatibles: solo la actual."))
        assertTrue(coverNotice(true, normal)!!.contains("se conserva"))
        // La amplia recarga la ficha una vez y ofrece la portada nueva, sin cambiar la elegida.
        val wide = resolver.candidates(id, wider = true)
        assertEquals(1, refreshed)
        assertTrue(wide.candidates.any { it.url == "https://example.org/nueva.jpg" })
        assertEquals("https://example.org/mia.jpg", db.coverDao().get(id)!!.url)
        assertTrue(db.coverDao().get(id)!!.manual)
        // Si no se pudo recargar, se dice (no es «no hay portadas»).
        refreshFails = true
        val failed = resolver.candidates(id, wider = true)
        assertTrue(failed.problems.any { it.startsWith("Ficha de la fuente de lectura") })
        assertTrue(coverNotice(true, failed)!!.contains("Ficha de la fuente de lectura"))
    }
}
