package com.mangamanhwa.app.data.covers

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.withTransaction
import androidx.core.net.toUri
import com.mangamanhwa.app.data.local.AppDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

/*
 * M4 §3–6: la portada de una obra es independiente de su fuente de lectura. Una fuente puede tener todos los
 * capítulos y ninguna portada; otra, la portada y un hueco en los capítulos. Shiori lee de la primera y enseña
 * la portada de la segunda (o de MyAnimeList), sin cambiar la fuente, los capítulos, el progreso, las
 * descargas, el vínculo con MyAnimeList ni la identidad. La portada elegida por el usuario nunca se cambia sola.
 */

/** De dónde sale la portada que se ve (M4 §5: se conserva la procedencia). */
enum class CoverOrigin(val label: String) {
    USER("Elegida por ti"),
    READ("Tu fuente de lectura"),
    MAL("MyAnimeList"),
    LINKED("Otra fuente vinculada"),
    MANGADEX("MangaDex"),
    /** La que ya tenía guardada la obra (de antes de M4: no se sabe de dónde salió). */
    STORED("Guardada en Shiori"),
    NONE("Sin portada"),
    ;

    companion object {
        fun from(raw: String?): CoverOrigin = entries.firstOrNull { it.name == raw } ?: STORED
    }
}

/**
 * Lo que sabe Shiori de la portada de cada obra (por su identidad permanente): la que se usa ([url], también
 * copiada en la Biblioteca), de dónde salió ([origin], [originRef]: la referencia de la fuente o «mal:<número>»),
 * si la eligió el usuario ([manual]), las direcciones que se comprobó que no sirven ([failed], separadas por
 * espacios, las 8 últimas) y cuándo se buscó la última vez sin que se pidiera ([checkedAt]).
 */
@Serializable
@Entity(tableName = "work_covers")
data class WorkCoverEntity(
    @PrimaryKey val workId: String,
    val url: String?,
    val origin: String,
    val originRef: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val manual: Boolean = false,
    val updatedAt: Long,
    val failed: String = "",
    @androidx.room.ColumnInfo(defaultValue = "0") val checkedAt: Long = 0,
) {
    val failedUrls: List<String> get() = failed.split(' ').filter { it.isNotBlank() }

    fun withFailed(url: String): WorkCoverEntity =
        copy(failed = (failedUrls.filter { it != url } + url).takeLast(MAX_FAILED).joinToString(" "))

    val originKind: CoverOrigin get() = CoverOrigin.from(origin)

    companion object {
        const val MAX_FAILED = 8
    }
}

@Dao
interface CoverDao {
    @Query("SELECT * FROM work_covers WHERE workId = :workId")
    suspend fun get(workId: String): WorkCoverEntity?

    @Query("SELECT * FROM work_covers WHERE workId = :workId")
    fun observe(workId: String): Flow<WorkCoverEntity?>

    @Query("SELECT * FROM work_covers")
    suspend fun all(): List<WorkCoverEntity>

    @Query("SELECT * FROM work_covers WHERE manual = 1")
    suspend fun manual(): List<WorkCoverEntity>

    @Upsert
    suspend fun upsert(entity: WorkCoverEntity)

    @Query("UPDATE library SET coverUrl = :url WHERE mangaId = :workId")
    suspend fun setLibraryCover(workId: String, url: String?)

    @Query("UPDATE works SET coverUrl = :url WHERE id = :workId")
    suspend fun setWorkCover(workId: String, url: String?)

    @Query("SELECT coverUrl FROM library WHERE mangaId = :workId")
    suspend fun libraryCover(workId: String): String?

    @Query("SELECT coverUrl FROM works WHERE id = :workId")
    suspend fun workCover(workId: String): String?
}

/** Una portada posible de una obra y de dónde sale. [note]: lo que conviene saber antes de elegirla. */
data class CoverCandidate(
    val url: String,
    val origin: CoverOrigin,
    val ref: String? = null,
    /** Nombre de la fuente (para que se sepa de cuál es). */
    val sourceName: String? = null,
    val note: String? = null,
)

/** Resultado de comprobar una imagen: sirve, no sirve (4xx, no es una imagen…) o no se pudo saber (red). */
enum class CoverCheck { VALID, INVALID, UNREACHABLE }

object CoverUrls {
    private val SCHEMES = listOf("https://", "http://", "shiori-ext://", "shiori-dl://", "file:", "content:")

    /** Una dirección que se puede intentar cargar (no nula, no vacía, con un esquema que Shiori sabe cargar). */
    fun usable(url: String?): Boolean {
        val u = url?.trim() ?: return false
        if (u.isEmpty() || u.any { it.isWhitespace() }) return false
        return SCHEMES.any { u.startsWith(it, ignoreCase = true) } && u.length > 10 && ExtCovers.plausible(u)
    }
}

/**
 * M4 (complemento de portadas): las direcciones de portada que dan las extensiones. Algunas webs ponen en la ficha
 * una imagen de relleno mientras cargan la buena («lazy.gif», «placeholder.png», un «data:» de 1×1) o una dirección
 * relativa («/wp-content/…», «//cdn…»); antes se daban por buenas y sustituían a la portada que sí se veía en la
 * búsqueda. Se aplica a todas las extensiones, sin excepciones por web ni por título.
 */
object ExtCovers {
    private val BAD_PREFIXES = listOf("data:", "blob:", "about:", "javascript:", "file:", "content:")
    private val PLACEHOLDER = Regex(
        "(?i)^(placeholder|lazy|lazyload|lazy[-_]?load|loading|loader|spinner|blank|empty|" +
            "no[-_]?(image|img|cover|thumb|thumbnail|photo|poster)([-_]?(available|found))?|image[-_]?not[-_]?(available|found)|" +
            "noimage|nocover|nothumb|default([-_](cover|image|img|thumb|thumbnail|poster))?|spacer|transparent|pixel|1x1|dummy)" +
            "([-_.@]?(\\d+(x\\d+)?|min|sm|small|lg|large|v\\d+|[23]x|dark|light))?\\.(gif|png|svg|jpe?g|webp)$",
    )

    /**
     * La dirección absoluta de una portada tal como la da la fuente ([raw]), o null si no sirve: vacía, de relleno,
     * «data:»/«blob:», vectorial (.svg) o relativa sin poder completarla con [baseUrl] (la web de la fuente).
     */
    fun normalize(raw: String?, baseUrl: String?): String? {
        val u = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = u.lowercase()
        if (BAD_PREFIXES.any { lower.startsWith(it) }) return null
        val absolute = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> u
            u.startsWith("//") -> "https:$u"
            else -> baseUrl?.trim()?.trimEnd('/')?.takeIf { it.startsWith("http", ignoreCase = true) }?.let { base ->
                if (u.startsWith("/")) {
                    val origin = Regex("^(https?://[^/]+)", RegexOption.IGNORE_CASE).find(base)?.value ?: return null
                    origin + u
                } else {
                    "$base/$u"
                }
            } ?: return null
        }
        return absolute.takeIf { plausibleRaw(it) }
    }

    /**
     * La portada que queda al leer la ficha: la que ya se veía ([known], de la búsqueda o la Biblioteca) si es válida;
     * si no, la de la ficha ([detail]). Devuelve también la de la ficha cuando es distinta, como alternativa (se
     * comprobará antes de usarla si la primera deja de servir).
     */
    fun pick(known: String?, detail: String?): Pair<String?, String?> {
        val k = known?.takeIf { CoverUrls.usable(it) }
        val d = detail?.takeIf { CoverUrls.usable(it) }
        return (k ?: d) to d?.takeIf { k != null && it != k }
    }

    /** Una dirección http(s) que no es una imagen de relleno. */
    fun plausibleRaw(url: String): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
        val path = lower.substringBefore('#').substringBefore('?')
        val host = path.removePrefix("https://").removePrefix("http://").substringBefore('/')
        if (host.isEmpty() || '.' !in host && host != "localhost") return false
        val name = path.substringAfterLast('/', "")
        if (name.endsWith(".svg")) return false
        return !PLACEHOLDER.matches(name)
    }

    /** Para cualquier portada guardada: las de extensión («shiori-ext://cover/…?u=…») deben llevar dentro una dirección válida. */
    fun plausible(url: String): Boolean {
        val lower = url.lowercase()
        return when {
            lower.startsWith("shiori-ext://cover/") -> {
                val inner = runCatching { url.toUri().getQueryParameter("u") }.getOrNull()
                inner != null && plausibleRaw(inner)
            }
            lower.startsWith("https://") || lower.startsWith("http://") -> plausibleRaw(url)
            else -> true
        }
    }
}

/**
 * Si un fallo al cargar una imagen dice que la imagen no sirve (un 404, datos que no son una imagen) o solo que
 * ahora no se llega (sin red, tiempo agotado, error del servidor). Ante la duda, «no se pudo saber»: nunca se
 * cambia una portada por un corte de red.
 */
object CoverErrors {
    fun classify(error: Throwable?): CoverCheck {
        if (error == null) return CoverCheck.UNREACHABLE
        val chain = generateSequence(error) { it.cause.takeIf { c -> c !== it } }.take(8).toList()
        chain.firstNotNullOfOrNull { httpCode(it) }?.let { code ->
            return if (code in 400..499 && code != 408 && code != 429) CoverCheck.INVALID else CoverCheck.UNREACHABLE
        }
        if (chain.any { it is java.io.IOException || it is java.util.concurrent.TimeoutException }) return CoverCheck.UNREACHABLE
        // Lo demás (no se pudo descodificar, no es una imagen…) dice que esa dirección no da una imagen válida.
        return CoverCheck.INVALID
    }

    /** Un corte de red (sin respuesta del servidor), no un error del catálogo (HTTP 4xx/5xx u otro). */
    fun connection(error: Throwable): Boolean {
        val chain = generateSequence(error) { it.cause.takeIf { c -> c !== it } }.take(8).toList()
        return chain.none { httpCode(it) != null || Regex("\\b[45]\\d\\d\\b").containsMatchIn(it.message.orEmpty()) } &&
            chain.any { it is java.io.IOException }
    }

    /** El código HTTP de una excepción de Coil, OkHttp o las extensiones (sin depender de sus clases). */
    private fun httpCode(t: Throwable): Int? {
        if (!t.javaClass.simpleName.contains("HttpException")) return null
        return runCatching { t.javaClass.getMethod("getCode").invoke(t) as? Int }.getOrNull()
            ?: runCatching {
                val response = t.javaClass.getMethod("getResponse").invoke(t)
                response?.javaClass?.getMethod("getCode")?.invoke(response) as? Int
            }.getOrNull()
            ?: Regex("\\b([45]\\d\\d)\\b").find(t.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
    }
}

/**
 * Las portadas que se pueden pedir de una obra, por orden (M4 §4): la de su fuente de lectura, la de
 * MyAnimeList (con un vínculo fiable), las de otras fuentes vinculadas y confirmadas como la misma obra y la de
 * MangaDex (solo si su número de MyAnimeList es el de la obra). [broad]: para la lista de elegir a mano también
 * se ofrecen resultados de MangaDex con el mismo título (avisando de que hay que comprobarlos); nunca se
 * eligen solos.
 */
interface CoverSources {
    suspend fun active(workId: String): CoverCandidate?

    /**
     * Otras portadas de la misma fuente de lectura cuando la de su ficha no sirve: la que se vio en sus resultados
     * de búsqueda o la que daba la ficha antes (sin cambiar la fuente). Por defecto, ninguna.
     */
    suspend fun activeAlternatives(workId: String): List<CoverCandidate> = emptyList()
    suspend fun mal(workId: String): CoverCandidate?
    suspend fun linked(workId: String): List<CoverCandidate>
    suspend fun mangaDex(workId: String, broad: Boolean): List<CoverCandidate>

    /** «Volver a buscar portadas» (M4.1 §6): más títulos y más resultados que la búsqueda normal. Por defecto, la normal. */
    suspend fun mangaDexWide(workId: String): List<CoverCandidate> = mangaDex(workId, broad = true)

    /**
     * M4.2 §8: antes de «Volver a buscar portadas», vuelve a pedir la ficha de la fuente de lectura sin caché (trae su
     * portada actual y los títulos alternativos de su descripción, aunque la ficha no se haya abierto). Por defecto, nada.
     */
    suspend fun refresh(workId: String) {}

    /** M4.1 §6: por qué no se ofrece la portada de MyAnimeList (p. ej. identidad por confirmar); null = nada que decir. */
    suspend fun identityNote(workId: String): String? = null
}

/**
 * M4.1 §6: lo encontrado al buscar portadas para elegir a mano y lo que no se pudo consultar (error de conexión,
 * catálogo inaccesible, búsqueda sin terminar, identidad por confirmar), para que el selector diga cada cosa.
 */
data class CoverSearch(
    val candidates: List<CoverCandidate>,
    val problems: List<String>,
    /** M4.2 §8: la portada que se ve ahora (va primera en [candidates]) y si la eligió el usuario. */
    val current: String? = null,
    val manual: Boolean = false,
)

/** Cómo terminó una búsqueda automática de portada. */
enum class CoverOutcome { KEPT_MANUAL, KEPT, CHANGED, NONE, OFFLINE }

/**
 * Busca, comprueba y guarda la portada de las obras (M4 §4–6).
 *
 * - Orden: la elegida por el usuario; la ya guardada si sirve; su fuente de lectura; MyAnimeList; otras fuentes
 *   vinculadas; MangaDex; y si no hay ninguna, la imagen genérica de la app (sin dirección).
 * - Cada candidata se comprueba cargándola de verdad ([verify]) antes de usarla: una dirección que da error o
 *   que no es una imagen no se guarda, y queda apuntada para no volver a probarla.
 * - Pocas obras a la vez ([PARALLEL]), cada fuente con su tiempo máximo, una vez por obra y sesión en lo
 *   automático y, si no se encontró nada, no se vuelve a buscar sola hasta pasados [RETRY_MS].
 * - Sin conexión no se busca nada (ni se da por mala ninguna portada).
 * - La portada válida ya guardada no se vuelve a pedir al abrir la Biblioteca (va en la caché de imágenes).
 */
class CoverResolver(
    private val db: AppDatabase,
    private val sources: CoverSources,
    private val verify: suspend (String) -> CoverCheck,
    private val online: () -> Boolean = { true },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = db.coverDao()
    private val gate = Semaphore(PARALLEL)
    private val attempted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val reported = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    @Volatile var automaticThisSession = 0
        private set

    /** Cuántas veces se ha pedido una portada a una fuente (para las pruebas: nada de consultas masivas). */
    @Volatile var lookups = 0
        private set

    private val _working = MutableStateFlow<Set<String>>(emptySet())

    /** Obras cuya portada se está buscando ahora (la ficha enseña «Buscando portada…»). */
    val working: StateFlow<Set<String>> = _working.asStateFlow()

    fun observe(workId: String): Flow<WorkCoverEntity?> = dao.observe(workId)

    suspend fun get(workId: String): WorkCoverEntity? = dao.get(workId)

    /** La portada que se ve ahora de la obra (la de la Biblioteca o, si no está, la de su identidad). */
    private suspend fun shown(workId: String): String? = dao.libraryCover(workId) ?: dao.workCover(workId)

    /** La eligió el usuario (nada automático la cambia). */
    suspend fun isManual(workId: String): Boolean = dao.get(workId)?.manual == true

    /**
     * Busca una portada válida para [workId] por el orden de [CoverSources]. Sin [force], si la que tiene sirve
     * (no está vacía, tiene un esquema válido y no se comprobó que falla) se queda como está sin pedir nada.
     */
    suspend fun resolve(workId: String, force: Boolean = false): CoverOutcome {
        val row = dao.get(workId)
        if (row?.manual == true) return CoverOutcome.KEPT_MANUAL
        val current = shown(workId)
        val failed = row?.failedUrls.orEmpty().toSet()
        if (!force && CoverUrls.usable(current) && current !in failed) {
            if (row == null && current != null) dao.upsert(WorkCoverEntity(workId, current, CoverOrigin.STORED.name, updatedAt = now()))
            return CoverOutcome.KEPT
        }
        if (!online()) return CoverOutcome.OFFLINE
        _working.update { it + workId }
        try {
            gate.withPermit {
                for (step in steps()) {
                    val candidates = try {
                        step(workId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    for (c in candidates) {
                        if (!CoverUrls.usable(c.url) || c.url in failed) continue
                        when (verify(c.url)) {
                            CoverCheck.VALID -> {
                                // Mientras se comprobaba, el usuario pudo elegir una a mano: esa no se toca.
                                return if (apply(workId, c, manual = false)) CoverOutcome.CHANGED else CoverOutcome.KEPT_MANUAL
                            }
                            CoverCheck.INVALID -> markFailed(workId, c.url)
                            CoverCheck.UNREACHABLE -> if (!online()) return CoverOutcome.OFFLINE
                        }
                    }
                }
                // Ninguna sirve: imagen genérica (sin dirección). Se apunta cuándo se buscó para no insistir.
                val latest = dao.get(workId)
                if (latest?.manual == true) return CoverOutcome.KEPT_MANUAL
                val keep = shown(workId)?.takeIf { CoverUrls.usable(it) && it !in latest?.failedUrls.orEmpty() }
                if (keep != null) {
                    dao.upsert((latest ?: WorkCoverEntity(workId, keep, CoverOrigin.STORED.name, updatedAt = now())).copy(checkedAt = now()))
                    return CoverOutcome.KEPT
                }
                dao.upsert(
                    (latest ?: WorkCoverEntity(workId, null, CoverOrigin.NONE.name, updatedAt = now()))
                        .copy(url = null, origin = CoverOrigin.NONE.name, originRef = null, checkedAt = now(), updatedAt = now()),
                )
                dao.setLibraryCover(workId, null)
                return CoverOutcome.NONE
            }
        } finally {
            _working.update { it - workId }
        }
    }

    private fun steps(): List<suspend (String) -> List<CoverCandidate>> = listOf(
        { id -> lookup { listOfNotNull(sources.active(id)) } },
        { id -> lookup { sources.activeAlternatives(id) } },
        { id -> lookup { listOfNotNull(sources.mal(id)) } },
        { id -> lookup { sources.linked(id) } },
        { id -> lookup { sources.mangaDex(id, broad = false) } },
    )

    private suspend fun lookup(block: suspend () -> List<CoverCandidate>): List<CoverCandidate> {
        lookups++
        return withTimeoutOrNull(STEP_TIMEOUT_MS) { block() }.orEmpty()
    }

    /** La fuente de lectura [ref] dio la portada [url] (al añadir la obra o cambiar de fuente): se apunta su procedencia. */
    suspend fun noteFromSource(workId: String, url: String?, ref: String?) {
        if (!CoverUrls.usable(url)) return
        val row = dao.get(workId)
        if (row?.manual == true || row?.url == url) return
        dao.upsert(
            (row ?: WorkCoverEntity(workId, url, CoverOrigin.READ.name, updatedAt = now()))
                .copy(url = url, origin = CoverOrigin.READ.name, originRef = ref, updatedAt = now()),
        )
    }

    /** Apunta que [url] no sirve para [workId] (no se volverá a usar sola). */
    suspend fun markFailed(workId: String, url: String) {
        val row = dao.get(workId) ?: WorkCoverEntity(workId, shown(workId), CoverOrigin.STORED.name, updatedAt = now())
        dao.upsert(row.withFailed(url))
    }

    /** Guarda [c] como portada de [workId]. Lo automático nunca sustituye a la elegida a mano (devuelve false). */
    private suspend fun apply(workId: String, c: CoverCandidate, manual: Boolean): Boolean = db.withTransaction {
        val row = dao.get(workId)
        if (!manual && row?.manual == true) return@withTransaction false
        dao.upsert(
            WorkCoverEntity(
                workId = workId,
                url = c.url,
                origin = (if (manual) CoverOrigin.USER else c.origin).name,
                originRef = c.ref ?: c.origin.takeIf { manual }?.name,
                manual = manual,
                updatedAt = now(),
                failed = row?.failedUrls.orEmpty().filter { it != c.url }.joinToString(" "),
                checkedAt = now(),
            ),
        )
        dao.setLibraryCover(workId, c.url)
        dao.setWorkCover(workId, c.url)
        true
    }

    /**
     * La imagen de la tarjeta de [workId] no cargó ([error]). Si de verdad no sirve (comprobada de nuevo con
     * conexión) se busca otra; un corte de red no cambia nada. Una vez por obra y dirección en cada sesión: un
     * fallo nunca provoca peticiones en bucle.
     */
    suspend fun reportBroken(workId: String, url: String, error: Throwable?): CoverOutcome? {
        if (!reported.add("$workId $url")) return null
        if (CoverErrors.classify(error) == CoverCheck.UNREACHABLE && error != null) {
            // Puede ser la red: se comprueba una vez más antes de darla por mala.
            if (!online()) return null
        }
        if (verify(url) != CoverCheck.INVALID) return null
        markFailed(workId, url)
        if (isManual(workId)) return CoverOutcome.KEPT_MANUAL
        attempted.add(workId)
        return resolve(workId, force = true)
    }

    /**
     * Repara en segundo plano las portadas que faltan o no sirven de [workIds] (nulas, vacías, con una dirección
     * no válida o apuntada como fallida). Pocas a la vez, una vez por obra y sesión, como mucho
     * [MAX_AUTOMATIC] por sesión, y sin volver a buscar las que no tenían ninguna hasta pasados [RETRY_MS].
     */
    suspend fun repairMissing(workIds: Map<String, String?>): Int {
        if (!online()) return 0
        val rows = dao.all().associateBy { it.workId }
        val due = workIds.filter { (id, url) ->
            val row = rows[id]
            row?.manual != true && id !in attempted &&
                (!CoverUrls.usable(url) || url in row?.failedUrls.orEmpty()) &&
                (row == null || now() - row.checkedAt > RETRY_MS)
        }.keys
        var changed = 0
        for (id in due) {
            if (automaticThisSession >= MAX_AUTOMATIC || !online()) break
            if (!attempted.add(id)) continue
            automaticThisSession++
            if (resolve(id, force = true) == CoverOutcome.CHANGED) changed++
        }
        return changed
    }

    /**
     * Todas las portadas posibles de la obra, para elegir a mano (M4 §5): la actual y las de cada fuente,
     * sin repetir. Incluye resultados de MangaDex con el mismo título (avisando de comprobarlos). M4.1 §6: dice
     * también qué fuente no se pudo consultar y por qué (no es lo mismo que «no hay portadas»).
     */
    suspend fun candidates(workId: String, wider: Boolean = false): CoverSearch {
        val out = LinkedHashMap<String, CoverCandidate>()
        val problems = ArrayList<String>()
        val row = dao.get(workId)
        val current = shown(workId)?.takeIf { CoverUrls.usable(it) }
        current?.let { url -> out[url] = CoverCandidate(url, row?.originKind ?: CoverOrigin.STORED, row?.originRef) }
        val manual = row?.manual == true
        if (!online()) return CoverSearch(out.values.toList(), listOf("Sin conexión: no se pudo buscar en las fuentes."), current, manual)
        if (wider) {
            lookups++
            try {
                withTimeoutOrNull(STEP_TIMEOUT_MS) { sources.refresh(workId) } ?: problems.add("Ficha de la fuente de lectura: no se pudo recargar a tiempo.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems += "Ficha de la fuente de lectura: " + if (CoverErrors.connection(e)) "error de conexión." else "no se pudo recargar."
            }
        }
        runCatching { sources.identityNote(workId) }.getOrNull()?.let(problems::add)
        val steps: List<Pair<String, suspend () -> List<CoverCandidate>>> = listOf(
            "Fuente de lectura" to { listOfNotNull(sources.active(workId)) },
            "Otras imágenes de la fuente de lectura" to { sources.activeAlternatives(workId) },
            "MyAnimeList" to { listOfNotNull(sources.mal(workId)) },
            "Otras fuentes vinculadas" to { sources.linked(workId) },
            "MangaDex" to { if (wider) sources.mangaDexWide(workId) else sources.mangaDex(workId, broad = true) },
        )
        for ((name, step) in steps) {
            lookups++
            val list = try {
                withTimeoutOrNull(STEP_TIMEOUT_MS) { step() } ?: run {
                    problems += "$name: la búsqueda no terminó a tiempo."
                    emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems += "$name: " + if (CoverErrors.connection(e)) "error de conexión." else "catálogo inaccesible (${e.message?.take(80) ?: e.javaClass.simpleName})."
                emptyList()
            }
            list.filter { CoverUrls.usable(it.url) }.forEach { c -> out.putIfAbsent(c.url, c) }
        }
        return CoverSearch(out.values.toList(), problems, current, manual)
    }

    /** El usuario elige [candidate]: queda como suya y nada automático la cambia (M4 §5). */
    suspend fun choose(workId: String, candidate: CoverCandidate) = apply(workId, candidate, manual = true)

    /** Vuelve a la portada automática: deja de ser «elegida por ti» y se busca la mejor por el orden normal. */
    suspend fun clearManual(workId: String): CoverOutcome {
        val row = dao.get(workId) ?: return resolve(workId, force = true)
        dao.upsert(row.copy(manual = false, origin = CoverOrigin.STORED.name, updatedAt = now()))
        return resolve(workId, force = true)
    }

    // ---- Copias de seguridad ----

    /** Solo las elegidas a mano: las automáticas se vuelven a buscar solas. */
    suspend fun exportManual(): List<WorkCoverEntity> = dao.manual()

    /**
     * Restaura las portadas elegidas a mano (con [ids], de la identidad de la copia a la de este móvil): gana la
     * más reciente; repetirlo no cambia nada. Una portada elegida en el móvil después de la copia se conserva.
     */
    suspend fun restore(rows: List<WorkCoverEntity>, ids: Map<String, String>): Int = restoreManualCovers(db, rows, ids)

    companion object {
        const val PARALLEL = 2
        const val STEP_TIMEOUT_MS = 20_000L
        const val MAX_AUTOMATIC = 60
        const val RETRY_MS = 3L * 24 * 3600_000
    }
}

/** Ver [CoverResolver.restore] (lo usa también la restauración de copias, sin consultar nada a internet). */
suspend fun restoreManualCovers(db: com.mangamanhwa.app.data.local.AppDatabase, rows: List<WorkCoverEntity>, ids: Map<String, String>): Int {
        val dao = db.coverDao()
        var restored = 0
        rows.filter { it.manual && CoverUrls.usable(it.url) }.forEach { r ->
            val workId = ids[r.workId] ?: r.workId
            if (db.workDao().work(workId) == null) return@forEach
            val current = dao.get(workId)
            if (current != null && current.manual && current.updatedAt >= r.updatedAt) return@forEach
            if (current != null && current.manual && current.url == r.url) return@forEach
            dao.upsert(r.copy(workId = workId, failed = current?.failed.orEmpty()))
            dao.setLibraryCover(workId, r.url)
            dao.setWorkCover(workId, r.url)
            restored++
        }
        return restored
}

/**
 * M4 §4: qué portadas de otros catálogos son de la misma obra (y la misma adaptación). Nunca la de una novela para
 * su manga o manhwa, ni la de otra obra según MyAnimeList, ni la de un cómic no asiático con el mismo título.
 */
object CoverCompat {
    /** La de MyAnimeList sirve salvo que allí la obra sea una novela u otro formato que no es un cómic. */
    fun malAccepts(mediaType: String?): Boolean =
        com.mangamanhwa.app.data.WorkFormat.fromMalType(mediaType) != com.mangamanhwa.app.data.WorkFormat.INCOMPATIBLE

    /**
     * Una obra de MangaDex como portada de la obra con número de MyAnimeList [malId] y título normalizado [norm]:
     * con el mismo número de MyAnimeList, sí; con solo el mismo título, únicamente si se piden todas ([broad]) y
     * avisando de comprobarlo; en cualquier otro caso, no.
     */
    fun mangaDex(
        m: com.mangamanhwa.app.data.Manga,
        malId: Int?,
        norm: String,
        broad: Boolean,
        asianOrigins: Set<String>,
        /** M4.1 §6: los demás títulos conocidos de la obra (normalizados), en cualquier idioma. */
        others: Set<String> = emptySet(),
        /** Idioma original de la obra si se sabe: con él, un título igual basta aunque no haya MyAnimeList. */
        workLang: String? = null,
    ): CoverCandidate? {
        val url = m.coverUrl?.takeIf { CoverUrls.usable(it) } ?: return null
        if (malId != null && m.malId != null && m.malId != malId) return null
        if (com.mangamanhwa.app.data.works.Editions.isNovel(m.title)) return null
        if (m.originalLanguage != null && m.originalLanguage !in asianOrigins) return null
        val names = others + norm
        val same = (listOf(m.title) + m.altTitles).firstOrNull { com.mangamanhwa.app.ui.explore.normalizeTitle(it) in names }
        return when {
            malId != null && m.malId == malId -> CoverCandidate(url, CoverOrigin.MANGADEX, m.id, "MangaDex")
            // Sin MyAnimeList (o sin su número en MangaDex): mismo título y mismo idioma original.
            same != null && workLang != null && m.originalLanguage == workLang ->
                CoverCandidate(url, CoverOrigin.MANGADEX, m.id, "MangaDex", note = "Coincide «$same» y el idioma original")
            broad && same != null ->
                CoverCandidate(url, CoverOrigin.MANGADEX, m.id, "MangaDex", note = "Mismo título en MangaDex: comprueba que es la misma obra")
            else -> null
        }
    }
}
