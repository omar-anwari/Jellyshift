package com.omaranwari.jellyshift.ui.parked

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import java.util.Locale

/** Google's car quality guidelines want targets to be at least 64dp */
val TouchTarget = 64.dp
val CardShape = RoundedCornerShape(10.dp)

/** An outline you can see for rotary and directional focus */
fun Modifier.focusOutline(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .border(3.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
}

@Composable
fun Artwork(url: String?, title: String, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        // Shows through when the artwork is missing or can't load
        Text(
            title,
            Modifier.padding(8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun WatchProgress(item: MediaItem, modifier: Modifier = Modifier) {
    val fraction = item.watchedFraction ?: return
    Box(modifier.fillMaxWidth().height(6.dp).background(Color.Black.copy(alpha = 0.6f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
fun LandscapeCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.width(280.dp).clip(CardShape).focusOutline(CardShape).clickable(role = Role.Button, onClick = onClick).padding(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(CardShape), Alignment.BottomStart) {
            Artwork(item.landscapeUrl ?: item.posterUrl, item.title, Modifier.fillMaxSize())
            WatchProgress(item)
        }
        Text(item.seriesTitle ?: item.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(item.episodeLabel, item.timeLeft).joinToString(" · ").ifEmpty { item.year?.toString().orEmpty() },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PosterCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp? = 150.dp) {
    val size = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Column(size.clip(CardShape).focusOutline(CardShape).clickable(role = Role.Button, onClick = onClick).padding(4.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3).clip(CardShape), Alignment.BottomStart) {
            Artwork(item.posterUrl ?: item.landscapeUrl, item.title, Modifier.fillMaxSize())
            WatchProgress(item)
            if (item.played) WatchedBadge(Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text(item.title, Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val label = item.episodeLabel
        if (item.type == ItemType.EPISODE && label != null) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun WatchedBadge(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_check),
        "Watched",
        modifier.size(28.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)).padding(4.dp),
        tint = MaterialTheme.colorScheme.onPrimary,
    )
}

@Composable
fun ParkedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = true,
) {
    val shape = RoundedCornerShape(TouchTarget / 2)
    Button(
        onClick = onClick,
        shape = shape,
        colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
        modifier = modifier.heightIn(min = TouchTarget).focusOutline(shape),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 8.dp).size(28.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun IconAction(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = TouchTarget,
) {
    val shape = RoundedCornerShape(size / 2)
    Box(
        modifier.size(size).clip(shape).focusOutline(shape).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Icon(painterResource(icon), description, Modifier.size(size / 2))
    }
}

@Composable
fun Message(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: () -> Unit = {}) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        if (actionLabel != null) ParkedButton(actionLabel, onAction)
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(56.dp)) }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) { Text(text, style = MaterialTheme.typography.titleLarge) }
}

val MediaItem.watchedFraction: Float?
    get() {
        val runtime = runtimeMs?.takeIf { it > 0 } ?: return null
        return (resumeMs.toFloat() / runtime).takeIf { it > 0f }?.coerceAtMost(1f)
    }

val MediaItem.timeLeft: String?
    get() = runtimeMs?.takeIf { it > 0 }?.let { runtime ->
        if (resumeMs > 0) "${formatMinutes(runtime - resumeMs)} left" else formatMinutes(runtime)
    }

fun formatMinutes(ms: Long): String {
    val minutes = ((ms + 30_000) / 60_000).coerceAtLeast(1)
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

fun formatClock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
