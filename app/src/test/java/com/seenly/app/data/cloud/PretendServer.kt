package com.seenly.app.data.cloud

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.io.IOException
import java.util.UUID

/** Answers like server/src/index.js for one account. The real one has its own tests in server/test. */
class PretendServer : Interceptor {
    private class Item(val kind: String, val key: String, val body: String?, val seq: Long)

    private var name = ""
    private var login = ""
    private var recovery = ""
    private val tokens = mutableSetOf<String>()
    private val items = LinkedHashMap<String, Item>()
    var seq = 0L
        private set
    var uploads = 0
        private set
    var online = true

    /** The connection breaks after the server stored the next upload, before it can say so. */
    var loseNextAnswer = false

    /** Runs once, just before the next upload arrives. */
    var beforeUpload: (() -> Unit)? = null

    /** What a linked browser handed in: seq, id, title and episode. */
    val watched = mutableListOf<Triple<Long, String, Int>>()
    val browsers = mutableListOf<Long>()
    private var nextBrowser = 7L

    /** The connection breaks before the server hears that the phone kept something. */
    var loseNextKept = false

    fun bodies(kind: String): List<String> = items.values.filter { it.kind == kind }.mapNotNull { it.body }

    override fun intercept(chain: Interceptor.Chain): Response {
        if (!online) throw IOException("offline")
        val request = chain.request()
        val body = request.body?.let { sent -> Buffer().also(sent::writeTo).readUtf8() }?.let { Json.parseToJsonElement(it).jsonObject }
        val path = request.url.encodedPath.removePrefix("/v1/")
        if (path == "items" && body != null) beforeUpload?.also { beforeUpload = null }?.invoke()
        val token = request.header("Authorization")?.removePrefix("Bearer ")
        val (status, answer) = synchronized(this) { answer(path, body, request.url.queryParameter("since")?.toLong(), token) }
        if (path == "items" && body != null && loseNextAnswer) {
            loseNextAnswer = false
            throw IOException("connection lost")
        }
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("")
            .body(answer.toString().toResponseBody("application/json".toMediaType())).build()
    }

    private fun answer(path: String, body: JsonObject?, since: Long?, token: String?): Pair<Int, JsonObject> {
        fun text(key: String) = body?.get(key)?.jsonPrimitive?.contentOrNull
        when (path) {
            "accounts" -> {
                name = text("name")!!; login = text("login")!!; recovery = text("recovery")!!
                return enter()
            }
            "sessions" -> return if (text("name") == name && text("login") == login) enter() else no(401, "wrong_login")
            "recover" -> {
                if (text("recovery") != recovery) return no(401, "wrong_recovery")
                login = text("login")!!; recovery = text("newRecovery")!!; tokens.clear()
                return enter()
            }
        }
        if (token !in tokens) return no(401, "signed_out")
        return when {
            path == "link-browser" -> when {
                text("code") != "ABCD2345" -> no(401, "wrong_code")
                browsers.size >= 10 -> no(403, "too_many_browsers")
                else -> {
                    val id = nextBrowser++
                    browsers += id
                    200 to buildJsonObject { put("id", id); put("device", "Firefox (Windows)"); put("used", 5); put("name", name) }
                }
            }
            path == "account" -> 200 to buildJsonObject {
                put("browsers", buildJsonArray { browsers.forEach { add(buildJsonObject { put("id", it); put("device", "Firefox (Windows)"); put("used", 5) }) } })
            }
            path == "remove-browser" -> { browsers -= body!!.getValue("id").jsonPrimitive.long; 200 to JsonObject(emptyMap()) }
            path == "watched" -> 200 to buildJsonObject {
                put("items", buildJsonArray {
                    watched.take(2).forEach { (seq, title, episode) ->
                        add(buildJsonObject { put("seq", seq); put("id", "w-$seq"); put("title", title); put("season", JsonNull); put("episode", episode); put("minutes", 24); put("anime", true); put("at", 1000 + seq) })
                    }
                })
            }
            path == "watched-kept" -> {
                if (loseNextKept) { loseNextKept = false; throw IOException("connection lost") }
                val upTo = body!!.getValue("seq").jsonPrimitive.long
                watched.removeAll { it.first <= upTo }
                200 to JsonObject(emptyMap())
            }
            path == "sign-out" -> { if (text("everywhere") == "true") tokens.clear() else tokens -= token!!; 200 to JsonObject(emptyMap()) }
            path != "items" -> no(404, "not_found")
            body == null -> 200 to buildJsonObject {
                put("seq", seq)
                put("more", false)
                if (watched.isNotEmpty()) put("watched", true)
                put("items", buildJsonArray {
                    items.values.filter { it.seq > since!! }.sortedBy { it.seq }.forEach { add(buildJsonObject { put("kind", it.kind); put("key", it.key); put("body", it.body) }) }
                })
            }
            body.getValue("base").jsonPrimitive.long != seq -> no(409, "behind")
            else -> {
                uploads++
                body.getValue("items").jsonArray.map { it.jsonObject }.forEach { item ->
                    val kind = item.getValue("kind").jsonPrimitive.content
                    val key = item.getValue("key").jsonPrimitive.content
                    items["$kind:$key"] = Item(kind, key, item.getValue("body").jsonPrimitive.contentOrNull, ++seq)
                }
                200 to buildJsonObject { put("seq", seq) }
            }
        }
    }

    private fun enter(): Pair<Int, JsonObject> {
        val token = UUID.randomUUID().toString().also { tokens += it }
        return 200 to buildJsonObject { put("token", token); put("name", name); put("created", 1L) }
    }

    private fun no(status: Int, code: String) = status to buildJsonObject { put("error", code) }
}
