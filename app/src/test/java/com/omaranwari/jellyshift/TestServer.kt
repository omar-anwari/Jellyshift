package com.omaranwari.jellyshift

import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.auth.AuthGateway
import com.omaranwari.jellyshift.auth.JellyfinAuthGateway
import com.omaranwari.jellyshift.auth.SessionStore
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.core.ServerUrl
import kotlinx.coroutines.CoroutineScope
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

/** An HTTPS server behind a proxy path, and clients that trust it */
class TestServer : AutoCloseable {
    val server = MockWebServer().apply {
        useHttps(serverTls.sslSocketFactory())
        start()
    }
    val url = ServerUrl.parseOrNull("https://localhost:${server.port}/jellyfin")!!
    val httpClient: OkHttpClient = JellyfinClients.baseHttpClient().newBuilder()
        .sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager)
        .build()
    val clients = clients(httpClient)

    fun clients(client: OkHttpClient) =
        JellyfinClients(client, ClientInfo("Jellyshift", "test")) { DeviceInfo("device-1", "Test phone") }

    val session = Session(url, "server-1", "Test server", UUID(0, 1), "tester", "secret-token")

    fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    override fun close() = server.close()

    private companion object {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    }
}

class MemorySessionStore(var saved: Session? = null) : SessionStore {
    override suspend fun load() = saved
    override suspend fun save(session: Session) {
        saved = session
    }

    override suspend fun clear() {
        saved = null
    }
}

fun TestServer.sessionManager(
    scope: CoroutineScope,
    store: SessionStore = MemorySessionStore(session),
    gateway: AuthGateway = JellyfinAuthGateway(clients),
    onEnding: (Session, Boolean) -> Unit = { _, _ -> },
) = SessionManager(store, gateway, scope) { session, signedOut -> onEnding(session, signedOut) }
