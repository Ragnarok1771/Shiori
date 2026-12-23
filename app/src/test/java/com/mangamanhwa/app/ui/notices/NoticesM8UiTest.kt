package com.mangamanhwa.app.ui.notices

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.notices.Delivery
import com.mangamanhwa.app.data.notices.Evidence
import com.mangamanhwa.app.data.notices.NoticeCenter
import com.mangamanhwa.app.data.notices.NoticeEntity
import com.mangamanhwa.app.data.notices.NoticeKind
import com.mangamanhwa.app.data.update.PublicationEventEntity
import com.mangamanhwa.app.data.update.PublicationLog
import com.mangamanhwa.app.ui.theme.MangaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** M8 §2.6 en la pantalla de verdad: historial con filtros, marcar leído, borrar con confirmación. Datos inventados. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NoticesM8UiTest {
    @get:Rule val rule = createComposeRule()
    private val context = RuntimeEnvironment.getApplication()
    private val outDir = System.getProperty("screenshots")?.let { File(it).apply { mkdirs() } }
    private lateinit var db: AppDatabase
    private lateinit var center: NoticeCenter
    private val opened = mutableListOf<String>()
    private val now = System.currentTimeMillis()

    private fun work(id: String, title: String) = LibraryEntity(id, title, null, "ko", "READING", 0, 0)

    private fun notice(id: String, kind: NoticeKind, work: String, title: String, body: String, ago: Long, read: Boolean = false, delivery: Delivery = Delivery.POSTED, note: String? = null, chapters: String? = null, evidence: Evidence = Evidence.OBSERVED) =
        NoticeEntity(
            id, kind.name, work, title, body, chapters = chapters, origin = "MangaDex", evidence = evidence.name,
            createdAt = now - ago, readAt = if (read) now else null, delivery = delivery.name, note = note,
        )

    private fun event(work: String, n: Double, state: String) =
        PublicationEventEntity("$work|${n.toInt()}", work, "x", "${n.toInt()}", n, null, now, PublicationLog.VIA_PERIODIC, state, null)

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        center = NoticeCenter(db)
        center.add(
            listOf(
                notice("n1", NoticeKind.CHAPTERS, "w:luna", "La Espada de la Luna", "Hay 3 capítulos nuevos disponibles: 41, 42, 43", 600_000, chapters = "41,42,43"),
                notice("n2", NoticeKind.RETURN, "w:faro", "El Último Faro", "Vuelve a publicarse tras el hiatus", 7_200_000, evidence = Evidence.CONFIRMED),
                notice("n3", NoticeKind.CHAPTERS, "w:mar", "Cartas desde el Mar", "Capítulo 12 disponible", 30_000_000, delivery = Delivery.NOT_POSTED, note = "Horas de silencio", chapters = "12"),
                notice("n4", NoticeKind.ENDED, "w:roble", "El Bosque de Roble", "Finalizada", 90_000_000, read = true, evidence = Evidence.CONFIRMED),
            ),
        )
        // M8.1: el 42 ya se leyó (el aviso dice cuáles quedan); el 12 no salió en Android y sigue sin leer.
        db.publicationEventDao().upsertAll(
            listOf(41.0 to PublicationLog.DELIVERED, 42.0 to PublicationLog.SEEN, 43.0 to PublicationLog.DELIVERED).map { (n, state) -> event("w:luna", n, state) } +
                event("w:mar", 12.0, PublicationLog.SKIPPED),
        )
    }

    @After fun tearDown() {
        // La pantalla sigue observando la base de datos hasta que termina la regla: se espera a que se calme antes de cerrarla.
        rule.waitForIdle()
        Thread.sleep(200)
        db.close()
    }

    private fun shot(name: String) {
        val dir = outDir ?: return
        val bitmap = rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun historyFiltersMarksAndDeletes() {
        val library = flowOf(listOf(work("w:luna", "La Espada de la Luna"), work("w:faro", "El Último Faro"), work("w:mar", "Cartas desde el Mar")))
        rule.setContent { MangaTheme { NoticesScreen(center, library, onBack = {}, onOpen = { n, _ -> opened += n.id }) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("La Espada de la Luna").fetchSemanticsNodes().isNotEmpty() }
        shot("avisos")

        // Filtro por tipo: solo los regresos.
        rule.onNodeWithText(NoticeKind.RETURN.short).performClick()
        // La lista filtrada llega de Room en otro hilo: waitForIdle no la espera, así que se espera a que quede solo el regreso.
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("La Espada de la Luna").fetchSemanticsNodes().isEmpty() &&
                rule.onAllNodesWithText("El Último Faro").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, rule.onAllNodesWithText("La Espada de la Luna").fetchSemanticsNodes().size)
        rule.onNodeWithText("El Último Faro").performClick()
        assertEquals(listOf("n2"), opened)
        rule.onNodeWithText("Todos").performClick()

        // Marcar todos como leídos.
        rule.onNodeWithContentDescription("Marcar todos como leídos").performClick()
        rule.waitUntil(5_000) { runBlocking { center.observePage(null, false, 1_000).first() }.all { it.readAt != null } }

        // Borrar con el filtro «Fin»: pide confirmación y solo quita ese.
        rule.onNodeWithText(NoticeKind.ENDED.short).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("El Último Faro").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Borrar").performClick()
        rule.onNodeWithText("¿Borrar 1 aviso?").assertExists()
        rule.onAllNodesWithText("Borrar")[1].performClick()
        rule.waitUntil(5_000) { runBlocking { center.observePage(null, false, 1_000).first() }.map { it.id }.sorted() == listOf("n1", "n2", "n3") }
    }

    /** M8.1 §1.1/§1.7: el aviso dice qué capítulos quedan; tocarlo abre la ficha y «Leer», el capítulo. */
    @Test fun pendingChaptersAndRead() {
        val library = flowOf(listOf(work("w:luna", "La Espada de la Luna"), work("w:mar", "Cartas desde el Mar")))
        val reads = mutableListOf<Pair<String, Boolean>>()
        rule.setContent { MangaTheme { NoticesScreen(center, library, onBack = {}, onOpen = { n, read -> reads += n.id to read }) } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Pendientes: 41, 43").fetchSemanticsNodes().isNotEmpty() }
        shot("avisos-pendientes")
        rule.onNodeWithTag("notice_read:n1").performClick()
        rule.onNodeWithText("La Espada de la Luna").performClick()
        assertEquals(listOf("n1" to true, "n1" to false), reads)
        // Un aviso que no es de capítulos no tiene «Leer».
        assertEquals(0, rule.onAllNodesWithTag("notice_read:n2").fetchSemanticsNodes().size)
        rule.onNodeWithTag("notice_read:n3").assertExists()
    }
}
