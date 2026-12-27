package com.omaranwari.jellyshift.ui.parked

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.core.Picture
import com.omaranwari.jellyshift.core.PlayerOption
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.playback.ExoPlayerEngine
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import com.omaranwari.jellyshift.playback.PlaybackPhase
import com.omaranwari.jellyshift.playback.PlaybackState
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** How the video fits the screen, picked on the phone */
val LocalPicture = staticCompositionLocalOf { Picture.WHOLE }

/** Shows the coordinator's current player and tells the coordinator when the surface comes and goes */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(playback: PlaybackCoordinator, modifier: Modifier = Modifier) {
    val engine by playback.engine.collectAsStateWithLifecycle()
    val state by playback.state.collectAsStateWithLifecycle()
    val picture = LocalPicture.current
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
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
            view.resizeMode = when (picture) {
                Picture.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                Picture.WHOLE -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                Picture.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
            view.player = (engine as? ExoPlayerEngine)?.player
            view.keepScreenOn = state.phase == PlaybackPhase.PLAYING || state.phase == PlaybackPhase.BUFFERING
        },
        onRelease = { it.player = null },
    )
}

private val BarPadding = PaddingValues(start = EdgePadding - 8.dp, end = EdgePadding, top = 12.dp)

@Composable
fun PlayerScreen(viewModel: ParkedViewModel, video: @Composable (Modifier) -> Unit) {
    val playback = viewModel.playback
    val state by playback.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<OptionPanel?>(null) }
    var activity by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(controlsVisible, activity, state.phase, panel, settings.controlsSeconds) {
        val stays = settings.controlsSeconds == Settings.CONTROLS_STAY
        if (!stays && controlsVisible && panel == null && state.phase == PlaybackPhase.PLAYING) {
            delay(settings.controlsSeconds.seconds)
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
            PlaybackPhase.ENDED -> Ended(viewModel, settings.shows(PlayerOption.NEXT_EPISODE))
            PlaybackPhase.IDLE -> Unit
            else -> {
                if (state.phase == PlaybackPhase.BUFFERING) CircularProgressIndicator(Modifier.align(Alignment.Center).size(96.dp))
                if (controlsVisible && panel == null) Controls(state, settings, playback, viewModel::back, onPanel = { panel = it }, onActivity = { activity++ })
                panel?.let { open ->
                    PanelBackground(state, settings.shows(PlayerOption.TITLE), viewModel::back)
                    state.item?.let { TrackPanel(open, it, state.options, settings, viewModel) { panel = null } }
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
private fun Ended(viewModel: ParkedViewModel, offerNext: Boolean) {
    val next by viewModel.nextEpisode.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        next?.takeIf { offerNext }?.let { episode ->
            Text(listOfNotNull(episode.episodeLabel, episode.title).joinToString(" · "), style = MaterialTheme.typography.titleLarge)
            ParkedButton("Next episode", { viewModel.play(episode) }, icon = R.drawable.ic_play)
        } ?: Text("Finished", style = MaterialTheme.typography.titleLarge)
        ParkedButton("Done", viewModel::back, primary = false)
    }
}

@Composable
private fun TitleBar(
    state: PlaybackState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
    showDetail: Boolean = true,
) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        IconAction(R.drawable.ic_back, "Exit", onBack)
        val item = state.item
        if (item != null && showTitle) {
            Column(Modifier.weight(1f)) {
                Text(item.heading, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val detail = item.subheading.takeIf { showDetail }
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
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
private fun PanelBackground(state: PlaybackState, showTitle: Boolean, onBack: () -> Unit) {
    EdgeShade()
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val free = Modifier.width((maxWidth - panelWidth(maxWidth)).coerceAtLeast(0.dp))
        if (maxWidth - panelWidth(maxWidth) < 200.dp) return@BoxWithConstraints
        TitleBar(state, onBack, free.padding(BarPadding), showTitle, showDetail = false)
        state.item?.subheading?.takeIf { showTitle }?.let {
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

@Composable
private fun Controls(
    state: PlaybackState,
    settings: Settings,
    playback: PlaybackCoordinator,
    onBack: () -> Unit,
    onPanel: (OptionPanel) -> Unit,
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
        TitleBar(state, onBack, Modifier.windowInsetsPadding(topBar).padding(BarPadding), settings.shows(PlayerOption.TITLE))
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(26.dp), Alignment.CenterVertically) {
            if (settings.shows(PlayerOption.SKIP)) {
                IconAction(
                    R.drawable.ic_rewind, "Back ${settings.skipSeconds} seconds", act { playback.seekBy(-settings.skipMs) },
                    visible = 60.dp, iconSize = 36.dp, background = Scrim, overlay = "${settings.skipSeconds}",
                )
            }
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
            if (settings.shows(PlayerOption.SKIP)) {
                IconAction(
                    R.drawable.ic_forward, "Forward ${settings.skipSeconds} seconds", act { playback.seekBy(settings.skipMs) },
                    visible = 60.dp, iconSize = 36.dp, background = Scrim, overlay = "${settings.skipSeconds}",
                )
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(bottomBar)
                .padding(start = EdgePadding, end = EdgePadding, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val duration = state.durationMs.toFloat().coerceAtLeast(1f)
            val position = dragMs ?: state.positionMs.toFloat()
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                val showTime = settings.shows(PlayerOption.TIME)
                if (showTime) Text(formatClock(position.toLong()), style = MaterialTheme.typography.titleSmall)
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
                if (showTime) Text("−${formatClock(state.durationMs - position.toLong())}", style = MaterialTheme.typography.titleSmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                VideoOptionPills(state.options, settings, { onPanel(it) })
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
