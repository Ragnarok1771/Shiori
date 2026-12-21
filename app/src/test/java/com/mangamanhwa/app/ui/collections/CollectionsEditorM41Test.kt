package com.mangamanhwa.app.ui.collections

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.room.Room
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.collections.CollectionKind
import com.mangamanhwa.app.data.collections.CollectionStore
import com.mangamanhwa.app.data.collections.RuleCondition
import com.mangamanhwa.app.data.collections.RuleField
import com.mangamanhwa.app.data.collections.SmartRules
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.ui.library.LibraryItem
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * M4.1 §7 (pruebas 21–22 de §13): condiciones desplegables con «Añadir condición» arriba, en pantalla estrecha y
 * con letra grande; y «Añadir obras» con búsqueda y selección múltiple. Obras inventadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp")
class CollectionsEditorM41Test {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun item(id: String, title: String, format: String = "Manhwa", status: ReadingStatus = ReadingStatus.READING) = LibraryItem(
        entry = LibraryEntity(id, title, null, "ko", status.name, 1, 1, latestChapter = 10.0, sourceId = "src"),
        progress = null,
        format = format,
    )

    private val library = listOf(
        item("w:1", "Arena Roja"),
        item("w:2", "Bosque Azul", format = "Manga"),
        item("w:3", "Cielo Gris", status = ReadingStatus.PAUSED),
    )

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After fun tearDown() {
        scope.cancel()
        db.close()
    }

    // ---- 26 (en el editor): la condición de autor retirada no se puede invertir, solo leer o quitar ----

    @Test fun t26b_retiredAuthorConditionCannotBeInverted() {
        val store = CollectionStore(db)
        val id = runBlocking {
            store.create(
                "De una autora", CollectionKind.SMART,
                rules = SmartRules(true, listOf(RuleCondition(RuleField.PERSON.name, listOf("p1|Autora Inventada"), scope = "ANY"))),
            )
        }
        val collection = runBlocking { db.collectionDao().get(id)!! }
        val model = CollectionsModel(store, SettingsRepository(context), flowOf(library), scope)
        rule.setContent { MangaTheme { SmartRulesEditor(model, collection, emptySet(), onDismiss = {}, onSave = {}) } }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag(RULE_INCLUDE_TAG).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(RULE_HEADER_TAG).performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("rule-exclude").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(RETIRED_RULE_TAG).assertExists()
        rule.onNodeWithContentDescription("Quitar condición", substring = true).assertExists()
    }

    // ---- 21: condiciones desplegables ----

    @Test fun t21_conditionsCollapseKeepTheirChoiceAndTheAddButtonIsOnTop() {
        val store = CollectionStore(db)
        val id = runBlocking {
            store.create(
                "Para leer ya", CollectionKind.SMART,
                rules = SmartRules(true, listOf(RuleCondition(RuleField.FORMAT.name, listOf("Manhwa")), RuleCondition(RuleField.PENDING.name, min = 1.0))),
            )
        }
        val collection = runBlocking { db.collectionDao().get(id)!! }
        val model = CollectionsModel(store, SettingsRepository(context), flowOf(library), scope)
        var saved: SmartRules? = null
        rule.setContent {
            // Pantalla estrecha (320 dp) y letra al 200 %.
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MangaTheme { SmartRulesEditor(model, collection, emptySet(), onDismiss = {}, onSave = { saved = it }) }
            }
        }
        rule.waitForIdle()

        // Contraídas: resumen y incluir/excluir, sin los controles para cambiarlas.
        rule.onNodeWithText("Formato · Manhwa").assertExists()
        assertEquals(2, rule.onAllNodesWithTag(RULE_INCLUDE_TAG).fetchSemanticsNodes().size)
        assertTrue(rule.onAllNodesWithTag("rule-exclude").fetchSemanticsNodes().isEmpty())

        // Las dos opciones, mitad y mitad; «Añadir condición» debajo y encima de las condiciones.
        fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val all = bounds("rules-all")
        val any = bounds("rules-any")
        val add = bounds("rules-add")
        assertEquals(all.top, any.top, 1f)
        assertEquals(all.width, any.width, 2f)
        assertTrue(any.left >= all.right)
        assertTrue(add.top >= all.bottom)
        assertTrue(add.bottom <= rule.onAllNodesWithTag(RULE_HEADER_TAG).fetchSemanticsNodes().first().boundsInRoot.top)
        rule.onNodeWithTag(RULES_COUNT_TAG).assertExists()

        // Incluir → Excluir desde la tarjeta contraída.
        rule.onAllNodesWithTag(RULE_INCLUDE_TAG)[0].performClick()
        assertEquals(1, rule.onAllNodesWithText("Excluir").fetchSemanticsNodes().size)

        // Desplegar, cambiar y contraer: la elección se conserva.
        rule.onAllNodesWithTag(RULE_HEADER_TAG)[0].performClick()
        rule.onNodeWithTag("rule-exclude").assertExists()
        rule.onNodeWithText("Manga").performClick()
        rule.onAllNodesWithTag(RULE_HEADER_TAG)[0].performClick()
        rule.onNodeWithText("Formato · Manhwa o Manga").assertExists()
        assertTrue(rule.onAllNodesWithTag("rule-exclude").fetchSemanticsNodes().isEmpty())

        // Añadir: el menú no ofrece autor; la nueva sale arriba y desplegada.
        rule.onNodeWithTag("rules-add").performClick()
        assertTrue(rule.onAllNodesWithText(RuleField.PERSON.label).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText(RuleField.STATUS.label).performClick()
        rule.onNodeWithTag("rule-exclude").assertExists()
        assertTrue(rule.onAllNodesWithTag(RULE_HEADER_TAG).fetchSemanticsNodes().first().boundsInRoot.top >= add.bottom)

        rule.onNodeWithTag("rules-save").performClick()
        val rules = saved!!
        assertEquals(listOf(RuleField.STATUS.name, RuleField.FORMAT.name, RuleField.PENDING.name), rules.conditions.map { it.type })
        assertEquals(listOf("Manhwa", "Manga"), rules.conditions[1].values)
        assertTrue(rules.conditions[1].exclude)
        assertFalse(rules.conditions[2].exclude)
    }

    // ---- 22: selección múltiple desde una manual vacía ----

    @Test fun t22_addWorksPickerSearchesAndSelectsSeveral() {
        var added: List<String>? = null
        rule.setContent {
            MangaTheme { AddWorksDialog(library = library, already = setOf("w:3"), onDismiss = {}, onAdd = { added = it }) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ADD_WORKS_PICKER_TAG).assertExists()
        // La que ya está, marcada y sin poder tocarla.
        rule.onNodeWithTag("anadir-obra-w:3").assertIsNotEnabled()
        rule.onNodeWithTag("anadir-obras-confirmar").assertIsNotEnabled()

        rule.onNodeWithText("Buscar en tu Biblioteca").performTextInput("bosque")
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("anadir-obra-w:1").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("anadir-obra-w:2").performClick()
        rule.onNodeWithText("bosque").performTextClearance()
        rule.waitForIdle()
        rule.onNodeWithTag("anadir-obra-w:1").performClick()
        rule.onNodeWithText("Añadir (2)").performClick()
        assertEquals(setOf("w:1", "w:2"), added?.toSet())
    }
}
