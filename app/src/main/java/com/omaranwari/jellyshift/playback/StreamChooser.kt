package com.omaranwari.jellyshift.playback

import androidx.media3.common.MimeTypes
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.ServerUrl
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import java.util.UUID

/** Turns the server's playback decision into something the player can load */
object StreamChooser {
    fun choose(
        source: MediaSourceInfo,
        itemId: UUID,
        playSessionId: String?,
        serverUrl: ServerUrl,
        deviceId: String,
        requestedAudio: Int?,
        requestedSubtitle: Int?,
    ): NegotiatedStream {
        val streams = source.mediaStreams.orEmpty()
        val audio = streams.filter { it.type == MediaStreamType.AUDIO }
        val subtitles = streams.filter { it.type == MediaStreamType.SUBTITLE }
        val selectedAudio = (requestedAudio ?: source.defaultAudioStreamIndex)
            ?.takeIf { index -> audio.any { it.index == index } } ?: audio.firstOrNull()?.index
        val selectedSubtitle = (requestedSubtitle ?: source.defaultSubtitleStreamIndex)
            ?.let { index -> subtitles.firstOrNull { it.index == index } }

        val method = when {
            source.supportsDirectPlay -> DeliveryMethod.DIRECT_PLAY
            source.transcodingUrl == null -> throw AppError.NoCompatibleStream()
            // We only ask for HLS, and only HLS keeps the item's full timeline
            source.transcodingSubProtocol != MediaStreamProtocol.HLS -> throw AppError.NoCompatibleStream()
            source.supportsDirectStream -> DeliveryMethod.DIRECT_STREAM
            else -> DeliveryMethod.TRANSCODE
        }
        val url = if (method == DeliveryMethod.DIRECT_PLAY) {
            serverUrl.url.newBuilder()
                .addPathSegments("Videos/$itemId/stream")
                .addQueryParameter("static", "true")
                .addQueryParameter("mediaSourceId", source.id)
                .addQueryParameter("deviceId", deviceId)
                .apply {
                    playSessionId?.let { addQueryParameter("playSessionId", it) }
                    source.eTag?.let { addQueryParameter("tag", it) }
                }
                .build()
        } else {
            resolve(serverUrl, checkNotNull(source.transcodingUrl))
        }

        val direct = method == DeliveryMethod.DIRECT_PLAY
        val external = selectedSubtitle?.takeIf { it.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL }
        return NegotiatedStream(
            url = url.toString(),
            isHls = !direct,
            method = method,
            mediaSourceId = source.id,
            playSessionId = playSessionId,
            audioTracks = audio.map { AudioTrack(it.index, it.label(), it.language) },
            subtitleTracks = subtitles.map {
                SubtitleTrack(
                    index = it.index,
                    label = it.label(),
                    language = it.language,
                    simplifiedStyling = it.isStyled && it.deliveryMethod != SubtitleDeliveryMethod.ENCODE,
                    burnedIn = it.deliveryMethod == SubtitleDeliveryMethod.ENCODE,
                )
            },
            selectedAudio = selectedAudio,
            selectedSubtitle = selectedSubtitle?.index,
            embeddedAudio = if (direct) embedded(audio, selectedAudio) else null,
            embeddedSubtitle = selectedSubtitle
                ?.takeIf { direct && it.deliveryMethod == SubtitleDeliveryMethod.EMBED }
                ?.let { embedded(subtitles, it.index) },
            sideloadedSubtitle = external?.let { subtitle ->
                val path = subtitle.deliveryUrl ?: return@let null
                val subtitleUrl = resolve(serverUrl, path)
                SideloadedSubtitle(
                    index = subtitle.index,
                    url = subtitleUrl.toString(),
                    mimeType = mimeType(subtitleUrl.encodedPath.substringAfterLast('.')) ?: return@let null,
                    language = subtitle.language,
                )
            },
        )
    }

    private fun resolve(serverUrl: ServerUrl, path: String) =
        try {
            serverUrl.resolveServerPath(path)
        } catch (_: IllegalArgumentException) {
            throw AppError.NoCompatibleStream()
        }

    private fun embedded(streams: List<MediaStream>, index: Int?): EmbeddedTrack? {
        val inFile = streams.filter { !it.isExternal }.sortedBy { it.index }
        val ordinal = inFile.indexOfFirst { it.index == index }
        return if (ordinal < 0) null else EmbeddedTrack(ordinal, inFile.size)
    }

    private val MediaStream.isStyled get() = codec.equals("ass", true) || codec.equals("ssa", true)

    private fun MediaStream.label(): String =
        displayTitle?.takeIf { it.isNotBlank() } ?: title ?: language ?: "Track $index"

    private fun mimeType(extension: String): String? = when (extension.lowercase()) {
        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        else -> null
    }
}
