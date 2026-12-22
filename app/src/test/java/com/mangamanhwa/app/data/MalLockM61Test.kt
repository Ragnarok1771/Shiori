package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalIdentifier
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M6.1 §7: tras vincular una obra, sus datos públicos y su portada se piden fuera del cerrojo del identificador (son
 * peticiones de red que no deciden nada): mientras tanto, la búsqueda manual y las demás obras no esperan. Datos inventados.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalLockM61Test : MalTestBase() {
    private fun gateLocked(): Boolean =
        (MalIdentifier::class.java.getDeclaredField("gate").apply { isAccessible = true }.get(sync.identifier) as Mutex).isLocked

    @Test fun publicDataAfterLinkingAreFetchedOutsideTheLock() = runBlocking {
        val w = add("md-m61lock", "Faro de Medianoche")
        searchByQuery["Faro de Medianoche"] = page(node(9692, "Faro de Medianoche"))
        byId[9692] = node(9692, "Faro de Medianoche")
        val locked = mutableListOf<Boolean>()
        // Como en la app (MangaApp): los datos públicos se piden con el cliente de MyAnimeList.
        repository.malMeta.fetcher = { id -> mal.metadata(id) }
        onDetails = { if (it == 9692) locked += gateLocked() }
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w).status)
        assertEquals(9692, malOf(w))
        assertTrue("se pidieron sus datos públicos tras vincular", locked.isNotEmpty())
        assertFalse("los datos públicos tras vincular se pidieron con el cerrojo cogido: $locked", locked.last())
        assertTrue("sus datos públicos quedan guardados", db.malMetaDao().get(9692) != null)
    }
}
