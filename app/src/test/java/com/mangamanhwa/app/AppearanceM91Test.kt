package com.mangamanhwa.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mangamanhwa.app.data.Appearance
import com.mangamanhwa.app.data.AppearanceProfile
import com.mangamanhwa.app.data.CalendarLook
import com.mangamanhwa.app.data.CardStyle
import com.mangamanhwa.app.data.FichaLayout
import com.mangamanhwa.app.data.FichaTransition
import com.mangamanhwa.app.data.HomeSection
import com.mangamanhwa.app.data.Motion
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.ui.settings.AppearanceCenter
import com.mangamanhwa.app.ui.settings.lookSectionTag
import com.mangamanhwa.app.ui.theme.MangaTheme
import com.mangamanhwa.app.ui.theme.ThemeColors
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * M9.1 §2.4–2.5 (auditoría de la v1.0.231): los archivos de perfil dicen su formato y su versión, se comprueban enteros antes
 * de aplicar nada y los de la v1.0.231 siguen valiendo; lo guardado se conserva y cada «Restablecer» toca solo lo suyo.
 * Solo datos ficticios.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AppearanceM91Test {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private val repo = SettingsRepository(context)

    @After fun tearDown() = runBlocking {
        repo.applyAppearanceProfile(AppearanceProfile("", "", Appearance(), HomeSection.DEFAULT_ORDER.joinToString(",") { it.name }, ""))
        repo.setAppearanceProfiles(emptyList())
    }

    private fun reason(text: String) = AppearanceProfile.import(text).exceptionOrNull()?.message.orEmpty()

    @Test fun theFileSaysItsFormatAndVersion() {
        val file = AppearanceProfile.export(AppearanceProfile("Noche", colors = "ACCENT=ff5c8aff"))
        assertTrue(file, "\"format\": \"shiori-apariencia\"" in file)
        assertTrue(file, "\"version\": ${AppearanceProfile.FILE_VERSION}" in file)
        assertEquals("Noche", AppearanceProfile.import(file).getOrThrow().name)
    }

    /** Lo que exportó la v1.0.231: sin formato ni versión escritos (eran los valores de serie y no se escribían). */
    @Test fun profilesExportedByVersion231StillImport() {
        val old = """{
            "profile": {
                "name": "Perfil de antes",
                "colors": "ACCENT=ffff0000;BACKGROUND=ff000000",
                "appearance": { "textScale": 1.3, "motion": "REDUCED", "calendar": { "compact": true } },
                "homeOrder": "TOP10,CONTINUE",
                "homeHidden": "DISCOVER"
            }
        }"""
        val p = AppearanceProfile.import(old).getOrThrow()
        assertEquals("Perfil de antes", p.name)
        assertEquals(1.3f, p.appearance.textScale)
        assertEquals(Motion.REDUCED, p.appearance.motion)
        assertTrue(p.appearance.calendar.compact)
    }

    @Test fun badFilesAreRejectedWithTheirReason() {
        val ok = """{"name":"x"}"""
        // Vacío.
        assertTrue(reason("").contains("vacío"))
        assertTrue(reason("  \n ").contains("vacío"))
        // Demasiado grande (aunque fuera un perfil).
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"${"n".repeat(70_000)}"}}""").contains("demasiado grande"))
        // El límite es de bytes (lo que se lee del archivo), no de letras: 40.000 «ñ» ocupan 80.000 bytes.
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"${"ñ".repeat(40_000)}"}}""").contains("demasiado grande"))
        // Dañado: texto, JSON cortado, una lista.
        assertTrue(reason("hola").contains("dañado"))
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"x""").contains("dañado"))
        assertTrue(reason("""[{"profile":$ok}]""").contains("dañado"))
        // De otra app: otro formato, o un JSON cualquiera sin perfil.
        assertTrue(reason("""{"format":"otra-app","version":1,"profile":$ok}""").contains("No es un perfil"))
        assertTrue(reason("""{"theme":"dark","fontSize":14}""").contains("No es un perfil"))
        assertTrue(reason("""{"version":1,"profile":$ok}""").contains("No es un perfil"))
        // Versiones no válidas: cero, negativas o que no son un número; y más nuevas.
        for (v in listOf("0", "-1", "\"uno\"", "1.5", "null")) {
            assertTrue(v, reason("""{"format":"shiori-apariencia","version":$v,"profile":$ok}""").contains("no es válida"))
        }
        assertTrue(reason("""{"format":"shiori-apariencia","version":2,"profile":$ok}""").contains("más nueva"))
        // Incompleto: sin perfil, sin nombre, nombre vacío.
        assertTrue(reason("""{"format":"shiori-apariencia","version":1}""").contains("incompleto"))
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{}}""").contains("incompleto"))
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"  "}}""").contains("incompleto"))
        // Partes dañadas: colores o secciones de Inicio que no existen.
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"x","colors":"ACCENT=zz"}}""").contains("colores"))
        assertTrue(reason("""{"format":"shiori-apariencia","version":1,"profile":{"name":"x","homeOrder":"TOP10,NADA"}}""").contains("Inicio"))
    }

    /** Importar solo lee: nada cambia hasta que se pulsa «Aplicar» en la vista previa (o nada, al cancelar). */
    @Test fun importingAppliesNothingByItself() = runBlocking {
        val before = repo.exportAll()
        val file = AppearanceProfile.export(AppearanceProfile("Otro", colors = "ACCENT=ff00ff00", appearance = Appearance(textScale = 1.3f)))
        AppearanceProfile.import(file).getOrThrow()
        assertEquals(before, repo.exportAll())
    }

    // ---- §2.5: lo guardado se conserva ----

    @Test fun profilesAndPersonalizationsSurviveARestart() = runBlocking {
        val look = Appearance(
            followSystem = true, lightTheme = "Sakura", textScale = 1.15f, motion = Motion.NONE, fichaTransition = FichaTransition.FADE,
            library = CardStyle.LIBRARY.copy(corner = 4, rating = false), calendar = CalendarLook(compact = true, secondary = false),
            ficha = FichaLayout(order = listOf("DESCRIPTION", "RATING"), collapsed = setOf("STATS"), hidden = setOf("TECHNICAL")),
        ).sanitized()
        repo.setAppearance(look)
        repo.setAppearanceProfiles(listOf(AppearanceProfile("Día", appearance = look), AppearanceProfile("Noche", colors = "ACCENT=ff5c8aff")))
        // Otra instancia (como al volver a abrir la app) lee lo mismo.
        val again = SettingsRepository(context).current()
        assertEquals(look, again.appearance)
        assertEquals(listOf("Día", "Noche"), again.appearanceProfiles.map { it.name })
        assertEquals(look, again.appearanceProfiles.first().appearance)
        // Y lo guardado se entiende igual al leerlo.
        assertEquals(look, Appearance.parse(look.encode()))
    }

    @Test fun aPartialResetOnlyTouchesItsSection() {
        runBlocking {
            repo.setAppearance(Appearance(motion = Motion.REDUCED, calendar = CalendarLook(compact = true), ficha = FichaLayout(hidden = setOf("TECHNICAL"))))
        }
        val before = runBlocking { repo.exportAll() }
        rule.setContent {
            val settings by repo.settings.collectAsState(initial = null)
            settings?.let { MangaTheme(ThemeColors.parse(it.themeColors), it.appearance) { Surface { Column(Modifier.verticalScroll(rememberScrollState())) { AppearanceCenter(it, repo) } } } }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag(lookSectionTag("CALENDAR")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag(lookSectionTag("CALENDAR")).performScrollTo().performClick()
        rule.onNodeWithText("Restablecer Calendario").performScrollTo().performClick()
        rule.waitUntil(5_000) { runBlocking { !repo.current().appearance.calendar.compact } }
        val look = runBlocking { repo.current().appearance }
        assertEquals(CalendarLook(), look.calendar)
        assertEquals(Motion.REDUCED, look.motion)
        assertEquals(setOf("TECHNICAL"), look.ficha.hidden)
        val after = runBlocking { repo.exportAll() }
        assertEquals(setOf("appearance"), (before.keys + after.keys).filter { before[it] != after[it] }.toSet())
    }
}
