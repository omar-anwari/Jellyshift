package com.omaranwari.jellyshift.ui.parked

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.PlayerOption
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.playback.AudioTrack
import com.omaranwari.jellyshift.playback.DeliveryMethod
import com.omaranwari.jellyshift.playback.PlaybackState
import com.omaranwari.jellyshift.playback.SUBTITLE_NONE
import com.omaranwari.jellyshift.playback.StreamRequest
import com.omaranwari.jellyshift.playback.SubtitleTrack
import com.omaranwari.jellyshift.playback.TrackPreferences
import com.omaranwari.jellyshift.ui.Languages
import com.omaranwari.jellyshift.ui.QualityOptions

/** What they chose for one video, null is whatever would play anyway */
data class Picks(val audio: Int? = null, val subtitle: Int? = null, val maxBitrate: Int? = null)

/** What can be changed about a video, it's the same before it starts and while it plays */
data class VideoOptions(
    val audioTracks: List<AudioTrack>,
    val subtitleTracks: List<SubtitleTrack>,
    val selectedAudio: Int?,
    /** Null when they're off */
    val selectedSubtitle: Int?,
    val maxBitrate: Int?,
    val resolution: String?,
    /** Only known once the server has picked a stream */
    val method: DeliveryMethod? = null,
)

val PlaybackState.options: VideoOptions
    get() = VideoOptions(audioTracks, subtitleTracks, selectedAudio, selectedSubtitle, maxBitrate, item?.resolution, method)

/** Works out what's going to play before it starts, in the same order the player goes by */
fun MediaItem.options(settings: Settings, picks: Picks?): VideoOptions {
    val chosen = TrackPreferences.choose(StreamRequest(this, 0, picks?.audio, picks?.subtitle), settings)
    val audio = (chosen.audioIndex ?: defaultAudio)?.takeIf { index -> audioStreams.any { it.index == index } }
    val subtitle = chosen.subtitleIndex ?: defaultSubtitle
    return VideoOptions(
        audioTracks = audioStreams.map { AudioTrack(it.index, it.label, it.language) },
        subtitleTracks = subtitleStreams.map { SubtitleTrack(it.index, it.label, it.language) },
        selectedAudio = audio ?: audioStreams.firstOrNull()?.index,
        selectedSubtitle = subtitle?.takeIf { index -> subtitleStreams.any { it.index == index } },
        maxBitrate = picks?.maxBitrate,
        resolution = resolution,
    )
}

/** Leaves the tracks to the server until one gets picked, then asks for exactly what the page showed */
fun MediaItem.streamRequest(startPositionMs: Long, settings: Settings, picks: Picks?): StreamRequest {
    val request = StreamRequest(this, startPositionMs, picks?.audio, picks?.subtitle, maxBitrate = picks?.maxBitrate)
    // The defaults are only there once the full item is loaded
    if (mediaSourceId == null || (picks?.audio == null && picks?.subtitle == null)) return request
    val shown = options(settings, picks)
    return request.copy(audioIndex = shown.selectedAudio, subtitleIndex = shown.selectedSubtitle ?: SUBTITLE_NONE)
}

enum class OptionPanel { AUDIO, SUBTITLES, QUALITY }

/** A button for each thing that can be changed, each one says what it's set to */
@Composable
fun VideoOptionPills(
    options: VideoOptions,
    settings: Settings,
    onOpen: (OptionPanel) -> Unit,
    modifier: (OptionPanel) -> Modifier = { Modifier },
) {
    @Composable
    fun Pill(panel: OptionPanel, icon: Int, name: String, value: String) = ParkedButton(
        value, { onOpen(panel) }, modifier(panel).widthIn(min = TouchTarget, max = 230.dp), icon,
        primary = false, iconDescription = name, small = true,
    )
    if (options.audioTracks.size > 1 && settings.shows(PlayerOption.AUDIO)) {
        val track = options.audioTracks.firstOrNull { it.index == options.selectedAudio }
        Pill(OptionPanel.AUDIO, R.drawable.ic_audio, "Audio", Languages.name(track?.language) ?: track?.label ?: "Audio")
    }
    if (options.subtitleTracks.isNotEmpty() && settings.shows(PlayerOption.SUBTITLES)) {
        val track = options.subtitleTracks.firstOrNull { it.index == options.selectedSubtitle }
        Pill(OptionPanel.SUBTITLES, R.drawable.ic_subtitles, "Subtitles", if (track == null) "Off" else Languages.name(track.language) ?: track.label)
    }
    if (settings.shows(PlayerOption.QUALITY)) {
        // The file's own size stops being true once there's a limit, so show the limit instead
        val quality = options.maxBitrate?.let(QualityOptions::label) ?: options.resolution ?: QualityOptions.label(null)
        Pill(OptionPanel.QUALITY, R.drawable.ic_quality, "Quality", quality)
    }
}

/** Not quite half the screen, but always wide enough to read a track's name */
fun panelWidth(screen: Dp): Dp = (screen * 0.456f).coerceIn(minOf(360.dp, screen), 520.dp)

private data class TrackOption(val label: String, val note: String?, val selected: Boolean, val select: () -> Unit)

/** Slides over the end of the screen, over the video or over the page of [item] */
@Composable
fun TrackPanel(
    panel: OptionPanel,
    item: MediaItem,
    options: VideoOptions,
    settings: Settings,
    viewModel: ParkedViewModel,
    onClose: () -> Unit,
) {
    val audio = options.audioTracks.map { track ->
        TrackOption(track.label, null, track.index == options.selectedAudio) { viewModel.pickAudio(item, track.index) }
    }
    val subtitles = if (options.subtitleTracks.isEmpty()) emptyList() else listOf(
        TrackOption("Off", null, options.selectedSubtitle == null) { viewModel.pickSubtitle(item, SUBTITLE_NONE) },
    ) + options.subtitleTracks.map { track ->
        val note = when {
            track.burnedIn -> "Added by your server"
            track.simplifiedStyling -> "Simplified styling"
            else -> null
        }
        TrackOption(track.label, note, track.index == options.selectedSubtitle) { viewModel.pickSubtitle(item, track.index) }
    }
    val quality = QualityOptions.all.map { (bitrate, label) ->
        TrackOption(label, null, bitrate == options.maxBitrate) { viewModel.pickQuality(item, bitrate) }
    }
    val sections = if (panel == OptionPanel.QUALITY) {
        listOf(options.method?.label to quality)
    } else {
        listOfNotNull(
            ("Audio" to audio).takeIf { settings.shows(PlayerOption.AUDIO) },
            ("Subtitles" to subtitles).takeIf { settings.shows(PlayerOption.SUBTITLES) },
        ).filter { it.second.isNotEmpty() }
    }
    // Both kinds share one list, so start at the one they asked for
    val list = rememberLazyListState(if (panel == OptionPanel.SUBTITLES && sections.size > 1) audio.size + 1 else 0)
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { initialFocus.requestFocus() }
    val end = WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.CenterEnd) {
        Column(
            Modifier.fillMaxHeight().width(panelWidth(maxWidth)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                // Taps between the rows shouldn't go through to what's behind and close this
                .pointerInput(Unit) { detectTapGestures {} }
                // Arrow keys and rotary controllers stay in here until it's closed
                .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
                .windowInsetsPadding(end).padding(top = 14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 28.dp, end = 20.dp),
                Arrangement.SpaceBetween,
                Alignment.CenterVertically,
            ) {
                Text(
                    if (panel == OptionPanel.QUALITY) "Quality" else "Audio & subtitles",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                IconAction(R.drawable.ic_close, "Close", onClose, Modifier.focusRequester(initialFocus))
            }
            LazyColumn(state = list, contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 16.dp)) {
                sections.forEach { (title, rows) ->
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
                    items(rows) { option ->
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
