package com.omaranwari.jellyshift.catalog

import com.omaranwari.jellyshift.playback.Checkpoint
import com.omaranwari.jellyshift.playback.ResumeReconciler
import java.util.UUID

/** Adds this device's unsynced positions to whatever [delegate] returns */
class ReconcilingCatalogRepository(
    private val delegate: CatalogRepository,
    private val checkpoints: suspend () -> Map<UUID, Checkpoint>,
) : CatalogRepository {
    override suspend fun home() = reconciling { home() } then { home, fix ->
        HomeContent(
            home.continueWatching.map(fix), home.nextUp.map(fix), home.recentMovies.map(fix), home.recentShows.map(fix),
        )
    }

    override suspend fun library(type: ItemType, sort: LibrarySort, startIndex: Int, limit: Int) =
        reconciling { library(type, sort, startIndex, limit) } then { page, fix -> page.copy(items = page.items.map(fix)) }

    override suspend fun search(query: String) = reconciling { search(query) } then { items, fix -> items.map(fix) }

    override suspend fun item(id: UUID) = reconciling { item(id) } then { item, fix -> fix(item) }

    override suspend fun seasons(seriesId: UUID) = delegate.seasons(seriesId)

    override suspend fun episodes(seriesId: UUID, seasonId: UUID) =
        reconciling { episodes(seriesId, seasonId) } then { items, fix -> items.map(fix) }

    override suspend fun nextEpisode(episode: MediaItem) =
        reconciling { nextEpisode(episode) } then { item, fix -> item?.let(fix) }

    private class Fetched<T>(val value: T, val fix: (MediaItem) -> MediaItem)

    /** Read the checkpoints first, one that gets synced and removed during the fetch still has to count */
    private suspend fun <T> reconciling(fetch: suspend CatalogRepository.() -> T): Fetched<T> {
        val local = checkpoints()
        return Fetched(delegate.fetch()) { ResumeReconciler.reconcile(it, local[it.id]) }
    }

    private infix fun <T, R> Fetched<T>.then(apply: (T, (MediaItem) -> MediaItem) -> R): R = apply(value, fix)
}
