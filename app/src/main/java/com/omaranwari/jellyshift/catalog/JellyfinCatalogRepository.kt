package com.omaranwari.jellyshift.catalog

import com.omaranwari.jellyshift.auth.Session
import com.omaranwari.jellyshift.auth.SessionManager
import com.omaranwari.jellyshift.core.JellyfinClients
import com.omaranwari.jellyshift.core.mappingErrors
import com.omaranwari.jellyshift.core.ticksToMs
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import java.util.UUID

class JellyfinCatalogRepository(
    private val clients: JellyfinClients,
    private val sessions: SessionManager,
) : CatalogRepository {

    override suspend fun home(): HomeContent = request { api, session ->
        coroutineScope {
            val resume = async {
                api.libraryApi.getResumeItems(
                    userId = session.userId,
                    limit = ROW_LIMIT,
                    mediaTypes = listOf(MediaType.VIDEO),
                    includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE),
                    fields = FIELDS,
                    enableUserData = true,
                ).content.items
            }
            val nextUp = async {
                api.showApi.getNextUp(
                    userId = session.userId,
                    limit = ROW_LIMIT,
                    fields = FIELDS,
                    enableUserData = true,
                    enableResumable = false,
                ).content.items
            }
            val movies = async { latest(api, session, BaseItemKind.MOVIE) }
            val shows = async { latest(api, session, BaseItemKind.SERIES) }
            HomeContent(
                continueWatching = resume.await().toModels(session),
                nextUp = nextUp.await().toModels(session),
                recentMovies = movies.await().toModels(session),
                recentShows = shows.await().toModels(session),
            )
        }
    }

    private suspend fun latest(api: ApiClient, session: Session, kind: BaseItemKind): List<BaseItemDto> =
        api.libraryApi.getItems(
            userId = session.userId,
            includeItemTypes = listOf(kind),
            recursive = true,
            sortBy = listOf(added(kind == BaseItemKind.SERIES)),
            sortOrder = listOf(SortOrder.DESCENDING),
            limit = ROW_LIMIT,
            fields = FIELDS,
            enableUserData = true,
        ).content.items

    /** A show counts as new when it gets a new episode */
    private fun added(series: Boolean) = if (series) ItemSortBy.DATE_LAST_CONTENT_ADDED else ItemSortBy.DATE_CREATED

    override suspend fun library(type: ItemType, sort: LibrarySort, startIndex: Int, limit: Int): CatalogPage =
        request { api, session ->
            val result = api.libraryApi.getItems(
                userId = session.userId,
                includeItemTypes = listOf(if (type == ItemType.SERIES) BaseItemKind.SERIES else BaseItemKind.MOVIE),
                recursive = true,
                sortBy = when (sort) {
                    LibrarySort.TITLE -> listOf(ItemSortBy.SORT_NAME)
                    LibrarySort.ADDED -> listOf(added(type == ItemType.SERIES), ItemSortBy.SORT_NAME)
                    LibrarySort.RELEASED -> listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME)
                },
                sortOrder = listOf(if (sort == LibrarySort.TITLE) SortOrder.ASCENDING else SortOrder.DESCENDING),
                startIndex = startIndex,
                limit = limit,
                fields = FIELDS,
                enableUserData = true,
            ).content
            CatalogPage(result.items.toModels(session), result.totalRecordCount)
        }

    override suspend fun search(query: String): List<MediaItem> = request { api, session ->
        api.libraryApi.getItems(
            userId = session.userId,
            searchTerm = query,
            includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE),
            recursive = true,
            limit = SEARCH_LIMIT,
            fields = FIELDS,
            enableUserData = true,
        ).content.items.toModels(session)
    }

    override suspend fun item(id: UUID): MediaItem = request { api, session ->
        api.libraryApi.getItem(itemId = id, userId = session.userId).content.toModel(session)
            ?: throw com.omaranwari.jellyshift.core.AppError.NoCompatibleStream()
    }

    override suspend fun seasons(seriesId: UUID): List<MediaItem> = request { api, session ->
        api.showApi.getSeasons(seriesId = seriesId, userId = session.userId, enableUserData = true)
            .content.items.toModels(session)
    }

    override suspend fun episodes(seriesId: UUID, seasonId: UUID): List<MediaItem> = request { api, session ->
        api.showApi.getEpisodes(
            seriesId = seriesId,
            userId = session.userId,
            seasonId = seasonId,
            isMissing = false,
            fields = FIELDS,
            enableUserData = true,
        ).content.items.toModels(session)
    }

    override suspend fun nextEpisode(episode: MediaItem): MediaItem? {
        val seriesId = episode.seriesId ?: return null
        return request { api, session ->
            api.showApi.getEpisodes(
                seriesId = seriesId,
                userId = session.userId,
                startItemId = episode.id,
                isMissing = false,
                limit = 2,
                // This one gets played right away, and the language settings can't pick a track without these
                fields = FIELDS + ItemFields.MEDIA_STREAMS + ItemFields.MEDIA_SOURCES,
                enableUserData = true,
            ).content.items.toModels(session).firstOrNull { it.id != episode.id }
        }
    }

    private suspend fun <T> request(block: suspend (ApiClient, Session) -> T): T =
        sessions.withSession { session -> mappingErrors { block(clients.forSession(session), session) } }

    private fun List<BaseItemDto>.toModels(session: Session) = mapNotNull { it.toModel(session) }

    private companion object {
        const val ROW_LIMIT = 20
        const val SEARCH_LIMIT = 40
        val FIELDS = listOf(ItemFields.OVERVIEW, ItemFields.GENRES, ItemFields.CHILD_COUNT)
    }
}

internal fun BaseItemDto.toModel(session: Session): MediaItem? {
    val itemType = when (type) {
        BaseItemKind.MOVIE -> ItemType.MOVIE
        BaseItemKind.SERIES -> ItemType.SERIES
        BaseItemKind.SEASON -> ItemType.SEASON
        BaseItemKind.EPISODE -> ItemType.EPISODE
        else -> return null
    }
    fun image(itemId: UUID?, type: String, tag: String?, width: Int): String? {
        if (itemId == null || tag == null) return null
        return session.serverUrl.url.newBuilder()
            .addPathSegments("Items/$itemId/Images/$type")
            .addQueryParameter("tag", tag)
            .addQueryParameter("fillWidth", width.toString())
            .addQueryParameter("quality", "85")
            .build().toString()
    }
    val primary = imageTags?.get(ImageType.PRIMARY)
    val seriesPoster = image(seriesId, "Primary", seriesPrimaryImageTag, POSTER_WIDTH)
    val ownPrimary = image(id, "Primary", primary, if (itemType == ItemType.EPISODE) LANDSCAPE_WIDTH else POSTER_WIDTH)
    val ownBackdrop = backdropImageTags?.firstOrNull()
    val parentBackdrop = parentBackdropImageTags?.firstOrNull()
    val source = mediaSources?.firstOrNull()
    val streams = source?.mediaStreams ?: mediaStreams.orEmpty()
    val video = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
    return MediaItem(
        id = id,
        type = itemType,
        title = name.orEmpty(),
        seriesTitle = seriesName,
        seriesId = seriesId,
        seasonId = seasonId.takeIf { itemType == ItemType.EPISODE },
        seasonNumber = parentIndexNumber ?: indexNumber.takeIf { itemType == ItemType.SEASON },
        episodeNumber = indexNumber.takeIf { itemType == ItemType.EPISODE },
        year = productionYear,
        overview = overview,
        runtimeMs = runTimeTicks?.ticksToMs(),
        positionTicks = userData?.playbackPositionTicks ?: 0,
        played = userData?.played ?: false,
        unplayedCount = userData?.unplayedItemCount,
        seasonCount = childCount.takeIf { itemType == ItemType.SERIES },
        genre = genres?.firstOrNull(),
        videoHeight = video?.height,
        videoWidth = video?.width,
        posterUrl = if (itemType == ItemType.EPISODE) seriesPoster else ownPrimary ?: seriesPoster,
        landscapeUrl = if (itemType == ItemType.EPISODE && ownPrimary != null) {
            ownPrimary
        } else {
            image(id, "Backdrop", ownBackdrop, LANDSCAPE_WIDTH)
                ?: image(id, "Thumb", imageTags?.get(ImageType.THUMB), LANDSCAPE_WIDTH)
                ?: image(parentBackdropItemId, "Backdrop", parentBackdrop, LANDSCAPE_WIDTH)
        },
        backdropUrl = image(id, "Backdrop", ownBackdrop, BACKDROP_WIDTH)
            ?: image(parentBackdropItemId, "Backdrop", parentBackdrop, BACKDROP_WIDTH)
            ?: image(id, "Primary", primary, BACKDROP_WIDTH).takeIf { itemType == ItemType.EPISODE },
        audioStreams = streams.filter { it.type == MediaStreamType.AUDIO }.map { it.toSummary() },
        subtitleStreams = streams.filter { it.type == MediaStreamType.SUBTITLE }.map { it.toSummary() },
        mediaSourceId = source?.id,
        defaultAudio = source?.defaultAudioStreamIndex,
        defaultSubtitle = source?.defaultSubtitleStreamIndex,
    )
}

private fun MediaStream.toSummary() = StreamSummary(index, language, isDefault, isForced, label)

internal val MediaStream.label: String
    get() = displayTitle?.takeIf { it.isNotBlank() } ?: title ?: language ?: "Track $index"

private const val POSTER_WIDTH = 360
private const val LANDSCAPE_WIDTH = 640
private const val BACKDROP_WIDTH = 1280
