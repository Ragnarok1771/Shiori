package com.mangamanhwa.app.data.people

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.Normalizer

/*
 * M4, complemento «búsqueda y filtros por autor». Quién hizo cada obra, con su papel cuando la fuente lo
 * distingue (historia, arte o las dos cosas), guardado en el teléfono: la Biblioteca, la ficha y las
 * colecciones inteligentes filtran con esto sin preguntar a internet. Cada fuente guarda lo suyo
 * ([WorkPersonEntity.source]): la fuente de lectura, MyAnimeList y MangaUpdates. Nunca se inventa un papel:
 * si la fuente no lo dice, es [CreditRole.UNKNOWN].
 */

/** El papel de una persona en una obra. */
enum class CreditRole(val label: String) {
    /** Guion o historia (en una adaptación, quien escribió la obra original, como dice la fuente). */
    STORY("Historia"),
    ART("Arte"),
    STORY_ART("Historia y arte"),
    /** La fuente no dice el papel. */
    UNKNOWN("Autoría"),
    ;

    val writes: Boolean get() = this == STORY || this == STORY_ART
    val draws: Boolean get() = this == ART || this == STORY_ART

    /** Lo que se sabe juntando dos papeles de la misma persona en la misma obra. */
    fun merge(other: CreditRole): CreditRole = when {
        this == other -> this
        this == UNKNOWN -> other
        other == UNKNOWN -> this
        else -> STORY_ART
    }

    companion object {
        fun from(raw: String?): CreditRole = entries.firstOrNull { it.name == raw } ?: UNKNOWN

        /**
         * Lo que dicen MyAnimeList («Story», «Art», «Story & Art»), MangaUpdates («Author», «Artist») o las
         * relaciones de MangaDex («author», «artist»). Lo que no se reconoce queda como desconocido.
         */
        fun parse(raw: String?): CreditRole {
            val r = raw?.lowercase()?.trim().orEmpty()
            val story = "story" in r || r == "author" || r == "writer" || "original" in r
            val art = "art" in r && "start" !in r
            return when {
                story && art -> STORY_ART
                story -> STORY
                art -> ART
                else -> UNKNOWN
            }
        }
    }
}

/**
 * Una persona en una obra. [personId]: su número en la fuente (por ejemplo `mal:1868`, `md:<uuid>` o
 * `mu:<número>`), si la fuente lo da: sirve para no confundir a dos personas que se llaman igual.
 */
@kotlinx.serialization.Serializable
data class Credit(val name: String, val role: CreditRole = CreditRole.UNKNOWN, val personId: String? = null) {
    companion object {
        /** Une los papeles de un mismo nombre (alguien que hace historia y arte sale una vez, con los dos). */
        fun merged(credits: List<Credit>): List<Credit> {
            val out = LinkedHashMap<String, Credit>()
            credits.forEach { c ->
                val name = PersonNames.clean(c.name)
                if (name.isEmpty()) return@forEach
                val key = PersonNames.key(name)
                val prev = out[key]
                out[key] = if (prev == null) c.copy(name = name) else prev.copy(role = prev.role.merge(c.role), personId = prev.personId ?: c.personId)
            }
            return out.values.toList()
        }
    }
}

/** Nombres de personas: comparar sin acentos, sin importar el orden (nombre y apellido) ni la romanización. */
object PersonNames {
    private val MARKS = Regex("\\p{Mn}+")
    private val PARENS = Regex("""\s*[(\[].*?[)\]]\s*""")
    private val SPLIT = Regex("[^\\p{L}\\p{N}]+")

    /** Sin lo que algunas fuentes ponen entre paréntesis («Nombre (Art)») ni espacios de más. */
    fun clean(name: String): String = name.replace(PARENS, " ").trim().replace(Regex("\\s+"), " ")

    /**
     * Las partes del nombre, en minúsculas, sin acentos (ō, é…) y con la romanización japonesa más común
     * igualada (Ōkubo, Ookubo, Ohkubo y Okubo; Eiichirou y Eiichiro).
     */
    fun tokens(name: String): List<String> =
        Normalizer.normalize(clean(name).lowercase(), Normalizer.Form.NFD).replace(MARKS, "")
            .split(SPLIT).filter { it.isNotEmpty() }.map(::fold)

    private fun fold(t: String): String =
        t.replace("ou", "o").replace("oo", "o").replace("uu", "u").replace(Regex("oh(?![aeiou])"), "o")

    /** La identidad de un nombre: sus partes ordenadas (da igual «Oda Eiichiro» que «Eiichiro Oda»). */
    fun key(name: String): String = tokens(name).sorted().joinToString(" ")

    /** Las partes pegadas, en los dos órdenes (para «Kim Jung-gi» y «Kim Junggi»). */
    fun compacts(name: String): Set<String> {
        val t = tokens(name)
        return setOf(t.joinToString(""), t.reversed().joinToString(""))
    }

    /** Si dos nombres son el mismo nombre (no necesariamente la misma persona). */
    fun same(a: String, b: String): Boolean = key(a) == key(b) || compacts(a).any { it in compacts(b) }

    /**
     * Si lo escrito ([query]) encaja con el nombre: cada palabra escrita es el principio de una parte del
     * nombre («kishi» encuentra a «Masashi Kishimoto»), o lo escrito, junto, está dentro del nombre junto.
     */
    fun matches(query: String, name: String): Boolean {
        val q = tokens(query)
        if (q.isEmpty()) return false
        val t = tokens(name)
        if (q.all { part -> t.any { it.startsWith(part) } }) return true
        val joined = q.joinToString("")
        return joined.length >= 3 && compacts(name).any { it.contains(joined) }
    }
}

/** Una persona en una obra, tal como la dijo una fuente. */
@Entity(
    tableName = "work_people",
    primaryKeys = ["workId", "source", "nameKey"],
    indices = [Index("nameKey")],
)
data class WorkPersonEntity(
    val workId: String,
    /** [SOURCE_PROVIDER], [SOURCE_MAL] o [SOURCE_MU]. */
    val source: String,
    /** [PersonNames.key] del nombre. */
    val nameKey: String,
    val name: String,
    /** [CreditRole]. */
    val role: String,
    val personId: String? = null,
    val updatedAt: Long,
) {
    fun toCredit(): Credit = Credit(name, CreditRole.from(role), personId)

    companion object {
        const val SOURCE_PROVIDER = "provider"
        const val SOURCE_MAL = "mal"
        const val SOURCE_MU = "mangaupdates"
    }
}

@Dao
interface WorkPeopleDao {
    @Query("SELECT * FROM work_people")
    fun observeAll(): Flow<List<WorkPersonEntity>>

    @Query("SELECT * FROM work_people WHERE workId = :workId")
    suspend fun of(workId: String): List<WorkPersonEntity>

    @Query("SELECT DISTINCT workId FROM work_people")
    suspend fun workIds(): List<String>

    @Query("SELECT * FROM work_people WHERE workId = :workId")
    fun observe(workId: String): Flow<List<WorkPersonEntity>>

    @Query("DELETE FROM work_people WHERE workId = :workId AND source = :source")
    suspend fun clear(workId: String, source: String)

    @Upsert
    suspend fun upsertAll(rows: List<WorkPersonEntity>)

    @Query("DELETE FROM work_people WHERE workId = :workId")
    suspend fun deleteWork(workId: String)

    /** Lo que dice [source] de la obra sustituye a lo que decía antes (nunca toca lo de otras fuentes). */
    @Transaction
    suspend fun replace(workId: String, source: String, rows: List<WorkPersonEntity>) {
        clear(workId, source)
        if (rows.isNotEmpty()) upsertAll(rows)
    }
}

/** Guarda y lee quién hizo cada obra. */
class PeopleStore(private val dao: WorkPeopleDao, private val now: () -> Long = System::currentTimeMillis) {
    /**
     * Guarda lo que dice [source] de [workId]. Una lista vacía no borra lo que había (una fuente que esta vez
     * no dijo nada no deja la obra sin autores).
     */
    suspend fun save(workId: String, source: String, credits: List<Credit>) {
        val merged = Credit.merged(credits)
        if (merged.isEmpty()) return
        val at = now()
        val rows = merged.map { c ->
            WorkPersonEntity(workId, source, PersonNames.key(c.name), c.name, c.role.name, c.personId, at)
        }.filter { it.nameKey.isNotEmpty() }
        if (rows.isEmpty()) return
        val before = dao.of(workId).filter { it.source == source }
        if (before.map { Triple(it.nameKey, it.role, it.personId) }.toSet() == rows.map { Triple(it.nameKey, it.role, it.personId) }.toSet()) return
        dao.replace(workId, source, rows)
    }

    /** Las personas de cada obra, juntando todas las fuentes. */
    fun observeByWork(): Flow<Map<String, List<Credit>>> = dao.observeAll().map { group(it) }

    suspend fun of(workId: String): List<Credit> = group(dao.of(workId))[workId].orEmpty()

    /** Las personas guardadas de una obra (de todas sus fuentes, juntas por nombre). */
    fun observeWork(workId: String): Flow<List<Credit>> = dao.observe(workId).map { group(it)[workId].orEmpty() }

    companion object {
        /** Une lo de las distintas fuentes de cada obra (un mismo nombre, una vez, con todos sus papeles). */
        fun group(rows: List<WorkPersonEntity>): Map<String, List<Credit>> =
            rows.groupBy { it.workId }.mapValues { (_, list) ->
                // La fuente de lectura primero (su nombre es el que se ve), luego MyAnimeList y MangaUpdates.
                val order = listOf(WorkPersonEntity.SOURCE_PROVIDER, WorkPersonEntity.SOURCE_MAL, WorkPersonEntity.SOURCE_MU)
                Credit.merged(list.sortedBy { order.indexOf(it.source).let { i -> if (i < 0) 9 else i } }.map { it.toCredit() })
            }
    }
}

/**
 * Una persona de la Biblioteca, con un identificador estable: el nombre (si nadie más se llama igual) o, si
 * dos fuentes dan números distintos para el mismo nombre en la misma fuente, el número (son dos personas).
 */
data class Person(val id: String, val name: String, val works: Int, val roles: Set<CreditRole>, val hint: String? = null) {
    /** Lo que se ve en los menús: «Nombre» o «Nombre · Obra» si hay otra persona con el mismo nombre. */
    val label: String get() = if (hint == null) name else "$name · $hint"
}

/** Una persona en una obra concreta de la Biblioteca. */
data class WorkCredit(val personId: String, val name: String, val role: CreditRole)

/**
 * Todas las personas de la Biblioteca y quién está en cada obra. Se calcula una vez cuando cambian los
 * datos (nunca por tarjeta ni por tecla), uniendo los nombres iguales escritos de otra forma.
 */
class PeopleIndex private constructor(
    val people: List<Person>,
    val byWork: Map<String, List<WorkCredit>>,
) {
    private val byId = people.associateBy { it.id }

    fun person(id: String): Person? = byId[id]

    /** Las personas cuyo nombre encaja con lo escrito, las de más obras primero. */
    fun suggest(query: String, limit: Int = 20): List<Person> =
        people.asSequence().filter { PersonNames.matches(query, it.name) }
            .sortedWith(compareByDescending<Person> { it.works }.thenBy { it.name.lowercase() }).take(limit).toList()

    companion object {
        val EMPTY = PeopleIndex(emptyList(), emptyMap())

        /** [credits]: personas de cada obra; [titles]: título de cada obra (para distinguir homónimos). */
        fun build(credits: Map<String, List<Credit>>, titles: Map<String, String> = emptyMap()): PeopleIndex {
            if (credits.isEmpty()) return EMPTY
            // 1. Nombres iguales escritos de otra forma (orden, guiones, romanización): un mismo grupo.
            val names = ArrayList<String>()
            val nameIndex = HashMap<String, Int>()
            credits.values.forEach { list -> list.forEach { c -> nameIndex.getOrPut(PersonNames.key(c.name)) { names += c.name; names.size - 1 } } }
            val parent = IntArray(names.size) { it }
            fun find(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; var y = x; while (parent[y] != r) { val n = parent[y]; parent[y] = r; y = n }; return r }
            val byCompact = HashMap<String, Int>()
            names.forEachIndexed { i, n ->
                PersonNames.compacts(n).forEach { c -> byCompact[c]?.let { j -> parent[find(i)] = find(j) } ?: run { byCompact[c] = i } }
            }
            fun groupOf(name: String): Int = find(nameIndex.getValue(PersonNames.key(name)))
            // 2. Dentro de un grupo, números distintos de la misma fuente son personas distintas.
            data class Hit(val workId: String, val credit: Credit)
            val groups = HashMap<Int, MutableList<Hit>>()
            credits.forEach { (work, list) -> list.forEach { c -> groups.getOrPut(groupOf(c.name)) { mutableListOf() } += Hit(work, c) } }
            val people = ArrayList<Person>()
            val byWork = HashMap<String, MutableList<WorkCredit>>()
            groups.values.forEach { hits ->
                val ids = hits.mapNotNull { it.credit.personId }.distinct()
                val conflict = ids.groupBy { it.substringBefore(':') }.any { it.value.size > 1 }
                val buckets: Map<String, List<Hit>> = if (!conflict) {
                    mapOf("n:" + PersonNames.key(hits.first().credit.name) to hits)
                } else {
                    // Sin número no se puede saber de cuál es: va aparte, con el nombre solo.
                    hits.groupBy { h -> h.credit.personId?.let { "p:$it" } ?: ("n:" + PersonNames.key(h.credit.name)) }
                }
                val homonyms = buckets.size > 1
                buckets.forEach { (id, list) ->
                    val name = list.groupingBy { it.credit.name }.eachCount().maxByOrNull { it.value }!!.key
                    val works = list.map { it.workId }.distinct()
                    val hint = if (homonyms && id.startsWith("p:")) works.mapNotNull { titles[it] }.minOrNull() else null
                    people += Person(id, name, works.size, list.map { it.credit.role }.toSet(), hint)
                    list.forEach { h ->
                        val mine = byWork.getOrPut(h.workId) { mutableListOf() }
                        val i = mine.indexOfFirst { it.personId == id }
                        if (i < 0) mine += WorkCredit(id, name, h.credit.role) else mine[i] = mine[i].copy(role = mine[i].role.merge(h.credit.role))
                    }
                }
            }
            return PeopleIndex(people.sortedBy { it.name.lowercase() }, byWork)
        }
    }
}

/** Qué papel se busca al filtrar por una persona. */
enum class RoleScope(val label: String) {
    ANY("Autor o artista"),
    STORY("Como autor (historia)"),
    ART("Como artista (arte)"),
    ;

    /** Si [role] cuenta. Con papel desconocido solo cuenta «Autor o artista» (no se adivina el papel). */
    fun accepts(role: CreditRole): Boolean = when (this) {
        ANY -> true
        STORY -> role.writes
        ART -> role.draws
    }

    companion object {
        fun from(raw: String?): RoleScope = entries.firstOrNull { it.name == raw } ?: ANY
    }
}
