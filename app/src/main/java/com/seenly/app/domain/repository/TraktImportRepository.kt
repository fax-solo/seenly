package com.seenly.app.domain.repository

import android.net.Uri
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktImportState
import kotlinx.coroutines.flow.StateFlow

/**
 * Brings in the file that Trakt's own website makes of an account. It is read on the phone, and
 * what Seenly already has is never overwritten.
 */
interface TraktImportRepository {
    val state: StateFlow<TraktImportState>

    /** Reads the file. Nothing in the library changes yet. */
    suspend fun open(uri: Uri): Outcome<Unit>

    /** Starts, or goes on after [stop]. */
    suspend fun start(choice: TraktChoice)

    /** Keeps what is there so far. */
    suspend fun stop()

    /** Goes on where it was. False when the sources cannot be reached now. */
    suspend fun carryOn(): Boolean

    /** Looks once more for everything that was not found. */
    suspend fun lookAgain()

    /** The user says which title it is. */
    suspend fun pick(key: String, provider: ProviderId, externalId: String): Outcome<Unit>

    /** Takes out exactly what came in. What was changed by hand since then stays. */
    suspend fun undo()
}
