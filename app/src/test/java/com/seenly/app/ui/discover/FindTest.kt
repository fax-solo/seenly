package com.seenly.app.ui.discover

import android.app.Application
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.TestPage
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Find on the real page, with a made-up catalogue. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class FindTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(ApplicationProvider.getApplicationContext(), httpClient = ::pretendInternet)
    private var opened = 0L
    private var byHand = 0

    private val page = TestPage(compose, container)

    @After
    fun close() = page.end {
        setRecentSearches(emptyList())
        setDeckDismissedCandidates(emptySet())
    }

    private fun open() = page.show { DiscoverScreen(container, { opened = it }, {}, { byHand++ }) }

    private fun until(isSo: () -> Boolean) = page.until(isSo)

    private fun library(): List<LibraryEntry> = runBlocking { container.libraryRepository.observeLibrary().first() }

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, WAIT)

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().performClick()
    }

    private fun recent() = runBlocking { container.settingsRepository.current().recentSearches }

    @Test
    fun `a suggestion fits the time, another one comes, and it can be planned`() {
        open()
        tap(hasText("A film"))
        see(hasText("Night Ferry"))
        tap(hasText("Another one"))
        see(hasText("Paper Moon"))
        tap(hasText("1 hour"))
        see(hasText("Lantern Street"))
        tap(hasText("Plan it"))
        until { library().size == 1 }
        assertEquals("Lantern Street" to WatchStatus.PLAN_TO_WATCH, library().single().let { it.media.title to it.status })
        // It was the only one of that length.
        see(hasText("Nothing of that length right now. Try another one."))
    }

    @Test
    fun `full screen offers more, and what is not for me does not come back`() {
        open()
        tap(hasText("A film"))
        tap(hasContentDescription("See Night Ferry full screen"))
        tap(hasText("Not for me"))
        see(hasContentDescription("Close"))
        until { runBlocking { container.settingsRepository.current().deckDismissedCandidates.size == 1 } }
        tap(hasContentDescription("Close"))
        compose.waitUntilDoesNotExist(hasContentDescription("Close"), WAIT)
        see(hasText("Paper Moon"))
        compose.waitUntilDoesNotExist(hasContentDescription("See Night Ferry full screen"), WAIT)
    }

    @Test
    fun `my own title comes first and is marked right there`() {
        val id = runBlocking {
            val id = container.database.mediaDao().insert(MediaEntity(type = "TV_SERIES", title = "Night Harbour", addedAt = 1, lastModifiedAt = 1))
            val season = container.database.seasonDao().insert(SeasonEntity(mediaId = id, number = 1, episodeCount = 3))
            val first = (1..3).map { container.database.episodeDao().insert(EpisodeEntity(mediaId = id, seasonId = season, number = it)) }.first()
            container.watchRepository.markEpisodeWatched(first, LocalDate.now())
            id
        }
        open()
        see(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput("night")
        see(hasText("Yours"))
        tap(hasContentDescription("Mark episode 2 of Night Harbour as seen"))
        until { library().single().episodesWatched == 2 }
        tap(hasText("Undo"))
        until { library().single().episodesWatched == 1 }

        // The catalogue's own answer is below it, without pressing search.
        see(hasText("Night Ferry"))
        tap(hasText("Night Harbour"))
        assertEquals(id, opened)
        until { recent() == listOf("night") }
        compose.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Not there? Add it by hand"))
        tap(hasText("Not there? Add it by hand"))
        assertEquals(1, byHand)
    }

    @Test
    fun `the last searches are there to use again, or to clear`() {
        open()
        see(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput("ferry")
        compose.onNode(hasSetTextAction()).performImeAction()
        see(hasText("Night Ferry"))
        compose.onNode(hasSetTextAction()).performTextClearance()
        tap(hasText("ferry"))
        see(hasText("Results"))
        compose.onNode(hasSetTextAction()).performTextClearance()
        tap(hasText("Clear"))
        compose.waitUntilDoesNotExist(hasText("ferry"), WAIT)
        assertEquals(emptyList<String>(), recent())
    }

    private fun pretendInternet(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val path = url.encodedPath
        val films = """{"id":"tt0000011","type":"movie","name":"Night Ferry","releaseInfo":"2020"},{"id":"tt0000012","type":"movie","name":"Paper Moon","releaseInfo":"2019"}"""
        val answer = when {
            url.host != "v3-cinemeta.strem.io" -> null
            path.startsWith("/catalog/movie/top/search=") -> """{"metas":[{"id":"tt0000011","type":"movie","name":"Night Ferry","releaseInfo":"2020"}]}"""
            path.startsWith("/catalog/series/top/search=") -> """{"metas":[]}"""
            path.startsWith("/catalog/movie/") -> """{"metas":[$films]}"""
            path.startsWith("/catalog/series/") -> """{"metas":[{"id":"tt0000002","type":"series","name":"Lantern Street","releaseInfo":"2023–"}]}"""
            path == "/meta/series/tt0000002.json" -> """
                {"meta":{"id":"tt0000002","type":"series","name":"Lantern Street","videos":[
                {"name":"One","season":1,"number":1,"firstAired":"2023-09-29T00:00:00.000Z"}]}}"""
            else -> null
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (answer == null) 404 else 200).message("pretend")
            .body(answer.orEmpty().toResponseBody("application/json".toMediaType())).build()
    }.build()

    private companion object {
        const val WAIT = 15_000L
    }
}
