package com.seenly.app.ui.account

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.cloud.PretendServer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.ui.TestPage
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The profile on the real page, with a pretend account server and a made-up series. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class ProfileTest {

    @get:Rule
    val compose = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val server = PretendServer()
    private val opened = mutableListOf<String>()
    private lateinit var container: AppContainer
    private lateinit var page: TestPage

    private fun open(cloud: String = "https://seenly.test") {
        application.getSharedPreferences("account", Context.MODE_PRIVATE).edit().clear().commit()
        container = AppContainer(application, httpClient = { OkHttpClient.Builder().addInterceptor(server).build() }, cloudUrl = cloud)
        runBlocking {
            val id = container.database.mediaDao().insert(MediaEntity(type = "ANIME_SERIES", title = "Harbour Lights", runtimeMinutes = 24, addedAt = 1, lastModifiedAt = 1))
            val season = container.database.seasonDao().insert(SeasonEntity(mediaId = id, number = 1, episodeCount = 3))
            val episodes = (1..3).map { container.database.episodeDao().insert(EpisodeEntity(mediaId = id, seasonId = season, number = it, runtimeMinutes = 24)) }
            container.watchRepository.markEpisodeWatched(episodes[0], LocalDate.now())
        }
        page = TestPage(compose, container)
        page.show {
            ProfileScreen(
                container = container,
                onBack = { opened += "back" },
                onOpenSettings = { opened += "settings" },
                onOpenBackup = { opened += "backup" },
                onOpenTracking = { opened += "tracking" },
                onOpenPcSync = { opened += "sync" },
                onOpenMedia = { opened += "title $it" },
            )
        }
    }

    @After
    fun close() = page.end()

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, WAIT)

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what and hasClickAction()).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun enter() {
        open()
        see(hasText("Keep your shelf safe"))
        compose.onNode(hasSetTextAction() and hasText("Name")).performScrollTo().performTextInput("Sam")
        compose.onNode(hasSetTextAction() and hasText("Password")).performScrollTo().performTextInput("made up for this test")
        tap(hasText("Create account"))
        see(hasText("Keep this recovery code"))
        tap(hasText("I have kept it"))
        see(hasText("sam"))
    }

    @Test
    fun `without a server there is still the shelf and the way to every other page`() {
        open(cloud = "")
        see(hasText("0.4") and hasText("hours"))
        for (name in listOf("Backup", "Play and track", "Sync with PC")) tap(hasText(name))
        compose.onNode(hasContentDescription("Settings")).performClick()
        assertEquals(listOf("backup", "tracking", "sync", "settings"), opened)
        compose.onNode(hasText("Keep your shelf safe")).assertDoesNotExist()
    }

    @Test
    fun `a browser is linked with the code it shows, and what it brings shows up at once`() {
        enter()
        tap(hasText("Link a browser"))
        see(hasText("Code from the browser"))

        server.watched += Triple(1L, "Harbour Lights", 2)
        compose.onNode(hasSetTextAction() and hasText("Eight-letter code")).performScrollTo().performTextInput("AAAA2345")
        tap(hasText("Link"))
        see(hasText("That code is not right", substring = true))
        compose.onNode(hasSetTextAction()).performScrollTo().performTextClearance()
        compose.onNode(hasSetTextAction()).performTextInput("ABCD2345")
        tap(hasText("Link"))
        see(hasText("Firefox (Windows) is linked"))
        see(hasText("Harbour Lights") and hasClickAction())
        see(hasText("pisode 2 · Seen", substring = true))
        tap(hasText("Harbour Lights"))
        assertEquals(listOf("title 1"), opened)

        tap(hasText("Done"))
        see(hasText("Firefox (Windows)"))
        tap(hasText("Unlink"))
        compose.waitUntilDoesNotExist(hasText("Firefox (Windows)"), WAIT)
        assertEquals(emptyList<Long>(), server.browsers)
    }

    @Test
    fun `back leaves the code, and signing out leaves the library`() {
        enter()
        tap(hasText("Link a browser"))
        see(hasText("Code from the browser"))
        compose.onNode(hasContentDescription("Back")).performClick()
        see(hasText("sam"))
        assertEquals(emptyList<String>(), opened)

        tap(hasText("Sign out"))
        see(hasText("Your library stays on this phone and in the account."))
        // In the question, not the line behind it.
        compose.onAllNodes(hasText("Sign out") and hasClickAction()).onLast().performClick()
        see(hasText("Keep your shelf safe"))
        assertEquals(1, runBlocking { container.libraryRepository.observeLibrary().first() }.size)
    }

    private companion object {
        const val WAIT = 15_000L
    }
}
