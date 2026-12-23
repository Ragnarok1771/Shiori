package com.mangamanhwa.app.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

/**
 * Cada color de la app que se puede cambiar en Ajustes > Apariencia. [derived]: sin elegirlo, sale de los demás (M9:
 * superficies, textos, iconos, seleccionados, etiquetas, progreso y gráficos), así la apariencia de serie no cambia.
 */
enum class ThemeColor(val label: String, val group: String, val default: Long, val derived: Boolean = false) {
    ACCENT("Color principal", "Interfaz", 0xFFFF5C8A),
    SECONDARY("Color secundario", "Interfaz", 0xFFB9A8FF),
    BACKGROUND("Fondo", "Interfaz", 0xFF121216),
    SURFACE("Superficies (tarjetas, menús)", "Interfaz", 0, derived = true),
    TEXT("Textos", "Interfaz", 0, derived = true),
    ICONS("Iconos y textos secundarios", "Interfaz", 0, derived = true),
    SELECTED("Seleccionados (pestaña activa, filtros)", "Interfaz", 0, derived = true),
    NEW_BADGE("Etiqueta «NUEVO»", "Etiquetas", 0xFFFFD54F),
    TAGS("Etiquetas de las tarjetas (formato)", "Etiquetas", 0, derived = true),
    PROGRESS("Barras de progreso", "Progreso y gráficos", 0, derived = true),
    CHARTS("Gráficos del Resumen", "Progreso y gráficos", 0, derived = true),
    READING("Leyendo", "Estados de lectura", 0xFF4CAF50),
    PAUSED("Pausado", "Estados de lectura", 0xFFFFB300),
    PLANNED("Plan para leer", "Estados de lectura", 0xFF42A5F5),
    COMPLETED("Completado", "Estados de lectura", 0xFFAB47BC),
    DROPPED("Abandonado", "Estados de lectura", 0xFFEF5350),
}

/** Los colores elegidos por el usuario (solo se guardan los que cambió). */
data class ThemeColors(val custom: Map<ThemeColor, Int> = emptyMap()) {
    operator fun get(key: ThemeColor): Color = custom[key]?.let(::Color) ?: if (key.derived) derived(key) else Color(key.default.toInt())

    /** El color elegido, o null si es uno de los que salen de los demás y no se ha elegido. */
    fun chosen(key: ThemeColor): Color? = custom[key]?.let(::Color) ?: if (key.derived) null else Color(key.default.toInt())

    /** Lo que se ve sin elegir un color derivado (el mismo cálculo que [colorSchemeFor]). */
    private fun derived(key: ThemeColor): Color {
        val scheme = colorSchemeFor(this)
        return when (key) {
            ThemeColor.SURFACE -> scheme.surfaceContainerHigh
            ThemeColor.TEXT -> scheme.onSurface
            ThemeColor.ICONS -> scheme.onSurfaceVariant
            ThemeColor.SELECTED -> scheme.secondaryContainer
            else -> scheme.primary
        }
    }

    fun with(key: ThemeColor, color: Color?): ThemeColors =
        ThemeColors(if (color == null) custom - key else custom + (key to color.toArgb()))

    /** "ACCENT=ff5c8a…;BACKGROUND=…" para guardarlo en los ajustes. */
    fun encode(): String = custom.entries.joinToString(";") { (k, v) -> "${k.name}=${Integer.toHexString(v)}" }

    companion object {
        fun parse(saved: String?): ThemeColors = ThemeColors(
            saved.orEmpty().split(';').mapNotNull { part ->
                val (name, hex) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                val key = ThemeColor.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
                // M9: siempre opaco; un perfil importado con «ff0000» (sin alfa) dejaría el texto transparente.
                val value = hex.toLongOrNull(16)?.toInt()?.or(0xFF000000.toInt()) ?: return@mapNotNull null
                key to value
            }.toMap(),
        )
    }
}

/** Combinaciones listas para elegir de un toque. */
data class ThemePreset(val name: String, val colors: Map<ThemeColor, Long>)

/** M9: los temas listos. «Shiori clásico» es la apariencia de siempre (de serie). */
val THEME_PRESETS = listOf(
    ThemePreset("Shiori clásico", emptyMap()),
    ThemePreset(
        "Claro",
        mapOf(ThemeColor.ACCENT to 0xFFD81B60, ThemeColor.SECONDARY to 0xFF6750A4, ThemeColor.BACKGROUND to 0xFFFAF7FA),
    ),
    ThemePreset(
        "Oscuro",
        mapOf(ThemeColor.ACCENT to 0xFF8AB4F8, ThemeColor.SECONDARY to 0xFFC58AF9, ThemeColor.BACKGROUND to 0xFF1B1B1F),
    ),
    ThemePreset("AMOLED", mapOf(ThemeColor.BACKGROUND to 0xFF000000)),
    ThemePreset(
        "Sakura",
        mapOf(ThemeColor.ACCENT to 0xFFF8A5C2, ThemeColor.SECONDARY to 0xFFFFD6A5, ThemeColor.BACKGROUND to 0xFF1F1519),
    ),
    ThemePreset(
        "Océano",
        mapOf(ThemeColor.ACCENT to 0xFF4FC3F7, ThemeColor.SECONDARY to 0xFF80CBC4, ThemeColor.BACKGROUND to 0xFF0E1621),
    ),
    ThemePreset(
        "Bosque",
        mapOf(ThemeColor.ACCENT to 0xFF66BB6A, ThemeColor.SECONDARY to 0xFFD4E157, ThemeColor.BACKGROUND to 0xFF111812),
    ),
    ThemePreset(
        "Lavanda",
        mapOf(ThemeColor.ACCENT to 0xFFB388FF, ThemeColor.SECONDARY to 0xFFFF80AB, ThemeColor.BACKGROUND to 0xFF15121E),
    ),
    ThemePreset(
        "Ámbar",
        mapOf(ThemeColor.ACCENT to 0xFFFFB300, ThemeColor.SECONDARY to 0xFFFFE082, ThemeColor.BACKGROUND to 0xFF17130B),
    ),
    ThemePreset(
        "Escala de grises",
        mapOf(ThemeColor.ACCENT to 0xFFE0E0E0, ThemeColor.SECONDARY to 0xFF9E9E9E, ThemeColor.BACKGROUND to 0xFF121212),
    ),
    ThemePreset(
        "Atardecer",
        mapOf(ThemeColor.ACCENT to 0xFFFF8A50, ThemeColor.SECONDARY to 0xFFFFD180, ThemeColor.BACKGROUND to 0xFF1A1210),
    ),
)

/** Los colores de la interfaz que cambia un tema listo (las etiquetas y los estados de lectura, no). */
val PRESET_KEYS = setOf(
    ThemeColor.ACCENT, ThemeColor.SECONDARY, ThemeColor.BACKGROUND,
    ThemeColor.SURFACE, ThemeColor.TEXT, ThemeColor.ICONS, ThemeColor.SELECTED,
)

/** Aplica un tema listo conservando etiquetas, estados de lectura, progreso y gráficos. */
fun ThemeColors.withPreset(preset: ThemePreset): ThemeColors =
    ThemeColors(custom.filterKeys { it !in PRESET_KEYS } + preset.colors.mapValues { it.value.toInt() })

/** El tema listo que se ve ahora (null: colores propios). */
fun ThemeColors.preset(): ThemePreset? =
    THEME_PRESETS.firstOrNull { p -> custom.filterKeys { it in PRESET_KEYS } == p.colors.mapValues { it.value.toInt() } }

/**
 * M9: colores de los estados de lectura que se distinguen con los tipos más comunes de daltonismo (paleta de Okabe e
 * Ito). Los estados también se dicen siempre con texto.
 */
val COLORBLIND_STATUS = mapOf(
    ThemeColor.READING to 0xFF009E73,
    ThemeColor.PAUSED to 0xFFE69F00,
    ThemeColor.PLANNED to 0xFF56B4E9,
    ThemeColor.COMPLETED to 0xFFCC79A7,
    ThemeColor.DROPPED to 0xFFD55E00,
)

/**
 * M9: con «Seguir el modo del teléfono», en modo claro se usa el tema claro elegido (con tus etiquetas y estados); en
 * oscuro, tus colores. Si tus colores ya son claros, se dejan como están.
 */
fun ThemeColors.forSystem(followSystem: Boolean, systemDark: Boolean, lightTheme: String): ThemeColors {
    if (!followSystem || systemDark) return this
    if (this[ThemeColor.BACKGROUND].luminance() > 0.5f) return this
    val light = THEME_PRESETS.firstOrNull { it.name == lightTheme && it.colors[ThemeColor.BACKGROUND]?.let { bg -> Color(bg.toInt()).luminance() > 0.5f } == true }
        ?: THEME_PRESETS.first { it.name == "Claro" }
    return withPreset(light)
}

/** Contraste entre dos colores según WCAG (1 a 21). */
fun contrast(a: Color, b: Color): Float {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + 0.05f) / (lo + 0.05f)
}

/** Un problema de contraste: qué color, con cuál y qué contraste tiene. */
data class ContrastIssue(val key: ThemeColor, val against: String, val ratio: Float, val needed: Float)

/**
 * M9: los colores elegidos que se leerían mal (textos por debajo de 4,5:1; iconos, color principal y seleccionados por
 * debajo de 3:1 frente al fondo).
 */
fun ThemeColors.contrastIssues(): List<ContrastIssue> {
    val scheme = colorSchemeFor(this)
    val checks = listOf(
        Triple(ThemeColor.TEXT, scheme.onSurface to scheme.background, 4.5f),
        Triple(ThemeColor.TEXT, scheme.onSurface to scheme.surfaceContainerHigh, 4.5f),
        Triple(ThemeColor.ICONS, scheme.onSurfaceVariant to scheme.background, 3f),
        Triple(ThemeColor.ACCENT, scheme.primary to scheme.background, 3f),
        Triple(ThemeColor.SELECTED, scheme.onSecondaryContainer to scheme.secondaryContainer, 4.5f),
    )
    return checks.mapNotNull { (key, pair, needed) ->
        val ratio = contrast(pair.first, pair.second)
        if (ratio < needed) ContrastIssue(key, if (pair.second == scheme.background) "el fondo" else "las superficies", ratio, needed) else null
    }.distinctBy { it.key }
}

/**
 * M9: corrige el contraste: los colores derivados que se leen mal vuelven a calcularse solos, y el color principal se
 * aclara u oscurece lo justo frente al fondo. Lo demás no se toca.
 */
fun ThemeColors.fixedContrast(): ThemeColors {
    var fixed = this
    repeat(2) {
        fixed.contrastIssues().forEach { issue ->
            fixed = when (issue.key) {
                ThemeColor.ACCENT -> {
                    val bg = fixed[ThemeColor.BACKGROUND]
                    val target = if (bg.luminance() > 0.5f) Color.Black else Color.White
                    var accent = fixed[ThemeColor.ACCENT]
                    var step = 0
                    while (contrast(accent, bg) < 3f && step < 20) { accent = lerp(accent, target, 0.1f); step++ }
                    fixed.with(ThemeColor.ACCENT, accent)
                }
                else -> fixed.with(issue.key, null).let { if (issue.key == ThemeColor.TEXT) it.with(ThemeColor.SURFACE, null) else it }
            }
        }
    }
    return fixed
}

/** Texto legible encima de [color] (negro sobre colores claros, blanco sobre oscuros). */
fun contentOn(color: Color): Color = if (color.luminance() > 0.45f) Color(0xFF16141A) else Color.White

/** Esquema de colores completo a partir de los colores principales elegidos. */
fun colorSchemeFor(colors: ThemeColors): ColorScheme {
    val bg = colors[ThemeColor.BACKGROUND]
    val accent = colors[ThemeColor.ACCENT]
    val second = colors[ThemeColor.SECONDARY]
    val light = bg.luminance() > 0.5f
    // M9: textos, superficies, iconos y seleccionados elegidos; sin elegir, como siempre.
    val onBg = colors.custom[ThemeColor.TEXT]?.let(::Color) ?: if (light) Color(0xFF1C1A20) else Color(0xFFE6E1E6)
    val surface = colors.custom[ThemeColor.SURFACE]?.let(::Color)
    fun tone(fraction: Float) = lerp(surface ?: bg, onBg, if (surface != null) fraction * 0.5f else fraction)
    val strong = if (light) Color.Black else Color.White
    val base = if (light) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = contentOn(accent),
        primaryContainer = lerp(bg, accent, if (light) 0.22f else 0.3f),
        onPrimaryContainer = lerp(accent, strong, 0.7f),
        inversePrimary = lerp(accent, bg, 0.4f),
        secondary = second,
        onSecondary = contentOn(second),
        secondaryContainer = colors.custom[ThemeColor.SELECTED]?.let(::Color) ?: lerp(bg, second, if (light) 0.22f else 0.25f),
        onSecondaryContainer = colors.custom[ThemeColor.SELECTED]?.let { contentOn(Color(it)) } ?: lerp(second, strong, 0.7f),
        tertiary = second,
        onTertiary = contentOn(second),
        tertiaryContainer = lerp(bg, second, 0.25f),
        onTertiaryContainer = lerp(second, strong, 0.7f),
        background = bg,
        onBackground = onBg,
        surface = bg,
        onSurface = onBg,
        surfaceVariant = tone(0.11f),
        onSurfaceVariant = colors.custom[ThemeColor.ICONS]?.let(::Color) ?: lerp(bg, onBg, 0.82f),
        surfaceTint = accent,
        inverseSurface = onBg,
        inverseOnSurface = bg,
        surfaceBright = tone(0.16f),
        surfaceDim = bg,
        surfaceContainerLowest = lerp(bg, if (light) Color.White else Color.Black, 0.4f),
        surfaceContainerLow = tone(0.03f),
        surfaceContainer = tone(0.045f),
        surfaceContainerHigh = tone(0.085f),
        surfaceContainerHighest = tone(0.13f),
        outline = tone(0.58f),
        outlineVariant = tone(0.24f),
    )
}

/** Colores propios de Shiori que no están en el esquema de Material (etiquetas y estados). */
val LocalThemeColors = staticCompositionLocalOf { ThemeColors() }

/** M9: color de una categoría (etiquetas, progreso, gráficos); sin elegir, el principal de siempre. */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun categoryColor(key: ThemeColor): Color = LocalThemeColors.current.custom[key]?.let(::Color) ?: MaterialTheme.colorScheme.primary

@Composable
fun MangaTheme(
    colors: ThemeColors = ThemeColors(),
    appearance: com.mangamanhwa.app.data.Appearance = com.mangamanhwa.app.data.Appearance(),
    content: @Composable () -> Unit,
) {
    val scheme = remember(colors) { colorSchemeFor(colors) }
    // M9: el tamaño del texto de Shiori se multiplica por el que elijas en Android (nunca lo sustituye).
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scaled = remember(density, appearance.textScale) {
        if (appearance.textScale == 1f) density else androidx.compose.ui.unit.Density(density.density, density.fontScale * appearance.textScale)
    }
    CompositionLocalProvider(
        LocalThemeColors provides colors,
        LocalAppearance provides appearance,
        androidx.compose.ui.platform.LocalDensity provides scaled,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** M9: la apariencia elegida (tarjetas, Inicio, Calendario, fichas…), para las pantallas que la usan. */
val LocalAppearance = androidx.compose.runtime.staticCompositionLocalOf { com.mangamanhwa.app.data.Appearance() }
