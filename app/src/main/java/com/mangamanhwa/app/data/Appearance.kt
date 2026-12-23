package com.mangamanhwa.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * M9: preferencias visuales de Shiori (Ajustes › Apariencia). Todo es opcional y los valores de serie reproducen la
 * apariencia anterior a M9: al actualizar la app se ve igual. Solo aspecto: nunca cambia el seguimiento, las descargas,
 * los avisos ni ningún dato de lectura. Se guarda en un solo ajuste (JSON) que viaja en las copias de seguridad; las
 * copias antiguas, sin él, dejan los valores de serie.
 */
@Serializable
data class Appearance(
    /** Seguir el modo claro/oscuro del teléfono: en modo claro se usa [lightTheme] (los colores propios, en oscuro). */
    val followSystem: Boolean = false,
    val lightTheme: String = "Claro",
    /** Tamaño del texto dentro de Shiori, encima del que elijas en Android (1 = igual). */
    val textScale: Float = 1f,
    val motion: Motion = Motion.NORMAL,
    val fichaTransition: FichaTransition = FichaTransition.SLIDE,
    val home: CardStyle = CardStyle.HOME,
    val library: CardStyle = CardStyle.LIBRARY,
    val explore: CardStyle = CardStyle.HOME,
    val homeLayout: HomeLayout = HomeLayout(),
    val calendar: CalendarLook = CalendarLook(),
    val ficha: FichaLayout = FichaLayout(),
) {
    /** Valores fuera de rango (una copia editada a mano o de otra versión) vuelven a lo razonable. */
    fun sanitized(): Appearance = copy(
        textScale = textScale.takeIf { it.isFinite() }?.coerceIn(TEXT_SCALES.first(), TEXT_SCALES.last()) ?: 1f,
        lightTheme = lightTheme.take(40),
        home = home.sanitized(),
        library = library.sanitized(),
        explore = explore.sanitized(),
        homeLayout = homeLayout.sanitized(),
        ficha = ficha.sanitized(),
    )

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        val TEXT_SCALES = listOf(0.85f, 1f, 1.15f, 1.3f)
        internal val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = false; coerceInputValues = true }

        /** Lo guardado; si falta o no se entiende, los valores de serie (nunca un error al abrir la app). */
        fun parse(saved: String?): Appearance =
            saved?.takeIf { it.isNotBlank() }?.let { runCatching { JSON.decodeFromString(serializer(), it).sanitized() }.getOrNull() } ?: Appearance()
    }
}

@Serializable
enum class Motion(val label: String, val detail: String) {
    NORMAL("Normales", "Como hasta ahora"),
    REDUCED("Reducidas", "Más cortas y sin rebotes"),
    NONE("Sin animaciones decorativas", "Los cambios de pantalla son inmediatos; el lector no cambia"),
}

@Serializable
enum class FichaTransition(val label: String) {
    SLIDE("Deslizar desde abajo (de serie)"),
    FADE("Aparecer"),
    NONE("Sin transición"),
}

@Serializable
enum class CardDensity(val label: String) { COMPACT("Compacta"), BALANCED("Equilibrada"), DETAILED("Detallada") }

/** M9 §cards: qué se ve en las tarjetas de una pantalla y cómo. */
@Serializable
data class CardStyle(
    val title: Boolean = true,
    val personalStatus: Boolean = true,
    val pubStatus: Boolean = true,
    val rating: Boolean = true,
    val pending: Boolean = true,
    val downloads: Boolean = true,
    val news: Boolean = true,
    val progress: Boolean = true,
    val source: Boolean = false,
    val format: Boolean = true,
    val mal: Boolean = false,
    /** Esquinas de la portada (dp). */
    val corner: Int = 12,
    /** Separación entre tarjetas (dp). */
    val spacing: Int = 12,
    val titleLines: Int = 2,
    /** -1 pequeño, 0 normal, 1 grande. */
    val titleSize: Int = 0,
    /** Portada entera (con bandas) en vez de recortada para llenar la tarjeta. */
    val fitCover: Boolean = false,
    /** Etiquetas encima de la portada (de serie) o debajo, para ver la portada limpia. */
    val labelsOnCover: Boolean = true,
) {
    fun sanitized() = copy(corner = corner.coerceIn(0, 28), spacing = spacing.coerceIn(2, 24), titleLines = titleLines.coerceIn(1, 3), titleSize = titleSize.coerceIn(-1, 1))

    /** Aplica una densidad lista conservando esquinas y portada. */
    fun withDensity(density: CardDensity, base: CardStyle): CardStyle = when (density) {
        CardDensity.COMPACT -> base.copy(
            corner = corner, fitCover = fitCover, personalStatus = false, pubStatus = false, rating = false, downloads = false,
            progress = false, source = false, mal = false, titleLines = 1, titleSize = -1, spacing = 6,
        )
        CardDensity.BALANCED -> base.copy(corner = corner, fitCover = fitCover)
        CardDensity.DETAILED -> base.copy(corner = corner, fitCover = fitCover, source = true, mal = true, titleLines = 3, spacing = base.spacing + 2)
    }

    companion object {
        /** Tarjetas de Inicio y Explorar tal como eran antes de M9. */
        val HOME = CardStyle(corner = 10, spacing = 10)
        val LIBRARY = CardStyle(corner = 12, spacing = 12)
    }
}

/** M9: cómo se ve Inicio. Orden y secciones ocultas siguen en sus ajustes de siempre. */
@Serializable
data class HomeLayout(
    /** Solo «Continuar leyendo» y «Mi lista», sin portadas grandes. */
    val minimal: Boolean = false,
    /** Por sección (nombre de [HomeSection]): obras como mucho (0 = las de siempre), tamaño de portada y cuadrícula. */
    val sections: Map<String, HomeSectionLook> = emptyMap(),
) {
    fun of(section: HomeSection) = sections[section.name] ?: HomeSectionLook()

    fun sanitized() = copy(sections = sections.filterKeys { k -> HomeSection.entries.any { it.name == k } }.mapValues { it.value.sanitized() })
}

@Serializable
data class HomeSectionLook(
    val count: Int = 0,
    /** -1 pequeña, 0 normal, 1 grande. */
    val cover: Int = 0,
    /** Cuadrícula en vez de fila deslizable (solo en las secciones con portadas). */
    val grid: Boolean = false,
) {
    fun sanitized() = copy(count = count.coerceIn(0, 30), cover = cover.coerceIn(-1, 1))

    companion object {
        val COUNTS = listOf(0, 5, 10, 20)
    }
}

/** M9: el Calendario. Solo aspecto: ocultar algo aquí no cambia el seguimiento, las descargas ni los avisos. */
@Serializable
data class CalendarLook(
    val compact: Boolean = false,
    /** Datos secundarios (fuente, precisión, confianza…) bajo cada obra. */
    val secondary: Boolean = true,
    /** Colores por categoría (confirmado, observado, estimado…). Apagado: todo en el color de texto. */
    val categoryColors: Boolean = true,
)

/** M9: las secciones secundarias de la ficha: orden, plegadas al abrir y ocultas. Los capítulos siempre se ven. */
@Serializable
data class FichaLayout(
    val order: List<String> = FichaSection.DEFAULT.map { it.name },
    val collapsed: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
) {
    /** El orden guardado, con las secciones nuevas al final y sin nombres desconocidos. */
    val sections: List<FichaSection>
        get() = (order.mapNotNull { n -> FichaSection.entries.firstOrNull { it.name == n } } + FichaSection.DEFAULT).distinct()

    fun sanitized() = copy(
        order = sections.map { it.name },
        collapsed = collapsed.filterTo(HashSet()) { n -> FichaSection.entries.any { it.name == n } },
        hidden = hidden.filterTo(HashSet()) { n -> FichaSection.entries.any { it.name == n } },
    )
}

enum class FichaSection(val label: String) {
    RATING("Valoración"),
    REVIEW("Reseña"),
    COLLECTIONS("Colecciones"),
    MAL("MyAnimeList"),
    DESCRIPTION("Descripción"),
    PUBLICATION("Publicación"),
    STATS("Estadísticas de la obra"),
    TECHNICAL("Información técnica"),
    BOOKMARKS("Marcadores y notas"),
    ;

    companion object {
        val DEFAULT = entries.toList()
    }
}

/**
 * M9: un perfil de apariencia. Solo preferencias visuales: colores, [Appearance], orden y visibilidad de las secciones de
 * Inicio. Nunca cuentas, credenciales, obras, historial, valoraciones ni datos de lectura.
 */
@Serializable
data class AppearanceProfile(
    val name: String,
    val colors: String = "",
    val appearance: Appearance = Appearance(),
    val homeOrder: String? = null,
    val homeHidden: String? = null,
) {
    fun sanitized() = copy(
        name = name.trim().take(40).ifEmpty { "Perfil" },
        colors = colors.take(2_000),
        appearance = appearance.sanitized(),
        homeOrder = homeOrder?.take(500),
        homeHidden = homeHidden?.take(500),
    )

    companion object {
        private const val FORMAT = "shiori-apariencia"

        @Serializable
        private data class FileV1(val format: String = FORMAT, val version: Int = 1, val profile: AppearanceProfile)

        @Serializable
        private data class Saved(val profiles: List<AppearanceProfile> = emptyList())

        /** El archivo que se exporta (texto JSON legible). */
        fun export(profile: AppearanceProfile): String = Json { prettyPrint = true; encodeDefaults = false }.encodeToString(FileV1.serializer(), FileV1(profile = profile.sanitized()))

        /**
         * Lee un archivo exportado. Devuelve el perfil o el motivo por el que no vale (no es un archivo de apariencia de
         * Shiori, es de una versión más nueva, está dañado o es demasiado grande).
         */
        fun import(text: String): Result<AppearanceProfile> = runCatching {
            require(text.length <= 64_000) { "El archivo es demasiado grande para ser un perfil de apariencia." }
            val file = runCatching { Appearance.JSON.decodeFromString(FileV1.serializer(), text) }
                .getOrElse { throw IllegalArgumentException("No es un perfil de apariencia de Shiori, o está dañado.") }
            require(file.format == FORMAT) { "No es un perfil de apariencia de Shiori." }
            require(file.version <= 1) { "El perfil es de una versión más nueva de Shiori. Actualiza la app para importarlo." }
            file.profile.sanitized()
        }

        fun parseAll(saved: String?): List<AppearanceProfile> =
            saved?.takeIf { it.isNotBlank() }?.let { runCatching { Appearance.JSON.decodeFromString(Saved.serializer(), it).profiles.map { p -> p.sanitized() } }.getOrNull() }.orEmpty()

        fun encodeAll(profiles: List<AppearanceProfile>): String = Appearance.JSON.encodeToString(Saved.serializer(), Saved(profiles))
    }
}
