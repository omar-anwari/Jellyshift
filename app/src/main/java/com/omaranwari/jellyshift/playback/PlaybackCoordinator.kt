package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.catching
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.host.HostAccessMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Owns the only player, every request to prepare, show or play video goes through here.
 *
 * Playback needs all of these: a host that says [HostAccess.Parked], a resumed activity and a video surface.
 * Losing any of them shuts the player down synchronously, before anything gets saved or reported, and bumps
 * [generation] so callbacks from the old player or request are ignored. Only the user can start playback
 * ([play], [retry] and the controls in the session), getting access back never does.
 *
 * Main thread only, [scope] and [reportingScope] have to use an immediate main dispatcher
 */
class PlaybackCoordinator(
    private val host: HostAccessMonitor,
    private val gateway: PlaybackGateway,
    private val engineFactory: PlayerEngine.Factory,
    private val checkpoints: CheckpointStore,
    private val checkpointKey: (itemId: UUID) -> CheckpointKey?,
    private val bitrateCap: suspend () -> Int?,
    private val onSessionRejected: () -> Unit,
    private val scope: CoroutineScope,
    private val reportingScope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _engine = MutableStateFlow<PlayerEngine?>(null)

    /** For attaching the current player to its view, nothing else can use it */
    val engine: StateFlow<PlayerEngine?> = _engine.asStateFlow()

    private var generation = 0L
    private var request: StreamRequest? = null
    private var stream: NegotiatedStream? = null
    private var reporter: PlaybackReporter? = null
    private var negotiation: Job? = null
    private var ticker: Job? = null

    private var activityActive = false
    private var surfaceAvailable = false
    private var wantsPlay = false
    private var engineReady = false

    private val canPlay: Boolean get() = host.current == HostAccess.Parked && activityActive

    init {
        host.addListener { access -> if (access != HostAccess.Parked) loseAccess() }
    }

    // region Access

    fun onActivityActiveChanged(active: Boolean) {
        activityActive = active
        if (!active) loseAccess()
    }

    fun onSurfaceAvailable() {
        surfaceAvailable = true
        startIfAllowed()
    }

    fun onSurfaceLost() {
        surfaceAvailable = false
        loseAccess()
    }

    private fun loseAccess() {
        if (_state.value.isActive) shutDown(StopReason.ACCESS_LOST)
    }

    // endregion

    // region User actions

    fun play(item: MediaItem, startPositionMs: Long, audioIndex: Int? = null, subtitleIndex: Int? = null) =
        play(StreamRequest(item, startPositionMs, audioIndex, subtitleIndex))

    fun play(request: StreamRequest) {
        wantsPlay = true
        begin(request)
    }

    fun resume() {
        if (_engine.value == null) return
        wantsPlay = true
        startIfAllowed()
    }

    fun pause() {
        val engine = _engine.value ?: return
        wantsPlay = false
        engine.pause()
        publishPhase(isPlaying = false)
        reporter?.progress(currentPosition(), isPaused = true)
    }

    fun seekBy(deltaMs: Long) = seekTo(currentPosition() + deltaMs)

    fun seekTo(positionMs: Long) {
        val engine = _engine.value ?: return
        val duration = _state.value.durationMs
        val target = positionMs.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
        engine.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
        reporter?.progress(target, isPaused = !wantsPlay)
    }

    fun selectAudio(index: Int) = renegotiate { it.copy(audioIndex = index) }

    /** Pass [SUBTITLE_NONE] to turn subtitles off */
    fun selectSubtitle(index: Int) = renegotiate { it.copy(subtitleIndex = index) }

    /** Null removes the limit for this item, the connection's own cap still applies */
    fun selectQuality(maxBitrate: Int?) = renegotiate { it.copy(maxBitrate = maxBitrate) }

    fun retry() {
        if (_state.value.phase != PlaybackPhase.FAILED) return
        val request = request ?: return
        wantsPlay = true
        begin(request.copy(startPositionMs = _state.value.positionMs))
    }

    fun exit() {
        if (_state.value.isActive) shutDown(StopReason.USER_EXIT)
    }

    // endregion

    /** Asks for a different stream at the current position and keeps the other choices */
    private fun renegotiate(change: (StreamRequest) -> StreamRequest) {
        val request = request ?: return
        val stream = stream ?: return
        if (_engine.value == null) return
        begin(
            change(
                request.copy(
                    startPositionMs = currentPosition(),
                    audioIndex = stream.selectedAudio,
                    subtitleIndex = stream.selectedSubtitle ?: SUBTITLE_NONE,
                    mediaSourceId = stream.mediaSourceId,
                ),
            ),
        )
    }

    private fun begin(next: StreamRequest) {
        endSession(currentPosition())
        if (!canPlay) {
            wantsPlay = false
            request = null
            _state.value = PlaybackState(
                item = next.item,
                positionMs = next.startPositionMs,
                stopReason = StopReason.BLOCKED,
            )
            return
        }
        val token = generation
        request = next
        _state.value = PlaybackState(
            phase = PlaybackPhase.PREPARING,
            item = next.item,
            positionMs = next.startPositionMs,
            durationMs = next.item.runtimeMs ?: 0,
            maxBitrate = next.maxBitrate,
        )
        negotiation = scope.launch {
            val result = catching {
                val limit = listOfNotNull(next.maxBitrate, bitrateCap()).minOrNull()
                gateway.negotiate(next.copy(maxBitrate = limit))
            }
            if (token != generation) {
                // Too late, drop the stream and any conversion the server got ready for it
                result.getOrNull()?.let { discard(it) }
                return@launch
            }
            result.fold(
                onSuccess = { load(token, next, it) },
                onFailure = { fail(it as AppError) },
            )
        }
    }

    private fun load(token: Long, request: StreamRequest, stream: NegotiatedStream) {
        if (!canPlay) {
            discard(stream)
            loseAccess()
            return
        }
        val engine = engineFactory.create(request.item, SessionListener(token))
        this.stream = stream
        reporter = PlaybackReporter(
            gateway, checkpoints, checkpointKey(request.item.id), request.item, stream, reportingScope, reporter,
        )
        engineReady = false
        _engine.value = engine
        _state.value = _state.value.copy(
            phase = PlaybackPhase.BUFFERING,
            method = stream.method,
            audioTracks = stream.audioTracks,
            subtitleTracks = stream.subtitleTracks,
            selectedAudio = stream.selectedAudio,
            selectedSubtitle = stream.selectedSubtitle,
        )
        engine.load(stream, request.startPositionMs)
        startIfAllowed()
        ticker = scope.launch { tick(token) }
    }

    /** The only place that starts sound and video */
    private fun startIfAllowed() {
        val engine = _engine.value ?: return
        if (!canPlay) return loseAccess()
        if (wantsPlay && surfaceAvailable) engine.play()
    }

    private suspend fun tick(token: Long) {
        var elapsed = 0L
        while (scope.isActive && token == generation) {
            delay(POSITION_INTERVAL_MS)
            if (token != generation) return
            _state.value = _state.value.copy(positionMs = currentPosition(), durationMs = currentDuration())
            elapsed += POSITION_INTERVAL_MS
            if (elapsed >= REPORT_INTERVAL_MS) {
                elapsed = 0
                reporter?.progress(currentPosition(), isPaused = !wantsPlay)
            }
        }
    }

    private fun shutDown(reason: StopReason) {
        val position = currentPosition()
        val item = _state.value.item
        endSession(position)
        wantsPlay = false
        request = null
        _state.value = PlaybackState(item = item, positionMs = position, stopReason = reason)
    }

    private fun fail(error: AppError) {
        val position = currentPosition()
        endSession(position, failed = true)
        _state.value = _state.value.copy(phase = PlaybackPhase.FAILED, positionMs = position, error = error)
    }

    /** Cancels everything in progress and releases the player first, saving and reporting come after */
    private fun endSession(positionMs: Long, failed: Boolean = false) {
        generation++
        _engine.value?.shutDown()
        _engine.value = null
        negotiation?.cancel()
        negotiation = null
        ticker?.cancel()
        ticker = null
        stream = null
        engineReady = false
        reporter?.stop(positionMs, failed)
    }

    private fun discard(stream: NegotiatedStream) {
        val id = stream.playSessionId ?: return
        if (stream.method == DeliveryMethod.DIRECT_PLAY) return
        reportingScope.launch { catching { gateway.stopEncoding(id) } }
    }

    /** The last valid position, it's the player's once it has loaded, before that it's where it was told to start */
    private fun currentPosition(): Long {
        val engine = _engine.value
        return if (engine != null && engineReady) engine.positionMs.coerceAtLeast(0) else _state.value.positionMs
    }

    private fun currentDuration(): Long {
        val engineDuration = _engine.value?.durationMs ?: 0
        return if (engineDuration > 0) engineDuration else _state.value.durationMs
    }

    private fun publishPhase(isPlaying: Boolean) {
        val phase = when {
            isPlaying -> PlaybackPhase.PLAYING
            wantsPlay -> PlaybackPhase.BUFFERING
            else -> PlaybackPhase.PAUSED
        }
        _state.value = _state.value.copy(phase = phase, positionMs = currentPosition(), durationMs = currentDuration())
    }

    /** Only passes on engine events while the session that made the engine is still the current one */
    private inner class SessionListener(private val token: Long) : PlayerEngine.Listener {
        private fun ifCurrent(action: () -> Unit) {
            if (token != generation) return
            if (!canPlay) loseAccess() else action()
        }

        override fun onReady() = ifCurrent {
            engineReady = true
            if (!wantsPlay) publishPhase(isPlaying = false)
        }

        override fun onBuffering() = ifCurrent {
            if (wantsPlay) publishPhase(isPlaying = false)
        }

        override fun onPlayingChanged(isPlaying: Boolean) = ifCurrent {
            publishPhase(isPlaying)
            if (isPlaying) reporter?.start(currentPosition())
        }

        override fun onInterrupted() = ifCurrent { pause() }

        override fun onPlayRequested() = ifCurrent { resume() }

        override fun onPauseRequested() = ifCurrent { pause() }

        override fun onSeekRequested(positionMs: Long) = ifCurrent { seekTo(positionMs) }

        override fun onEnded() = ifCurrent {
            val end = currentDuration().takeIf { it > 0 } ?: currentPosition()
            endSession(end)
            wantsPlay = false
            _state.value = _state.value.copy(phase = PlaybackPhase.ENDED, positionMs = end)
        }

        override fun onTrackUnavailable() = ifCurrent { fallBackToServer(AppError.NoCompatibleStream()) }

        override fun onError(error: EngineError) = ifCurrent {
            if (error.error is AppError.SessionExpired) onSessionRejected()
            when (error) {
                is EngineError.Unsupported -> fallBackToServer(error.error)
                is EngineError.Network -> fail(error.error)
            }
        }
    }

    /** If this device can't use the original file, asks the server for a converted one, only once */
    private fun fallBackToServer(error: AppError) {
        if (request?.allowDirectPlay == true && stream?.method == DeliveryMethod.DIRECT_PLAY) {
            renegotiate { it.copy(allowDirectPlay = false) }
        } else {
            fail(error)
        }
    }

    private companion object {
        const val POSITION_INTERVAL_MS = 500L
        const val REPORT_INTERVAL_MS = 10_000L
    }
}
