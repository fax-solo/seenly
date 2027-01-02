package com.seenly.app.data.cloud

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

@Serializable
internal data class CloudItem(val kind: String, val key: String, val body: String? = null)

@Serializable
internal data class CloudSession(val token: String, val name: String, val created: Long)

@Serializable
internal data class CloudPage(val seq: Long, val more: Boolean = false, val watched: Boolean = false, val items: List<CloudItem> = emptyList())

@Serializable
internal data class CloudOverview(val phones: List<Phone> = emptyList(), val browsers: List<Browser> = emptyList()) {
    @Serializable
    data class Phone(val device: String, val used: Long, val here: Boolean = false)

    @Serializable
    data class Browser(val id: Long, val device: String, val used: Long)
}

/** Finished in a linked browser, and not on any phone yet. */
@Serializable
internal data class CloudWatched(
    val seq: Long,
    val id: String,
    val title: String,
    val season: Int? = null,
    val episode: Int? = null,
    val minutes: Int? = null,
    val anime: Boolean = false,
    val at: Long,
)

/** The server said no; [code] says why. */
internal class CloudRefusal(val status: Int, val code: String) : Exception(code)

/** Talks to `server/src/index.js`. Calls block, and throw [IOException] without a connection. */
internal class CloudClient(private val url: String, private val http: OkHttpClient) {

    @Serializable
    private class Credentials(
        val name: String? = null,
        val login: String? = null,
        val newLogin: String? = null,
        val recovery: String? = null,
        val newRecovery: String? = null,
        val device: String? = null,
        val everywhere: Boolean? = null,
    )

    // Null must be written for items: it marks a deletion.
    @Serializable
    private class Upload(val base: Long, val items: List<Change>)

    @Serializable
    private class Change(val kind: String, val key: String, val body: String?)

    @Serializable
    private class Watched(val items: List<CloudWatched>)

    @Serializable
    private class Kept(val seq: Long)

    @Serializable
    private class Removed(val id: Long)

    @Serializable
    private class Link(val code: String)

    @Serializable
    private class Accepted(val seq: Long)

    @Serializable
    private class Refused(val error: String = "")

    fun signUp(name: String, login: String, recovery: String, device: String): CloudSession =
        post("accounts", Credentials(name = name, login = login, recovery = recovery, device = device))

    fun signIn(name: String, login: String, device: String): CloudSession =
        post("sessions", Credentials(name = name, login = login, device = device))

    fun recover(name: String, recovery: String, login: String, newRecovery: String, device: String): CloudSession =
        post("recover", Credentials(name = name, recovery = recovery, login = login, newRecovery = newRecovery, device = device))

    fun changePassword(token: String, login: String, newLogin: String) {
        send("password", JSON.encodeToString(Credentials(login = login, newLogin = newLogin)), token)
    }

    fun signOut(token: String, everywhere: Boolean) {
        send("sign-out", JSON.encodeToString(Credentials(everywhere = everywhere)), token)
    }

    fun deleteAccount(token: String, login: String) {
        send("delete-account", JSON.encodeToString(Credentials(login = login)), token)
    }

    fun overview(token: String): CloudOverview = JSON.decodeFromString(send("account", null, token))

    fun pull(token: String, since: Long): CloudPage = JSON.decodeFromString(send("items?since=$since", null, token))

    fun push(token: String, base: Long, items: List<CloudItem>): Long {
        val body = Upload(base, items.map { Change(it.kind, it.key, it.body) })
        return JSON.decodeFromString<Accepted>(send("items", JSON.encodeToString(body), token)).seq
    }

    /** Types in the code the extension shows, and gets back the browser that was linked. */
    fun linkBrowser(token: String, code: String): CloudOverview.Browser =
        JSON.decodeFromString(send("link-browser", JSON.encodeToString(Link(code)), token))

    fun removeBrowser(token: String, id: Long) {
        send("remove-browser", JSON.encodeToString(Removed(id)), token)
    }

    fun watched(token: String): List<CloudWatched> = JSON.decodeFromString<Watched>(send("watched", null, token)).items

    /** Everything up to [seq] is stored here, so the server can forget it. */
    fun watchedKept(token: String, seq: Long) {
        send("watched-kept", JSON.encodeToString(Kept(seq)), token)
    }

    private fun post(path: String, body: Credentials): CloudSession =
        JSON.decodeFromString(send(path, JSON.encodeToString(body), null))

    private fun send(path: String, body: String?, token: String?): String {
        val request = Request.Builder().url("$url/v1/$path").apply {
            if (body != null) post(body.toRequestBody(TYPE))
            if (token != null) header("Authorization", "Bearer $token")
        }.build()
        return http.newCall(request).execute().use { answer ->
            val text = answer.body?.string().orEmpty()
            if (!answer.isSuccessful) {
                val code = runCatching { JSON.decodeFromString<Refused>(text).error }.getOrDefault("")
                throw CloudRefusal(answer.code, code)
            }
            text
        }
    }

    private companion object {
        val TYPE = "application/json".toMediaType()

        // Fields without a default are always written, null or not.
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
