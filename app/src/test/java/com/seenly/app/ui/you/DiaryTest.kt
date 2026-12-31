package com.seenly.app.ui.you

import android.app.Application
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.ui.TestPage
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Diary on the real page: a made-up series, two episodes today and one ten days ago. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class DiaryTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(ApplicationProvider.getApplicationContext())
    private val page = TestPage(compose, container)
    private val opened = mutableListOf<String>()

    @Before
    fun open() {
        runBlocking {
            val id = container.database.mediaDao().insert(
                MediaEntity(type = "TV_SERIES", title = "Harbour Lights", review = "Quiet and good", runtimeMinutes = 45, addedAt = 1, lastModifiedAt = 1),
            )
            val season = container.database.seasonDao().insert(SeasonEntity(mediaId = id, number = 1, episodeCount = 3))
            val episodes = (1..3).map { container.database.episodeDao().insert(EpisodeEntity(mediaId = id, seasonId = season, number = it, runtimeMinutes = 45)) }
            container.watchRepository.markEpisodeWatched(episodes[0], LocalDate.now().minusDays(10))
            container.watchRepository.markEpisodeWatched(episodes[1], LocalDate.now())
            container.watchRepository.markEpisodeWatched(episodes[2], LocalDate.now())
        }
        page.show {
            YouScreen(
                container = container,
                onOpenMedia = { opened += "title $it" },
                onOpenProfile = { opened += "profile" },
                onOpenLists = { opened += "lists" },
                onOpenCalendar = { opened += "calendar" },
                onOpenGoals = { opened += "goals" },
                onOpenReviews = { opened += "reviews" },
            )
        }
    }

    @After
    fun close() = page.end()

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, WAIT)

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `a day shows its titles once, with the time they took`() {
        tap(hasContentDescription("Harbour Lights, 2 episodes, 1.5 h"))
        assertEquals(listOf("title 1"), opened)
        compose.onNode(hasContentDescription("Later")).assert(isEnabled().not())
        tap(hasContentDescription("Earlier"))
        see(hasContentDescription("Harbour Lights, 1 episode, 0.8 h"))
        compose.waitUntilDoesNotExist(hasText("Last 7 days"), WAIT)
        // There is nothing before the first episode.
        compose.onNode(hasContentDescription("Earlier")).assert(isEnabled().not())
        tap(hasContentDescription("Later"))
        see(hasText("Last 7 days"))
    }

    @Test
    fun `the boxes know what is on their pages`() {
        see(hasText("1 written"))
        see(hasText("None yet"))
        for (name in listOf("Calendar", "Lists", "Goals", "Reviews")) tap(hasText(name) and hasClickAction())
        tap(hasContentDescription("Profile"))
        assertEquals(listOf("calendar", "lists", "goals", "reviews", "profile"), opened)
    }

    private companion object {
        const val WAIT = 15_000L
    }
}
