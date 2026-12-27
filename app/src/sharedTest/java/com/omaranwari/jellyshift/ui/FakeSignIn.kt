package com.omaranwari.jellyshift.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.omaranwari.jellyshift.auth.AuthGateway
import com.omaranwari.jellyshift.auth.QuickConnectRequest
import com.omaranwari.jellyshift.auth.ServerInfo
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.auth.SessionStore
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.SettingsStore
import com.omaranwari.jellyshift.core.UpdateChannel
import com.omaranwari.jellyshift.core.UpdateStatus
import com.omaranwari.jellyshift.ui.phone.PhoneViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File

/** Finds any server but every sign-in fails, so the form stays on screen */
class FakeAuthGateway : AuthGateway {
    val attempts = mutableListOf<Pair<String, String>>()

    override suspend fun probe(url: ServerUrl) = ServerInfo(url, "server", "Test server", "12.4.0", true)

    override suspend fun signIn(server: ServerInfo, username: String, password: String): Session {
        attempts += username to password
        throw AppError.Unreachable()
    }

    override suspend fun startQuickConnect(server: ServerInfo): QuickConnectRequest = error("not used")
    override suspend fun finishQuickConnect(server: ServerInfo, request: QuickConnectRequest): Session? = null
    override suspend fun verify(session: Session) = Unit
    override suspend fun signOut(session: Session) = Unit
}

/** Signed out unless there's a [session] */
fun signInViewModel(
    gateway: AuthGateway,
    folder: File,
    session: Session? = null,
    findUpdate: suspend (UpdateChannel) -> UpdateStatus = { UpdateStatus.UpToDate },
): PhoneViewModel {
    val store = object : SessionStore {
        override suspend fun load(): Session? = session
        override suspend fun save(session: Session) = Unit
        override suspend fun clear() = Unit
    }
    val sessions = SessionManager(store, gateway, CoroutineScope(Dispatchers.Main)) { _, _ -> }
    runBlocking { sessions.restore() }
    val settings = SettingsStore(PreferenceDataStoreFactory.create { File(folder, "settings.preferences_pb") })
    return PhoneViewModel(sessions, gateway, settings, findUpdate)
}
