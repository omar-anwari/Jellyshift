package com.omaranwari.jellyshift.host

object HostIntegration {
    fun createMonitor(car: HostAccessMonitor): HostAccessMonitor = CarOrPreview(car)
}

/** Debug builds have the real car screen and the preview, so either one can allow playback */
private class CarOrPreview(private val car: HostAccessMonitor) : HostAccessMonitor {
    private val listeners = mutableListOf<HostAccessMonitor.Listener>()
    override val current: HostAccess get() = car.current.takeIf { it == HostAccess.Parked } ?: SimulatedHost.current

    init {
        val forward = HostAccessMonitor.Listener { listeners.toList().forEach { it.onHostAccessChanged(current) } }
        car.addListener(forward)
        SimulatedHost.addListener(forward)
    }

    override fun addListener(listener: HostAccessMonitor.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: HostAccessMonitor.Listener) {
        listeners -= listener
    }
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
