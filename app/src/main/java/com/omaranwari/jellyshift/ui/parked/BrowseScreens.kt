package com.omaranwari.jellyshift.ui.parked

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import java.util.UUID

private val ScreenPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)

@Composable
fun HomeScreen(viewModel: ParkedViewModel) {
    val home by viewModel.home.collectAsStateWithLifecycle()
    when (val state = home) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> Message(state.message, actionLabel = "Try again", onAction = viewModel::refreshHome)
        is Load.Ready -> if (state.value.isEmpty) {
            Message("Nothing here yet. Movies and shows from your server will appear here.", actionLabel = "Refresh", onAction = viewModel::refreshHome)
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                shelf("Continue watching", state.value.continueWatching) { LandscapeCard(it, { viewModel.openDetails(it) }) }
                shelf("Next up", state.value.nextUp) { LandscapeCard(it, { viewModel.openDetails(it) }) }
                shelf("New movies", state.value.recentMovies) { PosterCard(it, { viewModel.openDetails(it) }) }
                shelf("New shows", state.value.recentShows) { PosterCard(it, { viewModel.openDetails(it) }) }
            }
        }
    }
}

private fun LazyListScope.shelf(title: String, items: List<MediaItem>, card: @Composable (MediaItem) -> Unit) {
    if (items.isEmpty()) return
    item(key = title) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionTitle(title, Modifier.padding(horizontal = 20.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items, key = { it.id }) { card(it) }
            }
        }
    }
}

@Composable
fun LibraryScreen(viewModel: ParkedViewModel, type: ItemType) {
    val libraries by viewModel.libraries.collectAsStateWithLifecycle()
    val state = libraries[type] ?: LibraryState(loading = true)
    val grid = rememberLazyGridState()
    val nearEnd by remember(grid) {
        derivedStateOf {
            val info = grid.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_AHEAD
        }
    }
    LaunchedEffect(nearEnd, state.items.size, state.canLoadMore) {
        if (nearEnd && state.canLoadMore && state.items.isNotEmpty()) viewModel.loadMore(type)
    }
    val error = state.error
    when {
        state.items.isEmpty() && error != null ->
            Message(error, actionLabel = "Try again", onAction = { viewModel.loadMore(type, retry = true) })
        state.items.isEmpty() && state.loading -> LoadingBox()
        state.items.isEmpty() -> Message(if (type == ItemType.SERIES) "No shows in your libraries." else "No movies in your libraries.")
        else -> LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            Modifier.fillMaxSize(),
            state = grid,
            contentPadding = ScreenPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.items, key = { it.id }) { PosterCard(it, { viewModel.openDetails(it) }, width = null) }
            if (error != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ParkedButton("Couldn't load more. Try again", { viewModel.loadMore(type, retry = true) }, primary = false)
                }
            }
        }
    }
}

@Composable
fun SearchScreen(viewModel: ParkedViewModel) {
    val state by viewModel.search.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::search,
            placeholder = { Text("Search movies and shows") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        )
        when (val results = state.results) {
            null -> Unit
            Load.Loading -> LoadingBox()
            is Load.Failed -> Message(results.message, actionLabel = "Try again", onAction = { viewModel.search(state.query) })
            is Load.Ready -> if (results.value.isEmpty()) {
                Message("No results for “${state.query.trim()}”.")
            } else {
                LazyVerticalGrid(
                    GridCells.Adaptive(150.dp),
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(results.value, key = { it.id }) { PosterCard(it, { viewModel.openDetails(it) }, width = null) }
                }
            }
        }
    }
}

@Composable
fun DetailsScreen(viewModel: ParkedViewModel, itemId: UUID) {
    val details by viewModel.details.collectAsStateWithLifecycle()
    when (val state = details) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> Message(state.message, actionLabel = "Try again", onAction = { viewModel.loadDetails(itemId) })
        is Load.Ready -> LazyColumn(Modifier.fillMaxSize(), contentPadding = ScreenPadding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "header") { DetailsHeader(state.value.item, viewModel) }
            if (state.value.item.type == ItemType.SERIES) seasons(state.value, viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsHeader(item: MediaItem, viewModel: ParkedViewModel) {
    BoxWithConstraints {
        val sideBySide = maxWidth >= 600.dp
        val artWidth = minOf(maxWidth * 0.38f, 460.dp)
        val text: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(item.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val facts = listOfNotNull(
                    item.seriesTitle,
                    item.episodeLabel,
                    item.year?.toString(),
                    item.runtimeMs?.takeIf { item.isPlayable }?.let(::formatMinutes),
                )
                Text(facts.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (item.isPlayable) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (item.resumeMs > 0) {
                            ParkedButton("Resume at ${formatClock(item.resumeMs)}", { viewModel.play(item) }, icon = R.drawable.ic_play)
                            ParkedButton("Start over", { viewModel.play(item, fromStart = true) }, primary = false)
                        } else {
                            ParkedButton("Play", { viewModel.play(item) }, icon = R.drawable.ic_play)
                        }
                    }
                }
                item.overview?.let { Text(it, maxLines = 4, overflow = TextOverflow.Ellipsis) }
            }
        }
        val art: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier.aspectRatio(16f / 9).clip(CardShape), Alignment.BottomStart) {
                Artwork(item.landscapeUrl ?: item.posterUrl, item.title, Modifier.fillMaxSize())
                WatchProgress(item)
            }
        }
        if (sideBySide) {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                art(Modifier.width(artWidth))
                text(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                art(Modifier.fillMaxWidth())
                text(Modifier.fillMaxWidth())
            }
        }
    }
}

private fun LazyListScope.seasons(state: DetailsState, viewModel: ParkedViewModel) {
    item(key = "seasons") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(state.seasons, key = { it.id }) { season ->
                ParkedButton(season.title, { viewModel.selectSeason(season.id) }, primary = season.id == state.seasonId)
            }
        }
    }
    when (val episodes = state.episodes) {
        null -> Unit
        Load.Loading -> item(key = "loading") { Box(Modifier.heightIn(max = 160.dp)) { LoadingBox() } }
        is Load.Failed -> item(key = "failed") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(episodes.message)
                ParkedButton("Try again", { state.seasonId?.let(viewModel::selectSeason) })
            }
        }
        is Load.Ready -> items(episodes.value, key = { it.id }) { EpisodeRow(it) { viewModel.openDetails(it) } }
    }
}

@Composable
private fun EpisodeRow(episode: MediaItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer)
            .focusOutline(CardShape).clickable(role = Role.Button, onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(160.dp).aspectRatio(16f / 9).clip(CardShape), Alignment.BottomStart) {
            Artwork(episode.landscapeUrl, "", Modifier.fillMaxSize())
            WatchProgress(episode)
        }
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(episode.episodeNumber?.toString(), episode.title).joinToString(". "),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            episode.timeLeft?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (episode.played) WatchedBadge()
    }
}

private const val LOAD_AHEAD = 12
