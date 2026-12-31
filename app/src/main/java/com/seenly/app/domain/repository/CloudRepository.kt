package com.seenly.app.domain.repository

import android.net.Uri
import com.seenly.app.core.common.Outcome
import kotlinx.coroutines.flow.StateFlow

data class AccountState(
    /** False in builds without a server; the account is then not offered at all. */
    val available: Boolean = false,
    val name: String? = null,
    /** Set but not signed in: the session ended elsewhere, for instance by a new password. */
    val signedIn: Boolean = false,
    val lastSavedAt: Long? = null,
    val saving: Boolean = false,
    val savesNotes: Boolean = false,
    /** Shown until the user confirms having written it down. */
    val recoveryCode: String? = null,
)

/** What to type into the browser extension, once, to link it. */
data class LinkCode(val code: String, val validMillis: Long)

data class LinkedBrowser(val id: Long, val name: String, val lastUsedAt: Long)

data class AccountDevices(val phones: List<SignedInPhone> = emptyList(), val browsers: List<LinkedBrowser> = emptyList())

data class SignedInPhone(val name: String, val lastUsedAt: Long, val isThisOne: Boolean)

/** An optional account that keeps the library in the cloud. The phone stays the main copy. */
interface CloudRepository {
    val state: StateFlow<AccountState>

    suspend fun signUp(name: String, password: String): Outcome<Unit>
    suspend fun signIn(name: String, password: String): Outcome<Unit>

    /** Sets a new password with the recovery code, and signs every other phone and browser out. */
    suspend fun recover(name: String, code: String, newPassword: String): Outcome<Unit>
    suspend fun changePassword(old: String, new: String): Outcome<Unit>
    fun recoveryCodeKept()

    /** Brings in what other phones changed and linked browsers saw, then uploads what changed here. */
    suspend fun sync(): Outcome<Unit>
    suspend fun setSavesNotes(on: Boolean): Outcome<Unit>
    suspend fun devices(): Outcome<AccountDevices>

    /** A linked browser can hand in what was watched there, and nothing else. */
    suspend fun newLinkCode(): Outcome<LinkCode>
    suspend fun unlinkBrowser(id: Long): Outcome<Unit>
    suspend fun download(to: Uri): Outcome<Unit>

    /** The library on this phone stays, here and below. */
    suspend fun signOut(everywhere: Boolean): Outcome<Unit>
    suspend fun deleteAccount(password: String): Outcome<Unit>
}
