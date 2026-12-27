package com.omaranwari.jellyshift.playback

import androidx.media3.common.MimeTypes
import com.omaranwari.jellyshift.catalog.StreamSummary
import com.omaranwari.jellyshift.core.AppError
import com.omaranwari.jellyshift.core.ServerUrl
import com.omaranwari.jellyshift.core.Settings
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaSourceType
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class StreamChooserTest {
    private val itemId = UUID(1, 2)
    private val server = ServerUrl.parseOrNull("https://host/jellyfin")!!

    private fun stream(
        index: Int,
        type: MediaStreamType,
        codec: String,
        delivery: SubtitleDeliveryMethod? = null,
        url: String? = null,
        external: Boolean = false,
    ) = MediaStream(
        index = index, type = type, codec = codec, deliveryMethod = delivery, deliveryUrl = url, isExternal = external,
        isInterlaced = false, isDefault = false, isForced = false, isHearingImpaired = false, isOriginal = false,
        isTextSubtitleStream = false, supportsExternalStream = false,
    )

    private val streams = listOf(
        stream(0, MediaStreamType.SUBTITLE, "srt", SubtitleDeliveryMethod.EXTERNAL, "/Videos/1/2/Subtitles/0/0/Stream.srt?ApiKey=secret", external = true),
        stream(1, MediaStreamType.VIDEO, "h264"),
        stream(2, MediaStreamType.AUDIO, "aac"),
        stream(3, MediaStreamType.AUDIO, "ac3"),
        stream(4, MediaStreamType.SUBTITLE, "ass", SubtitleDeliveryMethod.EXTERNAL, "/Videos/1/2/Subtitles/4/0/Stream.ass"),
        stream(5, MediaStreamType.SUBTITLE, "pgssub", SubtitleDeliveryMethod.EMBED),
    )

    private fun source(
        direct: Boolean = false,
        remux: Boolean = false,
        transcodingUrl: String? = null,
        protocol: MediaStreamProtocol = MediaStreamProtocol.HLS,
    ) = MediaSourceInfo(
        id = "source", path = "/mnt/media/secret/file.mkv", protocol = MediaProtocol.FILE, type = MediaSourceType.DEFAULT,
        isRemote = false, readAtNativeFramerate = false, ignoreDts = false, ignoreIndex = false, genPtsInput = false,
        supportsTranscoding = true, supportsDirectStream = remux, supportsDirectPlay = direct, isInfiniteStream = false,
        requiresOpening = false, requiresClosing = false, requiresLooping = false, supportsProbing = true,
        hasSegments = false, mediaStreams = streams, transcodingUrl = transcodingUrl, transcodingSubProtocol = protocol,
        defaultAudioStreamIndex = 2, defaultSubtitleStreamIndex = 4,
    )

    private fun choose(source: MediaSourceInfo, audio: Int? = null, subtitle: Int? = null) =
        StreamChooser.choose(source, itemId, "play-1", server, "device-1", audio, subtitle)

    @Test
    fun `prefers direct play through the server, never its file path`() {
        val chosen = choose(source(direct = true, remux = true, transcodingUrl = "/videos/x/master.m3u8"), audio = 3)
        assertEquals(DeliveryMethod.DIRECT_PLAY, chosen.method)
        assertTrue(chosen.url.startsWith("https://host/jellyfin/Videos/$itemId/stream?static=true"))
        assertTrue(chosen.url.contains("mediaSourceId=source"))
        assertFalse(chosen.url.contains("secret"))
        assertEquals(EmbeddedTrack(ordinal = 1, count = 2), chosen.embeddedAudio)
    }

    @Test
    fun `then a remux, then a conversion, without the token in the address`() {
        val url = "/videos/x/master.m3u8?ApiKey=secret&PlaySessionId=play-1"
        val remux = choose(source(remux = true, transcodingUrl = url))
        assertEquals(DeliveryMethod.DIRECT_STREAM, remux.method)
        assertEquals("https://host/jellyfin/videos/x/master.m3u8?PlaySessionId=play-1", remux.url)
        assertNull("the server already picked the track", remux.embeddedAudio)
        assertEquals(DeliveryMethod.TRANSCODE, choose(source(transcodingUrl = url)).method)
    }

    @Test
    fun `refuses streams it can't place on the item's timeline`() {
        assertThrows(AppError.NoCompatibleStream::class.java) { choose(source()) }
        assertThrows(AppError.NoCompatibleStream::class.java) {
            choose(source(transcodingUrl = "/videos/x/stream.mp4", protocol = MediaStreamProtocol.HTTP))
        }
        assertThrows(AppError.NoCompatibleStream::class.java) {
            choose(source(transcodingUrl = "https://elsewhere.example/master.m3u8"))
        }
    }

    @Test
    fun `delivers subtitles the way the server chose`() {
        val direct = source(direct = true)
        choose(direct).let {
            assertEquals("the server's default", 4, it.selectedSubtitle)
            assertEquals(MimeTypes.TEXT_SSA, it.sideloadedSubtitle?.mimeType)
            assertTrue(it.subtitleTracks.single { track -> track.index == 4 }.simplifiedStyling)
        }
        choose(direct, subtitle = 0).sideloadedSubtitle!!.let {
            assertEquals("https://host/jellyfin/Videos/1/2/Subtitles/0/0/Stream.srt", it.url)
            assertEquals(MimeTypes.APPLICATION_SUBRIP, it.mimeType)
        }
        choose(direct, subtitle = 5).let {
            assertNull(it.sideloadedSubtitle)
            assertEquals("external files aren't counted", EmbeddedTrack(ordinal = 1, count = 2), it.embeddedSubtitle)
        }
        choose(direct, subtitle = SUBTITLE_NONE).let {
            assertNull(it.selectedSubtitle)
            assertNull(it.sideloadedSubtitle)
            assertNull(it.embeddedSubtitle)
        }
    }

    @Test
    fun `phone language preferences apply until the user picks a track`() {
        val item = episode().copy(
            audioStreams = listOf(StreamSummary(1, "eng", true, false), StreamSummary(2, "jpn", false, false)),
            subtitleStreams = listOf(StreamSummary(3, "eng", true, isForced = true), StreamSummary(4, "eng", false, false)),
        )
        val settings = Settings(audioLanguage = "jpn", subtitleLanguage = "eng")
        val request = StreamRequest(item, 0)
        assertEquals(TrackPreferences.Choice(2, 4), TrackPreferences.choose(request, settings))
        assertEquals(TrackPreferences.Choice(null, null), TrackPreferences.choose(request, Settings()))
        assertEquals(
            TrackPreferences.Choice(1, SUBTITLE_NONE),
            TrackPreferences.choose(request.copy(audioIndex = 1), settings.copy(subtitleLanguage = Settings.SUBTITLES_OFF)),
        )
    }
}
