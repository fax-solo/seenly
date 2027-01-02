package com.seenly.app.ui.account

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.data.update.UpdateInfo
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.repository.AccountDevices
import com.seenly.app.domain.repository.LinkedBrowser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUiState(
    val working: Boolean = false,
    val error: AppError? = null,
    /** A string resource saying what was done. */
    val done: Int? = null,
    val devices: AccountDevices = AccountDevices(),
    /** The page for typing in the code shown in the browser. */
    val linking: Boolean = false,
    /** The browser that has just been linked with the code. */
    val linked: LinkedBrowser? = null,
    val checkingUpdate: Boolean = false,
    val updateChecked: Boolean = false,
    val availableUpdate: UpdateInfo? = null,
)

/** The top of the profile. */
data class ShelfInShort(val titles: List<LibraryEntry> = emptyList(), val minutes: Long = 0, val series: Int = 0, val films: Int = 0)

class AccountViewModel(container: AppContainer) : ViewModel() {

    private val cloud = container.cloudRepository
    private val updates = container.updateChecker
    val account = cloud.state

    private val _state = MutableStateFlow(AccountUiState())
    val state = _state.asStateFlow()

    /** The newest titles, for their colours, and how much was seen in all. */
    val shelf = combine(container.libraryRepository.observeLibrary(), container.statisticsRepository.observeStatistics()) { library, snapshot ->
        container.tapes.learn(library.map { it.media.title to (it.media.posterUrl ?: it.media.backdropUrl) })
        val begun = library.filter { it.status != WatchStatus.PLAN_TO_WATCH }
        ShelfInShort(
            titles = library.sortedByDescending { it.lastActivityAt ?: 0 }.take(STRIP_TITLES),
            minutes = snapshot.estimatedMinutes,
            series = begun.count { it.media.type.isSeries },
            films = begun.count { !it.media.type.isSeries },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShelfInShort())

    private val tracking = container.trackingRepository
    /** What was there before the browser was linked. */
    private var knownVideos = emptySet<Long>()
    /** What the browser that was just linked handed in, newest first. */
    val arrived = tracking.observeVideos()
        .map { videos -> videos.filter { it.app == TrackedVideo.LINKED_BROWSER && it.id !in knownVideos } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        if (account.value.signedIn) loadDevices()
    }

    fun signUp(name: String, password: String) = enter { cloud.signUp(name, password) }
    fun signIn(name: String, password: String) = enter { cloud.signIn(name, password) }
    fun recover(name: String, code: String, password: String) = enter { cloud.recover(name, code, password) }
    fun codeKept() = cloud.recoveryCodeKept()
    fun save() = run(R.string.account_saved_now) { cloud.sync() }
    fun setNotes(on: Boolean) = run { cloud.setSavesNotes(on) }
    fun changePassword(old: String, new: String) = run(R.string.account_password_changed) { cloud.changePassword(old, new).also { loadDevices() } }
    fun download(to: Uri) = run(R.string.account_downloaded) { cloud.download(to) }
    fun signOut(everywhere: Boolean) = run { cloud.signOut(everywhere) }
    fun delete(password: String) = run(R.string.account_deleted) { cloud.deleteAccount(password) }
    fun dismiss() = _state.update { it.copy(error = null, done = null) }

    fun checkForUpdate() {
        if (_state.value.checkingUpdate) return
        _state.update { it.copy(checkingUpdate = true, error = null) }
        viewModelScope.launch {
            when (val res = updates.checkLatest()) {
                is Outcome.Success -> _state.update {
                    it.copy(checkingUpdate = false, updateChecked = true, availableUpdate = res.value)
                }
                is Outcome.Failure -> _state.update {
                    it.copy(checkingUpdate = false, error = res.error)
                }
            }
        }
    }

    private fun enter(ask: suspend () -> Outcome<Unit>) = run {
        val entered = ask()
        if (entered is Outcome.Success) {
            loadDevices()
            cloud.sync()
        } else {
            entered
        }
    }

    private fun loadDevices() {
        viewModelScope.launch { devices() }
    }

    private suspend fun devices(): AccountDevices? {
        val found = (cloud.devices() as? Outcome.Success)?.value ?: return null
        _state.update { it.copy(devices = found) }
        return found
    }

    /** Opens the page for typing in the code the browser shows. */
    fun startLink() {
        _state.update { it.copy(linking = true, linked = null, error = null, done = null) }
    }

    private var linkingJob: Job? = null

    /** Types in the code the browser shows; once it works the browser is linked to this account. */
    fun linkBrowser(code: String) {
        if (_state.value.working) return
        _state.update { it.copy(working = true, error = null, done = null, linked = null) }
        linkingJob?.cancel()
        linkingJob = viewModelScope.launch {
            // What was already on the phone before linking, so only new arrivals are shown.
            knownVideos = tracking.observeVideos().first().map { it.id }.toSet()
            when (val result = cloud.linkBrowser(code)) {
                is Outcome.Failure -> _state.update { it.copy(working = false, error = result.error) }
                is Outcome.Success -> {
                    _state.update { it.copy(working = false, linking = false, linked = result.value, error = null) }
                    loadDevices()
                    // The browser is handing in what it has already.
                    repeat(3) {
                        delay(LOOK_EVERY_MS)
                        cloud.sync()
                    }
                }
            }
        }
    }

    fun closeLink() {
        if (_state.value.linked == null) {
            linkingJob?.cancel()
            linkingJob = null
            _state.update { it.copy(linking = false, linked = null, working = false, error = null) }
        } else {
            _state.update { it.copy(linking = false, linked = null, error = null) }
        }
    }

    fun unlink(browser: LinkedBrowser) = run(R.string.link_removed) { cloud.unlinkBrowser(browser.id).also { devices() } }

    private fun run(done: Int? = null, block: suspend () -> Outcome<Unit>) {
        if (_state.value.working) return
        _state.update { it.copy(working = true, error = null, done = null) }
        viewModelScope.launch {
            val result = block()
            _state.update {
                it.copy(
                    working = false,
                    error = (result as? Outcome.Failure)?.error,
                    done = done.takeIf { result is Outcome.Success },
                )
            }
        }
    }

    private companion object {
        const val STRIP_TITLES = 18
        const val LOOK_EVERY_MS = 3_000L
    }
}
