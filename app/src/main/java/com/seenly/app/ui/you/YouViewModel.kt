package com.seenly.app.ui.you

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.domain.model.ActivityItem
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
    val recent: List<ActivityItem> = emptyList(),
    val today: LocalDate = LocalDate.now(),
    val error: AppError? = null,
)

class YouViewModel(container: AppContainer) : ViewModel() {

    val state = combine(
        container.statisticsRepository.observeStatistics(),
        container.statisticsRepository.observeGoalProgress(),
        container.statisticsRepository.observeRecentActivity(15),
    ) { snapshot, goals, recent ->
        YouUiState(loading = false, snapshot = snapshot, goals = goals, recent = recent, today = container.clock.today())
    }.catch { failure ->
        emit(YouUiState(loading = false, error = AppError.Unknown(failure)))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = YouUiState(),
    )
}
