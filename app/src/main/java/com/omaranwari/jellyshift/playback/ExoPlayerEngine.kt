package com.omaranwari.jellyshift.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.isTlsFailure
import okhttp3.OkHttpClient

@OptIn(UnstableApi::class)
class ExoPlayerEngine(
    context: Context,
    httpClient: OkHttpClient,
    item: com.omaranwari.jellyshift.catalog.MediaItem,
    /** How far the back and forward buttons on the car jump, same as the ones on screen */
    skipMs: Long,
    private val listener: PlayerEngine.Listener,
) : PlayerEngine, Player.Listener {

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(httpClient)))
        .setHandleAudioBecomingNoisy(true)
        .setReleaseTimeoutMs(RELEASE_TIMEOUT_MS)
        .setSeekBackIncrementMs(skipMs)
        .setSeekForwardIncrementMs(skipMs)
        .build()

    val controls = MediaControls(context, player, item, httpClient, listener)

    // Handle focus here and not in ExoPlayer, it would resume by itself after an interruption
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener(
            { change -> if (change < 0) listener.onInterrupted() },
            Handler(Looper.getMainLooper()),
        )
        .build()

    private var stream: NegotiatedStream? = null
    private var tracksApplied = false

    override val positionMs: Long get() = player.currentPosition
    override val durationMs: Long get() = player.duration.takeIf { it != C.TIME_UNSET } ?: 0

    init {
        player.setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            false,
        )
        player.addListener(this)
    }

    override fun load(stream: NegotiatedStream, startPositionMs: Long) {
        this.stream = stream
        player.playWhenReady = false
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, stream.sideloadedSubtitle == null && stream.embeddedSubtitle == null)
            .build()
        val item = MediaItem.Builder()
            .setUri(stream.url)
            .setMimeType(if (stream.isHls) MimeTypes.APPLICATION_M3U8 else null)
            .setSubtitleConfigurations(
                listOfNotNull(
                    stream.sideloadedSubtitle?.let {
                        MediaItem.SubtitleConfiguration.Builder(it.url.toUri())
                            .setId(SIDELOADED_ID)
                            .setMimeType(it.mimeType)
                            .setLanguage(it.language)
                            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                            .build()
                    },
                ),
            )
            .build()
        player.setMediaItem(item, startPositionMs)
        player.prepare()
    }

    override fun play() {
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            listener.onInterrupted()
            return
        }
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    override fun shutDown() {
        player.removeListener(this)
        player.clearVideoSurface()
        player.volume = 0f
        player.playWhenReady = false
        player.stop()
        controls.release()
        player.release()
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY -> listener.onReady()
            Player.STATE_BUFFERING -> listener.onBuffering()
            Player.STATE_ENDED -> listener.onEnded()
            Player.STATE_IDLE -> Unit
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onPlayingChanged(isPlaying)

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
            listener.onInterrupted()
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        val stream = stream ?: return
        if (tracksApplied || tracks.isEmpty) return
        tracksApplied = true
        val parameters = player.trackSelectionParameters.buildUpon()
        stream.embeddedAudio?.let { wanted ->
            // If a file only has one track there's nothing to pick, doesn't matter what the container calls it
            if (wanted.count > 1) {
                val group = tracks.embedded(C.TRACK_TYPE_AUDIO, wanted) ?: return listener.onTrackUnavailable()
                parameters.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            }
        }
        stream.embeddedSubtitle?.let { wanted ->
            val group = tracks.embedded(C.TRACK_TYPE_TEXT, wanted) ?: return listener.onTrackUnavailable()
            parameters.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
        }
        if (stream.sideloadedSubtitle != null) {
            tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSideloaded }
                ?.let { parameters.setOverrideForType(TrackSelectionOverride(it.mediaTrackGroup, 0)) }
        }
        player.trackSelectionParameters = parameters.build()
    }

    /** Null if the player and server see a different number of tracks, since we can't trust the order then */
    private fun Tracks.embedded(type: Int, wanted: EmbeddedTrack): Tracks.Group? =
        groups.filter { it.type == type && !it.isSideloaded }
            .takeIf { it.size == wanted.count }
            ?.get(wanted.ordinal)
            ?.takeIf { it.isSupported }

    private val Tracks.Group.isSideloaded get() = getTrackFormat(0).id.orEmpty().endsWith(SIDELOADED_ID)

    override fun onPlayerError(error: PlaybackException) {
        val causes = generateSequence<Throwable>(error) { it.cause }.take(MAX_CAUSES).toList()
        val status = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
        listener.onError(
            when {
                status == 401 -> EngineError.Network(AppError.SessionExpired())
                status != null -> EngineError.Network(AppError.Server(status))
                error.isTlsFailure -> EngineError.Network(AppError.Tls(error))
                error.errorCode in IO_ERRORS -> EngineError.Network(AppError.Unreachable(error))
                else -> EngineError.Unsupported(AppError.Playback(error))
            },
        )
    }

    private companion object {
        const val SIDELOADED_ID = "jellyshift-subtitle"
        const val RELEASE_TIMEOUT_MS = 200L
        const val MAX_CAUSES = 10
        val IO_ERRORS = PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
    }
}
