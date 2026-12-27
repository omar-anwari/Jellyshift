package com.omaranwari.jellyshift

import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omaranwari.jellyshift.ui.FakeAuthGateway
import com.omaranwari.jellyshift.ui.phone.PhoneApp
import com.omaranwari.jellyshift.ui.signInViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignInOnDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    /** Reads the screen the way a screen reader or any other accessibility app would */
    @Test
    fun otherAppsCannotReadThePassword() {
        val viewModel = signInViewModel(FakeAuthGateway(), folder.root)
        compose.setContent { PhoneApp(viewModel) }
        compose.onNodeWithText("Connect to Jellyfin").performClick()
        compose.onNodeWithTag("server").performTextInput("https://media.example.com")
        compose.onNodeWithText("Continue to sign in").performClick()
        compose.onNodeWithTag("username").performTextInput("tester")
        compose.onNodeWithTag("password").performTextInput("correct-horse")
        compose.waitForIdle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(500, 5_000)
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        fun collect(node: AccessibilityNodeInfo?) {
            if (node == null) return
            nodes += node
            for (i in 0 until node.childCount) collect(node.getChild(i))
        }
        collect(automation.rootInActiveWindow)
        val text = nodes.map { "${it.text}" }
        assertTrue("the username is readable, so this looked in the right place: $text", "tester" in text)
        assertEquals("password fields", 1, nodes.count { it.isPassword })
        assertTrue("the password is readable: $text", text.none { "correct-horse" in it })
    }
}
