package com.mangamanhwa.app.data

import android.content.Context
import androidx.room.Room
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.covers.CoverCheck
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.mal.AltTitleParser
import com.mangamanhwa.app.data.mal.IdConfidence
import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.IdentityScorer
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalEntry
import com.mangamanhwa.app.data.mal.MalLinkEntity
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.mal.TitleKeys
import com.mangamanhwa.app.data.mal.WorkFacts
import com.mangamanhwa.app.data.meta.ExternalMetaEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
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
 * M4 (complementos de MyAnimeList): identificación automática con todos los títulos (pruebas c01–c20) y la revisión
 * manual y global de vinculaciones (r01–r12). MyAnimeList, MangaDex y las imágenes están simulados (sin red); la
 * base de datos es real (en memoria). Ninguna prueba usa títulos reales en el código de la app: el caso que lo
 * motivó (docs/m4-vinculacion-myanimelist.md) solo aparece aquí como datos de ejemplo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalIdentifyM4Test {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var db: AppDatabase

    /** Lo que se intentó cambiar en la lista de MyAnimeList (debe quedar vacío). */
    private val patches = Collections.synchronizedList(mutableListOf<String>())
    private val searches = Collections.synchronizedList(mutableListOf<String>())
    private val searchByQuery = HashMap<String, String>()
    private val byId = HashMap<Int, String>()
    private var onSearch: (() -> Unit)? = null
    /** Búsquedas de MangaDex por título → respuesta JSON (lo que no esté, sin resultados). */
    private var mdDown = false
    private val mdByTitle = HashMap<String, String>()
    private val mdQueries = Collections.synchronizedList(mutableListOf<String>())
    /** Código con el que responde la búsqueda de MyAnimeList (503 = servicio caído). */
    private var searchCode = 200

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        val body = when {
            request.method != "GET" -> {
                patches += "${request.method} ${url.encodedPath}"
                "{}"
            }
            url.encodedPath.endsWith("/users/@me/mangalist") -> """{"data":[]}"""
            url.encodedPath.endsWith("/users/@me") -> """{"id":1,"name":"lector"}"""
            url.encodedPath == "/manga" && url.queryParameter("title") != null -> {
                val t = url.queryParameter("title")!!
                mdQueries += t
                // M4.1: lo que no esté es «sin resultados» (un MangaDex caído deja la búsqueda incompleta: mdDown).
                if (mdDown) return@addInterceptor Response.Builder().request(request)
                    .protocol(Protocol.HTTP_1_1).code(503).message("No").body("".toResponseBody()).build()
                mdByTitle[t] ?: """{"result":"ok","data":[],"total":0}"""
            }
            // M4.1: la ficha de la fuente (MangaDex) responde; sin otros títulos (los de cada prueba van en work_titles).
            url.encodedPath.startsWith("/manga/") -> url.encodedPath.removePrefix("/manga/").let { id ->
                "{\"result\":\"ok\",\"data\":{\"id\":\"$id\",\"type\":\"manga\",\"attributes\":{\"title\":{\"es\":\"La ficha de la obra $id\"},\"altTitles\":[]},\"relationships\":[]}}"
            }
            url.encodedPath.endsWith("/v2/manga") && searchCode != 200 -> return@addInterceptor Response.Builder().request(request)
                .protocol(Protocol.HTTP_1_1).code(searchCode).message("No").body("".toResponseBody()).build()
            url.encodedPath.endsWith("/v2/manga") -> {
                val q = url.queryParameter("q").orEmpty()
                searches += q
                onSearch?.invoke()
                searchByQuery[q] ?: """{"data":[]}"""
            }
            Regex(".*/v2/manga/(\\d+)$").matches(url.encodedPath) ->
                byId[url.pathSegments.last().toInt()] ?: return@addInterceptor Response.Builder().request(request)
                    .protocol(Protocol.HTTP_1_1).code(404).message("No").body("{}".toResponseBody()).build()
            else -> return@addInterceptor Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(503).message("No").body("".toResponseBody()).build()
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }.build()

    private lateinit var repository: MangaRepository
    private lateinit var mal: MalClient
    private lateinit var sync: MalSync
    private var online = true

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit()
            .putString("access", "a").putString("refresh", "r").putString("user", "lector")
            .putLong("expires", System.currentTimeMillis() + 3_600_000).commit()
        val manager = ExtensionManager(context, ExtensionRepoClient(http, json), http).also { it.start() }
        runBlocking { withTimeout(20_000) { manager.ready.first { it } } }
        repository = MangaRepository(MangaDexApi(http, json), db, ExtensionCatalog(manager))
        repository.isOnline = { online }
        mal = MalClient(context, http, FakeTokenCipher())
        sync = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
    }

    @After fun tearDown() {
        db.close()
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ---- ayudas ----

    private fun node(
        id: Int, title: String, type: String = "manhwa", synonyms: List<String> = emptyList(), en: String? = null,
        ja: String? = null, authors: List<Pair<String, String>> = emptyList(), year: Int? = null,
    ): String {
        val alt = "{\"synonyms\":[${synonyms.joinToString(",") { "\"$it\"" }}]" + (en?.let { ",\"en\":\"$it\"" } ?: "") + (ja?.let { ",\"ja\":\"$it\"" } ?: "") + "}"
        val people = authors.joinToString(",") { (f, l) -> "{\"node\":{\"first_name\":\"$f\",\"last_name\":\"$l\"}}" }
        return "{\"id\":$id,\"title\":\"$title\",\"media_type\":\"$type\",\"alternative_titles\":$alt,\"authors\":[$people]" +
            (year?.let { ",\"start_date\":\"$it-01-01\"" } ?: "") + "}"
    }

    private fun page(vararg nodes: String) = "{\"data\":[${nodes.joinToString(",") { "{\"node\":$it}" }}]}"

    private fun entry(id: Int, title: String, type: String = "manhwa", alts: List<String> = emptyList(), authors: List<String> = emptyList(), year: Int? = null) =
        MalEntry(id, title, alts, null, 0, mediaType = type, authors = authors, startYear = year)

    /** Una obra de la Biblioteca (con su identidad propia). */
    private suspend fun add(ref: String, title: String, status: ReadingStatus = ReadingStatus.READING, lang: String = "ko", cover: String? = null): String {
        val workId = repository.works.ensure(ref, title)
        db.libraryDao().upsert(LibraryEntity(workId, title, cover, lang, status.name, 1, 1, sourceId = ref))
        return workId
    }

    private suspend fun titles(workId: String, vararg t: String) =
        db.workTitleDao().upsertAll(t.map { WorkTitleEntity(workId, com.mangamanhwa.app.data.works.TitleQueries.norm(it), it, WorkTitleEntity.PROVIDER, 1) })

    private suspend fun malOf(workId: String) = repository.works.malRef(workId)

    private suspend fun awaitReview() = withTimeout(30_000) {
        while (!sync.linkReview.value.finished) delay(20)
        sync.linkReview.value
    }

    // =============================================================================================
    // Complemento 1: identificación automática (20 pruebas)
    // =============================================================================================

    @Test fun c01_mainTitle() = runBlocking {
        val w = add("m1", "Tower of Ashes")
        searchByQuery["Tower of Ashes"] = page(node(501, "Tower of Ashes"))
        val out = sync.identifier.identify(w)
        assertEquals(IdStatus.LINKED, out.status)
        assertEquals(501, malOf(w))
    }

    /** El caso investigado: título en español en la fuente; el nombre en inglés solo está en la descripción. */
    @Test fun c02_alternativeTitleFromTheSourceDescription() = runBlocking {
        val alts = AltTitleParser.fromDescription("Un invocador sin rival.\nNombres alternativos: Peerless Bone Summoner; 무쌍 해골 소환사")
        assertEquals(listOf("Peerless Bone Summoner", "무쌍 해골 소환사"), alts)
        val w = add("m2", "El Invocador Sin Rival")
        titles(w, *alts.toTypedArray())
        searchByQuery["Peerless Bone Summoner"] = page(node(900118, "Peerless-Bone Summoner", ja = "무쌍 해골 소환사"))
        val out = sync.identifier.identify(w)
        assertEquals(IdStatus.LINKED, out.status)
        assertEquals(900118, malOf(w))
        // La búsqueda en español se hizo, pero no bastó: se probaron los demás títulos.
        assertTrue(searches.contains("El Invocador Sin Rival"))
    }

    @Test fun c03_originalTitle() = runBlocking {
        val w = add("m3", "나 혼자만 레벨업")
        searchByQuery["나 혼자만 레벨업"] = page(node(502, "Na Honjaman Level Up", ja = "나 혼자만 레벨업"))
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w).status)
        assertEquals(502, malOf(w))
    }

    @Test fun c04_romanizedTitle() {
        assertEquals(TitleKeys.loose("Maou no Musume"), TitleKeys.loose("Maō no Musume"))
        val facts = WorkFacts(listOf("Maou no Musume"), "ja", authors = listOf("Ana Sato"))
        val withAuthors = IdentityScorer.evaluate(facts, listOf(entry(503, "Mao no Musume", "manga", authors = listOf("Ana Sato"))))
        assertEquals(IdConfidence.HIGH, withAuthors.confidence)
        // Solo «casi igual» y sin autores que lo confirmen: se pregunta.
        val alone = IdentityScorer.evaluate(facts.copy(authors = emptyList()), listOf(entry(503, "Mao no Musume", "manga")))
        assertEquals(IdConfidence.MEDIUM, alone.confidence)
    }

    @Test fun c05_accentsAndPunctuation() {
        val v = IdentityScorer.evaluate(WorkFacts(listOf("¡Kimetsu-no Yaibá!")), listOf(entry(504, "Kimetsu no Yaiba", "manga")))
        assertEquals(IdConfidence.HIGH, v.confidence)
        assertEquals(504, v.best!!.entry.id)
    }

    @Test fun c06_matchOnMalAlternativeTitle() {
        val v = IdentityScorer.evaluate(WorkFacts(listOf("Solo Leveling")), listOf(entry(505, "Na Honjaman Level Up", alts = listOf("Solo Leveling"))))
        assertEquals(IdConfidence.HIGH, v.confidence)
    }

    @Test fun c07_ambiguousMatchesAreNotLinked() = runBlocking {
        val w = add("m7", "Horizon")
        searchByQuery["Horizon"] = page(node(104, "Horizon"), node(105, "Horizon"))
        val out = sync.identifier.identify(w)
        // M4.1 §2.6: dos obras con el mismo título y nada que las distinga es «varias coincidencias» (antes «por confirmar»).
        assertEquals(IdStatus.MULTIPLE, out.status)
        assertNull(malOf(w))
        assertEquals(listOf(104, 105), db.malIdentifyDao().get(w)!!.candidateIds)
    }

    @Test fun c08_novelVersusComicWithTheSameTitle() {
        val both = IdentityScorer.evaluate(WorkFacts(listOf("Horizon"), "ko"), listOf(entry(106, "Horizon", "light_novel"), entry(107, "Horizon", "manhwa")))
        assertEquals(IdConfidence.HIGH, both.confidence)
        assertEquals(107, both.best!!.entry.id)
        val onlyNovel = IdentityScorer.evaluate(WorkFacts(listOf("Horizon"), "ko"), listOf(entry(106, "Horizon", "light_novel")))
        assertEquals(IdConfidence.NONE, onlyNovel.confidence)
    }

    @Test fun c09_originalVersusRemake() {
        assertTrue(TitleKeys.markers("Tower Hero Remake") != TitleKeys.markers("Tower Hero"))
        // M4.4 §4.1: con el país de origen de la obra (lo tiene toda obra de la Biblioteca). Un título corto sin ningún otro
        // dato ya no se vincula solo (ver MalConfidenceM44Test); lo que se prueba aquí es que el remake no la confunde.
        val original = IdentityScorer.evaluate(WorkFacts(listOf("Tower Hero"), "ko"), listOf(entry(108, "Tower Hero"), entry(109, "Tower Hero Remake")))
        assertEquals(108, original.best!!.entry.id)
        assertEquals(IdConfidence.HIGH, original.confidence)
        val remake = IdentityScorer.evaluate(WorkFacts(listOf("Tower Hero Remake")), listOf(entry(108, "Tower Hero")))
        assertTrue(remake.confidence != IdConfidence.HIGH)
        val sequel = IdentityScorer.evaluate(WorkFacts(listOf("Tower Hero 2")), listOf(entry(108, "Tower Hero")))
        assertTrue(sequel.confidence != IdConfidence.HIGH)
    }

    @Test fun c10_workNotOnMal() = runBlocking {
        val w = add("m10", "Obra Inventada Sin Catálogo")
        val out = sync.identifier.identify(w)
        assertEquals(IdStatus.NOT_FOUND, out.status)
        assertNull(malOf(w))
    }

    /** Obras antiguas sin vincular (buscadas hace poco y no encontradas): la revisión las vuelve a buscar. */
    @Test fun c11_recoverOldUnlinkedWorks() = runBlocking {
        val w = add("m11", "Viejo Título")
        titles(w, "Old Title Found")
        db.malLinkDao().upsert(MalLinkEntity(w, 0, "", 0, System.currentTimeMillis(), account = 1))
        searchByQuery["Old Title Found"] = page(node(511, "Old Title Found"))
        assertTrue(sync.startReview())
        val r = awaitReview()
        assertEquals(1, r.linked.size)
        assertEquals(511, malOf(w))
        assertEquals(511, db.malLinkDao().get(w)!!.malId)
    }

    @Test fun c12_manualLinksAreKept() = runBlocking {
        val w = add("m12", "Horizon")
        byId[777] = node(777, "Otra Elegida")
        sync.link(w, entry(777, "Otra Elegida"))
        patches.clear()
        searchByQuery["Horizon"] = page(node(104, "Horizon"))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(out.alreadyLinked)
        assertEquals(777, malOf(w))
        assertTrue(searches.none { it == "Horizon" })
    }

    @Test fun c13_progressDownloadsAndPersonalDataAreKept() = runBlocking {
        val w = add("m13", "Tower of Ashes", status = ReadingStatus.PAUSED)
        db.progressDao().upsertAll(listOf(ChapterProgressEntity("c1", w, "1", 9, 10, true, 1, sourceId = "m13")))
        val before = db.libraryDao().get(w)!!
        searchByQuery["Tower of Ashes"] = page(node(513, "Tower of Ashes"))
        sync.identifier.identify(w)
        val after = db.libraryDao().get(w)!!
        assertEquals(before.status, after.status)
        assertEquals(before.sourceId, after.sourceId)
        assertEquals(1, db.progressDao().completedFor(w).size)
        assertEquals(513, malOf(w))
    }

    @Test fun c14_publicationStatusFromTheConfirmedIdentity() = runBlocking {
        repository.malMeta.fetcher = { id -> MalMetaEntity(id, "Tower of Ashes", "", "manhwa", "", null, "", 120, "finished", System.currentTimeMillis()) }
        val w = add("m14", "Tower of Ashes")
        searchByQuery["Tower of Ashes"] = page(node(514, "Tower of Ashes"))
        sync.identifier.identify(w)
        assertEquals(PubStatus.FINISHED, repository.observePubStatuses().first()[w])
    }

    @Test fun c15_providersThatDisagreeAreNotInvented() = runBlocking {
        repository.malMeta.fetcher = { id -> MalMetaEntity(id, "T", "", "manhwa", "", null, "", 0, "finished", System.currentTimeMillis()) }
        val w = add("m15", "Tower of Ashes")
        searchByQuery["Tower of Ashes"] = page(node(515, "Tower of Ashes"))
        sync.identifier.identify(w)
        db.externalMetaDao().upsert(
            ExternalMetaEntity(w, "MANGAUPDATES", "1", null, "Tower of Ashes", null, null, PubStatus.ONGOING.name, "Ongoing", null, "", "", "HIGH", null, null, System.currentTimeMillis(), null),
        )
        val status = repository.observePubStatuses().first()[w]
        // Ni se queda con uno sin más ni se inventa otro: FINISHED (la fuente más fiable) o «sin confirmar».
        assertTrue("estado $status", status == PubStatus.FINISHED || status == PubStatus.DISPUTED)
    }

    @Test fun c16_finishedOriginalWithPendingTranslationKeepsPersonalStatus() = runBlocking {
        repository.malMeta.fetcher = { id -> MalMetaEntity(id, "T", "", "manhwa", "", null, "", 200, "finished", System.currentTimeMillis()) }
        val w = add("m16", "Tower of Ashes")
        searchByQuery["Tower of Ashes"] = page(node(516, "Tower of Ashes"))
        sync.identifier.identify(w)
        assertEquals(PubStatus.FINISHED, repository.observePubStatuses().first()[w])
        // La publicación original terminó; la lectura personal sigue igual (tres estados independientes).
        assertEquals(ReadingStatus.READING.name, db.libraryDao().get(w)!!.status)
    }

    @Test fun c17_coverRecoveredWithoutChangingTheProvider() = runBlocking {
        val pic = "https://cdn.example.test/516.jpg"
        repository.malMeta.fetcher = { id -> MalMetaEntity(id, "T", "", "manhwa", "", null, "", 0, "publishing", System.currentTimeMillis(), picture = pic, pictureChecked = true) }
        repository.coverVerifier = { url -> if (url == pic) CoverCheck.VALID else CoverCheck.INVALID }
        val w = add("m17", "Tower of Ashes", cover = null)
        searchByQuery["Tower of Ashes"] = page(node(517, "Tower of Ashes"))
        sync.identifier.identify(w)
        assertEquals(pic, db.libraryDao().get(w)!!.coverUrl)
        assertEquals("m17", db.libraryDao().get(w)!!.sourceId)
    }

    @Test fun c18_cacheQueryLimitsAndCancellation() = runBlocking {
        val w = add("m18", "Uno Largo")
        titles(w, "Dos Largo", "Tres Largo", "Cuatro Largo", "Cinco Largo", "Seis Largo", "uno-largo")
        sync.identifier.identify(w)
        val first = searches.size
        // M4.1: un intento automático tiene su límite de consultas (antes 4; ahora 6, y si no basta sigue en el siguiente).
        assertTrue("búsquedas $first", first <= com.mangamanhwa.app.data.mal.MalIdentifier.AUTOMATIC.mal)
        // Sin repetir títulos equivalentes («Uno Largo» = «uno-largo»).
        assertEquals(searches.map { TitleKeys.exact(it) }.distinct().size, searches.size)
        // Otra vez enseguida: se usa lo guardado (no encontrada, 7 días), sin consultar.
        val again = sync.identifier.identify(w)
        assertTrue(again.cached)
        assertEquals(first, searches.size)
        // Cancelar la revisión conserva lo hecho.
        val a = add("m18a", "Alfa Uno"); val b = add("m18b", "Beta Dos")
        searchByQuery["Alfa Uno"] = page(node(518, "Alfa Uno"))
        onSearch = { sync.cancelReview() }
        assertTrue(sync.startReview())
        val r = awaitReview()
        assertNotNull(r.stopped)
        assertTrue(r.done < r.total)
        assertTrue(listOf(a, b).count { runBlocking { malOf(it) } != null } <= 1)
    }

    @Test fun c19_offline() = runBlocking {
        val w = add("m19", "Horizon")
        searchByQuery["Horizon"] = page(node(104, "Horizon"), node(105, "Horizon"))
        assertEquals(IdStatus.MULTIPLE, sync.identifier.identify(w).status)
        online = false
        val before = searches.size
        val out = sync.identifier.identify(w, force = true)
        // M4.1: sin conexión es su propio estado (no «sin coincidencias» ni un error genérico).
        assertEquals(IdStatus.CONNECTION, out.status)
        assertTrue(out.message, out.message.startsWith("Sin conexión"))
        assertEquals(before, searches.size)
        // Sin conexión no se pierden las candidatas por elegir.
        assertEquals(IdStatus.MULTIPLE, db.malIdentifyDao().get(w)!!.statusOf)
    }

    @Test fun c20_noUnauthorizedRemoteChanges() = runBlocking {
        val a = add("m20a", "Tower of Ashes"); add("m20b", "Horizon"); add("m20c", "Nada Aquí")
        searchByQuery["Tower of Ashes"] = page(node(520, "Tower of Ashes"))
        searchByQuery["Horizon"] = page(node(104, "Horizon"), node(105, "Horizon"))
        sync.identifier.identify(a)
        sync.startReview()
        awaitReview()
        sync.identifyNow("m20c")
        assertTrue("cambios $patches", patches.isEmpty())
    }

    // =============================================================================================
    // Complemento 2: revisión manual y global (12 pruebas)
    // =============================================================================================

    @Test fun r01_r02_reviewNeedsAConnectedAccount() = runBlocking {
        add("r1", "Tower of Ashes")
        assertTrue(sync.client.connected)
        mal.logout()
        assertFalse(sync.client.connected)
        assertFalse(sync.startReview())
        assertFalse(sync.linkReview.value.running)
    }

    @Test fun r03_wholeLibraryRegardlessOfFilters() = runBlocking {
        ReadingStatus.entries.forEachIndexed { i, s -> add("r3-$i", "Obra Número $i", status = s) }
        val linked = add("r3-x", "Ya Vinculada")
        repository.works.attach(linked, MalIds.of(999), prefer = true)
        assertTrue(sync.startReview())
        val r = awaitReview()
        assertEquals(ReadingStatus.entries.size, r.total)
        assertEquals(ReadingStatus.entries.size + 1, r.libraryTotal)
    }

    @Test fun r04_notFoundRetriedBeforeSevenDays() = runBlocking {
        val w = add("r4", "Título Raro")
        assertEquals(IdStatus.NOT_FOUND, sync.identifier.identify(w).status)
        // Un día después (otra sesión de Shiori): sin el botón, se esperarían 7 días…
        val later = MalSync(context, mal, db, repository, CoroutineScope(Dispatchers.Unconfined), spacingMs = 0)
        searchByQuery["Título Raro"] = page(node(540, "Título Raro"))
        val cached = later.identifier.identify(w)
        assertTrue(cached.cached)
        assertNull(malOf(w))
        // …pero «Revisar vinculaciones» la vuelve a buscar ya, con los mismos títulos.
        assertTrue(later.startReview())
        withTimeout(30_000) { while (!later.linkReview.value.finished) delay(20) }
        assertEquals(540, malOf(w))
    }

    @Test fun r05_individualSearchUsesEveryKnownTitle() = runBlocking {
        val w = add("r5", "Título En Español")
        titles(w, "English Title Here", "Romaji Taitoru")
        searchByQuery["Romaji Taitoru"] = page(node(550, "Romaji Taitoru"))
        val r = sync.identifyNow("r5")
        // M6-1 §3.1: la búsqueda manual no vincula sola; la coincidencia segura queda propuesta para confirmar.
        assertEquals(IdStatus.TO_CONFIRM, r.status)
        assertEquals(550, r.candidates.first().entry.id)
        assertNull(malOf(w))
        assertEquals(550, db.malLinkDao().get(w)?.proposedMalId)
        // M4.1: los títulos en inglés o romanizados van antes que el traducido al español (MyAnimeList casi nunca lo
        // tiene); al encontrarla por el romanizado, el español ya no hace falta.
        assertEquals(listOf("English Title Here", "Romaji Taitoru"), searches.toList())
    }

    @Test fun r06_existingLinksAreKept() = runBlocking {
        val w = add("r6", "Horizon")
        repository.works.attach(w, MalIds.of(321), prefer = true)
        db.malLinkDao().upsert(MalLinkEntity(w, 321, "Horizon (elegida)", 0, 1, account = 1))
        searchByQuery["Horizon"] = page(node(104, "Horizon"))
        sync.startReview()
        val r = awaitReview()
        assertEquals(0, r.total)
        assertEquals(321, db.malLinkDao().get(w)!!.malId)
        assertTrue(searches.isEmpty())
    }

    @Test fun r07_ambiguousGoToConfirmation() = runBlocking {
        val w = add("r7", "Horizon")
        searchByQuery["Horizon"] = page(node(104, "Horizon"), node(105, "Horizon"))
        sync.startReview()
        val r = awaitReview()
        assertEquals(listOf(w), r.toConfirm.map { it.workId })
        assertEquals(104, db.malLinkDao().get(w)!!.proposedMalId)
        assertEquals(0, db.malLinkDao().get(w)!!.malId)
        val counts = sync.observeLinkCounts().first()
        assertEquals(1, counts.toConfirm)
        assertEquals(1, counts.unlinked)
    }

    @Test fun r08_rejectedCandidatesAreNeverProposedAgain() = runBlocking {
        val w = add("r8", "Horizon")
        searchByQuery["Horizon"] = page(node(104, "Horizon"), node(105, "Horizon"))
        sync.identifyNow("r8")
        sync.rejectProposal("r8", db.malLinkDao().get(w)!!.proposedMalId)
        sync.startReview()
        awaitReview()
        assertTrue(db.malLinkDao().get(w)!!.proposedMalId != 104)
        val again = sync.identifyNow("r8")
        assertTrue(again.candidates.none { it.entry.id == 104 })
    }

    @Test fun r09_cancelAndResume() = runBlocking {
        val a = add("r9a", "Alfa Uno"); val b = add("r9b", "Beta Dos")
        searchByQuery["Alfa Uno"] = page(node(591, "Alfa Uno"))
        searchByQuery["Beta Dos"] = page(node(592, "Beta Dos"))
        onSearch = { sync.cancelReview() }
        sync.startReview()
        val stopped = awaitReview()
        assertNotNull(stopped.stopped)
        onSearch = null
        sync.dismissReview()
        assertTrue(sync.startReview())
        awaitReview()
        assertEquals(591, malOf(a))
        assertEquals(592, malOf(b))
    }

    @Test fun r10_connectionLossStopsTheReview() = runBlocking {
        add("r10a", "Alfa Uno"); add("r10b", "Beta Dos"); add("r10c", "Gamma Tres")
        onSearch = { online = false }
        sync.startReview()
        val r = awaitReview()
        assertTrue(r.stopped!!.contains("Sin conexión"))
        assertTrue(r.done < r.total)
    }

    @Test fun r11_accountChangeOrDisconnectStopsTheReview() = runBlocking {
        add("r11a", "Alfa Uno"); add("r11b", "Beta Dos"); add("r11c", "Gamma Tres")
        onSearch = { context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit().putInt("user_id", 2).commit() }
        sync.startReview()
        val r = awaitReview()
        assertTrue(r.stopped!!.contains("Cambió la cuenta"))
        sync.dismissReview()
        onSearch = { mal.logout() }
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit().putInt("user_id", 1).commit()
        sync.startReview()
        val d = awaitReview()
        assertTrue(d.stopped!!.contains("desconectó"))
    }

    @Test fun r12_singleRunNoDuplicatesNoRemoteChanges() = runBlocking {
        val a = add("r12a", "Tower of Ashes"); add("r12b", "Horizon")
        searchByQuery["Tower of Ashes"] = page(node(520, "Tower of Ashes"))
        var second: Boolean? = null
        onSearch = { if (second == null) second = sync.startReview() }
        assertTrue(sync.startReview())
        awaitReview()
        assertEquals(false, second)
        assertEquals(2, db.malLinkDao().all().size)
        assertEquals(1, db.workDao().refsOf(a).count { it.provider == "mal" })
        assertTrue(patches.isEmpty())
    }

    /** Auditoría de cierre §5: una consulta fallida no es «sin coincidencias» y el reintento manual pasa la caché. */
    @Test fun c21_failedQueryIsNotNoMatchAndManualRetryBypassesCache() = runBlocking {
        val w = add("m21", "Nada Aquí")
        // Sin coincidencias: queda apuntado y no se repite solo durante días…
        assertEquals(IdStatus.NOT_FOUND, sync.identifier.identify(w).status)
        val before = searches.size
        assertTrue(sync.identifier.identify(w).cached)
        assertEquals(before, searches.size)
        // …pero «Volver a buscar coincidencias» pregunta otra vez.
        searchCode = 503
        val out = sync.identifyNow("m21")
        assertEquals(IdStatus.ERROR, out.status)
        assertTrue(out.message, "503" in out.message && "más tarde" in out.message)
        // Queda como consulta fallida (se reintenta en una hora), no como «sin coincidencias» (una semana).
        assertEquals(IdStatus.ERROR, db.malIdentifyDao().get(w)!!.statusOf)
        searchCode = 200
        assertEquals(IdStatus.NOT_FOUND, sync.identifyNow("m21").status)
        searchCode = 200
    }

    // ---- Revisión de código (auditoría M4, Agent Skills): defectos reproducidos ----

    /** Pone en la caché del repositorio la ficha de la fuente activa (como si ya se hubiera abierto). */
    private fun cache(manga: com.mangamanhwa.app.data.Manga) {
        val field = MangaRepository::class.java.getDeclaredField("mangaCache").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(repository) as MutableMap<String, com.mangamanhwa.app.data.Manga>)[manga.id] = manga
    }

    @Test fun k01_identifyingNeverWipesAWorkingLink() = runBlocking {
        val w = add("k1", "Obra Ya Vinculada")
        db.malLinkDao().upsert(
            MalLinkEntity(w, 42, "Obra Ya Vinculada", malChaptersRead = 10, checkedAt = 1, dirty = true, syncedStatus = "READING", account = 1, offList = true),
        )
        // Sin número en la identidad de la obra (vínculos de antes de M4): buscar no encuentra nada…
        assertEquals(IdStatus.NOT_FOUND, sync.identifyNow("k1").status)
        // …y el vínculo, con lo pendiente de enviar y «quitada de tu lista», sigue igual.
        val link = db.malLinkDao().get(w)!!
        assertEquals(42, link.malId)
        assertEquals(10, link.malChaptersRead)
        assertTrue(link.dirty && link.offList)
        assertEquals("READING", link.syncedStatus)
        // El de otra cuenta tampoco se toca.
        val other = add("k1b", "Obra De Otra Cuenta")
        db.malLinkDao().upsert(MalLinkEntity(other, 77, "Obra De Otra Cuenta", malChaptersRead = 5, checkedAt = 1, account = 5))
        sync.identifyNow("k1b")
        assertEquals(MalLinkEntity(other, 77, "Obra De Otra Cuenta", malChaptersRead = 5, checkedAt = 1, account = 5), db.malLinkDao().get(other))
    }

    @Test fun k02_aDeletedMalNumberDoesNotBlockTheTitleSearch() = runBlocking {
        val w = add("k2", "Estrella Caída")
        // La fuente apunta a un número que MyAnimeList ya no tiene (404).
        cache(com.mangamanhwa.app.data.Manga("k2", "Estrella Caída", null, "", null, null, "ko", emptyList(), emptyList(), malId = 99))
        searchByQuery["Estrella Caída"] = page(node(100, "Estrella Caída"))
        val out = sync.identifier.identify(w)
        assertTrue(out.message, out.status != IdStatus.ERROR)
        assertTrue(searches.contains("Estrella Caída"))
        assertEquals(100, malOf(w) ?: db.malIdentifyDao().get(w)!!.malId)
    }

    @Test fun k03_titlesLearnedFromMangaDexKeepTheSevenDayWait() = runBlocking {
        val w = add("k3", "Luz Lejana")
        mdByTitle["Luz Lejana"] = """{"data":[{"id":"md-k3","attributes":{"title":{"en":"Luz Lejana"},"altTitles":[{"ko":"먼 빛"},{"en":"Distant Light"}],"originalLanguage":"ko"}}]}"""
        assertEquals(IdStatus.NOT_FOUND, sync.identifier.identify(w).status)
        val mal = searches.size
        val md = mdQueries.size
        // Segunda vez (p. ej. al abrir la ficha): ya se buscó con esos títulos, no se repite nada.
        val again = sync.identifier.identify(w)
        assertTrue(again.cached)
        assertEquals(mal, searches.size)
        assertEquals(md, mdQueries.size)
    }

    @Test fun k04_afterRejectingTheNextCandidateHasItsTitle() = runBlocking {
        val w = add("k4", "Horizonte")
        searchByQuery["Horizonte"] = page(node(201, "Horizonte"), node(202, "Horizonte"))
        byId[202] = node(202, "Horizonte (2020)")
        sync.identifyNow("k4")
        val first = db.malLinkDao().get(w)!!.proposedMalId
        assertTrue(first == 201 || first == 202)
        byId[201] = node(201, "Horizonte (2015)")
        sync.rejectProposal("k4", first)
        // Lo que se propondrá después (al abrir la ficha o en la revisión, sin volver a buscar) lleva su título:
        // antes quedaba vacío y la ficha preguntaba «¿Es «» en MyAnimeList?».
        val next = db.malIdentifyDao().get(w)!!
        assertTrue("propuesta ${next.malId}", next.malId > 0 && next.malId != first)
        assertTrue("título «${next.malTitle}»", next.malTitle.isNotBlank())
    }
}
