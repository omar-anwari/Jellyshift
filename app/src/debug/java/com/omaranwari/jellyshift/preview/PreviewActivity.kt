package com.omaranwari.jellyshift.preview

import android.os.Bundle
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.omaranwari.jellyshift.appContainer
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.host.SimulatedHost
import com.omaranwari.jellyshift.ui.parked.ParkedApp
import com.omaranwari.jellyshift.ui.parked.ParkedLifecycle
import com.omaranwari.jellyshift.ui.parked.ParkedViewModel
import com.omaranwari.jellyshift.ui.theme.ParkedTheme
import com.omaranwari.jellyshift.ui.theme.PhoneTheme

/** Shows the parked screen on a phone or emulator with a simulated car, this isn't Android Auto */
class PreviewActivity : ComponentActivity() {
    private val viewModel: ParkedViewModel by viewModels {
        viewModelFactory {
            initializer { appContainer.run { ParkedViewModel(catalog, playback, sessions.state) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SystemBarStyle.dark(AndroidColor.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        SimulatedHost.set(HostAccess.Disconnected)
        lifecycle.addObserver(ParkedLifecycle(appContainer.playback))
        setContent { Preview(viewModel) }
    }
}

private enum class PreviewSize(val label: String, val width: Int, val height: Int) {
    FILL("Fill", 0, 0),
    SMALL("800 × 480", 800, 480),
    WIDE("1920 × 484", 1920, 484),
    PORTRAIT("Portrait", 800, 1280),
}

@Composable
private fun Preview(viewModel: ParkedViewModel) {
    var size by rememberSaveable { mutableStateOf(PreviewSize.FILL) }
    // Don't make this saveable, a recreated preview always has to start disconnected
    var access by remember { mutableStateOf("Disconnected") }
    fun simulate(name: String, value: HostAccess) {
        access = name
        SimulatedHost.set(value)
    }
    // Uses up the phone's own bars since a car display doesn't have them
    Column(Modifier.fillMaxSize().background(Color(0xFF3A2E12)).safeDrawingPadding()) {
        PhoneTheme {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Simulated car", color = Color.White)
                FilterChip(access == "Parked", { simulate("Parked", HostAccess.Parked) }, { Text("Parked") })
                FilterChip(access == "Driving", { simulate("Driving", HostAccess.Restricted) }, { Text("Driving") })
                FilterChip(access == "Disconnected", { simulate("Disconnected", HostAccess.Disconnected) }, { Text("Disconnected") })
                PreviewSize.entries.forEach { FilterChip(size == it, { size = it }, { Text(it.label) }) }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds(), Alignment.Center) {
            val density = LocalDensity.current
            // Shrinks the density so the size you picked in dp fits this screen
            val scale = if (size == PreviewSize.FILL) 1f else minOf(maxWidth.value / size.width, maxHeight.value / size.height)
            val width = if (size == PreviewSize.FILL) maxWidth else size.width.dp * scale
            val height = if (size == PreviewSize.FILL) maxHeight else size.height.dp * scale
            Box(Modifier.requiredSize(width, height).border(1.dp, Color.DarkGray)) {
                CompositionLocalProvider(LocalDensity provides Density(density.density * scale, 1f)) {
                    ParkedTheme { ParkedApp(viewModel, SimulatedHost) }
                }
            }
        }
    }
}
