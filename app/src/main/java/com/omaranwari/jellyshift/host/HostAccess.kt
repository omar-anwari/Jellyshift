package com.omaranwari.jellyshift.host

/** What the car allows right now, anything other than [Parked] blocks playback */
sealed interface HostAccess {
    /** We're in a parked experience that's officially allowed */
    data object Parked : HostAccess

    /** The car restricted the app, like when it leaves Park */
    data object Restricted : HostAccess

    /** There's no projection session */
    data object Disconnected : HostAccess

    /** The app can't tell if playback is allowed, treated exactly like a restriction */
    data class Unknown(val reason: String) : HostAccess
}

/**
 * The only source of truth for parked permission.
 *
 * Implementations have to call listeners synchronously on the main thread, so shutdown never waits for a
 * dispatcher. Never guess Park from speed, GPS, Bluetooth or user input
 */
interface HostAccessMonitor {
    val current: HostAccess

    fun addListener(listener: Listener)

    fun removeListener(listener: Listener)

    fun interface Listener {
        fun onHostAccessChanged(access: HostAccess)
    }
}
