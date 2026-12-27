package com.omaranwari.jellyshift.host

import android.os.Looper
import android.view.Display
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.MutableLiveData
import androidx.test.platform.app.InstrumentationRegistry
import com.omaranwari.jellyshift.core.LocalNetworkAccess
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AndroidAutoHostTest {
    private val connection = MutableLiveData<Int>()
    private val host = AndroidAutoHost(InstrumentationRegistry.getInstrumentation().targetContext, connection)
    private val changes = mutableListOf<HostAccess>().also { list -> host.addListener { list += it } }
    private val car = ShadowDisplayManager.addDisplay("w800dp-h480dp")

    private fun openOnCar() {
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        host.onScreenShown(car)
        assertEquals(HostAccess.Parked, host.current)
        changes.clear()
    }

    @Test
    fun `only allows the car's display while Android Auto is connected`() {
        assertEquals(HostAccess.Disconnected, host.current)
        host.onScreenShown(car)
        assertTrue("no answer yet", host.current is HostAccess.Unknown)
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        assertEquals("some other display", HostAccess.Disconnected, host.current)
        connection.value = CarConnection.CONNECTION_TYPE_PROJECTION
        assertEquals(HostAccess.Parked, host.current)
        host.onScreenShown(Display.DEFAULT_DISPLAY)
        assertEquals("the phone's own screen", HostAccess.Disconnected, host.current)
    }

    @Test
    fun `losing the screen, the connection or the display ends it right away`() {
        openOnCar()
        host.onScreenHidden()
        assertEquals(listOf(HostAccess.Disconnected), changes)
        openOnCar()
        connection.value = CarConnection.CONNECTION_TYPE_NOT_CONNECTED
        assertEquals(listOf(HostAccess.Disconnected), changes)
        openOnCar()
        ShadowDisplayManager.removeDisplay(car)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(HostAccess.Disconnected), changes)
    }

    @Test
    fun `knows which servers are at home`() = runBlocking {
        for (home in listOf("192.168.1.20", "10.0.0.4", "172.16.3.1", "169.254.1.1", "fd00::5", "fe80::1", "jellyfin.local", "nas")) {
            assertTrue(home, LocalNetworkAccess.isLocal(home))
        }
        for (away in listOf("1.1.1.1", "172.32.0.1", "2606:4700::1111", "127.0.0.1")) assertFalse(away, LocalNetworkAccess.isLocal(away))
    }
}
