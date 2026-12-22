package com.mangamanhwa.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M5 §4.4: la presentación de Explorar es suya (no cambia la de la Biblioteca), empieza en 3 columnas, se recuerda y va
 * en la copia. M5.1 §1.2: una copia de la v1.0.214, con los ajustes de Descubrir (ya retirado), se restaura entera sin
 * ellos, y los que quedaran en el móvil se borran.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PresentationM5Test {
    private val context: Context = ApplicationProvider.getApplicationContext()

    // El archivo de ajustes sigue entre pruebas de la misma clase: cada una empieza sin nada guardado.
    @org.junit.Before fun clean() = runBlocking { context.dataStore.edit { it.clear() }; Unit }

    @Test fun exploreLayoutIsIndependentPersistentAndBackedUp() = runBlocking {
        val settings = SettingsRepository(context)
        assertEquals(LibraryLayout.GRID3, settings.settings.first().exploreLayout)
        settings.setExploreLayout(LibraryLayout.LIST)

        val again = SettingsRepository(context).settings.first()
        assertEquals(LibraryLayout.LIST, again.exploreLayout)
        assertEquals("la Biblioteca no cambia", LibraryLayout.GRID3, again.libraryLayout)

        val exported = settings.exportAll()
        assertEquals("LIST", exported["explore_layout"]!!.jsonPrimitive.content)
        settings.setExploreLayout(LibraryLayout.GRID4)
        settings.importAll(exported)
        assertEquals(LibraryLayout.LIST, settings.settings.first().exploreLayout)
    }

    @Test fun backupFromV1_0_214RestoresWithoutDiscoverData() = runBlocking {
        val settings = SettingsRepository(context)
        // Los ajustes tal como los guardaba la v1.0.214.
        val old = buildJsonObject {
            put("explore_layout", JsonPrimitive("GRID2"))
            put("library_layout", JsonPrimitive("LIST"))
            put("discover_layout", JsonPrimitive("GRID4"))
            put("discover_dismissed", JsonPrimitive("md-1\tObra inventada"))
            put("discover_formats", JsonPrimitive("MANHWA"))
            put("discover_genres", JsonPrimitive("tag-fantasia"))
        }
        settings.importAll(old)
        val now = settings.settings.first()
        assertEquals("Explorar se conserva", LibraryLayout.GRID2, now.exploreLayout)
        assertEquals(LibraryLayout.LIST, now.libraryLayout)
        val exported = settings.exportAll()
        SettingsRepository.RETIRED.forEach { assertFalse("$it no vuelve a la copia", exported.containsKey(it)) }
        assertTrue(exported.containsKey("explore_layout"))
    }

    @Test fun leftoverDiscoverKeysAreForgotten() = runBlocking {
        val settings = SettingsRepository(context)
        // Lo que dejó la v1.0.214 en este móvil.
        context.dataStore.edit { it[stringPreferencesKey("discover_dismissed")] = "md-1\tObra inventada"; it[stringPreferencesKey("explore_layout")] = "GRID4" }
        settings.forgetRetired()
        val keys = context.dataStore.data.first().asMap().keys.map { it.name }
        assertFalse("discover_dismissed" in keys)
        assertEquals("el resto sigue", LibraryLayout.GRID4, settings.settings.first().exploreLayout)
        settings.forgetRetired() // sin nada que borrar, no falla
    }
}
