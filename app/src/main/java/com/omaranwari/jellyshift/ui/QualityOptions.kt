package com.omaranwari.jellyshift.ui

import java.util.Locale

object QualityOptions {
    /** Null means no limit, so the server and the connection decide */
    val all: List<Pair<Int?, String>> =
        listOf(null, 2_000_000, 4_000_000, 8_000_000, 12_000_000, 20_000_000).map { it to label(it) }

    /** Works for any bitrate, since older versions of the app had other options that might still be saved */
    fun label(bitrate: Int?): String = if (bitrate == null) {
        "Automatic"
    } else {
        String.format(Locale.ROOT, "%.1f", bitrate / 1_000_000.0).removeSuffix(".0") + " Mbps"
    }
}
