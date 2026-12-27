package com.omaranwari.jellyshift.host

/** Release builds never allow playback until there's an official way to do projected video */
object HostIntegration {
    fun createMonitor(): HostAccessMonitor = UnsupportedHostAccessMonitor()
}
