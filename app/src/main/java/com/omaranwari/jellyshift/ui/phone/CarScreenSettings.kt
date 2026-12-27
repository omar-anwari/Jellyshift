package com.omaranwari.jellyshift.ui.phone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.core.HomeRow
import com.omaranwari.jellyshift.core.PlayerOption
import com.omaranwari.jellyshift.core.Settings

internal fun secondsLabel(seconds: Int): String =
    if (seconds == Settings.CONTROLS_STAY) "Stay until I tap" else "$seconds seconds"

internal val SkipLengths = listOf(5, 10, 15, 30).map { it to secondsLabel(it) }
internal val HideTimes = listOf(3, 5, 10, 15, Settings.CONTROLS_STAY).map { it to secondsLabel(it) }

internal fun rowsSummary(settings: Settings): String =
    settings.homeRows.joinToString { it.title }.ifEmpty { "None" }

internal fun controlsSummary(settings: Settings): String = when (val hidden = settings.hiddenOptions.size) {
    0 -> "Everything shown"
    PlayerOption.entries.size -> "Only play and the position bar"
    else -> "$hidden hidden"
}

private val Defaults = Settings()

/** Turn rows on and off and move them around, every change is saved right away */
@Composable
internal fun HomeRowsPage(settings: Settings, onBack: () -> Unit, onUpdate: ((Settings) -> Settings) -> Unit) {
    val isDefault = settings.rowOrder == Defaults.rowOrder && settings.hiddenRows.isEmpty()
    Page("Home rows", onBack, bottom = {
        ResetButton(!isDefault) { onUpdate { it.copy(rowOrder = Defaults.rowOrder, hiddenRows = emptySet()) } }
    }) {
        Muted("Pick what shows on the car's Home screen, and in what order. Rows with nothing in them stay hidden.", Modifier.padding(vertical = 12.dp))
        Group {
            settings.rowOrder.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(row.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    MoveButton("Move ${row.title} up", 180f, index > 0) { onUpdate { it.move(row, -1) } }
                    MoveButton("Move ${row.title} down", 0f, index < settings.rowOrder.lastIndex) { onUpdate { it.move(row, 1) } }
                    Switch(
                        row !in settings.hiddenRows,
                        { on -> onUpdate { it.copy(hiddenRows = if (on) it.hiddenRows - row else it.hiddenRows + row) } },
                        Modifier.padding(start = 10.dp).semantics { contentDescription = "Show ${row.title}" },
                    )
                }
            }
        }
    }
}

private fun Settings.move(row: HomeRow, by: Int): Settings {
    val from = rowOrder.indexOf(row)
    val to = (from + by).coerceIn(rowOrder.indices)
    return copy(rowOrder = rowOrder.toMutableList().apply { add(to, removeAt(from)) })
}

@Composable
private fun MoveButton(description: String, rotation: Float, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, enabled = enabled) {
        Icon(painterResource(R.drawable.ic_chevron_down), description, Modifier.size(22.dp).rotate(rotation))
    }
}

/** What shows on top of a video, with a small picture of how it'll look */
@Composable
internal fun VideoControlsPage(
    settings: Settings,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    onHide: () -> Unit,
    onPicture: () -> Unit,
    onUpdate: ((Settings) -> Settings) -> Unit,
) {
    val isDefault = settings.hiddenOptions.isEmpty() && settings.skipSeconds == Defaults.skipSeconds &&
        settings.controlsSeconds == Defaults.controlsSeconds && settings.picture == Defaults.picture
    Page("Video controls", onBack, bottom = {
        ResetButton(!isDefault) {
            onUpdate {
                it.copy(
                    hiddenOptions = emptySet(),
                    skipSeconds = Defaults.skipSeconds,
                    controlsSeconds = Defaults.controlsSeconds,
                    picture = Defaults.picture,
                )
            }
        }
    }) {
        ControlsPreview(settings)
        Muted("Audio, subtitles and quality also show before you press Play.", Modifier.padding(vertical = 12.dp))
        Group {
            PlayerOption.entries.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider()
                ToggleRow(option.icon, option.title, option.detail, settings.shows(option)) { on ->
                    onUpdate { it.copy(hiddenOptions = if (on) it.hiddenOptions - option else it.hiddenOptions + option) }
                }
            }
        }
        Group {
            SettingRow(R.drawable.ic_forward, "Skip length", secondsLabel(settings.skipSeconds), true, onClick = onSkip)
            HorizontalDivider()
            SettingRow(R.drawable.ic_timer, "Hide controls", secondsLabel(settings.controlsSeconds), true, onClick = onHide)
            HorizontalDivider()
            SettingRow(R.drawable.ic_tv, "Picture", settings.picture.label, true, onClick = onPicture)
        }
    }
}

private val PlayerOption.icon: Int
    get() = when (this) {
        PlayerOption.TITLE -> R.drawable.ic_text_size
        PlayerOption.SKIP -> R.drawable.ic_forward
        PlayerOption.TIME -> R.drawable.ic_time
        PlayerOption.AUDIO -> R.drawable.ic_audio
        PlayerOption.SUBTITLES -> R.drawable.ic_subtitles
        PlayerOption.QUALITY -> R.drawable.ic_quality
        PlayerOption.NEXT_EPISODE -> R.drawable.ic_next
    }

private val PlayerOption.detail: String?
    get() = when (this) {
        PlayerOption.AUDIO -> "Only shows when a video has more than one."
        PlayerOption.SUBTITLES -> "Only shows when a video has them."
        PlayerOption.NEXT_EPISODE -> "A button when an episode ends. It never starts by itself."
        else -> null
    }

@Composable
private fun ResetButton(enabled: Boolean, onClick: () -> Unit) =
    PillButton("Back to defaults", R.drawable.ic_rewind, onClick, primary = false, enabled = enabled)

/** Just a drawing, nothing in it can be pressed */
@Composable
private fun ControlsPreview(settings: Settings) {
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 13.sp)
    Box(
        Modifier.fillMaxWidth().aspectRatio(5f / 3).clip(CardShape).background(colors.surfaceContainerLowest).padding(14.dp)
            .clearAndSetSemantics { contentDescription = "Preview of the video controls" },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_back), null, Modifier.size(18.dp))
            if (settings.shows(PlayerOption.TITLE)) {
                Column {
                    Text("Show title", style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 16.sp))
                    Text("S1 E4 · Episode title", style = small)
                }
            }
        }
        Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
            val skip = settings.shows(PlayerOption.SKIP)
            if (skip) PreviewSkip(R.drawable.ic_rewind, settings.skipSeconds)
            Icon(painterResource(R.drawable.ic_pause), null, Modifier.size(42.dp).background(colors.primary, CircleShape).padding(11.dp), tint = colors.onPrimary)
            if (skip) PreviewSkip(R.drawable.ic_forward, settings.skipSeconds)
        }
        Column(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val time = settings.shows(PlayerOption.TIME)
                if (time) Text("14:42", style = small)
                Box(Modifier.weight(1f).height(4.dp).background(colors.outline, CircleShape)) {
                    Box(Modifier.fillMaxWidth(0.61f).fillMaxHeight().background(colors.primary, CircleShape))
                }
                if (time) Text("−09:18", style = small)
            }
            Row(Modifier.heightIn(min = 24.dp), Arrangement.spacedBy(8.dp)) {
                PreviewPill(PlayerOption.AUDIO, "Japanese", settings)
                PreviewPill(PlayerOption.SUBTITLES, "English", settings)
                PreviewPill(PlayerOption.QUALITY, "1080p", settings)
            }
        }
    }
}

@Composable
private fun PreviewSkip(@DrawableRes icon: Int, seconds: Int) {
    Box(contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(28.dp))
        Text("$seconds", style = MaterialTheme.typography.titleSmall.copy(fontSize = 8.sp, lineHeight = 9.sp))
    }
}

@Composable
private fun PreviewPill(option: PlayerOption, label: String, settings: Settings) {
    if (!settings.shows(option)) return
    Row(
        Modifier.background(Color(0xFF2A2E33), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        Icon(painterResource(option.icon), null, Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.titleSmall.copy(fontSize = 10.sp, lineHeight = 13.sp))
    }
}
