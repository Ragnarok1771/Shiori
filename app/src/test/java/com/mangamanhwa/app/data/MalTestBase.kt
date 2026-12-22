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
 * Arnés común de las pruebas de identificación con MyAnimeList (M4.1–M4.3): MyAnimeList, MangaDex y MangaUpdates
 * simulados (sin red) y la base de datos real en memoria.
 */
abstract class MalTestBase {
    protected val context: Context = RuntimeEnvironment.getApplication()
    protected val json = Json { ignoreUnknownKeys = true }
    protected lateinit var db: AppDatabase

    /** Lo que se intentó cambiar en la lista de MyAnimeList (debe quedar vacío). */
    protected val patches = Collections.synchronizedList(mutableListOf<String>())
    protected val searches = Collections.synchronizedList(mutableListOf<String>())
    protected val searchByQuery = HashMap<String, String>()
    protected val pagesAsked = Collections.synchronizedList(mutableListOf<String>())
    protected val byId = HashMap<Int, String>()
    protected var onSearch: (() -> Unit)? = null
    /** Después de apuntar cada cambio enviado a la lista de MyAnimeList (método y ruta). */
    protected var onPatch: ((String) -> Unit)? = null
    /** M6-1: al pedir la ficha de un número de MyAnimeList (para provocar cambios a mitad de una operación). */
    protected var onDetails: ((Int) -> Unit)? = null
    /** M6: responde a la renovación de la sesión (null = 503). */
    protected var onToken: ((okhttp3.Request) -> Response)? = null
    /** M6: si devuelve algo, es la respuesta de la API de MyAnimeList (p. ej. 401 a una llave vieja). */
    protected var onApi: ((okhttp3.Request) -> Response?)? = null
    protected var searchCode = 200
    protected val mdByTitle = HashMap<String, String>()
    protected val mdById = HashMap<String, String>()
    protected val mdQueries = Collections.synchronizedList(mutableListOf<String>())
    protected var mdDown = false
    /** Si no es null, MangaDex falla con este mensaje (como hacen las fuentes con direcciones y cabeceras). */
    protected var mdError: String? = null
    protected val muByTitle = HashMap<String, String>()
    protected val muSeries = HashMap<Long, String>()
    protected val muQueries = Collections.synchronizedList(mutableListOf<String>())

    protected fun respond(request: okhttp3.Request, code: Int, body: String = "") = Response.Builder().request(request)
        .protocol(Protocol.HTTP_1_1).code(code).message(if (code == 200) "OK" else "No")
        .body(body.toResponseBody("application/json".toMediaType())).build()

    protected val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val url = request.url
        val path = url.encodedPath
        // M6: renovación de la sesión y respuestas de la API con la llave (pruebas de credenciales).
        if (path.endsWith("/oauth2/token")) return@addInterceptor onToken?.invoke(request) ?: respond(request, 503)
        if (url.host == "api.myanimelist.net") onApi?.invoke(request)?.let { return@addInterceptor it }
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
                onPatch?.invoke("${request.method} $path")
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
                val offset = url.queryParameter("offset")
                // M4.3: las páginas siguientes se piden con «offset» (clave «texto@50»).
                if (offset == null) searches += q else pagesAsked += "$q@$offset"
                onSearch?.invoke()
                searchByQuery[offset?.let { "$q@$it" } ?: q] ?: """{"data":[]}"""
            }
            Regex(".*/v2/manga/(\\d+)$").matches(path) -> {
                onDetails?.invoke(url.pathSegments.last().toInt())
                byId[url.pathSegments.last().toInt()] ?: return@addInterceptor respond(request, 404, "{}")
            }
            else -> return@addInterceptor respond(request, 503)
        }
        respond(request, 200, body)
    }.build()

    protected lateinit var repository: MangaRepository
    protected lateinit var manager: ExtensionManager
    protected lateinit var mal: MalClient
    protected lateinit var sync: MalSync

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        context.getSharedPreferences(MalClient.PREFS, Context.MODE_PRIVATE).edit()
            .putString("access", "a").putString("refresh", "r").putString("user", "lector")
            .putLong("expires", System.currentTimeMillis() + 3_600_000).commit()
        manager = ExtensionManager(context, ExtensionRepoClient(http, json), http).also { it.start() }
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

    protected fun node(
        id: Int, title: String, type: String = "manhwa", en: String? = null, ja: String? = null, synonyms: List<String> = emptyList(),
        authors: List<Pair<String, String>> = emptyList(),
    ): String {
        val alt = "{\"synonyms\":[${synonyms.joinToString(",") { "\"$it\"" }}]" + (en?.let { ",\"en\":\"$it\"" } ?: "") + (ja?.let { ",\"ja\":\"$it\"" } ?: "") + "}"
        val people = authors.joinToString(",") { (first, last) -> "{\"node\":{\"first_name\":\"$first\",\"last_name\":\"$last\"},\"role\":\"Story\"}" }
        return "{\"id\":$id,\"title\":\"$title\",\"media_type\":\"$type\",\"alternative_titles\":$alt,\"authors\":[$people]}"
    }

    /** M4.3: una página llena de MyAnimeList que dice que hay más. */
    protected fun pageWithMore(vararg nodes: String) =
        "{\"data\":[${nodes.joinToString(",") { "{\"node\":$it}" }}],\"paging\":{\"next\":\"https://api.myanimelist.net/v2/manga?offset=50\"}}"

    protected fun page(vararg nodes: String) = "{\"data\":[${nodes.joinToString(",") { "{\"node\":$it}" }}]}"

    /** Una ficha de MangaDex (la fuente de lectura de la obra): título, otros títulos y, si se da, su número de MyAnimeList. */
    protected fun mdManga(id: String, title: String, alts: List<Pair<String, String>>, lang: String = "ko", malId: Int? = null) =
        "{\"id\":\"$id\",\"type\":\"manga\",\"attributes\":{\"title\":{\"en\":\"$title\"}," +
            "\"altTitles\":[${alts.joinToString(",") { (l, t) -> "{\"$l\":\"$t\"}" }}],\"originalLanguage\":\"$lang\"" +
            (malId?.let { ",\"links\":{\"mal\":\"$it\"}" } ?: "") + "},\"relationships\":[]}"

    protected suspend fun add(ref: String, title: String, lang: String = "ko"): String {
        val workId = repository.works.ensure(ref, title)
        db.libraryDao().upsert(LibraryEntity(workId, title, null, lang, ReadingStatus.READING.name, 1, 1, sourceId = ref))
        return workId
    }

    protected suspend fun titles(workId: String, vararg t: String) =
        db.workTitleDao().upsertAll(t.map { WorkTitleEntity(workId, TitleQueries.norm(it), it, WorkTitleEntity.PROVIDER, 1) })

    protected suspend fun malOf(workId: String) = repository.works.malRef(workId)

    protected suspend fun awaitReview() = withTimeout(60_000) {
        while (!sync.linkReview.value.finished) delay(20)
        sync.linkReview.value
    }
}
