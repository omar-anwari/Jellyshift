package com.omaranwari.jellyshift.auth

import okhttp3.Interceptor
import okhttp3.Response
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder

/**
 * Adds the Jellyfin authorization header to artwork, playlist, segment and subtitle requests, but only
 * for the origin of the server you're signed in to. It's an application interceptor, so OkHttp drops the
 * header when it follows a redirect to another host
 */
class AuthInterceptor(
    private val clientName: String,
    private val clientVersion: String,
    private val deviceName: String,
    private val deviceId: () -> String,
    private val session: () -> Session?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val session = session()
        if (session == null || !session.serverUrl.isSameOrigin(request.url)) return chain.proceed(request)
        val header = AuthorizationHeaderBuilder.buildHeader(
            clientName = clientName,
            clientVersion = clientVersion,
            deviceId = deviceId(),
            deviceName = deviceName,
            accessToken = session.accessToken,
        )
        return chain.proceed(request.newBuilder().header("Authorization", header).build())
    }
}
