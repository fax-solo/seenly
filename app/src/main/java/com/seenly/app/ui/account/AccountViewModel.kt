package com.seenly.app.ui.account

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.seenly.app.AppContainer
import com.seenly.app.R
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.repository.SignedInPhone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountUiState(
    val working: Boolean = false,
    val error: AppError? = null,
    /** A string resource saying what was done. */
    val done: Int? = null,
    val phones: List<SignedInPhone> = emptyList(),
)

class AccountViewModel(container: AppContainer) : ViewModel() {

    private val cloud = container.cloudRepository
    val account = cloud.state

    private val _state = MutableStateFlow(AccountUiState())
    val state = _state.asStateFlow()

    init {
        if (account.value.signedIn) loadPhones()
    }

    fun signUp(name: String, password: String) = enter { cloud.signUp(name, password) }
    fun signIn(name: String, password: String) = enter { cloud.signIn(name, password) }
    fun recover(name: String, code: String, password: String) = enter { cloud.recover(name, code, password) }
    fun codeKept() = cloud.recoveryCodeKept()
    fun save() = run(R.string.account_saved_now) { cloud.sync() }
    fun setNotes(on: Boolean) = run { cloud.setSavesNotes(on) }
    fun changePassword(old: String, new: String) = run(R.string.account_password_changed) { cloud.changePassword(old, new).also { loadPhones() } }
    fun download(to: Uri) = run(R.string.account_downloaded) { cloud.download(to) }
    fun signOut(everywhere: Boolean) = run { cloud.signOut(everywhere) }
    fun delete(password: String) = run(R.string.account_deleted) { cloud.deleteAccount(password) }
    fun dismiss() = _state.update { it.copy(error = null, done = null) }

    private fun enter(ask: suspend () -> Outcome<Unit>) = run {
        val entered = ask()
        if (entered is Outcome.Success) {
            loadPhones()
            cloud.sync()
        } else {
            entered
        }
    }

    private fun loadPhones() {
        viewModelScope.launch {
            val result = cloud.phones()
            if (result is Outcome.Success) _state.update { it.copy(phones = result.value) }
        }
    }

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
}
