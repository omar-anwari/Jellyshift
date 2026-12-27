package com.omaranwari.jellyshift.ui.phone

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omaranwari.jellyshift.auth.AuthGateway
import com.omaranwari.jellyshift.auth.ServerInfo
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.SettingsStore
import com.omaranwari.jellyshift.core.UpdateChannel
import com.omaranwari.jellyshift.core.UpdateStatus
import com.omaranwari.jellyshift.core.asAppError
import com.omaranwari.jellyshift.core.catching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SignInState(
    /** What was typed when [server] or [error] came back, they don't count for any other address */
    val address: String = "",
    val server: ServerInfo? = null,
    /** True once they moved on from the address to the username and password */
    val confirmed: Boolean = false,
    val busy: Boolean = false,
    val error: String? = null,
    val quickConnectCode: String? = null,
)

sealed interface ConnectionTest {
    data object Idle : ConnectionTest
    data object Running : ConnectionTest
    data class Passed(val serverName: String, val version: String) : ConnectionTest
    data class Failed(val message: String) : ConnectionTest
}

class PhoneViewModel(
    private val sessions: SessionManager,
    private val gateway: AuthGateway,
    private val settingsStore: SettingsStore,
    private val findUpdate: suspend (UpdateChannel) -> UpdateStatus,
) : ViewModel() {
    val session = sessions.state

    private val _signIn = MutableStateFlow(SignInState())
    val signIn: StateFlow<SignInState> = _signIn.asStateFlow()

    private val _connection = MutableStateFlow<ConnectionTest>(ConnectionTest.Idle)
    val connection: StateFlow<ConnectionTest> = _connection.asStateFlow()

    private val _update = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val update: StateFlow<UpdateStatus> = _update.asStateFlow()
    private var updateCheck: Job? = null

    val settings: StateFlow<Settings> =
        settingsStore.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    private var quickConnect: Job? = null

    /** Only looks for the server unless [proceed] is true, then it also goes on to the sign-in form */
    fun checkServer(address: String, proceed: Boolean) {
        val state = _signIn.value
        if (state.busy) return
        if (proceed && state.server != null && state.address == address) {
            _signIn.update { it.copy(confirmed = true) }
            return
        }
        when (val parsed = ServerUrl.parse(address)) {
            is ServerUrl.ParseResult.Invalid -> _signIn.value = SignInState(address, error = parsed.message)
            is ServerUrl.ParseResult.Valid -> {
                _signIn.value = SignInState(address)
                attempt {
                    val server = gateway.probe(parsed.serverUrl)
                    _signIn.update { it.copy(server = server, confirmed = proceed) }
                }
            }
        }
    }

    fun changeServer() {
        quickConnect?.cancel()
        _signIn.update { it.copy(confirmed = false, error = null, quickConnectCode = null) }
    }

    /** The password goes straight to the server and isn't kept */
    fun signIn(username: String, password: String) {
        val server = _signIn.value.server ?: return
        quickConnect?.cancel()
        attempt { finish(gateway.signIn(server, username.trim(), password)) }
    }

    fun startQuickConnect() {
        val server = _signIn.value.server ?: return
        quickConnect?.cancel()
        quickConnect = viewModelScope.launch {
            _signIn.update { it.copy(error = null, quickConnectCode = null) }
            catching {
                val request = gateway.startQuickConnect(server)
                _signIn.update { it.copy(quickConnectCode = request.code) }
                repeat(QUICK_CONNECT_POLLS) {
                    delay(QUICK_CONNECT_INTERVAL_MS)
                    gateway.finishQuickConnect(server, request)?.let { return@catching it }
                }
                null
            }.fold(
                onSuccess = { session ->
                    if (session != null) finish(session) else quickConnectFailed("That code has expired. Try again.")
                },
                onFailure = { quickConnectFailed(it.asAppError.userMessage) },
            )
        }
    }

    fun cancelQuickConnect() {
        quickConnect?.cancel()
        _signIn.update { it.copy(quickConnectCode = null) }
    }

    private fun quickConnectFailed(message: String) =
        _signIn.update { it.copy(quickConnectCode = null, error = message) }

    fun testConnection() {
        if (_connection.value == ConnectionTest.Running) return
        viewModelScope.launch {
            _connection.value = ConnectionTest.Running
            _connection.value = catching {
                sessions.withSession { session ->
                    val server = gateway.probe(session.serverUrl)
                    gateway.verify(session)
                    server
                }
            }.fold(
                onSuccess = { ConnectionTest.Passed(it.name, it.version) },
                onFailure = { ConnectionTest.Failed(it.asAppError.userMessage) },
            )
        }
    }

    /** Once each time the app starts, after that they can tap it */
    fun checkForUpdateOnce() {
        if (_update.value == UpdateStatus.Idle) checkForUpdate()
    }

    fun checkForUpdate() = lookForUpdate {}

    fun setUpdateChannel(channel: UpdateChannel) = lookForUpdate { settingsStore.update { it.copy(updateChannel = channel) } }

    private fun lookForUpdate(before: suspend () -> Unit) {
        // An answer for the other channel can't come in late and replace the new one
        updateCheck?.cancel()
        _update.value = UpdateStatus.Checking
        updateCheck = viewModelScope.launch {
            before()
            _update.value = findUpdate(settingsStore.settings.first().updateChannel)
        }
    }

    fun signOut() {
        viewModelScope.launch {
            sessions.signOut()
            _signIn.value = SignInState()
            _connection.value = ConnectionTest.Idle
        }
    }

    fun updateSettings(transform: (Settings) -> Settings) {
        viewModelScope.launch { settingsStore.update(transform) }
    }

    private suspend fun finish(session: Session) {
        sessions.signIn(session)
        _signIn.value = SignInState()
        _connection.value = ConnectionTest.Idle
    }

    private fun attempt(block: suspend () -> Unit) {
        if (_signIn.value.busy) return
        viewModelScope.launch {
            _signIn.update { it.copy(busy = true, error = null) }
            val error = catching { block() }.exceptionOrNull()?.asAppError?.userMessage
            _signIn.update { it.copy(busy = false, error = error) }
        }
    }

    private companion object {
        const val QUICK_CONNECT_INTERVAL_MS = 3_000L
        const val QUICK_CONNECT_POLLS = 100
    }
}
