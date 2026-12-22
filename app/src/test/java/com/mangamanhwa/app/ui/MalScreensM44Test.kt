package com.mangamanhwa.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mangamanhwa.app.data.mal.LinkCheckState
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.data.mal.MalLinkEntity
import com.mangamanhwa.app.data.mal.MalMetaEntity
import com.mangamanhwa.app.data.mal.ReviewItem
import com.mangamanhwa.app.ui.detail.MalManageDialog
import com.mangamanhwa.app.ui.detail.MalProposal
import com.mangamanhwa.app.ui.library.MAL_REVIEW_BUTTON_TAG
import com.mangamanhwa.app.ui.library.MAL_PENDING_OPEN_TAG
import com.mangamanhwa.app.data.mal.PendingState
import com.mangamanhwa.app.data.mal.PendingWork
import com.mangamanhwa.app.ui.library.MalReviewButton
import com.mangamanhwa.app.ui.library.MalReviewSource
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * M4.4 §16: capturas de las pantallas nuevas de MyAnimeList (gestionar una vinculación, propuesta pendiente, panel con
 * más detalles y comprobación de las vinculadas), dibujadas por la app con obras **inventadas**. Con -Dscreenshots=/carpeta
 * guarda las imágenes; sin él solo comprueba que se dibujan con sus textos.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MalScreensM44Test {
    @get:Rule val compose = createComposeRule()
    private val outDir = System.getProperty("screenshots")?.let { File(it).apply { mkdirs() } }
    private val now = System.currentTimeMillis()

    private class Fake(check: LinkCheckState, counts: MalLinkCounts) : MalReviewSource {
        override val connected = MutableStateFlow(true)
        override val counts = MutableStateFlow(counts)
        override val state = MutableStateFlow(LinkReviewState())
        override val check = MutableStateFlow(check)
        override val pending = MutableStateFlow(emptyList<PendingWork>())
        override fun start() = true
        override fun cancel() {}
        override fun dismiss() {}
    }

    private val checked = LinkCheckState(
        total = 18, done = 18, finished = true, repaired = 1,
        suspects = listOf(
            ReviewItem("w:1", "El Faro de las Mareas", "MyAnimeList dice que es una novela"),
            ReviewItem("w:2", "Academia Kirin", "Los autores no coinciden con los de MyAnimeList · elegida por ti"),
        ),
    )
    private val counts = MalLinkCounts(
        total = 24, linked = 18, unlinked = 6, toConfirm = 1, pending = 2, syncErrors = 0, lastSync = now - 20 * 60_000L,
        inRemoteList = 16, needsReview = 2, checked = true,
    )

    @Test fun panelWithMoreDetails() {
        compose.setContent { MangaTheme { MalReviewButton(Fake(checked, counts)) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        // M5.1 §4.4: la captura es el panel compacto (desplegables cerrados); la sincronización sigue a mano, plegada.
        shot("mal-panel", compose.onAllNodes(isDialog()).onLast())
        compose.onNodeWithText("▸ Sincronización y diagnóstico").performScrollTo().performClick()
        compose.onNodeWithText("Pendientes de sincronizar: 2", substring = true).assertExists()
    }

    /** M5.1 §4.2: la lista de obras pendientes, cada una con su motivo (obras inventadas, sin portada). */
    @Test fun pendingWorks() {
        val fake = Fake(checked, counts)
        fake.pending.value = listOf(
            PendingWork("w:1", "Academia Kirin", null, PendingState.PROBABLE, "Hay 2 obras con el mismo título"),
            PendingWork("w:2", "Crónicas del Valle Gris", null, PendingState.NOT_FOUND, ""),
            PendingWork("w:3", "La Espada sin Nombre", null, PendingState.INSUFFICIENT, "Solo se conocen títulos en español"),
            PendingWork("w:4", "Jardín de Medianoche", null, PendingState.INCOMPLETE, ""),
            PendingWork("w:5", "Torre del Alba", null, PendingState.CONFLICT, ""),
            PendingWork("w:6", "Río de Ceniza", null, PendingState.UNREVIEWED, ""),
        )
        compose.setContent { MangaTheme { MalReviewButton(fake) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        compose.onNodeWithTag(MAL_PENDING_OPEN_TAG).performScrollTo().performClick()
        compose.onNodeWithText("Obras pendientes (6)").assertExists()
        shot("mal-pendientes", compose.onAllNodes(isDialog()).onLast())
    }

    @Test fun linkCheckResults() {
        compose.setContent { MangaTheme { MalReviewButton(Fake(checked, counts)) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        compose.onNodeWithText("Ver la comprobación (2 para revisar)").performScrollTo().performClick()
        compose.onNodeWithText("Academia Kirin", substring = true).assertExists()
        shot("mal-comprobacion", compose.onAllNodes(isDialog()).onLast())
    }

    @Test fun manageALink() {
        val link = MalLinkEntity("w:3", 900311, "Kazemachi no Tokeishi", checkedAt = now, syncedStatus = "reading")
        val meta = MalMetaEntity(
            900311, "Kazemachi no Tokeishi", "The Clockmaker of Wind Street|風町の時計師", "manga", "Fantasía|Misterio", "white",
            "Aoi Sora (Historia)|Aoi Sora (Dibujo)", 64, "currently_publishing", now,
        )
        compose.setContent {
            MangaTheme {
                MalManageDialog(link, meta, "Coincide el título original y los autores.", null, null, null, {}, {}, {}, {}, {})
            }
        }
        assertTrue(compose.onAllNodesWithText("Esta no es mi obra", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("mal-gestionar", compose.onAllNodes(isDialog()).onLast())
    }

    @Test fun pendingProposal() {
        val link = MalLinkEntity("w:4", 0, "Hoshikuzu no Kishi", checkedAt = now, proposedMalId = 900412)
        compose.setContent {
            MangaTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxWidth().testTag("propuesta")) { MalProposal(link, {}, {}, {}, {}) }
                }
            }
        }
        compose.onNodeWithText("Revisar después").assertExists()
        shot("mal-propuesta", compose.onNodeWithTag("propuesta"))
    }

    private fun shot(name: String, node: SemanticsNodeInteraction) {
        compose.waitForIdle()
        val dir = outDir ?: return
        val bitmap = node.captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
