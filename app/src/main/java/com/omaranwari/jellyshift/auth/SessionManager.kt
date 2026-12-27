package com.omaranwari.jellyshift.auth

import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.catching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class SessionManager(
    private val store: SessionStore,
    private val gateway: AuthGateway,
    private val scope: CoroutineScope,
    /** Stops playback and clears the user's caches, runs before the credentials are dropped */
    private val onSessionEnding: suspend (session: Session, signedOut: Boolean) -> Unit,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()

    val currentSession: Session? get() = (_state.value as? SessionState.SignedIn)?.session

    fun requireSession(): Session = currentSession ?: throw AppError.SessionExpired()

    suspend fun restore() = mutex.withLock {
        if (_state.value != SessionState.Loading) return@withLock
        _state.value = store.load()?.let(SessionState::SignedIn) ?: SessionState.SignedOut()
    }

    suspend fun signIn(session: Session) = mutex.withLock {
        store.save(session)
        _state.value = SessionState.SignedIn(session)
    }

    suspend fun signOut() = mutex.withLock {
        val session = currentSession ?: return@withLock
        onSessionEnding(session, true)
        _state.value = SessionState.SignedOut()
        store.clear()
        // Best effort, signing out has to work offline too
        scope.launch { withTimeoutOrNull(SIGN_OUT_TIMEOUT_MS) { catching { gateway.signOut(session) } } }
        Unit
    }

    /** Called when the server rejects [rejected], a newer session is left alone */
    fun onUnauthorized(rejected: Session) {
        scope.launch {
            mutex.withLock {
                if (currentSession?.accessToken != rejected.accessToken) return@withLock
                onSessionEnding(rejected, false)
                _state.value = SessionState.SignedOut(expired = true)
                store.clear()
            }
        }
    }

    /** Runs a request for the signed-in user and ends the session if the server rejects the token */
    suspend fun <T> withSession(block: suspend (Session) -> T): T {
        val session = requireSession()
        return try {
            block(session)
        } catch (e: AppError.SessionExpired) {
            onUnauthorized(session)
            throw e
        }
    }

    private companion object {
        const val SIGN_OUT_TIMEOUT_MS = 5_000L
    }
}
