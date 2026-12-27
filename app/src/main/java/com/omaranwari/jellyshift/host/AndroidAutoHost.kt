package com.omaranwari.jellyshift.host

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.LiveData

/**
 * Says yes only while our car screen is open on a display that isn't the phone's own and the phone is connected
 * to Android Auto, that's how Google says to tell them apart.
 *
 * Android Auto doesn't tell us about Park, it only opens parked apps while parked and takes them away when the
 * car moves. So once the screen, its display or the connection is gone, permission is gone too
 */
class AndroidAutoHost(
    context: Context,
    connection: LiveData<Int> = CarConnection(context).type,
) : HostAccessMonitor {
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val listeners = mutableListOf<HostAccessMonitor.Listener>()
    private var connectionType: Int? = null
    private var displayId: Int? = null

    override var current: HostAccess = evaluate()
        private set

    init {
        connection.observeForever {
            connectionType = it
            update()
        }
        displays.registerDisplayListener(
            object : DisplayManager.DisplayListener {
                override fun onDisplayAdded(id: Int) = Unit
                override fun onDisplayChanged(id: Int) = update()
                override fun onDisplayRemoved(id: Int) {
                    if (id == displayId) onScreenHidden()
                }
            },
            Handler(Looper.getMainLooper()),
        )
    }

    /** The car screen is open on this display, call it again if it moves to another one */
    fun onScreenShown(id: Int) {
        displayId = id
        update()
    }

    fun onScreenHidden() {
        displayId = null
        update()
    }

    private fun evaluate(): HostAccess {
        val id = displayId
        return when {
            id == null || id == Display.DEFAULT_DISPLAY -> HostAccess.Disconnected
            connectionType == null -> HostAccess.Unknown("Android Auto hasn't answered yet.")
            connectionType != CarConnection.CONNECTION_TYPE_PROJECTION -> HostAccess.Disconnected
            displays.getDisplay(id) == null -> HostAccess.Disconnected
            else -> HostAccess.Parked
        }
    }

    private fun update() {
        val next = evaluate()
        if (next == current) return
        current = next
        listeners.toList().forEach { it.onHostAccessChanged(next) }
    }

    override fun addListener(listener: HostAccessMonitor.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: HostAccessMonitor.Listener) {
        listeners -= listener
    }
}
