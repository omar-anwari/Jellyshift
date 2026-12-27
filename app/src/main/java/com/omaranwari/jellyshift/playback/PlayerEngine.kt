package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.catalog.MediaItem
import com.omaranwari.jellyshift.core.AppError

/** One player for one stream, only the coordinator creates, uses and releases it, on the main thread */
interface PlayerEngine {
    val positionMs: Long
    val durationMs: Long

    /** Starts buffering, you can't hear or see anything until [play] */
    fun load(stream: NegotiatedStream, startPositionMs: Long)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)

    /** Hides the video, cuts the audio, stops network activity and releases the player, all synchronously */
    fun shutDown()

    interface Listener {
        fun onReady()
        fun onBuffering()

        /** Fires with true when frames and audio are actually moving */
        fun onPlayingChanged(isPlaying: Boolean)

        /** Lost audio focus or the headphones got unplugged */
        fun onInterrupted()

        /** Someone used the buttons on the car, headphones or a watch. These are only requests, the coordinator decides */
        fun onPlayRequested()
        fun onPauseRequested()
        fun onSeekRequested(positionMs: Long)
        fun onEnded()

        /** Couldn't find the embedded track we asked for in the file */
        fun onTrackUnavailable()
        fun onError(error: EngineError)
    }

    fun interface Factory {
        fun create(item: MediaItem, listener: Listener): PlayerEngine
    }
}

sealed interface EngineError {
    val error: AppError

    data class Network(override val error: AppError) : EngineError

    /** The device can't decode or parse this stream, a converted one might work */
    data class Unsupported(override val error: AppError) : EngineError
}
