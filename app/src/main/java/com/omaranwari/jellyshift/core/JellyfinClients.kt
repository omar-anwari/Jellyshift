package com.omaranwari.jellyshift.core

import com.omaranwari.jellyshift.auth.Session
import okhttp3.OkHttpClient
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo

/** Creates the SDK clients, everything above the gateways uses app models instead */
class JellyfinClients(
    httpClient: OkHttpClient,
    private val clientInfo: ClientInfo,
    private val deviceInfo: () -> DeviceInfo,
) {
    private val factory = OkHttpFactory(httpClient)

    @Volatile
    private var cached: Pair<Session, ApiClient>? = null

    val deviceId: String get() = deviceInfo().id

    fun anonymous(url: ServerUrl): ApiClient = create(url, null)

    fun forSession(session: Session): ApiClient {
        cached?.let { (key, client) -> if (key == session) return client }
        return create(session.serverUrl, session.accessToken).also { cached = session to it }
    }

    private fun create(url: ServerUrl, token: String?): ApiClient =
        factory.create(url.toString(), token, clientInfo, deviceInfo(), HttpClientOptions(), factory)

    companion object {
        /** Base HTTP client, uses the platform's TLS validation and never redirects from HTTPS to HTTP */
        fun baseHttpClient(): OkHttpClient = OkHttpClient.Builder().followSslRedirects(false).build()
    }
}
