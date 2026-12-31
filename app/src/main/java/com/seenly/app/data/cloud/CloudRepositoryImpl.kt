package com.seenly.app.data.cloud

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.content.edit
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.domain.model.BrowserWatch
import com.seenly.app.domain.repository.AccountDevices
import com.seenly.app.domain.repository.AccountState
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.domain.repository.CloudRepository
import com.seenly.app.domain.repository.LinkCode
import com.seenly.app.domain.repository.LinkedBrowser
import com.seenly.app.domain.repository.SignedInPhone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import java.io.IOException

/**
 * The optional account. One sync at a time: pull, combine on this phone, then upload what is
 * different. The server refuses an upload from a phone that has not seen everything, so two
 * phones can never overwrite each other; the slower one just goes round again.
 */
internal class CloudRepositoryImpl(
    context: Context,
    private val library: CloudLibrary,
    private val client: CloudClient?,
    private val catalog: CatalogRepository,
    private val withoutDetails: suspend (Int) -> List<Long>,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
    /** Stores what linked browsers handed in, without a connection. */
    private val takeIn: suspend (List<BrowserWatch>) -> Unit = {},
    /** Finds the titles for it, which may take a while. */
    private val lookUp: suspend () -> Unit = {},
) : CloudRepository {

    private val app = context.applicationContext

    // App-private and excluded from device backups (data_extraction_rules.xml).
    private val prefs = app.getSharedPreferences("account", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val _state = MutableStateFlow(readState())
    override val state = _state.asStateFlow()

    /** For other questions to our server; null when signed out. */
    fun token(): String? = prefs.getString(TOKEN, null)

    override suspend fun signUp(name: String, password: String): Outcome<Unit> = enter(name, password) { id, login ->
        val code = CloudKeys.newCode()
        signUp(id, login, CloudKeys.recovery(id, code), device()) to code
    }

    override suspend fun signIn(name: String, password: String): Outcome<Unit> =
        enter(name, password) { id, login -> signIn(id, login, device()) to null }

    override suspend fun recover(name: String, code: String, newPassword: String): Outcome<Unit> {
        if (CloudKeys.readCode(code).length != CloudKeys.CODE_LENGTH) return invalid("wrong_recovery")
        return enter(name, newPassword) { id, login ->
            val next = CloudKeys.newCode()
            recover(id, CloudKeys.recovery(id, code), login, CloudKeys.recovery(id, next), device()) to next
        }
    }

    private suspend fun enter(
        typed: String,
        password: String,
        ask: CloudClient.(name: String, login: String) -> Pair<CloudSession, String?>,
    ): Outcome<Unit> {
        val name = CloudKeys.name(typed)
        if (!NAME.matches(name)) return invalid("invalid_name")
        if (password.length < MIN_PASSWORD) return invalid("short_password")
        return online {
            val login = withContext(dispatchers.default) { CloudKeys.login(name, password) }
            val (session, code) = it.ask(name, login)
            val owner = "${session.name}:${session.created}"
            // Another account knows nothing of what this phone agreed on with the last one.
            if (prefs.getString(OWNER, null) != owner) library.forget()
            prefs.edit(commit = true) {
                putString(OWNER, owner)
                putString(USER, session.name)
                putString(TOKEN, session.token)
                if (code != null) putString(CODE, code)
                remove(LAST)
            }
            refreshState()
        }
    }

    override suspend fun changePassword(old: String, new: String): Outcome<Unit> {
        if (new.length < MIN_PASSWORD) return invalid("short_password")
        return signedIn { client, token ->
            val name = prefs.getString(USER, null).orEmpty()
            val (before, after) = withContext(dispatchers.default) { CloudKeys.login(name, old) to CloudKeys.login(name, new) }
            client.changePassword(token, before, after)
        }
    }

    override fun recoveryCodeKept() {
        prefs.edit { remove(CODE) }
        refreshState()
    }

    override suspend fun sync(): Outcome<Unit> {
        if (!state.value.signedIn) return invalid("signed_out")
        var arrived = false
        val result = save { client, token -> arrived = collect(client, token) }
        if (arrived) {
            lookUp()
            save()
        }
        // Outside the lock: the catalogue may be slow, and the library is safe already.
        if (result is Outcome.Success) withoutDetails(DETAILS_AT_ONCE).forEach { catalog.refresh(it) }
        return result
    }

    private suspend fun save(ifWaiting: (suspend (CloudClient, String) -> Unit)? = null): Outcome<Unit> =
        signedIn { client, token ->
            _state.update { it.copy(saving = true) }
            try {
                val waiting = exchange(client, token)
                if (waiting) ifWaiting?.invoke(client, token)
                prefs.edit { putLong(LAST, clock.nowMillis()) }
            } finally {
                refreshState()
            }
        }

    /** The server forgets each part only after it is stored here, so a break in between loses nothing. */
    private suspend fun collect(client: CloudClient, token: String): Boolean {
        var any = false
        while (true) {
            val part = client.watched(token)
            if (part.isEmpty()) return any
            takeIn(part.map { BrowserWatch(it.id, it.title, it.season, it.episode, it.minutes, it.anime, it.at) })
            client.watchedKept(token, part.maxOf { it.seq })
            any = true
        }
    }

    /** True when linked browsers have something waiting. */
    private suspend fun exchange(client: CloudClient, token: String): Boolean {
        var fresh = false
        repeat(ROUNDS) {
            try {
                val items = LinkedHashMap<Pair<String, String>, CloudItem>()
                val start = library.cursor()
                var seq = start
                var waiting = false
                do {
                    val page = client.pull(token, seq)
                    page.items.forEach { items[it.kind to it.key] = it }
                    seq = page.seq
                    waiting = page.watched
                } while (page.more)
                if (items.isNotEmpty() || seq != start) {
                    library.apply(items.values.toList(), seq, chosenNotes())?.let { on -> prefs.edit { putBoolean(NOTES, on) } }
                }

                for (part in parts(library.changes(chosenNotes()))) {
                    seq = client.push(token, seq, part.map { it.item })
                    library.agreed(part, seq)
                }
                return waiting
            } catch (refusal: CloudRefusal) {
                when (refusal.code) {
                    "behind" -> Unit // Another phone saved something meanwhile.
                    "start_over" -> if (fresh) throw refusal else library.forget().also { fresh = true }
                    else -> throw refusal
                }
            }
        }
        throw CloudRefusal(409, "behind")
    }

    private fun parts(changes: List<CloudLibrary.Change>): List<List<CloudLibrary.Change>> {
        val parts = mutableListOf<MutableList<CloudLibrary.Change>>()
        var size = 0
        for (change in changes) {
            val length = change.item.body?.length ?: 0
            if (parts.isEmpty() || parts.last().size == PART_ITEMS || size + length > PART_SIZE) {
                parts += mutableListOf<CloudLibrary.Change>()
                size = 0
            }
            parts.last() += change
            size += length
        }
        return parts
    }

    override suspend fun setSavesNotes(on: Boolean): Outcome<Unit> {
        prefs.edit { putBoolean(NOTES, on) }
        refreshState()
        return sync()
    }

    private fun chosenNotes(): Boolean? = if (prefs.contains(NOTES)) prefs.getBoolean(NOTES, false) else null

    override suspend fun devices(): Outcome<AccountDevices> = signedIn { client, token ->
        val found = client.overview(token)
        AccountDevices(
            phones = found.phones.map { SignedInPhone(it.device, it.used, it.here) },
            browsers = found.browsers.map { LinkedBrowser(it.id, it.device, it.used) },
        )
    }

    override suspend fun newLinkCode(): Outcome<LinkCode> = signedIn { client, token ->
        client.linkCode(token).let { LinkCode(it.code, it.seconds * 1000) }
    }

    override suspend fun unlinkBrowser(id: Long): Outcome<Unit> = signedIn { client, token -> client.removeBrowser(token, id) }

    @Serializable
    private class Download(val account: String, val items: List<Item>) {
        @Serializable
        class Item(val kind: String, val key: String, val content: JsonElement)
    }

    override suspend fun download(to: Uri): Outcome<Unit> = signedIn { client, token ->
        val items = mutableListOf<Download.Item>()
        var seq = 0L
        do {
            val page = client.pull(token, seq)
            page.items.forEach { item -> item.body?.let { items += Download.Item(item.kind, item.key, CloudLibrary.JSON.parseToJsonElement(it)) } }
            seq = page.seq
        } while (page.more)
        val text = CloudLibrary.JSON.encodeToString(Download(prefs.getString(USER, null).orEmpty(), items))
        val stream = app.contentResolver.openOutputStream(to, "wt") ?: throw IllegalStateException("cannot open")
        stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    override suspend fun signOut(everywhere: Boolean): Outcome<Unit> {
        val told = signedIn { client, token -> client.signOut(token, everywhere) }
        // Signing out only here must also work without a connection.
        if (told is Outcome.Failure && everywhere) return told
        leave(forgetName = true)
        return Outcome.Success(Unit)
    }

    override suspend fun deleteAccount(password: String): Outcome<Unit> {
        val result = signedIn { client, token ->
            val name = prefs.getString(USER, null).orEmpty()
            client.deleteAccount(token, withContext(dispatchers.default) { CloudKeys.login(name, password) })
        }
        if (result is Outcome.Success) {
            withContext(dispatchers.io) { lock.withLock { library.forget() } }
            prefs.edit(commit = true) { clear() }
            refreshState()
        }
        return result
    }

    /** What was agreed with the account is kept, so signing in again brings nothing deleted back. */
    private fun leave(forgetName: Boolean) {
        prefs.edit(commit = true) {
            remove(TOKEN)
            remove(CODE)
            remove(LAST)
            if (forgetName) {
                remove(USER)
                remove(NOTES)
            }
        }
        refreshState()
    }

    private suspend fun <T> signedIn(block: suspend (CloudClient, String) -> T): Outcome<T> = online { client ->
        block(client, prefs.getString(TOKEN, null) ?: throw CloudRefusal(401, "signed_out"))
    }

    private suspend fun <T> online(block: suspend (CloudClient) -> T): Outcome<T> = withContext(dispatchers.io) {
        val client = client ?: return@withContext Outcome.Failure(AppError.Unavailable)
        lock.withLock {
            try {
                Outcome.Success(block(client))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refusal: CloudRefusal) {
                if (refusal.code == "signed_out") leave(forgetName = false)
                Outcome.Failure(if (refusal.status >= 500 || refusal.code.isEmpty()) AppError.Unavailable else AppError.Invalid(refusal.code))
            } catch (_: IOException) {
                Outcome.Failure(AppError.Offline)
            } catch (_: SerializationException) {
                Outcome.Failure(AppError.Unavailable)
            } catch (_: IllegalStateException) {
                Outcome.Failure(AppError.Data("cannot_open"))
            }
        }
    }

    private fun invalid(code: String) = Outcome.Failure(AppError.Invalid(code))
    private fun device() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
    private fun refreshState() = _state.update { readState() }

    private fun readState() = AccountState(
        available = client != null,
        name = prefs.getString(USER, null),
        signedIn = client != null && prefs.contains(TOKEN),
        lastSavedAt = prefs.getLong(LAST, 0).takeIf { it > 0 },
        savesNotes = prefs.getBoolean(NOTES, false),
        recoveryCode = prefs.getString(CODE, null),
    )

    companion object {
        const val MIN_PASSWORD = 8
        private val NAME = Regex("[\\p{L}\\p{M}\\p{N}._-]{3,30}")
        private const val ROUNDS = 5
        private const val PART_ITEMS = 100
        private const val PART_SIZE = 500_000
        private const val DETAILS_AT_ONCE = 20

        private const val OWNER = "owner"
        private const val USER = "name"
        private const val TOKEN = "token"
        private const val CODE = "recovery_code"
        private const val LAST = "last"
        private const val NOTES = "notes"
    }
}
