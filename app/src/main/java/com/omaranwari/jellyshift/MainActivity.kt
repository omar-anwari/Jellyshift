package com.omaranwari.jellyshift

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.omaranwari.jellyshift.ui.phone.PhoneApp
import com.omaranwari.jellyshift.ui.phone.PhoneViewModel
import com.omaranwari.jellyshift.ui.theme.PhoneTheme

/** Setup and preferences on the phone, it can't play video */
class MainActivity : ComponentActivity() {
    private val viewModel: PhoneViewModel by viewModels {
        viewModelFactory {
            initializer { appContainer.run { PhoneViewModel(sessions, authGateway, settings) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The theme is always dark no matter what the phone uses
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            PhoneTheme(settings.accent) { PhoneApp(viewModel) }
        }
    }
}
