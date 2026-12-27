package com.omaranwari.jellyshift.host

object HostIntegration {
    fun createMonitor(): HostAccessMonitor = SimulatedHost
}

/** Stand-in for the car, the preview's buttons control it. Only in debug builds */
object SimulatedHost : HostAccessMonitor {
    private val listeners = mutableListOf<HostAccessMonitor.Listener>()

    override var current: HostAccess = HostAccess.Unknown("The preview hasn't been started.")
        private set

    override fun addListener(listener: HostAccessMonitor.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: HostAccessMonitor.Listener) {
        listeners -= listener
    }

    fun set(access: HostAccess) {
        current = access
        listeners.toList().forEach { it.onHostAccessChanged(access) }
    }
}
