package com.omaranwari.jellyshift.ui.parked

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.playback.ExoPlayerEngine
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import com.omaranwari.jellyshift.playback.PlaybackPhase
import com.omaranwari.jellyshift.playback.PlaybackState
import com.omaranwari.jellyshift.playback.SKIP_MS
import com.omaranwari.jellyshift.playback.SUBTITLE_NONE
import com.omaranwari.jellyshift.ui.Languages
import com.omaranwari.jellyshift.ui.QualityOptions
import kotlinx.coroutines.delay

/** Shows the coordinator's current player and tells the coordinator when the surface comes and goes */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(playback: PlaybackCoordinator, modifier: Modifier = Modifier) {
    val engine by playback.engine.collectAsStateWithLifecycle()
    val state by playback.state.collectAsStateWithLifecycle()
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                (videoSurfaceView as SurfaceView).holder.addCallback(
                    object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = playback.onSurfaceAvailable()
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                        override fun surfaceDestroyed(holder: SurfaceHolder) = playback.onSurfaceLost()
                    },
                )
            }
        },
        modifier = modifier,
        update = { view ->
            view.player = (engine as? ExoPlayerEngine)?.player
            view.keepScreenOn = state.phase == PlaybackPhase.PLAYING || state.phase == PlaybackPhase.BUFFERING
        },
        onRelease = { it.player = null },
    )
}

private enum class Panel { AUDIO, SUBTITLES, QUALITY }

private val BarPadding = PaddingValues(start = EdgePadding - 8.dp, end = EdgePadding, top = 12.dp)

@Composable
fun PlayerScreen(viewModel: ParkedViewModel, video: @Composable (Modifier) -> Unit) {
    val playback = viewModel.playback
    val state by playback.state.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var activity by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(controlsVisible, activity, state.phase, panel) {
        if (controlsVisible && panel == null && state.phase == PlaybackPhase.PLAYING) {
            delay(CONTROLS_TIMEOUT_MS)
            controlsVisible = false
        }
    }
    LaunchedEffect(controlsVisible) { if (!controlsVisible) focus.requestFocus() }
    BackHandler(enabled = panel != null) { panel = null }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { event ->
                activity++
                // The first directional press only brings the controls back
                val reveal = !controlsVisible && event.key != Key.Back && event.type == KeyEventType.KeyDown
                if (reveal) controlsVisible = true
                reveal
            },
    ) {
        // Stays there for the whole session because losing the surface stops playback
        video(Modifier.fillMaxSize())
        if (!state.showsVideo) Box(Modifier.fillMaxSize().background(Color.Black))
        Box(
            Modifier.fillMaxSize().focusRequester(focus).focusable()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Show or hide controls",
                ) {
                    if (panel != null) panel = null else controlsVisible = !controlsVisible
                }
                .testTag("video"),
        )
        when (state.phase) {
            PlaybackPhase.PREPARING -> Loading(state, viewModel::back)
            PlaybackPhase.FAILED -> Failed(state, playback::retry, viewModel::back)
            PlaybackPhase.ENDED -> Ended(viewModel)
            PlaybackPhase.IDLE -> Unit
            else -> {
                if (state.phase == PlaybackPhase.BUFFERING) CircularProgressIndicator(Modifier.align(Alignment.Center).size(96.dp))
                if (controlsVisible && panel == null) Controls(state, playback, viewModel::back, onPanel = { panel = it }, onActivity = { activity++ })
                panel?.let { open ->
                    PanelBackground(state, viewModel::back)
                    TrackPanel(open, state, playback, Modifier.align(Alignment.CenterEnd)) { panel = null }
                }
            }
        }
    }
}

@Composable
private fun Loading(state: PlaybackState, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(BarPadding)) {
        TitleBar(state, onBack)
        CircularProgressIndicator(Modifier.align(Alignment.Center).size(64.dp))
    }
}

@Composable
private fun Failed(state: PlaybackState, onRetry: () -> Unit, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(BarPadding)) {
        Message(state.error?.userMessage ?: "This video couldn't be played.", actionLabel = "Retry", onAction = onRetry)
        TitleBar(state, onBack)
    }
}

@Composable
private fun Ended(viewModel: ParkedViewModel) {
    val next by viewModel.nextEpisode.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        next?.let { episode ->
            Text(listOfNotNull(episode.episodeLabel, episode.title).joinToString(" · "), style = MaterialTheme.typography.titleLarge)
            ParkedButton("Next episode", { viewModel.play(episode) }, icon = R.drawable.ic_play)
        } ?: Text("Finished", style = MaterialTheme.typography.titleLarge)
        ParkedButton("Done", viewModel::back, primary = false)
    }
}

@Composable
private fun TitleBar(state: PlaybackState, onBack: () -> Unit, modifier: Modifier = Modifier, showDetail: Boolean = true) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconAction(R.drawable.ic_back, "Exit", onBack)
        Column(Modifier.weight(1f)) {
            val item = state.item
            Text(item?.heading.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showDetail) item?.subheading?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (showDetail) ParkedBadge(Modifier.padding(start = 12.dp))
    }
}

/** Darkens the edges so white text stays readable over any picture */
@Composable
private fun EdgeShade() {
    val dark = MaterialTheme.colorScheme.background
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(0f to dark.copy(alpha = 0.85f), 0.32f to Color.Transparent, 0.5f to Color.Transparent, 0.8f to dark.copy(alpha = 0.8f), 1f to dark.copy(alpha = 0.95f)),
        ),
    )
}

/** What's left of the player next to an open panel */
@Composable
private fun PanelBackground(state: PlaybackState, onBack: () -> Unit) {
    EdgeShade()
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val free = Modifier.width((maxWidth - panelWidth(maxWidth)).coerceAtLeast(0.dp))
        if (maxWidth - panelWidth(maxWidth) < 200.dp) return@BoxWithConstraints
        TitleBar(state, onBack, free.padding(BarPadding), showDetail = false)
        state.item?.subheading?.let {
            Text(
                it,
                free.align(Alignment.BottomStart).padding(horizontal = EdgePadding, vertical = 32.dp),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Not quite half the screen, but always wide enough to read a track's name */
private fun panelWidth(screen: Dp): Dp = (screen * 0.456f).coerceIn(minOf(360.dp, screen), 520.dp)

@Composable
private fun Controls(
    state: PlaybackState,
    playback: PlaybackCoordinator,
    onBack: () -> Unit,
    onPanel: (Panel) -> Unit,
    onActivity: () -> Unit,
) {
    // Dragging just previews the position, the seek happens once when you let go
    var dragMs by remember { mutableStateOf<Float?>(null) }
    val playing = state.phase == PlaybackPhase.PLAYING || state.phase == PlaybackPhase.BUFFERING
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { playFocus.requestFocus() }
    fun act(action: () -> Unit): () -> Unit = {
        onActivity()
        action()
    }
    // Each bar only avoids its own edge, so they don't grow over the buttons between them on a short display
    val topBar = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val bottomBar = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    Box(Modifier.fillMaxSize()) {
        EdgeShade()
        TitleBar(state, onBack, Modifier.windowInsetsPadding(topBar).padding(BarPadding))
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(26.dp), Alignment.CenterVertically) {
            IconAction(
                R.drawable.ic_rewind, "Back 10 seconds", act { playback.seekBy(-SKIP_MS) },
                visible = 60.dp, iconSize = 36.dp, background = Scrim, overlay = "10",
            )
            IconAction(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) "Pause" else "Play",
                act { if (playing) playback.pause() else playback.resume() },
                Modifier.focusRequester(playFocus),
                size = 84.dp,
                visible = 76.dp,
                iconSize = 34.dp,
                background = MaterialTheme.colorScheme.primary,
                tint = MaterialTheme.colorScheme.onPrimary,
            )
            IconAction(
                R.drawable.ic_forward, "Forward 10 seconds", act { playback.seekBy(SKIP_MS) },
                visible = 60.dp, iconSize = 36.dp, background = Scrim, overlay = "10",
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(bottomBar)
                .padding(start = EdgePadding, end = EdgePadding, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val duration = state.durationMs.toFloat().coerceAtLeast(1f)
            val position = dragMs ?: state.positionMs.toFloat()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Text(formatClock(position.toLong()), style = MaterialTheme.typography.titleSmall)
                PositionSlider(
                    position,
                    duration,
                    onDrag = {
                        onActivity()
                        dragMs = it
                    },
                    onDone = {
                        dragMs?.let { playback.seekTo(it.toLong()) }
                        dragMs = null
                    },
                    Modifier.weight(1f),
                )
                Text("−${formatClock(state.durationMs - position.toLong())}", style = MaterialTheme.typography.titleSmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                val pill = Modifier.widthIn(min = TouchTarget, max = 230.dp)
                if (state.audioTracks.size > 1) {
                    val track = state.audioTracks.firstOrNull { it.index == state.selectedAudio }
                    ParkedButton(
                        Languages.name(track?.language) ?: track?.label ?: "Audio", act { onPanel(Panel.AUDIO) }, pill,
                        R.drawable.ic_audio, primary = false, iconDescription = "Audio", small = true,
                    )
                }
                if (state.subtitleTracks.isNotEmpty()) {
                    val track = state.subtitleTracks.firstOrNull { it.index == state.selectedSubtitle }
                    ParkedButton(
                        if (track == null) "Off" else Languages.name(track.language) ?: track.label, act { onPanel(Panel.SUBTITLES) }, pill,
                        R.drawable.ic_subtitles, primary = false, iconDescription = "Subtitles", small = true,
                    )
                }
                // The file's own size stops being true once there's a limit, so show the limit instead
                val quality = state.maxBitrate?.let(QualityOptions::label) ?: state.item?.resolution ?: QualityOptions.label(null)
                ParkedButton(quality, act { onPanel(Panel.QUALITY) }, pill, R.drawable.ic_quality, primary = false, iconDescription = "Quality", small = true)
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PositionSlider(position: Float, duration: Float, onDrag: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier) {
    val slider = remember(duration) { SliderState(trackRange = 0f..duration) }
    slider.value = position.coerceIn(0f, duration)
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    Slider(
        state = slider,
        onValueChange = onDrag,
        onValueChangeFinished = onDone,
        interactionSource = interaction,
        thumb = {
            Box(Modifier.size(18.dp).background(colors.primary, CircleShape).border(3.dp, if (focused) Color.White else colors.primary, CircleShape))
        },
        track = {
            Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.32f), CircleShape)) {
                Box(Modifier.fillMaxWidth(position.coerceIn(0f, duration) / duration).fillMaxHeight().background(colors.primary, CircleShape))
            }
        },
        modifier = modifier.heightIn(min = 48.dp).semantics { contentDescription = "Position" },
    )
}

private data class TrackOption(val label: String, val note: String?, val selected: Boolean, val select: () -> Unit)

@Composable
private fun TrackPanel(
    panel: Panel,
    state: PlaybackState,
    playback: PlaybackCoordinator,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
) {
    val audio = state.audioTracks.map { track ->
        TrackOption(track.label, null, track.index == state.selectedAudio) { playback.selectAudio(track.index) }
    }
    val subtitles = if (state.subtitleTracks.isEmpty()) emptyList() else listOf(
        TrackOption("Off", null, state.selectedSubtitle == null) { playback.selectSubtitle(SUBTITLE_NONE) },
    ) + state.subtitleTracks.map { track ->
        val note = when {
            track.burnedIn -> "Added by your server"
            track.simplifiedStyling -> "Simplified styling"
            else -> null
        }
        TrackOption(track.label, note, track.index == state.selectedSubtitle) { playback.selectSubtitle(track.index) }
    }
    val quality = QualityOptions.all.map { (bitrate, label) ->
        TrackOption(label, null, bitrate == state.maxBitrate) { playback.selectQuality(bitrate) }
    }
    val sections = if (panel == Panel.QUALITY) {
        listOf(state.method?.label to quality)
    } else {
        listOf("Audio" to audio, "Subtitles" to subtitles).filter { it.second.isNotEmpty() }
    }
    // Both kinds share one list, so start at the one they asked for
    val list = rememberLazyListState(if (panel == Panel.SUBTITLES && sections.size > 1) audio.size + 1 else 0)
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { initialFocus.requestFocus() }
    val end = WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
    BoxWithConstraints(modifier.fillMaxSize(), Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(panelWidth(maxWidth)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                // Taps between the rows shouldn't go through to the video and close this
                .pointerInput(Unit) { detectTapGestures {} }
                .windowInsetsPadding(end).padding(top = 14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 28.dp, end = 20.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Text(
                    if (panel == Panel.QUALITY) "Quality" else "Audio & subtitles",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconAction(R.drawable.ic_close, "Close", onClose, Modifier.focusRequester(initialFocus))
            }
            LazyColumn(state = list, contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 16.dp)) {
                sections.forEach { (title, options) ->
                    if (title != null) {
                        item(key = title) {
                            Text(
                                title,
                                Modifier.padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                    items(options) { option ->
                        OptionRow(option) {
                            onClose()
                            if (!option.selected) option.select()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(option: TrackOption, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = TouchTarget).clip(CardShape).focusOutline(CardShape).clickable(role = Role.RadioButton, onClick = onClick)
                .semantics { selected = option.selected }.padding(vertical = 6.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(option.label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                option.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (option.selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider()
    }
}

private const val CONTROLS_TIMEOUT_MS = 5_000L
