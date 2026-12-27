package com.omaranwari.jellyshift.ui

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import com.omaranwari.jellyshift.BuildConfig
import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.core.HomeRow
import com.omaranwari.jellyshift.core.PlayerOption
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.UpdateChannel
import com.omaranwari.jellyshift.core.UpdateStatus
import com.omaranwari.jellyshift.core.Version
import com.omaranwari.jellyshift.ui.phone.PhoneApp
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, qualifiers = "w411dp-h891dp")
class PhoneAppTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val gateway = FakeAuthGateway()
    private fun openCredentials(show: (@Composable () -> Unit) -> Unit = compose::setContent) {
        val viewModel = signInViewModel(gateway, folder.root)
        show { PhoneApp(viewModel) }
        compose.onNodeWithText("Connect to Jellyfin").performClick()
        compose.onNodeWithTag("server").performTextInput("https://media.example.com")
        compose.onNodeWithText("Continue to sign in").performClick()
        compose.onNodeWithTag("username").performTextInput("tester")
        compose.onNodeWithTag("password").performTextInput(PASSWORD)
    }

    @Test
    fun `the password is hidden, sent once and cleared`() {
        openCredentials()
        assertEquals("\u2022".repeat(PASSWORD.length), shownPassword())
        compose.onNodeWithTag("password").performImeAction()
        compose.runOnIdle { assertEquals(listOf("tester" to PASSWORD), gateway.attempts) }
        compose.onNodeWithText("Sign in").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("the field was emptied", "tester" to "", gateway.attempts.last()) }
        compose.onNodeWithTag("username").assertTextContains("tester")
    }

    @Test
    fun `the password isn't saved when Android recreates the screen`() {
        val restoration = StateRestorationTester(compose)
        openCredentials(restoration::setContent)
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("username").assertTextContains("tester")
        assertEquals("", shownPassword())
    }

    @Test
    fun `the password shows on purpose and hides again after signing in`() {
        openCredentials()
        compose.onNodeWithContentDescription("Show password").performClick()
        assertEquals(PASSWORD, shownPassword())
        compose.onNodeWithTag("password").performImeAction()
        compose.onNodeWithTag("password").performTextInput("again")
        assertEquals("\u2022".repeat(5), shownPassword())
    }

    @Test
    fun `a test only counts for the address that was tested`() {
        val viewModel = signInViewModel(gateway, folder.root)
        compose.setContent { PhoneApp(viewModel) }
        compose.onNodeWithText("Connect to Jellyfin").performClick()
        compose.onNodeWithTag("server").performTextInput("https://media.example.com")
        compose.onNodeWithText("Test connection").performScrollTo().performClick()
        compose.onNodeWithText("Server reachable").assertExists()
        compose.onNodeWithTag("server").performTextReplacement("https://other.example.com")
        compose.onNodeWithText("Server reachable").assertDoesNotExist()
        compose.onNodeWithTag("server").performTextReplacement("http://media.example.com")
        compose.onNodeWithText("Continue to sign in").performScrollTo().performClick()
        compose.onNodeWithText("Jellyshift needs a secure address that starts with https://.").assertExists()
        compose.onNodeWithTag("username").assertDoesNotExist()
    }

    @Test
    fun `sets up the car screen`() {
        val session = Session(ServerUrl.parseOrNull("https://host")!!, "server", "Test server", UUID(0, 1), "tester", "token")
        val viewModel = signInViewModel(gateway, folder.root, session)
        compose.setContent { PhoneApp(viewModel) }
        // Saving finishes on another thread, and the result only gets here once the main one runs
        fun waitFor(check: (Settings) -> Boolean) = compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            check(viewModel.settings.value)
        }
        fun open(row: String) = compose.onNodeWithText(row).performScrollTo().performClick()
        open("Home rows")
        compose.onNodeWithContentDescription("Move Next Up up").performClick()
        waitFor { it.rowOrder.first() == HomeRow.NEXT_UP }
        compose.onNodeWithContentDescription("Show New Movies").performClick()
        waitFor { it.hiddenRows == setOf(HomeRow.NEW_MOVIES) }
        compose.onNodeWithContentDescription("Back").performClick()
        open("Video controls")
        open("Quality")
        waitFor { it.hiddenOptions == setOf(PlayerOption.QUALITY) }
        open("Skip length")
        open("30 seconds")
        open("Save")
        waitFor { it.skipSeconds == 30 }
        open("Back to defaults")
        waitFor { it.hiddenOptions.isEmpty() && it.skipSeconds == 10 }
        assertEquals("the rows are a separate page", HomeRow.NEXT_UP, viewModel.settings.value.rowOrder.first())
    }

    @Test
    fun `settings offer to allow the home network`() {
        val asked = mutableListOf<String>()
        val session = Session(ServerUrl.parseOrNull("https://nas")!!, "server", "Test server", UUID(0, 1), "tester", "token")
        val viewModel = signInViewModel(gateway, folder.root, session)
        compose.setContent { PhoneApp(viewModel, onAllowNetwork = { asked += "settings" }) }
        compose.onNodeWithText("Allow").performScrollTo().performClick()
        assertEquals(listOf("settings"), asked)
    }

    @Test
    fun `shows the version and looks for new ones on the channel they picked`() {
        val asked = mutableListOf<UpdateChannel>()
        val session = Session(ServerUrl.parseOrNull("https://host")!!, "server", "Test server", UUID(0, 1), "tester", "token")
        val viewModel = signInViewModel(gateway, folder.root, session) { channel ->
            asked += channel
            if (channel == UpdateChannel.PRERELEASE) UpdateStatus.Available(Version(0, 2, 0), true) else UpdateStatus.NothingYet
        }
        compose.setContent { PhoneApp(viewModel) }
        fun waitFor(text: String) = compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        waitFor("Get version 0.2.0")
        // Releases get built with their own number, so it can't be written in here
        compose.onNodeWithText("Jellyshift v${Version.parseOrNull(BuildConfig.VERSION_NAME)}", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Get version 0.2.0").performScrollTo().performClick()
        assertEquals("https://github.com/omar-anwari/Jellyshift/releases/tag/v0.2.0", shadowOf(compose.activity).nextStartedActivity.dataString)
        compose.onNodeWithText("Versions to check for").performScrollTo().performClick()
        compose.onNodeWithText("Releases only").performClick()
        compose.onNodeWithText("Save").performScrollTo().performClick()
        waitFor("No full releases yet")
        compose.onNodeWithText("Get version 0.2.0").assertDoesNotExist()
        assertEquals(listOf(UpdateChannel.PRERELEASE, UpdateChannel.RELEASE), asked)
    }

    /** What's drawn in the field, so dots and not the real text */
    private fun shownPassword(): String {
        val layouts = mutableListOf<TextLayoutResult>()
        val field = compose.onNodeWithTag("password").fetchSemanticsNode()
        compose.runOnIdle { field.config[SemanticsActions.GetTextLayoutResult].action!!(layouts) }
        return layouts.single().layoutInput.text.text
    }

    private companion object {
        const val PASSWORD = "correct-horse"
    }
}
