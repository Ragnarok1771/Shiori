package com.mangamanhwa.app.data.mal

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.mangamanhwa.app.BuildConfig
import com.mangamanhwa.app.data.ReadingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.SecureRandom

// ---- Datos de la API de MyAnimeList (solo lo que usa Shiori) ----

@Serializable
private data class MalToken(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("expires_in") val expiresIn: Long = 3600,
)

@Serializable
private data class MalUser(val id: Int = 0, val name: String = "", val picture: String? = null)

@Serializable
private data class MalPicture(val medium: String? = null, val large: String? = null)

@Serializable
private data class MalAltTitles(
    val synonyms: List<String> = emptyList(),
    val en: String? = null,
    val ja: String? = null,
)

@Serializable
private data class MalMangaNode(
    val id: Int,
    val title: String,
    @SerialName("main_picture") val picture: MalPicture? = null,
    @SerialName("alternative_titles") val altTitles: MalAltTitles? = null,
    @SerialName("num_chapters") val numChapters: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val authors: List<MalAuthorRef> = emptyList(),
    val genres: List<MalGenre> = emptyList(),
    val nsfw: String? = null,
    val status: String? = null,
    /** «2023-05-10», «2023-05» o «2023» (si MyAnimeList lo sabe). */
    @SerialName("start_date") val startDate: String? = null,
    /** M4.4 §8: la entrada de tu lista (solo al pedirla con la cuenta). */
    @SerialName("my_list_status") val myListStatus: MalListStatus? = null,
)

@Serializable
private data class MalGenre(val name: String = "")

@Serializable
private data class MalAuthorRef(val node: MalPerson? = null, val role: String? = null)

@Serializable
private data class MalPerson(
    val id: Int = 0,
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
)

@Serializable
private data class MalListStatus(
    val status: String? = null,
    @SerialName("num_chapters_read") val chaptersRead: Int = 0,
    val score: Int = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
private data class MalListItem(val node: MalMangaNode, @SerialName("list_status") val listStatus: MalListStatus? = null)

@Serializable
private data class MalPaging(val next: String? = null)

@Serializable
private data class MalPage(val data: List<MalListItem> = emptyList(), val paging: MalPaging? = null)

/** Una obra de MyAnimeList (resultado de búsqueda o de la lista del usuario). */
data class MalEntry(
    val id: Int,
    val title: String,
    val altTitles: List<String>,
    val coverUrl: String?,
    val numChapters: Int,
    val status: ReadingStatus? = null,
    val chaptersRead: Int = 0,
    /** Última vez que el usuario la cambió en MyAnimeList (epoch ms). */
    val updatedAt: Long = 0,
    /** manga, manhwa, manhua, one_shot, doujinshi, novel, light_novel… */
    val mediaType: String? = null,
    /** Valoración del usuario (0 = sin valorar). */
    val score: Int = 0,
    /** Autores ("Nombre Apellido"), para no confundir obras con el mismo título. */
    val authors: List<String> = emptyList(),
    /** M4: los mismos autores con su papel («Story», «Art», «Story & Art») y su número de MyAnimeList. */
    val credits: List<com.mangamanhwa.app.data.people.Credit> = emptyList(),
    /** Géneros en inglés ("Action", "Romance"…). */
    val genres: List<String> = emptyList(),
    /** white, gray o black (si se pidió). */
    val nsfw: String? = null,
    /** Año en que empezó a publicarse (si se pidió y MyAnimeList lo sabe). */
    val startYear: Int? = null,
) {
    /** Las novelas no son cómics: Shiori no las lee. */
    val isNovel: Boolean get() = mediaType == "novel" || mediaType == "light_novel"

    /** País de origen (como lo guarda Shiori) según el tipo que dice MyAnimeList. */
    val originalLanguage: String?
        get() = when (mediaType) {
            "manhwa" -> "ko"
            "manhua" -> "zh"
            "manga", "one_shot", "doujinshi" -> "ja"
            else -> null
        }
}

/** Cuenta conectada. */
data class MalAccount(val name: String, val picture: String?)

/** Qué obra de MyAnimeList corresponde a cada obra de Shiori. malId = 0: se buscó y no se encontró. */
@Serializable
@Entity(tableName = "mal_links")
data class MalLinkEntity(
    @PrimaryKey val mangaId: String,
    val malId: Int,
    val malTitle: String,
    /** Capítulos leídos según MyAnimeList la última vez que se sincronizó. */
    val malChaptersRead: Int = 0,
    val checkedAt: Long,
    /** Hay cambios de Shiori sin enviar (no había internet, por ejemplo). */
    val dirty: Boolean = false,
    /**
     * Hasta qué capítulo de MyAnimeList ya se marcó como leído en Shiori. Así, si se desmarca un
     * capítulo a mano, no se vuelve a marcar solo (hasta que en MyAnimeList se avance más).
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val appliedRead: Int = 0,
    /** El estado en el que Shiori y MyAnimeList coincidían la última vez (para saber quién cambió). */
    val syncedStatus: String? = null,
    /** Valoración del usuario en MyAnimeList (0 = sin valorar). Shiori nunca la cambia. */
    @androidx.room.ColumnInfo(defaultValue = "0") val malScore: Int = 0,
    /**
     * Número de la cuenta de MyAnimeList a la que pertenecen los datos de este vínculo (capítulos
     * leídos, valoración, estado sincronizado). null = de antes de guardarse la cuenta. Con otra cuenta
     * conectada, el vínculo no se envía ni se mezcla: solo se pasa a la nueva si el usuario lo pide.
     */
    val account: Int? = null,
    /**
     * Con [malId] = 0: entrada de MyAnimeList que parece la obra, pero la coincidencia es dudosa
     * (varias con el mismo título, o de otro tipo). No se envía nada hasta que el usuario la confirme.
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val proposedMalId: Int = 0,
    /**
     * M3 §21: la quitaste de Shiori a propósito («Quitar de Shiori») y sigue en tu lista de MyAnimeList:
     * «Importar mi lista» no la vuelve a traer. Se olvida al volver a añadirla a la Biblioteca.
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val keptOut: Boolean = false,
    /**
     * M3 §21: la quitaste de tu lista de MyAnimeList desde Shiori: la sincronización no la vuelve a añadir allí
     * sola (aunque esté activado añadir automáticamente). Se olvida si vuelve a estar en tu lista.
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val offList: Boolean = false,
)

@Dao
interface MalLinkDao {
    @Query("SELECT * FROM mal_links WHERE mangaId = :mangaId")
    suspend fun get(mangaId: String): MalLinkEntity?

    @Query("SELECT * FROM mal_links WHERE mangaId = :mangaId")
    fun observe(mangaId: String): Flow<MalLinkEntity?>

    @Query("SELECT * FROM mal_links")
    suspend fun all(): List<MalLinkEntity>

    @Query("SELECT * FROM mal_links WHERE malId > 0")
    fun observeLinked(): Flow<List<MalLinkEntity>>

    @Query("SELECT * FROM mal_links")
    fun observeAll(): Flow<List<MalLinkEntity>>

    @Upsert
    suspend fun upsert(link: MalLinkEntity)

    /**
     * M6.1 §3: guarda [link] solo si la obra sigue con el mismo número y la misma cuenta: una decisión tomada mientras se
     * enviaba («Esta no es mi obra», otra vinculación) manda sobre lo que el envío traía.
     */
    @Transaction
    suspend fun upsertIfStill(link: MalLinkEntity): Boolean {
        val now = get(link.mangaId)
        if (now == null || now.malId != link.malId || now.account != link.account) return false
        upsert(link)
        return true
    }

    @Query("UPDATE mal_links SET dirty = :dirty WHERE mangaId = :mangaId")
    suspend fun setDirty(mangaId: String, dirty: Boolean)

    @Query("DELETE FROM mal_links")
    suspend fun clear()

    /** Al desconectar la cuenta: se conservan los vínculos, sin cambios pendientes ni estado sincronizado. */
    @Query("UPDATE mal_links SET dirty = 0, syncedStatus = NULL")
    suspend fun forgetSyncState()

    /** Los vínculos de antes de guardarse la cuenta pasan a la sesión que ya estaba conectada entonces. */
    @Query("UPDATE mal_links SET account = :account WHERE account IS NULL")
    suspend fun adoptUnowned(account: Int): Int

    /**
     * El usuario pidió pasar a esta cuenta el seguimiento de otra (o sin cuenta): se envía lo de
     * Shiori en la próxima sincronización (gana lo local; los capítulos leídos, el mayor).
     */
    @Query(
        "UPDATE mal_links SET account = :account, dirty = 1, syncedStatus = NULL " +
            "WHERE malId > 0 AND (account IS NULL OR account != :account)",
    )
    suspend fun transferTo(account: Int): Int

    @Upsert
    suspend fun upsertAll(links: List<MalLinkEntity>)

    @Query("DELETE FROM mal_links WHERE mangaId = :mangaId")
    suspend fun delete(mangaId: String)

    @Query("UPDATE mal_links SET keptOut = :kept WHERE mangaId = :mangaId")
    suspend fun setKeptOut(mangaId: String, kept: Boolean)
}

/** Estados de Shiori <-> estados de MyAnimeList. */
object MalStatus {
    fun toMal(status: ReadingStatus): String = when (status) {
        ReadingStatus.READING -> "reading"
        ReadingStatus.COMPLETED -> "completed"
        ReadingStatus.PAUSED -> "on_hold"
        ReadingStatus.DROPPED -> "dropped"
        ReadingStatus.PLANNED -> "plan_to_read"
    }

    fun fromMal(status: String?): ReadingStatus? = when (status) {
        "reading" -> ReadingStatus.READING
        "completed" -> ReadingStatus.COMPLETED
        "on_hold" -> ReadingStatus.PAUSED
        "dropped" -> ReadingStatus.DROPPED
        "plan_to_read" -> ReadingStatus.PLANNED
        else -> null
    }
}

/**
 * Conexión con la cuenta de MyAnimeList del usuario (OAuth con PKCE: Shiori nunca ve la contraseña).
 * Las llaves de acceso se guardan cifradas con una clave de Android Keystore ([TokenCipher]) en un
 * archivo privado que no entra en ninguna copia de seguridad (ni de Android ni de Shiori).
 */
class MalClient(
    context: Context,
    private val client: OkHttpClient,
    private val cipher: TokenCipher = KeystoreTokenCipher(),
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    private val refreshLock = Mutex()

    /**
     * M6.1 §4: número de la sesión (cada conexión y cada desconexión lo cambian). Lo que empezó con una sesión no se
     * termina con otra: no se reintenta con las llaves de otra cuenta, una respuesta antigua no cierra la sesión nueva y
     * una renovación antigua no pisa sus llaves. [sessionLock] hace que cambiar de sesión y guardar llaves no se crucen.
     */
    private val generation = java.util.concurrent.atomic.AtomicInteger()
    private val sessionLock = Any()

    init {
        sealPlainTokens()
    }

    init {
        // Sesión conectada con una versión que no guardaba el número de la cuenta.
        if (prefs.getString(KEY_REFRESH_SEALED, null) != null && !prefs.contains(KEY_USER_ID)) {
            prefs.edit().putBoolean(KEY_LEGACY, true).commit()
        }
    }

    private val _account = MutableStateFlow(
        prefs.getString(KEY_USER, null)?.takeIf { prefs.getString(KEY_REFRESH_SEALED, null) != null }
            ?.let { MalAccount(it, prefs.getString(KEY_PICTURE, null)) },
    )
    val account: StateFlow<MalAccount?> = _account.asStateFlow()

    /** La app se compiló con el Client ID de MyAnimeList (secreto de GitHub). */
    val configured: Boolean get() = BuildConfig.MAL_CLIENT_ID.isNotBlank()

    val connected: Boolean get() = _account.value != null

    /** Dirección de la web de MyAnimeList donde el usuario acepta conectar Shiori. */
    fun authorizeUrl(): String {
        // MyAnimeList solo admite el método "plain": el verificador va tal cual.
        val verifier = randomToken(64)
        val state = randomToken(16)
        prefs.edit().putString(KEY_VERIFIER, verifier).putString(KEY_STATE, state).apply()
        return Uri.parse(AUTH_URL).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", BuildConfig.MAL_CLIENT_ID)
            .appendQueryParameter("code_challenge", verifier)
            .appendQueryParameter("code_challenge_method", "plain")
            .appendQueryParameter("state", state)
            .appendQueryParameter("redirect_uri", REDIRECT_URI)
            .build().toString()
    }

    /** MyAnimeList vuelve a Shiori con "shiori://mal-callback?code=…&state=…". */
    suspend fun handleCallback(uri: Uri) = withContext(Dispatchers.IO) {
        uri.getQueryParameter("error")?.let { error ->
            throw IOException(if (error == "access_denied") "No se aceptó la conexión." else "MyAnimeList respondió: $error")
        }
        val code = uri.getQueryParameter("code") ?: throw IOException("MyAnimeList no devolvió el permiso.")
        val expected = prefs.getString(KEY_STATE, null)
        val verifier = prefs.getString(KEY_VERIFIER, null)
        if (expected == null || verifier == null || uri.getQueryParameter("state") != expected) {
            throw IOException("La conexión caducó. Vuelve a pulsar \"Conectar con MyAnimeList\".")
        }
        prefs.edit().remove(KEY_STATE).remove(KEY_VERIFIER).apply()
        val form = FormBody.Builder()
            .add("client_id", BuildConfig.MAL_CLIENT_ID)
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("code_verifier", verifier)
            .add("redirect_uri", REDIRECT_URI)
            .build()
        val token = tokenRequest(form)
        // Sesión nueva: hasta saber su cuenta no hay número de cuenta (nada se envía «a la cuenta anterior» con estas llaves).
        val gen = synchronized(sessionLock) {
            prefs.edit(commit = true) { remove(KEY_USER_ID) }
            saveToken(token)
            generation.incrementAndGet()
        }
        // Sin la cuenta no se guarda la sesión: unas llaves sin número de cuenta pasarían por una sesión antigua.
        val user = try {
            get<MalUser>("$API/users/@me?fields=picture")
        } catch (e: Exception) {
            logoutIf(gen)
            throw e
        }
        if (user.id <= 0) {
            logoutIf(gen)
            throw IOException("MyAnimeList no devolvió el número de la cuenta. Vuelve a conectar.")
        }
        // Conexión nueva: los vínculos sin cuenta no se dan por suyos (podrían ser de otra cuenta).
        synchronized(sessionLock) {
            if (generation.get() != gen) throw MalSessionChangedException()
            prefs.edit().putString(KEY_USER, user.name).putString(KEY_PICTURE, user.picture)
                .putInt(KEY_USER_ID, user.id).remove(KEY_LEGACY).commit()
            _account.value = MalAccount(user.name, user.picture)
        }
    }

    /** Número de la cuenta conectada si ya se conoce (sin pedirlo a MyAnimeList). */
    val knownAccountId: Int? get() = if (prefs.contains(KEY_USER_ID)) prefs.getInt(KEY_USER_ID, 0) else null

    /** La sesión es de una versión anterior y sus vínculos sin cuenta aún no se le han asignado. */
    val isLegacySession: Boolean get() = prefs.getBoolean(KEY_LEGACY, false)

    fun markLegacyAdopted() {
        prefs.edit().remove(KEY_LEGACY).commit()
    }

    /** Número de la cuenta conectada; si no se guardó (sesiones antiguas), se pide una vez a MyAnimeList. */
    suspend fun accountId(): Int {
        knownAccountId?.let { return it }
        val gen = generation.get()
        val user = get<MalUser>("$API/users/@me?fields=picture")
        if (user.id <= 0) throw IOException("MyAnimeList no devolvió el número de la cuenta.")
        // M6.1 §4: la respuesta de una sesión anterior no pone su número de cuenta a la sesión nueva.
        synchronized(sessionLock) {
            if (generation.get() != gen) throw MalSessionChangedException()
            prefs.edit().putInt(KEY_USER_ID, user.id).putString(KEY_USER, user.name).commit()
        }
        return user.id
    }

    /**
     * Cómo está guardada la sesión en este móvil (para comprobarlo desde Ajustes): cifrada con
     * Android Keystore, sin cifrar (versión antigua) o sin sesión. No muestra las llaves.
     */
    fun storageReport(): String {
        val plain = prefs.contains(KEY_ACCESS) || prefs.contains(KEY_REFRESH)
        val sealed = listOf(KEY_ACCESS_SEALED, KEY_REFRESH_SEALED).mapNotNull { prefs.getString(it, null) }
        return when {
            plain -> "Hay llaves sin cifrar (no debería ocurrir)."
            sealed.isEmpty() -> "No hay ninguna sesión guardada."
            sealed.size == 2 && sealed.all { it.startsWith("v1:") } ->
                "Cifrada con una clave de Android Keystore (AES-256-GCM); no hay llaves sin cifrar."
            else -> "La sesión guardada está incompleta o en un formato desconocido."
        }
    }

    fun logout() = synchronized(sessionLock) {
        generation.incrementAndGet()
        // M6: solo la sesión; las preferencias de la sincronización que comparten el archivo (p. ej. «Sincronizar sola»)
        // se conservan al caducar o revocarse la sesión.
        prefs.edit().apply {
            listOf(KEY_ACCESS, KEY_REFRESH, KEY_ACCESS_SEALED, KEY_REFRESH_SEALED, KEY_EXPIRES, KEY_USER, KEY_USER_ID,
                KEY_LEGACY, KEY_PICTURE, KEY_VERIFIER, KEY_STATE).forEach(::remove)
        }.apply()
        _account.value = null
    }

    /** Cierra la sesión solo si sigue siendo la [gen] (una respuesta antigua no cierra la de otra cuenta). */
    private fun logoutIf(gen: Int) = synchronized(sessionLock) { if (generation.get() == gen) logout() }

    /** [nsfw]: incluir obras +18 (solo para vincular obras de la biblioteca o con el +18 activado). */
    suspend fun search(query: String, nsfw: Boolean = true): List<MalEntry> = searchPage(query, 0, nsfw).first

    /** M4.3 §8: una página de resultados (50 desde [offset]) y si MyAnimeList tiene más. */
    suspend fun searchPage(query: String, offset: Int, nsfw: Boolean = true): Pair<List<MalEntry>, Boolean> {
        val q = searchText(query)
        if (q.length < 3) return emptyList<MalEntry>() to false
        val url = "$API/manga".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            // M4.2: 50 (antes 20): con títulos comunes la obra podía quedar fuera de la primera página.
            .addQueryParameter("limit", "$SEARCH_PAGE")
            .apply { if (offset > 0) addQueryParameter("offset", "$offset") }
            .addQueryParameter("nsfw", nsfw.toString())
            .addQueryParameter("fields", "alternative_titles,num_chapters,media_type,authors{first_name,last_name},start_date")
            .build().toString()
        // M4: datos públicos: con la cuenta o, sin ella, con el Client ID (nunca toca la lista del usuario).
        val page = json.decodeFromString<MalPage>(publicGet(url))
        return page.data.map { it.toEntry() } to (page.paging?.next != null)
    }

    /**
     * Una obra por su número de MyAnimeList. Si no existe, falla con "Esa obra no existe en
     * MyAnimeList."; null si es +18 y [nsfw] es false.
     */
    suspend fun byId(malId: Int, nsfw: Boolean = true): MalEntry? {
        if (malId <= 0) return null
        val url = "$API/manga/$malId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "alternative_titles,num_chapters,media_type,authors{first_name,last_name},nsfw,start_date")
            .build().toString()
        val node = json.decodeFromString<MalMangaNode>(publicGet(url))
        // "white" = para todo público; "gray"/"black" = con contenido para adultos.
        if (!nsfw && node.nsfw != null && node.nsfw != "white") return null
        return MalListItem(node).toEntry()
    }

    /** Se pueden pedir datos públicos de MyAnimeList: con la cuenta conectada o, sin ella, con el Client ID. */
    val canQueryPublic: Boolean get() = connected || configured

    /**
     * Metadatos de una obra por su número (auditoría v1.0.74 §4): tipo, títulos, autores, géneros,
     * clasificación (nsfw), capítulos y estado. Con la cuenta conectada va con ella; sin cuenta, con el
     * Client ID de la app (solo datos públicos: nunca toca la lista del usuario). Falla con
     * "Esa obra no existe en MyAnimeList." si el número no existe.
     */
    suspend fun metadata(malId: Int, now: Long = System.currentTimeMillis()): MalMetaEntity {
        require(malId > 0)
        val url = "$API/manga/$malId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "alternative_titles,media_type,genres,nsfw,authors{first_name,last_name},num_chapters,status,main_picture")
            .build().toString()
        val body = publicGet(url)
        val node = json.decodeFromString<MalMangaNode>(body)
        val entry = MalListItem(node).toEntry()
        return MalMetaEntity(
            malId = node.id,
            title = node.title,
            altTitles = entry.altTitles.joinToString("|") { it.replace('|', '/') },
            mediaType = node.mediaType,
            genres = entry.genres.joinToString("|"),
            nsfw = node.nsfw,
            authors = entry.authors.joinToString("|"),
            numChapters = node.numChapters,
            status = node.status,
            fetchedAt = now,
            picture = node.picture?.large ?: node.picture?.medium,
            pictureChecked = true,
        )
    }

    /** Toda la lista de mangas del usuario. */
    suspend fun myList(account: Int? = null): List<MalEntry> {
        val result = mutableListOf<MalEntry>()
        var next: String? = "$API/users/@me/mangalist".toHttpUrl().newBuilder()
            .addQueryParameter("limit", "1000")
            .addQueryParameter("nsfw", "true")
            .addQueryParameter("fields", "list_status,alternative_titles,num_chapters,media_type,authors{first_name,last_name},genres")
            .build().toString()
        var pages = 0
        while (next != null && pages < 20) {
            val page = get<MalPage>(next, account)
            result += page.data.map { it.toEntry() }
            next = page.paging?.next
            pages++
        }
        return result
    }

    /**
     * M4.4 §8: cómo está [malId] en tu lista de MyAnimeList (null = no está en ella). Una sola consulta, con la cuenta.
     */
    suspend fun listStatus(malId: Int, account: Int? = null): MalEntry? {
        require(malId > 0)
        val url = "$API/manga/$malId".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "my_list_status,alternative_titles,num_chapters,media_type")
            .build().toString()
        val node = get<MalMangaNode>(url, account)
        return node.myListStatus?.let { MalListItem(node, it).toEntry() }
    }

    /** Cambia el estado y los capítulos leídos de una obra en la lista del usuario. */
    /**
     * Cambia la entrada [malId] de la lista del usuario (la crea si no estaba). Solo se envían los campos
     * dados: nunca se borra nada de la lista.
     */
    suspend fun update(malId: Int, status: ReadingStatus?, chaptersRead: Int?, account: Int) {
        if (status == null && chaptersRead == null) return
        val form = FormBody.Builder()
        if (status != null) form.add("status", MalStatus.toMal(status))
        if (chaptersRead != null) form.add("num_chapters_read", chaptersRead.toString())
        send(account) { token ->
            Request.Builder().url("$API/manga/$malId/my_list_status")
                .header("Authorization", "Bearer $token")
                .patch(form.build())
                .build()
        }
    }

    /**
     * M3 §21: quita la obra [malId] de tu lista de MyAnimeList. Solo se llama cuando lo pides tú, con
     * confirmación. Si ya no estaba en la lista (MyAnimeList responde 404), cuenta como quitada. Cualquier otro
     * fallo (sin conexión, sesión caducada, error del servidor) lanza su error: nunca se da por hecho.
     */
    suspend fun removeFromList(malId: Int, account: Int) {
        require(malId > 0)
        send(account, allowMissing = true) { token ->
            Request.Builder().url("$API/manga/$malId/my_list_status")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
        }
    }

    private fun MalListItem.toEntry() = MalEntry(
        id = node.id,
        title = node.title,
        altTitles = listOfNotNull(node.altTitles?.en, node.altTitles?.ja).filter { it.isNotBlank() } +
            node.altTitles?.synonyms.orEmpty(),
        coverUrl = node.picture?.large ?: node.picture?.medium,
        numChapters = node.numChapters,
        status = MalStatus.fromMal(listStatus?.status),
        chaptersRead = listStatus?.chaptersRead ?: 0,
        mediaType = node.mediaType,
        score = listStatus?.score ?: 0,
        authors = node.authors.mapNotNull { a ->
            a.node?.let { "${it.firstName} ${it.lastName}".trim() }?.takeIf { it.isNotEmpty() }
        },
        credits = com.mangamanhwa.app.data.people.Credit.merged(
            node.authors.mapNotNull { a ->
                val p = a.node ?: return@mapNotNull null
                val name = "${p.firstName} ${p.lastName}".trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                com.mangamanhwa.app.data.people.Credit(name, com.mangamanhwa.app.data.people.CreditRole.parse(a.role), p.id.takeIf { it > 0 }?.let { "mal:$it" })
            },
        ),
        genres = node.genres.map { it.name }.filter { it.isNotBlank() },
        nsfw = node.nsfw,
        startYear = node.startDate?.take(4)?.toIntOrNull(),
        updatedAt = listStatus?.updatedAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() } ?: 0,
    )

    /**
     * Una consulta de datos públicos (catálogo): con la cuenta conectada va con ella; sin cuenta, con el Client
     * ID de la app. Nunca lee ni cambia la lista del usuario.
     */
    private suspend fun publicGet(url: String): String = if (connected) {
        send { token -> Request.Builder().url(url).header("Authorization", "Bearer $token").build() }
    } else {
        if (!configured) throw IOException("MyAnimeList no está disponible en esta versión.")
        withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url(url).header("X-MAL-CLIENT-ID", BuildConfig.MAL_CLIENT_ID).build()).execute().use { r ->
                val text = r.body.string()
                when {
                    r.isSuccessful -> text
                    r.code == 404 -> throw MalNotFoundException()
                    r.code == 429 -> throw IOException("MyAnimeList pide esperar un poco. Inténtalo en unos minutos.")
                    r.code >= 500 -> throw IOException("MyAnimeList no responde ahora mismo (error ${r.code}).")
                    else -> throw IOException("MyAnimeList respondió con un error (${r.code}).")
                }
            }
        }
    }

    private suspend inline fun <reified T> get(url: String, account: Int? = null): T {
        val body = send(account) { token -> Request.Builder().url(url).header("Authorization", "Bearer $token").build() }
        return json.decodeFromString(body)
    }

    /**
     * Hace la petición con la llave de acceso; si caducó, la renueva una vez y lo intenta de nuevo. M6.1 §4: [account]
     * es la cuenta para la que se hace (cambios de tu lista); si la sesión o la cuenta cambian antes de enviarla o del
     * reintento, no se envía con la otra cuenta ([MalSessionChangedException]).
     */
    private suspend fun send(account: Int? = null, allowMissing: Boolean = false, build: (String) -> Request): String = withContext(Dispatchers.IO) {
        val gen = generation.get()
        val token = validToken(gen)
        checkSession(gen, account)
        client.newCall(build(token)).execute().use { response ->
            if (response.code != 401) return@withContext readOrThrow(response, allowMissing, gen)
        }
        // M6: si otra petición ya la renovó mientras tanto, se usa esa (una sola renovación para varios 401 a la vez).
        val fresh = refresh(force = true, stale = token, gen = gen)
        checkSession(gen, account)
        client.newCall(build(fresh)).execute().use { readOrThrow(it, allowMissing, gen) }
    }

    /** Sigue la misma sesión [gen] y, si se da, la misma cuenta [account]. */
    private fun checkSession(gen: Int, account: Int?) {
        if (generation.get() != gen || (account != null && knownAccountId != account)) throw MalSessionChangedException()
    }

    private fun readOrThrow(response: okhttp3.Response, allowMissing: Boolean, gen: Int): String {
        val body = response.body.string()
        return when {
            response.isSuccessful -> body
            allowMissing && response.code == 404 -> body
            response.code == 401 -> {
                // La respuesta es de la sesión [gen]: si ya hay otra (otra cuenta o reconexión), no la cierra.
                if (generation.get() != gen) throw MalSessionChangedException()
                logoutIf(gen)
                throw IOException("La sesión de MyAnimeList caducó. Vuelve a conectar la cuenta en Ajustes.")
            }
            response.code == 404 -> throw MalNotFoundException()
            response.code == 429 -> throw IOException("MyAnimeList pide esperar un poco. Inténtalo en unos minutos.")
            response.code >= 500 -> throw IOException("MyAnimeList no responde ahora mismo (error ${response.code}).")
            else -> throw IOException("MyAnimeList respondió con un error (${response.code}).")
        }
    }

    /**
     * Las versiones anteriores de Shiori guardaban las llaves sin cifrar: se cifran y se borran las
     * originales. Si este móvil no puede cifrarlas, se borran igualmente (habrá que volver a conectar).
     */
    private fun sealPlainTokens() {
        val access = prefs.getString(KEY_ACCESS, null)
        val refresh = prefs.getString(KEY_REFRESH, null)
        if (access == null && refresh == null) return
        val editor = prefs.edit().remove(KEY_ACCESS).remove(KEY_REFRESH)
        try {
            if (access != null) editor.putString(KEY_ACCESS_SEALED, cipher.encrypt(access))
            if (refresh != null) editor.putString(KEY_REFRESH_SEALED, cipher.encrypt(refresh))
        } catch (_: Exception) {
            editor.remove(KEY_ACCESS_SEALED).remove(KEY_REFRESH_SEALED).remove(KEY_EXPIRES)
        }
        editor.commit()
    }

    /** Lee una llave cifrada; si ya no se puede descifrar (p. ej. se borró la clave), la sesión se cierra. */
    private fun readSealed(key: String): String? {
        val sealed = prefs.getString(key, null) ?: return null
        return try {
            cipher.decrypt(sealed)
        } catch (_: Exception) {
            logout()
            throw IOException("La sesión de MyAnimeList caducó. Vuelve a conectar la cuenta en Ajustes.")
        }
    }

    private suspend fun validToken(gen: Int): String {
        val token = readSealed(KEY_ACCESS_SEALED) ?: throw IOException("No hay ninguna cuenta de MyAnimeList conectada.")
        // Se renueva un poco antes de que caduque.
        if (System.currentTimeMillis() < prefs.getLong(KEY_EXPIRES, 0) - 60_000) return token
        return refresh(force = false, gen = gen)
    }

    private suspend fun refresh(force: Boolean, stale: String? = null, gen: Int): String = refreshLock.withLock {
        // M6.1 §4: una renovación pedida por otra sesión (antes de desconectar o de conectar otra cuenta) no se hace.
        // Las llaves se leen de la misma sesión [gen]: nunca se gasta la llave de renovación de otra cuenta.
        val (current, refreshToken) = synchronized(sessionLock) {
            if (generation.get() != gen) throw MalSessionChangedException()
            readSealed(KEY_ACCESS_SEALED) to readSealed(KEY_REFRESH_SEALED)
        }
        if (!force && current != null && System.currentTimeMillis() < prefs.getLong(KEY_EXPIRES, 0) - 60_000) {
            return current
        }
        if (force && stale != null && current != null && current != stale) return current
        refreshToken ?: throw IOException("No hay ninguna cuenta de MyAnimeList conectada.")
        val form = FormBody.Builder()
            .add("client_id", BuildConfig.MAL_CLIENT_ID)
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        val token = try {
            tokenRequest(form)
        } catch (e: MalAuthException) {
            if (generation.get() != gen) throw MalSessionChangedException()
            logoutIf(gen)
            throw IOException("La sesión de MyAnimeList caducó. Vuelve a conectar la cuenta en Ajustes.", e)
        }
        // Si mientras se renovaba se desconectó o se conectó otra cuenta, estas llaves ya no se guardan.
        synchronized(sessionLock) {
            if (generation.get() != gen) throw MalSessionChangedException()
            saveToken(token)
        }
        token.accessToken
    }

    private class MalAuthException(message: String) : IOException(message)

    /** La obra ya no existe en MyAnimeList (404): MyAnimeList respondió; reintentar no cambia nada. */
    class MalNotFoundException : IOException("Esa obra no existe en MyAnimeList.")

    /** M6.1 §4: la sesión cambió (otra cuenta, desconexión o reconexión) mientras se hacía una petición: no se envió con la otra. */
    class MalSessionChangedException : IOException(
        "La cuenta de MyAnimeList cambió mientras se enviaba: no se envió nada con la otra cuenta y queda pendiente.",
    )

    private suspend fun tokenRequest(form: FormBody): MalToken = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(TOKEN_URL).post(form).build()
        client.newCall(request).execute().use { response ->
            val body = response.body.string()
            // M6.1 §6: OAuth 2.0 (RFC 6749 §5.2) responde 400 «invalid_grant» a una autorización caducada o revocada y 401 a un
            // cliente no válido; la documentación de MyAnimeList no dice qué significa un 403 al renovar. Solo 400 y 401
            // cierran la sesión; el resto (403, 408, 429…) la conserva y se reintenta más tarde.
            if (response.code == 400 || response.code == 401) {
                throw MalAuthException("MyAnimeList no aceptó la conexión (${response.code}).")
            }
            if (response.code == 403) {
                throw IOException("MyAnimeList denegó la renovación de la sesión (403). Inténtalo más tarde; si sigue, vuelve a conectar la cuenta en Ajustes.")
            }
            if (!response.isSuccessful) throw IOException("MyAnimeList no responde ahora mismo (error ${response.code}).")
            json.decodeFromString<MalToken>(body)
        }
    }

    private fun saveToken(token: MalToken) {
        val access: String
        val refresh: String
        try {
            access = cipher.encrypt(token.accessToken)
            refresh = cipher.encrypt(token.refreshToken)
        } catch (e: Exception) {
            throw IOException("Este móvil no permitió guardar la sesión de forma segura.", e)
        }
        prefs.edit()
            .putString(KEY_ACCESS_SEALED, access)
            .putString(KEY_REFRESH_SEALED, refresh)
            .putLong(KEY_EXPIRES, System.currentTimeMillis() + token.expiresIn * 1000)
            .commit()
    }

    companion object {
        /**
         * MyAnimeList no acepta búsquedas de más de 64 caracteres: se corta en el último espacio (no a mitad de palabra,
         * que no encontraría nada).
         */
        internal fun searchText(query: String): String {
            val q = query.trim().replace(Regex("\\s+"), " ")
            if (q.length <= 64) return q
            val cut = q.take(64)
            return cut.substringBeforeLast(' ').takeIf { it.length >= 3 } ?: cut
        }

        /** Resultados por página de búsqueda (el máximo que admite MyAnimeList es 100). */
        const val SEARCH_PAGE = 50

        /** Archivo privado con las llaves (excluido de las copias de Android y de las de Shiori). */
        const val PREFS = "mal_auth"
        const val REDIRECT_URI = "shiori://mal-callback"
        private const val AUTH_URL = "https://myanimelist.net/v1/oauth2/authorize"
        private const val TOKEN_URL = "https://myanimelist.net/v1/oauth2/token"
        private const val API = "https://api.myanimelist.net/v2"
        /** Llaves sin cifrar de versiones anteriores (solo se leen para cifrarlas y borrarlas). */
        private const val KEY_ACCESS = "access"
        private const val KEY_REFRESH = "refresh"
        private const val KEY_ACCESS_SEALED = "access_sealed"
        private const val KEY_REFRESH_SEALED = "refresh_sealed"
        private const val KEY_EXPIRES = "expires"
        private const val KEY_USER = "user"
        private const val KEY_USER_ID = "user_id"
        /** La sesión venía de una versión que no guardaba el número de la cuenta. */
        private const val KEY_LEGACY = "legacy_session"
        private const val KEY_PICTURE = "picture"
        private const val KEY_VERIFIER = "verifier"
        private const val KEY_STATE = "state"

        private const val TOKEN_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

        fun randomToken(length: Int): String {
            val random = SecureRandom()
            return String(CharArray(length) { TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)] })
        }
    }
}
