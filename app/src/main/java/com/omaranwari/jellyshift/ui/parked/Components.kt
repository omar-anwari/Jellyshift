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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import java.util.Locale

/** Google's car quality guidelines want targets to be at least 64dp, the drawn part can be smaller */
val TouchTarget = 64.dp
val CardShape = RoundedCornerShape(12.dp)
val EdgePadding = 24.dp

/** See-through dark, for things drawn over a picture */
val Scrim = Color(0xB80B0E13)
val ButtonGray = Color(0xCC2A2E33)

/** An outline you can see for rotary and directional focus */
fun Modifier.focusOutline(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .border(3.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
}

/** Cards only outline their picture, around the whole card it would cut into the text */
@Composable
private fun Modifier.pictureOutline(focused: Boolean): Modifier =
    border(4.dp, if (focused) MaterialTheme.colorScheme.primary else Color.Transparent, CardShape)

/** For focus on something that's already cyan */
fun Modifier.focusRing(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.isFocused }
        .border(3.dp, if (focused) Color.White else Color.Transparent, shape)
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
    Box(modifier.fillMaxWidth().height(5.dp).background(Color.White.copy(alpha = 0.3f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
}

/** Only ever draw this where the host has already said the car is parked */
@Composable
fun ParkedBadge(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_parked), null, Modifier.size(21.dp), tint = color)
        Text("Parked", color = color, style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.background(Scrim, RoundedCornerShape(6.dp)).padding(horizontal = 9.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
        maxLines = 1,
    )
}

@Composable
private fun CardText(title: String, detail: String) {
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
        detail,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Leave [width] out to fill the space it's given */
@Composable
fun LandscapeCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp? = 240.dp) {
    val size = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    var focused by remember { mutableStateOf(false) }
    Column(size.clip(CardShape).onFocusChanged { focused = it.isFocused }.clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(CardShape).pictureOutline(focused)) {
            Artwork(item.landscapeUrl ?: item.posterUrl, item.heading, Modifier.fillMaxSize())
            Icon(
                painterResource(R.drawable.ic_play),
                null,
                Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 13.dp).size(36.dp).background(Scrim, CircleShape).padding(10.dp),
            )
            if (item.resumeMs > 0) item.timeLeft?.let { Pill(it, Modifier.align(Alignment.BottomEnd).padding(end = 9.dp, bottom = 13.dp)) }
            WatchProgress(item, Modifier.align(Alignment.BottomStart))
        }
        CardText(item.heading, item.subheading ?: listOfNotNull("Movie", item.runtimeMs?.let(::formatMinutes)).joinToString(" · "))
    }
}

/** Leave [width] out to fill the space it's given */
@Composable
fun PosterCard(item: MediaItem, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp? = 150.dp) {
    val size = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    var focused by remember { mutableStateOf(false) }
    Column(size.clip(CardShape).onFocusChanged { focused = it.isFocused }.clickable(role = Role.Button, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.69f).clip(CardShape).pictureOutline(focused)) {
            Artwork(item.posterUrl ?: item.landscapeUrl, item.heading, Modifier.fillMaxSize())
            val unwatched = item.unplayedCount ?: 0
            when {
                item.played -> WatchedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
                item.type == ItemType.SERIES && unwatched > 0 ->
                    Pill("$unwatched unwatched", Modifier.align(Alignment.BottomEnd).padding(9.dp))
            }
            WatchProgress(item, Modifier.align(Alignment.BottomStart))
        }
        CardText(item.heading, item.posterDetail)
    }
}

private val MediaItem.posterDetail: String
    get() = when (type) {
        ItemType.EPISODE -> subheading.orEmpty()
        ItemType.SERIES -> seasonCount?.takeIf { it > 0 }?.let(::formatSeasons) ?: year?.toString().orEmpty()
        else -> listOfNotNull(year?.toString(), runtimeMs?.let(::formatMinutes)).joinToString(" · ")
    }

@Composable
fun WatchedBadge(modifier: Modifier = Modifier) {
    Icon(
        painterResource(R.drawable.ic_check),
        "Watched",
        modifier.size(28.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(5.dp),
        tint = MaterialTheme.colorScheme.onPrimary,
    )
}

/** A pill that's a bit smaller than the area you can touch */
@Composable
fun ParkedButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = true,
    /** What the icon stands for, when the label alone doesn't say it */
    iconDescription: String? = null,
    small: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val content = if (primary) colors.onPrimary else Color.White
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier.heightIn(min = TouchTarget).clip(CircleShape).onFocusChanged { focused = it.isFocused }
            .clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Row(
            Modifier.heightIn(min = if (small) 48.dp else 54.dp).background(if (primary) colors.primary else ButtonGray, CircleShape)
                .border(3.dp, if (focused) Color.White else Color.Transparent, CircleShape)
                .padding(horizontal = if (small) 22.dp else 26.dp, vertical = 8.dp),
            Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(painterResource(icon), iconDescription, Modifier.size(22.dp), tint = content)
            Text(label, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A round button, [visible] is how much of [size] gets drawn */
@Composable
fun IconAction(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = TouchTarget,
    visible: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    background: Color = ButtonGray,
    tint: Color = Color.White,
    overlay: String? = null,
) {
    Box(
        modifier.size(size).clip(CircleShape).focusRing(CircleShape).clickable(role = Role.Button, onClick = onClick),
        Alignment.Center,
    ) {
        Box(Modifier.size(visible).background(background, CircleShape), Alignment.Center) {
            Icon(painterResource(icon), description, Modifier.size(iconSize), tint = tint)
            // Part of the picture, so screen readers don't need to hear it
            if (overlay != null) {
                Text(
                    overlay,
                    Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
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

/** With [onOpen] it gets an arrow and opens the whole row */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, onOpen: (() -> Unit)? = null) {
    val open = if (onOpen == null) Modifier else Modifier.clip(CardShape).focusOutline(CardShape).clickable(role = Role.Button, onClickLabel = "See all", onClick = onOpen)
    Row(
        modifier.then(open).heightIn(min = 48.dp).padding(horizontal = 8.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onOpen != null) Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(22.dp))
    }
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
    return if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "$minutes min"
}

fun formatSeasons(count: Int): String = if (count == 1) "1 season" else "$count seasons"

fun formatClock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val h = seconds / 3600
    val m = seconds / 60 % 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%02d:%02d", m, s)
}
