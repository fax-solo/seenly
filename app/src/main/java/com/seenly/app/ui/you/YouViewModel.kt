package com.seenly.app.ui.you

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.domain.model.GoalProgress
import com.seenly.app.domain.statistics.StatisticsSnapshot
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class YouUiState(
    val loading: Boolean = true,
    val snapshot: StatisticsSnapshot = StatisticsSnapshot(),
    val goals: List<GoalProgress> = emptyList(),
    /** Episodes that come out in the next seven days. */
    val coming: Int = 0,
    val lists: Int = 0,
    val reviews: Int = 0,
    val today: LocalDate = LocalDate.now(),
    val error: AppError? = null,
)

class YouViewModel(container: AppContainer) : ViewModel() {

    val state = combine(
        container.statisticsRepository.observeStatistics(),
        container.statisticsRepository.observeGoalProgress(),
        container.statisticsRepository.observeUpcomingEpisodes(days = 7),
        container.listsRepository.observeLists(),
        container.libraryRepository.observeLibrary(),
    ) { snapshot, goals, coming, lists, library ->
        container.tapes.learn(library.map { it.media.title to (it.media.posterUrl ?: it.media.backdropUrl) })
        YouUiState(
            loading = false,
            snapshot = snapshot,
            goals = goals,
            coming = coming.size,
            lists = lists.size,
            reviews = library.count { !it.media.review.isNullOrBlank() },
            today = container.clock.today(),
        )
    }.catch { failure ->
        emit(YouUiState(loading = false, error = AppError.Unknown(failure)))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = YouUiState(),
    )
}
