package com.seenly.app.ui.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.IgnoredTitle
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.TitleChoice
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.tracking.SharedPage
import com.seenly.app.domain.tracking.TitleParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChoiceRow(
    val choice: TitleChoice,
    val title: String,
    val type: MediaType,
    val year: Int?,
    val posterUrl: String?,
)

/** The question "What was this?" about one video, or about a [page] that was shared. */
data class Question(
    val video: TrackedVideo? = null,
    val page: SharedPage? = null,
    val query: String,
    val season: String,
    val episode: String,
    val rows: List<ChoiceRow> = emptyList(),
    val searching: Boolean = true,
    val saving: Boolean = false,
    val error: AppError? = null,
)

class TrackingViewModel(container: AppContainer) : ViewModel() {

    private val tracking = container.trackingRepository
    private val library = container.libraryRepository
    private val catalog = container.catalogRepository
    private val monitor = container.playbackMonitor

    val status = monitor.status
    val videos = tracking.observeVideos().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val ignored = tracking.observeIgnored()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<IgnoredTitle>())

    private val _question = MutableStateFlow<Question?>(null)
    val question = _question.asStateFlow()
    private var search: Job? = null

    fun refreshAccess() = monitor.refreshAccess()
    fun setOn(on: Boolean) = monitor.setPaused(!on)
    fun ignoreApp(app: String) = monitor.setIgnored(app, true)
    fun noticeApp(app: String) = monitor.setIgnored(app, false)

    fun noticeTitle(name: String) {
        viewModelScope.launch { tracking.stopIgnoring(name) }
    }

    fun ask(video: TrackedVideo) {
        _question.value = Question(
            video = video,
            query = video.detectedTitle,
            season = (video.season ?: video.detectedSeason)?.toString().orEmpty(),
            episode = (video.episode ?: video.detectedEpisode)?.toString().orEmpty(),
        )
        lookUp(wait = false)
    }

    /** A page shared from a browser: it was watched there, so choosing a title marks it as seen. */
    fun ask(page: SharedPage) {
        _question.value = Question(
            page = page,
            query = page.title,
            season = page.season?.toString().orEmpty(),
            episode = page.episode?.toString().orEmpty(),
        )
        lookUp(wait = false)
    }

    fun setQuery(text: String) {
        _question.update { it?.copy(query = text.take(100)) }
        lookUp(wait = true)
    }

    fun setSeason(text: String) = _question.update { it?.copy(season = text.filter(Char::isDigit).take(2), error = null) }
    fun setEpisode(text: String) = _question.update { it?.copy(episode = text.filter(Char::isDigit).take(4), error = null) }

    fun close() {
        search?.cancel()
        _question.value = null
    }

    private fun lookUp(wait: Boolean) {
        search?.cancel()
        val query = _question.value?.query?.trim().orEmpty()
        search = viewModelScope.launch {
            _question.update { it?.copy(searching = query.isNotEmpty(), rows = if (query.isEmpty()) emptyList() else it.rows) }
            if (query.isEmpty()) return@launch
            if (wait) delay(400)
            val own = library.observeLibrary().first().map { it.media }
                .map { media -> media to (listOfNotNull(media.title, media.originalTitle).maxOf { TitleParser.similarity(it, query) }) }
                .filter { (media, score) -> score >= 0.45 || TitleParser.normalize(query) in TitleParser.normalize(media.title) }
                .sortedByDescending { it.second }
                .take(4)
                .map { (media, _) ->
                    ChoiceRow(TitleChoice.InLibrary(media.id), media.title, media.type, media.releaseDate?.year, media.posterUrl)
                }
            _question.update { it?.copy(rows = own) }
            when (val found = catalog.search(query, null, null)) {
                is Outcome.Success -> _question.update { question ->
                    val others = found.value.items.take(12).map {
                        ChoiceRow(TitleChoice.FromCatalogue(it.provider, it.externalId), it.title, it.type, it.releaseDate?.year, it.posterUrl)
                    }
                    question?.copy(rows = own + others, searching = false, error = null)
                }
                is Outcome.Failure -> _question.update { it?.copy(searching = false, error = found.error) }
            }
        }
    }

    fun choose(row: ChoiceRow) {
        val question = _question.value ?: return
        if (question.saving) return
        _question.value = question.copy(saving = true, error = null)
        viewModelScope.launch {
            val season = question.season.toIntOrNull()
            val episode = question.episode.toIntOrNull()
            val result = when {
                question.page != null -> tracking.markSeen(question.page, row.choice, season, episode)
                question.video != null -> tracking.answer(question.video.id, row.choice, season, episode)
                else -> return@launch
            }
            when (result) {
                is Outcome.Success -> close()
                is Outcome.Failure -> _question.update { it?.copy(saving = false, error = result.error) }
            }
        }
    }

    fun notATitle() {
        val video = _question.value?.video ?: return
        close()
        ignore(video)
    }

    fun ignore(video: TrackedVideo) {
        viewModelScope.launch { tracking.ignore(video.id) }
    }
}
