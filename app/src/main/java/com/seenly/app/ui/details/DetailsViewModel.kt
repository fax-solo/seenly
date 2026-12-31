package com.seenly.app.ui.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.domain.model.CompletionNotice
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaList
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProgressSummary
import com.seenly.app.domain.model.Season
import com.seenly.app.domain.model.WatchEvent
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.domain.providers.TitleExtras
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Episodes the last tap marked, and the status before it, so it can be taken back. */
data class EpisodesMark(val episodeIds: List<Long>, val previousStatus: WatchStatus)

data class DetailsUiState(
    val loading: Boolean = true,
    val media: Media? = null,
    val seasons: List<Season> = emptyList(),
    val episodes: List<Episode> = emptyList(),
    val summary: ProgressSummary? = null,
    val history: List<WatchEvent> = emptyList(),
    val lists: List<MediaList> = emptyList(),
    val memberships: Set<Long> = emptySet(),
    val favorite: Boolean = false,
    val busy: Boolean = false,
    val deleted: Boolean = false,
    val error: AppError? = null,
    /** Set when this title transitions into COMPLETED; shown once as a snackbar. */
    val completionNotice: CompletionNotice? = null,
    val lastMark: EpisodesMark? = null,
    val today: LocalDate = LocalDate.now(),
    val extras: TitleExtras = TitleExtras(),
    /** Episodes as numbered squares instead of a list. */
    val episodeSquares: Boolean = false,
    val related: RelatedPreview? = null,
)

/** A related title that was opened for a look. */
data class RelatedPreview(
    val item: ProviderMedia,
    val details: ProviderMediaDetails? = null,
    val loading: Boolean = true,
    val adding: Boolean = false,
    val error: AppError? = null,
    val libraryId: Long? = null,
)

private data class CoreData(
    val media: Media?,
    val seasons: List<Season>,
    val episodes: List<Episode>,
    val summary: ProgressSummary?,
)

private data class PersonalData(
    val history: List<WatchEvent>,
    val lists: List<MediaList>,
    val memberships: Set<Long>,
    val favorite: Boolean,
)

class DetailsViewModel(
    private val container: AppContainer,
    private val mediaId: Long,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailsUiState())
    val state = _state.asStateFlow()

    init {
        val core = combine(
            container.libraryRepository.observeMedia(mediaId),
            container.libraryRepository.observeSeasons(mediaId),
            container.libraryRepository.observeEpisodes(mediaId),
            container.watchRepository.observeProgressSummary(mediaId),
        ) { media, seasons, episodes, summary ->
            CoreData(media, seasons, episodes, summary)
        }

        val favorites = container.listsRepository.observeFavorites()
            .map { entries -> entries.any { it.media.id == mediaId } }

        val personal = combine(
            container.watchRepository.observeHistory(mediaId),
            container.listsRepository.observeLists(),
            container.listsRepository.observeMembership(mediaId),
            favorites,
        ) { history, lists, memberships, favorite ->
            PersonalData(history, lists, memberships, favorite)
        }

        viewModelScope.launch {
            combine(core, personal) { coreData, personalData ->
                DetailsUiState(
                    loading = false,
                    media = coreData.media,
                    seasons = coreData.seasons,
                    episodes = coreData.episodes,
                    summary = coreData.summary,
                    history = personalData.history,
                    lists = personalData.lists,
                    memberships = personalData.memberships,
                    favorite = personalData.favorite,
                    today = container.clock.today(),
                )
            }.catch { failure ->
                _state.update { it.copy(loading = false, error = AppError.Unknown(failure)) }
            }.collect { newState ->
                _state.update { current ->
                    newState.copy(
                        busy = current.busy,
                        deleted = current.deleted,
                        error = current.error,
                        completionNotice = current.completionNotice,
                        lastMark = current.lastMark,
                        extras = current.extras,
                        episodeSquares = current.episodeSquares,
                        related = current.related,
                    )
                }
            }
        }

        viewModelScope.launch {
            container.watchRepository.completions.collect { notice ->
                if (notice.mediaId == mediaId) {
                    _state.update { it.copy(completionNotice = notice) }
                }
            }
        }

        viewModelScope.launch {
            container.settingsRepository.settings.collect { settings ->
                _state.update { it.copy(episodeSquares = settings.episodeSquares) }
            }
        }

        viewModelScope.launch {
            // Extra information only; without a connection the page is simply shorter.
            val extras = container.catalogRepository.extras(mediaId).getOrNull() ?: return@launch
            _state.update { it.copy(extras = extras) }
        }

        viewModelScope.launch { container.catalogRepository.findTomatoes(mediaId) }

        // Older imports were created before franchise traversal understood OVA
        // bridges, so they can be missing later seasons. Refresh stale anime
        // metadata quietly in the background; the season selector updates when
        // the new rows arrive.
        viewModelScope.launch {
            val media = container.libraryRepository.getMedia(mediaId) ?: return@launch
            if (media.type.category != MediaCategory.ANIME) return@launch
            val lastUpdated = media.metadataUpdatedAt ?: 0L
            val stale = container.clock.nowMillis() - lastUpdated >= AUTO_REFRESH_AGE_MS
            if (stale) {
                container.catalogRepository.refresh(mediaId)
            }
        }
    }

    fun showEpisodeSquares(squares: Boolean) {
        viewModelScope.launch { container.settingsRepository.setEpisodeSquares(squares) }
    }

    fun openRelated(item: ProviderMedia) {
        _state.update { it.copy(related = RelatedPreview(item)) }
        viewModelScope.launch {
            val links = container.catalogRepository.observeLibraryLinks().first()
            val result = container.catalogRepository.details(item.provider, item.externalId)
            updateRelated(item) { preview ->
                when (result) {
                    is Outcome.Success -> preview.copy(
                        details = result.value,
                        loading = false,
                        // The details also know the title's names in other catalogues.
                        libraryId = (listOf(item.link) + result.value.additionalLinks).firstNotNullOfOrNull(links::get),
                    )
                    is Outcome.Failure -> preview.copy(loading = false, error = result.error, libraryId = links[item.link])
                }
            }
        }
    }

    fun addRelated() {
        val item = _state.value.related?.takeIf { !it.adding }?.item ?: return
        updateRelated(item) { it.copy(adding = true, error = null) }
        viewModelScope.launch {
            // Added by hand before: open that one instead of adding a second.
            val known = container.catalogRepository.findPotentialLocalMatch(item)
            val result = known?.let { Outcome.Success(it) }
                ?: container.catalogRepository.importTitle(item.provider, item.externalId)
            updateRelated(item) { preview ->
                when (result) {
                    is Outcome.Success -> preview.copy(adding = false, libraryId = result.value)
                    is Outcome.Failure -> preview.copy(adding = false, error = result.error)
                }
            }
        }
    }

    fun closeRelated() = _state.update { it.copy(related = null) }

    fun dismissRelatedError() = _state.update { it.copy(related = it.related?.copy(error = null)) }

    /** Unless it was closed or another one was opened meanwhile. */
    private fun updateRelated(item: ProviderMedia, change: (RelatedPreview) -> RelatedPreview) =
        _state.update { if (it.related?.item == item) it.copy(related = change(it.related)) else it }

    fun setStatus(status: WatchStatus) = act { container.watchRepository.setStatus(mediaId, status) }

    fun markMovieWatched() = act { container.watchRepository.markMovieWatched(mediaId) }

    fun markEpisode(episode: Episode) = mark(listOf(episode.id))

    fun unmarkEpisode(episode: Episode) =
        act { container.watchRepository.markEpisodesUnwatched(mediaId, listOf(episode.id)) }

    /** Marks [episode] and every earlier one of its season. Other seasons are left alone. */
    fun markUpTo(episode: Episode) {
        val season = _state.value.episodes.filter { it.seasonId == episode.seasonId }
        mark(season.take(season.indexOfFirst { it.id == episode.id } + 1).map { it.id })
    }

    fun markSeasonWatched(seasonId: Long) =
        mark(_state.value.episodes.filter { it.seasonId == seasonId && it.hasAired(_state.value.today) }.map { it.id })

    private fun mark(episodeIds: List<Long>) {
        val before = _state.value.summary?.status ?: WatchStatus.PLAN_TO_WATCH
        act {
            container.watchRepository.markEpisodesWatched(mediaId, episodeIds).also { result ->
                if (result is Outcome.Success && result.value.isNotEmpty()) {
                    _state.update { it.copy(lastMark = EpisodesMark(result.value, before)) }
                }
            }
        }
    }

    fun undo(mark: EpisodesMark) {
        markShown()
        act {
            val result = container.watchRepository.markEpisodesUnwatched(mediaId, mark.episodeIds)
            // Not for Completed: setting that again would mark every episode.
            val restore = mark.previousStatus != WatchStatus.WATCHING && mark.previousStatus != WatchStatus.COMPLETED
            if (result is Outcome.Success && restore) {
                container.watchRepository.setStatus(mediaId, mark.previousStatus)
            } else {
                result
            }
        }
    }

    fun markShown() {
        _state.update { it.copy(lastMark = null) }
    }

    fun setCurrentEpisode(episodeId: Long) =
        act { container.watchRepository.setCurrentEpisode(mediaId, episodeId) }

    fun recordRewatch(episodeId: Long?) =
        act { container.watchRepository.recordRewatch(mediaId, episodeId) }

    fun setRewatchCount(count: Int) =
        act { container.watchRepository.setRewatchCount(mediaId, count) }

    fun resetProgress() = act { container.watchRepository.resetProgress(mediaId) }

    fun updateEventDate(eventId: Long, date: LocalDate) =
        act { container.watchRepository.updateEventDate(eventId, date) }

    fun deleteEvent(eventId: Long) =
        act { container.watchRepository.deleteEvent(eventId) }

    fun savePersonalInfo(
        rating: Double?,
        review: String?,
        isSpoiler: Boolean,
        notes: String?,
    ) = act {
        container.libraryRepository.updatePersonalInfo(
            mediaId = mediaId,
            rating = rating,
            review = review,
            isSpoiler = isSpoiler,
            notes = notes,
        )
    }

    fun updateLocalInfo(
        title: String,
        type: MediaType,
        totalSeasons: Int?,
        totalEpisodes: Int?,
        runtimeMinutes: Int?,
    ) = act {
        container.libraryRepository.updateLocalInfo(
            mediaId = mediaId,
            title = title,
            type = type,
            totalSeasons = totalSeasons,
            totalEpisodes = totalEpisodes,
            runtimeMinutes = runtimeMinutes,
        )
    }

    fun refreshMetadata() = act { container.catalogRepository.refresh(mediaId) }

    fun toggleFavorite() = act { container.listsRepository.toggleFavorite(mediaId) }

    fun toggleListMembership(listId: Long, isMember: Boolean) = act {
        if (isMember) {
            container.listsRepository.removeFromList(listId, mediaId)
            Outcome.Success(Unit)
        } else {
            container.listsRepository.addToList(listId, mediaId)
        }
    }

    fun deleteTitle() {
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                container.libraryRepository.deleteMedia(mediaId)
                _state.update { it.copy(busy = false, deleted = true) }
            } catch (failure: Exception) {
                _state.update { it.copy(busy = false, error = AppError.Unknown(failure)) }
            }
        }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    fun dismissCompletion() {
        _state.update { it.copy(completionNotice = null) }
    }

    private fun act(block: suspend () -> Outcome<*>) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            when (val result = block()) {
                is Outcome.Success -> _state.update { it.copy(busy = false) }
                is Outcome.Failure -> _state.update {
                    it.copy(busy = false, error = result.error)
                }
            }
        }
    }

    private companion object {
        const val AUTO_REFRESH_AGE_MS = 12L * 60 * 60 * 1000
    }
}
