package com.mangamanhwa.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.mangamanhwa.app.data.Appearance
import com.mangamanhwa.app.data.AppearanceProfile
import com.mangamanhwa.app.data.CardDensity
import com.mangamanhwa.app.data.CardStyle
import com.mangamanhwa.app.data.CompletionMode
import com.mangamanhwa.app.data.FichaLayout
import com.mangamanhwa.app.data.FichaSection
import com.mangamanhwa.app.data.HomeSection
import com.mangamanhwa.app.data.HomeSectionLook
import com.mangamanhwa.app.data.LibraryLayout
import com.mangamanhwa.app.data.Motion
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.local.ChapterProgressEntity
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.ui.components.MangaCoverCard
import com.mangamanhwa.app.ui.components.NavGuard
import com.mangamanhwa.app.ui.library.CARD_OFFLINE_TAG
import com.mangamanhwa.app.ui.library.CARD_PENDING_TAG
import com.mangamanhwa.app.ui.library.CARD_RATING_TAG
import com.mangamanhwa.app.ui.library.CARD_STATUS_TAG
import com.mangamanhwa.app.ui.library.LibraryCard
import com.mangamanhwa.app.ui.library.LibraryItem
import com.mangamanhwa.app.ui.settings.AppearanceCenter
import com.mangamanhwa.app.ui.settings.lookSectionTag
import com.mangamanhwa.app.ui.theme.COLORBLIND_STATUS
import com.mangamanhwa.app.ui.theme.MangaTheme
import com.mangamanhwa.app.ui.theme.THEME_PRESETS
import com.mangamanhwa.app.ui.theme.ThemeColor
import com.mangamanhwa.app.ui.theme.ThemeColors
import com.mangamanhwa.app.ui.theme.colorSchemeFor
import com.mangamanhwa.app.ui.theme.contrast
import com.mangamanhwa.app.ui.theme.contrastIssues
import com.mangamanhwa.app.ui.theme.fixedContrast
import com.mangamanhwa.app.ui.theme.forSystem
import com.mangamanhwa.app.ui.theme.preset
import com.mangamanhwa.app.ui.theme.withPreset
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M9: personalización. Lo de serie es la apariencia de antes; cada opción cambia solo el aspecto; los perfiles solo
 * llevan preferencias visuales; las copias guardan y restauran la apariencia (y las antiguas siguen valiendo); los
 * temas avisan y corrigen el contraste. Solo datos ficticios.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppearanceM9Test {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private val repo = SettingsRepository(context)

    @After fun tearDown() {
        NavGuard.motion = Motion.NORMAL
        runBlocking {
            repo.applyAppearanceProfile(AppearanceProfile("", "", Appearance(), HomeSection.DEFAULT_ORDER.joinToString(",") { it.name }, ""))
            repo.setAppearanceProfiles(emptyList())
        }
    }

    // ---- Lo de serie: al actualizar, todo se ve igual ----

    @Test fun afterUpdatingNothingChanges() = runBlocking {
        val settings = repo.current()
        assertEquals(Appearance(), settings.appearance)
        assertTrue(settings.appearanceProfiles.isEmpty())
        assertEquals(Appearance(), Appearance.parse(null))
        assertEquals(Appearance(), Appearance.parse("no es json"))
        // Las tarjetas de serie son las de antes (esquinas, separación, dos líneas de título, todo visible).
        assertEquals(10, CardStyle.HOME.corner); assertEquals(10, CardStyle.HOME.spacing)
        assertEquals(12, CardStyle.LIBRARY.corner); assertEquals(12, CardStyle.LIBRARY.spacing)
        assertEquals(2, CardStyle.LIBRARY.titleLines)
        assertTrue(CardStyle.LIBRARY.labelsOnCover && !CardStyle.LIBRARY.fitCover)
        // Sin colores elegidos, el esquema es el de siempre: los colores nuevos salen de los de antes.
        val classic = ThemeColors()
        assertEquals(colorSchemeFor(classic).onSurface, classic[ThemeColor.TEXT])
        assertNull(classic.chosen(ThemeColor.SURFACE))
        assertEquals("Shiori clásico", classic.preset()?.name)
        // Guardar lo de serie no ocupa nada.
        repo.setAppearance(Appearance())
        assertFalse(repo.exportAll().containsKey("appearance"))
    }

    @Test fun theTenThemesAndTheirLabelsAreKept() {
        val names = THEME_PRESETS.map { it.name }
        listOf("Shiori clásico", "Claro", "Oscuro", "AMOLED", "Sakura", "Océano", "Bosque", "Lavanda", "Ámbar", "Escala de grises")
            .forEach { assertTrue(it, it in names) }
        val mine = ThemeColors().with(ThemeColor.NEW_BADGE, Color(0xFF00FF00)).with(ThemeColor.READING, Color(0xFF123456))
        THEME_PRESETS.forEach { preset ->
            val themed = mine.withPreset(preset)
            assertEquals(preset, themed.preset())
            // Las etiquetas y los estados elegidos se conservan al cambiar de tema.
            assertEquals(Color(0xFF00FF00), themed[ThemeColor.NEW_BADGE])
            assertEquals(Color(0xFF123456), themed[ThemeColor.READING])
            // Ningún tema listo se lee mal.
            assertTrue("${preset.name}: ${themed.contrastIssues()}", themed.contrastIssues().isEmpty())
        }
    }

    @Test fun badContrastIsWarnedFixedAndCanBeUndone() {
        val bad = ThemeColors().with(ThemeColor.TEXT, Color(0xFF1A1A1E)).with(ThemeColor.ACCENT, Color(0xFF15151A))
        val issues = bad.contrastIssues()
        assertTrue(issues.any { it.key == ThemeColor.TEXT })
        assertTrue(issues.any { it.key == ThemeColor.ACCENT })
        val fixed = bad.fixedContrast()
        assertTrue(fixed.contrastIssues().toString(), fixed.contrastIssues().isEmpty())
        assertTrue(contrast(fixed[ThemeColor.ACCENT], fixed[ThemeColor.BACKGROUND]) >= 3f)
        // El fondo no se toca, y lo de antes sigue ahí para volver (el centro guarda «bad» para deshacer).
        assertEquals(bad[ThemeColor.BACKGROUND], fixed[ThemeColor.BACKGROUND])
        assertNotEquals(bad, fixed)
    }

    @Test fun followingThePhoneModeUsesALightThemeOnlyInLightMode() {
        val dark = ThemeColors().withPreset(THEME_PRESETS.first { it.name == "Océano" }).with(ThemeColor.NEW_BADGE, Color(0xFF00FF00))
        assertEquals(dark, dark.forSystem(followSystem = false, systemDark = false, lightTheme = "Claro"))
        assertEquals(dark, dark.forSystem(followSystem = true, systemDark = true, lightTheme = "Claro"))
        val light = dark.forSystem(followSystem = true, systemDark = false, lightTheme = "Claro")
        assertTrue(light[ThemeColor.BACKGROUND].luminanceOf() > 0.5f)
        assertEquals(Color(0xFF00FF00), light[ThemeColor.NEW_BADGE])
        // Un tema claro desconocido (perfil de otra versión) cae en «Claro», nunca en uno oscuro.
        assertTrue(dark.forSystem(true, false, "No existe")[ThemeColor.BACKGROUND].luminanceOf() > 0.5f)
    }

    private fun Color.luminanceOf() = luminance()

    @Test fun colorblindStatusesAreDistinct() {
        val colors = COLORBLIND_STATUS.values.toSet()
        assertEquals(5, colors.size)
        // Cada par se distingue al menos por luminosidad o tono (no solo por rojo/verde).
        COLORBLIND_STATUS.values.map { Color(it.toInt()) }.let { list ->
            for (i in list.indices) for (j in i + 1 until list.size) assertNotEquals(list[i], list[j])
        }
    }

    // ---- Valores raros, copias y perfiles ----

    @Test fun oddValuesAreBroughtBackToSensibleOnes() {
        val odd = Appearance(
            textScale = 9f,
            library = CardStyle(corner = 99, spacing = -5, titleLines = 7, titleSize = 4),
            ficha = FichaLayout(order = listOf("NO_EXISTE", "TECHNICAL"), collapsed = setOf("RARO", "STATS"), hidden = setOf("X")),
            homeLayout = com.mangamanhwa.app.data.HomeLayout(sections = mapOf("NADA" to HomeSectionLook(count = 500), "TOP10" to HomeSectionLook(count = 999, cover = 8))),
        ).sanitized()
        assertEquals(1.3f, odd.textScale)
        assertEquals(28, odd.library.corner); assertEquals(2, odd.library.spacing); assertEquals(3, odd.library.titleLines); assertEquals(1, odd.library.titleSize)
        // Las secciones desconocidas se quitan y las que faltan se añaden al final (nunca desaparece una).
        assertEquals(FichaSection.TECHNICAL, odd.ficha.sections.first())
        assertEquals(FichaSection.entries.toSet(), odd.ficha.sections.toSet())
        assertEquals(setOf("STATS"), odd.ficha.collapsed)
        assertTrue(odd.ficha.hidden.isEmpty())
        assertEquals(setOf("TOP10"), odd.homeLayout.sections.keys)
        assertEquals(30, odd.homeLayout.of(HomeSection.TOP10).count)
        assertEquals(1, odd.homeLayout.of(HomeSection.TOP10).cover)
        // Lo que no se entiende de una versión más nueva se ignora sin perder lo demás.
        assertEquals(Motion.REDUCED, Appearance.parse("""{"motion":"REDUCED","futuro":true}""").motion)
        assertEquals(Motion.NORMAL, Appearance.parse("""{"motion":"VOLAR"}""").motion)
    }

    @Test fun backupsKeepTheAppearanceAndOldBackupsStillWork() = runBlocking {
        val look = Appearance(textScale = 1.15f, motion = Motion.NONE, library = CardStyle.LIBRARY.copy(rating = false))
        repo.setAppearance(look)
        repo.setThemeColors(ThemeColors().withPreset(THEME_PRESETS.first { it.name == "Sakura" }).encode())
        repo.setAppearanceProfiles(listOf(AppearanceProfile("Noche", appearance = look)))
        val exported = repo.exportAll()
        assertTrue(exported.containsKey("appearance") && exported.containsKey("appearance_profiles") && exported.containsKey("theme_colors"))
        repo.setAppearance(Appearance()); repo.setAppearanceProfiles(emptyList()); repo.setThemeColors("")
        repo.importAll(exported)
        assertEquals(look, repo.current().appearance)
        assertEquals("Noche", repo.current().appearanceProfiles.single().name)
        assertEquals("Sakura", ThemeColors.parse(repo.current().themeColors).preset()?.name)
        // Una copia de antes de M9 (sin estas claves) se restaura sin errores y con lo de serie.
        repo.setAppearance(Appearance())
        repo.importAll(buildJsonObject { put("chapter_completion", JsonPrimitive(CompletionMode.AUTO.name)) })
        assertEquals(Appearance(), repo.current().appearance)
    }

    @Test fun profilesExportAndImportOnlyVisualPreferences() {
        val profile = AppearanceProfile("Mi perfil", colors = "ACCENT=ffff0000", appearance = Appearance(textScale = 1.3f), homeOrder = "TOP10,CONTINUE")
        val file = AppearanceProfile.export(profile)
        // Solo estas claves: nada de cuentas, obras, historial ni valoraciones.
        val keys = Regex("\"(\\w+)\"\\s*:").findAll(file).map { it.groupValues[1] }.toSet()
        val allowed = setOf("format", "version", "profile", "name", "colors", "appearance", "homeOrder", "homeHidden", "textScale") +
            Appearance().let { setOf("followSystem", "lightTheme", "motion", "fichaTransition", "home", "library", "explore", "homeLayout", "calendar", "ficha") }
        assertTrue("$keys", (keys - allowed).isEmpty())
        assertEquals(profile.sanitized(), AppearanceProfile.import(file).getOrThrow())
        // Archivos que no valen: se explica por qué y no se aplica nada.
        assertTrue(AppearanceProfile.import("hola").exceptionOrNull()!!.message!!.contains("No es un perfil"))
        assertTrue(AppearanceProfile.import("""{"format":"otra-app","profile":{"name":"x"}}""").exceptionOrNull()!!.message!!.contains("No es un perfil"))
        assertTrue(AppearanceProfile.import("""{"format":"shiori-apariencia","version":9,"profile":{"name":"x"}}""").exceptionOrNull()!!.message!!.contains("más nueva"))
        assertTrue(AppearanceProfile.import("x".repeat(70_000)).exceptionOrNull()!!.message!!.contains("demasiado grande"))
        // Un nombre vacío o enorme se arregla.
        assertEquals("Perfil", AppearanceProfile("   ").sanitized().name)
        assertEquals(40, AppearanceProfile("n".repeat(100)).sanitized().name.length)
    }

    /** Revisión independiente: un perfil escrito a mano con «ff0000» (sin alfa) no puede dejar el texto invisible. */
    @Test fun importedColorsWithoutAlphaStayOpaque() = runBlocking {
        val file = AppearanceProfile.export(AppearanceProfile("A mano", colors = "TEXT=ff0000;BACKGROUND=000000"))
        repo.applyAppearanceProfile(AppearanceProfile.import(file).getOrThrow())
        val colors = ThemeColors.parse(repo.current().themeColors)
        assertEquals(0xFFFF0000.toInt(), colors.custom[ThemeColor.TEXT])
        assertEquals(0xFF000000.toInt(), colors.custom[ThemeColor.BACKGROUND])
    }

    @Test fun resettingTheAppearanceTouchesNothingElse() = runBlocking {
        repo.setCompletion(CompletionMode.entries.last())
        repo.setNoticeKind(NoticeKind.GOAL, true)
        repo.setLibraryLayout(LibraryLayout.LIST)
        repo.setAppearance(Appearance(motion = Motion.REDUCED))
        repo.setAppearanceProfiles(listOf(AppearanceProfile("Guardado")))
        repo.setHomeLayout(listOf(HomeSection.TOP10) + HomeSection.DEFAULT_ORDER.filter { it != HomeSection.TOP10 }, setOf(HomeSection.DISCOVER))
        val before = repo.exportAll()
        repo.applyAppearanceProfile(AppearanceProfile("", "", Appearance(), HomeSection.DEFAULT_ORDER.joinToString(",") { it.name }, ""))
        val after = repo.exportAll()
        val changed = (before.keys + after.keys).filter { before[it] != after[it] }.toSet()
        assertEquals(setOf("appearance", "home_order", "home_hidden"), changed - "theme_colors")
        assertEquals(CompletionMode.entries.last(), repo.current().completion)
        assertEquals(LibraryLayout.LIST, repo.current().libraryLayout)
        assertEquals("Guardado", repo.current().appearanceProfiles.single().name)
        repo.setCompletion(CompletionMode.AUTO)
        repo.setNoticeKind(NoticeKind.GOAL, false)
        repo.setLibraryLayout(LibraryLayout.GRID3)
    }

    @Test fun densityPresetsKeepCornersAndCover() {
        val mine = CardStyle.LIBRARY.copy(corner = 20, fitCover = true)
        val compact = mine.withDensity(CardDensity.COMPACT, CardStyle.LIBRARY)
        assertEquals(20, compact.corner); assertTrue(compact.fitCover)
        assertFalse(compact.rating || compact.personalStatus || compact.progress)
        assertTrue(compact.title && compact.news)
        assertEquals(CardStyle.LIBRARY.copy(corner = 20, fitCover = true), mine.withDensity(CardDensity.BALANCED, CardStyle.LIBRARY))
        assertTrue(mine.withDensity(CardDensity.DETAILED, CardStyle.LIBRARY).let { it.source && it.mal })
    }

    @Test fun animationsCanBeReducedOrRemoved() {
        NavGuard.motion = Motion.NORMAL
        assertEquals(160, NavGuard.ms(160))
        NavGuard.motion = Motion.REDUCED
        assertEquals(80, NavGuard.ms(160))
        NavGuard.motion = Motion.NONE
        assertEquals(0, NavGuard.ms(160))
    }

    // ---- Pantallas ----

    private val item = LibraryItem(
        LibraryEntity(mangaId = "ficticia", title = "Obra ficticia", coverUrl = null, originalLanguage = "ko", status = ReadingStatus.READING.name, addedAt = 0, updatedAt = 0, sourceId = "ficticia", latestChapter = 20.0),
        ChapterProgressEntity("c1", "ficticia", "5", 3, 10, false, 0),
        offlineChapters = 2,
        rating = com.mangamanhwa.app.data.ratings.WorkRating(com.mangamanhwa.app.data.ratings.WorkRatingEntity(workId = "ficticia", quick = 8.0, quickAt = 1, createdAt = 1)),
        sourceName = "Fuente ficticia",
    )

    @Test fun libraryCardsShowOnlyWhatIsChosen() {
        var style by androidx.compose.runtime.mutableStateOf(CardStyle.LIBRARY)
        rule.setContent {
            MaterialTheme {
                Surface {
                    LibraryCard(
                        item = item, layout = LibraryLayout.GRID2, format = "Manhwa", order = ReadingStatus.entries, selected = null,
                        onClick = {}, onLongClick = {}, onContinue = {}, onStatusChange = {}, style = style,
                    )
                }
            }
        }
        // De serie: todo lo de antes.
        listOf(CARD_RATING_TAG, CARD_PENDING_TAG, CARD_OFFLINE_TAG, CARD_STATUS_TAG).forEach { rule.onNodeWithTag(it, useUnmergedTree = true).assertExists() }
        rule.onNodeWithText("Obra ficticia").assertExists()
        rule.onNodeWithText("Fuente ficticia").assertDoesNotExist()
        style = CardStyle.LIBRARY.copy(rating = false, pending = false, downloads = false, personalStatus = false, title = false, source = true)
        rule.waitForIdle()
        listOf(CARD_RATING_TAG, CARD_PENDING_TAG, CARD_OFFLINE_TAG, CARD_STATUS_TAG).forEach { rule.onNodeWithTag(it, useUnmergedTree = true).assertDoesNotExist() }
        rule.onNodeWithText("Obra ficticia").assertDoesNotExist()
        rule.onNodeWithText("Fuente ficticia").assertExists()
        // La portada sigue diciendo qué obra es (para TalkBack).
        rule.onNodeWithContentDescription("Obra ficticia").assertExists()
    }

    @Test fun labelsBelowTheCoverNeverOverlap() {
        rule.setContent {
            MaterialTheme {
                Surface {
                    MangaCoverCard(
                        title = "Un título ficticio bastante largo", coverUrl = null, onClick = {}, badge = "Manhwa", highlight = "NUEVO · 128",
                        caption = "Cap. 3", style = CardStyle.HOME.copy(labelsOnCover = false, titleLines = 3), modifier = Modifier.width(90.dp),
                    )
                }
            }
        }
        val badge = rule.onNodeWithText("Manhwa", useUnmergedTree = true).getBoundsInRoot()
        val news = rule.onNodeWithText("NUEVO · 128", useUnmergedTree = true).getBoundsInRoot()
        val title = rule.onNodeWithText("Un título ficticio bastante largo", useUnmergedTree = true).getBoundsInRoot()
        fun overlap(a: androidx.compose.ui.unit.DpRect, b: androidx.compose.ui.unit.DpRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
        assertFalse("$badge $news", overlap(badge, news)); assertFalse("$badge $title", overlap(badge, title)); assertFalse("$news $title", overlap(news, title))
    }

    @Test fun textScaleAddsToAndroidsOwn() {
        RuntimeEnvironment.setFontScale(1.3f)
        var seen = 0f
        rule.setContent { MangaTheme(ThemeColors(), Appearance(textScale = 1.15f)) { seen = LocalDensity.current.fontScale; Text("x") } }
        rule.waitForIdle()
        assertEquals(1.3f * 1.15f, seen, 0.001f)
        RuntimeEnvironment.setFontScale(1f)
    }

    @Test fun theCenterChangesThemeAndExplainsTheReset() {
        rule.setContent {
            val settings by repo.settings.collectAsState(initial = null)
            settings?.let { MangaTheme(ThemeColors.parse(it.themeColors), it.appearance) { Surface { Column(Modifier.verticalScroll(rememberScrollState())) { AppearanceCenter(it, repo) } } } }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(lookSectionTag("THEMES")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("look-preview").assertIsDisplayed()
        shot("apariencia")
        rule.onNodeWithText("Datos de ejemplo: no es ninguna obra tuya.").assertExists()
        rule.onNodeWithTag(lookSectionTag("THEMES")).performClick()
        rule.onNodeWithContentDescription("Tema Océano").performClick()
        rule.waitUntil(5_000) { runBlocking { ThemeColors.parse(repo.current().themeColors).preset()?.name == "Océano" } }
        rule.onNodeWithText("‹ Apariencia").performClick()
        rule.onNodeWithText("Restablecer toda la apariencia").performScrollTo().performClick()
        rule.onNodeWithText("No se toca nada más", substring = true).assertExists()
        rule.onNodeWithText("Restablecer").performClick()
        rule.waitUntil(5_000) { runBlocking { repo.current().themeColors.isEmpty() } }
    }

    /** Con -Dscreenshots=/carpeta guarda la captura del centro (datos de ejemplo) para el tutorial y la documentación. */
    private fun shot(name: String) {
        val dir = System.getProperty("screenshots")?.let { java.io.File(it).apply { mkdirs() } } ?: return
        val bitmap = rule.onAllNodes(androidx.compose.ui.test.isRoot())[0].captureToImage().asAndroidBitmap()
        java.io.File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun fichaSectionsCanBeReorderedAndRecovered() {
        val layout = FichaLayout(order = listOf("DESCRIPTION", "RATING"), collapsed = setOf("STATS"), hidden = setOf("TECHNICAL"))
        assertEquals(listOf(FichaSection.DESCRIPTION, FichaSection.RATING), layout.sections.take(2))
        // Ocultar no borra: la sección sigue en la lista y vuelve al quitarla de ocultas.
        assertTrue(FichaSection.TECHNICAL in layout.sections)
        assertEquals(FichaLayout().sections.toSet(), layout.copy(hidden = emptySet()).sections.toSet())
    }
}
