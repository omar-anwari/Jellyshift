package com.omaranwari.jellyshift.ui.parked

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.catalog.CatalogRepository
import com.omaranwari.jellyshift.catalog.HomeContent
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.LibrarySort
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.HomeRow
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.asAppError
import com.omaranwari.jellyshift.core.catching
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import com.omaranwari.jellyshift.playback.PlaybackPhase
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Screen {
    enum class Tab : Screen { HOME, MOVIES, SHOWS, SEARCH }
    data class Details(val itemId: UUID) : Screen
    data object Player : Screen

    /** Everything in one row of Home */
    data class Shelf(val row: HomeRow) : Screen
}

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class LibraryState(
    val sort: LibrarySort = LibrarySort.TITLE,
    val items: List<MediaItem> = emptyList(),
    val total: Int? = null,
    val loading: Boolean = false,
    val error: String? = null,
) {
    val canLoadMore: Boolean get() = !loading && error == null && (total == null || items.size < total)
}

data class SearchState(val query: String = "", val results: Load<List<MediaItem>>? = null)

data class DetailsState(
    val item: MediaItem,
    val seasons: List<MediaItem> = emptyList(),
    /** The season in [episodes], for an episode it's the one it belongs to */
    val seasonId: UUID? = null,
    val episodes: Load<List<MediaItem>>? = null,
)

/** Navigation and data for the parked screen, playback itself belongs to [playback] */
class ParkedViewModel(
    private val catalog: CatalogRepository,
    val playback: PlaybackCoordinator,
    val session: StateFlow<SessionState>,
    /** Changed on the phone, the screen here follows right away */
    val settings: StateFlow<Settings>,
) : ViewModel() {
    private val _backStack = MutableStateFlow<List<Screen>>(listOf(Screen.Tab.HOME))
    val backStack: StateFlow<List<Screen>> = _backStack.asStateFlow()

    private val _home = MutableStateFlow<Load<HomeContent>>(Load.Loading)
    val home: StateFlow<Load<HomeContent>> = _home.asStateFlow()

    private val _libraries = MutableStateFlow<Map<ItemType, LibraryState>>(emptyMap())
    val libraries: StateFlow<Map<ItemType, LibraryState>> = _libraries.asStateFlow()

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val _details = MutableStateFlow<Load<DetailsState>>(Load.Loading)
    val details: StateFlow<Load<DetailsState>> = _details.asStateFlow()

    private val _nextEpisode = MutableStateFlow<MediaItem?>(null)

    /** Offered when an episode ends, never starts by itself */
    val nextEpisode: StateFlow<MediaItem?> = _nextEpisode.asStateFlow()

    private val _picks = MutableStateFlow<Map<UUID, Picks>>(emptyMap())

    /** What they picked for each video, on its page or while it played, kept until the app closes */
    val picks: StateFlow<Map<UUID, Picks>> = _picks.asStateFlow()

    /** The last season opened for each series, so Back from an episode goes back to it */
    private val openSeasons = mutableMapOf<UUID, UUID>()

    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var detailsJob: Job? = null
    private var episodesJob: Job? = null

    init {
        viewModelScope.launch {
            session.map { (it as? SessionState.SignedIn)?.session }.distinctUntilChanged().collect { reset(it != null) }
        }
        viewModelScope.launch {
            playback.state.map { it.phase }.distinctUntilChanged().collect { phase ->
                when (phase) {
                    // The user stopped playback or we lost access, so leave the player and never go back to it
                    PlaybackPhase.IDLE -> if (_backStack.value.last() == Screen.Player) back()
                    PlaybackPhase.ENDED -> loadNextEpisode()
                    else -> Unit
                }
            }
        }
    }

    /** Drops everything that belongs to the last user */
    private fun reset(signedIn: Boolean) {
        listOf(homeJob, searchJob, detailsJob, episodesJob).forEach { it?.cancel() }
        _backStack.value = listOf(Screen.Tab.HOME)
        _home.value = Load.Loading
        _libraries.value = emptyMap()
        _search.value = SearchState()
        _details.value = Load.Loading
        openSeasons.clear()
        _picks.value = emptyMap()
        if (signedIn) refreshHome()
    }

    // region Navigation

    fun openTab(tab: Screen.Tab) {
        // Home stays underneath, so Back always goes to Home before leaving the app
        _backStack.value = if (tab == Screen.Tab.HOME) listOf(tab) else listOf(Screen.Tab.HOME, tab)
        when (tab) {
            Screen.Tab.HOME -> refreshHome()
            Screen.Tab.MOVIES -> loadMoreIfEmpty(ItemType.MOVIE)
            Screen.Tab.SHOWS -> loadMoreIfEmpty(ItemType.SERIES)
            Screen.Tab.SEARCH -> Unit
        }
    }

    fun openShelf(row: HomeRow) = _backStack.update { it + Screen.Shelf(row) }

    fun openDetails(item: MediaItem) {
        _backStack.update { it + Screen.Details(item.id) }
        loadDetails(item.id)
    }

    fun back() {
        val stack = _backStack.value
        if (stack.size <= 1) return
        if (stack.last() == Screen.Player) playback.exit()
        // Exiting playback might've already popped the player
        if (_backStack.value.size == stack.size) _backStack.value = stack.dropLast(1)
        when (val screen = _backStack.value.last()) {
            Screen.Tab.HOME, is Screen.Shelf -> refreshHome()
            is Screen.Details -> loadDetails(screen.itemId)
            else -> Unit
        }
    }

    // endregion

    fun play(item: MediaItem, fromStart: Boolean = false) {
        _nextEpisode.value = null
        playback.play(item.streamRequest(if (fromStart) 0 else item.resumeMs, settings.value, _picks.value[item.id]))
        // A blocked request leaves the coordinator idle, so there's nothing to show
        if (playback.state.value.isActive && _backStack.value.last() != Screen.Player) {
            _backStack.update { it + Screen.Player }
        }
    }

    fun pickAudio(item: MediaItem, index: Int) = pick(item, { it.copy(audio = index) }) { playback.selectAudio(index) }

    /** Pass [com.omaranwari.jellyshift.playback.SUBTITLE_NONE] to turn subtitles off */
    fun pickSubtitle(item: MediaItem, index: Int) = pick(item, { it.copy(subtitle = index) }) { playback.selectSubtitle(index) }

    fun pickQuality(item: MediaItem, maxBitrate: Int?) = pick(item, { it.copy(maxBitrate = maxBitrate) }) { playback.selectQuality(maxBitrate) }

    /** Remembers it, and also switches right away if that video is playing */
    private fun pick(item: MediaItem, change: (Picks) -> Picks, switch: () -> Unit) {
        _picks.update { it + (item.id to change(it[item.id] ?: Picks())) }
        if (playback.state.value.run { isActive && this.item?.id == item.id }) switch()
    }

    private fun loadNextEpisode() {
        val ended = playback.state.value.item ?: return
        viewModelScope.launch {
            val next = catching { catalog.nextEpisode(ended) }.getOrNull()
            if (playback.state.value.item?.id == ended.id) _nextEpisode.value = next
        }
    }

    fun refreshHome() {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            // Keep showing what's there while it refreshes
            if (_home.value !is Load.Ready) _home.value = Load.Loading
            catching { catalog.home() }.fold(
                onSuccess = { _home.value = Load.Ready(it) },
                onFailure = { _home.value = Load.Failed(it.asAppError.userMessage) },
            )
        }
    }

    private fun loadMoreIfEmpty(type: ItemType) {
        if (_libraries.value[type]?.items.isNullOrEmpty()) loadMore(type, retry = true)
    }

    fun sortLibrary(type: ItemType, sort: LibrarySort) {
        if (_libraries.value[type]?.sort == sort) return
        // A page that's still loading for the old order gets ignored since the state isn't the same one anymore
        _libraries.update { it + (type to LibraryState(sort)) }
        loadMore(type)
    }

    fun loadMore(type: ItemType, retry: Boolean = false) {
        val current = _libraries.value[type] ?: LibraryState()
        if (current.loading || (!retry && !current.canLoadMore)) return
        val loading = current.copy(loading = true, error = null)
        _libraries.update { it + (type to loading) }
        viewModelScope.launch {
            val next = catching { catalog.library(type, current.sort, current.items.size, PAGE_SIZE) }.fold(
                onSuccess = { page ->
                    // An empty page means the library got smaller while paging
                    val total = if (page.items.isEmpty()) current.items.size else page.total
                    LibraryState(current.sort, (current.items + page.items).distinctBy { it.id }, total)
                },
                onFailure = { current.copy(error = it.asAppError.userMessage) },
            )
            // Ignore a page that comes in after the user changed
            _libraries.update { if (it[type] === loading) it + (type to next) else it }
        }
    }

    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _search.value = SearchState(query)
            return
        }
        _search.update { it.copy(query = query) }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            _search.update { it.copy(results = Load.Loading) }
            val results = catching { catalog.search(query.trim()) }.toLoad()
            _search.update { it.copy(results = results) }
        }
    }

    fun loadDetails(itemId: UUID) {
        detailsJob?.cancel()
        episodesJob?.cancel()
        val shown = (_details.value as? Load.Ready)?.value?.takeIf { it.item.id == itemId }
        if (shown == null) _details.value = Load.Loading
        detailsJob = viewModelScope.launch {
            catching {
                val item = catalog.item(itemId)
                val seasons = if (item.type == ItemType.SERIES) catalog.seasons(itemId) else emptyList()
                // Open the season they're watching, so the first one with something left, if not just the first one
                val season = item.seasonId
                    ?: openSeasons[itemId]?.takeIf { id -> seasons.any { it.id == id } }
                    ?: (seasons.firstOrNull { !it.played } ?: seasons.firstOrNull())?.id
                DetailsState(item, seasons, season, shown?.episodes)
            }.fold(
                onSuccess = { state ->
                    _details.value = Load.Ready(state)
                    state.seasonId?.let(::selectSeason)
                },
                onFailure = { _details.value = Load.Failed(it.asAppError.userMessage) },
            )
        }
    }

    fun selectSeason(seasonId: UUID) {
        val shown = (_details.value as? Load.Ready)?.value ?: return
        val itemId = shown.item.id
        val seriesId = if (shown.item.type == ItemType.EPISODE) shown.item.seriesId ?: return else itemId
        if (seriesId == itemId) openSeasons[itemId] = seasonId
        episodesJob?.cancel()
        val keep = shown.episodes.takeIf { shown.seasonId == seasonId && it is Load.Ready }
        updateDetails(itemId) { it.copy(seasonId = seasonId, episodes = keep ?: Load.Loading) }
        episodesJob = viewModelScope.launch {
            val episodes = catching { catalog.episodes(seriesId, seasonId) }.toLoad()
            updateDetails(itemId) { it.copy(episodes = episodes) }
        }
    }

    private fun updateDetails(itemId: UUID, transform: (DetailsState) -> DetailsState) = _details.update {
        if (it is Load.Ready && it.value.item.id == itemId) Load.Ready(transform(it.value)) else it
    }

    private fun <T> Result<T>.toLoad(): Load<T> =
        fold({ Load.Ready(it) }, { Load.Failed(it.asAppError.userMessage) })

    private companion object {
        const val PAGE_SIZE = 60
        const val SEARCH_DEBOUNCE_MS = 350L
    }
}
