package com.mangamanhwa.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5 §4.4 y §4.3: la presentación de Explorar y la de Descubrir son independientes (entre sí y de la Biblioteca),
 * empiezan en 3 columnas, se recuerdan y van en la copia de seguridad, igual que «No me interesa» y «Tus gustos».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PresentationM5Test {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun layoutsAreIndependentPersistentAndBackedUp() = runBlocking {
        val settings = SettingsRepository(context)
        settings.settings.first().let {
            assertEquals(LibraryLayout.GRID3, it.exploreLayout)
            assertEquals(LibraryLayout.GRID3, it.discoverLayout)
        }
        settings.setExploreLayout(LibraryLayout.LIST)
        settings.setDiscoverLayout(LibraryLayout.GRID2)
        settings.setDiscoverDismissed("md-1", "Obra\tcon tabulador")
        settings.setDiscoverDismissed("md-2", "Otra obra")
        settings.setDiscoverDismissed("md-2", null) // deshacer
        settings.setDiscoverStart(setOf("MANHWA"), setOf("tag-fantasia"))

        val again = SettingsRepository(context).settings.first()
        assertEquals(LibraryLayout.LIST, again.exploreLayout)
        assertEquals(LibraryLayout.GRID2, again.discoverLayout)
        assertEquals(mapOf("md-1" to "Obra con tabulador"), again.discoverDismissed)
        assertEquals(setOf("MANHWA"), again.discoverFormats)
        assertEquals(setOf("tag-fantasia"), again.discoverGenres)
        assertEquals("la Biblioteca no cambia", LibraryLayout.GRID3, again.libraryLayout)

        val exported = settings.exportAll()
        assertEquals("LIST", exported["explore_layout"]!!.jsonPrimitive.content)
        assertEquals("GRID2", exported["discover_layout"]!!.jsonPrimitive.content)
        assertTrue(exported.containsKey("discover_dismissed"))
        assertTrue(exported.containsKey("discover_genres"))
        // Restaurar en un móvil «limpio» (los mismos valores vuelven).
        settings.setExploreLayout(LibraryLayout.GRID4)
        settings.importAll(exported)
        assertEquals(LibraryLayout.LIST, settings.settings.first().exploreLayout)
    }
}
