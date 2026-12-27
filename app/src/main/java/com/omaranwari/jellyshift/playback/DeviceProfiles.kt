package com.omaranwari.jellyshift.playback

import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.media.MediaFormat
import org.jellyfin.sdk.model.api.CodecProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileCondition
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodingProfile

/** What this phone's decoders support, using Jellyfin's codec names */
data class DecoderSupport(
    val videoCodecs: Set<String>,
    val audioCodecs: Set<String>,
    val hevc10Bit: Boolean,
) {
    companion object {
        private val VIDEO = mapOf(
            "h264" to MediaFormat.MIMETYPE_VIDEO_AVC,
            "hevc" to MediaFormat.MIMETYPE_VIDEO_HEVC,
            "vp9" to MediaFormat.MIMETYPE_VIDEO_VP9,
            "av1" to MediaFormat.MIMETYPE_VIDEO_AV1,
        )
        private val AUDIO = mapOf(
            "aac" to MediaFormat.MIMETYPE_AUDIO_AAC,
            "mp3" to MediaFormat.MIMETYPE_AUDIO_MPEG,
            "opus" to MediaFormat.MIMETYPE_AUDIO_OPUS,
            "vorbis" to MediaFormat.MIMETYPE_AUDIO_VORBIS,
            "flac" to MediaFormat.MIMETYPE_AUDIO_FLAC,
            "ac3" to MediaFormat.MIMETYPE_AUDIO_AC3,
            "eac3" to MediaFormat.MIMETYPE_AUDIO_EAC3,
        )

        fun detect(): DecoderSupport {
            val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
            fun supports(mime: String) = decoders.any { info -> info.supportedTypes.any { it.equals(mime, true) } }
            val hevc10 = decoders.any { info ->
                info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) } &&
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_HEVC).profileLevels
                        .any { it.profile == CodecProfileLevel.HEVCProfileMain10 }
            }
            return DecoderSupport(
                videoCodecs = VIDEO.filterValues(::supports).keys + "h264",
                audioCodecs = AUDIO.filterValues(::supports).keys + "aac",
                hevc10Bit = hevc10,
            )
        }
    }
}

object DeviceProfiles {
    const val DEFAULT_MAX_BITRATE = 120_000_000

    fun build(support: DecoderSupport, maxBitrate: Int, burnInStyledSubtitles: Boolean): DeviceProfile {
        val video = support.videoCodecs.joinToString(",")
        val audio = support.audioCodecs.joinToString(",")
        // H.264 goes first since that's what the server encodes to, the others only get copied
        val hlsVideo = listOf("h264", "hevc").filter { it in support.videoCodecs }.joinToString(",")
        val hlsAudio = listOf("aac", "ac3", "eac3").filter { it in support.audioCodecs }.joinToString(",")
        return DeviceProfile(
            name = "Jellyshift",
            maxStreamingBitrate = maxBitrate,
            maxStaticBitrate = maxBitrate,
            directPlayProfiles = listOf(
                DirectPlayProfile(
                    container = "mp4,m4v,mov,mkv,webm",
                    videoCodec = video,
                    audioCodec = audio,
                    type = DlnaProfileType.VIDEO,
                ),
            ),
            transcodingProfiles = listOf(
                TranscodingProfile(
                    container = "mp4",
                    type = DlnaProfileType.VIDEO,
                    videoCodec = hlsVideo,
                    audioCodec = hlsAudio,
                    protocol = MediaStreamProtocol.HLS,
                    // Car speakers get a stereo mix
                    maxAudioChannels = "2",
                    conditions = emptyList(),
                ),
            ),
            containerProfiles = emptyList(),
            codecProfiles = listOf(
                videoProfile("h264", bitDepth = 8, listOf("SDR")),
                videoProfile(
                    "hevc",
                    bitDepth = if (support.hevc10Bit) 10 else 8,
                    // Dolby Vision without a compatible base layer has to be converted
                    if (support.hevc10Bit) HDR_RANGES else listOf("SDR"),
                ),
                videoProfile("vp9", bitDepth = 8, listOf("SDR")),
                videoProfile("av1", bitDepth = 10, listOf("SDR", "HDR10", "HDR10Plus", "HLG")),
            ),
            subtitleProfiles = buildList {
                listOf("srt", "subrip", "vtt", "webvtt").forEach { add(SubtitleProfile(it, SubtitleDeliveryMethod.EXTERNAL)) }
                val styled = if (burnInStyledSubtitles) SubtitleDeliveryMethod.ENCODE else SubtitleDeliveryMethod.EXTERNAL
                listOf("ass", "ssa").forEach { add(SubtitleProfile(it, styled)) }
                // Picture subtitles can be drawn from the original file, if not the server burns them in
                listOf("pgssub", "pgs").forEach { add(SubtitleProfile(it, SubtitleDeliveryMethod.EMBED)) }
                listOf("pgssub", "pgs", "dvdsub", "dvbsub", "vobsub").forEach {
                    add(SubtitleProfile(it, SubtitleDeliveryMethod.ENCODE))
                }
            },
        )
    }

    private fun videoProfile(codec: String, bitDepth: Int, ranges: List<String>) = CodecProfile(
        type = CodecType.VIDEO,
        codec = codec,
        applyConditions = emptyList(),
        conditions = listOf(
            ProfileCondition(
                ProfileConditionType.LESS_THAN_EQUAL,
                ProfileConditionValue.VIDEO_BIT_DEPTH,
                bitDepth.toString(),
                isRequired = false,
            ),
            ProfileCondition(
                ProfileConditionType.EQUALS_ANY,
                ProfileConditionValue.VIDEO_RANGE_TYPE,
                ranges.joinToString("|"),
                isRequired = false,
            ),
        ),
    )

    private val HDR_RANGES =
        listOf("SDR", "HDR10", "HDR10Plus", "HLG", "DOVIWithHDR10", "DOVIWithHDR10Plus", "DOVIWithHLG", "DOVIWithSDR")
}
