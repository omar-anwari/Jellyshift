package com.omaranwari.jellyshift.ui.phone

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldLabelPosition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omaranwari.jellyshift.BuildConfig
import com.omaranwari.jellyshift.R
import com.omaranwari.jellyshift.auth.ServerInfo
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.core.Accent
import com.omaranwari.jellyshift.core.Picture
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.TextSize
import com.omaranwari.jellyshift.core.UpdateChannel
import com.omaranwari.jellyshift.core.UpdateStatus
import com.omaranwari.jellyshift.core.Version
import com.omaranwari.jellyshift.ui.Languages
import com.omaranwari.jellyshift.ui.Logo
import com.omaranwari.jellyshift.ui.QualityOptions
import com.omaranwari.jellyshift.ui.theme.color

@Composable
fun PhoneApp(
    viewModel: PhoneViewModel,
    /** Set when Android is blocking the server they're signed in to, calling it asks for permission */
    onAllowNetwork: (() -> Unit)? = null,
    /** Runs before connecting to an address, in case it needs a permission first */
    beforeConnect: (address: String, connect: () -> Unit) -> Unit = { _, connect -> connect() },
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        when (val state = session) {
            SessionState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            is SessionState.SignedOut -> SignedOut(viewModel, state.expired, beforeConnect)
            is SessionState.SignedIn -> SignedIn(viewModel, state.session, onAllowNetwork)
        }
    }
}

// region Shared pieces

/** Scrolls when it has to, and [bottom] stays at the bottom of the screen when there's room */
@Composable
internal fun Page(
    title: String? = null,
    onBack: (() -> Unit)? = null,
    bottom: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onBack != null) BackHandler(onBack = onBack)
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), Alignment.TopCenter) {
        val height = maxHeight
        Column(Modifier.verticalScroll(rememberScrollState()).widthIn(max = 560.dp).fillMaxWidth().heightIn(min = height)) {
            Row(Modifier.padding(start = if (onBack != null) 12.dp else 24.dp, end = 24.dp).heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), "Back") }
                if (title != null) {
                    Text(title, Modifier.padding(start = if (onBack != null) 8.dp else 0.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                }
            }
            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = bottom)
        }
    }
}

@Composable
private fun Headline(text: String) = Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier, small: Boolean = false) = Text(
    text,
    modifier,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge,
)

@Composable
internal fun PillButton(
    label: String,
    @DrawableRes icon: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled,
        shape = CircleShape,
        colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(),
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 10.dp).size(22.dp))
        Text(label)
    }
}

@Composable
private fun Footnote(@DrawableRes icon: Int, text: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Muted(text, Modifier.weight(1f, fill = false), small = true)
    }
}

@Composable
private fun ErrorText(message: String?) {
    if (message != null) {
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun OlderServerWarning(server: ServerInfo) {
    if (server.isOlderThanSupported) {
        ErrorText("This server runs Jellyfin ${server.version}. Jellyshift is built for ${ServerInfo.MINIMUM_VERSION} or later, so some things may not work.")
    }
}

private val FieldShape = RoundedCornerShape(16.dp)
internal val CardShape = RoundedCornerShape(20.dp)

@Composable
private fun fieldColors() = MaterialTheme.colorScheme.surfaceContainerLowest.let {
    OutlinedTextFieldDefaults.colors(focusedContainerColor = it, unfocusedContainerColor = it, errorContainerColor = it)
}

@Composable
private fun FieldLabel(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)

@Composable
private fun FieldIcon(@DrawableRes icon: Int) = Icon(painterResource(icon), null, Modifier.size(22.dp))

// endregion

// region Signed out

private enum class Start { WELCOME, HOW_IT_WORKS, CONNECT }

@Composable
private fun SignedOut(viewModel: PhoneViewModel, expired: Boolean, beforeConnect: (String, () -> Unit) -> Unit) {
    val state by viewModel.signIn.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(if (expired) Start.CONNECT else Start.WELCOME) }
    val address = rememberTextFieldState()
    val server = state.server
    when {
        state.confirmed && server != null -> Credentials(state, server, viewModel)
        page == Start.WELCOME -> Welcome(onConnect = { page = Start.CONNECT }, onHelp = { page = Start.HOW_IT_WORKS })
        page == Start.HOW_IT_WORKS -> HowItWorks({ page = Start.WELCOME }, { page = Start.CONNECT })
        else -> Connect(state, address, expired, { typed, proceed -> beforeConnect(typed) { viewModel.checkServer(typed, proceed) } }) { page = Start.WELCOME }
    }
}

@Composable
private fun Welcome(onConnect: () -> Unit, onHelp: () -> Unit) {
    val background = MaterialTheme.colorScheme.background
    BoxWithConstraints(Modifier.fillMaxSize(), Alignment.TopCenter) {
        val height = maxHeight
        // Leaves enough for the rest on a normal phone, a really short screen scrolls
        val photo = minOf(maxWidth * 1.06f, height * 0.49f)
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(min = height).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(photo)) {
                Image(painterResource(R.drawable.photo_welcome), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to background.copy(alpha = 0.5f), 0.35f to background.copy(alpha = 0.1f), 0.6f to background.copy(alpha = 0.25f), 1f to background),
                    ),
                )
                Logo(34.dp, Modifier.statusBarsPadding().padding(horizontal = 24.dp, vertical = 22.dp))
            }
            Column(Modifier.widthIn(max = 560.dp).padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    buildAnnotatedString {
                        append("Your Jellyfin library,\n")
                        withStyle(SpanStyle(MaterialTheme.colorScheme.primary)) { append("while parked.") }
                    },
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineLarge,
                )
                Muted("Connect your server here, then pick up where you left off on a compatible car display.")
                PillButton("Connect to Jellyfin", R.drawable.ic_server, onConnect, Modifier.padding(top = 18.dp))
                TextButton(onHelp, Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) {
                    Icon(painterResource(R.drawable.ic_help), null, Modifier.padding(end = 10.dp).size(20.dp), tint = Color.White)
                    Text("How it works", color = Color.White, style = MaterialTheme.typography.titleSmall)
                }
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(horizontal = 24.dp, vertical = 28.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                Footnote(R.drawable.ic_parked, "Video and audio stop when you leave Park.")
                AppVersion()
            }
        }
    }
}

@Composable
private fun HowItWorks(onBack: () -> Unit, onConnect: () -> Unit) {
    Page("How it works", onBack, bottom = { PillButton("Connect to Jellyfin", R.drawable.ic_server, onConnect) }) {
        Step(R.drawable.ic_server, "Connect your server", "Sign in here on your phone. Your movies and shows stay on your own Jellyfin server.")
        Step(R.drawable.ic_parked, "Park the car", "Jellyshift only opens on the car display while the car says it's parked. Drive off and the video stops.")
        Step(R.drawable.ic_play, "Pick up where you left off", "Your progress is saved to Jellyfin, so you can finish on any other device.")
        Group { AndroidAutoNotice() }
    }
}

@Composable
private fun Step(@DrawableRes icon: Int, title: String, text: String) {
    Row(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(18.dp)) {
        Icon(painterResource(icon), null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Muted(text)
        }
    }
}

@Composable
private fun AndroidAutoNotice() = Muted(
    "While you're parked, open Jellyshift from the app list on your car's display. If it isn't there, turn on Unknown sources in Android Auto's developer settings. Not every car can open it.",
    Modifier.padding(vertical = 18.dp),
    small = true,
)

/** The rounded box that settings and options sit in */
@Composable
internal fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), CardShape, colors.surfaceContainer, colors.onSurface) {
        Column(modifier.padding(horizontal = 18.dp), content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Connect(
    state: SignInState,
    address: TextFieldState,
    expired: Boolean,
    onCheck: (address: String, proceed: Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val typed = address.text.toString()
    // An answer about some other address doesn't count anymore
    val checked = state.address == typed
    val server = state.server.takeIf { checked }
    val error = state.error.takeIf { checked }
    Page(
        onBack = onBack,
        bottom = {
            PillButton("Continue to sign in", R.drawable.ic_arrow_right, { onCheck(typed, true) }, enabled = !state.busy)
        },
    ) {
        Icon(painterResource(R.drawable.ic_server), null, Modifier.padding(top = 12.dp).size(44.dp), tint = MaterialTheme.colorScheme.primary)
        Headline("Connect your server")
        if (expired) Text("Your session has expired. Sign in again to keep watching.")
        Muted("Enter the HTTPS address you use to open Jellyfin in a browser.")
        OutlinedTextField(
            state = address,
            label = { FieldLabel("Server address") },
            labelPosition = TextFieldLabelPosition.Above(),
            placeholder = { Text("https://media.example.com") },
            leadingIcon = { FieldIcon(R.drawable.ic_link) },
            supportingText = { Text(error ?: "Include the port or path if your server uses one.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
            isError = error != null,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            onKeyboardAction = { onCheck(typed, true) },
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("server"),
        )
        val test = when {
            state.busy -> "Connecting…"
            server != null || error != null -> "Test again"
            else -> "Test connection"
        }
        PillButton(test, R.drawable.ic_antenna, { onCheck(typed, false) }, primary = false, enabled = !state.busy)
        if (server != null) {
            Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp)) {
                val green = MaterialTheme.colorScheme.tertiary
                Icon(painterResource(R.drawable.ic_circle_check), null, Modifier.size(22.dp), tint = green)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Server reachable", color = green, style = MaterialTheme.typography.titleMedium)
                    Muted("${server.name}  ·  Jellyfin ${server.version}", small = true)
                }
            }
            OlderServerWarning(server)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Credentials(state: SignInState, server: ServerInfo, viewModel: PhoneViewModel) {
    val username = rememberTextFieldState()
    // Don't make these saveable, the password can never be written to the saved instance state
    val password = remember { TextFieldState() }
    var showPassword by remember { mutableStateOf(false) }
    val submit = {
        viewModel.signIn(username.text.toString(), password.text.toString())
        password.clearText()
        showPassword = false
    }
    Page(
        onBack = viewModel::changeServer,
        bottom = { Footnote(R.drawable.ic_shield, "Jellyshift connects directly to your server and never stores your password.") },
    ) {
        Logo(34.dp, Modifier.padding(top = 12.dp, bottom = 20.dp))
        Headline("Sign in to Jellyfin")
        Muted("${server.name}  ·  ${server.url.label}")
        OlderServerWarning(server)
        val code = state.quickConnectCode
        if (code != null) {
            Text("In another Jellyfin app, open Quick Connect and enter this code:", Modifier.padding(top = 12.dp))
            Text(code, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.displaySmall)
            PillButton("Cancel", null, viewModel::cancelQuickConnect, primary = false)
            return@Page
        }
        OutlinedTextField(
            state = username,
            label = { FieldLabel("Username") },
            labelPosition = TextFieldLabelPosition.Above(),
            leadingIcon = { FieldIcon(R.drawable.ic_user) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("username").semantics { contentType = ContentType.Username },
        )
        OutlinedSecureTextField(
            state = password,
            label = { FieldLabel("Password") },
            labelPosition = TextFieldLabelPosition.Above(),
            leadingIcon = { FieldIcon(R.drawable.ic_lock) },
            trailingIcon = {
                IconButton({ showPassword = !showPassword }) {
                    Icon(
                        painterResource(if (showPassword) R.drawable.ic_eye else R.drawable.ic_eye_off),
                        if (showPassword) "Hide password" else "Show password",
                        Modifier.size(22.dp),
                    )
                }
            },
            textObfuscationMode = if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
            onKeyboardAction = { submit() },
            shape = FieldShape,
            colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("password").semantics {
                contentType = ContentType.Password
                // This field gives accessibility apps the real password by default, so give them dots until it's shown on purpose
                if (!showPassword) editableText = AnnotatedString("\u2022".repeat(password.text.length))
            },
        )
        ErrorText(state.error)
        PillButton(if (state.busy) "Connecting…" else "Sign in", null, submit, Modifier.padding(top = 8.dp), enabled = !state.busy)
        if (server.quickConnect) PillButton("Quick Connect", R.drawable.ic_link, viewModel::startQuickConnect, primary = false)
    }
}

// endregion

// region Signed in

private enum class SettingsPage { MAIN, AUDIO, SUBTITLES, QUALITY, CELLULAR, ROWS, CONTROLS, SKIP, HIDE, PICTURE, COLOR, TEXT_SIZE, UPDATES }

@Composable
private fun SignedIn(viewModel: PhoneViewModel, session: Session, onAllowNetwork: (() -> Unit)?) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(SettingsPage.MAIN) }
    val back = { page = SettingsPage.MAIN }
    when (page) {
        SettingsPage.MAIN -> SettingsMain(viewModel, session, settings, onAllowNetwork) { page = it }
        SettingsPage.AUDIO -> ChoicePage(
            "Audio language",
            "Jellyshift picks this language when a video has it. You can still change it while watching.",
            null, Languages.audio, settings.audioLanguage, back,
        ) { value -> viewModel.updateSettings { it.copy(audioLanguage = value) } }
        SettingsPage.SUBTITLES -> ChoicePage(
            "Subtitles",
            "Jellyshift turns these on when a video has them. You can still change them while watching.",
            null, Languages.subtitles, settings.subtitleLanguage, back,
        ) { value -> viewModel.updateSettings { it.copy(subtitleLanguage = value) } }
        SettingsPage.QUALITY -> ChoicePage(
            "Quality limit",
            "Limit streaming quality on every connection, Wi-Fi included.",
            QUALITY_NOTE, QualityOptions.all, settings.maxBitrate, back, QualityOptions::label,
        ) { value -> viewModel.updateSettings { it.copy(maxBitrate = value) } }
        SettingsPage.CELLULAR -> ChoicePage(
            "Cellular bitrate limit",
            "Limit streaming quality on mobile data. This setting won't affect Wi-Fi playback.",
            QUALITY_NOTE, QualityOptions.all, settings.cellularMaxBitrate, back, QualityOptions::label,
        ) { value -> viewModel.updateSettings { it.copy(cellularMaxBitrate = value) } }
        SettingsPage.ROWS -> HomeRowsPage(settings, back, viewModel::updateSettings)
        SettingsPage.CONTROLS -> VideoControlsPage(
            settings, back, onSkip = { page = SettingsPage.SKIP }, onHide = { page = SettingsPage.HIDE }, onPicture = { page = SettingsPage.PICTURE },
            viewModel::updateSettings,
        )
        SettingsPage.SKIP -> ChoicePage(
            "Skip length",
            "How far the back and forward buttons jump. The buttons on your car or headphones follow this from the next video.",
            null, SkipLengths, settings.skipSeconds, { page = SettingsPage.CONTROLS }, ::secondsLabel,
        ) { value -> viewModel.updateSettings { it.copy(skipSeconds = value) } }
        SettingsPage.HIDE -> ChoicePage(
            "Hide controls",
            "How long the buttons stay on top of a playing video. Tap the video to bring them back.",
            null, HideTimes, settings.controlsSeconds, { page = SettingsPage.CONTROLS }, ::secondsLabel,
        ) { value -> viewModel.updateSettings { it.copy(controlsSeconds = value) } }
        SettingsPage.PICTURE -> ChoicePage(
            "Picture",
            "What to do when the video and your car's screen aren't the same shape. The whole picture leaves black bars, stretching makes people look too wide or too tall.",
            null, Picture.entries.map { it to it.label }, settings.picture, { page = SettingsPage.CONTROLS },
        ) { value -> viewModel.updateSettings { it.copy(picture = value) } }
        SettingsPage.COLOR -> ChoicePage(
            "Color",
            "Used for buttons, progress and anything that's selected, on the car and in this app.",
            null, Accent.entries.map { it to it.label }, settings.accent, back,
            leading = { Box(Modifier.size(24.dp).background(it.color, CircleShape)) },
        ) { value -> viewModel.updateSettings { it.copy(accent = value) } }
        SettingsPage.TEXT_SIZE -> ChoicePage(
            "Text size",
            "Only changes the car screen. This app follows your phone's own text size.",
            null, TextSize.entries.map { it to it.label }, settings.textSize, back,
        ) { value -> viewModel.updateSettings { it.copy(textSize = value) } }
        SettingsPage.UPDATES -> ChoicePage(
            "Versions to check for",
            "Pre-releases come out sooner, but they haven't been tested as much.",
            null, UpdateChannel.entries.map { it to it.label }, settings.updateChannel, back,
        ) { value -> viewModel.setUpdateChannel(value) }
    }
}

@Composable
private fun SettingsMain(viewModel: PhoneViewModel, session: Session, settings: Settings, onAllowNetwork: (() -> Unit)?, onOpen: (SettingsPage) -> Unit) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    Page(
        "Settings",
        bottom = {
            Footnote(R.drawable.ic_parked, "Playback is only available on a compatible car display while parked.")
            AppVersion(Modifier.align(Alignment.CenterHorizontally))
        },
    ) {
        AccountCard(session)
        if (onAllowNetwork != null) {
            Group(Modifier.padding(vertical = 18.dp)) {
                Text("Can't reach your server", style = MaterialTheme.typography.titleMedium)
                Muted("Android needs your permission before Jellyshift can use devices on your home network.", Modifier.padding(top = 4.dp, bottom = 14.dp), small = true)
                PillButton("Allow", R.drawable.ic_server, onAllowNetwork)
            }
        }
        Section("Playback") {
            SettingRow(R.drawable.ic_audio, "Audio language", Languages.audio.nameOf(settings.audioLanguage), true) { onOpen(SettingsPage.AUDIO) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_subtitles, "Subtitles", Languages.subtitles.nameOf(settings.subtitleLanguage), true) { onOpen(SettingsPage.SUBTITLES) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_speed, "Quality limit", QualityOptions.label(settings.maxBitrate), true) { onOpen(SettingsPage.QUALITY) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_signal, "Cellular bitrate limit", QualityOptions.label(settings.cellularMaxBitrate), true) { onOpen(SettingsPage.CELLULAR) }
            HorizontalDivider()
            ToggleRow(
                R.drawable.ic_styling, "Keep full anime subtitle styling",
                "Your server draws styled (ASS) subtitles into the picture. This uses more server power.",
                settings.burnInStyledSubtitles,
            ) { on -> viewModel.updateSettings { it.copy(burnInStyledSubtitles = on) } }
        }
        Section("Car screen") {
            SettingRow(R.drawable.ic_rows, "Home rows", rowsSummary(settings), true) { onOpen(SettingsPage.ROWS) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_quality, "Video controls", controlsSummary(settings), true) { onOpen(SettingsPage.CONTROLS) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_color, "Color", settings.accent.label, true) { onOpen(SettingsPage.COLOR) }
            HorizontalDivider()
            SettingRow(R.drawable.ic_text_size, "Text size", settings.textSize.label, true) { onOpen(SettingsPage.TEXT_SIZE) }
            HorizontalDivider()
            ToggleRow(R.drawable.ic_label, "Labels on covers", "Time left and how many episodes you haven't watched.", settings.coverLabels) { on ->
                viewModel.updateSettings { it.copy(coverLabels = on) }
            }
        }
        Section("Server") {
            val result = connection
            val detail = when (result) {
                ConnectionTest.Idle -> session.serverUrl.label
                ConnectionTest.Running -> "Checking…"
                is ConnectionTest.Passed -> "Connected. ${result.serverName} runs Jellyfin ${result.version}."
                is ConnectionTest.Failed -> result.message
            }
            val color = when (result) {
                is ConnectionTest.Passed -> MaterialTheme.colorScheme.tertiary
                is ConnectionTest.Failed -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            SettingRow(R.drawable.ic_antenna, "Test connection", detail, true, color, viewModel::testConnection)
            HorizontalDivider()
            SettingRow(R.drawable.ic_sign_out, "Sign out", null, false, onClick = viewModel::signOut)
        }
        Section("Android Auto") { AndroidAutoNotice() }
        Section("Updates") { Updates(viewModel, settings.updateChannel) { onOpen(SettingsPage.UPDATES) } }
    }
}

@Composable
private fun ColumnScope.Updates(viewModel: PhoneViewModel, channel: UpdateChannel, onChannel: () -> Unit) {
    val status by viewModel.update.collectAsStateWithLifecycle()
    val browser = LocalUriHandler.current
    LaunchedEffect(Unit) { viewModel.checkForUpdateOnce() }
    val update = status
    if (update is UpdateStatus.Available) {
        val kind = if (update.prerelease) "Pre-release" else "Release"
        SettingRow(R.drawable.ic_update, "Get version ${update.version}", "$kind, opens the download page on GitHub", true, MaterialTheme.colorScheme.tertiary) {
            // Phones without a browser throw here
            runCatching { browser.openUri(update.page) }
        }
        HorizontalDivider()
    }
    val detail = when (update) {
        UpdateStatus.Idle -> null
        UpdateStatus.Checking -> "Checking…"
        UpdateStatus.UpToDate -> "You have the newest version"
        UpdateStatus.NothingYet -> if (channel == UpdateChannel.RELEASE) "No full releases yet, you can switch to pre-releases below" else "Nothing's out yet"
        is UpdateStatus.Available -> "You have ${Installed ?: "an older version"}"
        is UpdateStatus.Failed -> update.message
    }
    val color = if (update is UpdateStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    SettingRow(R.drawable.ic_forward, "Check for updates", detail, false, color, viewModel::checkForUpdate)
    HorizontalDivider()
    SettingRow(R.drawable.ic_label, "Versions to check for", channel.label, true, onClick = onChannel)
}

private val Installed = Version.parseOrNull(BuildConfig.VERSION_NAME)

@Composable
private fun AppVersion(modifier: Modifier = Modifier) =
    Muted("Jellyshift v${Installed ?: BuildConfig.VERSION_NAME}" + if (BuildConfig.DEBUG) " (test build)" else "", modifier, small = true)

@Composable
private fun AccountCard(session: Session) {
    val dark = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().clip(CardShape)) {
        Image(painterResource(R.drawable.photo_account), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to dark.copy(alpha = 0.92f), 0.5f to dark.copy(alpha = 0.6f), 1f to Color.Transparent)))
        Column(Modifier.heightIn(min = 152.dp).padding(20.dp)) {
            Logo(26.dp)
            Spacer(Modifier.height(28.dp))
            Text(session.serverName, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_circle_check), null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Connected as ${session.userName}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.padding(top = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Group(content = content)
    }
}

@Composable
internal fun SettingRow(
    @DrawableRes icon: Int,
    label: String,
    value: String?,
    arrow: Boolean,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RowText(icon, label, value, Modifier.weight(1f), valueColor)
        if (arrow) Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ToggleRow(@DrawableRes icon: Int, label: String, value: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowText(icon, label, value, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun RowText(
    @DrawableRes icon: Int,
    label: String,
    value: String?,
    modifier: Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(modifier.heightIn(min = 72.dp).padding(vertical = 12.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (value != null) {
                Text(value, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = valueColor, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Pick one and save it, nothing changes if they go back instead */
@Composable
private fun <T> ChoicePage(
    title: String,
    text: String,
    note: String?,
    options: List<Pair<T, String>>,
    current: T,
    onBack: () -> Unit,
    label: (T) -> String = { "$it" },
    leading: (@Composable (T) -> Unit)? = null,
    onSave: (T) -> Unit,
) {
    // The saved one always has to be in the list, even if we don't offer it anymore
    val all = if (options.any { it.first == current }) options else options + (current to label(current))
    var picked by remember(current) { mutableStateOf(current) }
    val save = {
        onSave(picked)
        onBack()
    }
    Page(title, onBack, bottom = { PillButton("Save", R.drawable.ic_check, save) }) {
        Muted(text, Modifier.padding(top = 12.dp, bottom = 12.dp))
        Group(Modifier.selectableGroup()) {
            all.forEachIndexed { index, (value, name) ->
                if (index > 0) HorizontalDivider()
                Row(
                    Modifier.fillMaxWidth().selectable(value == picked, role = Role.RadioButton) { picked = value }.heightIn(min = 66.dp),
                    Arrangement.spacedBy(14.dp),
                    Alignment.CenterVertically,
                ) {
                    RadioButton(value == picked, onClick = null)
                    leading?.invoke(value)
                    Text(name, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        if (note != null) Muted(note, small = true)
    }
}

private fun <T> List<Pair<T, String>>.nameOf(value: T): String = firstOrNull { it.first == value }?.second ?: "$value"

private const val QUALITY_NOTE = "A lower limit uses less data and may require your Jellyfin server to convert the video."

// endregion
