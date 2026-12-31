package com.seenly.app.ui.now

import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.WatchStatus
import kotlinx.coroutines.flow.first

/** What the last tap marked, so it can be taken back. */
data class NowMark(
    val mediaId: Long,
    val title: String,
    val episodeId: Long?,
    val episodeNumber: Int?,
    /** For a film: the viewings it already had, which an undo must keep. */
    val earlierViewings: Set<Long> = emptySet(),
)

/** Marks what comes next in one tap, and takes it back. Used by Now and by the search. */
class NextMarks(container: AppContainer) {
    private val watches = container.watchRepository

    /** The next episode of a series, or the film itself. Null when there is nothing to mark. */
    suspend fun mark(item: ContinueWatchingItem): Outcome<NowMark>? {
        val media = item.entry.media
        val episode = item.nextEpisode
        if (media.type.hasEpisodes && episode == null) return null
        val earlier = if (episode == null) viewings(media.id) else emptySet()
        val result = if (episode != null) watches.markEpisodeWatched(episode.id) else watches.markMovieWatched(media.id)
        return when (result) {
            is Outcome.Failure -> result
            is Outcome.Success -> Outcome.Success(NowMark(media.id, media.title, episode?.id, episode?.number, earlier))
        }
    }

    suspend fun undo(mark: NowMark): AppError? {
        val result = if (mark.episodeId != null) {
            watches.markEpisodeUnwatched(mark.episodeId)
        } else {
            (viewings(mark.mediaId) - mark.earlierViewings).forEach { watches.deleteEvent(it) }
            watches.setStatus(mark.mediaId, WatchStatus.WATCHING)
        }
        return (result as? Outcome.Failure)?.error
    }

    private suspend fun viewings(mediaId: Long): Set<Long> = watches.observeHistory(mediaId).first().map { it.id }.toSet()
}
