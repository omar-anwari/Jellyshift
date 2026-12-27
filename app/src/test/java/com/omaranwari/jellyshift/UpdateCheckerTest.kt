package com.omaranwari.jellyshift

import com.omaranwari.jellyshift.core.UpdateChannel
import com.omaranwari.jellyshift.core.UpdateChecker
import com.omaranwari.jellyshift.core.UpdateStatus
import com.omaranwari.jellyshift.core.Version
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class UpdateCheckerTest {
    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private fun release(tag: String, prerelease: Boolean, draft: Boolean = false) =
        """{"tag_name":"$tag","prerelease":$prerelease,"draft":$draft,"html_url":"https://example.com/not-ours"}"""

    private fun check(channel: UpdateChannel, vararg releases: String, current: String = "0.1.0", code: Int = 200) = runBlocking {
        server.enqueue(MockResponse.Builder().code(code).body(releases.joinToString(",", "[", "]")).build())
        UpdateChecker(OkHttpClient(), Version.parseOrNull(current)!!, server.url("/")).check(channel)
    }

    @Test
    fun `finds the pre-release, but only when they want those`() {
        val published = release("v0.2.0", prerelease = true)
        val found = check(UpdateChannel.PRERELEASE, published) as UpdateStatus.Available
        assertEquals(UpdateStatus.Available(Version(0, 2, 0), prerelease = true), found)
        assertEquals("https://github.com/omar-anwari/Jellyshift/releases/tag/v0.2.0", found.page)
        assertEquals(UpdateStatus.NothingYet, check(UpdateChannel.RELEASE, published))
        assertEquals(UpdateStatus.UpToDate, check(UpdateChannel.PRERELEASE, published, current = "0.2.0"))
        assertEquals("an older one isn't an update", UpdateStatus.UpToDate, check(UpdateChannel.PRERELEASE, published, current = "0.3.0"))
        val request = server.takeRequest()
        assertEquals("/repos/omar-anwari/Jellyshift/releases", request.url.encodedPath)
        assertNull(request.headers["Authorization"])
    }

    @Test
    fun `picks the highest number, not the latest date`() {
        val all = arrayOf(
            release("v0.2.1", false), release("v0.10.0", false), release("v0.9.0", false),
            release("v0.11.0", true), release("v9.0.0", false, draft = true), release("nightly", false),
        )
        assertEquals(UpdateStatus.Available(Version(0, 10, 0), false), check(UpdateChannel.RELEASE, *all))
        assertEquals(UpdateStatus.Available(Version(0, 11, 0), true), check(UpdateChannel.PRERELEASE, *all))
    }

    @Test
    fun `says what went wrong`() {
        assertTrue((check(UpdateChannel.RELEASE, code = 403) as UpdateStatus.Failed).message.contains("too many"))
        assertTrue((check(UpdateChannel.RELEASE, code = 500) as UpdateStatus.Failed).message.contains("500"))
        assertTrue((check(UpdateChannel.RELEASE, "nope") as UpdateStatus.Failed).message.contains("sense"))
        val address = server.url("/")
        server.close()
        val offline = runBlocking { UpdateChecker(OkHttpClient(), Version(0, 1, 0), address).check(UpdateChannel.RELEASE) }
        assertTrue((offline as UpdateStatus.Failed).message.contains("reach GitHub"))
    }

    @Test
    fun `reads tags and our own version`() {
        assertEquals(Version(0, 2, 0), Version.parseOrNull("v0.2.0"))
        assertEquals(Version(0, 1, 0), Version.parseOrNull("0.1.0-debug"))
        for (bad in listOf("", "v1", "1.2", "v1.2.3/../x", "99999.0.0")) assertNull(bad, Version.parseOrNull(bad))
        assertTrue(Version.parseOrNull(BuildConfig.VERSION_NAME) != null)
    }
}
