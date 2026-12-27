package com.omaranwari.jellyshift.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.omaranwari.jellyshift.catalog.ItemType
import com.omaranwari.jellyshift.catalog.MediaItem
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Tells Android and the car what's playing, and takes play, pause and seek from their buttons.
 *
 * Buttons never touch the player directly, they go to [listener] so the coordinator's parked check always runs.
 * This only exists while there's a player, so after leaving Park there's nothing left for a button to start
 */
@OptIn(UnstableApi::class)
class MediaControls(
    private val context: Context,
    player: Player,
    item: MediaItem,
    httpClient: OkHttpClient,
    private val listener: PlayerEngine.Listener,
) {
    private val buttons = Buttons(player, item)
    private var released = false

    val session: MediaSession = MediaSession.Builder(context, buttons).build()

    // Sent as a picture and not a URL, so other apps never see the server's address
    private val artwork: Call? = (item.landscapeUrl ?: item.posterUrl)
        ?.let { httpClient.newCall(Request.Builder().url(it).build()) }
        ?.apply { enqueue(ArtworkCallback()) }

    fun release() {
        released = true
        artwork?.cancel()
        session.release()
    }

    private inner class Buttons(player: Player, item: MediaItem) : ForwardingSimpleBasePlayer(player) {
        private var metadata = MediaMetadata.Builder()
            .setTitle(item.heading)
            .setArtist(item.subheading)
            .setMediaType(if (item.type == ItemType.EPISODE) MediaMetadata.MEDIA_TYPE_TV_SHOW else MediaMetadata.MEDIA_TYPE_MOVIE)
            .build()

        fun showArtwork(image: ByteArray) {
            metadata = metadata.buildUpon().setArtworkData(image, MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
            invalidateState()
        }

        override fun getState(): State = super.getState().buildUpon()
            .setAvailableCommands(COMMANDS)
            .setPlaylist(player.currentTimeline, player.currentTracks, metadata)
            .build()

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) listener.onPlayRequested() else listener.onPauseRequested()
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            if (positionMs != C.TIME_UNSET) listener.onSeekRequested(positionMs)
            return Futures.immediateVoidFuture()
        }
    }

    private inner class ArtworkCallback : Callback {
        // The controls still work without a picture
        override fun onFailure(call: Call, e: IOException) = Unit

        override fun onResponse(call: Call, response: Response) {
            val image = try {
                response.use { if (it.isSuccessful) it.body.source().readSmallImage() else null }
            } catch (_: IOException) {
                null
            } ?: return
            context.mainExecutor.execute { if (!released) buttons.showArtwork(image) }
        }
    }

    private fun okio.BufferedSource.readSmallImage(): ByteArray? =
        if (request(MAX_ARTWORK_BYTES + 1)) null else readByteArray()

    private companion object {
        /** Bigger pictures might not fit when Android passes them to another app */
        const val MAX_ARTWORK_BYTES = 512L * 1024

        /** No stop, volume, playlist or video surface, other apps only get what's in this list */
        val COMMANDS: Player.Commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA,
        ).build()
    }
}
