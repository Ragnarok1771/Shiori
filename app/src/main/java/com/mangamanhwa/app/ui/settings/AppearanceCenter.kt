package com.mangamanhwa.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mangamanhwa.app.data.Appearance
import com.mangamanhwa.app.data.AppearanceProfile
import com.mangamanhwa.app.data.CalendarLook
import com.mangamanhwa.app.data.CardDensity
import com.mangamanhwa.app.data.CardStyle
import com.mangamanhwa.app.data.FichaLayout
import com.mangamanhwa.app.data.FichaSection
import com.mangamanhwa.app.data.FichaTransition
import com.mangamanhwa.app.data.HomeLayout
import com.mangamanhwa.app.data.HomeSection
import com.mangamanhwa.app.data.HomeSectionLook
import com.mangamanhwa.app.data.Motion
import com.mangamanhwa.app.data.Settings
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.ui.components.MangaCoverCard
import com.mangamanhwa.app.ui.theme.COLORBLIND_STATUS
import com.mangamanhwa.app.ui.theme.ColorPickerDialog
import com.mangamanhwa.app.ui.theme.MangaTheme
import com.mangamanhwa.app.ui.theme.THEME_PRESETS
import com.mangamanhwa.app.ui.theme.ThemeColor
import com.mangamanhwa.app.ui.theme.ThemeColors
import com.mangamanhwa.app.ui.theme.contrastIssues
import com.mangamanhwa.app.ui.theme.fixedContrast
import com.mangamanhwa.app.ui.theme.preset
import com.mangamanhwa.app.ui.theme.withPreset
import kotlinx.coroutines.launch

/** M9: las secciones del centro de personalización (Ajustes › Apariencia). */
internal enum class LookSection(val title: String, val subtitle: String) {
    THEMES("Temas y colores", "Temas listos, cada color de la app, modo del teléfono y contraste"),
    CARDS("Tarjetas y portadas", "Qué datos se ven, esquinas, separación, títulos y densidad"),
    HOME("Inicio", "Obras por sección, tamaño de portada, cuadrícula y modo mínimo"),
    LIBRARY("Biblioteca", "Columnas o lista y sus tarjetas"),
    EXPLORE("Explorar", "Columnas o lista y sus tarjetas"),
    CALENDAR("Calendario", "Vista compacta, datos secundarios y colores de categoría"),
    FICHA("Fichas", "Orden de las secciones, cuáles empiezan plegadas y cuáles se ocultan"),
    MOTION("Navegación, animaciones y texto", "Animaciones, transición de las fichas y tamaño del texto"),
    PROFILES("Perfiles de apariencia", "Guarda, cambia, exporta e importa combinaciones"),
}

const val LOOK_PREVIEW_TAG = "look-preview"
fun lookSectionTag(section: String) = "look-section:$section"

/**
 * M9: centro de personalización. Todo es opcional y lo de serie es la apariencia de siempre. Solo cambia el aspecto:
 * nunca el seguimiento, las descargas, los avisos ni ningún dato de lectura.
 */
@Composable
internal fun AppearanceCenter(settings: Settings, repo: SettingsRepository) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val section = open?.let { n -> LookSection.entries.firstOrNull { it.name == n } }
    BackHandler(enabled = section != null) { open = null }
    val scope = rememberCoroutineScope()
    val look = settings.appearance
    fun save(new: Appearance) = scope.launch { repo.setAppearance(new) }

    LookPreview(settings)
    if (section == null) {
        Text(
            "Todo es opcional: lo de serie es el aspecto de siempre de Shiori. Cambiar el aspecto nunca toca tu biblioteca, " +
                "tu progreso, las descargas ni los avisos.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LookSection.entries.forEach { s ->
            Box(Modifier.testTag(lookSectionTag(s.name))) { ActionRow(s.title, s.subtitle) { open = s.name } }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        ResetAll(settings, repo)
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
        TextButton(onClick = { open = null }) { Text("‹ Apariencia") }
        Text(section.title, style = MaterialTheme.typography.titleMedium)
    }
    when (section) {
        LookSection.THEMES -> ThemesSection(settings, repo)
        LookSection.CARDS -> CardsSection(look, ::save)
        LookSection.HOME -> HomeLookSection(settings, repo, ::save)
        LookSection.LIBRARY -> {
            LayoutChoice("Biblioteca", settings.libraryLayout) { scope.launch { repo.setLibraryLayout(it) } }
            Hint("Las tarjetas de la Biblioteca se eligen en «Tarjetas y portadas › Biblioteca»; son independientes de las de Inicio y Explorar. Los filtros, la búsqueda y los iconos de arriba no cambian.")
            ActionRow("Tarjetas de la Biblioteca", summary(look.library)) { open = LookSection.CARDS.name }
        }
        LookSection.EXPLORE -> {
            LayoutChoice("Explorar", settings.exploreLayout) { scope.launch { repo.setExploreLayout(it) } }
            Hint("Las tarjetas de Explorar se eligen en «Tarjetas y portadas › Explorar».")
            ActionRow("Tarjetas de Explorar", summary(look.explore)) { open = LookSection.CARDS.name }
        }
        LookSection.CALENDAR -> CalendarLookSection(look, ::save)
        LookSection.FICHA -> FichaLookSection(look, ::save)
        LookSection.MOTION -> MotionSection(look, ::save)
        LookSection.PROFILES -> ProfilesSection(settings, repo)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
}

private fun summary(style: CardStyle): String {
    val shown = listOfNotNull(
        "título".takeIf { style.title }, "estado".takeIf { style.personalStatus }, "publicación".takeIf { style.pubStatus },
        "valoración".takeIf { style.rating }, "pendientes".takeIf { style.pending }, "descargas".takeIf { style.downloads },
        "nuevos".takeIf { style.news }, "progreso".takeIf { style.progress }, "fuente".takeIf { style.source },
        "formato".takeIf { style.format }, "MAL".takeIf { style.mal },
    )
    return if (shown.isEmpty()) "Solo la portada" else shown.joinToString(", ").replaceFirstChar { it.uppercase() }
}

/** Vista previa con datos ficticios: se ve con el tema y las tarjetas elegidas, al momento. */
@Composable
private fun LookPreview(settings: Settings) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(LOOK_PREVIEW_TAG),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MangaCoverCard(
                title = "Obra de ejemplo",
                coverUrl = null,
                onClick = {},
                badge = "Manhwa",
                highlight = "NUEVO · 2",
                caption = "Cap. 12 de 40",
                style = settings.appearance.home,
                modifier = Modifier.width(96.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Vista previa", style = MaterialTheme.typography.titleSmall)
                Text("Datos de ejemplo: no es ninguna obra tuya.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.material3.LinearProgressIndicator(progress = { 0.3f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), color = com.mangamanhwa.app.ui.theme.categoryColor(com.mangamanhwa.app.ui.theme.ThemeColor.PROGRESS))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.Button(onClick = {}) { Text("Leer") }
                    FilterChip(selected = true, onClick = {}, label = { Text("Leyendo") })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemesSection(settings: Settings, repo: SettingsRepository) {
    val scope = rememberCoroutineScope()
    val colors = remember(settings.themeColors) { ThemeColors.parse(settings.themeColors) }
    var editing by remember { mutableStateOf<ThemeColor?>(null) }
    // Los colores de antes de la última corrección automática (para volver a ellos).
    var beforeFix by remember { mutableStateOf<ThemeColors?>(null) }
    fun save(newColors: ThemeColors) = scope.launch { repo.setThemeColors(newColors.encode()) }
    val look = settings.appearance

    Section("Temas")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        val current = colors.preset()
        THEME_PRESETS.forEach { preset ->
            val presetColors = ThemeColors().withPreset(preset)
            val selected = current == preset
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    // Se cambian fondo y colores de la interfaz; las etiquetas y los estados se conservan.
                    .clickable { save(colors.withPreset(preset)) }
                    .padding(4.dp)
                    .semantics { contentDescription = "Tema ${preset.name}" + if (selected) " (elegido)" else "" },
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(presetColors[ThemeColor.BACKGROUND])
                        .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(presetColors[ThemeColor.ACCENT]))
                        Box(Modifier.size(16.dp).clip(CircleShape).background(presetColors[ThemeColor.SECONDARY]))
                    }
                }
                Text(preset.name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    SwitchRow(
        "Seguir el modo claro u oscuro del teléfono",
        "En modo claro se usa el tema claro de abajo (con tus etiquetas y estados); en oscuro, tus colores.",
        look.followSystem,
    ) { scope.launch { repo.setAppearance(look.copy(followSystem = it)) } }
    if (look.followSystem) {
        val lights = THEME_PRESETS.filter { p -> p.colors[ThemeColor.BACKGROUND]?.let { androidx.compose.ui.graphics.Color(it.toInt()).luminance() > 0.5f } == true }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
            lights.forEach { p ->
                FilterChip(selected = look.lightTheme == p.name, onClick = { scope.launch { repo.setAppearance(look.copy(lightTheme = p.name)) } }, label = { Text("Modo claro: ${p.name}") })
            }
        }
    }

    // Contraste: aviso, corrección automática y volver a lo de antes.
    val issues = remember(colors) { colors.contrastIssues() }
    if (issues.isNotEmpty()) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("contrast-warning"),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Algunos colores se leerían mal", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                issues.forEach { issue ->
                    Text(
                        "· ${issue.key.label} sobre ${issue.against}: contraste ${"%.1f".format(issue.ratio)}:1 (hace falta ${"%.1f".format(issue.needed)}:1)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
                TextButton(onClick = { beforeFix = colors; save(colors.fixedContrast()) }) { Text("Corregir automáticamente") }
            }
        }
    }
    beforeFix?.let { previous ->
        TextButton(onClick = { save(previous); beforeFix = null }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Volver a los colores de antes de corregir") }
    }

    ThemeColor.entries.groupBy { it.group }.forEach { (group, keys) ->
        Section(group)
        keys.forEach { key ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { editing = key }.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(colors[key]).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(key.label)
                    Text(
                        when {
                            key in colors.custom -> "Personalizado"
                            key.derived -> "Automático (sale de los demás colores)"
                            else -> "Por defecto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("#%06X".format(colors[key].toArgb() and 0xFFFFFF), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    ActionRow("Colores de los estados aptos para daltonismo", "Leyendo, en pausa, planeado, completado y abandonado con colores que se distinguen mejor (los estados siempre se dicen también con texto).") {
        save(ThemeColors(colors.custom + COLORBLIND_STATUS.mapValues { it.value.toInt() }))
    }
    if (colors.custom.isNotEmpty()) {
        TextButton(onClick = { save(ThemeColors()) }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp)) { Text("Restablecer todos los colores") }
    }
    editing?.let { key ->
        ColorPickerDialog(
            title = key.label,
            initial = colors[key],
            onDismiss = { editing = null },
            onPick = { picked ->
                save(colors.with(key, picked))
                editing = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardsSection(look: Appearance, save: (Appearance) -> Unit) {
    var screen by rememberSaveable { mutableStateOf("library") }
    val style = when (screen) { "home" -> look.home; "explore" -> look.explore; else -> look.library }
    val base = when (screen) { "library" -> CardStyle.LIBRARY; else -> CardStyle.HOME }
    fun set(new: CardStyle) = save(
        when (screen) {
            "home" -> look.copy(home = new)
            "explore" -> look.copy(explore = new)
            else -> look.copy(library = new)
        },
    )
    Hint("Cada pantalla tiene sus propias tarjetas: cambiar las de una no cambia las otras.")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        listOf("library" to "Biblioteca", "home" to "Inicio", "explore" to "Explorar").forEach { (key, label) ->
            FilterChip(selected = screen == key, onClick = { screen = key }, label = { Text(label) })
        }
    }
    Section("Densidad")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        CardDensity.entries.forEach { d ->
            val result = style.withDensity(d, base)
            FilterChip(selected = style == result, onClick = { set(result) }, label = { Text(d.label) })
        }
    }
    Section("Qué se ve")
    val toggles: List<Triple<String, Boolean, (Boolean) -> CardStyle>> = listOf(
        Triple("Título", style.title) { v -> style.copy(title = v) },
        Triple("Tu estado de lectura", style.personalStatus) { v -> style.copy(personalStatus = v) },
        Triple("Estado de publicación", style.pubStatus) { v -> style.copy(pubStatus = v) },
        Triple("Valoración", style.rating) { v -> style.copy(rating = v) },
        Triple("Capítulos pendientes", style.pending) { v -> style.copy(pending = v) },
        Triple("Descargas", style.downloads) { v -> style.copy(downloads = v) },
        Triple("Capítulos nuevos", style.news) { v -> style.copy(news = v) },
        Triple("Progreso", style.progress) { v -> style.copy(progress = v) },
        Triple("Fuente", style.source) { v -> style.copy(source = v) },
        Triple("Formato (manga, manhwa…)", style.format) { v -> style.copy(format = v) },
        Triple("Lo leído en MyAnimeList", style.mal) { v -> style.copy(mal = v) },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 16.dp)) {
        toggles.forEach { (label, on, change) -> FilterChip(selected = on, onClick = { set(change(!on)) }, label = { Text(label) }) }
    }
    if (screen != "library") Hint("En Inicio y Explorar no hay estado, valoración, pendientes ni descargas: esas opciones solo afectan a la Biblioteca.")
    Section("Portadas")
    Labeled("Esquinas: ${style.corner} dp") {
        Slider(value = style.corner.toFloat(), onValueChange = { set(style.copy(corner = it.toInt())) }, valueRange = 0f..28f, steps = 6)
    }
    Labeled("Separación: ${style.spacing} dp") {
        Slider(value = style.spacing.toFloat(), onValueChange = { set(style.copy(spacing = it.toInt())) }, valueRange = 2f..24f, steps = 10)
    }
    ChipRow("Líneas del título", listOf(1 to "1", 2 to "2", 3 to "3"), style.titleLines) { set(style.copy(titleLines = it)) }
    ChipRow("Tamaño del título", listOf(-1 to "Pequeño", 0 to "Normal", 1 to "Grande"), style.titleSize) { set(style.copy(titleSize = it)) }
    SwitchRow("Portada entera", "Se ve la imagen completa (con bandas si hace falta) en vez de recortarla para llenar la tarjeta.", style.fitCover) { set(style.copy(fitCover = it)) }
    SwitchRow("Etiquetas sobre la portada", "Apagado: las etiquetas van debajo y la portada se ve limpia.", style.labelsOnCover) { set(style.copy(labelsOnCover = it)) }
    TextButton(onClick = { set(base) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Restablecer estas tarjetas") }
}

@Composable
private fun Labeled(label: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(label: String, options: List<Pair<T, String>>, current: T, onPick: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, text) ->
                FilterChip(
                    selected = value == current,
                    onClick = { onPick(value) },
                    label = { Text(text) },
                    modifier = Modifier.semantics { contentDescription = "$label: $text" },
                )
            }
        }
    }
}

@Composable
private fun HomeLookSection(settings: Settings, repo: SettingsRepository, save: (Appearance) -> Unit) {
    val scope = rememberCoroutineScope()
    val look = settings.appearance
    val home = look.homeLayout
    SwitchRow("Inicio mínimo", "Solo «Continuar leyendo» y «Mi lista», sin portadas grandes. Las demás secciones vuelven al apagarlo.", home.minimal) {
        save(look.copy(homeLayout = home.copy(minimal = it)))
    }
    Hint("El orden de las secciones se cambia también desde Inicio («Organizar Inicio»). Ocultar una sección aquí es lo mismo que hacerlo allí.")
    settings.homeOrder.forEach { section ->
        val hidden = section in settings.homeHidden
        val sectionLook = home.of(section)
        fun setLook(new: HomeSectionLook) = save(look.copy(homeLayout = home.copy(sections = home.sections + (section.name to new))))
        Section(section.label)
        SwitchRow("Mostrar", if (section == HomeSection.DISCOVER) "Descubrimiento inteligente sigue disponible aunque lo ocultes; vuelve al encenderlo." else "Se puede volver a mostrar cuando quieras.", !hidden) { show ->
            scope.launch { repo.setHomeLayout(settings.homeOrder, if (show) settings.homeHidden - section else settings.homeHidden + section) }
        }
        if (!hidden && section in COUNTED) {
            ChipRow("Obras como mucho", HomeSectionLook.COUNTS.map { it to if (it == 0) "Las de siempre" else "$it" }, sectionLook.count) { setLook(sectionLook.copy(count = it)) }
        }
        if (!hidden && section in COVERED) {
            ChipRow("Portadas", listOf(-1 to "Pequeñas", 0 to "Normales", 1 to "Grandes"), sectionLook.cover) { setLook(sectionLook.copy(cover = it)) }
            ChipRow("Disposición", listOf(false to "Fila deslizable", true to "Cuadrícula"), sectionLook.grid) { setLook(sectionLook.copy(grid = it)) }
        }
    }
    TextButton(
        onClick = {
            save(look.copy(homeLayout = HomeLayout()))
            scope.launch { repo.setHomeLayout(HomeSection.DEFAULT_ORDER, emptySet()) }
        },
        modifier = Modifier.padding(horizontal = 8.dp),
    ) { Text("Restablecer Inicio") }
}

/** Secciones de Inicio con un número de obras que se puede limitar, y las que tienen portadas en fila o cuadrícula. */
private val COUNTED = setOf(HomeSection.CONTINUE, HomeSection.DISCOVER, HomeSection.TOP10, HomeSection.LIBRARY_NEWS, HomeSection.UPDATES)
private val COVERED = setOf(HomeSection.DISCOVER, HomeSection.LIBRARY_NEWS, HomeSection.UPDATES)

@Composable
private fun CalendarLookSection(look: Appearance, save: (Appearance) -> Unit) {
    val cal = look.calendar
    Hint("Solo cambia cómo se ve el Calendario: ocultar algo aquí no cambia qué obras se siguen, las descargas automáticas ni los avisos.")
    SwitchRow("Vista compacta", "Portadas más pequeñas y juntas: caben más obras en cada día.", cal.compact) { save(look.copy(calendar = cal.copy(compact = it))) }
    SwitchRow("Datos secundarios", "La frecuencia bajo cada obra (semanal, quincenal…) y la explicación de las etiquetas al final.", cal.secondary) { save(look.copy(calendar = cal.copy(secondary = it))) }
    SwitchRow("Colores por categoría", "Cada etiqueta (publicado, pendiente, estimada…) con su color. Apagado: todas en el mismo color; la etiqueta se sigue diciendo con texto.", cal.categoryColors) {
        save(look.copy(calendar = cal.copy(categoryColors = it)))
    }
    TextButton(onClick = { save(look.copy(calendar = CalendarLook())) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Restablecer Calendario") }
}

@Composable
private fun FichaLookSection(look: Appearance, save: (Appearance) -> Unit) {
    val ficha = look.ficha
    Hint("Los capítulos y los botones de leer siempre se ven. Una sección plegada se abre con un toque; una oculta se puede ver desde la propia ficha («Ver secciones ocultas»). No se hace ninguna consulta de más.")
    val order = ficha.sections
    order.forEachIndexed { i, section ->
        fun move(to: Int) {
            val list = order.toMutableList().apply { add(to, removeAt(i)) }
            save(look.copy(ficha = ficha.copy(order = list.map { it.name })))
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).testTag("ficha-section:${section.name}")) {
            Column(Modifier.weight(1f)) {
                Text(section.label)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = section.name in ficha.collapsed,
                        onClick = { save(look.copy(ficha = ficha.copy(collapsed = ficha.collapsed.toggle(section.name)))) },
                        label = { Text("Plegada") },
                    )
                    FilterChip(
                        selected = section.name in ficha.hidden,
                        onClick = { save(look.copy(ficha = ficha.copy(hidden = ficha.hidden.toggle(section.name)))) },
                        label = { Text("Oculta") },
                    )
                }
            }
            IconButton(onClick = { move(i - 1) }, enabled = i > 0) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Subir ${section.label}") }
            IconButton(onClick = { move(i + 1) }, enabled = i < order.lastIndex) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Bajar ${section.label}") }
        }
    }
    TextButton(onClick = { save(look.copy(ficha = FichaLayout())) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Restablecer fichas") }
}

private fun Set<String>.toggle(name: String) = if (name in this) this - name else this + name

@Composable
private fun MotionSection(look: Appearance, save: (Appearance) -> Unit) {
    Section("Animaciones")
    Motion.entries.forEach { m -> RadioRow(m.label, m.detail, look.motion == m) { save(look.copy(motion = m)) } }
    Hint("No cambia nada de Android ni del lector (el zoom y los gestos siguen igual).")
    Section("Al abrir una ficha")
    FichaTransition.entries.forEach { t -> RadioRow(t.label, null, look.fichaTransition == t) { save(look.copy(fichaTransition = t)) } }
    Section("Tamaño del texto en Shiori")
    ChipRow(
        "Tamaño",
        Appearance.TEXT_SCALES.map { it to when (it) { 0.85f -> "Pequeño"; 1f -> "Normal"; 1.15f -> "Grande"; else -> "Muy grande" } },
        look.textScale,
    ) { save(look.copy(textScale = it)) }
    Hint("Se suma al tamaño de letra que elijas en Android (no lo sustituye) y funciona con TalkBack.")
    TextButton(
        onClick = { save(look.copy(motion = Motion.NORMAL, fichaTransition = FichaTransition.SLIDE, textScale = 1f)) },
        modifier = Modifier.padding(horizontal = 8.dp),
    ) { Text("Restablecer animaciones y texto") }
}

@Composable
private fun ProfilesSection(settings: Settings, repo: SettingsRepository) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val profiles = settings.appearanceProfiles
    var naming by remember { mutableStateOf<Pair<Int?, String>?>(null) } // índice (null = nuevo) y nombre
    var deleting by remember { mutableStateOf<Int?>(null) }
    var exporting by remember { mutableStateOf<AppearanceProfile?>(null) }
    var imported by remember { mutableStateOf<AppearanceProfile?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun current(name: String) = AppearanceProfile(
        name = name,
        colors = settings.themeColors,
        appearance = settings.appearance,
        homeOrder = settings.homeOrder.joinToString(",") { it.name },
        homeHidden = settings.homeHidden.joinToString(",") { it.name },
    ).sanitized()
    fun store(list: List<AppearanceProfile>) = scope.launch { repo.setAppearanceProfiles(list) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val profile = exporting
        exporting = null
        // M9.1 §2.4: leer y escribir el archivo, fuera del hilo de la pantalla.
        if (uri != null && profile != null) scope.launch {
            message = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)!!.use { it.write(AppearanceProfile.export(profile).toByteArray()) }
                    "Perfil «${profile.name}» exportado."
                }.getOrElse { "No se pudo guardar el archivo: ${it.message}" }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)!!.use { input -> String(input.readNBytesCompat(AppearanceProfile.MAX_FILE + 1)) } }
            }.fold(
                onSuccess = { text -> AppearanceProfile.import(text).fold({ imported = it }, { message = it.message }) },
                onFailure = { message = "No se pudo leer el archivo: ${it.message}" },
            )
        }
    }

    Hint("Un perfil guarda solo preferencias visuales: colores, tarjetas, Inicio, Calendario, fichas, animaciones y texto. Nunca cuentas, obras, historial, valoraciones ni datos de lectura.")
    ActionRow("Guardar la apariencia actual como perfil", "Para volver a ella cuando quieras") { naming = null to "Mi perfil ${profiles.size + 1}" }
    ActionRow("Importar un perfil", "Desde un archivo exportado de Shiori (verás qué trae antes de aplicarlo)") { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
    profiles.forEachIndexed { i, p ->
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("profile:$i")) {
            Text(p.name, style = MaterialTheme.typography.titleSmall)
            Text(profileSummary(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { scope.launch { repo.applyAppearanceProfile(p) }; message = "Perfil «${p.name}» aplicado." }) { Text("Aplicar") }
                TextButton(onClick = { naming = i to p.name }) { Text("Renombrar") }
                TextButton(onClick = { store(profiles.toMutableList().apply { set(i, current(p.name)) }); message = "«${p.name}» ahora guarda la apariencia actual." }) { Text("Actualizar con la actual") }
                TextButton(onClick = { store(profiles + p.copy(name = "${p.name} (copia)".take(40))) }) { Text("Duplicar") }
                TextButton(onClick = { exporting = p; exportLauncher.launch("shiori-apariencia-${p.name.filter { it.isLetterOrDigit() }.ifEmpty { "perfil" }}.json") }) { Text("Exportar") }
                TextButton(onClick = { deleting = i }) { Text("Borrar") }
            }
        }
    }
    naming?.let { (index, initial) ->
        var name by remember(index) { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(if (index == null) "Nuevo perfil" else "Renombrar perfil") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text("Nombre") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    store(if (index == null) profiles + current(name) else profiles.toMutableList().apply { set(index, get(index).copy(name = name)) })
                    naming = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text("Cancelar") } },
        )
    }
    deleting?.let { i ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("¿Borrar el perfil «${profiles.getOrNull(i)?.name}»?") },
            text = { Text("Solo se borra el perfil guardado: la apariencia que ves ahora no cambia.") },
            confirmButton = { TextButton(onClick = { store(profiles.filterIndexed { j, _ -> j != i }); deleting = null }) { Text("Borrar") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }
    imported?.let { p ->
        AlertDialog(
            onDismissRequest = { imported = null },
            title = { Text("Perfil «${p.name}»") },
            text = {
                Column {
                    Text("Trae: ${profileSummary(p)}")
                    Spacer(Modifier.size(8.dp))
                    // Vista previa del perfil con sus propios colores y tarjetas, antes de aplicarlo.
                    MangaTheme(ThemeColors.parse(p.colors), p.appearance) {
                        Box(Modifier.background(MaterialTheme.colorScheme.background).padding(8.dp)) {
                            MangaCoverCard(title = "Obra de ejemplo", coverUrl = null, onClick = {}, badge = "Manga", highlight = "NUEVO", style = p.appearance.home, modifier = Modifier.width(88.dp))
                        }
                    }
                    Text("Solo preferencias visuales.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    store(profiles + p)
                    scope.launch { repo.applyAppearanceProfile(p) }
                    imported = null
                    message = "Perfil «${p.name}» importado y aplicado."
                }) { Text("Guardar y aplicar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { store(profiles + p); imported = null; message = "Perfil «${p.name}» guardado." }) { Text("Solo guardar") }
                    TextButton(onClick = { imported = null }) { Text("Cancelar") }
                }
            },
        )
    }
    message?.let { text ->
        AlertDialog(onDismissRequest = { message = null }, text = { Text(text) }, confirmButton = { TextButton(onClick = { message = null }) { Text("Entendido") } })
    }
}

private fun profileSummary(p: AppearanceProfile): String {
    val colors = ThemeColors.parse(p.colors)
    val theme = colors.preset()?.name ?: if (colors.custom.isEmpty()) "Shiori clásico" else "colores propios"
    val a = p.appearance
    return listOfNotNull(
        "tema $theme",
        "sigue el modo del teléfono".takeIf { a.followSystem },
        "texto ${a.textScale}x".takeIf { a.textScale != 1f },
        "animaciones ${a.motion.label.lowercase()}".takeIf { a.motion != Motion.NORMAL },
        "tarjetas propias".takeIf { a.home != CardStyle.HOME || a.library != CardStyle.LIBRARY || a.explore != CardStyle.HOME },
        "Inicio mínimo".takeIf { a.homeLayout.minimal },
        "fichas reorganizadas".takeIf { a.ficha != FichaLayout() },
    ).joinToString(", ")
}

/** Lee como mucho [max] bytes (para no cargar un archivo enorme por error). */
private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

@Composable
private fun ResetAll(settings: Settings, repo: SettingsRepository) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    ActionRow("Restablecer toda la apariencia", "Vuelve al aspecto de serie de Shiori. Tus perfiles guardados se conservan.") { confirm = true }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Restablecer toda la apariencia?") },
            text = {
                Text(
                    "Vuelven a los de serie los colores, las tarjetas, Inicio (orden y secciones), el Calendario, las fichas, " +
                        "las animaciones y el tamaño del texto.\n\nNo se toca nada más: biblioteca, historial, progreso, " +
                        "capítulos leídos, fuentes y extensiones, descargas, colecciones, valoraciones y reseñas, marcadores y " +
                        "notas, estadísticas, objetivos, cuentas, sincronización ni avisos. Tus perfiles siguen guardados.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        repo.applyAppearanceProfile(
                            AppearanceProfile("", "", Appearance(), HomeSection.DEFAULT_ORDER.joinToString(",") { it.name }, ""),
                        )
                    }
                }) { Text("Restablecer") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}
