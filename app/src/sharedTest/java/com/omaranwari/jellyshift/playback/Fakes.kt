package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.host.HostAccess
import com.omaranwari.jellyshift.host.HostAccessMonitor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.util.UUID

fun episode(
    id: UUID = UUID.randomUUID(),
    positionTicks: Long = 0,
    played: Boolean = false,
    runtimeMs: Long = 1_440_000,
) = MediaItem(
    id = id,
    type = ItemType.EPISODE,
    title = "Pilot",
    seriesTitle = "Test Show",
    seriesId = UUID(1, 1),
    seasonNumber = 1,
    episodeNumber = 1,
    runtimeMs = runtimeMs,
    positionTicks = positionTicks,
    played = played,
)

fun directStream(session: String = "session") = NegotiatedStream(
    url = "https://example.com/video",
    isHls = false,
    method = DeliveryMethod.DIRECT_PLAY,
    mediaSourceId = "source",
    playSessionId = session,
    audioTracks = listOf(AudioTrack(1, "English", "eng"), AudioTrack(2, "Japanese", "jpn")),
    subtitleTracks = listOf(SubtitleTrack(3, "English", "eng")),
    selectedAudio = 1,
    selectedSubtitle = null,
)

fun transcodedStream(session: String = "session") =
    directStream(session).copy(isHls = true, method = DeliveryMethod.TRANSCODE)

class FakeHost(access: HostAccess = HostAccess.Parked) : HostAccessMonitor {
    private val listeners = mutableListOf<HostAccessMonitor.Listener>()
    override var current: HostAccess = access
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

class FakeEngine(val listener: PlayerEngine.Listener) : PlayerEngine {
    override var positionMs = 0L
    override var durationMs = 1_440_000L
    var loaded: NegotiatedStream? = null
    var playing = false
    var playCalls = 0
    var shutDowns = 0

    override fun load(stream: NegotiatedStream, startPositionMs: Long) {
        loaded = stream
        positionMs = startPositionMs
    }

    override fun play() {
        check(shutDowns == 0) { "play() after shutDown()" }
        playCalls++
        playing = true
    }

    override fun pause() {
        playing = false
    }

    override fun seekTo(positionMs: Long) {
        this.positionMs = positionMs
    }

    override fun shutDown() {
        shutDowns++
        playing = false
    }

    fun startPlaying() {
        listener.onReady()
        listener.onPlayingChanged(true)
    }
}

class FakeGateway : PlaybackGateway {
    val requests = mutableListOf<StreamRequest>()
    val log = mutableListOf<String>()
    val reports = mutableListOf<PlaybackReport>()
    var next: (StreamRequest) -> NegotiatedStream = { directStream("session${requests.size}") }

    /** When this is set, negotiation waits here and ignores cancellation, like a response that's already on its way */
    var gate: CompletableDeferred<Unit>? = null
    var offline = false
    var hangReports: CompletableDeferred<Unit>? = null

    override suspend fun negotiate(request: StreamRequest): NegotiatedStream {
        requests += request
        gate?.let { withContext(NonCancellable) { it.await() } }
        if (offline) throw AppError.Unreachable()
        return next(request)
    }

    override suspend fun reportStart(report: PlaybackReport) = record("start", report)
    override suspend fun reportProgress(report: PlaybackReport) = record("progress", report)
    override suspend fun reportStopped(report: PlaybackReport) = record("stop", report)

    override suspend fun stopEncoding(playSessionId: String) {
        log += "encoding:$playSessionId"
    }

    private suspend fun record(name: String, report: PlaybackReport) {
        hangReports?.await()
        if (offline) throw AppError.Unreachable()
        log += "$name:${report.stream.playSessionId}@${report.positionMs}"
        reports += report
    }
}

class FakeCheckpoints : CheckpointStore {
    val values = mutableMapOf<CheckpointKey, Checkpoint>()

    override suspend fun snapshot(serverId: String, userId: UUID) = values.mapKeys { it.key.itemId }

    override suspend fun update(key: CheckpointKey, transform: (Checkpoint?) -> Checkpoint?) {
        val next = transform(values[key])
        if (next == null) values -= key else values[key] = next
    }

    override suspend fun clearUser(serverId: String, userId: UUID) = values.clear()
}
