package com.mangamanhwa.app.ui.people

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.local.LibraryEntity
import com.mangamanhwa.app.data.people.CreditRole
import com.mangamanhwa.app.data.people.PeopleIndex
import com.mangamanhwa.app.data.people.Person
import com.mangamanhwa.app.data.people.PersonNames
import com.mangamanhwa.app.data.people.PersonSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * M4: obras de la persona [name]. [personId] es su número en una fuente ("md:…", "mu:…", "mal:…") si se conoce:
 * así no se confunde con otra persona que se llame igual. [artOnly]: solo donde dibuja (selector «Dibujante» de
 * Explorar; las obras cuya fuente no dice el papel se muestran igual). [autoSearch]: busca fuera al abrir (al
 * escribir el nombre en Explorar ya se pidió buscar).
 */
class PersonViewModel(
    private val repository: MangaRepository,
    val name: String,
    private val personId: String? = null,
    val artOnly: Boolean = false,
    autoSearch: Boolean = false,
    library: Flow<List<LibraryEntity>> = repository.observeLibrary(),
    credits: Flow<Map<String, List<com.mangamanhwa.app.data.people.Credit>>> = repository.people.observeByWork(),
) : ViewModel() {

    sealed interface Remote {
        data object Idle : Remote
        data object Loading : Remote
        data class Done(val result: PersonSearch.Result) : Remote
    }

    data class LocalWork(val workId: String, val title: String, val coverUrl: String?, val role: CreditRole)

    data class State(
        val name: String,
        val local: List<LocalWork> = emptyList(),
        /** Personas de la Biblioteca con este nombre (más de una: homónimos). */
        val homonyms: List<Person> = emptyList(),
        val selectedId: String? = null,
        val remote: Remote = Remote.Idle,
        /** Ya se leyó la Biblioteca (para no buscar fuera con la lista aún vacía). */
        val loaded: Boolean = false,
    )

    private val selected = MutableStateFlow<String?>(null)
    private val remote = MutableStateFlow<Remote>(Remote.Idle)
    private var job: Job? = null

    val state: StateFlow<State> = combine(library, credits, selected, remote) { lib, cr, chosen, rem ->
        val ids = lib.mapTo(HashSet()) { it.mangaId }
        val index = PeopleIndex.build(cr.filterKeys { it in ids }, lib.associate { it.mangaId to it.title })
        val same = index.people.filter { PersonNames.same(it.name, name) }
        val pick = chosen?.takeIf { c -> same.any { it.id == c } }
            ?: personId?.let { "p:$it" }?.takeIf { p -> same.any { it.id == p } }
            ?: same.maxByOrNull { it.works }?.id
        val local = if (pick == null) emptyList() else lib.mapNotNull { e ->
            val c = index.byWork[e.mangaId]?.firstOrNull { it.personId == pick } ?: return@mapNotNull null
            LocalWork(e.mangaId, e.title, e.coverUrl, c.role).takeIf { keep(it.role) }
        }.sortedBy { it.title.lowercase() }
        val shown = if (rem is Remote.Done) Remote.Done(rem.result.copy(works = rem.result.works.filter { keep(it.role) })) else rem
        State(PersonNames.clean(name), local, same, pick, shown, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State(PersonNames.clean(name)))

    init {
        if (autoSearch) searchElsewhere()
    }

    /** Con «Dibujante» se quitan las obras en las que solo escribe la historia. */
    private fun keep(role: CreditRole) = !artOnly || role != CreditRole.STORY

    fun select(id: String) {
        selected.value = id
    }

    /** Busca fuera de la Biblioteca (solo al pedirlo; se puede cancelar y se cancela al salir). */
    fun searchElsewhere() = launchSearch(fresh = false)

    fun retry() = launchSearch(fresh = true)

    fun cancel() {
        job?.cancel()
        job = null
        remote.value = Remote.Idle
    }

    private fun launchSearch(fresh: Boolean) {
        job?.cancel()
        remote.value = Remote.Loading
        job = viewModelScope.launch {
            val current = state.first { it.loaded }
            // El número de la persona elegida en una fuente que sabe buscar por persona.
            val id = current.selectedId?.removePrefix("p:")?.takeIf { it.startsWith("md:") || it.startsWith("mu:") }
                ?: personId?.takeIf { it.startsWith("md:") || it.startsWith("mu:") }
            try {
                val result = repository.searchPerson(name, id, current.local.mapTo(HashSet()) { it.title }, fresh)
                remote.value = Remote.Done(result)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                remote.value = Remote.Idle
            }
        }
    }
}
