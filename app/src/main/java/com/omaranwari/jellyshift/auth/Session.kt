package com.omaranwari.jellyshift.auth

import com.omaranwari.jellyshift.core.ServerUrl
import java.util.UUID

data class Session(
    val serverUrl: ServerUrl,
    val serverId: String,
    val serverName: String,
    val userId: UUID,
    val userName: String,
    val accessToken: String,
) {
    /** Never print the token */
    override fun toString(): String = "Session(serverId=$serverId, userId=$userId)"
}

sealed interface SessionState {
    data object Loading : SessionState
    data class SignedOut(val expired: Boolean = false) : SessionState
    data class SignedIn(val session: Session) : SessionState
}

interface SessionStore {
    suspend fun load(): Session?
    suspend fun save(session: Session)
    suspend fun clear()
}
