package com.omaranwari.jellyshift.playback

import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.core.Settings
import com.omaranwari.jellyshift.core.mappingErrors
import com.omaranwari.jellyshift.core.msToTicks
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.delete
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.RepeatMode

class JellyfinPlaybackGateway(
    private val clients: JellyfinClients,
    private val sessions: SessionManager,
    private val settings: suspend () -> Settings,
    private val decoders: () -> DecoderSupport,
) : PlaybackGateway {

    override suspend fun negotiate(request: StreamRequest): NegotiatedStream = call { api, session ->
        val settings = settings()
        val maxBitrate = request.maxBitrate ?: DeviceProfiles.DEFAULT_MAX_BITRATE
        val tracks = TrackPreferences.choose(request, settings)
        // Without the version the server ignores the picked tracks when it converts, and plays its own default
        val sourceId = request.mediaSourceId ?: request.item.mediaSourceId.takeIf { tracks != TrackPreferences.Choice(null, null) }
        val response = api.mediaInfoApi.getPostedPlaybackInfo(
            itemId = request.item.id,
            data = PlaybackInfoDto(
                userId = session.userId,
                mediaSourceId = sourceId,
                maxStreamingBitrate = maxBitrate,
                startTimeTicks = request.startPositionMs.msToTicks(),
                audioStreamIndex = tracks.audioIndex,
                subtitleStreamIndex = tracks.subtitleIndex,
                deviceProfile = DeviceProfiles.build(decoders(), maxBitrate, settings.burnInStyledSubtitles),
                enableDirectPlay = request.allowDirectPlay,
                enableDirectStream = true,
                enableTranscoding = true,
                allowVideoStreamCopy = true,
                allowAudioStreamCopy = true,
                autoOpenLiveStream = false,
            ),
        ).content
        if (response.errorCode != null) throw AppError.NoCompatibleStream()
        val source = response.mediaSources.firstOrNull { it.id == sourceId }
            ?: response.mediaSources.firstOrNull()
            ?: throw AppError.NoCompatibleStream()
        StreamChooser.choose(
            source = source,
            itemId = request.item.id,
            playSessionId = response.playSessionId,
            serverUrl = session.serverUrl,
            deviceId = clients.deviceId,
            requestedAudio = tracks.audioIndex,
            requestedSubtitle = tracks.subtitleIndex,
        )
    }

    override suspend fun reportStart(report: PlaybackReport) = call { api, _ ->
        api.sessionApi.reportPlaybackStart(
            PlaybackStartInfo(
                canSeek = true,
                itemId = report.item.id,
                mediaSourceId = report.stream.mediaSourceId,
                audioStreamIndex = report.stream.selectedAudio,
                subtitleStreamIndex = report.stream.selectedSubtitle ?: SUBTITLE_NONE,
                isPaused = report.isPaused,
                isMuted = false,
                positionTicks = report.positionMs.msToTicks(),
                playMethod = report.stream.method.toSdk(),
                playSessionId = report.stream.playSessionId,
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
        Unit
    }

    override suspend fun reportProgress(report: PlaybackReport) = call { api, _ ->
        api.sessionApi.reportPlaybackProgress(
            PlaybackProgressInfo(
                canSeek = true,
                itemId = report.item.id,
                mediaSourceId = report.stream.mediaSourceId,
                audioStreamIndex = report.stream.selectedAudio,
                subtitleStreamIndex = report.stream.selectedSubtitle ?: SUBTITLE_NONE,
                isPaused = report.isPaused,
                isMuted = false,
                positionTicks = report.positionMs.msToTicks(),
                playMethod = report.stream.method.toSdk(),
                playSessionId = report.stream.playSessionId,
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
        Unit
    }

    override suspend fun reportStopped(report: PlaybackReport) = call { api, _ ->
        api.sessionApi.reportPlaybackStopped(
            PlaybackStopInfo(
                itemId = report.item.id,
                mediaSourceId = report.stream.mediaSourceId,
                positionTicks = report.positionMs.msToTicks(),
                playSessionId = report.stream.playSessionId,
                failed = report.failed,
            ),
        )
        Unit
    }

    override suspend fun stopEncoding(playSessionId: String) = call { api, _ ->
        // The SDK doesn't have this one but it's what Jellyfin's own clients call
        api.delete<Unit>(
            "/Videos/ActiveEncodings",
            queryParameters = mapOf("deviceId" to clients.deviceId, "playSessionId" to playSessionId),
        )
        Unit
    }

    private suspend fun <T> call(block: suspend (ApiClient, Session) -> T): T =
        sessions.withSession { session -> mappingErrors { block(clients.forSession(session), session) } }

    private fun DeliveryMethod.toSdk() = when (this) {
        DeliveryMethod.DIRECT_PLAY -> PlayMethod.DIRECT_PLAY
        DeliveryMethod.DIRECT_STREAM -> PlayMethod.DIRECT_STREAM
        DeliveryMethod.TRANSCODE -> PlayMethod.TRANSCODE
    }
}

/** Uses the phone's language preferences when the user hasn't picked a track for this playback */
object TrackPreferences {
    data class Choice(val audioIndex: Int?, val subtitleIndex: Int?)

    fun choose(request: StreamRequest, settings: Settings): Choice {
        val item = request.item
        val audio = request.audioIndex ?: settings.audioLanguage?.let { language ->
            item.audioStreams.filter { it.language == language }.maxByOrNull { it.isDefault }?.index
        }
        val subtitle = request.subtitleIndex ?: when (val language = settings.subtitleLanguage) {
            null -> null
            Settings.SUBTITLES_OFF -> SUBTITLE_NONE
            // Go for full dialogue over a forced track that only has signs
            else -> item.subtitleStreams.filter { it.language == language }
                .maxWithOrNull(compareBy({ !it.isForced }, { it.isDefault }))?.index
        }
        return Choice(audio, subtitle)
    }
}
