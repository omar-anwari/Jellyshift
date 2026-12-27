package com.omaranwari.jellyshift

import android.content.res.Configuration
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.omaranwari.jellyshift.ui.parked.ParkedApp
import com.omaranwari.jellyshift.ui.parked.ParkedLifecycle
import com.omaranwari.jellyshift.ui.parked.ParkedViewModel

/**
 * What Android Auto opens on the car's display. The layout goes by the window's own size, so a new size or shape
 * just gets laid out again. It never opens other apps because the car blocks that
 */
class CarScreenActivity : ComponentActivity() {
    private val viewModel: ParkedViewModel by viewModels {
        viewModelFactory {
            initializer { appContainer.run { ParkedViewModel(catalog, playback, sessions.state, currentSettings) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideBars()
        val container = appContainer
        lifecycle.addObserver(ParkedLifecycle(container.playback))
        setContent {
            val permissionMissing by container.localNetwork.missing.collectAsStateWithLifecycle()
            ParkedApp(viewModel, container.carHost, permissionMissing)
        }
    }

    override fun onStart() {
        super.onStart()
        reportDisplay()
        appContainer.localNetwork.refresh()
    }

    override fun onStop() {
        appContainer.carHost.onScreenHidden()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Moving to another display shows up here too
        reportDisplay()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    private fun reportDisplay() = appContainer.carHost.onScreenShown(display?.displayId ?: Display.DEFAULT_DISPLAY)

    private fun hideBars() = WindowCompat.getInsetsController(window, window.decorView).run {
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        hide(WindowInsetsCompat.Type.systemBars())
    }
}
