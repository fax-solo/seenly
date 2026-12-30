package com.seenly.app.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PcSyncUiState(
    val working: Boolean = false,
    /** Viewings added by the last sync from this screen. */
    val added: Int? = null,
    val error: AppError? = null,
)

class PcSyncViewModel(container: AppContainer) : ViewModel() {

    private val repository = container.pcSyncRepository
    val pairing = repository.state

    private val _state = MutableStateFlow(PcSyncUiState())
    val state = _state.asStateFlow()

    fun pair(code: String, address: String) = run { repository.pair(code, address) }

    fun sync() = run { repository.sync() }

    fun unpair() {
        viewModelScope.launch {
            repository.unpair()
            _state.value = PcSyncUiState()
        }
    }

    fun dismissError() {
        _state.value = PcSyncUiState()
    }

    private fun run(block: suspend () -> Outcome<Int>) {
        if (_state.value.working) return
        _state.value = PcSyncUiState(working = true)
        viewModelScope.launch {
            _state.value = when (val result = block()) {
                is Outcome.Success -> PcSyncUiState(added = result.value)
                is Outcome.Failure -> PcSyncUiState(error = result.error)
            }
        }
    }
}
