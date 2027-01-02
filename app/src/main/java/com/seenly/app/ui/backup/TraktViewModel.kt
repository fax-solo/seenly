package com.seenly.app.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktNotFound
import com.seenly.app.domain.providers.ProviderMedia
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TraktPickUi(
    val target: TraktNotFound,
    val query: String,
    val searching: Boolean = false,
    val saving: Boolean = false,
    val results: List<ProviderMedia> = emptyList(),
    val error: AppError? = null,
)

data class TraktScreenUi(
    val error: AppError? = null,
    val pick: TraktPickUi? = null,
)

class TraktViewModel(container: AppContainer) : ViewModel() {

    private val trakt = container.traktImportRepository
    private val catalog = container.catalogRepository

    val importState = trakt.state

    private val _ui = MutableStateFlow(TraktScreenUi())
    val ui = _ui.asStateFlow()

    private var searchJob: Job? = null

    fun open(uri: Uri) {
        _ui.update { it.copy(error = null) }
        viewModelScope.launch {
            val result = trakt.open(uri)
            if (result is Outcome.Failure) {
                _ui.update { it.copy(error = result.error) }
            }
        }
    }

    fun start(choice: TraktChoice) {
        _ui.update { it.copy(error = null) }
        viewModelScope.launch { trakt.start(choice) }
    }

    fun stop() {
        viewModelScope.launch { trakt.stop() }
    }

    fun lookAgain() {
        _ui.update { it.copy(error = null) }
        viewModelScope.launch { trakt.lookAgain() }
    }

    fun undo() {
        _ui.update { it.copy(error = null) }
        viewModelScope.launch { trakt.undo() }
    }

    fun dismissError() {
        _ui.update { it.copy(error = null) }
    }

    fun openPick(item: TraktNotFound) {
        _ui.update { it.copy(pick = TraktPickUi(target = item, query = item.title)) }
        runSearch(item.title, item.series)
    }

    fun closePick() {
        searchJob?.cancel()
        _ui.update { it.copy(pick = null) }
    }

    fun setPickQuery(query: String) {
        val target = _ui.value.pick?.target ?: return
        _ui.update { it.copy(pick = it.pick?.copy(query = query, error = null)) }
        runSearch(query, target.series, debounce = true)
    }

    fun choosePick(item: ProviderMedia) {
        val pick = _ui.value.pick ?: return
        if (pick.saving) return
        _ui.update { it.copy(pick = pick.copy(saving = true, error = null)) }
        viewModelScope.launch {
            when (val res = trakt.pick(pick.target.key, item.provider, item.externalId)) {
                is Outcome.Success -> _ui.update { it.copy(pick = null) }
                is Outcome.Failure -> _ui.update { it.copy(pick = it.pick?.copy(saving = false, error = res.error)) }
            }
        }
    }

    private fun runSearch(query: String, series: Boolean, debounce: Boolean = false) {
        searchJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) {
            _ui.update { it.copy(pick = it.pick?.copy(searching = false, results = emptyList())) }
            return
        }
        searchJob = viewModelScope.launch {
            if (debounce) delay(300)
            _ui.update { it.copy(pick = it.pick?.copy(searching = true, error = null)) }
            val type = if (series) MediaType.TV_SERIES else MediaType.MOVIE
            val cinemeta = catalog.search(clean, ProviderId.CINEMETA, type)
            val anilist = catalog.search(clean, ProviderId.ANILIST, null)
            val items = (cinemeta.getOrNull()?.items.orEmpty() + anilist.getOrNull()?.items.orEmpty())
                .filter { it.type.isSeries == series }
                .distinctBy { it.provider to it.externalId }
            val error = if (items.isEmpty()) {
                (cinemeta as? Outcome.Failure)?.error ?: (anilist as? Outcome.Failure)?.error
            } else {
                null
            }
            _ui.update {
                it.copy(pick = it.pick?.copy(searching = false, results = items, error = error))
            }
        }
    }
}
