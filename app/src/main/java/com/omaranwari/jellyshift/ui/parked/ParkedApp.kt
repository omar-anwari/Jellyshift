package com.omaranwari.jellyshift.ui.parked

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * The whole parked experience. Only a notice is drawn unless the host says the car is parked.
 *
 * [video] draws the current player's picture and tells the coordinator about its surface
 */
@Composable
fun ParkedApp(
    viewModel: ParkedViewModel,
    host: HostAccessMonitor,
    video: @Composable (Modifier) -> Unit = { VideoSurface(viewModel.playback, it) },
) {
    val access = rememberHostAccess(host)
    val session by viewModel.session.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        when {
            access != HostAccess.Parked -> Message(
                if (access is HostAccess.Unknown) "Jellyshift can't confirm that you're parked." else "Jellyshift is only available while you're parked.",
            )
            session is SessionState.Loading -> LoadingBox()
            session !is SessionState.SignedIn -> Message("Open Jellyshift on your phone to sign in.")
            else -> Content(viewModel, video)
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
    val tab = stack.last { it is Screen.Tab } as Screen.Tab
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        if (maxHeight > maxWidth) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { ScreenContent(screen, viewModel) }
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) { TabItems(tab, viewModel::openTab) }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) { TabItems(tab, viewModel::openTab) }
                Box(Modifier.weight(1f)) { ScreenContent(screen, viewModel) }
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
        is Screen.Details -> DetailsScreen(viewModel, screen.itemId)
        Screen.Player -> Unit
    }
}

@Composable
private fun TabItems(current: Screen.Tab, onSelect: (Screen.Tab) -> Unit) {
    TabItem(R.drawable.ic_home, "Home", current == Screen.Tab.HOME) { onSelect(Screen.Tab.HOME) }
    TabItem(R.drawable.ic_movie, "Movies", current == Screen.Tab.MOVIES) { onSelect(Screen.Tab.MOVIES) }
    TabItem(R.drawable.ic_tv, "Shows", current == Screen.Tab.SHOWS) { onSelect(Screen.Tab.SHOWS) }
    TabItem(R.drawable.ic_search, "Search", current == Screen.Tab.SEARCH) { onSelect(Screen.Tab.SEARCH) }
}

@Composable
private fun TabItem(@DrawableRes icon: Int, label: String, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(TouchTarget).clip(shape)
            .background(if (isSelected) colors.primaryContainer else colors.surfaceContainer)
            .focusOutline(shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = isSelected },
        Alignment.Center,
    ) {
        Icon(painterResource(icon), label, Modifier.size(34.dp), tint = if (isSelected) colors.primary else colors.onSurfaceVariant)
    }
}
