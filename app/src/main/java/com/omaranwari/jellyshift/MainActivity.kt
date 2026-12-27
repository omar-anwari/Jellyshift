package com.omaranwari.jellyshift

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.omaranwari.jellyshift.core.LocalNetworkAccess
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.ui.phone.PhoneApp
import com.omaranwari.jellyshift.ui.phone.PhoneViewModel
import com.omaranwari.jellyshift.ui.theme.PhoneTheme
import kotlinx.coroutines.launch

/** Setup and preferences on the phone, it can't play video */
class MainActivity : ComponentActivity() {
    private val viewModel: PhoneViewModel by viewModels {
        viewModelFactory {
            initializer { appContainer.run { PhoneViewModel(sessions, authGateway, settings, updates::check) } }
        }
    }

    /** What to do once they've answered, whatever the answer is */
    private var afterAsking: () -> Unit = {}
    private val askForNetwork = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        appContainer.localNetwork.refresh()
        afterAsking.also { afterAsking = {} }()
        // Android stops showing the dialog after a few no's, then only its settings can change it
        if (!granted && fromSettings && !shouldShowRequestPermissionRationale(LocalNetworkAccess.PERMISSION)) {
            startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }
        fromSettings = false
    }
    private var fromSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The theme is always dark no matter what the phone uses
        SystemBarStyle.dark(Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val networkMissing by appContainer.localNetwork.missing.collectAsStateWithLifecycle()
            PhoneTheme(settings.accent) {
                PhoneApp(viewModel, if (networkMissing) ::allowNetwork else null, ::beforeConnect)
            }
        }
        // Signing in or out can change which server it's about
        lifecycleScope.launch { viewModel.session.collect { appContainer.localNetwork.refresh() } }
    }

    override fun onResume() {
        super.onResume()
        appContainer.localNetwork.refresh()
    }

    private fun allowNetwork() {
        fromSettings = true
        askForNetwork.launch(LocalNetworkAccess.PERMISSION)
    }

    private fun beforeConnect(address: String, connect: () -> Unit) {
        val host = ServerUrl.parseOrNull(address)?.url?.host ?: return connect()
        lifecycleScope.launch {
            if (appContainer.localNetwork.isMissingFor(host)) {
                afterAsking = connect
                askForNetwork.launch(LocalNetworkAccess.PERMISSION)
            } else {
                connect()
            }
        }
    }
}
