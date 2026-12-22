package com.mangamanhwa.app.ui.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mangamanhwa.app.data.ComicKind
import com.mangamanhwa.app.data.Genre
import com.mangamanhwa.app.data.LibraryLayout
import com.mangamanhwa.app.data.Manga
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.discover.RecGroup
import com.mangamanhwa.app.data.discover.Recommender
import com.mangamanhwa.app.ui.explore.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoverState(
    val groups: List<RecGroup> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    /** Biblioteca vacía (se ofrece elegir formatos y géneros para empezar). */
    val isNew: Boolean = false,
    /** Lo último que ocultaste (para «Deshacer»). */
    val lastHidden: Pair<String, String>? = null,
)

/** M5 §4.3: la pestaña Descubrir (ver [Recommender]). */
class DiscoverViewModel(
    private val repository: MangaRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(DiscoverState())

    /** Sin las obras que añades mientras tanto (al volver de su ficha ya no salen), sin consultar otra vez. */
    val state: StateFlow<DiscoverState> = kotlinx.coroutines.flow.combine(_state, repository.observeLibraryIds()) { s, owned ->
        if (owned.isEmpty()) s
        else s.copy(groups = s.groups.map { g -> g.copy(items = g.items.filterNot { it.id in owned }) }.filter { it.items.isNotEmpty() })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DiscoverState())

    val layout: StateFlow<LibraryLayout> = settings.settings.map { it.discoverLayout }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryLayout.GRID3)

    /** Obras ocultas con «No me interesa» (número → título). */
    val hidden: StateFlow<Map<String, String>> = settings.settings.map { it.discoverDismissed }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val chosenFormats: StateFlow<Set<String>> = settings.settings.map { it.discoverFormats }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val chosenGenres: StateFlow<Set<String>> = settings.settings.map { it.discoverGenres }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _genres = MutableStateFlow<List<Genre>>(emptyList())
    /** Géneros que se pueden elegir en «Tus gustos» (sin los de adultos). */
    val genres: StateFlow<List<Genre>> = _genres.asStateFlow()

    private var seed = 0
    private var job: Job? = null

    init {
        load()
        viewModelScope.launch { runCatching { repository.genres() }.onSuccess { list -> _genres.value = list.filterNot { it.adult } } }
    }

    /** Otra tanda de recomendaciones (las mismas búsquedas, más adelante en la lista). */
    fun refresh() {
        seed++
        load()
    }

    fun retry() = load()

    private fun load() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            runCatching {
                val s = settings.settings.first()
                val library = repository.observeLibrary().first()
                val scores = repository.ratings.all().mapNotNull { e ->
                    com.mangamanhwa.app.data.ratings.WorkRating(e).effective?.let { e.workId to it }
                }.toMap()
                val recent = repository.observeLastRead(10).first().map { it.entry.mangaId }
                val names = _genres.value.ifEmpty { runCatching { repository.genres() }.getOrDefault(emptyList()) }.associateBy { it.id }
                val taste = Recommender.taste(
                    library, scores, recent,
                    chosenFormats = s.discoverFormats.mapNotNull { f -> ComicKind.entries.firstOrNull { it.name == f } }.toSet(),
                    chosenGenres = s.discoverGenres.mapNotNull { names[it]?.name },
                )
                taste to repository.recommendations(taste, s.discoverDismissed.keys, seed)
            }.onSuccess { (taste, groups) ->
                _state.update { it.copy(groups = groups, loading = false, isNew = taste.isNew) }
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, error = e.toUserMessage()) }
            }
        }
    }

    /** «No me interesa»: no vuelve a salir (se puede deshacer o recuperar en «Tus gustos»). */
    fun hide(manga: Manga) {
        _state.update { s ->
            s.copy(groups = s.groups.map { g -> g.copy(items = g.items.filter { it.id != manga.id }) }.filter { it.items.isNotEmpty() }, lastHidden = manga.id to manga.title)
        }
        viewModelScope.launch { settings.setDiscoverDismissed(manga.id, manga.title) }
    }

    /** Deshace «No me interesa» (vuelve a salir donde estaba, con lo ya buscado). */
    fun unhide(id: String) {
        viewModelScope.launch {
            settings.setDiscoverDismissed(id, null)
            _state.update { it.copy(lastHidden = null) }
            load()
        }
    }

    fun clearUndo() = _state.update { it.copy(lastHidden = null) }

    /** «Tus gustos»: formatos y géneros que cuentan más (también para empezar con la Biblioteca vacía). */
    fun setTaste(formats: Set<String>, genres: Set<String>) {
        viewModelScope.launch {
            settings.setDiscoverStart(formats, genres)
            load()
        }
    }

    fun setLayout(layout: LibraryLayout) {
        viewModelScope.launch { settings.setDiscoverLayout(layout) }
    }
}
