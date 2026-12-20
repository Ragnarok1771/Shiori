package com.mangamanhwa.app.ui.people

import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.ReadingStatus
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.calendar.PubStatus
import com.mangamanhwa.app.data.collections.RuleCondition
import com.mangamanhwa.app.data.collections.RuleField
import com.mangamanhwa.app.data.collections.SmartRules
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.meta.MangaUpdatesApi
import com.mangamanhwa.app.data.people.Credit
import com.mangamanhwa.app.data.people.CreditRole
import com.mangamanhwa.app.data.people.PeopleIndex
import com.mangamanhwa.app.data.people.PeopleStore
import com.mangamanhwa.app.data.people.PersonNames
import com.mangamanhwa.app.data.people.PersonSearch
import com.mangamanhwa.app.data.people.RoleScope
import com.mangamanhwa.app.data.people.WorkPersonEntity
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.ui.collections.CollectionRules
import com.mangamanhwa.app.ui.collections.SmartPreview
import com.mangamanhwa.app.ui.detail.mergeCredits
import com.mangamanhwa.app.ui.library.LibraryCounts
import com.mangamanhwa.app.ui.library.LibraryFilters
import com.mangamanhwa.app.ui.library.LibraryItem
import com.mangamanhwa.app.ui.library.LibraryViewModel
import com.mangamanhwa.app.ui.library.PersonFilter
import com.mangamanhwa.app.ui.library.organizeLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger

/**
 * M4, complemento «búsqueda y filtros por autor» (§10, 14 pruebas): búsqueda general por autor y artista,
 * nombres alternativos y romanizados, coincidencias parciales, homónimos, varias personas por obra, obras sin
 * datos, filtros combinados, desde la ficha, colecciones inteligentes, sin duplicados, Biblioteca sin conexión,
 * cobertura parcial de los proveedores, rendimiento y cancelación. Obras y personas inventadas; ninguna red real.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AuthorSearchM4Test {
    @get:Rule val compose = createComposeRule()

    private val context = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository
    private lateinit var settings: SettingsRepository
    private val collectors = mutableListOf<Job>()
    private val json = Json { ignoreUnknownKeys = true }

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val offline = OkHttpClient.Builder().addInterceptor { throw java.net.UnknownHostException("sin red") }.build()
        val manager = ExtensionManager(context, ExtensionRepoClient(offline, Json), offline).also { it.start() }
        withTimeout(20_000) { manager.ready.first { it } }
        repository = MangaRepository(MangaDexApi(offline, Json), db, ExtensionCatalog(manager))
        settings = SettingsRepository(context)
    }

    @After fun tearDown() {
        collectors.forEach { it.cancel() }
        db.close()
    }

    private fun await(what: String, done: () -> Boolean) {
        val limit = System.nanoTime() + 20_000_000_000L
        while (!done()) {
            shadowOf(Looper.getMainLooper()).idle()
            if (System.nanoTime() > limit) throw AssertionError("No se cumplió: $what")
            Thread.sleep(2)
        }
    }

    // ---- Datos inventados ----

    private fun entry(id: String, title: String, status: ReadingStatus = ReadingStatus.READING, genres: String = "Acción", source: String? = null) =
        LibraryEntity(id, title, null, "ko", status.name, 1, 1, latestChapter = 10.0, genres = genres, sourceId = source)

    /** Una Biblioteca pequeña: [credits] por obra y sus títulos. */
    private class Shelf(val titles: Map<String, String>, val credits: Map<String, List<Credit>>, val extra: Map<String, Pair<ReadingStatus, String>> = emptyMap()) {
        val index = PeopleIndex.build(credits, titles)
        fun items(pub: Map<String, PubStatus> = emptyMap()): List<LibraryItem> = titles.map { (id, title) ->
            val (status, genres) = extra[id] ?: (ReadingStatus.READING to "Acción")
            LibraryItem(
                entry = LibraryEntity(id, title, null, "ko", status.name, 1, 1, latestChapter = 10.0, genres = genres),
                progress = null,
                format = "Manhwa",
                pub = pub[id] ?: PubStatus.ONGOING,
                credits = index.byWork[id].orEmpty(),
            )
        }
    }

    private fun organize(items: List<LibraryItem>, filters: LibraryFilters): List<LibraryItem> =
        organizeLibrary(items, filters, ReadingStatus.DEFAULT_ORDER, LocalDate.of(2026, 12, 1), ZoneOffset.UTC).flatMap { it.items }

    private fun ids(items: List<LibraryItem>) = items.map { it.entry.mangaId }.toSet()

    private val shelf = Shelf(
        titles = mapOf(
            "w:a" to "Torre de Cristal",
            "w:b" to "Mar de Ceniza",
            "w:c" to "Kim y el Dragón",
            "w:d" to "Sin Datos",
        ),
        credits = mapOf(
            "w:a" to listOf(Credit("Kim Haneul", CreditRole.STORY, "md:p1"), Credit("Park Soyeon", CreditRole.ART, "md:p2")),
            "w:b" to listOf(Credit("Park Soyeon", CreditRole.STORY_ART, "md:p2")),
            "w:c" to listOf(Credit("Lee Minho", CreditRole.STORY)),
        ),
        extra = mapOf("w:b" to (ReadingStatus.COMPLETED to "Drama"), "w:c" to (ReadingStatus.READING to "Fantasía")),
    )

    // ---- 1. Búsqueda directa por autor ----

    @Test fun a01_directAuthorSearchFindsWorksAndSaysWhy() {
        val found = organize(shelf.items(), LibraryFilters(query = "Kim Haneul"))
        assertEquals(setOf("w:a"), ids(found))
        assertEquals("Autor: Kim Haneul", found.single().matchNote)
        assertEquals("Autor: Kim Haneul · Sin empezar", found.single().cardLine)
        // Un título que coincide no lleva nota (sale por su título, no por su autor).
        val byTitle = organize(shelf.items(), LibraryFilters(query = "Kim"))
        assertEquals(setOf("w:a", "w:c"), ids(byTitle))
        assertNull(byTitle.first { it.entry.mangaId == "w:c" }.matchNote)
        assertEquals("Autor: Kim Haneul", byTitle.first { it.entry.mangaId == "w:a" }.matchNote)
    }

    // ---- 2. Búsqueda por artista ----

    @Test fun a02_artistSearchAndRoleFilters() {
        val found = organize(shelf.items(), LibraryFilters(query = "Park Soyeon"))
        assertEquals(setOf("w:a", "w:b"), ids(found))
        assertEquals("Artista: Park Soyeon", found.first { it.entry.mangaId == "w:a" }.matchNote)
        assertEquals("Autor y artista: Park Soyeon", found.first { it.entry.mangaId == "w:b" }.matchNote)
        val park = shelf.index.suggest("park").single()
        // Solo como autora (historia): en «Torre de Cristal» solo dibuja.
        val asWriter = organize(shelf.items(), LibraryFilters(people = listOf(PersonFilter(park.id, park.name, RoleScope.STORY))))
        assertEquals(setOf("w:b"), ids(asWriter))
        val asArtist = organize(shelf.items(), LibraryFilters(people = listOf(PersonFilter(park.id, park.name, RoleScope.ART))))
        assertEquals(setOf("w:a", "w:b"), ids(asArtist))
        assertEquals("Artista: Park Soyeon", PersonFilter(park.id, park.name, RoleScope.ART).chip)
        // Un papel desconocido solo cuenta para «Autor o artista».
        assertTrue(RoleScope.ANY.accepts(CreditRole.UNKNOWN))
        assertFalse(RoleScope.STORY.accepts(CreditRole.UNKNOWN))
        assertFalse(RoleScope.ART.accepts(CreditRole.UNKNOWN))
        // Papeles de las fuentes: MangaUpdates «Author»/«Artist», MyAnimeList «Story & Art».
        assertEquals(CreditRole.STORY, CreditRole.parse("Author"))
        assertEquals(CreditRole.ART, CreditRole.parse("Artist"))
        assertEquals(CreditRole.STORY_ART, CreditRole.parse("Story & Art"))
        assertEquals(CreditRole.UNKNOWN, CreditRole.parse(null))
    }

    // ---- 3. Nombres alternativos y romanizados ----

    @Test fun a03_alternativeAndRomanizedNamesAreOnePerson() {
        assertTrue(PersonNames.same("Oda Eiichirou (尾田栄一郎)", "Eiichiro Oda"))
        assertTrue(PersonNames.same("Jang Sung-rak", "Sung-Rak Jang"))
        assertTrue(PersonNames.same("Jang Sungrak", "Jang Sung-rak"))
        assertTrue(PersonNames.same("José García", "Jose Garcia"))
        assertTrue(PersonNames.same("Satou Yuuki", "Sato Yuki"))
        assertFalse(PersonNames.same("Jang Sung-rak", "Jang Sung-ho"))
        val credits = mapOf(
            "w:1" to listOf(Credit("Jang Sung-rak", CreditRole.STORY)),
            "w:2" to listOf(Credit("Sung-Rak Jang", CreditRole.STORY)),
            "w:3" to listOf(Credit("JANG SUNGRAK", CreditRole.UNKNOWN)),
        )
        val index = PeopleIndex.build(credits, mapOf("w:1" to "Uno", "w:2" to "Dos", "w:3" to "Tres"))
        assertEquals(1, index.people.size)
        assertEquals(3, index.people.single().works)
        // Escribiendo cualquiera de las formas se encuentra a la misma persona.
        listOf("sungrak", "Sung-rak", "jang sung rak", "rak jang").forEach { q ->
            assertEquals("Búsqueda «$q»", 1, index.suggest(q).size)
        }
        // MangaUpdates: un alias (hit_name) encaja aunque el nombre principal esté escrito de otra forma.
        assertTrue(PersonNames.matches("Eiichiro Oda", "Oda Eiichirou"))
    }

    // ---- 4. Coincidencias parciales ----

    @Test fun a04_partialMatches() {
        assertTrue(PersonNames.matches("kim", "Kim Haneul"))
        assertTrue(PersonNames.matches("hane", "Kim Haneul"))
        assertTrue(PersonNames.matches("kim ha", "Kim Haneul"))
        assertTrue(PersonNames.matches("haneulkim", "Kim Haneul"))
        // Trozos sueltos del medio de una palabra no cuentan (si no, «im» sacaría a medio mundo).
        assertFalse(PersonNames.matches("im", "Kim Haneul"))
        assertFalse(PersonNames.matches("", "Kim Haneul"))
        val found = organize(shelf.items(), LibraryFilters(query = "sOyE"))
        assertEquals(setOf("w:a", "w:b"), ids(found))
        assertEquals(listOf("Park Soyeon"), shelf.index.suggest("soy").map { it.name })
    }

    // ---- 5. Nombres idénticos ----

    @Test fun a05_identicalNamesOfDifferentPeopleAreNotMixed() = runBlocking {
        val credits = mapOf(
            "w:x" to listOf(Credit("Lee Jin", CreditRole.STORY, "md:aaa")),
            "w:y" to listOf(Credit("Lee Jin", CreditRole.ART, "md:bbb")),
            "w:z" to listOf(Credit("Lee Jin", CreditRole.STORY, "md:aaa")),
        )
        val index = PeopleIndex.build(credits, mapOf("w:x" to "Xilema", "w:y" to "Yunque", "w:z" to "Zafiro"))
        assertEquals(2, index.people.size)
        val first = index.people.first { it.id == "p:md:aaa" }
        val second = index.people.first { it.id == "p:md:bbb" }
        assertEquals(2, first.works)
        assertEquals("Lee Jin · Xilema", first.label)
        assertEquals("Lee Jin · Yunque", second.label)
        val items = Shelf(mapOf("w:x" to "Xilema", "w:y" to "Yunque", "w:z" to "Zafiro"), credits).items()
        assertEquals(setOf("w:x", "w:z"), ids(organize(items, LibraryFilters(people = listOf(PersonFilter(first.id, first.name))))))
        assertEquals(setOf("w:y"), ids(organize(items, LibraryFilters(people = listOf(PersonFilter(second.id, second.name))))))
        // Sin números de ninguna fuente no se puede distinguir: es una sola persona (no se inventa la diferencia).
        val unknown = PeopleIndex.build(mapOf("w:1" to listOf(Credit("Lee Jin")), "w:2" to listOf(Credit("Lee Jin"))))
        assertEquals(1, unknown.people.size)
        // Fuera de la Biblioteca: dos personas de MangaDex con el mismo nombre se indican en cada obra.
        val search = PersonSearch(
            mangaDexPeople = { listOf(PersonSearch.Found("aaa", "Lee Jin"), PersonSearch.Found("bbb", "Lee Jin"), PersonSearch.Found("ccc", "Lee Jinwoo")) },
            mangaDexWorks = { id -> listOf(manga("md-$id", "Obra de $id")) },
        )
        val result = search.search("Lee Jin")
        assertEquals(listOf("MangaDex"), result.homonyms)
        assertEquals(setOf("Obra de aaa", "Obra de bbb"), result.works.map { it.title }.toSet())
        assertEquals("Lee Jin (1 de 2)", result.works.first { it.title == "Obra de aaa" }.who)
        // Con su número (desde la ficha) se va directo a esa persona.
        val direct = search.search("Lee Jin", personId = "md:bbb")
        assertEquals(listOf("Obra de bbb"), direct.works.map { it.title })
        assertTrue(direct.homonyms.isEmpty())
    }

    // ---- 6. Varias personas por obra ----

    @Test fun a06_severalPeoplePerWork() {
        val credits = shelf.index.byWork.getValue("w:a")
        assertEquals(setOf("Kim Haneul", "Park Soyeon"), credits.map { it.name }.toSet())
        val kim = shelf.index.suggest("kim haneul").single()
        val park = shelf.index.suggest("park").single()
        // Elegir a las dos: obras de cualquiera de ellas.
        val both = organize(shelf.items(), LibraryFilters(people = listOf(PersonFilter(kim.id, kim.name), PersonFilter(park.id, park.name))))
        assertEquals(setOf("w:a", "w:b"), ids(both))
        // La misma persona en dos fuentes (historia en una, arte en otra) se junta con los dos papeles.
        val merged = Credit.merged(listOf(Credit("Kim Haneul", CreditRole.STORY), Credit("Haneul Kim", CreditRole.ART), Credit("Park Soyeon")))
        assertEquals(2, merged.size)
        assertEquals(CreditRole.STORY_ART, merged.first().role)
        // Autor de la novela y adaptador del cómic no se mezclan: cada uno con su papel.
        val adapted = PeopleIndex.build(mapOf("w:n" to listOf(Credit("Autora Novela", CreditRole.STORY), Credit("Dibujante Cómic", CreditRole.ART))))
        assertEquals(setOf(CreditRole.STORY), adapted.people.first { it.name == "Autora Novela" }.roles)
        assertEquals(setOf(CreditRole.ART), adapted.people.first { it.name == "Dibujante Cómic" }.roles)
    }

    // ---- 7. Sin metadatos ----

    @Test fun a07_worksWithoutAuthorDataAreUnknownNotOtherPeoples() {
        val items = shelf.items()
        val noData = items.first { it.entry.mangaId == "w:d" }
        assertFalse(noData.hasCredits)
        assertEquals(1, LibraryCounts.of(items).withoutCredits)
        val kim = shelf.index.suggest("kim haneul").single()
        // Filtrando por autor no sale (no se sabe), y en las colecciones no cumple la condición ni su contraria.
        assertFalse(ids(organize(items, LibraryFilters(people = listOf(PersonFilter(kim.id, kim.name))))).contains("w:d"))
        val cond = RuleCondition(RuleField.PERSON.name, listOf(CollectionRules.personRaw(kim.id, kim.name)))
        assertNull(CollectionRules.raw(cond, noData))
        assertFalse(CollectionRules.test(cond, noData))
        assertFalse(CollectionRules.test(cond.copy(exclude = true), noData))
        assertEquals("sin autores guardados", CollectionRules.unknownText(RuleField.PERSON))
        // Una obra con datos de otra persona sí es un «no».
        assertEquals(false, CollectionRules.raw(cond, items.first { it.entry.mangaId == "w:c" }))
    }

    // ---- 8. Filtros combinados ----

    @Test fun a08_personFilterCombinesWithTheOthersAndRemovesIndividually() {
        val items = shelf.items(pub = mapOf("w:b" to PubStatus.FINISHED))
        val park = shelf.index.suggest("park").single()
        val kim = shelf.index.suggest("kim haneul").single()
        val base = LibraryFilters(people = listOf(PersonFilter(park.id, park.name)))
        assertEquals(setOf("w:a", "w:b"), ids(organize(items, base)))
        assertEquals(setOf("w:b"), ids(organize(items, base.copy(genres = setOf("Drama")))))
        assertEquals(setOf("w:a"), ids(organize(items, base.copy(status = ReadingStatus.READING))))
        assertEquals(setOf("w:b"), ids(organize(items, base.copy(pub = PubStatus.FINISHED))))
        assertEquals(setOf("w:a"), ids(organize(items, base.copy(query = "torre"))))
        assertEquals(1, base.extraCount)
        // Quitar una persona deja las demás y los otros filtros como estaban.
        val two = base.copy(people = base.people + PersonFilter(kim.id, kim.name), genres = setOf("Acción"))
        assertEquals(setOf("w:a"), ids(organize(items, two)))
        val removed = two.copy(people = two.people.filterNot { it.id == park.id })
        assertEquals(listOf(kim.id), removed.people.map { it.id })
        assertEquals(setOf("Acción"), removed.genres)
        assertEquals(setOf("w:a"), ids(organize(items, removed)))
    }

    // ---- 9. Desde la ficha ----

    @Test fun a09_fromTheFichaOpensTheOtherWorksOfThatPerson() = runBlocking {
        db.libraryDao().upsert(entry("w:1", "Primera Obra"))
        db.libraryDao().upsert(entry("w:2", "Segunda Obra"))
        db.libraryDao().upsert(entry("w:3", "Tercera Obra"))
        repository.people.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Jang Sung-rak", CreditRole.STORY)))
        repository.people.save("w:2", WorkPersonEntity.SOURCE_MAL, listOf(Credit("Sung-Rak Jang", CreditRole.STORY_ART, "mal:9")))
        repository.people.save("w:3", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Otra Persona", CreditRole.ART)))
        // La ficha junta lo guardado con lo que trae la fuente que se ve (sin repetir a la misma persona).
        val shown = mergeCredits(repository.people.of("w:1"), listOf(Credit("Sung-rak Jang", CreditRole.ART, "md:z"), Credit("Nueva Persona")))
        assertEquals(listOf("Jang Sung-rak", "Nueva Persona"), shown.map { it.name })
        assertEquals(CreditRole.STORY_ART, shown.first().role)
        assertEquals("md:z", shown.first().personId)

        val vm = PersonViewModel(repository, "Jang Sung-rak", null)
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        await("obras locales") { vm.state.value.local.size == 2 }
        assertEquals(listOf("Primera Obra", "Segunda Obra"), vm.state.value.local.map { it.title })
        assertEquals(CreditRole.STORY_ART, vm.state.value.local.first { it.workId == "w:2" }.role)

        var opened: String? = null
        compose.setContent { PersonScreen(vm, onBack = {}, onOpenManga = { opened = it }, onSearchTitle = {}) }
        compose.onNodeWithText("Obras de Jang Sung-rak").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithTag(PERSON_LOCAL_TAG).fetchSemanticsNodes().size)
        compose.onNodeWithText("Segunda Obra").performClick()
        assertEquals("w:2", opened)
        // Nada se busca fuera hasta pedirlo.
        assertEquals(PersonViewModel.Remote.Idle, vm.state.value.remote)
        compose.onNodeWithTag(PERSON_SEARCH_BUTTON_TAG).assertIsDisplayed()
        Unit
    }

    // ---- 10. Colecciones inteligentes ----

    @Test fun a10_smartCollectionsByAuthorOrArtistUpdateThemselves() {
        val park = shelf.index.suggest("park").single()
        val byArt = RuleCondition(RuleField.PERSON.name, listOf(CollectionRules.personRaw(park.id, park.name)), scope = RoleScope.ART.name)
        val rules = SmartRules(conditions = listOf(byArt))
        assertEquals(setOf("w:a", "w:b"), ids(SmartPreview.of(rules, shelf.items(), emptySet()).items))
        val byStory = rules.copy(conditions = listOf(byArt.copy(scope = RoleScope.STORY.name)))
        assertEquals(setOf("w:b"), ids(SmartPreview.of(byStory, shelf.items(), emptySet()).items))
        assertEquals("Artista (arte): Park Soyeon", CollectionRules.describe(byArt))
        assertEquals("Autor o artista: Park Soyeon", CollectionRules.describe(byArt.copy(scope = null)))
        // Se guarda y se lee igual (también en las copias de seguridad).
        val back = SmartRules.parse(rules.encode())
        assertEquals(rules, back)
        assertEquals(RoleScope.ART.name, back.conditions.single().scope)
        // Se actualiza sola: una obra nueva de esa persona entra sin tocar la colección.
        val grown = Shelf(
            shelf.titles + ("w:e" to "Obra Nueva"),
            shelf.credits + ("w:e" to listOf(Credit("Soyeon Park", CreditRole.ART, "md:p2"))),
        )
        assertEquals(setOf("w:a", "w:b", "w:e"), ids(SmartPreview.of(rules, grown.items(), emptySet()).items))
        // Una condición sin personas elegidas no cuenta (no mete todas las obras).
        assertTrue(SmartRules(conditions = listOf(RuleCondition(RuleField.PERSON.name))).valid.isEmpty())
    }

    // ---- 11. Sin duplicados ----

    @Test fun a11_noDuplicates() = runBlocking {
        var clock = 100L
        val store = PeopleStore(db.workPeopleDao()) { clock }
        store.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul", CreditRole.STORY), Credit("kim  haneul", CreditRole.ART)))
        val first = db.workPeopleDao().of("w:1")
        assertEquals(1, first.size)
        assertEquals(CreditRole.STORY_ART.name, first.single().role)
        // Guardar lo mismo otra vez no escribe nada.
        clock = 200L
        store.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul", CreditRole.STORY_ART)))
        assertEquals(100L, db.workPeopleDao().of("w:1").single().updatedAt)
        // Otra fuente de la misma obra: se guarda aparte, pero se muestra una sola persona.
        store.save("w:1", WorkPersonEntity.SOURCE_MAL, listOf(Credit("Haneul Kim", CreditRole.STORY, "mal:5")))
        assertEquals(2, db.workPeopleDao().of("w:1").size)
        assertEquals(1, store.of("w:1").size)
        // Una lista vacía (fuente sin datos) no borra lo que ya se sabía.
        store.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, emptyList())
        assertEquals(2, db.workPeopleDao().of("w:1").size)
        // Fuera de la Biblioteca: la misma obra en MangaDex, MangaUpdates y una extensión es un solo resultado,
        // y las que ya están en la Biblioteca no se repiten.
        val search = PersonSearch(
            mangaDexPeople = { listOf(PersonSearch.Found("m1", "Kim Haneul")) },
            mangaDexWorks = { listOf(manga("md-1", "Torre de Cristal"), manga("md-2", "Luz Lejana")) },
            muPeople = { listOf(PersonSearch.Found("77", "Kim Haneul")) },
            muWorks = { listOf(PersonSearch.MuWork("Luz lejana", 2020), PersonSearch.MuWork("Solo En Papel", 2015)) },
            sources = { listOf(PersonSearch.SourceRef(1, "Fuente Uno")) },
            authorFilter = { "Autor" },
            searchByAuthor = { _, _ -> listOf(manga("ext:1:luz", "LUZ LEJANA")) },
        )
        val result = search.search("Kim Haneul", exclude = setOf("Torre de Cristal"))
        assertEquals(listOf("Luz Lejana", "Solo En Papel"), result.works.map { it.title })
        val luz = result.works.first()
        assertEquals(listOf("MangaDex", "MangaUpdates", "Fuente Uno"), luz.where)
        assertEquals("md-2", luz.openId)
        assertEquals(2020, luz.year)
        assertNull(result.works.last().openId) // Solo datos: se busca su título en Explorar.
    }

    // ---- 12. Biblioteca sin conexión ----

    @Test fun a12_libraryAuthorSearchWorksOfflineFromSavedData() = runBlocking {
        db.libraryDao().upsert(entry("w:1", "Obra Uno", genres = "Acción"))
        db.libraryDao().upsert(entry("w:2", "Obra Dos", genres = "Drama"))
        db.libraryDao().upsert(entry("w:3", "Obra Tres"))
        repository.people.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Autora Local", CreditRole.STORY)))
        repository.people.save("w:2", WorkPersonEntity.SOURCE_MU, listOf(Credit("Local Autora", CreditRole.ART, "mu:3")))
        val vm = LibraryViewModel(repository, settings)
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        await("Biblioteca") { vm.state.value.loaded && vm.state.value.totalInLibrary == 3 && vm.people.value.people.isNotEmpty() }
        // Todo sale de lo guardado: la red de esta prueba falla siempre.
        vm.setQuery("autora local")
        await("búsqueda por autora") { vm.state.value.resultCount == 2 }
        assertEquals(1, vm.state.value.counts.withoutCredits)
        vm.setQuery("")
        val person = vm.people.value.suggest("autora").single()
        assertEquals(2, person.works)
        vm.addPerson(PersonFilter(person.id, person.name))
        await("filtro de persona") { vm.state.value.resultCount == 2 }
        vm.setGenre("Drama", true)
        await("combinado con género") { vm.state.value.resultCount == 1 }
        vm.removePerson(person.id)
        await("persona quitada") { vm.state.value.filters.people.isEmpty() && vm.state.value.resultCount == 1 }
        assertEquals(setOf("Drama"), vm.state.value.filters.genres)
        vm.setGenre("Drama", false)
    }

    // ---- 13. Cobertura parcial ----

    @Test fun a13_partialCoverageIsReportedHonestly() = runBlocking {
        val sources = (1..8L).map { PersonSearch.SourceRef(it, "Fuente $it") }
        val search = PersonSearch(
            mangaDexPeople = { throw java.io.IOException("MangaDex caído") },
            mangaDexWorks = { emptyList() },
            muPeople = null, // MangaUpdates no disponible: no es obligatorio.
            muWorks = null,
            sources = { sources },
            authorFilter = { id -> if (id % 2 == 0L) "Author" else null },
            searchByAuthor = { id, name -> listOf(manga("ext:$id:x", "Obra $id de $name")) },
        )
        val r = search.search("Nombre Inventado")
        assertEquals(listOf("MangaDex"), r.failed)
        assertEquals(listOf("MangaUpdates"), r.skipped)
        // Solo las 6 primeras fuentes de la Biblioteca; de ellas, 3 tienen filtro de autor.
        assertEquals(listOf("Fuente 2", "Fuente 4", "Fuente 6"), r.searched)
        assertEquals(listOf("Fuente 1", "Fuente 3", "Fuente 5"), r.noAuthorSearch)
        assertEquals(2, r.notTried)
        assertEquals(3, r.works.size)
        assertTrue(PersonSearch.isAuthorFilterName("Autor"))
        assertTrue(PersonSearch.isAuthorFilterName("Artist"))
        assertFalse(PersonSearch.isAuthorFilterName("Géneros"))

        // Las respuestas reales de MangaDex y MangaUpdates se leen bien (servidores simulados).
        val md = MangaDexApi(fake { url, _ ->
            assertTrue(url.contains("/author?name="))
            """{"data":[{"id":"p-1","type":"author","attributes":{"name":"Oda Eiichirou (尾田栄一郎)"}},{"id":"p-2","type":"author","attributes":{"name":"Odake Nada"}}],"total":2}"""
        }, json)
        assertEquals(listOf("p-1"), md.searchPeople("Eiichiro Oda").map { it.id })
        val mu = MangaUpdatesApi(fake { url, _ ->
            if (url.endsWith("/authors/search")) {
                """{"results":[{"record":{"id":42,"name":"Kim Haneul"},"hit_name":"Haneul Kim"},{"record":{"id":43,"name":"Otra Gente"},"hit_name":"Otra Gente"}]}"""
            } else {
                """{"total_series":2,"series_list":[{"series_id":1,"title":"Torre de Cristal","year":"2019","genres":["Drama"]},{"series_id":2,"title":"Luz","year":""}]}"""
            }
        }, json, baseUrl = "https://mu.invalid/v1")
        val authors = mu.searchAuthors("haneul kim")
        assertEquals(listOf(42L), authors.map { it.id })
        val works = mu.authorSeries(42)
        assertEquals(listOf("Torre de Cristal", "Luz"), works.map { it.title })
        assertEquals(2019, works.first().year)
        assertNull(works.last().year)

        // En pantalla: dónde se buscó, qué falló y que puede haber más.
        db.libraryDao().upsert(entry("w:1", "Algo"))
        val vm = PersonViewModel(repository, "Nombre Inventado")
        collectors += CoroutineScope(Dispatchers.Main).launch { vm.state.collect {} }
        compose.setContent { PersonScreen(vm, onBack = {}, onOpenManga = {}, onSearchTitle = {}) }
        compose.onNodeWithTag(PERSON_SEARCH_BUTTON_TAG).performClick()
        await("búsqueda fuera terminada") { vm.state.value.remote is PersonViewModel.Remote.Done }
        compose.onNodeWithTag(PERSON_COVERAGE_TAG).assertIsDisplayed()
        compose.onNodeWithText("No respondieron: MangaDex.").assertIsDisplayed()
        compose.onNodeWithText("Puede haber más obras en sitios que no se consultaron.").assertIsDisplayed()
        Unit
    }

    // ---- 14. Rendimiento y cancelación ----

    @Test fun a14_performanceAndCancellation() = runBlocking {
        // 2000 obras con dos personas cada una (1000 personas distintas, algunas escritas de dos formas).
        val credits = (0 until 2000).associate { i ->
            val a = "Autor Número${i % 700}"
            val b = if (i % 2 == 0) "Artista Número${i % 300}" else "Número${i % 300} Artista"
            "w:$i" to listOf(Credit(a, CreditRole.STORY), Credit(b, CreditRole.ART))
        }
        val titles = credits.keys.associateWith { "Título $it" }
        repeat(2) { PeopleIndex.build(credits, titles) } // calentamiento
        val t0 = System.nanoTime()
        val index = PeopleIndex.build(credits, titles)
        val buildMs = (System.nanoTime() - t0) / 1_000_000
        assertEquals(1000, index.people.size)
        val items = Shelf(titles, credits).items()
        val person = index.suggest("artista número7").first { it.name.contains("7") }
        val t1 = System.nanoTime()
        val found = organize(items, LibraryFilters(people = listOf(PersonFilter(person.id, person.name))))
        val filterMs = (System.nanoTime() - t1) / 1_000_000
        val t2 = System.nanoTime()
        val byText = organize(items, LibraryFilters(query = "número12"))
        val searchMs = (System.nanoTime() - t2) / 1_000_000
        println("M4-C8 rendimiento (Robolectric, no teléfono): índice 2000 obras $buildMs ms; filtro por persona $filterMs ms; búsqueda por texto $searchMs ms")
        assertTrue(found.isNotEmpty() && byText.isNotEmpty())
        assertTrue("índice: $buildMs ms", buildMs < 2_000)
        assertTrue("filtro: $filterMs ms", filterMs < 1_000)
        assertTrue("búsqueda: $searchMs ms", searchMs < 1_000)

        // Concurrencia limitada: nunca más de 2 fuentes a la vez.
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val calls = AtomicInteger()
        val limited = PersonSearch(
            sources = { (1..10L).map { PersonSearch.SourceRef(it, "F$it") } },
            authorFilter = { "Autor" },
            searchByAuthor = { id, _ ->
                calls.incrementAndGet()
                val now = running.incrementAndGet()
                peak.updateAndGet { maxOf(it, now) }
                delay(30)
                running.decrementAndGet()
                listOf(manga("ext:$id:a", "Obra $id"))
            },
        )
        val r = limited.search("Alguien")
        assertEquals(PersonSearch.MAX_SOURCES, calls.get())
        assertTrue("a la vez: ${peak.get()}", peak.get() <= PersonSearch.PARALLEL)
        assertEquals(4, r.notTried)

        // Una fuente que no responde no bloquea: se da por fallida al cumplirse el tiempo.
        val slow = PersonSearch(
            sources = { listOf(PersonSearch.SourceRef(1, "Lenta"), PersonSearch.SourceRef(2, "Rápida")) },
            authorFilter = { "Autor" },
            searchByAuthor = { id, _ -> if (id == 1L) awaitCancellation() else listOf(manga("ext:2:a", "Rápida")) },
            timeoutMs = 300,
        ).search("Alguien")
        assertEquals(listOf("Lenta"), slow.failed)
        assertEquals(listOf("Rápida"), slow.searched)

        // Cancelar (salir de la pantalla) corta las búsquedas en curso y no empieza ninguna más.
        val started = AtomicInteger()
        val cancelled = AtomicInteger()
        val cancellable = PersonSearch(
            sources = { (1..6L).map { PersonSearch.SourceRef(it, "F$it") } },
            authorFilter = { "Autor" },
            searchByAuthor = { _, _ ->
                started.incrementAndGet()
                try { awaitCancellation() } finally { cancelled.incrementAndGet() }
            },
            timeoutMs = 60_000,
        )
        val job = async { cancellable.search("Alguien") }
        withTimeout(5_000) { while (started.get() < PersonSearch.PARALLEL) delay(5) }
        job.cancel()
        runCatching { job.await() }
        assertEquals(PersonSearch.PARALLEL, started.get())
        assertEquals(PersonSearch.PARALLEL, cancelled.get())
        delay(100)
        assertEquals("no empezó ninguna más", PersonSearch.PARALLEL, started.get())
        Unit
    }

    // ---- Ayudas ----

    private fun manga(id: String, title: String) = Manga(id = id, title = title, coverUrl = null, description = "", status = null, year = null, originalLanguage = null, genres = emptyList(), authors = emptyList())

    /** Cliente que responde con [body] a cada petición (sin red). */
    private fun fake(body: (String, String) -> String): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val req = chain.request()
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body(req.url.toString(), req.method).toResponseBody("application/json".toMediaType()))
            .build()
    }.build()

    // ---- Auditoría de cierre §11: selector Título / Autor / Dibujante en Explorar ----

    @Test fun a15_artistOnlyAndDirectSearchFromExplore() = runBlocking {
        db.libraryDao().upsert(entry("w:1", "Solo Guion"))
        db.libraryDao().upsert(entry("w:2", "Solo Dibujo"))
        db.libraryDao().upsert(entry("w:3", "Guion y Dibujo"))
        db.libraryDao().upsert(entry("w:4", "Papel Desconocido"))
        repository.people.save("w:1", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul", CreditRole.STORY)))
        repository.people.save("w:2", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul", CreditRole.ART)))
        repository.people.save("w:3", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul", CreditRole.STORY_ART)))
        repository.people.save("w:4", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Kim Haneul")))
        // «Dibujante»: fuera las obras en las que solo escribe; las de papel desconocido se quedan.
        val art = PersonViewModel(repository, "Kim Haneul", null, artOnly = true, autoSearch = true)
        collectors += CoroutineScope(Dispatchers.Main).launch { art.state.collect {} }
        await("obras locales") { art.state.value.loaded }
        assertEquals(setOf("w:2", "w:3", "w:4"), art.state.value.local.map { it.workId }.toSet())
        // Escrito en Explorar: ya se buscó fuera, sin pulsar «Buscar en otros sitios».
        await("búsqueda fuera lanzada") { art.state.value.remote !is PersonViewModel.Remote.Idle }
        // «Autor»: todas.
        val author = PersonViewModel(repository, "Kim Haneul", null)
        collectors += CoroutineScope(Dispatchers.Main).launch { author.state.collect {} }
        await("obras locales (autor)") { author.state.value.local.size == 4 }
        assertEquals(PersonViewModel.Remote.Idle, author.state.value.remote)
        Unit
    }

    @Test fun a16_exploreSelectorSendsTheNameAndRole() {
        val vm = com.mangamanhwa.app.ui.explore.ExploreViewModel(repository, settings)
        val opened = mutableListOf<Pair<String, Boolean>>()
        compose.setContent { com.mangamanhwa.app.ui.explore.ExploreScreen(vm, onOpenManga = {}, onOpenPerson = { n, a -> opened += n to a }) }
        compose.onNodeWithText("Título").assertIsDisplayed()
        compose.onNodeWithText("Dibujante").performClick()
        compose.onNodeWithTag(com.mangamanhwa.app.ui.explore.EXPLORE_SEARCH_FIELD_TAG).performTextInput("Takehiko Inoue")
        // Lo escrito para una persona no lanza la búsqueda por título.
        assertEquals("", vm.state.value.query)
        compose.onNodeWithText("Buscar obras de «Takehiko Inoue»").performClick()
        compose.onNodeWithText("Autor").performClick()
        compose.onNodeWithTag(com.mangamanhwa.app.ui.explore.EXPLORE_SEARCH_FIELD_TAG).performImeAction()
        assertEquals(listOf("Takehiko Inoue" to true, "Takehiko Inoue" to false), opened)
        // Volver a «Título» busca por título como siempre.
        compose.onNodeWithText("Título").performClick()
        compose.onNodeWithTag(com.mangamanhwa.app.ui.explore.EXPLORE_SEARCH_FIELD_TAG).performTextInput("Slam")
        assertEquals("Slam", vm.state.value.query)
    }

    // ---- Revisión de código: una regla guardada con el número de la persona sigue valiendo si deja de haber homónimos ----

    @Test fun a17_personRuleSavedWithANumberSurvivesWhenHomonymsDisappear() {
        val item = shelf.items().first { it.entry.mangaId == "w:c" }
        val kim = com.mangamanhwa.app.data.people.WorkCredit("n:kim haneul", "Kim Haneul", CreditRole.STORY)
        val saved = RuleCondition(RuleField.PERSON.name, listOf(CollectionRules.personRaw("p:md:123", "Kim Haneul")))
        // Hoy solo hay una Kim Haneul (agrupada por nombre): la regla guardada cuando había dos sigue encontrándola.
        assertEquals(true, CollectionRules.raw(saved, item.copy(credits = listOf(kim))))
        // Si vuelve a haber homónimos, solo cuenta la del número guardado.
        val other = com.mangamanhwa.app.data.people.WorkCredit("p:md:999", "Kim Haneul", CreditRole.STORY)
        assertEquals(false, CollectionRules.raw(saved, item.copy(credits = listOf(other))))
        assertEquals(true, CollectionRules.raw(saved, item.copy(credits = listOf(other.copy(personId = "p:md:123")))))
    }

    // ---- Revisión (Ponytail): completar autores de obras antiguas con lo guardado, en bloque y sin red ----

    @Test fun a18_backfillUsesSavedMangaUpdatesAndMalData(): Unit = runBlocking {
        listOf("w:mu", "w:mal", "w:none", "w:has").forEach {
            db.libraryDao().upsert(LibraryEntity(it, "Obra $it", null, "ko", ReadingStatus.READING.name, 1, 1))
        }
        db.externalMetaDao().upsert(
            com.mangamanhwa.app.data.meta.ExternalMetaEntity(
                "w:mu", com.mangamanhwa.app.data.calendar.Origin.MANGAUPDATES.name, "mu-1", null, null, null, null, null, null, null,
                "Autora Uno|Dibujante Dos", "", "HIGH", null, null, 1, null,
            ),
        )
        db.workDao().upsertRef(com.mangamanhwa.app.data.works.WorkRefEntity("mal:77", "w:mal", "mal", com.mangamanhwa.app.data.works.RefKind.TRACK, 0, true, 1))
        db.malMetaDao().upsert(com.mangamanhwa.app.data.mal.MalMetaEntity(77, "Obra", "", null, "", null, "Autor Tres", 0, null, 1))
        repository.people.save("w:has", WorkPersonEntity.SOURCE_PROVIDER, listOf(Credit("Ya Estaba")))
        assertEquals(2, repository.backfillPeople())
        assertEquals(setOf("Autora Uno", "Dibujante Dos"), db.workPeopleDao().of("w:mu").map { it.name }.toSet())
        assertEquals(listOf("Autor Tres"), db.workPeopleDao().of("w:mal").map { it.name })
        assertTrue(db.workPeopleDao().of("w:none").isEmpty())
        assertEquals(listOf("Ya Estaba"), db.workPeopleDao().of("w:has").map { it.name })
        // Repetirlo no cambia nada.
        assertEquals(0, repository.backfillPeople())
    }
}
