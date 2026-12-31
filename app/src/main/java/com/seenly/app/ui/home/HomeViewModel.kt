package com.seenly.app.ui.home

import androidx.compose.foundation.layout.size
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.HomeSectionKey
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.UpcomingEpisode
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.repository.WatchRepository
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the last tap on Home marked, so it can be taken back. */
data class HomeMark(
    val mediaId: Long,
    val title: String,
    val episodeId: Long?,
    val episodeNumber: Int?,
    /** For a film: the viewings it already had, which an undo must keep. */
    val earlierViewings: Set<Long> = emptySet(),
)

private const val PLANNED_SHOWN = 12

data class HomeUiState(
    val loading: Boolean = true,
    val sections: List<HomeSectionKey> = HomeSectionKey.entries.toList(),
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val upcoming: List<UpcomingEpisode> = emptyList(),
    /** Titles saved for later, newest first. */
    val planned: List<LibraryEntry> = emptyList(),
    val librarySize: Int = 0,
    val today: LocalDate = LocalDate.now(),
    val lastMark: HomeMark? = null,
    /** Videos tracking could not recognise by itself. */
    val questions: Int = 0,
    val error: AppError? = null,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state = _state.asStateFlow()

    init {
        val feeds = combine(
            container.statisticsRepository.observeContinueWatching(12),
            container.statisticsRepository.observeUpcomingEpisodes(days = 60, limit = 40),
        ) { continueWatching, upcoming -> continueWatching to upcoming }

        viewModelScope.launch {
            combine(
                feeds,
                container.libraryRepository.observeLibrary(),
                container.settingsRepository.settings,
            ) { feedData, library, settings ->
                HomeUiState(
                    loading = false,
                    sections = settings.homeSections,
                    continueWatching = feedData.first,
                    upcoming = feedData.second.take(12),
                    planned = library.filter { it.status == WatchStatus.PLAN_TO_WATCH }
                        .sortedByDescending { it.media.addedAt }.take(PLANNED_SHOWN),
                    librarySize = library.size,
                    today = container.clock.today(),
                )
            }.catch { failure ->
                _state.update {
                    it.copy(loading = false, error = AppError.Unknown(failure))
                }
            }.collect { newState ->
                _state.update { newState.copy(lastMark = it.lastMark, questions = it.questions, error = it.error) }
            }
        }
        viewModelScope.launch {
            container.trackingRepository.observeVideos()
                .map { videos -> videos.count { it.state == TrackedState.REVIEW } }
                .catch { emit(0) }
                .collect { count -> _state.update { it.copy(questions = count) } }
        }
    }

    /** Marks the next episode of a series, or the film itself. */
    fun markNext(item: ContinueWatchingItem) {
        val media = item.entry.media
        val episode = item.nextEpisode
        if (media.type.hasEpisodes && episode == null) return
        viewModelScope.launch {
            val watches = container.watchRepository
            val earlier = if (episode == null) watches.viewingIds(media.id) else emptySet()
            val result = if (episode != null) {
                watches.markEpisodeWatched(episode.id)
            } else {
                watches.markMovieWatched(media.id)
            }
            report(result) {
                it.copy(lastMark = HomeMark(media.id, media.title, episode?.id, episode?.number, earlier))
            }
        }
    }

    fun undo(mark: HomeMark) {
        markShown()
        viewModelScope.launch {
            val watches = container.watchRepository
            val result = if (mark.episodeId != null) {
                watches.markEpisodeUnwatched(mark.episodeId)
            } else {
                (watches.viewingIds(mark.mediaId) - mark.earlierViewings).forEach { watches.deleteEvent(it) }
                watches.setStatus(mark.mediaId, WatchStatus.WATCHING)
            }
            report(result)
        }
    }

    fun markShown() {
        _state.update { it.copy(lastMark = null) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }

    private suspend fun WatchRepository.viewingIds(mediaId: Long): Set<Long> =
        observeHistory(mediaId).first().map { it.id }.toSet()

    private fun report(result: Outcome<*>, onSuccess: (HomeUiState) -> HomeUiState = { it }) {
        when (result) {
            is Outcome.Failure -> _state.update { it.copy(error = result.error) }
            is Outcome.Success -> _state.update(onSuccess)
        }
    }
}
