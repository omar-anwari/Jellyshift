package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.AppError

/** How far the back and forward buttons jump, on screen and on the car */
const val SKIP_MS = 10_000L

/** Sent as the subtitle stream index to turn subtitles off */
const val SUBTITLE_NONE = -1

data class StreamRequest(
    val item: MediaItem,
    val startPositionMs: Long,
    /** Null means the server or user preference decides */
    val audioIndex: Int? = null,
    val subtitleIndex: Int? = null,
    /** The version of the file once we know it, stream indexes only make sense within one version */
    val mediaSourceId: String? = null,
    val maxBitrate: Int? = null,
    val allowDirectPlay: Boolean = true,
)

enum class DeliveryMethod(val label: String) {
    DIRECT_PLAY("Direct play"),
    DIRECT_STREAM("Direct stream"),
    TRANSCODE("Converted by server"),
}

data class AudioTrack(val index: Int, val label: String, val language: String?)

data class SubtitleTrack(
    val index: Int,
    val label: String,
    val language: String?,
    /** ASS/SSA loses its positioning and effects when the phone renders it */
    val simplifiedStyling: Boolean = false,
    val burnedIn: Boolean = false,
)

/** A text subtitle file that's fetched next to the video */
data class SideloadedSubtitle(val index: Int, val url: String, val mimeType: String, val language: String?)

/** Picks a track inside a direct-played file, the [ordinal]-th of [count] tracks of that kind */
data class EmbeddedTrack(val ordinal: Int, val count: Int)

/**
 * A stream the server picked. Direct files and Jellyfin's HLS playlists both use the item's full timeline
 * starting at zero, so the player position is the same as the item position and the start only gets
 * applied once, as a seek
 */
data class NegotiatedStream(
    val url: String,
    val isHls: Boolean,
    val method: DeliveryMethod,
    val mediaSourceId: String?,
    val playSessionId: String?,
    val audioTracks: List<AudioTrack>,
    val subtitleTracks: List<SubtitleTrack>,
    val selectedAudio: Int?,
    val selectedSubtitle: Int?,
    val embeddedAudio: EmbeddedTrack? = null,
    val embeddedSubtitle: EmbeddedTrack? = null,
    val sideloadedSubtitle: SideloadedSubtitle? = null,
) {
    override fun toString(): String = "NegotiatedStream(method=$method, hls=$isHls)"
}

data class PlaybackReport(
    val item: MediaItem,
    val stream: NegotiatedStream,
    val positionMs: Long,
    val isPaused: Boolean,
    val failed: Boolean = false,
)

/** All calls throw [AppError] */
interface PlaybackGateway {
    suspend fun negotiate(request: StreamRequest): NegotiatedStream
    suspend fun reportStart(report: PlaybackReport)
    suspend fun reportProgress(report: PlaybackReport)
    suspend fun reportStopped(report: PlaybackReport)

    /** Ends a conversion on the server, safe to call when there isn't one */
    suspend fun stopEncoding(playSessionId: String)
}

enum class PlaybackPhase { IDLE, PREPARING, BUFFERING, PLAYING, PAUSED, ENDED, FAILED }

enum class StopReason { USER_EXIT, ACCESS_LOST, BLOCKED }

data class PlaybackState(
    val phase: PlaybackPhase = PlaybackPhase.IDLE,
    val item: MediaItem? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val method: DeliveryMethod? = null,
    val audioTracks: List<AudioTrack> = emptyList(),
    val subtitleTracks: List<SubtitleTrack> = emptyList(),
    val selectedAudio: Int? = null,
    val selectedSubtitle: Int? = null,
    val maxBitrate: Int? = null,
    val error: AppError? = null,
    val stopReason: StopReason? = null,
) {
    val isActive: Boolean get() = phase != PlaybackPhase.IDLE

    /** Video can only be drawn while there's a player */
    val showsVideo: Boolean
        get() = phase == PlaybackPhase.PLAYING || phase == PlaybackPhase.PAUSED || phase == PlaybackPhase.BUFFERING
}
