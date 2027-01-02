package com.seenly.app.ui.library

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.theme.SeenlyTheme
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Shelf: how tapes stand, and the page with its two views and its filters. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class ShelfTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(
        ApplicationProvider.getApplicationContext(),
        httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
    )

    @After
    fun close() {
        // Settings are shared by every test in the same process.
        runBlocking { container.settingsRepository.setShelfAsList(false) }
        container.database.close()
    }

    private fun add(type: String, title: String, seen: Boolean = false): Long = runBlocking {
        val id = container.database.mediaDao().insert(MediaEntity(type = type, title = title, addedAt = 1, lastModifiedAt = 1))
        if (seen) container.watchRepository.markMovieWatched(id, LocalDate.now())
        id
    }

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, 15_000)

    @Test
    fun `tapes fill a line and go on in the next one`() {
        assertEquals(listOf(listOf(100, 100), listOf(100)), shelfLines(listOf(100, 100, 100), 300, 3) { it })
        assertEquals(listOf(listOf(100, 97, 97)), shelfLines(listOf(100, 97, 97), 300, 3) { it })
        // A tape that is wider than the shelf still gets a line of its own.
        assertEquals(listOf(listOf(400), listOf(50)), shelfLines(listOf(400, 50), 300, 3) { it })
        assertEquals(emptyList<List<Int>>(), shelfLines(emptyList<Int>(), 300, 3) { it })
        assertEquals(200, shelfLines(List(200) { 60 }, 340, 3) { it }.sumOf { it.size })
    }

    @Test
    fun `more hours make a thicker tape, within limits`() {
        fun wide(type: MediaType, episodes: Int) =
            tapeWidth(LibraryEntry(Media(id = 1, type = type, title = "A"), WatchStatus.WATCHING, episodesTotal = episodes))
        assertTrue(wide(MediaType.MOVIE, 0) in 46..52)
        assertTrue(wide(MediaType.ANIME_SERIES, 12) < wide(MediaType.ANIME_SERIES, 60))
        assertEquals(84, wide(MediaType.ANIME_SERIES, 1000))
    }

    @Test
    fun `tapes and the list hold the same titles, and the choice is kept`() {
        add("MOVIE", "Arrival", seen = true)
        add("MOVIE", "Dune")
        var opened = 0L
        val last = add("TV_SERIES", "A very long name of a series that goes on and on")
        compose.setContent { SeenlyTheme(darkTheme = true) { LibraryScreen(container, { opened = it }, {}, {}) } }
        see(hasText("Planned"))
        see(hasText("Completed"))
        see(hasContentDescription("Arrival", substring = true))
        compose.onNode(hasContentDescription("A very long name", substring = true))
            .performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(last, opened)

        compose.onNode(hasText("List")).performClick()
        see(hasText("Arrival"))
        see(hasText("Dune"))
        compose.waitUntil(15_000) { runBlocking { container.settingsRepository.current().shelfAsList == true } }
    }

    @Test
    fun `a filter leaves the other titles out until it is cleared`() {
        add("MOVIE", "Dune")
        add("TV_SERIES", "Dark")
        compose.setContent { SeenlyTheme(darkTheme = true) { LibraryScreen(container, {}, {}, {}) } }
        see(hasContentDescription("Dark", substring = true))
        compose.onNode(hasContentDescription("Filter", substring = true)).performClick()
        see(hasText("Show 2 titles"))
        compose.onNode(hasText("Films")).performScrollTo().performClick()
        see(hasText("Show 1 title"))
        compose.onNode(hasText("Show 1 title")).performClick()
        compose.waitUntilDoesNotExist(hasContentDescription("Dark", substring = true), 15_000)
        compose.onNode(hasText("Clear filters")).performClick()
        see(hasContentDescription("Dark", substring = true))
    }

    @Test
    fun `see all expands a horizontal category and shows dropped titles`() {
        val dropped = add("TV_SERIES", "Forgotten Show")
        runBlocking { container.watchRepository.setStatus(dropped, WatchStatus.DROPPED) }
        add("MOVIE", "Arrival", seen = true)
        compose.setContent { SeenlyTheme(darkTheme = true) { LibraryScreen(container, {}, {}, {}) } }
        see(hasText("Dropped"))
        see(hasText("See all"))
        compose.onAllNodes(hasText("See all"))[0].performClick()
        see(hasText("Clear filters"))
        compose.onNode(hasText("Clear filters")).performClick()
        see(hasText("Dropped"))
    }
}
