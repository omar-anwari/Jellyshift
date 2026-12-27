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
    val posterUrl: String? = null,
    val landscapeUrl: String? = null,
    val audioStreams: List<StreamSummary> = emptyList(),
    val subtitleStreams: List<StreamSummary> = emptyList(),
) {
    /** Where Resume should start */
    val resumeMs: Long get() = localPositionMs ?: positionTicks.ticksToMs()
    val isPlayable: Boolean get() = type == ItemType.MOVIE || type == ItemType.EPISODE

    /** Like "S2 E5" */
    val episodeLabel: String?
        get() = if (type != ItemType.EPISODE) {
            null
        } else {
            listOfNotNull(seasonNumber?.let { "S$it" }, episodeNumber?.let { "E$it" })
                .joinToString(" ").ifEmpty { null }
        }
}

data class StreamSummary(
    val index: Int,
    val language: String?,
    val isDefault: Boolean,
    val isForced: Boolean,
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

data class CatalogPage(val items: List<MediaItem>, val total: Int)

/** Keeps SDK models out of the rest of the app, all calls throw [com.omaranwari.jellyshift.core.AppError] */
interface CatalogRepository {
    suspend fun home(): HomeContent
    suspend fun library(type: ItemType, startIndex: Int, limit: Int): CatalogPage
    suspend fun search(query: String): List<MediaItem>
    suspend fun item(id: UUID): MediaItem
    suspend fun seasons(seriesId: UUID): List<MediaItem>
    suspend fun episodes(seriesId: UUID, seasonId: UUID): List<MediaItem>

    /** The episode after [episode], works across seasons, null if it's the end of the series */
    suspend fun nextEpisode(episode: MediaItem): MediaItem?
}
