package com.seenly.app.core.network

import com.seenly.app.core.common.AppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException

@OptIn(ExperimentalCoroutinesApi::class)
class ProviderCallTest {

    private var asked = 0

    /** Fails with each of [errors] in turn, then answers. */
    private suspend fun TestScope.call(vararg errors: Exception, attempts: Int = 3): Result<String> {
        asked = 0
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : AppDispatchers {
            override val main = dispatcher
            override val io = dispatcher
            override val default = dispatcher
        }
        return runCatching {
            rateLimitedCall(RateLimiter(100), dispatchers, attempts) {
                errors.getOrNull(asked++)?.let { throw it }
                "answer"
            }
        }
    }

    private fun http(code: Int, retryAfter: Int? = null): HttpException {
        val headers = okhttp3.Headers.Builder().apply { retryAfter?.let { add("Retry-After", "$it") } }.build()
        val raw = okhttp3.Response.Builder().request(okhttp3.Request.Builder().url("https://seenly.test/").build())
            .protocol(okhttp3.Protocol.HTTP_1_1).code(code).message("").headers(headers).build()
        return HttpException(Response.error<String>("".toResponseBody(), raw))
    }

    @Test
    fun `a short outage and a dropped connection are asked again`() = runTest {
        assertEquals("answer", call(http(502), http(500)).getOrNull())
        assertEquals(3, asked)
        assertEquals("answer", call(IOException("reset")).getOrNull())
        assertEquals(2, asked)
        assertTrue(call(http(502), http(502), attempts = 2).exceptionOrNull() is ProviderException.Http)
        assertEquals(2, asked)
    }

    @Test
    fun `what waiting does not mend fails at once`() = runTest {
        for (error in listOf(http(404), http(401), http(429, retryAfter = 60), SocketTimeoutException())) {
            assertTrue(call(error).isFailure)
            assertEquals("$error", 1, asked)
        }
        assertEquals(0, currentTime)
        assertEquals("answer", call(http(429, retryAfter = 2)).getOrNull())
        assertEquals(2_000, currentTime)
    }
}
