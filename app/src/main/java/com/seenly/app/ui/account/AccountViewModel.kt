package com.seenly.app.ui.account

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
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
    /** On the screen until a browser used it or the user closed it. */
    val link: LinkOffer? = null,
    /** The browser that has just used the code. */
    val linked: LinkedBrowser? = null,
)

/** A code for a browser; it works once, until [until]. */
data class LinkOffer(val code: String, val until: Long, val valid: Long)

/** The top of the profile. */
data class ShelfInShort(val titles: List<LibraryEntry> = emptyList(), val minutes: Long = 0, val series: Int = 0, val films: Int = 0)

class AccountViewModel(container: AppContainer) : ViewModel() {

    private val cloud = container.cloudRepository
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

    private var linking: Job? = null

    fun linkBrowser() = run {
        val before = devices()?.browsers.orEmpty().map { it.id }.toSet()
        knownVideos = tracking.observeVideos().first().map { it.id }.toSet()
        when (val code = cloud.newLinkCode()) {
            is Outcome.Failure -> code
            is Outcome.Success -> {
                val (letters, valid) = code.value
                _state.update { it.copy(link = LinkOffer(letters, System.currentTimeMillis() + valid, valid), linked = null) }
                linking?.cancel()
                linking = viewModelScope.launch { awaitBrowser(before, code.value.validMillis) }
                Outcome.Success(Unit)
            }
        }
    }

    private suspend fun awaitBrowser(before: Set<Long>, validMillis: Long) {
        repeat((validMillis / LOOK_EVERY_MS).toInt()) {
            delay(LOOK_EVERY_MS)
            val new = devices()?.browsers.orEmpty().firstOrNull { it.id !in before } ?: return@repeat
            _state.update { it.copy(link = null, linked = new, error = null) }
            // The browser is handing in what it has already.
            repeat(3) {
                delay(LOOK_EVERY_MS)
                cloud.sync()
            }
            return
        }
    }

    fun closeLink() {
        // Once a browser is linked, what it brings may still be on its way.
        if (_state.value.linked == null) linking?.cancel()
        _state.update { it.copy(link = null, linked = null) }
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
