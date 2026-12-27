package com.omaranwari.jellyshift

import android.content.Context
import android.os.Build
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import coil3.SingletonImageLoader
import com.omaranwari.jellyshift.auth.AuthInterceptor
import com.omaranwari.jellyshift.auth.EncryptedSessionStore
import com.omaranwari.jellyshift.auth.JellyfinAuthGateway
import com.omaranwari.jellyshift.auth.KeystoreCipher
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.catalog.JellyfinCatalogRepository
import com.omaranwari.jellyshift.catalog.ReconcilingCatalogRepository
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.core.LocalNetworkAccess
import com.omaranwari.jellyshift.core.NetworkStatus
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.SettingsStore
import com.omaranwari.jellyshift.core.UpdateChecker
import com.omaranwari.jellyshift.core.Version
import com.omaranwari.jellyshift.host.AndroidAutoHost
import com.omaranwari.jellyshift.host.HostIntegration
import com.omaranwari.jellyshift.playback.CheckpointKey
import com.omaranwari.jellyshift.playback.DataStoreCheckpointStore
import com.omaranwari.jellyshift.playback.DecoderSupport
import com.omaranwari.jellyshift.playback.ExoPlayerEngine
import com.omaranwari.jellyshift.playback.JellyfinPlaybackGateway
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo

/** Creates and holds the app's single instances */
class AppContainer(private val context: Context) {
    /** Outlives the screens, so reports and sign-out still finish after the UI is gone */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun dataStore(name: String) =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile(name) }

    val settings = SettingsStore(dataStore("settings"))
    /** For things that can't wait for the file to be read */
    val currentSettings: StateFlow<Settings> = settings.settings.stateIn(appScope, SharingStarted.Eagerly, Settings())
    private val checkpoints = DataStoreCheckpointStore(dataStore("checkpoints"))

    @Volatile
    private var installationId = ""
    private val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}"
    private val clientInfo = ClientInfo(CLIENT_NAME, BuildConfig.VERSION_NAME)

    private val baseClient = JellyfinClients.baseHttpClient()
    private val clients = JellyfinClients(baseClient, clientInfo) { DeviceInfo(installationId, deviceName) }
    val authGateway = JellyfinAuthGateway(clients)
    val updates = UpdateChecker(baseClient, checkNotNull(Version.parseOrNull(BuildConfig.VERSION_NAME)))

    val sessions: SessionManager = SessionManager(
        store = EncryptedSessionStore(dataStore("session"), KeystoreCipher()),
        gateway = authGateway,
        scope = appScope,
        onSessionEnding = { session, signedOut ->
            withContext(Dispatchers.Main.immediate) { playback.exit() }
            clearArtwork()
            // If the session expired the same user will sign in again and still wants their position
            if (signedOut) checkpoints.clearUser(session.serverId, session.userId)
        },
    )

    /** For artwork, playlists, segments and subtitles */
    val mediaClient = baseClient.newBuilder()
        .addInterceptor(
            AuthInterceptor(CLIENT_NAME, BuildConfig.VERSION_NAME, deviceName, { installationId }) {
                sessions.currentSession
            },
        )
        .build()

    val catalog = ReconcilingCatalogRepository(JellyfinCatalogRepository(clients, sessions)) {
        sessions.currentSession?.let { checkpoints.snapshot(it.serverId, it.userId) }.orEmpty()
    }

    /** The real car, [CarScreenActivity] tells it which display it's on */
    val carHost = AndroidAutoHost(context)
    val localNetwork = LocalNetworkAccess(context, appScope) { sessions.currentSession?.serverUrl?.url?.host }
    private val network = NetworkStatus(context)
    private val decoders by lazy { DecoderSupport.detect() }

    val playback: PlaybackCoordinator = PlaybackCoordinator(
        host = HostIntegration.createMonitor(carHost),
        gateway = JellyfinPlaybackGateway(clients, sessions, { settings.settings.first() }, { decoders }),
        engineFactory = { item, listener -> ExoPlayerEngine(context, mediaClient, item, currentSettings.value.skipMs, listener) },
        checkpoints = checkpoints,
        checkpointKey = { itemId -> sessions.currentSession?.let { CheckpointKey(it.serverId, it.userId, itemId) } },
        bitrateCap = {
            val current = settings.settings.first()
            listOfNotNull(
                current.maxBitrate,
                current.cellularMaxBitrate.takeIf { network.isCellular },
            ).minOrNull()
        },
        onSessionRejected = { sessions.currentSession?.let(sessions::onUnauthorized) },
        scope = appScope,
        reportingScope = appScope,
    )

    fun start() {
        appScope.launch {
            installationId = settings.installationId()
            sessions.restore()
        }
    }

    private suspend fun clearArtwork() = withContext(Dispatchers.IO) {
        SingletonImageLoader.get(context).run {
            memoryCache?.clear()
            diskCache?.clear()
        }
        Unit
    }

    private companion object {
        const val CLIENT_NAME = "Jellyshift"
    }
}
