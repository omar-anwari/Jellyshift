package com.omaranwari.jellyshift.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionState
import com.omaranwari.jellyshift.catalog.CatalogPage
import com.omaranwari.jellyshift.catalog.CatalogRepository
import com.omaranwari.jellyshift.catalog.HomeContent
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.LibrarySort
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.catalog.StreamSummary
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.HomeRow
import com.omaranwari.jellyshift.core.PlayerOption
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.TextSize
import com.omaranwari.jellyshift.core.msToTicks
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.playback.FakeCheckpoints
import com.omaranwari.jellyshift.playback.FakeEngine
import com.omaranwari.jellyshift.playback.FakeGateway
import com.omaranwari.jellyshift.playback.FakeHost
import com.omaranwari.jellyshift.playback.PlaybackCoordinator
import com.omaranwari.jellyshift.playback.PlaybackPhase
import com.omaranwari.jellyshift.playback.SUBTITLE_NONE
import com.omaranwari.jellyshift.playback.SubtitleTrack
import com.omaranwari.jellyshift.playback.directStream
import com.omaranwari.jellyshift.playback.episode
import com.omaranwari.jellyshift.ui.parked.ParkedApp
import com.omaranwari.jellyshift.ui.parked.ParkedViewModel
import com.omaranwari.jellyshift.ui.parked.formatMinutes
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** The main flow at the window sizes we're targeting, with a fake server and player */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w800dp-h480dp-land-mdpi")
class ParkedAppTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val host = FakeHost()
    private val gateway = FakeGateway()
    private val engines = mutableListOf<FakeEngine>()
    private val session = MutableStateFlow<SessionState>(
        SessionState.SignedIn(
            Session(ServerUrl.parseOrNull("https://host")!!, "server", "Test server", UUID(0, 1), "tester", "token"),
        ),
    )
    private val settings = MutableStateFlow(Settings())
    private var watching = episode(positionTicks = 600_000L.msToTicks())
    private val following = episode().copy(title = "Second", episodeNumber = 2)
    private val series = MediaItem(UUID(2, 0), ItemType.SERIES, "Long Show")
    private val seasons = (1..2).map { MediaItem(UUID(2, it.toLong()), ItemType.SEASON, "Season $it") }
    private val catalog = object : CatalogRepository {
        var offline = false
        var nextUp = emptyList<MediaItem>()
        val sorts = mutableListOf<LibrarySort>()
        override suspend fun home(): HomeContent {
            if (offline) throw AppError.Unreachable()
            return HomeContent(listOf(watching), nextUp, emptyList(), emptyList())
        }

        override suspend fun library(type: ItemType, sort: LibrarySort, startIndex: Int, limit: Int): CatalogPage {
            sorts += sort
            return if (type == ItemType.SERIES) CatalogPage(listOf(series), 1) else CatalogPage(emptyList(), 0)
        }

        override suspend fun search(query: String) = emptyList<MediaItem>()
        override suspend fun item(id: UUID) = listOf(following, series).firstOrNull { it.id == id } ?: watching
        override suspend fun seasons(seriesId: UUID) = seasons
        override suspend fun episodes(seriesId: UUID, seasonId: UUID) =
            seasons.filter { it.id == seasonId }.map { episode().copy(title = "In ${it.title.lowercase()}") }
        override suspend fun nextEpisode(episode: MediaItem) = following
    }
    private lateinit var playback: PlaybackCoordinator

    private fun show(permissionMissing: Boolean = false) {
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        playback = PlaybackCoordinator(
            host, gateway, { _, listener -> FakeEngine(listener).also(engines::add) }, FakeCheckpoints(), { null }, { null }, {}, scope, scope,
        )
        val viewModel = ParkedViewModel(catalog, playback, session, settings)
        compose.runOnUiThread { playback.onActivityActiveChanged(true) }
        compose.setContent {
            ParkedApp(viewModel, host, permissionMissing) { modifier ->
                // Stands in for the SurfaceView
                DisposableEffect(Unit) {
                    playback.onSurfaceAvailable()
                    onDispose { playback.onSurfaceLost() }
                }
                Box(modifier.testTag("picture"))
            }
        }
    }

    /** The page under a tab has the same title as the tab */
    private fun tab(name: String) = compose.onNode(hasText(name) and hasClickAction())

    private fun startWatching() {
        compose.onNodeWithText("Continue Watching").assertIsDisplayed()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("Resume").assertIsDisplayed().performClick()
        compose.runOnIdle { engines.last().startPlaying() }
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    private fun mainFlow() {
        show()
        startWatching()
        assertEquals(600_000, gateway.requests.single().startPositionMs)
        for (control in listOf("Exit", "Back 10 seconds", "Pause", "Forward 10 seconds", "Quality")) {
            compose.onNodeWithContentDescription(control).assertIsDisplayed().assertHasClickAction()
                .assertWidthIsAtLeast(androidx.compose.ui.unit.Dp(64f)).assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(64f))
        }
    }

    @Test
    fun `resumes from Continue Watching on a small display`() = mainFlow()

    @Test
    @Config(qualifiers = "w1920dp-h484dp-land-mdpi")
    fun `resumes from Continue Watching on an ultrawide display`() = mainFlow()

    @Test
    @Config(qualifiers = "w480dp-h800dp-port-mdpi")
    fun `resumes from Continue Watching on a portrait display`() = mainFlow()

    @Test
    fun `leaving Park removes everything, and parking again doesn't resume`() {
        show()
        startWatching()
        compose.runOnIdle { host.set(HostAccess.Restricted) }
        compose.onNodeWithText("Jellyshift is only available while you're parked.").assertIsDisplayed()
        compose.onNodeWithTag("picture").assertDoesNotExist()
        compose.onNodeWithText("Continue Watching").assertDoesNotExist()
        assertEquals(1, engines.single().shutDowns)
        compose.runOnIdle { host.set(HostAccess.Parked) }
        compose.onNodeWithText("Resume").assertIsDisplayed()
        compose.onNodeWithTag("picture").assertDoesNotExist()
        assertEquals(1, engines.size)
        assertFalse(engines.single().playing)
    }

    @Test
    fun `offers the next episode without starting it`() {
        show()
        startWatching()
        compose.runOnIdle { engines.single().listener.onEnded() }
        compose.onNodeWithText("Next episode").assertIsDisplayed()
        assertEquals(1, engines.size)
        compose.onNodeWithText("Next episode").performClick()
        assertEquals(following.id, gateway.requests.last().item.id)
    }

    @Test
    fun `picks audio, subtitles and quality`() {
        show()
        startWatching()
        compose.onNodeWithContentDescription("Audio").performClick()
        compose.onNodeWithText("Japanese").performClick()
        compose.runOnIdle { assertEquals(2, gateway.requests.last().audioIndex) }
        compose.runOnIdle { engines.last().startPlaying() }
        compose.onNodeWithContentDescription("Quality").performClick()
        compose.onNodeWithText("4 Mbps").performClick()
        compose.runOnIdle { assertEquals(4_000_000, gateway.requests.last().maxBitrate) }
    }

    @Test
    fun `explains playback failures and retries on request`() {
        gateway.offline = true
        show()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("Resume").performClick()
        compose.onNodeWithText("Can't reach the server. Check the address and your connection.").assertIsDisplayed()
        compose.runOnIdle { gateway.offline = false }
        compose.onNodeWithText("Retry").performClick()
        compose.runOnIdle { assertEquals(PlaybackPhase.BUFFERING, playback.state.value.phase) }
    }

    @Test
    fun `sends them to the phone when a permission is missing`() {
        show(permissionMissing = true)
        compose.onNodeWithText("open Jellyshift there and allow it", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Continue anyway").performClick()
        compose.onNodeWithText("Continue Watching").assertIsDisplayed()
    }

    @Test
    fun `recovers when Home can't load`() {
        catalog.offline = true
        show()
        compose.onNodeWithText("Can't reach the server. Check the address and your connection.").assertIsDisplayed()
        catalog.offline = false
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Continue Watching").assertIsDisplayed()
    }

    @Test
    fun `Back exits the player, then the details, then stays on Home`() {
        show()
        startWatching()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Resume").assertIsDisplayed()
        assertEquals(1, engines.single().shutDowns)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Continue Watching").assertIsDisplayed()
    }

    @Test
    fun `asks for the phone when signed out`() {
        session.value = SessionState.SignedOut(expired = true)
        show()
        compose.onNodeWithText("Open Jellyshift on your phone to sign in.").assertIsDisplayed()
    }

    @Test
    fun `dragging the position seeks once when it's let go`() {
        show()
        startWatching()
        compose.onNodeWithContentDescription("Position").performTouchInput {
            down(center)
            moveTo(center + Offset(width / 8f, 0f))
            moveTo(center + Offset(width / 4f, 0f))
        }
        assertEquals("nothing moves while dragging", 600_000, engines.single().positionMs)
        compose.onNodeWithContentDescription("Position").performTouchInput { up() }
        compose.runOnIdle {
            val target = engines.single().positionMs
            assertTrue("moved to $target", target in 1_000_000L..1_160_000L)
            assertEquals(target, playback.state.value.positionMs)
        }
    }

    @Test
    fun `everything needed to resume can be reached without touch`() {
        show()
        useKeys()
        tab("Home").requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithText("Continue Watching").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Test Show").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Resume").assertIsFocused()
        press(Key.DirectionCenter)
        compose.runOnIdle { engines.single().startPlaying() }
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        press(Key.DirectionCenter)
        assertFalse(engines.single().playing)
    }

    /** Buttons only take focus outside touch mode, like with a rotary controller */
    private fun useKeys() = compose.runOnIdle {
        val view = compose.activity.window.decorView
        ReflectionHelpers.setField(ReflectionHelpers.getField(view, "mAttachInfo"), "mInTouchMode", false)
        view.viewTreeObserver.let { ReflectionHelpers.callInstanceMethod<Unit>(it, "dispatchOnTouchModeChanged", ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false)) }
    }

    private fun press(key: Key) = compose.onNode(isFocused()).performKeyInput { pressKey(key) }

    @Test
    fun `Back closes a panel before it leaves the player`() {
        show()
        useKeys()
        startWatching()
        compose.onNodeWithContentDescription("Subtitles").performClick()
        compose.onNodeWithContentDescription("Close").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        assertTrue(engines.single().playing)
    }

    @Test
    fun `Back from an episode returns to the season it was in`() {
        show()
        tab("Shows").performClick()
        compose.onNodeWithText("Long Show").performClick()
        compose.onNodeWithText("Season 2").performClick()
        compose.onNodeWithText("1. In season 2").performClick()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("1. In season 2").assertExists()
    }

    @Test
    fun `sorts a library again from the start`() {
        show()
        tab("Shows").performClick()
        compose.onNodeWithText("Title A–Z").performClick()
        compose.onNodeWithText("Recently added").performClick()
        compose.onNodeWithText("Long Show").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(LibrarySort.TITLE, LibrarySort.ADDED), catalog.sorts) }
    }

    @Test
    fun `a row on Home opens as its own page`() {
        show()
        compose.onNodeWithText("Continue Watching").performClick()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("Resume").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
        compose.onNodeWithText("Continue Watching").assertIsDisplayed()
    }

    @Test
    fun `an episode can show the rest of its season`() {
        watching = watching.copy(seriesId = series.id, seasonId = seasons[0].id)
        show()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("1. In season 1").assertDoesNotExist()
        compose.onNodeWithText("1 episode", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("1. In season 1").assertIsDisplayed()
    }

    /** Like the server sends it, with Japanese as its own default */
    private fun withTracks() {
        watching = watching.copy(
            mediaSourceId = "source",
            videoHeight = 1080,
            audioStreams = listOf(StreamSummary(1, "eng", true, false, "English 5.1"), StreamSummary(2, "jpn", false, false, "Japanese Stereo")),
            subtitleStreams = listOf(StreamSummary(3, "eng", false, false, "English Full"), StreamSummary(4, "spa", false, false, "Spanish Full")),
            defaultAudio = 2,
            defaultSubtitle = 3,
        )
    }

    @Test
    fun `audio, subtitles and quality can be picked before it starts`() {
        withTracks()
        gateway.next = { asked ->
            directStream().copy(
                subtitleTracks = listOf(SubtitleTrack(3, "English Full", "eng"), SubtitleTrack(4, "Spanish Full", "spa")),
                selectedAudio = asked.audioIndex,
                selectedSubtitle = asked.subtitleIndex?.takeIf { it != SUBTITLE_NONE },
            )
        }
        show()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("Japanese").assertIsDisplayed()
        compose.onNodeWithText("English").assertIsDisplayed()
        compose.onNodeWithContentDescription("Quality").performScrollTo().performClick()
        compose.onNodeWithText("4 Mbps").performClick()
        compose.onNodeWithText("4 Mbps").assertIsDisplayed()
        compose.onNodeWithContentDescription("Subtitles").performClick()
        compose.onNodeWithText("Spanish Full").performScrollTo().performClick()
        compose.onNodeWithText("Spanish").assertIsDisplayed()
        assertTrue("nothing plays from picking", gateway.requests.isEmpty())
        compose.onNodeWithText("Resume").performClick()
        gateway.requests.single().run {
            assertEquals(listOf(2, 4, 4_000_000), listOf(audioIndex, subtitleIndex, maxBitrate))
        }
        // What gets picked while it plays is still there afterwards
        compose.runOnIdle { engines.last().startPlaying() }
        compose.onNodeWithContentDescription("Subtitles").performClick()
        compose.onNodeWithText("Off").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(SUBTITLE_NONE, gateway.requests.last().subtitleIndex) }
        compose.runOnIdle { engines.last().startPlaying() }
        compose.onNodeWithContentDescription("Exit").performClick()
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.onNodeWithText("Japanese").assertIsDisplayed()
    }

    @Test
    fun `the page follows the language settings, and leaves the tracks alone when nothing's picked`() {
        withTracks()
        settings.value = Settings(audioLanguage = "eng", subtitleLanguage = Settings.SUBTITLES_OFF)
        show()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("English").assertIsDisplayed()
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.onNodeWithText("Resume").performClick()
        gateway.requests.single().run { assertEquals(listOf(null, null, null), listOf(audioIndex, subtitleIndex, maxBitrate)) }
    }

    @Test
    fun `only offers what the video has, and what isn't turned off`() {
        show()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithContentDescription("Audio").assertDoesNotExist()
        compose.onNodeWithContentDescription("Subtitles").assertDoesNotExist()
        compose.onNodeWithContentDescription("Quality").assertIsDisplayed()
        settings.value = Settings(hiddenOptions = setOf(PlayerOption.QUALITY))
        compose.onNodeWithContentDescription("Quality").assertDoesNotExist()
    }

    @Test
    fun `a panel on the page works without touch`() {
        withTracks()
        show()
        useKeys()
        compose.onNodeWithText("Test Show").performClick()
        compose.onNodeWithText("Resume").assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithContentDescription("Close").assertIsFocused()
        repeat(9) { press(Key.DirectionDown) }
        compose.onNodeWithText("Spanish Full").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Close").assertDoesNotExist()
        compose.onNodeWithContentDescription("Audio").assertIsDisplayed()
        compose.onNodeWithText("Japanese").assertIsFocused()
    }

    @Test
    fun `turned off video controls are gone, and skip uses the chosen length`() {
        show()
        startWatching()
        compose.onNodeWithText("Test Show").assertIsDisplayed()
        settings.value = Settings(
            hiddenOptions = setOf(PlayerOption.TITLE, PlayerOption.TIME, PlayerOption.AUDIO, PlayerOption.QUALITY),
            skipSeconds = 30,
        )
        compose.onNodeWithText("Test Show").assertDoesNotExist()
        compose.onNodeWithText("10:00").assertDoesNotExist()
        compose.onNodeWithContentDescription("Audio").assertDoesNotExist()
        compose.onNodeWithContentDescription("Quality").assertDoesNotExist()
        compose.onNodeWithContentDescription("Forward 30 seconds").performClick()
        compose.runOnIdle { assertEquals(630_000, engines.single().positionMs) }
        compose.onNodeWithContentDescription("Subtitles").performClick()
        compose.onNodeWithText("Off").assertIsDisplayed()
        compose.onNodeWithText("Japanese").assertDoesNotExist()
        compose.onNodeWithContentDescription("Close").performClick()
        settings.value = Settings(hiddenOptions = PlayerOption.entries.toSet())
        for (kept in listOf("Exit", "Pause", "Position")) compose.onNodeWithContentDescription(kept).assertIsDisplayed()
        compose.runOnIdle { engines.single().listener.onEnded() }
        compose.onNodeWithText("Next episode").assertDoesNotExist()
        compose.onNodeWithText("Done").assertIsDisplayed()
    }

    @Test
    fun `controls hide after the chosen time, or stay`() {
        settings.value = Settings(controlsSeconds = Settings.CONTROLS_STAY)
        show()
        startWatching()
        compose.mainClock.advanceTimeBy(60_000)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        settings.value = Settings(controlsSeconds = 3)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_500)
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun `Home follows the chosen rows and order`() {
        catalog.nextUp = listOf(following.copy(seriesTitle = "Other Show"))
        show()
        fun top(title: String) = compose.onNodeWithText(title).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("Continue Watching") < top("Next Up"))
        settings.value = Settings(rowOrder = listOf(HomeRow.NEXT_UP, HomeRow.CONTINUE, HomeRow.NEW_MOVIES, HomeRow.NEW_SHOWS))
        compose.waitForIdle()
        assertTrue(top("Next Up") < top("Continue Watching"))
        settings.value = Settings(hiddenRows = setOf(HomeRow.CONTINUE))
        compose.onNodeWithText("Continue Watching").assertDoesNotExist()
        settings.value = Settings(hiddenRows = HomeRow.entries.toSet())
        compose.onNodeWithText("Every Home row is turned off", substring = true).assertIsDisplayed()
    }

    @Test
    fun `the biggest text still leaves the controls reachable`() {
        settings.value = Settings(textSize = TextSize.LARGEST)
        mainFlow()
    }

    @Test
    fun `rounds durations to the nearest minute`() {
        assertEquals("6 min", formatMinutes(360_023))
        assertEquals("1 min", formatMinutes(5_000))
        assertEquals("2h 0m", formatMinutes(7_199_000))
    }
}
