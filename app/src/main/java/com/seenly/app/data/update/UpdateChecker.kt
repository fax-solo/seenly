package com.seenly.app.data.update

import com.seenly.app.BuildConfig
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.network.PlainJson
import java.io.IOException
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request

data class UpdateInfo(val version: String, val url: String)

/** Checks GitHub Releases for a newer APK without needing install permissions. */
class UpdateChecker(
    private val http: OkHttpClient,
    private val dispatchers: AppDispatchers,
    private val currentVersion: String = BuildConfig.VERSION_NAME,
    private val endpoint: String = LATEST_URL,
) {

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tagName: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String = "",
        @SerialName("browser_download_url") val downloadUrl: String = "",
    )

    suspend fun checkLatest(): Outcome<UpdateInfo?> = withContext(dispatchers.io) {
        try {
            val request = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/vnd.github+json")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Outcome.Failure(
                        if (response.code == 429 || response.code == 403) AppError.RateLimited() else AppError.Http(response.code),
                    )
                }
                val body = response.body?.string().orEmpty()
                val release = PlainJson.decodeFromString<Release>(body)
                val remote = release.tagName.trim().removePrefix("v")
                if (remote.isEmpty() || !isNewer(remote, currentVersion)) {
                    return@withContext Outcome.Success(null)
                }
                val apkUrl = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }?.downloadUrl
                val url = apkUrl?.takeIf { it.isNotBlank() } ?: release.htmlUrl
                if (url.isBlank()) return@withContext Outcome.Success(null)
                Outcome.Success(UpdateInfo(version = remote, url = url))
            }
        } catch (_: IOException) {
            Outcome.Failure(AppError.Offline)
        } catch (_: Throwable) {
            Outcome.Failure(AppError.Unavailable)
        }
    }

    internal companion object {
        const val LATEST_URL = "https://api.github.com/repos/fax-solo/seenly/releases/latest"

        internal fun isNewer(remote: String, current: String): Boolean {
            val r = parse(remote) ?: return false
            val c = parse(current) ?: return false
            for (i in 0 until maxOf(r.size, c.size)) {
                val rv = r.getOrElse(i) { 0 }
                val cv = c.getOrElse(i) { 0 }
                if (rv != cv) return rv > cv
            }
            return false
        }

        private fun parse(version: String): List<Int>? {
            val clean = version.trim().removePrefix("v").substringBefore('-')
            val parts = clean.split('.').map { it.toIntOrNull() ?: return null }
            return parts.takeIf { it.isNotEmpty() }
        }
    }
}
