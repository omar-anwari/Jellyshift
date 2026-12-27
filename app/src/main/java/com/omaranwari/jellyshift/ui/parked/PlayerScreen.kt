package com.omaranwari.jellyshift.ui.parked

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import com.omaranwari.jellyshift.playback.SUBTITLE_NONE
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
                panel?.let { TrackPanel(it, state, playback, Modifier.align(Alignment.CenterEnd)) { panel = null } }
            }
        }
    }
}

@Composable
private fun Loading(state: PlaybackState, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        TitleBar(state, onBack)
        CircularProgressIndicator(Modifier.align(Alignment.Center).size(64.dp))
    }
}

@Composable
private fun Failed(state: PlaybackState, onRetry: () -> Unit, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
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
private fun TitleBar(state: PlaybackState, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        IconAction(R.drawable.ic_back, "Exit", onBack)
        Column(Modifier.weight(1f)) {
            val item = state.item
            Text(item?.seriesTitle ?: item?.title.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item?.seriesTitle != null) {
                Text(
                    listOfNotNull(item.episodeLabel, item.title).joinToString(" · "),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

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
        Box(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).windowInsetsPadding(topBar).padding(12.dp)) {
            TitleBar(state, onBack)
        }
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(36.dp), Alignment.CenterVertically) {
            val plate = Modifier.background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.extraLarge)
            IconAction(R.drawable.ic_rewind, "Back 10 seconds", act { playback.seekBy(-SKIP_MS) }, plate, 80.dp)
            IconAction(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) "Pause" else "Play",
                act { if (playing) playback.pause() else playback.resume() },
                plate.focusRequester(playFocus),
                96.dp,
            )
            IconAction(R.drawable.ic_forward, "Forward 10 seconds", act { playback.seekBy(SKIP_MS) }, plate, 80.dp)
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.6f))
                .windowInsetsPadding(bottomBar).padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            val duration = state.durationMs.toFloat().coerceAtLeast(1f)
            val position = dragMs ?: state.positionMs.toFloat()
            Slider(
                value = position.coerceIn(0f, duration),
                onValueChange = {
                    onActivity()
                    dragMs = it
                },
                onValueChangeFinished = {
                    dragMs?.let { playback.seekTo(it.toLong()) }
                    dragMs = null
                },
                valueRange = 0f..duration,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "Position" },
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(
                    "${formatClock(position.toLong())}  /  -${formatClock(state.durationMs - position.toLong())}",
                    Modifier.weight(1f),
                    maxLines = 1,
                )
                if (state.audioTracks.size > 1) IconAction(R.drawable.ic_audio, "Audio", act { onPanel(Panel.AUDIO) })
                if (state.subtitleTracks.isNotEmpty()) IconAction(R.drawable.ic_subtitles, "Subtitles", act { onPanel(Panel.SUBTITLES) })
                IconAction(R.drawable.ic_quality, "Quality", act { onPanel(Panel.QUALITY) })
            }
        }
    }
}

@Composable
private fun TrackPanel(
    panel: Panel,
    state: PlaybackState,
    playback: PlaybackCoordinator,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
) {
    data class Option(val label: String, val note: String?, val selected: Boolean, val select: () -> Unit)

    val options = when (panel) {
        Panel.AUDIO -> state.audioTracks.map { track ->
            Option(track.label, null, track.index == state.selectedAudio) { playback.selectAudio(track.index) }
        }
        Panel.SUBTITLES -> listOf(
            Option("Off", null, state.selectedSubtitle == null) { playback.selectSubtitle(SUBTITLE_NONE) },
        ) + state.subtitleTracks.map { track ->
            val note = when {
                track.burnedIn -> "Added by your server"
                track.simplifiedStyling -> "Simplified styling"
                else -> null
            }
            Option(track.label, note, track.index == state.selectedSubtitle) { playback.selectSubtitle(track.index) }
        }
        Panel.QUALITY -> QualityOptions.all.map { (bitrate, label) ->
            Option(label, null, bitrate == state.maxBitrate) { playback.selectQuality(bitrate) }
        }
    }
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { initialFocus.requestFocus() }
    Column(
        modifier.fillMaxHeight().widthIn(max = 460.dp).fillMaxWidth(0.6f)
            .background(MaterialTheme.colorScheme.surfaceContainer).safeDrawingPadding().padding(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(
                when (panel) {
                    Panel.AUDIO -> "Audio"
                    Panel.SUBTITLES -> "Subtitles"
                    Panel.QUALITY -> "Quality"
                },
                style = MaterialTheme.typography.titleLarge,
            )
            IconAction(R.drawable.ic_back, "Close", onClose, Modifier.focusRequester(initialFocus))
        }
        if (panel == Panel.QUALITY) state.method?.let { Text(it.label, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        LazyColumn {
            items(options) { option ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TouchTarget).clip(CardShape).focusOutline(CardShape)
                        .clickable(role = Role.RadioButton) {
                            onClose()
                            if (!option.selected) option.select()
                        }
                        .semantics { selected = option.selected }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    Arrangement.spacedBy(12.dp),
                    Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(option.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        option.note?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    if (option.selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private const val CONTROLS_TIMEOUT_MS = 5_000L
private const val SKIP_MS = 10_000L
