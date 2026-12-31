package com.seenly.app.ui.now

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.ActivityItem
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.HomeSectionKey
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.UpcomingEpisode
import com.seenly.app.domain.model.WatchStatus
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val PLANNED_SHOWN = 3

/** Far enough for a season that was only just announced. */
private const val DAYS_AHEAD = 400

data class NowUiState(
    val loading: Boolean = true,
    val sections: List<HomeSectionKey> = HomeSectionKey.entries.toList(),
    /** Every series and film being watched, the last one watched first. */
    val watching: List<ContinueWatchingItem> = emptyList(),
    val upcoming: List<UpcomingEpisode> = emptyList(),
    /** What was marked lately, newest first. */
    val recent: List<ActivityItem> = emptyList(),
    /** Titles saved for later, newest first. */
    val planned: List<LibraryEntry> = emptyList(),
    val librarySize: Int = 0,
    val today: LocalDate = LocalDate.now(),
    val lastMark: NowMark? = null,
    /** Videos tracking could not recognise by itself. */
    val questions: Int = 0,
    val error: AppError? = null,
)

/** Everything Now can show, with its picture, so each gets a colour of its own. */
private fun NowUiState.titles(): List<Pair<String, String?>> = (
    watching.map { it.entry.media.title to (it.entry.media.posterUrl ?: it.entry.media.backdropUrl) } +
        upcoming.map { it.mediaTitle to it.posterUrl } +
        planned.map { it.media.title to it.media.posterUrl } +
        recent.map { it.mediaTitle to it.posterUrl }
    ).distinctBy { it.first }

class NowViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(NowUiState())
    val state = _state.asStateFlow()
    private val marks = NextMarks(container)

    init {
        val feeds = combine(
            container.statisticsRepository.observeContinueWatching(limit = 200),
            container.statisticsRepository.observeUpcomingEpisodes(days = DAYS_AHEAD, limit = 1000),
            container.statisticsRepository.observeRecentActivity(limit = 100),
        ) { watching, upcoming, recent -> NowUiState(watching = watching, upcoming = upcoming, recent = recent) }

        viewModelScope.launch {
            combine(
                feeds,
                container.libraryRepository.observeLibrary(),
                container.settingsRepository.settings,
            ) { feedData, library, settings ->
                feedData.copy(
                    loading = false,
                    sections = settings.homeSections,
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
                container.tapes.learn(newState.titles())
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
        viewModelScope.launch {
            when (val result = marks.mark(item) ?: return@launch) {
                is Outcome.Success -> _state.update { it.copy(lastMark = result.value) }
                is Outcome.Failure -> _state.update { it.copy(error = result.error) }
            }
        }
    }

    fun undo(mark: NowMark) {
        markShown()
        viewModelScope.launch { marks.undo(mark)?.let { error -> _state.update { it.copy(error = error) } } }
    }

    fun markShown() {
        _state.update { it.copy(lastMark = null) }
    }

    fun dismissError() {
        _state.update { it.copy(error = null) }
    }
}
