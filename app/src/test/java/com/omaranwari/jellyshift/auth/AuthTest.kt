package com.omaranwari.jellyshift.auth

import com.omaranwari.jellyshift.MemorySessionStore
import com.omaranwari.jellyshift.TestServer
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.sessionManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import mockwebserver3.MockResponse

@OptIn(ExperimentalCoroutinesApi::class)
class AuthTest {
    private val test = TestServer()
    private val gateway = JellyfinAuthGateway(test.clients)
    private val server = ServerInfo(test.url, "server-1", "Test server", "12.4.0", quickConnect = true)

    @After
    fun close() = test.close()

    private inline fun <reified E : AppError> assertFails(crossinline block: suspend () -> Unit) = runBlocking {
        try {
            block()
        } catch (e: AppError) {
            assertTrue("expected ${E::class.simpleName}, got $e", e is E)
            return@runBlocking
        }
        fail("expected ${E::class.simpleName}")
    }

    @Test
    fun `probes and signs in below the proxy path`() = runBlocking {
        test.server.enqueue(test.json("""{"Id":"server-1","ServerName":"Home","Version":"12.4.0"}"""))
        test.server.enqueue(test.json("true"))
        val info = gateway.probe(test.url)
        assertEquals("Home", info.name)
        assertTrue(info.quickConnect)
        assertFalse(info.isOlderThanSupported)
        val probe = test.server.takeRequest()
        assertEquals("/jellyfin/System/Info/Public", probe.url.encodedPath)
        assertFalse("no token is sent before signing in", probe.headers["Authorization"]!!.contains("Token="))
        test.server.takeRequest()

        test.server.enqueue(test.json(AUTHENTICATED, code = 200))
        val session = gateway.signIn(server, "tester", "hunter2")
        assertEquals("new-token", session.accessToken)
        val request = test.server.takeRequest()
        assertEquals("/jellyfin/Users/AuthenticateByName", request.url.encodedPath)
        assertTrue(request.headers["Authorization"]!!.contains("""DeviceId="device-1""""))
        assertFalse("tokens never reach logs", session.toString().contains("new-token"))
    }

    @Test
    fun `explains each kind of failure`() {
        test.server.enqueue(MockResponse(code = 401))
        assertFails<AppError.InvalidCredentials> { gateway.signIn(server, "tester", "wrong") }
        test.server.enqueue(MockResponse(code = 401))
        assertFails<AppError.SessionExpired> { gateway.verify(test.session) }
        test.server.enqueue(MockResponse(code = 404))
        assertFails<AppError.NotJellyfin> { gateway.probe(test.url) }
        test.server.enqueue(MockResponse(code = 200, body = "<html>router</html>"))
        assertFails<AppError.NotJellyfin> { gateway.probe(test.url) }
        test.server.enqueue(MockResponse(code = 503))
        assertFails<AppError.Server> { gateway.probe(test.url) }
        assertFails<AppError.Unreachable> { gateway.probe(ServerUrl.parseOrNull("https://localhost:1")!!) }
        // A client without the test certificate has to refuse the connection
        val untrusting = JellyfinAuthGateway(test.clients(JellyfinClients.baseHttpClient()))
        assertFails<AppError.Tls> { untrusting.probe(test.url) }
    }

    @Test
    fun `quick connect waits for approval`() = runBlocking {
        val request = QuickConnectRequest("123456", "quick-secret")
        test.server.enqueue(test.json(quickConnect(false)))
        assertNull(gateway.finishQuickConnect(server, request))
        test.server.enqueue(test.json(quickConnect(true)))
        test.server.enqueue(test.json(AUTHENTICATED))
        assertEquals("new-token", gateway.finishQuickConnect(server, request)?.accessToken)
    }

    @Test
    fun `media requests carry the token only to the signed-in server`() {
        val client = test.httpClient.newBuilder()
            .addInterceptor(AuthInterceptor("Jellyshift", "test", "Test phone", { "device-1" }) { test.session })
            .build()
        TestServer().use { other ->
            fun get(url: String) = client.newCall(Request.Builder().url(url).build()).execute().close()

            test.server.enqueue(MockResponse(code = 200))
            get("${test.url}Items/1/Images/Primary")
            assertTrue(test.server.takeRequest().headers["Authorization"]!!.contains("secret-token"))

            other.server.enqueue(MockResponse(code = 200))
            get(other.url.toString())
            assertNull(other.server.takeRequest().headers["Authorization"])

            test.server.enqueue(MockResponse.Builder().code(302).setHeader("Location", other.url.toString()).build())
            other.server.enqueue(MockResponse(code = 200))
            get("${test.url}Videos/1/stream")
            test.server.takeRequest()
            assertNull("redirects to another origin lose the token", other.server.takeRequest().headers["Authorization"])
        }
    }

    @Test
    fun `a session survives a restart and signing out removes it`() = runTest(UnconfinedTestDispatcher()) {
        val store = MemorySessionStore()
        test.sessionManager(backgroundScope, store).apply {
            restore()
            assertEquals(SessionState.SignedOut(), state.value)
            signIn(test.session)
        }
        val ended = mutableListOf<Boolean>()
        val restarted = test.sessionManager(backgroundScope, store) { _, signedOut -> ended += signedOut }
        restarted.restore()
        assertEquals(SessionState.SignedIn(test.session), restarted.state.value)
        restarted.signOut()
        assertEquals(SessionState.SignedOut(), restarted.state.value)
        assertNull(store.saved)
        assertEquals(listOf(true), ended)
    }

    @Test
    fun `a rejected token signs out, but never a newer session`() = runTest(UnconfinedTestDispatcher()) {
        val store = MemorySessionStore(test.session)
        val sessions = test.sessionManager(backgroundScope, store)
        sessions.restore()
        val newer = test.session.copy(accessToken = "newer")
        sessions.signIn(newer)
        sessions.onUnauthorized(test.session)
        assertEquals(newer, sessions.currentSession)
        sessions.onUnauthorized(newer)
        assertEquals(SessionState.SignedOut(expired = true), sessions.state.value)
        assertNull(store.saved)
    }

    private fun quickConnect(authenticated: Boolean) =
        """{"Authenticated":$authenticated,"Secret":"quick-secret","Code":"123456","DeviceId":"device-1","DeviceName":"Test phone","AppName":"Jellyshift","AppVersion":"test","DateAdded":"2026-01-01T00:00:00Z"}"""

    private companion object {
        const val AUTHENTICATED =
            """{"User":{"Id":"00000000000000000000000000000001","Name":"tester","HasPassword":true,"HasConfiguredPassword":true,"HasConfiguredEasyPassword":false},"AccessToken":"new-token","ServerId":"server-1"}"""
    }
}
