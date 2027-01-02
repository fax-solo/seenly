package com.seenly.app.data.update

import com.seenly.app.TestSupport
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `compares semantic versions accurately`() {
        assertTrue(UpdateChecker.isNewer("1.7.4", "1.7.3"))
        assertTrue(UpdateChecker.isNewer("1.8.0", "1.7.9"))
        assertTrue(UpdateChecker.isNewer("2.0.0", "1.99.99"))
        assertFalse(UpdateChecker.isNewer("1.7.3", "1.7.3"))
        assertFalse(UpdateChecker.isNewer("1.7.2", "1.7.3"))
    }

    @Test
    fun `returns apk download url when newer release exists`() = runBlocking {
        val checker = checkerWith(
            200,
            """
            {
              "tag_name": "v1.7.4",
              "html_url": "https://github.com/fax-solo/seenly/releases/tag/v1.7.4",
              "assets": [
                {"name": "SHA256SUMS", "browser_download_url": "https://example.com/SHA256SUMS"},
                {"name": "seenly-1.7.4.apk", "browser_download_url": "https://example.com/seenly-1.7.4.apk"}
              ]
            }
            """.trimIndent(),
        )
        val result = checker.checkLatest() as Outcome.Success
        assertEquals(UpdateInfo("1.7.4", "https://example.com/seenly-1.7.4.apk"), result.value)
    }

    @Test
    fun `returns null when already up to date`() = runBlocking {
        val checker = checkerWith(
            200,
            """{"tag_name": "v1.7.3", "html_url": "https://github.com/fax-solo/seenly/releases/tag/v1.7.3"}""",
        )
        val result = checker.checkLatest() as Outcome.Success
        assertNull(result.value)
    }

    @Test
    fun `returns Offline on network failure`() = runBlocking {
        val http = OkHttpClient.Builder()
            .addInterceptor(Interceptor { throw IOException("offline") })
            .build()
        val checker = UpdateChecker(http, TestSupport.dispatchers, currentVersion = "1.7.3")
        val result = checker.checkLatest() as Outcome.Failure
        assertEquals(AppError.Offline, result.error)
    }

    private fun checkerWith(status: Int, body: String): UpdateChecker {
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return UpdateChecker(http, TestSupport.dispatchers, currentVersion = "1.7.3")
    }
}
