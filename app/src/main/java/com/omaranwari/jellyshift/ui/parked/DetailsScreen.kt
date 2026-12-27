package com.omaranwari.jellyshift.ui.parked

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import java.util.UUID

private val BarHeight = 78.dp

/** A movie, a series or one episode, over a picture that fills the screen */
@Composable
fun DetailsScreen(viewModel: ParkedViewModel, itemId: UUID) {
    val details by viewModel.details.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val picks by viewModel.picks.collectAsStateWithLifecycle()
    var panel by remember(itemId) { mutableStateOf<OptionPanel?>(null) }
    // Screen readers shouldn't wander behind an open panel
    Box(if (panel == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().clearAndSetSemantics {}) {
        when (val state = details) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> Message(state.message, actionLabel = "Try again", onAction = { viewModel.loadDetails(itemId) })
            is Load.Ready -> Details(state.value, viewModel, panel) { panel = it }
        }
        IconAction(
            R.drawable.ic_back, "Back", viewModel::back,
            Modifier.safeDrawingPadding().padding(start = EdgePadding - 8.dp, top = 12.dp),
        )
    }
    val item = (details as? Load.Ready)?.value?.item
    panel?.let { open ->
        if (item == null) return@let
        BackHandler { panel = null }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) { detectTapGestures { panel = null } })
        TrackPanel(open, item, item.options(settings, picks[item.id]), settings, viewModel) { panel = null }
    }
}

@Composable
private fun Details(state: DetailsState, viewModel: ParkedViewModel, panel: OptionPanel?, onPanel: (OptionPanel) -> Unit) {
    val item = state.item
    val isSeries = item.type == ItemType.SERIES
    var expanded by rememberSaveable(item.id) { mutableStateOf(isSeries) }
    val list = rememberLazyListState()
    LaunchedEffect(expanded) { if (expanded && !isSeries) list.animateScrollToItem(1) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxWidth > maxHeight
        // On a tall screen the picture sits at the top and the title starts near the end of it
        val pictureEnd = if (wide) 0.dp else (maxWidth * 9 / 16 - BarHeight - 40.dp).coerceAtLeast(0.dp)
        Backdrop(item, wide)
        LazyColumn(
            // Starts below the back button so nothing can scroll under it
            Modifier.fillMaxSize().safeDrawingPadding().padding(top = BarHeight),
            state = list,
            contentPadding = PaddingValues(start = EdgePadding, end = EdgePadding, top = pictureEnd, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Header(item, viewModel, if (wide) Modifier.fillMaxWidth(0.62f).widthIn(max = 620.dp) else Modifier.fillMaxWidth())
                if (item.isPlayable) Options(item, viewModel, panel, onPanel)
            }
            if (isSeries) {
                seasons(state, viewModel)
            } else if (state.seasonId != null) {
                item(key = "season") { SeasonRow(state, expanded) { expanded = !expanded } }
            }
            if (expanded) episodes(state, viewModel)
        }
    }
}

@Composable
private fun Backdrop(item: MediaItem, wide: Boolean) {
    val background = MaterialTheme.colorScheme.background
    val url = item.backdropUrl ?: item.landscapeUrl ?: return
    Box(Modifier.fillMaxSize()) {
        val picture = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9)
        AsyncImage(url, null, picture, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        if (wide) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to background.copy(alpha = 0.94f), 0.4f to background.copy(alpha = 0.72f), 0.85f to Color.Transparent),
                ),
            )
        }
        Box(picture.background(Brush.verticalGradient(0f to background.copy(alpha = 0.45f), 0.3f to Color.Transparent, 0.55f to Color.Transparent, 1f to background)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(item: MediaItem, viewModel: ParkedViewModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(item.heading, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val facts = listOfNotNull(
                item.year?.toString(),
                item.runtimeMs?.takeIf { item.isPlayable }?.let(::formatMinutes),
                item.seasonCount?.let(::formatSeasons),
                item.genre,
            )
            Text(
                facts.joinToString("  ·  "),
                Modifier.weight(1f, fill = false),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.resolution?.let { ResolutionTag(it) }
        }
        if (item.type == ItemType.EPISODE) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item.episodeLabel?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) }
                // Already the big title when the show's name is missing
                if (item.seriesTitle != null) Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item.overview?.let { Overview(it, if (item.type == ItemType.MOVIE) 3 else 2) }
        item.watchedFraction?.let { WatchedSoFar(it, item.timeLeft.orEmpty()) }
        if (item.isPlayable) {
            // Ready for a rotary controller or arrow keys as soon as the page opens
            val focus = remember { FocusRequester() }
            LaunchedEffect(item.id) { focus.requestFocus() }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.resumeMs > 0) {
                    ParkedButton("Resume", { viewModel.play(item) }, Modifier.focusRequester(focus), R.drawable.ic_play)
                    ParkedButton("Start Over", { viewModel.play(item, fromStart = true) }, icon = R.drawable.ic_rewind, primary = false)
                } else {
                    ParkedButton("Play", { viewModel.play(item) }, Modifier.focusRequester(focus), R.drawable.ic_play)
                }
            }
        }
    }
}

/** Audio, subtitles and quality, so they're right before the video even starts */
@Composable
private fun Options(item: MediaItem, viewModel: ParkedViewModel, panel: OptionPanel?, onPanel: (OptionPanel) -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val picks by viewModel.picks.collectAsStateWithLifecycle()
    // Closing the panel goes back to the button that opened it
    var opened by remember { mutableStateOf<OptionPanel?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(panel) { if (panel != null) opened = panel else if (opened != null) focus.requestFocus() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VideoOptionPills(item.options(settings, picks[item.id]), settings, onPanel) {
            if (it == opened) Modifier.focusRequester(focus) else Modifier
        }
    }
}

@Composable
private fun ResolutionTag(text: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(5.dp)
    Text(
        text,
        Modifier.border(1.5.dp, color, shape).padding(horizontal = 6.dp),
        color = color,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = MaterialTheme.typography.labelMedium.fontSize * 0.85f),
        maxLines = 1,
        softWrap = false,
    )
}

/** Tap to read the rest when it doesn't fit */
@Composable
private fun Overview(text: String, lines: Int) {
    var open by rememberSaveable(text) { mutableStateOf(false) }
    var cut by remember(text) { mutableStateOf(false) }
    Text(
        text,
        if (cut || open) {
            Modifier.clip(CardShape).focusOutline(CardShape).clickable(onClickLabel = if (open) "Show less" else "Show more") { open = !open }
        } else {
            Modifier
        },
        maxLines = if (open) Int.MAX_VALUE else lines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { cut = it.hasVisualOverflow },
        style = MaterialTheme.typography.bodyLarge,
        color = Color.White.copy(alpha = 0.88f),
    )
}

@Composable
private fun WatchedSoFar(fraction: Float, left: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(262.dp).heightIn(min = 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f))) {
            Box(Modifier.fillMaxWidth(fraction).heightIn(min = 5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        }
        Text(left, style = MaterialTheme.typography.titleSmall)
    }
}

/** Opens the rest of the season this episode is in */
@Composable
private fun SeasonRow(state: DetailsState, expanded: Boolean, onClick: () -> Unit) {
    val count = (state.episodes as? Load.Ready)?.value?.size
    Row(
        Modifier.heightIn(min = TouchTarget).clip(CardShape).focusOutline(CardShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }.padding(end = 12.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_episodes), null, Modifier.size(24.dp))
        val season = when (val number = state.item.seasonNumber) {
            null -> "Episodes"
            0 -> "Specials"
            else -> "Season $number"
        }
        val episodes = count?.let { if (it == 1) "1 episode" else "$it episodes" }
        Text(listOfNotNull(season, episodes).joinToString("  ·  "), style = MaterialTheme.typography.labelLarge)
        Icon(painterResource(R.drawable.ic_chevron_down), null, Modifier.size(22.dp).rotate(if (expanded) 180f else 0f))
    }
}

private fun LazyListScope.seasons(state: DetailsState, viewModel: ParkedViewModel) {
    item(key = "seasons") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(state.seasons, key = { it.id }) { season ->
                ParkedButton(season.title, { viewModel.selectSeason(season.id) }, primary = season.id == state.seasonId, small = true)
            }
        }
    }
}

private fun LazyListScope.episodes(state: DetailsState, viewModel: ParkedViewModel) {
    when (val episodes = state.episodes) {
        null -> Unit
        Load.Loading -> item(key = "loading") { Box(Modifier.heightIn(max = 160.dp)) { LoadingBox() } }
        is Load.Failed -> item(key = "failed") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(episodes.message)
                ParkedButton("Try again", { state.seasonId?.let(viewModel::selectSeason) })
            }
        }
        is Load.Ready -> items(episodes.value, key = { it.id }) { episode ->
            EpisodeRow(episode, current = episode.id == state.item.id) { viewModel.openDetails(episode) }
        }
    }
}

@Composable
private fun EpisodeRow(episode: MediaItem, current: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(CardShape).background(colors.surfaceContainer.copy(alpha = 0.94f)).focusOutline(CardShape)
            .clickable(enabled = !current, role = Role.Button, onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(142.dp).aspectRatio(16f / 9).clip(RoundedCornerShape(8.dp))) {
            Artwork(episode.landscapeUrl, "", Modifier.fillMaxSize())
            WatchProgress(episode, Modifier.align(Alignment.BottomStart))
        }
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(episode.episodeNumber?.toString(), episode.title).joinToString(". "),
                style = MaterialTheme.typography.titleMedium,
                color = if (current) colors.primary else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            episode.timeLeft?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        }
        if (episode.played) WatchedBadge(Modifier.padding(end = 8.dp))
    }
}
