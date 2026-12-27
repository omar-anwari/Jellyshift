package com.omaranwari.jellyshift.auth

import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.mappingErrors
import org.jellyfin.sdk.api.client.extensions.authenticateUserByName
import org.jellyfin.sdk.api.client.extensions.authenticateWithQuickConnect
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.ServerVersion
import org.jellyfin.sdk.model.api.AuthenticationResult

data class ServerInfo(
    val url: ServerUrl,
    val id: String,
    val name: String,
    val version: String,
    val quickConnect: Boolean,
) {
    /** The Jellyfin SDK we're pinned to is built for server 12.0 and up */
    val isOlderThanSupported: Boolean
        get() = ServerVersion.fromString(version)?.let { it < MINIMUM_VERSION } ?: false

    companion object {
        val MINIMUM_VERSION = ServerVersion(12, 0, 0, 0)
    }
}

data class QuickConnectRequest(val code: String, val secret: String) {
    override fun toString(): String = "QuickConnectRequest"
}

interface AuthGateway {
    /** Makes sure the address is a Jellyfin server we can reach before sending any credentials */
    suspend fun probe(url: ServerUrl): ServerInfo
    suspend fun signIn(server: ServerInfo, username: String, password: String): Session
    suspend fun startQuickConnect(server: ServerInfo): QuickConnectRequest

    /** Returns null while the user hasn't approved the code yet */
    suspend fun finishQuickConnect(server: ServerInfo, request: QuickConnectRequest): Session?

    /** Throws [AppError.SessionExpired] if the server doesn't accept the token anymore */
    suspend fun verify(session: Session)
    suspend fun signOut(session: Session)
}

class JellyfinAuthGateway(private val clients: JellyfinClients) : AuthGateway {
    override suspend fun probe(url: ServerUrl): ServerInfo = mappingErrors({ AppError.NotJellyfin() }) {
        val api = clients.anonymous(url)
        val info = try {
            api.systemApi.getPublicSystemInfo().content
        } catch (e: org.jellyfin.sdk.api.client.exception.InvalidStatusException) {
            // A wrong proxy path usually gives a 404, a 5xx is a real server problem
            throw if (e.status >= 500) AppError.Server(e.status) else AppError.NotJellyfin(e)
        }
        val id = info.id
        val version = info.version
        if (id.isNullOrEmpty() || version.isNullOrEmpty()) throw AppError.NotJellyfin()
        val quickConnect = try {
            api.authenticationApi.getQuickConnectEnabled().content
        } catch (_: org.jellyfin.sdk.api.client.exception.InvalidStatusException) {
            false
        }
        ServerInfo(url, id, info.serverName ?: url.url.host, version, quickConnect)
    }

    override suspend fun signIn(server: ServerInfo, username: String, password: String): Session =
        mappingErrors({ AppError.InvalidCredentials() }) {
            clients.anonymous(server.url).authenticationApi
                .authenticateUserByName(username = username, password = password)
                .content.toSession(server)
        }

    override suspend fun startQuickConnect(server: ServerInfo): QuickConnectRequest = mappingErrors {
        clients.anonymous(server.url).authenticationApi.initiateQuickConnect().content
            .let { QuickConnectRequest(it.code, it.secret) }
    }

    override suspend fun finishQuickConnect(server: ServerInfo, request: QuickConnectRequest): Session? =
        mappingErrors {
            val api = clients.anonymous(server.url).authenticationApi
            if (!api.getQuickConnectState(request.secret).content.authenticated) return@mappingErrors null
            api.authenticateWithQuickConnect(request.secret).content.toSession(server)
        }

    override suspend fun verify(session: Session) {
        mappingErrors { clients.forSession(session).userApi.getCurrentUser() }
    }

    override suspend fun signOut(session: Session) {
        mappingErrors { clients.forSession(session).sessionApi.reportSessionEnded() }
    }

    private fun AuthenticationResult.toSession(server: ServerInfo): Session {
        val user = user ?: throw AppError.NotJellyfin()
        return Session(
            serverUrl = server.url,
            serverId = server.id,
            serverName = server.name,
            userId = user.id,
            userName = user.name.orEmpty(),
            accessToken = accessToken ?: throw AppError.NotJellyfin(),
        )
    }
}
