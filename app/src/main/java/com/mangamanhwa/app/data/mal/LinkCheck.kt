package com.mangamanhwa.app.data.mal

import com.mangamanhwa.app.data.WorkFormat

/**
 * M4.4 §6: por qué una vinculación que ya existe puede ser de otra obra. Solo con datos que ya hay (la ficha de MyAnimeList
 * guardada, los títulos y autores de tus fuentes, el país de origen): no cambia nada, solo explica. Vacío = nada raro.
 */
object LinkCheck {
    fun reasons(
        ownTitles: List<String>,
        malTitle: String,
        malAltTitles: List<String>,
        ownAuthors: List<String>,
        malAuthors: List<String>,
        origin: String?,
        mediaType: String?,
        sharedWith: String?,
    ): List<String> {
        val out = mutableListOf<String>()
        val malType = WorkFormat.fromMalType(mediaType)
        if (malType == WorkFormat.INCOMPATIBLE) out += "En MyAnimeList es una novela u otro formato que Shiori no lee."
        val own = WorkFormat.ofOrigin(origin)
        if (own != null && own != WorkFormat.INCOMPATIBLE && malType != null && malType != WorkFormat.INCOMPATIBLE && own != malType) {
            out += "Tu fuente dice que es ${own.name.lowercase()}; MyAnimeList, ${malType.name.lowercase()}."
        }
        if (WorkMatcher.authorsAgree(ownAuthors, malAuthors) == false) {
            out += "Los autores no coinciden (${ownAuthors.take(2).joinToString(", ")} / ${malAuthors.take(2).joinToString(", ")})."
        }
        val malAll = listOf(malTitle) + malAltTitles
        // Con un solo título (a menudo solo la traducción) no se puede decir nada; con varios, alguno debería coincidir.
        val shared = WorkMatcher.names(ownTitles).intersect(WorkMatcher.names(malAll)).isNotEmpty() ||
            ownTitles.map(TitleKeys::loose).toSet().intersect(malAll.map(TitleKeys::loose).toSet()).any { it.length >= 4 }
        if (ownTitles.size >= 2 && !shared) out += "Ningún título de tus fuentes coincide con los de MyAnimeList."
        val extra = TitleKeys.markers(malTitle) - ownTitles.flatMap(TitleKeys::markers).toSet()
        if (ownTitles.isNotEmpty() && extra.isNotEmpty()) {
            out += "En MyAnimeList lleva «${extra.sorted().joinToString(", ")}» y tus títulos no: puede ser otra temporada, una secuela o una adaptación."
        }
        sharedWith?.let { out += "El mismo número está vinculado también a «$it»." }
        return out
    }
}

/** M4.4 §6: la revisión preventiva de las obras ya vinculadas (independiente de la de las obras sin vincular). */
data class LinkCheckState(
    val running: Boolean = false,
    val total: Int = 0,
    val done: Int = 0,
    val current: String? = null,
    /** Restos de vinculaciones anteriores retirados sin preguntar (no cambian qué obra es). */
    val repaired: Int = 0,
    /** Para que las mires tú: Shiori no cambia ninguna. */
    val suspects: List<ReviewItem> = emptyList(),
    /** Sin ficha de MyAnimeList guardada: se consultan al final, de una en una. */
    val online: Int = 0,
    val finished: Boolean = false,
    val cancelled: Boolean = false,
)
