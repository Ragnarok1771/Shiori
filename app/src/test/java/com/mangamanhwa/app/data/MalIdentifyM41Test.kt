package com.mangamanhwa.app.data

import android.content.Context
import androidx.room.Room
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.extensions.toManga
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.mal.AltTitleParser
import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalIdentifier
import com.mangamanhwa.app.data.mal.MalIdentifyEntity
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.meta.MangaUpdatesApi
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.works.TitleQueries
import com.mangamanhwa.app.data.works.WorkTitleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * M4.1 §2 y §13 (1–12): el motor nuevo de identificación con MyAnimeList, de principio a fin (obra de la Biblioteca →
 * títulos reunidos → puentes MangaDex/MangaUpdates → MyAnimeList → estado guardado). MyAnimeList, MangaDex y
 * MangaUpdates están simulados (sin red); la base de datos es real (en memoria). El caso de la revisión en el teléfono
 * aparece solo como datos de ejemplo: la app no tiene ninguna excepción por título.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalIdentifyM41Test {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase

    /** Lo que se intentó cambiar en la lista de MyAnimeList (debe quedar vacío). */
    private val patches = Collections.synchronizedList(mutableListOf<String>())
    private val searches = Collections.synchronizedList(mutableListOf<String>())
    private val searchByQuery = HashMap<String, String>()
    private val byId = HashMap<Int, String>()
    private var onSearch: (() -> Unit)? = null
    private var searchCode = 200
    private val mdByTitle = HashMap<String, String>()
    private val mdById = HashMap<String, String>()
    private val mdQueries = Collections.synchronizedList(mutableListOf<String>())
    private var mdDown = false
    /** Si no es null, MangaDex falla con este mensaje (como hacen las fuentes con direcciones y cabeceras). */
    private var mdError: String? = null
    private val muByTitle = HashMap<String, String>()
    private val muSeries = HashMap<Long, String>()
    private val muQueries = Collections.synchronizedList(mutableListOf<String>())

    private fun respond(request: okhttp3.Request, code: Int, body: String = "") = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message(if (code == 200) "OK" else "No")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        val path = url.encodedPath
        if (url.host == "mu.test") {
            return@addInterceptor when {
                path.endsWith("/series/search") -> {
                    val buffer = okio.Buffer().also { request.body!!.writeTo(it) }
                    val q = json.parseToJsonElement(buffer.readUtf8()).let { (it as kotlinx.serialization.json.JsonObject)["search"].toString().trim('"') }
                    muQueries += q
                    respond(request, 200, muByTitle[q] ?: """{"results":[]}""")
                }
                else -> muSeries[path.substringAfterLast('/').toLong()]?.let { respond(request, 200, it) } ?: respond(request, 404)
            }
        }
        val body = when {
            request.method != "GET" -> {
                patches += "${request.method} $path"
                "{}"
            }
            path.endsWith("/users/@me/mangalist") -> """{"data":[]}"""
            path.endsWith("/users/@me") -> """{"id":1,"name":"lector"}"""
            path == "/manga" && url.queryParameter("title") != null -> {
                val t = url.queryParameter("title")!!
                mdQueries += t
                if (mdDown) return@addInterceptor respond(request, 503)
                mdError?.let { throw java.io.IOException(it) }
                mdByTitle[t] ?: """{"result":"ok","data":[],"total":0}"""
            }
            // La ficha de la fuente (MangaDex): la que dé la prueba o, si no, una mínima sin otros títulos.
            path.startsWith("/manga/") -> path.removePrefix("/manga/").let { id ->
                mdById[id] ?: "{\"result\":\"ok\",\"data\":${mdManga(id, "La ficha de la obra $id", emptyList())}}"
            }
            path.endsWith("/v2/manga") && searchCode != 200 -> return@addInterceptor respond(request, searchCode)
            path.endsWith("/v2/manga") -> {
                val q = url.queryParameter("q").orEmpty()
                searches += q
                onSearch?.invoke()
                searchByQuery[q] ?: """{"data":[]}"""
            }
            Regex(".*/v2/manga/(\\d+)$").matches(path) -> byId[url.pathSegments.last().toInt()] ?: return@addInterceptor respond(request, 404, "{}")
            else -> return@addInterceptor respond(request, 503)
        }
        respond(request, 200, body)
    }.build()

    private lateinit var repository: MangaRepository
    private lateinit var mal: MalClient
    private lateinit var sync: MalSync

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit()
            .putString("access", "a").putString("refresh", "r").putString("user", "lector")
            .putLong("expires", System.currentTimeMillis() + 3_600_000).commit()
        val manager = ExtensionManager(context, ExtensionRepoClient(http, json), http).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(http, json), db, ExtensionCatalog(manager))
        repository.isOnline = { true }
        mal = MalClient(context, http, FakeTokenCipher())
        sync = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
    }

    @After fun tearDown() {
        db.close()
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ---- ayudas ----

    private fun node(id: Int, title: String, type: String = "manhwa", en: String? = null, ja: String? = null, synonyms: List<String> = emptyList()): String {
        val alt = "{\"synonyms\":[${synonyms.joinToString(",") { "\"$it\"" }}]" + (en?.let { ",\"en\":\"$it\"" } ?: "") + (ja?.let { ",\"ja\":\"$it\"" } ?: "") + "}"
        return "{\"id\":$id,\"title\":\"$title\",\"media_type\":\"$type\",\"alternative_titles\":$alt,\"authors\":[]}"
    }

    private fun page(vararg nodes: String) = "{\"data\":[${nodes.joinToString(",") { "{\"node\":$it}" }}]}"

    /** Una ficha de MangaDex (la fuente de lectura de la obra): título, otros títulos y, si se da, su número de MyAnimeList. */
    private fun mdManga(id: String, title: String, alts: List<Pair<String, String>>, lang: String = "ko", malId: Int? = null) =
        "{\"id\":\"$id\",\"type\":\"manga\",\"attributes\":{\"title\":{\"en\":\"$title\"}," +
            "\"altTitles\":[${alts.joinToString(",") { (l, t) -> "{\"$l\":\"$t\"}" }}],\"originalLanguage\":\"$lang\"" +
            (malId?.let { ",\"links\":{\"mal\":\"$it\"}" } ?: "") + "},\"relationships\":[]}"

    private suspend fun add(ref: String, title: String, lang: String = "ko"): String {
        val workId = repository.works.ensure(ref, title)
        db.libraryDao().upsert(LibraryEntity(workId, title, null, lang, ReadingStatus.READING.name, 1, 1, sourceId = ref))
        return workId
    }

    private suspend fun titles(workId: String, vararg t: String) =
        db.workTitleDao().upsertAll(t.map { WorkTitleEntity(workId, TitleQueries.norm(it), it, WorkTitleEntity.PROVIDER, 1) })

    private suspend fun malOf(workId: String) = repository.works.malRef(workId)

    private suspend fun awaitReview() = withTimeout(60_000) {
        while (!sync.linkReview.value.finished) delay(20)
        sync.linkReview.value
    }

    private val hero = "El héroe de nivel legendario prodigio de la academia"
    private val heroEn = "The Legendary Hero Is an Academy Honors Student"

    // ---- 1. Español → inglés (el caso de la revisión en el teléfono, como datos de ejemplo) ----

    /** Solo la ficha completa de la fuente trae el nombre en inglés; MyAnimeList no conoce el título en español. */
    @Test fun t01_spanishTitleIsBridgedByTheFullSourceSheet() = runBlocking {
        val w = add("md-h1", hero)
        mdById["md-h1"] = "{\"result\":\"ok\",\"data\":${mdManga("md-h1", hero, listOf("en" to heroEn, "ko" to "전설급 영웅은 아카데미 우등생"))}}"
        searchByQuery[heroEn] = page(node(177451, "Densetsu-kyuu Eiyuu wa Academy Yuutousei", en = heroEn))
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(177451, malOf(w))
        // El inglés se consulta antes que el español (MyAnimeList casi nunca tiene los títulos traducidos).
        assertEquals(heroEn, searches.first())
        assertFalse(searches.contains(hero))
        // El diagnóstico dice de dónde salió cada título y qué se consultó (sin datos de la cuenta).
        val text = out.diagnostic!!.toText(hero, out.status)
        assertTrue(text, text.contains(heroEn) && text.contains("MyAnimeList"))
        assertFalse(text, text.contains("access") || text.contains("lector"))
    }

    /** Sin ficha de la fuente: MangaDex, buscando en español, da su número de MyAnimeList. */
    @Test fun t01b_spanishTitleIsBridgedByMangaDexNumber() = runBlocking {
        val w = add("md-h2", hero)
        mdByTitle[hero] = "{\"result\":\"ok\",\"data\":[${mdManga("md-x", heroEn, listOf("es-la" to hero), malId = 177451)}],\"total\":1}"
        byId[177451] = node(177451, "Densetsu-kyuu Eiyuu wa Academy Yuutousei", en = heroEn)
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(177451, malOf(w))
        assertTrue(searches.isEmpty())
    }

    // ---- 2–5. Coreano, japonés, chino y romanizado (como otro título de la obra) ----

    private suspend fun linksBy(ref: String, alt: String, id: Int, lang: String) {
        val w = add(ref, "Título traducido de la obra $ref", lang)
        titles(w, alt)
        searchByQuery[alt] = page(node(id, "Main $id", type = if (lang == "ja") "manga" else if (lang == "zh") "manhua" else "manhwa", ja = alt))
        val out = sync.identifier.identify(w)
        assertEquals("$alt: ${out.message}", IdStatus.LINKED, out.status)
        assertEquals(id, malOf(w))
    }

    @Test fun t02_korean() = runBlocking { linksBy("k2", "전설급 영웅", 9002, "ko") }

    @Test fun t03_japanese() = runBlocking { linksBy("k3", "転生した英雄", 9003, "ja") }

    @Test fun t04_chinese() = runBlocking { linksBy("k4", "传说级英雄", 9004, "zh") }

    @Test fun t05_romanized() = runBlocking {
        val w = add("k5", "La espada del rey caído")
        titles(w, "Ochita Ou no Ken")
        searchByQuery["Ochita Ou no Ken"] = page(node(9005, "Ochita Ou no Ken"))
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w).status)
        assertEquals(9005, malOf(w))
        assertEquals("Ochita Ou no Ken", searches.first())
    }

    // ---- 6. La coincidencia está en el quinto título (M4 solo probaba 4) ----

    @Test fun t06_matchAfterTheFourthTitle() = runBlocking {
        val w = add("k6", "Cuarto Intento de Prueba")
        titles(w, "Alpha Wrong", "Beta Wrong", "Gamma Wrong", "Delta Wrong", "Epsilon Right")
        searchByQuery["Epsilon Right"] = page(node(9006, "Epsilon Right"))
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(9006, malOf(w))
        assertTrue(searches.indexOf("Epsilon Right") >= 4)
    }

    // ---- 7. Un resultado de búsqueda en caché no es la ficha completa ----

    @Test fun t07_searchStubIsNotTheFullSheet() = runBlocking {
        val ref = "ext:123:/obra/1"
        val stub = Manga(id = ref, title = hero, coverUrl = null, description = "", status = null, year = null, originalLanguage = "ko", genres = emptyList(), authors = emptyList(), sourceName = "Fuente de prueba")
        val catalog = repository.extensions
        val cacheField = ExtensionCatalog::class.java.getDeclaredField("mangaCache").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (cacheField.get(catalog) as MutableMap<String, Manga>)[ref] = stub
        // Un resultado de búsqueda no cuenta como ficha (no trae la descripción con los nombres alternativos)…
        assertEquals(stub, repository.cachedManga(ref))
        assertNull(repository.cachedDetails(ref))
        // …así que la identificación intenta leer la ficha completa; si la fuente no puede, la búsqueda queda
        // incompleta (se vuelve a intentar), nunca «sin coincidencias» durante una semana.
        val w = add(ref, hero)
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.INCOMPLETE, out.status)
        assertTrue(out.diagnostic!!.notes.any { it.startsWith("No se pudo leer la ficha completa") })
        // Con la ficha completa en caché sí cuenta.
        val loaded = ExtensionCatalog::class.java.getDeclaredField("detailsLoaded").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (loaded.get(catalog) as MutableMap<String, Boolean>)[ref] = true
        assertEquals(stub, repository.cachedDetails(ref))
    }

    /** Los nombres alternativos de la descripción (formato de las webs en español), sin partir títulos con coma. */
    @Test fun t07b_altTitlesFromDescriptions() {
        val desc = "Sinopsis de la obra.\n\nNombres alternativos: 전설급 영웅은 아카데미 우등생, $heroEn, 転生した英雄はアカデミーの優等生"
        assertEquals(listOf("전설급 영웅은 아카데미 우등생", heroEn, "転生した英雄はアカデミーの優等生"), AltTitleParser.fromDescription(desc))
        // Una coma que forma parte del título no lo parte.
        assertEquals(listOf("Love, Death and Robots"), AltTitleParser.fromDescription("Nombres alternativos: Love, Death and Robots"))
        // La etiqueta sola en su línea y los nombres debajo.
        assertEquals(listOf("Ochita Ou no Ken", "落ちた王の剣"), AltTitleParser.fromDescription("Títulos alternativos:\nOchita Ou no Ken\n落ちた王の剣\n\nOtra cosa"))
    }

    // ---- 8. Búsqueda parcial y error de red: sigue por donde iba ----

    @Test fun t08_partialSearchThenNetworkErrorResumes() = runBlocking {
        val w = add("k8", "Obra Con Muchos Nombres")
        titles(w, "Name One", "Name Two", "Name Three", "Name Four")
        onSearch = { if (searches.size == 2) searchCode = 503 }
        val first = sync.identifier.identify(w)
        assertEquals(first.message, IdStatus.ERROR, first.status)
        val saved = db.malIdentifyDao().get(w)!!
        assertEquals(IdStatus.ERROR, saved.statusOf)
        assertEquals(2, saved.queriedKeys.count { it.startsWith("mal:") })
        // Se recupera la conexión: el siguiente intento no repite las dos primeras consultas.
        searchCode = 200
        onSearch = null
        // Los títulos guardados se consultan por orden alfabético: «Name Two» es el último.
        searchByQuery["Name Two"] = page(node(9008, "Name Two"))
        val done = searches.toList()
        val second = sync.identifier.identify(w, force = true)
        assertEquals("$searches ${second.message}", IdStatus.LINKED, second.status)
        assertTrue(searches.drop(done.size).none { it in done })
        assertEquals(9008, malOf(w))
    }

    @Test fun t08b_rateLimitIsItsOwnStatus() = runBlocking {
        val w = add("k8b", "Obra Limitada")
        searchCode = 429
        val out = sync.identifier.identify(w)
        assertEquals(IdStatus.RATE_LIMITED, out.status)
        assertEquals(IdStatus.RATE_LIMITED, db.malIdentifyDao().get(w)!!.statusOf)
    }

    // ---- 9. Ausente (búsqueda completa) frente a incompleta ----

    @Test fun t09_absentVersusIncomplete() = runBlocking {
        // Todos los títulos consultados sin resultado: «sin coincidencias» (búsqueda completa).
        val a = add("k9a", "Nothing Here")
        assertEquals(IdStatus.NOT_FOUND, sync.identifier.identify(a).status)
        assertTrue(db.malIdentifyDao().get(a)!!.diagnosis!!.pending.isEmpty())
        // Más títulos de los que caben en un intento automático: «incompleta», con lo que falta.
        val b = add("k9b", "Many Names Zero")
        titles(b, *(1..9).map { "Many Names $it" }.toTypedArray())
        val out = sync.identifier.identify(b)
        assertEquals(out.message, IdStatus.INCOMPLETE, out.status)
        assertTrue(out.diagnostic!!.pending.isNotEmpty())
        // Los siguientes intentos (pedidos por ti) siguen por los pendientes (MyAnimeList, y desde M4.2 también
        // MangaDex y MangaUpdates) sin repetir consultas, y terminan: solo entonces «sin coincidencias».
        var status = IdStatus.INCOMPLETE
        var attempts = 0
        while (status == IdStatus.INCOMPLETE && attempts < 4) { status = sync.identifier.identify(b, force = true).status; attempts++ }
        assertEquals(IdStatus.NOT_FOUND, status)
        assertEquals(10, searches.count { it.startsWith("Many Names") })
        assertEquals(mdQueries.size, mdQueries.toSet().size)
    }

    /** Lo guardado por el motor de M4 como «no encontrada» no se respeta: pudo no probar todos los títulos. */
    @Test fun t09b_oldNegativesAreInvalidated() = runBlocking {
        val w = add("k9c", "Old Negative")
        searchByQuery["Old Negative"] = page(node(9009, "Old Negative"))
        db.malIdentifyDao().upsert(MalIdentifyEntity(w, IdStatus.NOT_FOUND.name, checkedAt = System.currentTimeMillis(), engine = 0))
        val out = sync.identifier.identify(w)
        assertFalse(out.cached)
        assertEquals(IdStatus.LINKED, out.status)
    }

    @Test fun t09c_mangaDexDownLeavesItIncomplete() = runBlocking {
        val w = add("k9d", hero)
        mdDown = true
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.INCOMPLETE, out.status)
    }

    /** MangaUpdates da los nombres en otros idiomas cuando MangaDex no la conoce. */
    @Test fun t09d_mangaUpdatesBridge() = runBlocking {
        repository.mangaUpdates = MangaUpdatesApi(http, json, "https://mu.test/v1")
        val w = add("k9e", hero)
        muByTitle[hero] = """{"results":[{"hit_title":"$hero","record":{"series_id":77,"title":"$heroEn","type":"Manhwa","year":"2023"}}]}"""
        muSeries[77] = """{"series_id":77,"title":"$heroEn","type":"Manhwa","associated":[{"title":"$hero"},{"title":"전설급 영웅은 아카데미 우등생"}],"authors":[]}"""
        searchByQuery[heroEn] = page(node(177451, "Densetsu-kyuu Eiyuu wa Academy Yuutousei", en = heroEn))
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(177451, malOf(w))
        assertEquals(listOf(hero), muQueries.toList())
    }

    /** Solo títulos en español y ningún catálogo los relaciona: «información insuficiente», no «sin coincidencias». */
    @Test fun t09e_insufficient() = runBlocking {
        val w = add("k9f", "La espada del rey caído en la niebla")
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.INSUFFICIENT, out.status)
    }

    // ---- 10. Conflicto de números ----

    @Test fun t10_conflictChangesNothing() = runBlocking {
        val a = add("k10a", "Tower Conflict")
        repository.works.attach(a, MalIds.of(9010), prefer = true)
        val b = add("k10b", "Tower Conflict Again")
        titles(b, "Tower Conflict")
        searchByQuery["Tower Conflict"] = page(node(9010, "Tower Conflict"))
        val out = sync.identifier.identify(b)
        assertEquals(out.message, IdStatus.CONFLICT, out.status)
        assertTrue(out.message, out.message.contains("Tower Conflict") && out.message.contains("9010"))
        assertEquals(9010, malOf(a))
        assertNull(malOf(b))
        assertTrue(db.workTitleDao().of(b).none { it.kind == WorkTitleEntity.MAL })
        // Vincular a mano ese número también avisa sin cambiar nada (la otra obra sigue en la Biblioteca).
        try {
            sync.link("k10b", com.mangamanhwa.app.data.mal.MalEntry(9010, "Tower Conflict", emptyList(), null, 0))
            fail("Debía avisar del conflicto")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("9010"))
        }
        assertEquals(9010, malOf(a))
        assertNull(db.malLinkDao().get(b)?.takeIf { it.malId == 9010 })
        // Si la otra obra ya no está en la Biblioteca, elegirlo a mano lo pasa a esta.
        db.libraryDao().delete(a)
        sync.link("k10b", com.mangamanhwa.app.data.mal.MalEntry(9010, "Tower Conflict", emptyList(), null, 0))
        assertEquals(9010, malOf(b))
    }

    // ---- 11. Vinculaciones manuales conservadas ----

    @Test fun t11_manualLinksAreKept() = runBlocking {
        val w = add("k11", "Manual Pick")
        sync.link("k11", com.mangamanhwa.app.data.mal.MalEntry(9011, "Manual Pick (elegida)", emptyList(), null, 0))
        searchByQuery["Manual Pick"] = page(node(9999, "Manual Pick"))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(out.alreadyLinked)
        assertEquals(9011, malOf(w))
        assertTrue(searches.isEmpty())
    }

    // ---- 12. Revisión global: 155 obras, 41 sin vincular (datos ficticios) ----

    @Test fun t12_globalReview155With41Unlinked() = runBlocking {
        repeat(114) { i ->
            val w = add("ok$i", "Linked Work $i")
            repository.works.attach(w, MalIds.of(20_000 + i), prefer = true)
        }
        // 41 sin vincular: 25 con el nombre en inglés en su ficha, 10 solo en español, 6 que MyAnimeList no tiene.
        repeat(25) { i ->
            val w = add("en$i", "Obra de la biblioteca número $i")
            titles(w, "English Name $i")
            searchByQuery["English Name $i"] = page(node(30_000 + i, "English Name $i"))
        }
        repeat(10) { i -> add("es$i", "La obra solo en español de la casa $i") }
        repeat(6) { i -> add("no$i", "Unknown Work $i") }
        assertTrue(sync.startReview())
        val r = awaitReview()
        assertNull(r.stopped)
        assertEquals(155, r.libraryTotal)
        assertEquals(41, r.total)
        assertEquals(41, r.done)
        assertEquals(25, r.linked.size)
        assertEquals(10, r.insufficient.size)
        assertEquals(6, r.notFound.size)
        assertTrue(r.errors.isEmpty() && r.incomplete.isEmpty() && r.conflicts.isEmpty())
        // Las 114 ya vinculadas no se tocan; nada se envía a la lista de MyAnimeList.
        assertEquals(20_000, malOf(repository.works.workIdOf("ok0")!!))
        assertTrue(patches.toString(), patches.isEmpty())
        assertEquals(MalIdentifier.ENGINE, db.malIdentifyDao().get(repository.works.workIdOf("no0")!!)!!.engine)
    }

    // ---- §4. Diagnóstico por obra y global, sin datos de la cuenta ----

    @Test fun t13_diagnosisPerWorkAndGlobalWithoutAccountData() = runBlocking {
        val w = add("k13", hero)
        titles(w, heroEn)
        sync.identifier.identify(w)
        val one = sync.diagnosis("k13")
        assertTrue(one, one.contains(hero) && one.contains(heroEn) && one.contains("Consultas"))
        val linked = add("k13b", "Linked One")
        repository.works.attach(linked, MalIds.of(1313), prefer = true)
        add("k13c", "Never Searched")
        val all = sync.globalDiagnosis()
        assertTrue(all, all.contains("Obras en la Biblioteca: 3") && all.contains("Vinculadas: 1") && all.contains("Sin buscar todavía: 1"))
        for (text in listOf(one, all)) {
            assertFalse(text, text.contains("lector") || text.contains("access") || text.contains("refresh") || text.contains("@"))
        }
    }

    /** Revisión de código M4.1: un error con dirección, cookie o correo no llega al diagnóstico que se copia. */
    @Test fun t13b_errorMessagesAreCleanedInTheDiagnosis() = runBlocking {
        val w = add("k13d", hero)
        mdError = "GET https://md.test/manga?title=x&user=yo Cookie: cf_clearance=SECRETO123 de lector@correo.test"
        sync.identifier.identify(w)
        for (text in listOf(sync.diagnosis("k13d"), sync.globalDiagnosis())) {
            assertFalse(text, text.contains("SECRETO123") || text.contains("user=yo") || text.contains("@correo"))
        }
        assertTrue(sync.diagnosis("k13d"), sync.diagnosis("k13d").contains("MangaDex"))
    }

    /** Revisión de código M4.1: al reanudar una búsqueda, lo que dio MangaDex (número de MyAnimeList) no se pierde. */
    @Test fun t08c_resumeKeepsWhatMangaDexGave() = runBlocking {
        val w = add("k8c", hero)
        mdByTitle[hero] = "{\"result\":\"ok\",\"data\":[${mdManga("md-y", heroEn, listOf("es-la" to hero), malId = 177452)}],\"total\":1}"
        searchCode = 429
        val first = sync.identifier.identify(w)
        assertTrue(first.message, first.status.unfinished)
        assertEquals(null, malOf(w))
        searchCode = 200
        byId[177452] = node(177452, "Densetsu-kyuu Eiyuu", en = heroEn)
        val second = sync.identifier.identify(w, force = true)
        assertEquals(second.message, IdStatus.LINKED, second.status)
        assertEquals(177452, malOf(w))
    }

    /** Revisión de código M4.2: una consulta de puente sin resultado no se repite en el tercer intento (ni en los siguientes). */
    @Test fun m42_resumeKeepsBridgeMissesOnEveryAttempt() = runBlocking {
        val w = add("k8d", "Bridge Miss Kept")
        searchCode = 429
        val bridged = (1..3).map {
            val o = sync.identifier.identify(w, force = true)
            assertTrue(o.message, o.status.unfinished)
            o.diagnostic!!.queries.count { it.service == "MangaDex" }
        }
        // Solo el primer intento consulta MangaDex; el segundo y el tercero siguen por donde iba.
        assertTrue(bridged.toString(), bridged[0] > 0)
        assertEquals(bridged.toString(), listOf(0, 0), bridged.drop(1))
    }

    // ---- M4.2 §1.6 y §1.7: un solo criterio de «vinculada» y conflictos con obras quitadas ----

    /** El botón, la revisión y el diagnóstico global cuentan igual; las cifras suman el total; lo inequívoco se repara. */
    @Test fun m42_countsAgreeEverywhereAndRepairUnambiguous() = runBlocking {
        val account = mal.accountId()
        val a = add("q1", "Counted By Ref")
        repository.works.attach(a, MalIds.of(4201), prefer = true)
        val b = add("q2", "Counted By Account")
        db.malLinkDao().upsert(com.mangamanhwa.app.data.mal.MalLinkEntity(b, 4202, "Counted By Account", 0, 1, account = account))
        add("q3", "Never Searched")
        val counts = sync.observeLinkCounts().first()
        assertEquals(3, counts.total)
        assertEquals(2, counts.linked)
        assertEquals(1, counts.unlinked)
        val global = sync.globalDiagnosis()
        assertTrue(global, global.contains("Vinculadas: 2"))
        assertTrue(global, global.contains("Sin buscar todavía: 1"))
        assertTrue(global, global.contains("(Suma: 3 de 3)"))
        // La revisión repara el vínculo sin referencia (nadie más tiene ese número) y solo revisa la que falta.
        assertTrue(sync.startReview())
        val r = awaitReview()
        assertEquals(1, r.repaired)
        assertEquals(1, r.total)
        assertEquals(4202, malOf(b))
        assertTrue(patches.isEmpty())
    }

    /** El número es de una obra quitada: nada cambia solo; pasar la vinculación pide confirmación y no toca MyAnimeList. */
    @Test fun m42_conflictWithRemovedWorkIsResolvedOnlyWhenAsked() = runBlocking {
        val old = add("q4", "Removed Holder")
        repository.works.attach(old, MalIds.of(4204), prefer = true)
        db.malLinkDao().upsert(com.mangamanhwa.app.data.mal.MalLinkEntity(old, 4204, "Removed Holder", 3, 1, account = mal.accountId()))
        db.libraryDao().delete(old)
        val now = add("q5", "Removed Holder Again")
        titles(now, "Removed Holder")
        searchByQuery["Removed Holder"] = page(node(4204, "Removed Holder"))
        byId[4204] = node(4204, "Removed Holder")
        val out = sync.identifier.identify(now)
        assertEquals(out.message, IdStatus.CONFLICT, out.status)
        assertTrue(out.message, out.message.contains("quitada"))
        assertEquals(4204, malOf(old))
        val c = sync.conflict(now)!!
        assertEquals(old, c.otherWorkId)
        assertFalse(c.otherInLibrary)
        assertEquals("q4", c.otherRef)
        // Lo confirmas: pasa a esta obra; la otra solo pierde ese número; nada se envía a MyAnimeList.
        assertTrue(sync.moveLink(now))
        assertEquals(4204, malOf(now))
        assertNull(malOf(old))
        assertEquals(0, db.malLinkDao().get(old)!!.malId)
        assertEquals(4204, db.malLinkDao().get(now)!!.malId)
        assertNull(sync.conflict(now))
        assertTrue(patches.toString(), patches.isEmpty())
        // Revisión de código M4.2: el estado local cuenta como ya sincronizado (no se enviará después como cambio
        // tuyo) y la otra obra deja de contar como vinculada (no se le vuelve a proponer ese número).
        assertEquals(ReadingStatus.READING.name, db.malLinkDao().get(now)!!.syncedStatus)
        val other = db.malIdentifyDao().get(old)!!
        assertEquals(IdStatus.NOT_FOUND.name, other.status)
        assertTrue(4204 in other.rejectedIds)
    }

    // ---- M4.2 §2: identificación real de principio a fin, desde descripciones con formatos reales ----

    /** Una extensión web cualquiera (la ficha se construye como en la app: SManga → Manga, con su descripción). */
    private val webSource = object : eu.kanade.tachiyomi.source.online.HttpSource() {
        override val name = "Web de prueba"
        override val lang = "es"
        override val baseUrl = "https://lector.example.test"
        override val supportsLatest = false
        override val id: Long = 4242
    }

    @Suppress("UNCHECKED_CAST")
    private fun catalogMap(field: String) =
        ExtensionCatalog::class.java.getDeclaredField(field).apply { isAccessible = true }.get(repository.extensions) as MutableMap<String, Any>

    /** Abre la ficha de la obra: la extensión da título, autor y descripción; la app extrae los nombres. */
    private fun openSheet(path: String, title: String, description: String, author: String? = null): String {
        val manga = eu.kanade.tachiyomi.source.model.SManga.create().also {
            it.url = path
            it.title = title
            it.description = description
            it.author = author
        }.toManga(webSource)
        catalogMap("mangaCache")[manga.id] = manga
        catalogMap("detailsLoaded")[manga.id] = true
        return manga.id
    }

    /** Se cierra la app: ni la ficha en memoria ni las búsquedas recientes sobreviven. */
    private fun restart() {
        catalogMap("mangaCache").clear()
        catalogMap("detailsLoaded").clear()
        sync = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
    }

    private fun malNode(id: Int, title: String, type: String = "manhwa", en: String? = null, ja: String? = null, author: String? = null): String {
        val alt = "{\"synonyms\":[]" + (en?.let { ",\"en\":\"$it\"" } ?: "") + (ja?.let { ",\"ja\":\"$it\"" } ?: "") + "}"
        val authors = author?.split(' ')?.let { (f, l) -> "[{\"node\":{\"id\":1,\"first_name\":\"$f\",\"last_name\":\"$l\"},\"role\":\"Story\"}]" } ?: "[]"
        return "{\"id\":$id,\"title\":\"$title\",\"media_type\":\"$type\",\"alternative_titles\":$alt,\"authors\":$authors}"
    }

    private enum class Want { LINK, PENDING, DISCARD }

    /** Un caso: la obra con su título en español y la ficha de la web; qué hay en MyAnimeList; qué debe pasar. */
    private class Case(
        val key: String, val spanish: String, val description: String, val want: Want, val malId: Int? = null,
        val author: String? = null, val lang: String = "ko", val mal: Map<String, String> = emptyMap(),
    )

    private fun control() = listOf(
        // Madara: lista con comas, coreano + inglés + romanizado.
        Case("c1", "El jardín del hechicero", "Un mago retirado cuida su jardín.\n\nNombres alternativos: 마법사의 정원, The Sorcerer's Garden, Mabeopsaui Jeongwon", Want.LINK, 50001,
            mal = mapOf("The Sorcerer's Garden" to page(malNode(50001, "Mabeopsaui Jeongwon", en = "The Sorcerer's Garden")))),
        // Lista por idiomas bajo una etiqueta sin dos puntos.
        Case("c2", "La última archimaga", "Sinopsis breve.\nNombres alternativos\nInglés: The Final Archmage\nCoreano: 마지막 대마법사", Want.LINK, 50002,
            mal = mapOf("The Final Archmage" to page(malNode(50002, "Majimak Daemabeopsa", en = "The Final Archmage")))),
        // Homónimos: dos con el mismo título; los autores deciden.
        Case("c3", "El caballero de hierro", "Historia.\nAlternative Titles\n- Iron Knight\n- 철의 기사", Want.LINK, 50004, author = "Han Seojin",
            mal = mapOf("Iron Knight" to page(malNode(50003, "Iron Knight", author = "Park Minho"), malNode(50004, "Iron Knight", author = "Han Seojin")))),
        // Novela con el mismo título: no es la obra que se lee.
        Case("c4", "Crónicas del mar de cenizas", "Resumen.\nOtros nombres: Ashen Sea Chronicles", Want.DISCARD,
            mal = mapOf("Ashen Sea Chronicles" to page(malNode(50005, "Ashen Sea Chronicles", type = "light_novel")))),
        // Obra que no está en MyAnimeList (solo resultados de otras).
        Case("c5", "La posada de los gatos", "Resumen.\nTítulos alternativos: Cat Inn Diaries", Want.DISCARD,
            mal = mapOf("Cat Inn Diaries" to page(malNode(50006, "Cat Island Diaries"), malNode(50007, "Inn of Cats Returns")))),
        // Homónimos sin autores: no se elige sola.
        Case("c6", "Torre azul", "Resumen.\nAlternative Name: Blue Tower", Want.PENDING,
            mal = mapOf("Blue Tower" to page(malNode(50008, "Blue Tower"), malNode(50009, "Blue Tower")))),
        // Japonés: solo una línea con el nombre original, sin etiqueta.
        Case("c7", "La espada del rey caído", "Un rey pierde su reino y su espada.\n落ちた王の剣\nSigue leyendo.", Want.LINK, 50010, lang = "ja",
            mal = mapOf("落ちた王の剣" to page(malNode(50010, "Ochita Ou no Ken", type = "manga", ja = "落ちた王の剣")))),
    )

    /** Reservado: formatos que no aparecen en las pruebas del extractor (no se ajustó nada para ellos). */
    private fun holdout() = listOf(
        Case("h1", "El mago del segundo amanecer", "<p>Un joven despierta en otro mundo. Also known as: Second Dawn Mage &#124; 두 번째 새벽의 마법사</p>", Want.LINK, 50101,
            mal = mapOf("Second Dawn Mage" to page(malNode(50101, "Second Dawn Mage")))),
        Case("h2", "La reina de las sombras", "Resumen.\n\nSinónimos:\n1) Shadow Queen Saga\n2) 그림자 여왕", Want.LINK, 50102,
            mal = mapOf("Shadow Queen Saga" to page(malNode(50102, "Geurimja Yeowang", en = "Shadow Queen Saga")))),
        Case("h3", "Mi vecino es un dragón", "Resumen.\nAlias: Dragon Next Door (English) ／ 옆집 드래곤 (Korean)", Want.LINK, 50103,
            mal = mapOf("Dragon Next Door" to page(malNode(50103, "Yeopjip Deuraegon", en = "Dragon Next Door")))),
        // La ficha da los dos nombres (obra y temporada 2) y MyAnimeList tiene las dos: no se elige sola (lo seguro).
        // Nota: al diseñar el caso se esperaba «vincular»; el resultado seguro es preguntar (ver el informe).
        Case("h4", "El alquimista ciego", "Resumen.\n**Títulos alternativos:**\n• Blind Alchemist\n• Blind Alchemist Season 2", Want.PENDING, 50104,
            mal = mapOf("Blind Alchemist" to page(malNode(50104, "Blind Alchemist"), malNode(50105, "Blind Alchemist Season 2")))),
        Case("h5", "Las flores del invierno", "Resumen.\nOtros nombres: Winter Flowers", Want.DISCARD,
            mal = mapOf("Winter Flowers" to page(malNode(50106, "Winter Flowers", type = "novel")))),
    )

    /** Recorre cada caso entero y cuenta: correctas, pendientes, descartadas bien e incorrectas. */
    private suspend fun runCases(cases: List<Case>): Map<String, Int> {
        val tally = linkedMapOf("correctas" to 0, "pendientes" to 0, "descartadas bien" to 0, "incorrectas" to 0)
        for (c in cases) {
            restart()
            c.mal.forEach { (q, body) -> searchByQuery[q] = body }
            val ref = openSheet("/obra/${c.key}", c.spanish, c.description, c.author)
            val w = add(ref, c.spanish, c.lang)
            // Como al abrir la ficha en la app: se guardan los autores que da la fuente.
            repository.manga(ref).people.takeIf { it.isNotEmpty() }?.let { repository.people.save(w, com.mangamanhwa.app.data.people.WorkPersonEntity.SOURCE_PROVIDER, it) }
            // Primer intento con MyAnimeList caído: se guardan los nombres de la ficha, no se vincula nada.
            searchCode = 503
            sync.identifier.identify(w)
            searchCode = 200
            assertNull(malOf(w))
            // Se reinicia la app: la ficha ya no está en memoria, pero sus nombres siguen guardados.
            restart()
            var out = sync.identifier.identify(w, force = true)
            // Sin la ficha (la fuente aún no respondió) no se da por buscada; al volver a abrirla, termina.
            if (out.status == IdStatus.INCOMPLETE) {
                openSheet("/obra/${c.key}", c.spanish, c.description, c.author)
                out = sync.identifier.identify(w, force = true)
            }
            val linked = malOf(w)
            val result = when {
                linked != null && linked == c.malId && c.want == Want.LINK -> "correctas"
                linked != null -> "incorrectas"
                c.want == Want.DISCARD && out.status == IdStatus.NOT_FOUND -> "descartadas bien"
                c.want == Want.PENDING && out.status.needsChoice -> "pendientes"
                c.want == Want.LINK -> "pendientes"
                else -> "incorrectas"
            }
            println("M4.2 identificación ${c.key}: ${out.status} → $result (${out.message})")
            tally[result] = tally.getValue(result) + 1
            // Lo vinculado queda registrado con su número y su título de MyAnimeList (los metadatos de la obra).
            if (linked != null) db.malIdentifyDao().get(w)!!.let { assertEquals(linked, it.malId); assertTrue(it.malTitle.isNotBlank()) }
        }
        return tally
    }

    @Test fun m42_controlSetEndToEnd() = runBlocking {
        val tally = runCases(control())
        println("M4.2 conjunto de control: $tally")
        assertEquals(tally.toString(), 0, tally["incorrectas"])
        assertEquals(tally.toString(), 4, tally["correctas"])
        assertEquals(tally.toString(), 1, tally["pendientes"])
        assertEquals(tally.toString(), 2, tally["descartadas bien"])
        assertTrue(patches.isEmpty())
    }

    @Test fun m42_holdoutSetEndToEnd() = runBlocking {
        val tally = runCases(holdout())
        println("M4.2 conjunto reservado: $tally")
        assertEquals(tally.toString(), 0, tally["incorrectas"])
        assertEquals(tally.toString(), 3, tally["correctas"])
        assertEquals(tally.toString(), 1, tally["pendientes"])
        assertEquals(tally.toString(), 1, tally["descartadas bien"])
        assertTrue(patches.isEmpty())
    }
}
