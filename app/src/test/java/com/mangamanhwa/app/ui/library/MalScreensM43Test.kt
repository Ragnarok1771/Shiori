package com.mangamanhwa.app.ui.library

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.mangamanhwa.app.data.mal.LinkReviewState
import com.mangamanhwa.app.data.mal.MalLinkCounts
import com.mangamanhwa.app.data.mal.ReviewItem
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * M4.3 §21: captura del resumen de la revisión (grupos plegables) con obras **inventadas** (el buscador manual no
 * llega a reposo con los gráficos nativos de Robolectric: su campo de texto dentro de un diálogo no se detiene).
 * Con -Dscreenshots=/carpeta guarda las imágenes; sin él solo comprueba que se dibujan.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MalScreensM43Test {
    @get:Rule val compose = createComposeRule()
    private val outDir = System.getProperty("screenshots")?.let { File(it).apply { mkdirs() } }

    private class Fake(state: LinkReviewState) : MalReviewSource {
        override val connected = MutableStateFlow(true)
        override val counts = MutableStateFlow(MalLinkCounts(total = 24, linked = 18, unlinked = 6, toConfirm = 2))
        override val state = MutableStateFlow(state)
        override fun start() = true
        override fun cancel() {}
        override fun dismiss() {}
        override suspend fun globalDiagnosis() = ""
    }

    @Test fun reviewSummaryWithGroups() {
        val done = LinkReviewState(
            total = 6, done = 6, finished = true, libraryTotal = 24,
            linked = listOf(ReviewItem("w:1", "Cazadores del Alba", "Coincide el título original")),
            toConfirm = listOf(
                ReviewItem("w:2", "El Faro de las Mareas", "Hay 2 obras con el mismo título"),
                ReviewItem("w:3", "Academia Kirin", "Solo coinciden los autores: elige tú"),
            ),
            notFound = listOf(ReviewItem("w:4", "Crónicas del Valle Gris", "MyAnimeList no devolvió ninguna obra de cómic con estos títulos")),
            insufficient = listOf(ReviewItem("w:5", "La Espada sin Nombre", "Solo se conocen títulos en español")),
            incomplete = listOf(ReviewItem("w:6", "Jardín de Medianoche", "MyAnimeList pidió esperar: se volverá a intentar")),
        )
        compose.setContent { MangaTheme { MalReviewButton(Fake(done)) {} } }
        compose.onNodeWithTag(MAL_REVIEW_BUTTON_TAG).performClick()
        compose.onNodeWithText("Ver resultados de la búsqueda").performScrollTo().performClick()
        compose.onNodeWithText("▸ Por confirmar (elige tú) (2)", substring = true).performClick()
        shot("mal-revision", compose.onAllNodes(isDialog()).onLast())
    }

    private fun shot(name: String, node: SemanticsNodeInteraction) {
        compose.waitForIdle()
        val dir = outDir ?: return
        val bitmap = node.captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
