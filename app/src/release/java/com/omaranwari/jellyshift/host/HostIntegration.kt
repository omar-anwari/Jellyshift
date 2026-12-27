package com.omaranwari.jellyshift.host

/** Release builds only ever listen to the real car */
object HostIntegration {
    fun createMonitor(car: HostAccessMonitor): HostAccessMonitor = car
}
