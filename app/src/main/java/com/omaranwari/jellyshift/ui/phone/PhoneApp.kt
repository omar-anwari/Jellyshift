package com.omaranwari.jellyshift.ui.phone

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omaranwari.jellyshift.auth.ServerInfo
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.ui.QualityOptions

@Composable
fun PhoneApp(viewModel: PhoneViewModel) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        when (val state = session) {
            SessionState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            is SessionState.SignedOut -> SignIn(viewModel, state.expired)
            is SessionState.SignedIn -> Account(viewModel, state.session)
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().imePadding(), Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
private fun SignIn(viewModel: PhoneViewModel, expired: Boolean) {
    val state by viewModel.signIn.collectAsStateWithLifecycle()
    Page {
        Text("Jellyshift", style = MaterialTheme.typography.headlineLarge)
        if (expired) Text("Your session has expired. Sign in again to keep watching.")
        val server = state.server
        if (server == null) ServerForm(state, viewModel::checkServer) else CredentialsForm(state, server, viewModel)
    }
}

@Composable
private fun ServerForm(state: SignInState, onSubmit: (String) -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    Text("Enter the address you use for Jellyfin. Include the path if your server has one.")
    OutlinedTextField(
        value = address,
        onValueChange = { address = it },
        label = { Text("Server address") },
        placeholder = { Text("https://media.example.com/jellyfin") },
        singleLine = true,
        isError = state.error != null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onGo = { onSubmit(address) }),
        modifier = Modifier.fillMaxWidth().testTag("server"),
    )
    ErrorText(state.error)
    BusyButton("Continue", state.busy) { onSubmit(address) }
}

@Composable
private fun CredentialsForm(state: SignInState, server: ServerInfo, viewModel: PhoneViewModel) {
    var username by rememberSaveable { mutableStateOf("") }
    // Don't make this saveable, the password can never be written to the saved instance state
    var password by remember { mutableStateOf("") }
    val submit = {
        viewModel.signIn(username, password)
        password = ""
    }
    Text(server.name, style = MaterialTheme.typography.titleLarge)
    Text(server.url.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (server.isOlderThanSupported) {
        Text(
            "This server runs Jellyfin ${server.version}. Jellyshift is built for ${ServerInfo.MINIMUM_VERSION} or later, so some things may not work.",
            color = MaterialTheme.colorScheme.error,
        )
    }
    val code = state.quickConnectCode
    if (code != null) {
        Text("In another Jellyfin app, open Quick Connect and enter this code:")
        Text(code, style = MaterialTheme.typography.displayMedium)
        OutlinedButton(viewModel::cancelQuickConnect) { Text("Cancel") }
        return
    }
    OutlinedTextField(
        value = username,
        onValueChange = { username = it },
        label = { Text("Username") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().testTag("username").semantics { contentType = ContentType.Username },
    )
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { submit() }),
        modifier = Modifier.fillMaxWidth().testTag("password").semantics { contentType = ContentType.Password },
    )
    ErrorText(state.error)
    BusyButton("Sign in", state.busy, submit)
    if (server.quickConnect) OutlinedButton(viewModel::startQuickConnect) { Text("Use Quick Connect") }
    TextButton(viewModel::changeServer) { Text("Use a different server") }
}

@Composable
private fun Account(viewModel: PhoneViewModel, session: Session) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    Page {
        Text("Jellyshift", style = MaterialTheme.typography.headlineLarge)
        Section(session.serverName) {
            Text("Signed in as ${session.userName}")
            Text(session.serverUrl.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            when (val result = connection) {
                ConnectionTest.Idle -> Unit
                ConnectionTest.Running -> Text("Checking…")
                is ConnectionTest.Passed -> Text("Connected. ${result.serverName} runs Jellyfin ${result.version}.")
                is ConnectionTest.Failed -> ErrorText(result.message)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(viewModel::testConnection) { Text("Test connection") }
                TextButton(viewModel::signOut) { Text("Sign out") }
            }
        }
        Section("Audio and subtitles") {
            Choice("Audio language", settings.audioLanguage, Languages.audio) { value ->
                viewModel.updateSettings { it.copy(audioLanguage = value) }
            }
            Choice("Subtitles", settings.subtitleLanguage, Languages.subtitles) { value ->
                viewModel.updateSettings { it.copy(subtitleLanguage = value) }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                    value = settings.burnInStyledSubtitles,
                    role = Role.Switch,
                    onValueChange = { on -> viewModel.updateSettings { it.copy(burnInStyledSubtitles = on) } },
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Keep full anime subtitle styling")
                    Text(
                        "Your server draws styled (ASS) subtitles into the picture. This uses more server power.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = settings.burnInStyledSubtitles, onCheckedChange = null)
            }
        }
        Section("Video quality") {
            Choice("Quality limit", settings.maxBitrate, QualityOptions.all) { value ->
                viewModel.updateSettings { it.copy(maxBitrate = value) }
            }
            Choice("Limit on mobile data", settings.cellularMaxBitrate, QualityOptions.all) { value ->
                viewModel.updateSettings { it.copy(cellularMaxBitrate = value) }
            }
        }
        Section("Android Auto") {
            Text(
                "Jellyshift can't play on your car display yet. Google hasn't opened Android Auto video to apps like this one. When it does, video will only play while you're parked.",
            )
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

@Composable
private fun <T> Choice(label: String, selected: T, options: List<Pair<T, String>>, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Box {
            TextButton({ open = true }) { Text(options.firstOrNull { it.first == selected }?.second ?: "Custom") }
            DropdownMenu(open, { open = false }) {
                options.forEach { (value, name) ->
                    DropdownMenuItem(
                        text = { Text(name) },
                        onClick = {
                            open = false
                            onSelect(value)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BusyButton(label: String, busy: Boolean, onClick: () -> Unit) {
    Button(onClick, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(if (busy) "Connecting…" else label)
    }
}

@Composable
private fun ErrorText(message: String?) {
    if (message != null) {
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
    }
}

private object Languages {
    private val common = listOf(
        "eng" to "English", "jpn" to "Japanese", "ara" to "Arabic", "zho" to "Chinese", "fre" to "French",
        "ger" to "German", "hin" to "Hindi", "ita" to "Italian", "kor" to "Korean", "por" to "Portuguese",
        "spa" to "Spanish",
    )
    val audio: List<Pair<String?, String>> = listOf(null to "Jellyfin default") + common
    val subtitles: List<Pair<String?, String>> =
        listOf(null to "Jellyfin default", Settings.SUBTITLES_OFF to "Off") + common
}
