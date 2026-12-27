package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.msToTicks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Reports one play session to the server, in order, and never makes the caller wait.
 *
 * The local checkpoint gets written right away, network calls happen in [scope] which outlives the player.
 * A session that started gets stopped exactly once
 */
class PlaybackReporter(
    private val gateway: PlaybackGateway,
    private val checkpoints: CheckpointStore,
    private val key: CheckpointKey?,
    private val item: MediaItem,
    private val stream: NegotiatedStream,
    private val scope: CoroutineScope,
    previous: PlaybackReporter?,
) {
    private sealed interface Event {
        val report: PlaybackReport

        data class Start(override val report: PlaybackReport) : Event
        data class Progress(override val report: PlaybackReport) : Event
        data class Stop(override val report: PlaybackReport) : Event
    }

    private val events = Channel<Event>(Channel.UNLIMITED)
    private var supersededBy: PlaybackReporter? = null

    /** Set when this session carries on from the last one, like after changing subtitles */
    private val continued = previous?.takeIf { it.item === item }

    // What the server has for this item, [item] is out of date once an earlier session has reported
    private var reportedTicks: Long? = null
    private var reportedStart = false
    private val serverTicks: Long get() = reportedTicks ?: continued?.serverTicks ?: item.positionTicks
    private val serverPlayed: Boolean get() = !reportedStart && (continued?.serverPlayed ?: item.played)

    var isStarted = false
        private set
    private var isStopped = false

    private val worker: Job = scope.launch {
        // Let the last session finish first so its stop can't overwrite this one's progress
        previous?.supersededBy = this@PlaybackReporter
        previous?.worker?.join()
        for (received in events) {
            var event = received
            while (event is Event.Progress) event = events.tryReceive().getOrNull() ?: break
            when (event) {
                // Starting doesn't save a position but it does clear the server's watched flag
                is Event.Start -> if (attemptCall { gateway.reportStart(event.report) }) {
                    reportedStart = true
                    update { it?.copy(played = false) }
                }
                is Event.Progress -> attempt(event.report) { gateway.reportProgress(it) }
                is Event.Stop -> stopWithRetries(event.report)
            }
        }
        if (stream.method != DeliveryMethod.DIRECT_PLAY && stream.playSessionId != null) {
            attemptCall { gateway.stopEncoding(stream.playSessionId) }
        }
    }

    fun start(positionMs: Long) {
        if (isStarted || isStopped) return
        isStarted = true
        checkpoint {
            // The last session might still be reporting, so keep the position it sent
            val attempted = it?.attemptedTicks.takeIf { continued != null }
            Checkpoint(positionMs, serverTicks, attempted, serverPlayed)
        }
        events.trySend(Event.Start(report(positionMs, isPaused = false)))
    }

    fun progress(positionMs: Long, isPaused: Boolean) {
        if (!isStarted || isStopped) return
        checkpoint { it?.copy(positionMs = positionMs) }
        events.trySend(Event.Progress(report(positionMs, isPaused)))
    }

    /** Ends the session, also cleans up a conversion that never started playing */
    fun stop(positionMs: Long, failed: Boolean = false) {
        if (isStopped) return
        isStopped = true
        if (isStarted) {
            checkpoint { it?.copy(positionMs = positionMs) }
            events.trySend(Event.Stop(report(positionMs, isPaused = true, failed = failed)))
        }
        events.close()
    }

    private suspend fun stopWithRetries(report: PlaybackReport) {
        for (delayMs in STOP_RETRY_DELAYS_MS) {
            delay(delayMs)
            if (supersededBy != null && delayMs > 0) return
            if (attempt(report) { gateway.reportStopped(it) }) {
                // The server is up to date so we don't need the local copy, unless a newer session owns it
                if (supersededBy?.item?.id != item.id) update { null }
                return
            }
        }
    }

    /** Sends a report that saves a position on the server and keeps track of what the server has */
    private suspend fun attempt(report: PlaybackReport, send: suspend (PlaybackReport) -> Unit): Boolean {
        val ticks = report.positionMs.msToTicks()
        update { it?.copy(attemptedTicks = ticks) }
        val sent = attemptCall { send(report) }
        if (sent) {
            reportedTicks = ticks
            update { it?.copy(ackedTicks = ticks, attemptedTicks = null) }
        }
        return sent
    }

    private suspend fun update(transform: (Checkpoint?) -> Checkpoint?) {
        key?.let { checkpoints.update(it, transform) }
    }

    private suspend fun attemptCall(call: suspend () -> Unit): Boolean =
        try {
            withTimeoutOrNull(CALL_TIMEOUT_MS) {
                call()
                true
            } ?: false
        } catch (_: AppError) {
            false // The checkpoint still has the position, the next report catches up
        }

    private fun checkpoint(transform: (Checkpoint?) -> Checkpoint?) {
        scope.launch { update(transform) }
    }

    private fun report(positionMs: Long, isPaused: Boolean, failed: Boolean = false) =
        PlaybackReport(item, stream, positionMs, isPaused, failed)

    private companion object {
        const val CALL_TIMEOUT_MS = 8_000L
        val STOP_RETRY_DELAYS_MS = listOf(0L, 2_000L, 10_000L, 30_000L)
    }
}
