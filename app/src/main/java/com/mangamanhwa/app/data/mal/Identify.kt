package com.mangamanhwa.app.data.mal

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.mangamanhwa.app.data.covers.CoverCompat
import com.mangamanhwa.app.ui.explore.normalizeTitle
import kotlinx.coroutines.flow.Flow
import java.text.Normalizer

// ---------------------------------------------------------------------------------------------
// M4 (complemento): identificar cada obra en MyAnimeList con todos sus títulos conocidos.
// Investigación del caso que lo motivó: docs/m4-vinculacion-myanimelist.md.
// ---------------------------------------------------------------------------------------------

/**
 * Los nombres alternativos que las webs ponen dentro de la descripción de la obra (las extensiones no tienen
 * un campo propio para ellos). M4.2: tolera los formatos reales de distintas webs y extensiones:
 * - la etiqueta con o sin «:» («Nombres alternativos: A, B», «Alternative Titles» sola en su línea, «**Títulos
 *   alternativos:**», «【Otros nombres】»), al principio de línea o tras la sinopsis («…fin. Nombres alternativos: A»);
 * - los nombres en la misma línea o debajo (uno por línea, con viñetas, numerados o separados por «;», «|», «/», «•»,
 *   «、», guiones o comas cuando de verdad separan);
 * - listas por idioma («English: A», «Coreano: B», «[KR] C», «D (Japanese)»), con o sin etiqueta general;
 * - HTML (<br>, <p>, <li>, entidades), espacios raros, apóstrofos tipográficos, Markdown;
 * - una línea corta solo en coreano, japonés o chino dentro de una descripción en alfabeto latino (el título original).
 * Nunca toma la sinopsis, los géneros, los autores ni otros campos («Autor:», «Género:», «Estado:»…).
 * Solo se leen; la descripción y el título de la obra no se cambian.
 */
object AltTitleParser {
    private const val LABEL =
        "(?:nombres?|t[ií]tulos?)(?:\\s*\\(s\\))?\\s+(?:alternativ[oa]s?|altern[oa]s?|alternativ[oa]\\(s\\)|altern[oa]\\(s\\))|" +
            "otr[oa]s?\\s+(?:nombres?|t[ií]tulos?)|" +
            "(?:t[ií]tulo|nombre)s?\\s+(?:en\\s+)?(?:ingl[eé]s|coreano|japon[eé]s|chino|original(?:es)?|internacional(?:es)?|nativos?)|" +
            "(?:english|korean|japanese|chinese|native|romaji|romanized|original|international)\\s+(?:names?|titles?)|" +
            "tambi[eé]n\\s+conocid[oa]s?\\s+como|conocid[oa]s?\\s+como|" +
            "alternatives?(?:\\s+(?:names?|titles?))?|alternate\\s+(?:names?|titles?)|alternativos?|" +
            "associated\\s+names?|alt\\.?\\s+(?:names?|titles?)|alt\\s+names?|other\\s+(?:names?|titles?)|also\\s+known\\s+as|" +
            "a\\.?k\\.?a\\.?|alias(?:es)?|aliases|sin[oó]nimos?|synonyms?|t[ií]tulo\\s+original|nombre\\s+original|original\\s+title"

    /** Etiqueta al principio de la línea, con separador («:», «=», «-», «>») o sola. */
    private val HEADER = Regex(
        "^[^\\p{L}\\p{N}]{0,6}(?:$LABEL)(?:\\s*\\((?:s|es)\\))?\\s*[*_)\\]】」』»]*\\s*(?:([:：=]|[-–—>»](?=\\s|$))\\s*)?(.*)$",
        RegexOption.IGNORE_CASE,
    )

    /** Etiqueta en medio de la línea (tras la sinopsis): solo con «:» y solo las inequívocas. */
    private val INLINE = Regex(
        "(?:[.!?。)»”]\\s+|\\s{2,}|\\s[-–—|]\\s)[*_【\\[(]{0,3}(?:nombres?\\s+alternativos?|t[ií]tulos?\\s+alternativos?|otros\\s+(?:nombres|t[ií]tulos)|" +
            "alternative\\s+(?:names?|titles?)|alternate\\s+(?:names?|titles?)|associated\\s+names?|also\\s+known\\s+as|sin[oó]nimos)" +
            "\\s*[*_】\\])]{0,3}\\s*[:：]\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )

    /** M4.3 §12: ¿la descripción tiene algo que parece una etiqueta de nombres? (solo para el diagnóstico). */
    fun mentionsNames(text: String): Boolean =
        text.lineSequence().take(MAX_BLOCK_LINES * 4).any { HEADER.matches(it.trim()) || INLINE.containsMatchIn(it) }

    private const val LANGS =
        "english|ingl[eé]s|japanese|japon[eé]s|korean|coreano|chinese|chino(?:\\s+(?:simplificado|tradicional))?|" +
            "simplified\\s+chinese|traditional\\s+chinese|cantonese|cantones|vietnamese|vietnamita|thai|tailand[eé]s|" +
            "indonesian|indonesio|spanish|espa[nñ]ol|french|franc[eé]s|portuguese|portugu[eé]s|russian|ruso|german|alem[aá]n|" +
            "italian|italiano|r[oō]maji|romanized|romanizado|romanizaci[oó]n|hangul|kanji"
    private const val CODES = "en|jp|ja|kr|ko|cn|zh|zh-hk|zh-tw|vi|vn|th|id|es|es-la|fr|pt|pt-br|ru|de|it|ja-ro|ko-ro|zh-ro"
    private const val QUALIFIER = "(?:\\s*\\((?:native|nativo|original|oficial|official|romaji|romanized|romanizado|simplified|traditional|simplificado|tradicional)\\))?"

    /** «English: A», «Coreano (nativo) - B», «[KR] C», «(ja) D»: el nombre en un idioma. */
    private val LANG_LINE = Regex(
        "^[^\\p{L}\\p{N}\\[(]{0,4}(?:[\\[(]\\s*(?:$LANGS|$CODES)\\s*[\\])]\\s*[:：-]?|(?:$LANGS)$QUALIFIER\\s*(?:[:：=]|[-–—](?=\\s)))\\s*(.+)$",
        RegexOption.IGNORE_CASE,
    )
    /** Lo mismo con el código del idioma sin corchetes («EN: A»): solo dentro de una lista de nombres. */
    private val CODE_LINE = Regex("^[^\\p{L}\\p{N}]{0,4}(?:$CODES)\\s*[:：]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val LANG_TAG = Regex("\\s*[\\[(]\\s*(?:$LANGS|$CODES)$QUALIFIER\\s*[\\])]\\s*", RegexOption.IGNORE_CASE)

    /** Otros campos de la ficha que algunas webs ponen en la descripción: cortan la lista de nombres. */
    private val FIELD = Regex(
        "^[^\\p{L}\\p{N}]{0,4}(?:autor(?:es|a)?|authors?|artistas?|artists?|dibujo|dibujante|ilustrador|guion|historia|" +
            "g[eé]neros?|genres?|categor[ií]as?|tags?|etiquetas|estado|status|tipo|type|formato|a[nñ]o|year|lanzamiento|released?|" +
            "sinopsis|synopsis|descripci[oó]n|description|resumen|summary|rese[nñ]a|demograf[ií]a|demographic|editorial|publisher|" +
            "serializaci[oó]n|serialization|revista|magazine|cap[ií]tulos|chapters|vol[uú]menes|volumes|puntuaci[oó]n|rating|score|" +
            "traducci[oó]n|traductor|scan|fuente|source|enlaces?|links?|idioma|language|pa[ií]s|country|origen|origin|" +
            "fecha|date|actualizaci[oó]n|updated?)\\b\\s*[^:：]{0,20}[:：]",
        RegexOption.IGNORE_CASE,
    )
    /** Un encabezado de sección solo, sin «:» («Sinopsis»): lo que sigue ya no son nombres. */
    private val SECTION = Regex("^[^\\p{L}\\p{N}]{0,4}(?:sinopsis|synopsis|descripci[oó]n|description|resumen|summary|rese[nñ]a)[^\\p{L}\\p{N}]*$", RegexOption.IGNORE_CASE)
    private val STRONG = Regex("\\s*(?:;|；|\\||｜|•|●|▪|、|，|／|\\s/\\s|\\s·\\s)\\s*")
    private val ONLY_LANGUAGE = Regex("^(?:$LANGS|$CODES)$", RegexOption.IGNORE_CASE)
    private val SLASH = Regex("(?<=\\S)/(?=\\S)")
    private val DASH = Regex("\\s+[-–—]\\s+")
    private val BULLET = Regex("^(?:[-*•·●▪◦>→»+]+|\\d{1,2}[.)])\\s+")
    private val NOT_NAMES = setOf("n/a", "na", "none", "ninguno", "ninguna", "no tiene", "desconocido", "unknown", "updating", "actualizando", "-", "?", "tbd", "...")
    /**
     * Un punto tras una palabra seguido de otra frase («…el mal. Luego…»): texto corrido, no un nombre. Las abreviaturas
     * («Dr. Stone», «Mr. Villain») y los «!» o «?» de un título («Hello! Pretty») no cuentan.
     */
    private val MID_SENTENCE = Regex("\\p{Ll}{3,}\\.\\s+\\p{Lu}|。\\s*\\S")
    private val SENTENCE_END = Regex("[.!?。！？]\"?$")
    private val CONJUNCTION = Regex("^(?:and|or|but|then|y|e|o|u|pero|luego|después|despues|mientras)\\s", RegexOption.IGNORE_CASE)
    private const val LIST_ITEM_WORDS = 14
    private const val MAX = 40
    private const val MAX_BLOCK_LINES = 40

    fun fromDescription(description: String?): List<String> {
        if (description.isNullOrBlank()) return emptyList()
        val lines = clean(description).lines().map { it.trim() }
        val found = mutableListOf<String>()
        val langLines = lines.count { LANG_LINE.matches(it) }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val header = header(line)
            if (header != null) {
                val inline = names(header)
                found += inline
                // M4.3: también «Alt names: A» con los demás debajo (sin línea en blanco entre medias).
                i = block(lines, i + 1, afterInline = inline.isNotEmpty(), found)
                continue
            }
            INLINE.find(line)?.let { found += names(it.groupValues[1]) }
            // Una lista por idiomas sin etiqueta general (al menos dos líneas así: un «Inglés: sí» suelto no cuenta).
            if (langLines >= 2) LANG_LINE.find(line)?.let { found += names(it.groupValues[1]) }
            if (isNativeTitleLine(line, description)) found += names(line)
            i++
        }
        return found.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(::normalizeTitle).take(MAX)
    }

    /**
     * Lo que sigue a la etiqueta si [line] es una etiqueta de nombres alternativos; null si no lo es. Sin separador,
     * la etiqueta tiene que estar sola («Alternative Titles»): «Otros nombres de la protagonista…» es una frase.
     */
    private fun header(line: String): String? {
        val m = HEADER.find(line) ?: return null
        val rest = m.groupValues[2]
        // M4.3: una lista separada como tal («A · B · C / D») no es una frase por larga que sea; la longitud solo
        // decide en un texto sin separadores de lista.
        return rest.takeIf { (m.groupValues[1].isNotEmpty() || names(it).isEmpty()) && (isList(it) || !looksLikeSentence(it)) }
    }

    /** Las líneas de nombres debajo de una etiqueta; devuelve dónde sigue la lectura. */
    private fun block(lines: List<String>, start: Int, afterInline: Boolean, out: MutableList<String>): Int {
        var j = start
        var seen = 0
        while (j < lines.size && j < start + MAX_BLOCK_LINES) {
            val line = lines[j]
            if (line.isBlank()) {
                // Una línea en blanco justo después de la etiqueta se tolera; después, termina la lista.
                if (seen == 0 && !afterInline) { j++; continue } else break
            }
            if (FIELD.containsMatchIn(line) && LANG_LINE.find(line) == null) break
            if (SECTION.matches(line.trim())) break
            if (header(line) != null) break
            val lang = LANG_LINE.find(line) ?: CODE_LINE.find(line)
            val bullet = BULLET.containsMatchIn(line)
            val ended = endedList(line)
            when {
                lang != null -> out += names(lang.groupValues[1])
                // Una lista con punto final es una frase con «;» («Un herrero forja espadas; cada noche…»): no sigue.
                isList(line) && !SENTENCE_END.containsMatchIn(line.trim()) -> out += names(line)
                // M4.4 §13: salvo que sea una lista delimitada con un punto al final («A; B; C.»).
                ended != null -> out += names(ended)
                bullet || !afterInline -> if (looksLikeSentence(line)) break else out += names(line)
                // Tras «Etiqueta: A», una línea suelta solo sigue la lista si no tiene forma de frase.
                !looksLikeSentence(line) && !SENTENCE_END.containsMatchIn(line) -> out += names(line)
                else -> break
            }
            seen++
            j++
        }
        return j
    }

    /** Los nombres de un trozo de texto (ya sin etiqueta). */
    private fun names(content: String): List<String> = content.trim().let { c ->
        // Una sinopsis por idiomas («English: A young hunter…») no es una lista de nombres, salvo que esté separada como tal.
        if (!isList(c) && looksLikeSentence(c)) emptyList() else split(c)
    }

    /**
     * M4.3: el texto es una lista de nombres por su forma, no por su longitud: separadores fuertes («·», «|», «;», « / »…)
     * o tres o más trozos separados por comas, ninguno con forma de frase, sin puntos de frase entre medias.
     */
    private fun isList(text: String): Boolean {
        if (STRONG.containsMatchIn(text)) return true
        val pieces = text.split(Regex(",\\s+")).filter { it.isNotBlank() }
        // «…, gains power, and rises to the top.» es una frase con comas: conjunciones entre los trozos o punto final.
        return pieces.size >= 3 && !MID_SENTENCE.containsMatchIn(text) && !SENTENCE_END.containsMatchIn(text.trim()) &&
            pieces.drop(1).none { CONJUNCTION.containsMatchIn(it.trim()) } &&
            pieces.all { p -> p.split(Regex("\\s+")).count { it.isNotBlank() } <= LIST_ITEM_WORDS }
    }

    /**
     * M4.4 §13: «A · B; C.» bajo una etiqueta: separadores fuertes y un punto final que cierra la lista, no una frase. Cada
     * trozo empieza como un nombre (mayúscula, cifra u otro alfabeto: tras «;» una frase sigue en minúscula) y es corto;
     * sin puntos de frase entre medias. Devuelve la lista sin el punto, o null.
     */
    private fun endedList(line: String): String? {
        val t = line.trim()
        if (!(t.endsWith('.') || t.endsWith('。')) || t.endsWith("..")) return null
        val body = t.dropLast(1).trimEnd()
        val pieces = body.split(STRONG).map { it.trim() }.filter { it.isNotEmpty() }
        return body.takeIf {
            pieces.size >= 2 && !MID_SENTENCE.containsMatchIn(body) &&
                pieces.all { p -> p.first().let { !it.isLowerCase() } && p.split(Regex("\\s+")).size <= LIST_ITEM_WORDS }
        }
    }

    internal fun split(content: String): List<String> {
        if (content.isBlank()) return emptyList()
        var parts = content.split(STRONG)
        if (parts.size == 1) parts = ambiguous(content, SLASH, minWords = 2)
        // Con « - » solo se parte entre alfabetos distintos: «Obra - Historia paralela» es el título de otra obra, y su
        // primera parte no puede quedar como nombre de esta.
        if (parts.size == 1) parts = ambiguous(content, DASH, minWords = Int.MAX_VALUE)
        // Sin otros separadores, la coma separa nombres («A, B, C») solo si de verdad es una lista: tres o más,
        // o nombres en alfabetos distintos («Solo Leveling, 나 혼자만 레벨업»). Con dos trozos del mismo alfabeto puede
        // ser un título con coma («Yes, My Lord»): se guarda entero y, si los dos trozos son largos, también por
        // separado (un título de más no confunde: solo vale si coincide entero con otro catálogo).
        if (parts.size == 1 && content.contains(Regex(",\\s"))) {
            val pieces = content.split(Regex(",\\s+")).map { it.trim() }.filter { it.isNotEmpty() }
            val scripts = pieces.map { TitleKeys.isLatin(it) }.toSet()
            parts = when {
                pieces.size >= 3 || scripts.size > 1 -> pieces
                pieces.size == 2 && pieces.all { p -> p.split(' ').count { it.isNotBlank() } >= 3 } -> listOf(content) + pieces
                else -> listOf(content)
            }
        }
        // Cada nombre se valida por separado; dentro de una lista, un título largo no es una frase por su longitud.
        val list = parts.size > 1
        return parts.map(::tidy).filter { acceptable(it, list) }
    }

    /** Un separador que también aparece dentro de títulos («Fate/Zero», «Re:Zero - Kara…»): solo parte si los trozos son nombres completos. */
    private fun ambiguous(content: String, separator: Regex, minWords: Int): List<String> {
        val pieces = content.split(separator).map { it.trim() }.filter { it.isNotEmpty() }
        if (pieces.size < 2) return listOf(content)
        val scripts = pieces.map { TitleKeys.isLatin(it) }.toSet()
        return when {
            scripts.size > 1 -> pieces
            pieces.all { p -> p.split(' ').count { it.isNotBlank() } >= minWords } -> listOf(content) + pieces
            else -> listOf(content)
        }
    }

    private fun tidy(raw: String): String {
        var t = raw.trim().replace(BULLET, "")
        LANG_LINE.find(t)?.let { t = it.groupValues[1] }
        t = t.replace(LANG_TAG, " ").trim()
        return t.trim('"', '“', '”', '«', '»', '\'', '‘', '’', '「', '」', '『', '』', '.', ',', ';', ':', '*', '_', ' ').trim()
    }

    private fun acceptable(p: String, inList: Boolean = false): Boolean =
        p.length in 2..150 && p.count { it.isLetterOrDigit() } >= 2 && "://" !in p && "www." !in p.lowercase() &&
            p.lowercase() !in NOT_NAMES && !ONLY_LANGUAGE.matches(p) &&
            (if (inList) !MID_SENTENCE.containsMatchIn(p) else !looksLikeSentence(p))

    /** Una frase de la sinopsis, no un nombre: muchas palabras, o termina en punto con bastantes. */
    private fun looksLikeSentence(text: String): Boolean {
        val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
        val t = text.trim()
        return words > 18 || (words > 8 && (t.endsWith('.') || t.endsWith('。'))) || (words > 6 && t.count { it == ',' } >= 3 && t.endsWith('.'))
    }

    /** Una línea corta solo en coreano, japonés o chino dentro de una descripción escrita en alfabeto latino. */
    private fun isNativeTitleLine(line: String, all: String): Boolean {
        val letters = line.filter { it.isLetter() }
        if (letters.length < 2 || line.length > 60 || line.any { it in "。！？!?" } || line.count { it == '.' } > 1) return false
        if (!letters.all(::isCjk)) return false
        val latin = all.count { it in 'a'..'z' || it in 'A'..'Z' }
        return latin > all.count(::isCjk) * 2
    }

    private fun isCjk(c: Char): Boolean = when (Character.UnicodeScript.of(c.code)) {
        Character.UnicodeScript.HANGUL, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA, Character.UnicodeScript.HAN -> true
        else -> false
    }

    /** HTML, entidades, espacios raros y Markdown fuera; cada bloque en su línea. */
    internal fun clean(text: String): String {
        var t = text.replace("\r\n", "\n").replace('\r', '\n')
        t = t.replace(Regex("(?i)<\\s*br\\s*/?\\s*>|</\\s*(?:p|div|li|h\\d|tr)\\s*>|<\\s*(?:p|div|h\\d|tr)(?:\\s[^>]*)?>"), "\n")
            .replace(Regex("(?i)<\\s*li(?:\\s[^>]*)?>"), "\n• ")
            .replace(Regex("<[^>\\n]{1,200}>"), "")
        t = t.replace(Regex("&#(\\d{1,6});")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
            .replace(Regex("(?i)&#x([0-9a-f]{1,6});")) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
            .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&apos;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&amp;", "&")
        t = t.replace(Regex("[\\u200B-\\u200D\\uFEFF]"), "")
            .replace(Regex("[\\t\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]"), " ")
            .replace(Regex("\\*\\*|__|~~"), "")
            .replace(Regex("(?m)^\\s*#{1,6}\\s*"), "")
            .replace(Regex("(?m)^\\s*(?:[-=_*]\\s*){3,}$"), "")
        return t
    }
}

/**
 * Formas de comparar títulos (sin cambiar los originales):
 * - [exact]: sin mayúsculas, tildes, signos ni espacios («Peerless-Bone Summoner» = «Peerless Bone Summoner»).
 * - [loose]: además, sin artículos, con las palabras ordenadas y romanizaciones simplificadas
 *   («Maou» = «Maō» = «Mao»), para variaciones menores de escritura.
 * - [markers]: números, temporadas, partes, remakes y novelas: dos títulos con marcas distintas nunca son la
 *   misma obra aunque el resto coincida (así no se confunde una obra con su secuela o su remake).
 */
object TitleKeys {
    private val ARTICLES = setOf("the", "a", "an", "el", "la", "los", "las", "le", "les", "il", "lo", "der", "die", "das", "un", "una")
    private val ROMAN = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10")
    private val ORDINALS = mapOf("second" to "2", "2nd" to "2", "third" to "3", "3rd" to "3", "fourth" to "4", "4th" to "4", "segunda" to "2", "tercera" to "3")
    private val MARK_WORDS = mapOf(
        "season" to "season", "temporada" to "season", "part" to "part", "parte" to "part",
        "remake" to "remake", "reboot" to "remake", "rebirth" to "rebirth",
        "gaiden" to "side", "side" to "side", "spinoff" to "side", "spin" to "side",
        "novel" to "novel", "novela" to "novel", "ln" to "novel", "wn" to "novel",
        "sequel" to "sequel", "prequel" to "prequel", "returns" to "returns", "zero" to "zero",
    )

    fun exact(title: String): String = normalizeTitle(title)

    private fun words(title: String): List<String> =
        Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun fold(word: String): String =
        if (word.all { it in 'a'..'z' }) word.replace("ou", "o").replace("oo", "o").replace("uu", "u").replace("aa", "a") else word

    fun loose(title: String): String =
        words(title).filter { it !in ARTICLES && it != "wo" && it != "o" }.map(::fold).sorted().joinToString("")

    fun markers(title: String): Set<String> {
        val out = HashSet<String>()
        words(title).forEach { w ->
            when {
                w.all(Char::isDigit) -> out += w.trimStart('0').ifEmpty { "0" }
                w in ROMAN && title.contains(Regex("(?i)\\b$w\\b")) && w != "v" && w != "x" -> out += ROMAN.getValue(w)
                w in ORDINALS -> out += ORDINALS.getValue(w)
                w in MARK_WORDS -> out += MARK_WORDS.getValue(w)
            }
        }
        return out
    }

    /** Títulos escritos en alfabeto latino (los que entiende la búsqueda por palabras de MyAnimeList). */
    fun isLatin(title: String): Boolean = title.any { it.isLetter() } && title.all { !it.isLetter() || it.code < 0x250 }

    private val SPANISH_WORDS = setOf(
        "el", "la", "los", "las", "del", "de", "y", "que", "en", "un", "una", "con", "por", "para", "su", "sus", "mi", "es",
        "se", "al", "lo", "como", "pero", "mas", "nivel", "historia", "reina", "rey", "senor", "dios", "mundo", "vida",
    )
    private val ENGLISH_WORDS = setOf("the", "of", "and", "is", "in", "to", "a", "an", "my", "with", "for", "on", "at", "his", "her")

    /**
     * M4.1: el título parece español (traducción de una web en español). MyAnimeList casi nunca guarda títulos en
     * español, así que esos se consultan después de los ingleses, romanizados y originales (no se descartan).
     */
    fun looksSpanish(title: String): Boolean = spanish(title).let { it == Spanish.YES || it == Spanish.PROBABLE }

    /** M4.3 §7: qué se sabe del idioma de un título. Nunca se descarta un título por su idioma: solo se ordena. */
    enum class Spanish(val label: String) {
        YES("español (seguro)"), PROBABLE("español (probable)"), UNKNOWN("idioma desconocido"),
        OTHER_PROBABLE("otro idioma (probable)"), OTHER("otro idioma (seguro)"),
    }

    fun spanish(title: String): Spanish {
        if (!isLatin(title)) return Spanish.OTHER
        if (title.any { it in "ñÑ¿¡" }) return Spanish.YES
        val w = words(title)
        if (w.isEmpty()) return Spanish.UNKNOWN
        val es = w.count { it in SPANISH_WORDS }
        val en = w.count { it in ENGLISH_WORDS }
        val accents = Regex("[áéíóúÁÉÍÓÚ]").containsMatchIn(title)
        return when {
            (es >= 2 && es > en) || (accents && es >= 1 && en == 0) -> Spanish.PROBABLE
            en >= 1 && en > es && !accents -> Spanish.OTHER_PROBABLE
            else -> Spanish.UNKNOWN
        }
    }
}

/** M4.1: un título conocido de la obra y de dónde salió (para el diagnóstico). */
data class KnownTitle(
    val text: String,
    val from: String,
    /** M4.4 §3.1: la referencia que lo aporta (fuente, catálogo…), para guardar su procedencia. */
    val ref: String? = null,
)

/** Qué se sabe de la obra de la Biblioteca para compararla con cada candidata. */
data class WorkFacts(
    val titles: List<String>,
    /** ko, ja, zh… (país de origen) si se sabe. */
    val origin: String? = null,
    val authors: List<String> = emptyList(),
    val year: Int? = null,
    /** Números de MyAnimeList que dan otros catálogos para esta obra (p. ej. MangaDex). */
    val externalIds: Set<Int> = emptySet(),
    /** Candidatas que el usuario ya dijo que no son esta obra: nunca se vuelven a proponer. */
    val rejected: Set<Int> = emptySet(),
    /** M4.3 §6: nombres que solo sirven para buscar (de otras fuentes): una coincidencia con ellos se confirma a mano. */
    val hints: List<String> = emptyList(),
)

enum class IdConfidence(val label: String) {
    /** Suficientemente fiable: se vincula sola. */
    HIGH("Coincidencia fiable"),
    /** Hay algo parecido pero dudoso (varias, datos que no cuadran): se pide confirmación. */
    MEDIUM("Hay que confirmarla"),
    /** Nada fiable: se deja sin vincular. */
    NONE("Sin coincidencias"),
}

data class IdCandidate(
    val entry: MalEntry,
    val score: Int,
    /** Por qué se cree que es (o no) la obra, en palabras. */
    val reasons: List<String>,
    val exactTitle: Boolean,
    val byExternalId: Boolean,
    val conflict: Boolean,
    /**
     * M4.4 §4.1: hay algo más que un nombre poco distintivo a favor (un título largo o en su escritura original, dos
     * títulos distintos, los mismos autores, el mismo país de origen o el año). Que falten datos no es una prueba.
     */
    val supported: Boolean = true,
)

data class IdVerdict(
    val confidence: IdConfidence,
    val best: IdCandidate?,
    val candidates: List<IdCandidate>,
    val reason: String,
    /** M4.1: hay varias obras con el mismo título y nada las distingue. */
    val multiple: Boolean = false,
    /** M4.1: resultados que no se tuvieron en cuenta y por qué (para el diagnóstico). */
    val discarded: List<Pair<MalEntry, String>> = emptyList(),
)

/**
 * Decide si alguna entrada de MyAnimeList es la obra, y con qué confianza. Coincidir en un nombre parecido
 * no basta: se miran también el formato (nunca una novela para un cómic), el país, los autores, el año,
 * los números que dan otros catálogos y las marcas de secuela o remake. Es preferible dejar una obra sin
 * vincular que vincularla mal.
 */
object IdentityScorer {
    fun evaluate(facts: WorkFacts, results: List<MalEntry>): IdVerdict {
        val exactKeys = facts.titles.map(TitleKeys::exact).filter { it.length >= 2 }.toSet()
        val hintKeys = facts.hints.map(TitleKeys::exact).filter { it.length >= 2 }.toSet() - exactKeys
        val looseByKey = facts.titles.filter { TitleKeys.loose(it).length >= 6 }.groupBy(TitleKeys::loose)
        var novelsOnly = false
        // Rechazadas por el usuario con el mismo título: no se proponen, pero la duda sigue (no se vincula sola otra).
        var rejectedExact = 0
        val discarded = mutableListOf<Pair<MalEntry, String>>()
        val candidates = results.distinctBy { it.id }.mapNotNull { entry ->
            val names = (listOf(entry.title) + entry.altTitles).filter { it.isNotBlank() }
            val matched = names.map(TitleKeys::exact).filter { it in exactKeys }.toSet()
            val exact = matched.isNotEmpty()
            if (entry.id in facts.rejected) {
                if (exact && !entry.isNovel) rejectedExact++
                discarded += entry to "La rechazaste para esta obra"
                return@mapNotNull null
            }
            val loose = !exact && names.any { n ->
                looseByKey[TitleKeys.loose(n)]?.any { mine -> TitleKeys.markers(mine) == TitleKeys.markers(n) } == true
            }
            val external = entry.id in facts.externalIds
            // M4.3 §9: sin ningún título igual, solo la proponen los autores con el nombre completo (un apellido no
            // basta), y nunca se vincula sola: queda para que la confirmes.
            val hinted = !exact && !loose && names.any { TitleKeys.exact(it) in hintKeys }
            val byAuthors = !exact && !loose && !external && !hinted && WorkMatcher.authorsStrong(facts.authors, entry.authors)
            if (!exact && !loose && !external && !byAuthors && !hinted) {
                discarded += entry to "Ningún título coincide"
                return@mapNotNull null
            }
            // Una novela (o algo que no es un cómic) nunca es la obra que se lee en Shiori.
            if (entry.isNovel || !CoverCompat.malAccepts(entry.mediaType)) {
                novelsOnly = true
                discarded += entry to "Es ${entry.mediaType ?: "otro formato"} (no es la obra que lees)"
                return@mapNotNull null
            }
            val reasons = mutableListOf<String>()
            var score = 0
            var conflict = false
            var support = external || matched.size >= 2 || matched.any { distinctive(it) }
            if (external) { score += 100; reasons += "Otro catálogo (MangaDex) la identifica con este número" }
            if (exact) { score += 40; reasons += "Coincide un título" } else if (loose) { score += 20; reasons += "Título casi igual" }
            if (byAuthors) reasons += BY_AUTHORS
            if (hinted) { score += 15; reasons += BY_HINT }
            when (WorkMatcher.authorsAgree(facts.authors, entry.authors)) {
                true -> { score += 30; reasons += "Mismos autores"; support = true }
                false -> { score -= 60; conflict = true; reasons += "Autores distintos" }
                null -> Unit
            }
            val origin = entry.originalLanguage
            if (facts.origin != null && origin != null) {
                if (key(facts.origin) == key(origin)) { score += 10; reasons += "Mismo formato"; support = true } else { score -= 40; conflict = true; reasons += "Otro formato (${entry.mediaType})" }
            }
            val year = entry.startYear
            if (facts.year != null && year != null) {
                if (kotlin.math.abs(facts.year - year) <= 2) { score += 5; support = true } else { score -= 20; conflict = true; reasons += "Otro año ($year)" }
            }
            if (exact && !support) reasons += WEAK_TITLE
            IdCandidate(entry, score, reasons, exact, external, conflict, support)
        }.sortedByDescending { it.score }

        if (candidates.isEmpty()) {
            return IdVerdict(
                IdConfidence.NONE, null, emptyList(),
                when {
                    // M4.3 §9: «solo una novela» únicamente si no hubo otros descartes (si no, se dan todos los motivos).
                    novelsOnly && discarded.all { it.second.startsWith("Es ") } -> "En MyAnimeList solo aparece una novela con ese título (no es la obra que lees)."
                    // M4.2: distinguir «no hay nada» de «hay resultados, pero ninguno es esta obra».
                    // M4.3 §13: todas las que devolvió las habías rechazado tú (no es que no tengan sus títulos).
                    discarded.isNotEmpty() && discarded.all { it.second.startsWith("La rechazaste") } ->
                        "Todas las obras que devolvió MyAnimeList (${discarded.size}) las rechazaste tú para esta obra. Si es otra, búscala a mano."
                    discarded.isNotEmpty() -> "MyAnimeList devolvió ${if (discarded.size == 1) "1 obra" else "${discarded.size} obras"}, pero se descartaron: ${breakdown(discarded)} (ver diagnóstico)."
                    else -> "MyAnimeList no devolvió ninguna obra con sus títulos."
                },
                discarded = discarded,
            )
        }
        // 1. Otro catálogo da su número y nada lo contradice.
        candidates.filter { it.byExternalId && !it.conflict }.singleOrNull()?.let {
            return IdVerdict(IdConfidence.HIGH, it, candidates, "Otro catálogo da su número de MyAnimeList y nada lo contradice.", discarded = discarded)
        }
        val clean = candidates.filter { it.exactTitle && !it.conflict }
        val otherExact = candidates.count { it.exactTitle } - clean.size
        // 2. Un único título exacto sin contradicciones (y ninguna otra con el mismo título). M4.4 §4.1: con algo más a
        // favor que un nombre corto o genérico (si no, se confirma a mano).
        if (clean.size == 1 && otherExact == 0 && rejectedExact == 0 && clean.single().supported) {
            return IdVerdict(IdConfidence.HIGH, clean.single(), candidates, "Coincide un título y nada lo contradice.", discarded = discarded)
        }
        // 3. Varias con el mismo título: si solo una tiene además los mismos autores, es esa. M4.2: también si las
        // demás con ese título tienen autores distintos (homónimos de otra gente).
        // La ampliación exige que las demás solo choquen por autores (no por año o formato: un remake) y que los
        // autores de esta coincidan en un nombre completo, no solo en un apellido.
        val homonyms = clean.size == 1 && otherExact > 0 && rejectedExact == 0 &&
            candidates.filter { it.exactTitle && it.conflict }.all { c -> "Autores distintos" in c.reasons && c.reasons.none { it.startsWith("Otro") } } &&
            WorkMatcher.authorsStrong(facts.authors, clean.single().entry.authors)
        if (clean.size > 1 || homonyms) {
            clean.filter { "Mismos autores" in it.reasons }.singleOrNull()?.let {
                return IdVerdict(IdConfidence.HIGH, it, candidates, "Hay varias con el mismo título; solo esta tiene los mismos autores.", discarded = discarded)
            }
        }
        // 4. Título casi igual respaldado por los autores (y sin otras candidatas).
        val looseOk = candidates.filter { !it.exactTitle && !it.conflict && "Título casi igual" in it.reasons && "Mismos autores" in it.reasons }
        if (clean.isEmpty() && otherExact == 0 && looseOk.size == 1 && candidates.size == 1) {
            return IdVerdict(IdConfidence.HIGH, looseOk.single(), candidates, "Título casi igual y mismos autores.", discarded = discarded)
        }
        val why = when {
            rejectedExact > 0 && clean.size == 1 -> "Descartaste otra con el mismo título: confirma si es esta."
            clean.size == 1 && otherExact == 0 && !clean.single().supported ->
                "Coincide solo un título poco distintivo y no hay otros datos (autores, país, año) que lo confirmen: confírmala tú."
            clean.size > 1 -> "Hay ${clean.size} obras con el mismo título en MyAnimeList."
            BY_AUTHORS in candidates.first().reasons -> "Ningún título coincide, pero tiene los mismos autores: confírmala tú."
            BY_HINT in candidates.first().reasons -> "Coincide un nombre sacado de otra fuente instalada (sin confirmar): confírmala tú."
            candidates.any { it.conflict } -> "El título coincide, pero hay datos que no cuadran (${candidates.first().reasons.filter { it.startsWith("Autores") || it.startsWith("Otro") }.joinToString(", ").ifEmpty { "otra candidata" }})."
            else -> "El título se parece, pero no es igual: confírmalo tú."
        }
        return IdVerdict(IdConfidence.MEDIUM, candidates.first(), candidates, why, multiple = clean.size > 1, discarded = discarded)
    }

    private fun key(lang: String) = if (lang.startsWith("zh")) "zh" else lang.substringBefore('-')

    private const val BY_AUTHORS = "Ningún título coincide: la proponen solo los autores"
    private const val WEAK_TITLE = "Solo coincide un nombre poco distintivo"

    /**
     * M4.4 §4.1: un título que por sí solo distingue la obra: largo (12 letras o más) o en su escritura original (coreano,
     * japonés, chino…). Uno corto («Return», «The Hero») lo comparten muchas obras. M5 §3.3: en esas escrituras, desde
     * 4 caracteres; con 2 o 3 («花火», «귀환») también se repite entre obras y necesita algo más a favor.
     */
    private fun distinctive(key: String) = key.length >= 12 || key.count { it.code > 0x2E7F } >= MIN_NATIVE_DISTINCTIVE
    private const val MIN_NATIVE_DISTINCTIVE = 4
    private const val BY_HINT = "Coincide un nombre de otra fuente instalada (sin confirmar)"

    /** M4.3 §9: cuántas se descartaron por cada motivo («3 sin ningún título igual, 1 novela u otro formato»). */
    fun breakdown(discarded: List<Pair<MalEntry, String>>): String {
        val noTitle = discarded.count { it.second == "Ningún título coincide" }
        val format = discarded.count { it.second.startsWith("Es ") }
        val rejected = discarded.count { it.second.startsWith("La rechazaste") }
        return listOfNotNull(
            noTitle.takeIf { it > 0 }?.let { "$it sin ningún título igual" },
            format.takeIf { it > 0 }?.let { "$it ${if (it == 1) "novela u otro formato" else "novelas u otros formatos"}" },
            rejected.takeIf { it > 0 }?.let { "$it ${if (it == 1) "rechazada" else "rechazadas"} por ti" },
            (discarded.size - noTitle - format - rejected).takeIf { it > 0 }?.let { "$it por otros motivos" },
        ).joinToString(", ")
    }
}

/** Resultado guardado de identificar una obra (para no repetir búsquedas y para la revisión). */
@Entity(tableName = "mal_identify")
data class MalIdentifyEntity(
    @PrimaryKey val workId: String,
    /** [IdStatus]. */
    val status: String,
    /** La vinculada (LINKED) o la mejor candidata (TO_CONFIRM). */
    val malId: Int = 0,
    val malTitle: String = "",
    /** Las candidatas razonables (números separados por «|»), la mejor primero. */
    val candidates: String = "",
    val reason: String = "",
    /** Los títulos con los que se buscó (normalizados y ordenados): si aparecen títulos nuevos, se vuelve a buscar. */
    val titlesKey: String = "",
    val checkedAt: Long,
    /** Números de MyAnimeList que el usuario rechazó para esta obra (separados por «|»). */
    val rejected: String = "",
    /**
     * M4.1: versión del motor que lo guardó. Lo guardado por el de M4 (0) no vale como «no encontrada»: aquel
     * podía dar por buscada una obra sin haber probado todos sus títulos (se vuelve a buscar).
     */
    @androidx.room.ColumnInfo(defaultValue = "0") val engine: Int = 0,
    /** M4.1: consultas ya hechas («servicio:texto», separadas por «\n»): una búsqueda incompleta sigue por las demás. */
    @androidx.room.ColumnInfo(defaultValue = "''") val queried: String = "",
    /** M4.1: el diagnóstico de la última búsqueda (JSON de [IdDiagnostic]; sin datos de la cuenta). */
    @androidx.room.ColumnInfo(defaultValue = "''") val diagnostic: String = "",
) {
    val statusOf: IdStatus get() = IdStatus.entries.firstOrNull { it.name == status } ?: IdStatus.ERROR
    val candidateIds: List<Int> get() = candidates.split('|').mapNotNull { it.toIntOrNull() }
    val rejectedIds: Set<Int> get() = rejected.split('|').mapNotNull { it.toIntOrNull() }.toSet()
    val queriedKeys: Set<String> get() = queried.split('\n').filter { it.isNotBlank() }.toSet()
    val diagnosis: IdDiagnostic? get() = IdDiagnostic.parse(diagnostic)
}

/**
 * M4.1: el resultado de identificar una obra. Una búsqueda que no pudo terminar (sin conexión, límite del servicio,
 * consultas pendientes) nunca se da por «sin coincidencias».
 */
enum class IdStatus(val label: String) {
    LINKED("Vinculada"),
    TO_CONFIRM("Coincidencia probable"),
    MULTIPLE("Varias candidatas"),
    NOT_FOUND("Sin coincidencias"),
    INCOMPLETE("Búsqueda incompleta"),
    INSUFFICIENT("Información insuficiente"),
    CONNECTION("Error de conexión"),
    RATE_LIMITED("Límite temporal del servicio"),
    ERROR("Error al identificar"),
    CONFLICT("Conflicto de vinculación"),
    ;

    /** Hay candidatas y hace falta que elijas. */
    val needsChoice: Boolean get() = this == TO_CONFIRM || this == MULTIPLE

    /** La búsqueda no terminó: se puede reanudar (no es un resultado). */
    val unfinished: Boolean get() = this == INCOMPLETE || this == CONNECTION || this == RATE_LIMITED || this == ERROR
}

/** M4.1: diagnóstico de una identificación, para saber por qué una obra no se vinculó (se puede copiar). */
@kotlinx.serialization.Serializable
data class IdDiagnostic(
    val at: Long = 0,
    /** Títulos conocidos y de dónde salieron. */
    val titles: List<Item> = emptyList(),
    /** Consultas hechas (servicio, texto, resultado, si fue de la caché). */
    val queries: List<Query> = emptyList(),
    /** Títulos que quedaron por consultar. */
    val pending: List<String> = emptyList(),
    val candidates: List<Candidate> = emptyList(),
    val notes: List<String> = emptyList(),
    val requests: Int = 0,
    val result: String = "",
    /** M4.3 §12: versión del motor y tipo de búsqueda (automática, a petición, manual). */
    val engine: Int = 0,
    val mode: String = "",
) {
    @kotlinx.serialization.Serializable
    data class Item(val text: String, val from: String, val lang: String = "")

    @kotlinx.serialization.Serializable
    data class Query(val service: String, val text: String, val outcome: String, val cached: Boolean = false)

    @kotlinx.serialization.Serializable
    data class Candidate(val malId: Int, val title: String, val verdict: String)

    fun encode(): String = JSON.encodeToString(serializer(), this)

    /** El diagnóstico en texto, para copiarlo (sin datos de la cuenta, tokens ni correos). */
    fun toText(workTitle: String, status: IdStatus?): String = buildString {
        appendLine("Diagnóstico de identificación en MyAnimeList — $workTitle")
        status?.let { appendLine("Resultado: ${it.label}") }
        if (result.isNotBlank()) appendLine("Motivo: $result")
        if (at > 0) appendLine("Fecha: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(java.util.Date(at))}")
        if (engine > 0) appendLine("Motor de identificación: versión $engine")
        if (mode.isNotBlank()) appendLine("Tipo de búsqueda: $mode")
        appendLine("Peticiones: $requests")
        appendLine()
        appendLine("Títulos conocidos (${titles.size}):")
        titles.forEach { appendLine("  • ${it.text} — ${it.from}${if (it.lang.isNotBlank()) " [${it.lang}]" else ""}") }
        if (queries.isNotEmpty()) {
            appendLine()
            appendLine("Consultas (${queries.size}):")
            queries.forEach { appendLine("  • ${it.service}: «${it.text}» → ${it.outcome}${if (it.cached) " (caché)" else ""}") }
        }
        if (pending.isNotEmpty()) {
            appendLine()
            appendLine("Pendientes de consultar (${pending.size}):")
            pending.forEach { appendLine("  • $it") }
        }
        if (candidates.isNotEmpty()) {
            appendLine()
            appendLine("Candidatas:")
            candidates.forEach { appendLine("  • ${it.malId} «${it.title}» → ${it.verdict}") }
        }
        if (notes.isNotEmpty()) {
            appendLine()
            appendLine("Notas:")
            notes.forEach { appendLine("  • $it") }
        }
    }.trimEnd()

    companion object {
        private val JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = false }

        fun parse(raw: String?): IdDiagnostic? =
            raw?.takeIf { it.isNotBlank() }?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

@Dao
interface MalIdentifyDao {
    @Query("SELECT * FROM mal_identify WHERE workId = :workId")
    suspend fun get(workId: String): MalIdentifyEntity?

    @Query("SELECT * FROM mal_identify WHERE workId = :workId")
    fun observe(workId: String): Flow<MalIdentifyEntity?>

    @Query("SELECT * FROM mal_identify")
    suspend fun all(): List<MalIdentifyEntity>

    @Query("SELECT * FROM mal_identify")
    fun observeAll(): Flow<List<MalIdentifyEntity>>

    @Upsert
    suspend fun upsert(entity: MalIdentifyEntity)

    @Query("DELETE FROM mal_identify WHERE workId = :workId")
    suspend fun delete(workId: String)
}
