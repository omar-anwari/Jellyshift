package com.omaranwari.jellyshift

import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.JellyfinCatalogRepository
import com.omaranwari.jellyshift.catalog.LibrarySort
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.playback.DecoderSupport
import com.omaranwari.jellyshift.playback.DeliveryMethod
import com.omaranwari.jellyshift.playback.EmbeddedTrack
import com.omaranwari.jellyshift.playback.JellyfinPlaybackGateway
import com.omaranwari.jellyshift.playback.PlaybackReport
import com.omaranwari.jellyshift.playback.StreamRequest
import com.omaranwari.jellyshift.playback.directStream
import com.omaranwari.jellyshift.playback.episode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.UUID

/** The real gateways against responses recorded from a Jellyfin 12.4 server */
class JellyfinHttpTest {
    private val test = TestServer()
    private val sessions: SessionManager =
        test.sessionManager(CoroutineScope(Dispatchers.Unconfined)).also { runBlocking { it.restore() } }
    private val decoders = DecoderSupport(setOf("h264"), setOf("aac"), hevc10Bit = false)
    private val gateway = JellyfinPlaybackGateway(test.clients, sessions, { Settings() }, { decoders })
    private val catalog = JellyfinCatalogRepository(test.clients, sessions)

    @After
    fun close() = test.close()

    private fun fixture(name: String) =
        test.json(checkNotNull(javaClass.getResource("/jellyfin/$name")).readText())

    private fun RecordedRequest.json() = Json.parseToJsonElement(checkNotNull(body).utf8()).jsonObject
    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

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
    fun `asks for a stream at the resume position and uses the returned source`() = runBlocking {
        test.server.enqueue(fixture("playback-info.json"))
        val item = episode()
        val stream = gateway.negotiate(
            StreamRequest(item, 90_000, audioIndex = 2, subtitleIndex = 3, maxBitrate = 3_000_000),
        )
        val request = test.server.takeRequest()
        assertEquals("/jellyfin/Items/${item.id}/PlaybackInfo", request.url.encodedPath)
        assertTrue(request.headers["Authorization"]!!.contains("secret-token"))
        request.json().let {
            assertEquals("900000000", it.text("StartTimeTicks"))
            assertEquals("3000000", it.text("MaxStreamingBitrate"))
            assertEquals("2", it.text("AudioStreamIndex"))
            assertEquals("3", it.text("SubtitleStreamIndex"))
        }
        assertEquals(DeliveryMethod.DIRECT_PLAY, stream.method)
        assertTrue(stream.url.startsWith("${test.url}Videos/${item.id}/stream?static=true"))
        assertEquals(EmbeddedTrack(ordinal = 1, count = 2), stream.embeddedAudio)
        val subtitle = checkNotNull(stream.sideloadedSubtitle).url
        assertTrue(subtitle.startsWith("${test.url}Videos/"))
        for (url in listOf(stream.url, subtitle)) {
            assertFalse("no token in the address", url.contains("secret"))
            assertFalse("no file path in the address", url.contains("private"))
        }
    }

    @Test
    fun `says which version a picked track belongs to`() = runBlocking {
        val item = episode().copy(mediaSourceId = "version")
        for ((request, expected) in listOf(StreamRequest(item, 0, audioIndex = 2) to "version", StreamRequest(item, 0) to null)) {
            test.server.enqueue(fixture("playback-info.json"))
            gateway.negotiate(request)
            assertEquals(expected, test.server.takeRequest().json()["MediaSourceId"]?.jsonPrimitive?.contentOrNull)
        }
    }

    @Test
    fun `reads the tracks of an item and what plays by default`() = runBlocking {
        val sources = checkNotNull(javaClass.getResource("/jellyfin/playback-info.json")).readText()
        val source = Json.parseToJsonElement(sources).jsonObject.getValue("MediaSources").toString()
        test.server.enqueue(test.json("""{"Id":"${UUID(1, 2)}","Type":"Episode","MediaType":"Video","Name":"Pilot","MediaSources":$source}"""))
        val item = catalog.item(UUID(1, 2))
        assertEquals("5ef80fd15d545863170e0948a61fc07f", item.mediaSourceId)
        assertEquals("Japanese - AAC - Stereo", item.audioStreams.first().label)
        assertTrue(item.audioStreams.any { it.index == item.defaultAudio })
    }

    @Test
    fun `reports positions in ticks with the item, source and play session`() = runBlocking {
        val report = PlaybackReport(episode(), directStream("play-1"), 90_000, isPaused = false)
        val calls = listOf<Pair<String, suspend () -> Unit>>(
            "/jellyfin/Sessions/Playing" to { gateway.reportStart(report) },
            "/jellyfin/Sessions/Playing/Progress" to { gateway.reportProgress(report) },
            "/jellyfin/Sessions/Playing/Stopped" to { gateway.reportStopped(report) },
        )
        for ((path, call) in calls) {
            test.server.enqueue(MockResponse(code = 204))
            call()
            val request = test.server.takeRequest()
            assertEquals(path, request.url.encodedPath)
            request.json().let {
                assertEquals("900000000", it.text("PositionTicks"))
                assertEquals(report.item.id, UUID.fromString(it.text("ItemId")))
                assertEquals("source", it.text("MediaSourceId"))
                assertEquals("play-1", it.text("PlaySessionId"))
            }
        }
    }

    @Test
    fun `ends a conversion on the server`() = runBlocking {
        test.server.enqueue(MockResponse(code = 204))
        gateway.stopEncoding("play-1")
        val request = test.server.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("/jellyfin/Videos/ActiveEncodings", request.url.encodedPath)
        assertEquals("play-1", request.url.queryParameter("playSessionId"))
        assertEquals("device-1", request.url.queryParameter("deviceId"))
    }

    @Test
    fun `turns failures into messages, and a rejected token into signing out`() {
        val request = StreamRequest(episode(), 0)
        test.server.enqueue(MockResponse(code = 500))
        assertFails<AppError.Server> { gateway.negotiate(request) }
        test.server.enqueue(test.json("""{"MediaSources":[],"ErrorCode":"NoCompatibleStream"}"""))
        assertFails<AppError.NoCompatibleStream> { gateway.negotiate(request) }
        assertTrue(sessions.state.value is SessionState.SignedIn)
        test.server.enqueue(MockResponse(code = 401))
        assertFails<AppError.SessionExpired> { gateway.negotiate(request) }
        assertEquals(SessionState.SignedOut(expired = true), sessions.state.value)
    }

    @Test
    fun `a connection that drops is reported as unreachable and keeps the session`() {
        test.server.enqueue(MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build())
        assertFails<AppError.Unreachable> { gateway.negotiate(StreamRequest(episode(), 0)) }
        assertTrue(sessions.state.value is SessionState.SignedIn)
    }

    @Test
    fun `gets the tracks of the next episode, so the language settings work on it too`() = runBlocking {
        test.server.enqueue(test.json("""{"Items":[],"TotalRecordCount":0,"StartIndex":0}"""))
        catalog.nextEpisode(episode().copy(seriesId = UUID(5, 5)))
        val query = checkNotNull(test.server.takeRequest().url.query)
        assertTrue(query, "MediaStreams" in query)
    }

    @Test
    fun `asks the server for the order that was picked`() = runBlocking {
        val expected = mapOf(
            LibrarySort.TITLE to ("SortName" to "Ascending"),
            LibrarySort.ADDED to ("DateLastContentAdded" to "Descending"),
            LibrarySort.RELEASED to ("PremiereDate" to "Descending"),
        )
        for ((sort, wanted) in expected) {
            test.server.enqueue(test.json("""{"Items":[],"TotalRecordCount":0,"StartIndex":0}"""))
            catalog.library(ItemType.SERIES, sort, 0, 10)
            val url = test.server.takeRequest().url
            assertEquals(wanted.first, url.queryParameterValues("sortBy").first()?.substringBefore(','))
            assertEquals(wanted.second, url.queryParameter("sortOrder"))
        }
    }

    @Test
    fun `reads Home`() = runBlocking {
        test.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.url.encodedPath) {
                "/jellyfin/UserItems/Resume" -> fixture("resume.json")
                "/jellyfin/Shows/NextUp" -> test.json("""{"Items":[],"TotalRecordCount":0,"StartIndex":0}""")
                "/jellyfin/Items" -> fixture("movies.json")
                else -> MockResponse(code = 404)
            }
        }
        val home = catalog.home()
        home.continueWatching.single().let {
            assertEquals("Test Anime", it.seriesTitle)
            assertEquals("S1 E1", it.episodeLabel)
            assertTrue(it.resumeMs > 90_000)
            assertTrue(it.landscapeUrl!!.startsWith("${test.url}Items/${it.id}/Images/Primary?tag="))
        }
        assertTrue(home.nextUp.isEmpty())
        assertEquals("Test Movie (2024)", home.recentMovies.single().title)
    }
}
