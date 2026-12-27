package com.omaranwari.jellyshift.ui

import com.omaranwari.jellyshift.core.Settings
import java.util.Locale

object Languages {
    private val common = listOf(
        "eng" to "English", "jpn" to "Japanese", "ara" to "Arabic", "zho" to "Chinese", "fre" to "French",
        "ger" to "German", "hin" to "Hindi", "ita" to "Italian", "kor" to "Korean", "por" to "Portuguese",
        "spa" to "Spanish",
    )
    val audio: List<Pair<String?, String>> = listOf(null to "Jellyfin default") + common
    val subtitles: List<Pair<String?, String>> =
        listOf(null to "Jellyfin default", Settings.SUBTITLES_OFF to "Off") + common

    /** The English name for a track's language code, null if nobody knows it */
    fun name(code: String?): String? {
        if (code.isNullOrBlank() || code == "und") return null
        common.firstOrNull { it.first == code }?.let { return it.second }
        return Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
            .takeIf { it.isNotEmpty() && !it.equals(code, ignoreCase = true) }
    }
}
