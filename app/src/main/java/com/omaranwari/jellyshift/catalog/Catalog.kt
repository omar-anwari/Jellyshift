package com.omaranwari.jellyshift.catalog

import com.omaranwari.jellyshift.core.ticksToMs
import java.util.UUID

enum class ItemType { MOVIE, SERIES, SEASON, EPISODE }

/** A movie, series, season or episode. [positionTicks] and [played] are always the server's values */
data class MediaItem(
    val id: UUID,
    val type: ItemType,
    val title: String,
    val seriesTitle: String? = null,
    val seriesId: UUID? = null,
    val seasonId: UUID? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val year: Int? = null,
    val overview: String? = null,
    val runtimeMs: Long? = null,
    val positionTicks: Long = 0,
    /** Set when this device has a newer position that the server hasn't gotten yet */
    val localPositionMs: Long? = null,
    val played: Boolean = false,
    val unplayedCount: Int? = null,
    /** How many seasons a series has */
    val seasonCount: Int? = null,
    val genre: String? = null,
    /** The real height of the picture, only known once the full item is loaded */
    val videoHeight: Int? = null,
    val videoWidth: Int? = null,
    val posterUrl: String? = null,
    val landscapeUrl: String? = null,
    /** Big enough to fill the screen */
    val backdropUrl: String? = null,
    val audioStreams: List<StreamSummary> = emptyList(),
    val subtitleStreams: List<StreamSummary> = emptyList(),
    /** The version of the file the streams belong to, only known once the full item is loaded */
    val mediaSourceId: String? = null,
    /** What the server plays when nobody picks anything, it already follows the user's Jellyfin settings */
    val defaultAudio: Int? = null,
    val defaultSubtitle: Int? = null,
) {
    /** Where Resume should start */
    val resumeMs: Long get() = localPositionMs ?: positionTicks.ticksToMs()

    /** Like "1080p". Wide movies have black bars cut off, so the width counts too */
    val resolution: String?
        get() {
            val height = maxOf(videoHeight ?: return null, (videoWidth ?: 0) * 9 / 16)
            return listOf(2160 to "4K", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p")
                .firstOrNull { height >= it.first * 0.95 }?.second ?: "${videoHeight}p"
        }
    val isPlayable: Boolean get() = type == ItemType.MOVIE || type == ItemType.EPISODE

    /** Like "S2 E5" */
    val episodeLabel: String?
        get() = if (type != ItemType.EPISODE) {
            null
        } else {
            listOfNotNull(seasonNumber?.let { "S$it" }, episodeNumber?.let { "E$it" })
                .joinToString(" ").ifEmpty { null }
        }

    /** The show for an episode, or just the title */
    val heading: String get() = seriesTitle ?: title

    /** Like "S2 E5 · Pilot", null if the heading is already the title */
    val subheading: String?
        get() = seriesTitle?.let { listOfNotNull(episodeLabel, title).joinToString(" · ") }
}

data class StreamSummary(
    val index: Int,
    val language: String?,
    val isDefault: Boolean,
    val isForced: Boolean,
    val label: String = language ?: "Track $index",
)

data class HomeContent(
    val continueWatching: List<MediaItem>,
    val nextUp: List<MediaItem>,
    val recentMovies: List<MediaItem>,
    val recentShows: List<MediaItem>,
) {
    val isEmpty: Boolean
        get() = continueWatching.isEmpty() && nextUp.isEmpty() && recentMovies.isEmpty() && recentShows.isEmpty()
}

enum class LibrarySort(val label: String) {
    TITLE("Title A–Z"),
    ADDED("Recently added"),
    RELEASED("Newest first"),
}

data class CatalogPage(val items: List<MediaItem>, val total: Int)

/** Keeps SDK models out of the rest of the app, all calls throw [com.omaranwari.jellyshift.core.AppError] */
interface CatalogRepository {
    suspend fun home(): HomeContent
    suspend fun library(type: ItemType, sort: LibrarySort, startIndex: Int, limit: Int): CatalogPage
    suspend fun search(query: String): List<MediaItem>
    suspend fun item(id: UUID): MediaItem
    suspend fun seasons(seriesId: UUID): List<MediaItem>
    suspend fun episodes(seriesId: UUID, seasonId: UUID): List<MediaItem>

    /** The episode after [episode], works across seasons, null if it's the end of the series */
    suspend fun nextEpisode(episode: MediaItem): MediaItem?
}
