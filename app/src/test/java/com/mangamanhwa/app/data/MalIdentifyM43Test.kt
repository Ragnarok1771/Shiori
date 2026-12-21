package com.mangamanhwa.app.data

import com.mangamanhwa.app.data.extensions.ExtIds
import com.mangamanhwa.app.data.extensions.SourceInfo
import com.mangamanhwa.app.data.mal.IdStatus
import com.mangamanhwa.app.data.mal.MalIdentifier
import com.mangamanhwa.app.data.mal.MalIdentifyEntity
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.mal.TitleChip
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * M4.3 §14: 25 casos de principio a fin del motor de identificación 4 (ficha real de una fuente de extensión →
 * nombres alternativos → puentes → MyAnimeList → estado guardado → revisión). MyAnimeList, MangaDex, MangaUpdates
 * y las fuentes están simulados (sin red); la base de datos es real (en memoria). Todos los títulos y nombres son
 * inventados: ninguno es de la biblioteca de nadie y la app no tiene excepciones por título.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MalIdentifyM43Test : MalTestBase() {

    // ---- Fuentes de extensión simuladas ----

    private val srcId = 7701L
    private val otherSrcId = 7702L
    /** Fichas por dirección (lo que devuelve la web al leer la ficha). */
    private val fichas = HashMap<String, () -> SManga>()
    /** Resultados de búsqueda de la otra fuente instalada. */
    private val otherSearch = HashMap<String, List<SManga>>()
    private val otherFichaReads = mutableListOf<String>()

    private inner class FakeSource(override val id: Long, override val name: String) : CatalogueSource {
        override val lang = "es"
        override val supportsLatest = false
        override suspend fun getPopularManga(page: Int) = MangasPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int) = MangasPage(emptyList(), false)
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) =
            MangasPage(if (id == otherSrcId) otherSearch[query].orEmpty() else emptyList(), false)
        override suspend fun getPageList(chapter: SChapter): List<Page> = emptyList()
        override suspend fun getMangaUpdate(manga: SManga, chapters: List<SChapter>, fetchDetails: Boolean, fetchChapters: Boolean): SMangaUpdate {
            if (id == otherSrcId) otherFichaReads += manga.url
            return SMangaUpdate(fichas[manga.url]?.invoke() ?: manga, emptyList())
        }
    }

    private fun useSources(withOther: Boolean = false) {
        val main = FakeSource(srcId, "Fuente ficticia")
        val other = FakeSource(otherSrcId, "Otra fuente ficticia")
        repository.extensions.testSources = { id -> if (id == srcId) main else if (id == otherSrcId) other else null }
        repository.extensions.testSourceList = if (withOther) listOf(SourceInfo(otherSrcId, other.name)) else emptyList()
    }

    private fun sManga(url: String, title: String, description: String = "", author: String? = null) = SManga.create().apply {
        this.url = url
        this.title = title
        this.description = description
        this.author = author
        initialized = true
    }

    private fun ref(url: String, source: Long = srcId) = ExtIds.of(source, url)

    // Una sinopsis larga y, después, la lista de nombres en una sola línea (el formato que fallaba en M4.2).
    private val synopsis = "Aren creció en una aldea olvidada, lejos de la capital y de las órdenes de caballería. " +
        "Cuando un grupo de caballeros llega buscando reclutas, su vida cambia para siempre y descubre que su linaje guarda un secreto. " +
        "Junto a su amigo Theo deberá superar pruebas, rivales y traiciones mientras la guerra amenaza con volver al continente."
    private val enName = "The Youngest of the Starlight Knights"
    private val esName = "El Menor De Los Caballeros De La Luz Estelar"
    private val longList = "$synopsis\n\nAlt name(s): 별빛 기사단의 막내 · $enName · Starlight Knights' Youngest · 星明かりの騎士団の末っ子 · $esName · 별빛 막내 / Starlight Youngest · El Benjamín Estelar"

    private suspend fun extWork(url: String, title: String, description: String, author: String? = null): String {
        useSources()
        fichas[url] = { sManga(url, title, description, author) }
        return add(ref(url), title)
    }

    // ---- 1–4. La ficha real de la fuente ----

    @Test fun c01_realFichaWithLongAltNameListLinksByItsEnglishName() = runBlocking {
        val w = extWork("/obra/1", esName, longList)
        searchByQuery[enName] = page(node(880001, "Byeolbit Gisadan-ui Mangnae", en = enName))
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(880001, malOf(w))
        // Con el analizador de 1.0.194 la lista se tomaba por una frase: solo se conocía el título en español.
        assertTrue(out.diagnostic!!.titles.any { it.text == enName })
        assertEquals(enName, searches.first())
    }

    /** §17: la obra que ahora se vincula (por su lista larga de nombres) toma el estado de publicación de MyAnimeList. */
    @Test fun c26_aWorkLinkedNowTakesItsPublicationStatus() = runBlocking {
        repository.malMeta.fetcher = { id -> com.mangamanhwa.app.data.mal.MalMetaEntity(id, enName, "", "manhwa", "", null, "", 120, "finished", System.currentTimeMillis()) }
        val w = extWork("/obra/26", esName, longList)
        searchByQuery[enName] = page(node(880026, "Byeolbit Gisadan-ui Mangnae", en = enName))
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w).status)
        assertEquals(com.mangamanhwa.app.data.calendar.PubStatus.FINISHED, repository.observePubStatuses().first()[w])
        // La lectura personal no cambia.
        assertEquals(ReadingStatus.READING.name, db.libraryDao().get(w)!!.status)
    }

    /** §18: el vínculo nuevo descubre la portada de MyAnimeList como alternativa, sin cambiar la fuente de lectura. */
    @Test fun c27_aNewLinkOffersItsCoverWithoutChangingTheSource() = runBlocking {
        val pic = "https://cdn.example.test/880027.jpg"
        repository.malMeta.fetcher = { id ->
            com.mangamanhwa.app.data.mal.MalMetaEntity(id, enName, "", "manhwa", "", null, "", 0, "publishing", System.currentTimeMillis(), picture = pic, pictureChecked = true)
        }
        repository.coverVerifier = { url -> if (url == pic) com.mangamanhwa.app.data.covers.CoverCheck.VALID else com.mangamanhwa.app.data.covers.CoverCheck.INVALID }
        val w = extWork("/obra/27", esName, longList)
        val source = db.libraryDao().get(w)!!.sourceId
        searchByQuery[enName] = page(node(880027, "Byeolbit Gisadan-ui Mangnae", en = enName))
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w).status)
        assertTrue(repository.covers.candidates(w).candidates.any { it.url == pic })
        assertEquals(source, db.libraryDao().get(w)!!.sourceId)
    }

    @Test fun c02_aFichaThatCannotBeConvertedDoesNotCountAsRead() = runBlocking {
        useSources()
        val url = "/obra/2"
        // La web responde, pero la ficha no se puede leer (un campo que falla al pedirlo).
        fichas[url] = {
            object : SManga by sManga(url, esName) {
                override var description: String?
                    get() = error("campo roto")
                    set(_) {}
            }
        }
        val w = add(ref(url), esName)
        val first = sync.identifier.identify(w, force = true)
        assertEquals(first.message, IdStatus.INCOMPLETE, first.status)
        assertTrue(first.diagnostic!!.notes.any { it.startsWith("No se pudo leer la ficha completa") })
        assertNull(repository.cachedDetails(ref(url)))
        // La fuente se arregla: la siguiente búsqueda lee la ficha de verdad (antes quedaba «leída» sin nombres).
        fichas[url] = { sManga(url, esName, longList) }
        searchByQuery[enName] = page(node(880002, "Main 880002", en = enName))
        val second = sync.identifier.identify(w, force = true)
        assertEquals(second.message, IdStatus.LINKED, second.status)
    }

    @Test fun c03_aCachedFichaWithoutDescriptionIsReadAgain() = runBlocking {
        val url = "/obra/3"
        val w = extWork(url, esName, "")
        repository.manga(ref(url))
        assertEquals("", repository.cachedDetails(ref(url))!!.description)
        fichas[url] = { sManga(url, esName, longList) }
        searchByQuery[enName] = page(node(880003, "Main 880003", en = enName))
        val out = sync.identifier.identify(w, force = true)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertTrue(out.diagnostic!!.notes.toString(), out.diagnostic!!.notes.any { "estaba incompleta: se volvió a leer" in it })
    }

    // Revisión independiente: la renovación de una ficha incompleta se hace una vez por sesión, y si falla no
    // deja la ficha marcada como leída.
    @Test fun c29_anIncompleteFichaIsRenewedOnceAndAFailedRenewalIsNotRead() = runBlocking {
        val url = "/obra/29"
        val w = extWork(url, esName, "")
        repository.manga(ref(url))
        var asked = 0
        fichas[url] = { asked++; sManga(url, esName, "") }
        sync.identifier.identify(w, force = true)
        sync.identifier.identify(w, force = true)
        assertEquals(1, asked)

        val broken = "/obra/30"
        val w2 = extWork(broken, esName, "")
        repository.manga(ref(broken))
        fichas[broken] = {
            object : SManga by sManga(broken, esName) {
                override var description: String?
                    get() = error("campo roto")
                    set(_) {}
            }
        }
        sync.identifier.identify(w2, force = true)
        assertNull(repository.cachedDetails(ref(broken)))
    }

    @Test fun c04_theFichaNoteSaysWhatWasRead() = runBlocking {
        val w = extWork("/obra/4", esName, longList)
        val out = sync.identifier.identify(w, force = true)
        val note = out.diagnostic!!.notes.single { it.startsWith("Ficha de la fuente activa") }
        assertTrue(note, "Fuente ficticia" in note && "leída ahora" in note && "descripción: ${longList.length} caracteres" in note)
        assertTrue(note, Regex("nombres alternativos: [5-9]").containsMatchIn(note))
    }

    // ---- 5–6. Motor 4: lo anterior se repite, lo tuyo se conserva ----

    private suspend fun oldRecord(w: String, status: IdStatus, rejected: String = "") = db.malIdentifyDao().upsert(
        MalIdentifyEntity(w, status.name, 0, "", "", "Motor anterior", "k", System.currentTimeMillis(), rejected, 3, "", ""),
    )

    @Test fun c05_engine3NegativesAreSearchedAgainWithoutWaiting() = runBlocking {
        val w = extWork("/obra/5", esName, longList)
        oldRecord(w, IdStatus.INSUFFICIENT)
        searchByQuery[enName] = page(node(880005, "Main 880005", en = enName))
        val out = sync.identifier.identify(w)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(MalIdentifier.ENGINE, db.malIdentifyDao().get(w)!!.engine)
        assertEquals(4, MalIdentifier.ENGINE)
    }

    @Test fun c06_engineUpgradeKeepsRejectionsAndManualLinks() = runBlocking {
        val w = extWork("/obra/6", esName, longList)
        oldRecord(w, IdStatus.TO_CONFIRM, rejected = "880006")
        searchByQuery[enName] = page(node(880006, "Main 880006", en = enName))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(out.message, out.status != IdStatus.LINKED)
        assertEquals("Todas las que rechazaste no vuelven", null, malOf(w))
        assertTrue(out.message, "rechazaste" in out.message)
        // Una vinculada a mano no se vuelve a buscar.
        val manual = add("md-c06", "Otra obra cualquiera")
        repository.works.attach(manual, com.mangamanhwa.app.data.MalIds.of(12345), prefer = true)
        val again = sync.identifier.identify(manual, force = true)
        assertTrue(again.alreadyLinked)
        assertEquals(12345, malOf(manual))
    }

    // ---- 7–10. Consultas a MyAnimeList: páginas y texto enviado ----

    private fun fifty(prefix: String) = (1..50).map { node(890000 + it, "$prefix $it") }.toTypedArray()

    @Test fun c07_theWorkOnTheSecondPageIsFound() = runBlocking {
        val w = add("md-c07", "Hero")
        titles(w, "Hero Academy")
        searchByQuery["Hero Academy"] = pageWithMore(*fifty("Other Hero"))
        searchByQuery["Hero Academy@50"] = page(node(880007, "Hero Academy"))
        val out = sync.identifier.identify(w, force = true)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(listOf("Hero Academy@50"), pagesAsked.toList())
        assertTrue(out.diagnostic!!.queries.any { it.outcome.contains("2 páginas") })
    }

    @Test fun c08_noSecondPageWhenTheFirstOneHasIt() = runBlocking {
        val w = add("md-c08", "Hero")
        titles(w, "Hero Academy")
        searchByQuery["Hero Academy"] = pageWithMore(*fifty("Other Hero"), node(880008, "Hero Academy"))
        assertEquals(IdStatus.LINKED, sync.identifier.identify(w, force = true).status)
        assertTrue(pagesAsked.isEmpty())
    }

    /** Revisión independiente: otra obra del mismo autor en la primera página no corta la paginación. */
    @Test fun c28_anotherWorkByTheSameAuthorDoesNotStopThePages() = runBlocking {
        val w = extWork("/obra/28", "Hero Academy", synopsis, author = "Hwang Minseo")
        searchByQuery["Hero Academy"] = pageWithMore(*fifty("Other Hero").drop(1).toTypedArray(), node(880281, "Sword Diary", authors = listOf("Minseo" to "Hwang")))
        searchByQuery["Hero Academy@50"] = page(node(880282, "Hero Academy", authors = listOf("Minseo" to "Hwang")))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(pagesAsked.toList().toString(), "Hero Academy@50" in pagesAsked)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(880282, malOf(w))
    }

    @Test fun c09_pagesAreLimitedPerQuery() = runBlocking {
        val w = add("md-c09", "Hero")
        titles(w, "Hero Academy")
        for (o in listOf("", "@50", "@100", "@150", "@200")) searchByQuery["Hero Academy$o"] = pageWithMore(*fifty("Other$o"))
        sync.identifier.identify(w)
        // Automático: 2 páginas por consulta (a petición tuya, 4).
        assertEquals(listOf("Hero Academy@50"), pagesAsked.toList())
        pagesAsked.clear()
        sync.identifier.identify(w, force = true)
        assertEquals(listOf("Hero Academy@50", "Hero Academy@100", "Hero Academy@150"), pagesAsked.toList())
    }

    @Test fun c10_aLongTitleIsLoggedAsItWasSent() = runBlocking {
        val long = "The Extremely Long Light Novel Style Title Of A Knight Who Returned After A Thousand Years"
        val w = add("md-c10", "Caballero")
        titles(w, long)
        val out = sync.identifier.identify(w, force = true)
        val q = out.diagnostic!!.queries.first { it.service == "MyAnimeList" && it.text == long }
        assertTrue(q.outcome, "consultado como «" in q.outcome)
        assertTrue(searches.all { it.length <= 64 })
    }

    // ---- 11–13. Números de otros catálogos y descartes ----

    @Test fun c11_aMissingExternalNumberDoesNotBlockTheTitles() = runBlocking {
        val w = add("md-c11", esName)
        mdByTitle[esName] = "{\"result\":\"ok\",\"data\":[${mdManga("md-x11", enName, listOf("es-la" to esName), malId = 999999)}],\"total\":1}"
        searchByQuery[enName] = page(node(880011, "Main 880011", en = enName))
        val out = sync.identifier.identify(w, force = true)
        assertEquals(out.message, IdStatus.LINKED, out.status)
        assertEquals(880011, malOf(w))
        assertTrue(out.diagnostic!!.queries.any { it.service == "MyAnimeList (número)" && it.text == "999999" })
    }

    @Test fun c12_discardsAreBrokenDownByReason() = runBlocking {
        val w = add("md-c12", "Hero")
        titles(w, "Hero Academy")
        searchByQuery["Hero Academy"] = page(node(880121, "Villain Academy"), node(880122, "Hero School"), node(880123, "Hero Academy", type = "light_novel"))
        val out = sync.identifier.identify(w, force = true)
        assertEquals(IdStatus.NOT_FOUND, out.status)
        assertTrue(out.message, "2 sin ningún título igual, 1 novela u otro formato" in out.message)
    }

    @Test fun c13_whenYouRejectedThemAllTheMessageSaysSo() = runBlocking {
        val w = add("md-c13", "Hero")
        titles(w, "Hero Academy")
        oldRecord(w, IdStatus.TO_CONFIRM, rejected = "880131|880132")
        searchByQuery["Hero Academy"] = page(node(880131, "Hero Academy"), node(880132, "Hero Academy"))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(out.message, out.message.startsWith("Todas las obras que devolvió MyAnimeList (2) las rechazaste tú"))
    }

    // ---- 14–17. Solo títulos en español: autores, otras fuentes e idioma ----

    @Test fun c14_sameFullAuthorNameOnlyProposesForConfirmation() = runBlocking {
        val w = extWork("/obra/14", esName, synopsis, author = "Hwang Minseo")
        searchByQuery[esName] = page(node(880014, "Byeolbit Mangnae", authors = listOf("Minseo" to "Hwang")))
        val out = sync.identifier.identify(w, force = true)
        assertEquals(out.message, IdStatus.TO_CONFIRM, out.status)
        assertNull(malOf(w))
        assertTrue(out.message, "mismos autores" in out.message)
    }

    @Test fun c15_aSharedSurnameIsNotEnough() = runBlocking {
        val w = extWork("/obra/15", esName, synopsis, author = "Kim Jisoo")
        searchByQuery[esName] = page(node(880015, "Byeolbit Mangnae", authors = listOf("Hyunwoo" to "Kim")))
        val out = sync.identifier.identify(w, force = true)
        assertTrue(out.message, out.status == IdStatus.INSUFFICIENT || out.status == IdStatus.NOT_FOUND)
        assertTrue(out.verdict!!.candidates.isEmpty())
    }

    @Test fun c16_anotherInstalledSourceGivesSearchHintsOnlyWhenYouAsk() = runBlocking {
        val w = extWork("/obra/16", esName, synopsis)
        useSources(withOther = true)
        otherSearch[esName] = listOf(sManga("/otra/16", esName))
        fichas["/otra/16"] = { sManga("/otra/16", esName, longList) }
        searchByQuery[enName] = page(node(880016, "Main 880016", en = enName))
        // Automático: no se consultan otras fuentes.
        val auto = sync.identifier.identify(w)
        assertTrue(otherFichaReads.isEmpty())
        assertNull(malOf(w))
        assertEquals(auto.message, IdStatus.INSUFFICIENT, auto.status)
        // A petición: la otra fuente da el nombre en inglés, pero es solo una pista: se confirma a mano.
        val asked = sync.identifier.identify(w, force = true)
        assertEquals(asked.message, IdStatus.TO_CONFIRM, asked.status)
        assertTrue(asked.message, "otra fuente instalada" in asked.message)
        assertNull(malOf(w))
        assertEquals(listOf("/otra/16"), otherFichaReads.toList())
        // Las pistas no se guardan como títulos de la obra.
        assertTrue(db.workTitleDao().of(w).none { it.title == enName })
    }

    // Revisión independiente: la búsqueda manual tampoco busca la obra en su propia fuente como «otra fuente».
    @Test fun c30_manualSearchDoesNotAskTheWorksOwnSourceForHints() = runBlocking {
        useSources(withOther = true)
        val url = "/otra/30"
        fichas[url] = { sManga(url, esName, synopsis) }
        val w = add(ref(url, otherSrcId), esName)
        otherSearch[esName] = listOf(sManga("/otra/30-copia", esName))
        fichas["/otra/30-copia"] = { sManga("/otra/30-copia", esName, longList) }
        sync.identifier.candidates(w, esName)
        assertFalse(otherFichaReads.toList().toString(), "/otra/30-copia" in otherFichaReads)
    }

    @Test fun c17_languageIsShownAndAnUnknownOneIsNeverTakenForSpanish() = runBlocking {
        val w = add("md-c17", "La niña del señor")
        titles(w, "Quillmarrow")
        val out = sync.identifier.identify(w, force = true)
        val text = out.diagnostic!!.toText("x", out.status)
        assertTrue(text, "La niña del señor — Biblioteca [español (seguro)]" in text)
        assertTrue(text, "[idioma desconocido]" in text)
        // Un título de idioma desconocido se busca y la obra queda «sin coincidencias», no «información insuficiente».
        assertEquals(IdStatus.NOT_FOUND, out.status)
        assertTrue(searches.contains("Quillmarrow"))
    }

    // ---- 18–20. Búsqueda manual y diagnóstico ----

    @Test fun c18_whatYouTypeGoesToMyAnimeListFirst() = runBlocking {
        val w = add("md-c18", esName)
        var mangaDexBefore = -1
        onSearch = { if (mangaDexBefore < 0) mangaDexBefore = mdQueries.size }
        searchByQuery["Starlight Youngest"] = page(node(880018, "Starlight Youngest"))
        val (best, _) = sync.identifier.candidates(w, "Starlight Youngest")
        assertEquals("Starlight Youngest", searches.first())
        assertEquals(0, mangaDexBefore)
        assertEquals(880018, best.first().entry.id)
        // Buscar a mano no vincula.
        assertNull(malOf(w))
    }

    @Test fun c19_manualSearchLeavesItsOwnDiagnosis() = runBlocking {
        val w = add("md-c19", esName)
        sync.identifier.candidates(w, "Starlight Youngest")
        val text = sync.diagnosis(w)
        assertTrue(text, "— Última búsqueda manual —" in text && "Tipo de búsqueda: manual: «Starlight Youngest»" in text)
        assertFalse(text, text.contains("access") || text.contains("lector") || text.contains("Bearer"))
    }

    @Test fun c20_theDiagnosisSaysEngineAndKindOfSearch() = runBlocking {
        val w = add("md-c20", "Hero")
        val auto = sync.identifier.identify(w).diagnostic!!.toText("Hero", IdStatus.NOT_FOUND)
        assertTrue(auto, "Motor de identificación: versión 4" in auto && "Tipo de búsqueda: automática" in auto)
        val asked = sync.identifier.identify(w, force = true).diagnostic!!.toText("Hero", IdStatus.NOT_FOUND)
        assertTrue(asked, "Tipo de búsqueda: a petición" in asked)
    }

    // ---- 21–24. Revisión de toda la Biblioteca por etapas ----

    private suspend fun awaitReviewLong() = withTimeout(300_000) {
        while (!sync.linkReview.value.finished) delay(20)
        sync.linkReview.value
    }

    @Test fun c21_theReviewWaitsWhenMyAnimeListAsksAndGoesOn() = runBlocking {
        MalSync.REVIEW_WAIT_MS = 20
        val w = add("md-c21", "Hero")
        titles(w, "Hero Academy")
        searchByQuery["Hero Academy"] = page(node(880021, "Hero Academy"))
        // Al empezar, MyAnimeList pide esperar; al rato vuelve a responder.
        searchCode = 429
        sync.startReview()
        delay(50)
        searchCode = 200
        val r = awaitReviewLong()
        assertNull(r.stopped, r.stopped)
        assertEquals(1, r.linked.size)
        assertEquals(880021, malOf(w))
    }

    @Test fun c22_aSecondRoundFinishesWhatTheFirstLeftIncomplete() = runBlocking {
        val w = add("md-c22", "Obra con muchos nombres distintos")
        val names = (1..15).map { "Alt Name %02d".format(it) } + "Zeta Right"
        titles(w, *names.toTypedArray())
        searchByQuery["Zeta Right"] = page(node(880022, "Zeta Right"))
        sync.startReview()
        val r = awaitReviewLong()
        assertEquals(1, r.done)
        assertEquals(listOf(w), r.linked.map { it.workId })
        assertTrue(r.incomplete.isEmpty())
        assertEquals(880022, malOf(w))
    }

    @Test fun c23_aStoppedReviewResumesWhereItWas() = runBlocking {
        val ids = (1..3).map { add("md-c23-$it", "Obra $it") }
        onSearch = { repository.isOnline = { false } }
        sync.startReview()
        val stopped = awaitReviewLong()
        assertTrue(stopped.stopped, stopped.canResume)
        val before = stopped.done
        assertTrue(before < 3)
        onSearch = null
        repository.isOnline = { true }
        assertTrue(sync.startReview(resume = true))
        val r = awaitReviewLong()
        assertEquals(3, r.done)
        assertEquals(3, r.total)
        // Ninguna obra se cuenta dos veces.
        val all = r.linked + r.toConfirm + r.notFound + r.incomplete + r.insufficient + r.conflicts + r.errors
        assertEquals(ids.toSet(), all.map { it.workId }.toSet())
        assertEquals(3, all.size)
    }

    // Revisión independiente: detenida en la segunda etapa no hay nada que reanudar, y el mensaje no lo promete.
    @Test fun c31_aStopAfterTheFirstRoundDoesNotPromiseToResume() = runBlocking {
        val w = add("md-c31", "Obra con muchos nombres distintos")
        titles(w, *(1..15).map { "Alt Name %02d".format(it) }.toTypedArray())
        MalSync.REVIEW_WAIT_MS = 5
        // En la segunda etapa MyAnimeList pide esperar una y otra vez.
        onSearch = { if (sync.linkReview.value.round >= 2) searchCode = 429 }
        sync.startReview()
        val r = awaitReviewLong()
        assertEquals(1, r.done)
        assertTrue(r.toString(), r.stopped != null && r.round >= 2)
        assertFalse(r.canResume)
        assertFalse(r.stopped, Regex("rean[uú]d").containsMatchIn(r.stopped!!.lowercase()))
    }

    @Test fun c24_aLargeLibraryIsReviewedOnceWithoutLoops() = runBlocking {
        val ids = (1..300).map { add("md-c24-$it", "Obra grande número $it") }
        for (i in 1..300 step 10) searchByQuery["Obra grande número $i"] = page(node(870000 + i, "Obra grande número $i"))
        sync.startReview()
        val r = awaitReviewLong()
        assertEquals(300, r.done)
        assertEquals(300, r.total)
        assertEquals(30, r.linked.size)
        val all = r.linked + r.toConfirm + r.notFound + r.incomplete + r.insufficient + r.conflicts + r.errors
        assertEquals(ids.toSet(), all.map { it.workId }.toSet())
        assertEquals(300, all.size)
        assertNull(r.stopped)
    }

    // ---- 25. Títulos para la búsqueda manual ----

    @Test fun c25_manualSearchStartsWithTheInternationalTitle() = runBlocking {
        val w = add("md-c25", esName)
        titles(w, "별빛 기사단의 막내", enName)
        db.workTitleDao().upsert(com.mangamanhwa.app.data.works.WorkTitleEntity(w, "starlight alias", "Starlight Alias", com.mangamanhwa.app.data.works.WorkTitleEntity.USER, 1))
        val chips = sync.titleChips(w)
        assertEquals(TitleChip(enName, TitleChip.INTERNATIONAL), chips.first())
        assertEquals(TitleChip.LIBRARY, chips.last().kind)
        assertEquals(esName, chips.last().title)
        assertTrue(chips.contains(TitleChip("별빛 기사단의 막내", TitleChip.ORIGINAL)))
        assertTrue(chips.any { it.kind == TitleChip.ALIAS })
        // El nombre que ves en la Biblioteca no cambia por buscar ni por vincular.
        assertEquals(esName, db.libraryDao().get(w)!!.title)
    }
}
