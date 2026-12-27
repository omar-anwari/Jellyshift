package com.omaranwari.jellyshift.ui.parked

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.host.HostAccessMonitor
import com.omaranwari.jellyshift.ui.Logo
import com.omaranwari.jellyshift.ui.theme.ParkedTheme

/**
 * The whole parked experience. Only a notice is drawn unless the host says the car is parked.
 *
 * [video] draws the current player's picture and tells the coordinator about its surface
 */
@Composable
fun ParkedApp(
    viewModel: ParkedViewModel,
    host: HostAccessMonitor,
    /** The phone hasn't let us reach the server, and the car can't show the dialog that asks for it */
    permissionMissing: Boolean = false,
    video: @Composable (Modifier) -> Unit = { VideoSurface(viewModel.playback, it) },
) {
    val access = rememberHostAccess(host)
    val session by viewModel.session.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var continueAnyway by rememberSaveable { mutableStateOf(false) }
    ParkedTheme(settings.accent, settings.textSize) {
        CompositionLocalProvider(LocalCoverLabels provides settings.coverLabels, LocalPicture provides settings.picture) {
            Surface(Modifier.fillMaxSize()) {
                when {
                    access != HostAccess.Parked -> Message(
                        when (access) {
                            is HostAccess.Unknown -> "Jellyshift can't confirm that you're parked."
                            HostAccess.Disconnected -> "Park, then open Jellyshift from Android Auto on your car's display."
                            else -> "Jellyshift is only available while you're parked."
                        },
                    )
                    session is SessionState.Loading -> LoadingBox()
                    session !is SessionState.SignedIn -> Message("Open Jellyshift on your phone to sign in.")
                    permissionMissing && !continueAnyway -> Message(
                        "Jellyshift needs permission to reach your server at home. When it's safe to look at your phone, open Jellyshift there and allow it.",
                        actionLabel = "Continue anyway",
                        onAction = { continueAnyway = true },
                    )
                    else -> Content(viewModel, video)
                }
            }
        }
    }
}

@Composable
private fun rememberHostAccess(host: HostAccessMonitor): HostAccess {
    var access by remember(host) { mutableStateOf(host.current) }
    DisposableEffect(host) {
        val listener = HostAccessMonitor.Listener { access = it }
        host.addListener(listener)
        access = host.current
        onDispose { host.removeListener(listener) }
    }
    return access
}

@Composable
private fun Content(viewModel: ParkedViewModel, video: @Composable (Modifier) -> Unit) {
    val stack by viewModel.backStack.collectAsStateWithLifecycle()
    val screen = stack.last()
    BackHandler(enabled = stack.size > 1) { viewModel.back() }
    if (screen == Screen.Player) {
        PlayerScreen(viewModel, video)
        return
    }
    // Details fill the whole screen with a picture, so they bring their own back button
    if (screen is Screen.Details) {
        DetailsScreen(viewModel, screen.itemId)
        return
    }
    val tab = stack.last { it is Screen.Tab } as Screen.Tab
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        // The tabs don't fit next to everything else on a narrow screen, or with really big text
        val narrow = maxWidth < 740.dp * LocalDensity.current.fontScale
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = EdgePadding).heightIn(min = 68.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(30.dp)
                if (narrow) {
                    Spacer(Modifier.weight(1f))
                } else {
                    Row(Modifier.weight(1f).padding(start = 36.dp)) { TabItems(tab, viewModel::openTab) }
                }
                IconAction(
                    R.drawable.ic_search,
                    "Search",
                    { viewModel.openTab(Screen.Tab.SEARCH) },
                    Modifier.semantics { selected = tab == Screen.Tab.SEARCH },
                    iconSize = 26.dp,
                    background = Color.Transparent,
                    tint = if (tab == Screen.Tab.SEARCH) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            Box(Modifier.weight(1f)) { ScreenContent(screen, viewModel) }
            if (narrow) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) { TabItems(tab, viewModel::openTab) }
            }
        }
    }
}

@Composable
private fun ScreenContent(screen: Screen, viewModel: ParkedViewModel) {
    when (screen) {
        Screen.Tab.HOME -> HomeScreen(viewModel)
        Screen.Tab.MOVIES -> LibraryScreen(viewModel, ItemType.MOVIE)
        Screen.Tab.SHOWS -> LibraryScreen(viewModel, ItemType.SERIES)
        Screen.Tab.SEARCH -> SearchScreen(viewModel)
        is Screen.Shelf -> ShelfScreen(viewModel, screen.row)
        is Screen.Details, Screen.Player -> Unit
    }
}

@Composable
private fun TabItems(current: Screen.Tab, onSelect: (Screen.Tab) -> Unit) {
    TabItem(R.drawable.ic_home, "Home", current == Screen.Tab.HOME) { onSelect(Screen.Tab.HOME) }
    TabItem(R.drawable.ic_movie, "Movies", current == Screen.Tab.MOVIES) { onSelect(Screen.Tab.MOVIES) }
    TabItem(R.drawable.ic_tv, "Shows", current == Screen.Tab.SHOWS) { onSelect(Screen.Tab.SHOWS) }
}

@Composable
private fun TabItem(@DrawableRes icon: Int, label: String, isSelected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = if (isSelected) colors.primary else colors.onSurfaceVariant
    Box(
        Modifier.height(TouchTarget).clip(CardShape).focusOutline(CardShape).clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected }.padding(horizontal = 16.dp).width(IntrinsicSize.Max),
        Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), null, Modifier.size(21.dp), tint = color)
            Text(label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
        }
        if (isSelected) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).fillMaxWidth().height(3.dp).background(color, CircleShape))
        }
    }
}
