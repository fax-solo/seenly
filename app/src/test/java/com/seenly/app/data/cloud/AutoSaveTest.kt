package com.seenly.app.data.cloud

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.seenly.app.AppContainer
import com.seenly.app.core.common.Outcome
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.domain.model.WatchStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The running app with a pretend server. Nobody presses "Save now" here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AutoSaveTest {

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val server = PretendServer()
    private val container = AppContainer(
        application,
        httpClient = { OkHttpClient.Builder().addInterceptor(server).build() },
        cloudUrl = "https://seenly.test",
    )

    @After
    fun close() = container.database.close()

    @Test
    fun `changes are saved by themselves, and without a connection as soon as there is one`() = runBlocking {
        WorkManager.initialize(application, Configuration.Builder().build())
        container.start()
        assertTrue(container.cloudRepository.signUp("Sam", "made up for this test") is Outcome.Success)
        assertEquals(0, server.uploads)
        delay(500)

        val film = container.database.mediaDao().insert(MediaEntity(type = "MOVIE", title = "Harbour Lights", addedAt = 1, lastModifiedAt = 1))
        container.watchRepository.setStatus(film, WatchStatus.PLAN_TO_WATCH)
        // The time is noted only after the server has everything.
        until { container.cloudRepository.state.value.lastSavedAt != null }
        assertTrue(server.bodies("title").any { "Harbour Lights" in it })

        server.online = false
        container.watchRepository.setStatus(film, WatchStatus.ON_HOLD)
        until { waiting().isNotEmpty() }
        assertEquals(NetworkType.CONNECTED, waiting().single().constraints.requiredNetworkType)
    }

    private fun waiting() = WorkManager.getInstance(application).getWorkInfosForUniqueWork("seenly_cloud").get()
        .filter { it.state == WorkInfo.State.ENQUEUED }

    private suspend fun until(done: () -> Boolean) = withTimeout(25_000) { while (!done()) delay(100) }
}
