package com.mangamanhwa.app.ui.library

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import com.mangamanhwa.app.data.mal.PendingState
import com.mangamanhwa.app.data.mal.PendingWork
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mangamanhwa.app.data.mal.LinkCheckState
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5.1 §4: el panel de MyAnimeList tiene tres operaciones independientes: «Vincular automáticamente» y «Buscar
 * coincidencias» (las pendientes) y «Comprobar vinculaciones» (las vinculadas), cada una con su número calculado al
 * momento, «Más detalles» cerrado, su botón debajo y su propio avance. Fuente simulada, sin cuenta real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalPanelM5Test {
    @get:Rule val compose = createComposeRule()

    private class Fake(auto: Boolean = true) : MalReviewSource {
        override val connected = MutableStateFlow(true)
        override val counts = MutableStateFlow(MalLinkCounts(total = 157, linked = 147, unlinked = 10))
        override val state = MutableStateFlow(LinkReviewState())
        override val check = MutableStateFlow(LinkCheckState())
        override val pending = MutableStateFlow(emptyList<PendingWork>())
        override val autoSync = auto
        var started = 0
        var checks = 0
        override fun start(): Boolean { started++; state.value = LinkReviewState(running = true, total = 10); return true }
        override fun cancel() {}
        override fun dismiss() { state.value = LinkReviewState() }
        override fun startCheck(): Boolean { checks++; check.value = LinkCheckState(running = true, total = 147); return true }
    }

    private fun open(fake: Fake, onSearch: (String) -> Unit = {}) {
        compose.setContent { MangaTheme { MalReviewButton(fake, onSearchManga = onSearch) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
    }

    /** Pruebas 8, 9 y 13: tres operaciones, recuentos al momento y cada botón lanza solo la suya. */
    @Test fun eachButtonRunsItsOwnOperationWithLiveCounts() {
        val fake = Fake()
        open(fake)
        compose.onNodeWithText("157 obras · 147 vinculadas · 10 pendientes").assertExists()
        compose.onNodeWithText("Vincular automáticamente (10)").assertExists()
        compose.onNodeWithText("Buscar coincidencias (10)").assertExists()
        compose.onNodeWithText("Comprobar vinculaciones (147)").performScrollTo().assertExists()
        // Los detalles empiezan cerrados (tres «Más detalles» y el plegable de sincronización).
        compose.onAllNodesWithText("▸ Más detalles").assertCountEquals(3)
        compose.onAllNodesWithText("Busca y vincula las obras pendientes", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("▸ Más detalles")[0].performClick()
        compose.onNodeWithText("Busca y vincula las obras pendientes que pueda identificar con seguridad.", substring = true).assertExists()
        compose.onAllNodesWithText("▸ Más detalles")[0].performScrollTo().performClick() // ahora el 1º cerrado es el de «Buscar coincidencias»
        compose.onNodeWithText("Revisa y vincula manualmente las obras pendientes.", substring = true).assertExists()
        compose.onAllNodesWithText("▸ Más detalles")[0].performScrollTo().performClick()
        compose.onNodeWithText("Detecta posibles errores en las obras que ya están vinculadas.", substring = true).assertExists()
        // M6 §4: distingue la vinculación vigente (nunca se toca) de la limpieza interna de restos antiguos.
        compose.onNodeWithText("Nunca cambia ni quita la vinculación vigente", substring = true).assertExists()
        compose.onNodeWithText("Por dentro sí limpia restos de vinculaciones anteriores", substring = true).assertExists()

        // Los números salen de los recuentos actuales.
        fake.counts.value = MalLinkCounts(total = 158, linked = 150, unlinked = 8)
        compose.onNodeWithText("158 obras · 150 vinculadas · 8 pendientes").performScrollTo().assertExists()
        compose.onNodeWithText("Vincular automáticamente (8)").assertExists()
        compose.onNodeWithText("Buscar coincidencias (8)").assertExists()
        compose.onNodeWithText("Comprobar vinculaciones (150)").assertExists()

        compose.onNodeWithTag(MAL_CHECK_START_TAG).performScrollTo().performClick()
        assertEquals("la comprobación no lanza la búsqueda", 0, fake.started)
        assertEquals(1, fake.checks)
        fake.check.value = LinkCheckState(running = true, total = 150, done = 40, current = "Obra de prueba")
        compose.onNodeWithText("Vinculaciones existentes: 40 de 150 comprobadas · Obra de prueba").assertExists()

        // Con la comprobación en marcha, la vinculación automática sigue disponible (y viceversa): son independientes.
        compose.onNodeWithTag(MAL_REVIEW_START_TAG).performScrollTo().performClick()
        assertEquals(1, fake.started)
        assertEquals("la búsqueda no lanza otra comprobación", 1, fake.checks)
        fake.state.value = LinkReviewState(running = true, total = 8, done = 3, current = "Otra obra")
        compose.onNodeWithText("Buscando coincidencias en las obras sin vincular: 3 de 8 · Otra obra").performScrollTo().assertExists()
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().assertIsEnabled()

        fake.check.value = LinkCheckState(total = 150, done = 150, finished = true, suspects = listOf(
            com.mangamanhwa.app.data.mal.ReviewItem("w:1", "Obra dudosa", "El formato no coincide"),
        ))
        compose.onNodeWithText("Vinculaciones existentes: 150 de 150 comprobadas · 1 para revisar. Ninguna vinculación se ha cambiado.").performScrollTo().assertExists()
        compose.onNodeWithText("Ver la comprobación (1 para revisar)").assertExists()
    }

    @Test fun withNothingToDoTheButtonsAreOff() {
        val fake = Fake()
        fake.counts.value = MalLinkCounts(total = 5, linked = 5, unlinked = 0)
        open(fake)
        compose.onNodeWithText("Vincular automáticamente (0)").assertExists()
        compose.onNodeWithTag(MAL_REVIEW_START_TAG).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(MAL_REVIEW_START_TAG).performClick()
        assertEquals(0, fake.started)
    }

    /** Prueba 11: «Revisar pendientes» lista todas las obras sin vincular con su motivo y abre la búsqueda manual de la elegida. */
    @Test fun pendingListShowsEveryReasonAndOpensTheManualSearch() {
        val fake = Fake()
        fake.counts.value = MalLinkCounts(total = 12, linked = 6, unlinked = 6)
        fake.pending.value = listOf(
            PendingWork("w:1", "Academia Kirin", null, PendingState.PROBABLE, "Hay 2 obras con el mismo título"),
            PendingWork("w:2", "Crónicas del Valle Gris", null, PendingState.NOT_FOUND, ""),
            PendingWork("w:3", "La Espada sin Nombre", null, PendingState.INSUFFICIENT, "Solo se conocen títulos en español"),
            PendingWork("w:4", "Jardín de Medianoche", null, PendingState.INCOMPLETE, ""),
            PendingWork("w:5", "Torre del Alba", null, PendingState.CONFLICT, ""),
            PendingWork("w:6", "Río de Ceniza", null, PendingState.UNREVIEWED, ""),
        )
        var searched: String? = null
        open(fake) { searched = it }
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().performClick()
        compose.onNodeWithText("Obras pendientes (6)").assertExists()
        listOf(
            "Coincidencia probable · Hay 2 obras con el mismo título", "Sin coincidencias", "Información insuficiente · Solo se conocen títulos en español",
            "Búsqueda incompleta", "Conflicto de vinculación", "Pendiente de revisión",
        ).forEach { why ->
            compose.onNodeWithTag(MAL_PENDING_LIST_TAG).performScrollToNode(hasText(why))
            compose.onNodeWithText(why).assertExists()
        }
        // Al vincularse una, desaparece de la lista (los datos son los de la Biblioteca, al momento).
        fake.pending.value = fake.pending.value.drop(1)
        compose.onNodeWithText("Obras pendientes (5)").assertExists()
        compose.onNodeWithTag(MAL_PENDING_LIST_TAG).performScrollToNode(hasText("Torre del Alba"))
        compose.onNodeWithText("Torre del Alba").performClick()
        assertEquals("w:5", searched)
        compose.onAllNodesWithTag(MAL_REVIEW_CARD_TAG).assertCountEquals(0)
    }

    /** Los seis motivos salen del estado guardado por el motor (sin estados nuevos que lo dupliquen). */
    @Test fun everyEngineStatusMapsToOneReason() {
        val map = com.mangamanhwa.app.data.mal.IdStatus.entries.associateWith { PendingState.of(it) }
        assertEquals(PendingState.PROBABLE, map[com.mangamanhwa.app.data.mal.IdStatus.TO_CONFIRM])
        assertEquals(PendingState.PROBABLE, map[com.mangamanhwa.app.data.mal.IdStatus.MULTIPLE])
        assertEquals(PendingState.NOT_FOUND, map[com.mangamanhwa.app.data.mal.IdStatus.NOT_FOUND])
        assertEquals(PendingState.INSUFFICIENT, map[com.mangamanhwa.app.data.mal.IdStatus.INSUFFICIENT])
        assertEquals(PendingState.CONFLICT, map[com.mangamanhwa.app.data.mal.IdStatus.CONFLICT])
        listOf("INCOMPLETE", "CONNECTION", "RATE_LIMITED", "ERROR").forEach {
            assertEquals(it, PendingState.INCOMPLETE, map[com.mangamanhwa.app.data.mal.IdStatus.valueOf(it)])
        }
        assertEquals(PendingState.UNREVIEWED, map[com.mangamanhwa.app.data.mal.IdStatus.LINKED])
    }

    /** Prueba 11: elegir una obra en la búsqueda manual no vincula nada hasta confirmar, con la obra a la vista y su página de MyAnimeList. */
    @Test fun manualPickNeedsAnExplicitConfirmation() {
        var linked = 0
        var cancelled = 0
        val entry = com.mangamanhwa.app.data.mal.MalEntry(9301, "Paper Forest", listOf("Bosque de Papel"), null, 40)
        compose.setContent { MangaTheme { com.mangamanhwa.app.ui.detail.MalRelinkDialog(null, entry, onConfirm = { linked++ }, onDismiss = { cancelled++ }) } }
        compose.onNodeWithText("¿Vincular con esta obra?").assertExists()
        compose.onNodeWithText("Paper Forest").assertExists()
        compose.onNodeWithText("Bosque de Papel · 40 caps. · nº 9301").assertExists()
        compose.onNodeWithText("Abrir en MyAnimeList").assertExists()
        assertEquals("mirarla no vincula", 0, linked)
        compose.onNodeWithText("Cancelar").performClick()
        assertEquals(1, cancelled)
        compose.onNodeWithText("Vincular").performClick()
        assertEquals(1, linked)
    }

    /** Prueba 11: en la ficha, elegir un resultado sin vinculación previa o distinto de la vigente pide confirmación. */
    @Test fun manualPickConfirmsUnlessItIsTheCurrentLink() {
        assertTrue("primera vinculación", com.mangamanhwa.app.ui.detail.pickNeedsConfirmation(null, 7))
        assertTrue("cambiar la vinculación", com.mangamanhwa.app.ui.detail.pickNeedsConfirmation(5, 7))
        assertFalse("la misma que ya está", com.mangamanhwa.app.ui.detail.pickNeedsConfirmation(7, 7))
    }

    @Test fun theSyncNoteFollowsAutomaticSync() {
        assertTrue(reviewSyncNote(true).contains("se sincronizarán con tu lista de MyAnimeList según tus preferencias"))
        assertTrue(reviewSyncNote(true).contains("«Añadir obras nuevas»"))
        assertTrue(reviewSyncNote(false).contains("se quedan en Shiori hasta que sincronices a mano"))
        listOf(true, false).forEach { assertTrue("ya no dice que nunca se toca la lista", !reviewSyncNote(it).contains("ni tu lista")) }
        val off = Fake(auto = false)
        open(off)
        compose.onAllNodesWithText("▸ Más detalles")[0].performClick()
        compose.onNodeWithTag(MAL_REVIEW_SYNC_NOTE_TAG).assertExists()
        compose.onNodeWithText(reviewSyncNote(false), substring = true).assertExists()
    }
}
