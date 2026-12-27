package com.omaranwari.jellyshift

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.ParcelFileDescriptor
import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omaranwari.jellyshift.host.HostAccess
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The real car screen on a second display, with [FakeAndroidAuto] saying there's a car. This isn't a head unit */
@RunWith(AndroidJUnit4::class)
class CarScreenOnDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val host get() = context.appContainer.carHost
    private var activity: CarScreenActivity? = null

    private fun shell(command: String) =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }

    private fun <T : Any> waitFor(what: String, value: () -> T?): T {
        val end = System.currentTimeMillis() + 15_000
        while (true) {
            var found: T? = null
            instrumentation.runOnMainSync { found = value() }
            found?.let { return it }
            check(System.currentTimeMillis() < end) { "Timed out waiting for $what, the host says ${host.current}" }
            Thread.sleep(50)
        }
    }

    private fun connect(size: String): Display {
        shell("settings put global overlay_display_devices $size/160")
        return waitFor("the display") { displays.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY } }
    }

    private fun disconnect() {
        shell("settings delete global overlay_display_devices")
        waitFor("the display to go away") { displays.displays.singleOrNull() }
    }

    private fun open(displayId: Int): CarScreenActivity {
        val intent = Intent(context, CarScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        return (instrumentation.startActivitySync(intent, options.toBundle()) as CarScreenActivity).also { activity = it }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { activity?.finish() }
        disconnect()
    }

    private fun fills(width: Int, height: Int) {
        val car = open(connect("${width}x$height").displayId)
        waitFor("permission") { host.current.takeIf { it == HostAccess.Parked } }
        val content = waitFor("the layout") { car.findViewById<android.view.View>(android.R.id.content).takeIf { it.width > 0 } }
        assertEquals(width to height, content.width to content.height)
        // Android Auto going away is all we get when the car moves
        disconnect()
        waitFor("permission to go away") { host.current.takeIf { it != HostAccess.Parked } }
    }

    @Test
    fun fillsASmallScreen() = fills(800, 480)

    @Test
    fun fillsAWideScreen() = fills(1920, 484)

    @Test
    fun fillsAFullHdScreen() = fills(1920, 1080)

    @Test
    fun fillsATallScreen() = fills(1080, 1920)

    @Test
    fun neverAllowsPlaybackOnThePhonesOwnScreen() {
        open(Display.DEFAULT_DISPLAY)
        Thread.sleep(1_000)
        instrumentation.runOnMainSync { assertNotEquals(HostAccess.Parked, host.current) }
    }
}
