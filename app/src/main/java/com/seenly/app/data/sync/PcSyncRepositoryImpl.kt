package com.seenly.app.data.sync

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.AppJson
import com.seenly.app.core.common.Outcome
import com.seenly.app.data.backup.BackupRepositoryImpl
import com.seenly.app.data.backup.BackupValidator
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.PcSyncState
import com.seenly.app.domain.model.SyncedWatch
import com.seenly.app.domain.repository.PcSyncRepository
import com.seenly.app.domain.repository.WatchRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Pulls what was finished on the paired PC into this library.
 *
 * The phone owns the library: sync only adds viewings and titles, through the
 * same rules as ticking an episode by hand. The cursor is saved after each
 * stored batch and storing a batch twice adds nothing, so an interrupted sync
 * simply resumes. Anything unticked here afterwards stays unticked.
 */
internal class PcSyncRepositoryImpl(
    context: Context,
    private val backup: BackupRepositoryImpl,
    private val watch: WatchRepository,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
    private val client: PcSyncClient = PcSyncClient(),
) : PcSyncRepository {

    // App-private and excluded from device backups (data_extraction_rules.xml).
    private val prefs = context.applicationContext.getSharedPreferences("pc_sync", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val _state = MutableStateFlow(readState())
    override val state = _state.asStateFlow()

    override suspend fun pair(code: String, address: String?): Outcome<Int> = withContext(dispatchers.io) {
        if (!PcSyncProtocol.isComplete(code)) return@withContext Outcome.Failure(AppError.Invalid("sync_code_incomplete"))
        lock.withLock { pull(PcSyncProtocol.normalize(code), address?.trim()?.takeIf { it.isNotEmpty() }) }
    }

    override suspend fun sync(): Outcome<Int> = withContext(dispatchers.io) {
        lock.withLock {
            val code = prefs.getString(CODE, null)
                ?: return@withLock Outcome.Failure(AppError.Invalid("sync_not_paired"))
            pull(code, prefs.getString(HOST, null))
        }
    }

    /** Keeps the cursor, so pairing the same PC again does not bring back removed viewings. */
    override suspend fun unpair() = withContext(dispatchers.io) {
        lock.withLock {
            prefs.edit { remove(CODE); remove(HOST); remove(NAME); remove(LAST) }
            _state.value = readState()
        }
    }

    private suspend fun pull(code: String, knownHost: String?): Outcome<Int> {
        val key = PcSyncProtocol.key(code)
        var added = 0
        return try {
            var (host, response) = reach(key, knownHost)
            while (true) {
                when (val stored = store(response)) {
                    is Outcome.Failure -> return stored
                    is Outcome.Success -> added += stored.value
                }
                prefs.edit {
                    putString(CODE, code)
                    putString(HOST, host)
                    putString(PC, response.pc)
                    putLong(AFTER, response.seq)
                    putString(NAME, response.name)
                    putLong(LAST, clock.nowMillis())
                }
                _state.value = readState()
                if (!response.more) break
                val next = ask(host, key)
                if (next.pc != response.pc || next.seq <= response.seq) break
                response = next
            }
            Outcome.Success(added)
        } catch (_: PcSyncClient.Refused) {
            Outcome.Failure(AppError.Invalid("sync_wrong_code"))
        } catch (_: GeneralSecurityException) {
            Outcome.Failure(AppError.Invalid("sync_wrong_code"))
        } catch (_: IOException) {
            Outcome.Failure(AppError.Invalid("sync_pc_not_found"))
        } catch (_: SerializationException) {
            Outcome.Failure(AppError.Invalid("sync_version"))
        } catch (_: IllegalArgumentException) {
            Outcome.Failure(AppError.Invalid("sync_version"))
        }
    }

    /** Home routers hand out new addresses, so fall back to searching the network. */
    private fun reach(key: ByteArray, knownHost: String?): Pair<String, PcSyncResponse> {
        if (knownHost != null) {
            try {
                return knownHost to ask(knownHost, key)
            } catch (error: IOException) {
                val found = client.find(key)?.takeIf { it != knownHost } ?: throw error
                return found to ask(found, key)
            }
        }
        val found = client.find(key) ?: throw IOException("not found")
        return found to ask(found, key)
    }

    private fun ask(host: String, key: ByteArray): PcSyncResponse {
        val request = PcSyncRequest(
            pc = prefs.getString(PC, null),
            after = prefs.getLong(AFTER, 0),
            name = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        )
        return AppJson.decodeFromString<PcSyncResponse>(client.exchange(host, key, request))
            .also { if (it.v != 1) throw SerializationException("version ${it.v}") }
    }

    private suspend fun store(response: PcSyncResponse): Outcome<Int> {
        val file = response.backup
        if (file.events.isEmpty()) return Outcome.Success(0)
        if (BackupValidator.validate(file) != null) return Outcome.Failure(AppError.Invalid("sync_version"))
        val ids = when (val merged = backup.mergeTitles(file)) {
            is Outcome.Failure -> return merged
            is Outcome.Success -> merged.value
        }
        val played = response.played.toSet()
        return watch.recordSynced(
            file.events.mapNotNull { event ->
                SyncedWatch(
                    mediaId = ids.media[event.mediaId] ?: return@mapNotNull null,
                    episodeId = event.episodeId?.let { ids.episodes[it] ?: return@mapNotNull null },
                    rewatch = event.eventType == EventType.REWATCH.name,
                    played = event.id in played,
                    at = event.completedAt ?: event.startedAt,
                    localDate = event.localDate,
                )
            },
        )
    }

    private fun readState() = PcSyncState(
        paired = prefs.contains(CODE),
        pcName = prefs.getString(NAME, null)?.takeIf { it.isNotBlank() },
        lastSyncAt = prefs.getLong(LAST, 0).takeIf { it > 0 },
    )

    private companion object {
        const val CODE = "code"
        const val HOST = "host"
        const val PC = "pc"
        const val AFTER = "after"
        const val NAME = "name"
        const val LAST = "last"
    }
}
