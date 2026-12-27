package com.omaranwari.jellyshift

import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.view.allViews
import androidx.lifecycle.Lifecycle
import androidx.media3.common.C
import androidx.media3.ui.PlayerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omaranwari.jellyshift.auth.KeystoreCipher
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.playback.DecoderSupport
import com.omaranwari.jellyshift.playback.EmbeddedTrack
import com.omaranwari.jellyshift.playback.ExoPlayerEngine
import com.omaranwari.jellyshift.playback.FakeCheckpoints
import com.omaranwari.jellyshift.playback.FakeGateway
import com.omaranwari.jellyshift.playback.FakeHost
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import com.omaranwari.jellyshift.playback.PlaybackPhase
import com.omaranwari.jellyshift.playback.SUBTITLE_NONE
import com.omaranwari.jellyshift.playback.directStream
import com.omaranwari.jellyshift.playback.episode
import com.omaranwari.jellyshift.ui.parked.ParkedLifecycle
import com.omaranwari.jellyshift.ui.parked.VideoSurface
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The real player, decoders, video surface and Keystore, with a local HTTPS file server and a simulated car */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val host = FakeHost()
    private val gateway = FakeGateway()
    private val players = mutableListOf<ExoPlayerEngine>()
    private lateinit var playback: PlaybackCoordinator
    private lateinit var audio: AudioManager

    private val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    private val server = MockWebServer()

    private var shape by mutableStateOf<Modifier>(Modifier.fillMaxSize())

    /** While it's closed the server takes requests but doesn't answer */
    private var gate = CountDownLatch(0)

    @Before
    fun setUp() {
        val file = InstrumentationRegistry.getInstrumentation().context.assets.open("two-audio-tracks.mkv").use { it.readBytes() }
        val picture = ByteArrayOutputStream().also {
            createBitmap(32, 18).apply { eraseColor(Color.RED) }.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/art.png") return MockResponse.Builder().body(Buffer().write(picture)).build()
                gate.await(20, TimeUnit.SECONDS)
                val start = request.headers["Range"]?.removePrefix("bytes=")?.substringBefore('-')?.toInt() ?: 0
                return MockResponse.Builder().code(if (start > 0) 206 else 200)
                    .setHeader("Accept-Ranges", "bytes")
                    .setHeader("Content-Range", "bytes $start-${file.size - 1}/${file.size}")
                    .body(Buffer().write(file, start, file.size - start))
                    .build()
            }
        }
        server.start()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
        val url = "https://localhost:${server.port}/video.mkv"
        gateway.next = {
            directStream("session${gateway.requests.size}").copy(
                url = url,
                embeddedAudio = EmbeddedTrack(ordinal = if (it.audioIndex == 2) 1 else 0, count = 2),
                embeddedSubtitle = if (it.subtitleIndex == 3) EmbeddedTrack(0, 1) else null,
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        audio = context.getSystemService(AudioManager::class.java)
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        compose.runOnUiThread {
            playback = PlaybackCoordinator(
                host, gateway, { item, listener -> ExoPlayerEngine(context, client, item, 15_000, listener).also(players::add) }, FakeCheckpoints(),
                { null }, { null }, {}, scope, scope,
            )
            compose.activity.lifecycle.addObserver(ParkedLifecycle(playback))
        }
        compose.setContent { VideoSurface(playback, shape) }
    }

    @After
    fun tearDown() {
        gate.countDown()
        compose.runOnUiThread { playback.exit() }
        server.close()
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + TIMEOUT_MS
        while (!compose.runOnUiThread(condition)) {
            check(System.currentTimeMillis() < end) { "Timed out waiting for $what in ${playback.state.value.phase}" }
            Thread.sleep(50)
        }
    }

    private val video by lazy {
        episode(runtimeMs = 30_000).copy(landscapeUrl = "https://localhost:${server.port}/art.png")
    }

    private fun play(startMs: Long, audioIndex: Int = 1, subtitleIndex: Int = SUBTITLE_NONE) {
        compose.runOnUiThread { playback.play(video, startMs, audioIndex, subtitleIndex) }
    }

    private fun waitUntilPlaying() = waitFor("playback") { playback.state.value.phase == PlaybackPhase.PLAYING }

    private fun assertReleased() {
        assertNull(playback.engine.value)
        assertEquals(PlaybackPhase.IDLE, playback.state.value.phase)
        players.forEach { assertTrue(it.player.isReleased) }
    }

    private fun assertStaysStopped(requests: Int) {
        Thread.sleep(1_500)
        compose.runOnUiThread { assertReleased() }
        assertFalse("no sound", audio.isMusicActive)
        assertEquals("nothing asked for another stream", requests, gateway.requests.size)
    }

    @Test
    fun startsAtThePositionWithTheChosenTracks() {
        play(10_000, audioIndex = 2, subtitleIndex = 3)
        waitUntilPlaying()
        compose.runOnUiThread {
            val player = players.single().player
            assertTrue("started at ${player.currentPosition}", player.currentPosition in 9_500..14_000)
            val selected = player.currentTracks.groups.filter { it.isSelected }
            assertEquals("en", selected.single { it.type == C.TRACK_TYPE_AUDIO }.getTrackFormat(0).language)
            assertEquals(1, selected.count { it.type == C.TRACK_TYPE_TEXT })
            assertEquals(1, selected.count { it.type == C.TRACK_TYPE_VIDEO })
        }
        waitFor("the start report") { gateway.log.any { it.startsWith("start:session1@") } }
    }

    @Test
    fun keepsTheVideosShapeOnWideAndTallScreens() {
        play(0)
        waitUntilPlaying()
        for ((width, height) in listOf(400 to 100, 150 to 400)) {
            shape = Modifier.requiredSize(width.dp, height.dp)
            compose.waitForIdle()
            compose.runOnIdle {
                val video = players.last().player.videoSize
                val surface = compose.activity.window.decorView.allViews.first { it is SurfaceView }
                val screen = generateSequence(surface.parent as View) { it.parent as? View }.first { it is PlayerView }
                assertTrue("the video's size is known", video.width > 0 && video.height > 0)
                val wanted = video.width * video.pixelWidthHeightRatio / video.height
                assertEquals("on $width x $height", wanted, surface.width.toFloat() / surface.height, wanted * 0.03f)
                assertTrue("as big as it fits", surface.width == screen.width || surface.height == screen.height)
            }
        }
    }

    @Test
    fun leavingParkReleasesThePlayerBeforeTheCallReturns() {
        play(0)
        waitUntilPlaying()
        compose.runOnUiThread {
            host.set(HostAccess.Restricted)
            assertReleased()
            host.set(HostAccess.Parked)
        }
        assertStaysStopped(requests = 1)
    }

    @Test
    fun leavingParkWhileTheServerHasNotAnsweredNeverStartsLate() {
        gate = CountDownLatch(1)
        play(0)
        waitFor("buffering") { playback.state.value.phase == PlaybackPhase.BUFFERING }
        compose.runOnUiThread {
            host.set(HostAccess.Restricted)
            assertReleased()
            host.set(HostAccess.Parked)
        }
        gate.countDown()
        assertStaysStopped(requests = 1)
    }

    @Test
    fun leavingParkDuringASeekKeepsTheTarget() {
        play(0)
        waitUntilPlaying()
        compose.runOnUiThread {
            playback.seekTo(20_000)
            host.set(HostAccess.Disconnected)
            assertReleased()
            assertEquals(20_000, playback.state.value.positionMs)
        }
        assertStaysStopped(requests = 1)
    }

    /** Goes through Android like a button on headphones or a steering wheel */
    private fun press(keyCode: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    @Test
    fun mediaButtonsWorkButNeverStartVideoAfterLeavingPark() {
        play(0)
        waitUntilPlaying()
        press(KeyEvent.KEYCODE_MEDIA_PAUSE)
        waitFor("the pause button") { playback.state.value.phase == PlaybackPhase.PAUSED }
        press(KeyEvent.KEYCODE_MEDIA_PLAY)
        waitUntilPlaying()
        compose.runOnUiThread { host.set(HostAccess.Restricted) }
        press(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertStaysStopped(requests = 1)
        compose.runOnUiThread { host.set(HostAccess.Parked) }
        press(KeyEvent.KEYCODE_MEDIA_PLAY)
        assertStaysStopped(requests = 1)
    }

    @Test
    fun otherAppsSeeTheTitleAndPictureButNotTheServer() {
        play(0)
        waitUntilPlaying()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val controller = compose.runOnUiThread<MediaController> {
            MediaController(context, players.single().controls.session.platformToken)
        }
        waitFor("the picture") { controller.metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null }
        val metadata = controller.metadata!!
        assertEquals("Test Show", metadata.getString(MediaMetadata.METADATA_KEY_TITLE))
        assertEquals("S1 E1 · Pilot", metadata.getString(MediaMetadata.METADATA_KEY_ARTIST))
        assertEquals(PlaybackState.STATE_PLAYING, controller.playbackState?.state)
        val text = metadata.keySet().map { runCatching { metadata.getString(it) }.getOrNull().orEmpty() }
        assertFalse("no server address in $text", text.any { "localhost" in it })
        controller.transportControls.seekTo(20_000)
        waitFor("the seek") { playback.state.value.positionMs >= 20_000 }
        val actions = controller.playbackState!!.actions
        assertEquals("no stop or skip", 0L, actions and (PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT))
        compose.runOnUiThread { host.set(HostAccess.Disconnected) }
        controller.transportControls.play()
        assertStaysStopped(requests = 1)
    }

    @Test
    fun hidingTheActivityStopsAndReturningDoesNotResume() {
        play(0)
        waitUntilPlaying()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.runOnUiThread { assertReleased() }
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertStaysStopped(requests = 1)
        play(5_000)
        waitUntilPlaying()
    }

    @Test
    fun keystoreEncryptionSurvivesANewInstanceAndDetectsChanges() {
        val alias = "jellyshift.test"
        val encrypted = KeystoreCipher(alias).encrypt("token")
        assertFalse(encrypted.contains("token"))
        assertNotEquals("each value has its own nonce", encrypted, KeystoreCipher(alias).encrypt("token"))
        assertEquals("token", KeystoreCipher(alias).decrypt(encrypted))
        val tampered = encrypted.dropLast(4) + if (encrypted.endsWith("AAA=")) "BBB=" else "AAA="
        assertThrows(GeneralSecurityException::class.java) { KeystoreCipher(alias).decrypt(tampered) }
    }

    @Test
    fun detectsTheRequiredDecoders() {
        val support = DecoderSupport.detect()
        assertTrue("h264" in support.videoCodecs && "aac" in support.audioCodecs)
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
