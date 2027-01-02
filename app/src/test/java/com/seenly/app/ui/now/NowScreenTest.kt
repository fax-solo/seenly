package com.seenly.app.ui.now

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.ui.navigation.SeenlyRoot
import com.seenly.app.ui.theme.SeenlyTheme
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.flow.first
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

/** The first page: what is ready, marking it in one tap, and the week. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class NowScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(
        ApplicationProvider.getApplicationContext(),
        httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
    )

    @After
    fun close() = container.database.close()

    /** A show of which the first episode was seen some days ago. */
    private fun show(title: String, episodes: Int, seenDaysAgo: Long, nextAirs: LocalDate? = null): Long = runBlocking {
        val id = container.database.mediaDao().insert(MediaEntity(type = "TV_SERIES", title = title, addedAt = 1, lastModifiedAt = 1))
        val season = container.database.seasonDao().insert(SeasonEntity(mediaId = id, number = 1, episodeCount = episodes))
        (1..episodes).map { number ->
            val airs = nextAirs?.takeIf { number > 1 }?.plusWeeks(number - 2L)
            container.database.episodeDao().insert(EpisodeEntity(mediaId = id, seasonId = season, number = number, airDate = airs?.toString()))
        }.first().let { container.watchRepository.markEpisodeWatched(it, LocalDate.now().minusDays(seenDaysAgo)) }
        id
    }

    private fun open() = compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }

    private fun see(what: SemanticsMatcher) = try {
        compose.waitUntilAtLeastOneExists(what, 15_000)
    } catch (missing: ComposeTimeoutException) {
        fun texts(node: SemanticsNode): List<String> =
            node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } + node.children.flatMap(::texts)
        throw AssertionError("${what.description} is not among: " + texts(compose.onRoot().fetchSemanticsNode()), missing)
    }

    private fun seen(id: Long) = runBlocking { container.libraryRepository.observeLibrary().first().single { it.media.id == id }.episodesWatched }

    private fun top(title: String) = compose.onNode(hasText(title)).getUnclippedBoundsInRoot().top

    @Test
    fun `one tap marks the next episode, the show stays where it is, and undo takes it back`() {
        show("Harbour Lights", 6, seenDaysAgo = 1)
        val second = show("Blue Box", 6, seenDaysAgo = 5)
        open()
        see(hasText("2 ready to watch"))
        see(hasText("Season 1, 5 left"))
        assertTrue(top("Harbour Lights") < top("Blue Box"))

        // Two quick taps are one mark.
        compose.onNode(hasContentDescription("Mark episode 2 of Blue Box as seen")).performTouchInput { doubleClick() }
        see(hasText("Season 1, 4 left"))
        see(hasContentDescription("Mark episode 3 of Blue Box as seen"))
        assertEquals(2, seen(second))
        assertTrue(top("Harbour Lights") < top("Blue Box"))

        compose.onNode(hasText("Undo")).performClick()
        compose.waitUntil(15_000) { seen(second) == 1 }
        see(hasContentDescription("Mark episode 2 of Blue Box as seen"))
    }

    @Test
    fun `a screen reader can press the mark button`() {
        val id = show("Harbour Lights", 6, seenDaysAgo = 1)
        open()
        val button = hasContentDescription("Mark episode 2 of Harbour Lights as seen")
        see(button)
        compose.onNode(button).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(15_000) { seen(id) == 2 }
    }

    @Test
    fun `a show that waits for its next episode is under Coming and in the week`() {
        show("Harbour Lights", 3, seenDaysAgo = 1, nextAirs = LocalDate.now().plusDays(1))
        open()
        see(hasText("Coming"))
        see(hasText("Tomorrow"))
        see(hasText("You have seen everything that is out. What comes next is below."))
        compose.onNode(hasText("Week")).performClick()
        see(hasText("Your week"))
        see(hasText("S1 E2"))
        compose.onNode(hasText("Nothing today")).assertIsDisplayed()
    }

    @Test
    fun `an empty library says how to begin`() {
        open()
        see(hasText("Your library is empty"))
        compose.onNode(hasText("Browse titles")).performClick()
        see(hasText("Search films, series, anime"))
    }

    @Test
    fun `dropping a show removes it from ready to watch and puts it under Dropped`() {
        show("Harbour Lights", 6, seenDaysAgo = 1)
        open()
        see(hasText("1 ready to watch"))
        compose.onNode(hasText("Drop")).performClick()
        see(hasText("Dropped"))
        see(hasText("Harbour Lights"))
        compose.waitUntilDoesNotExist(hasText("1 ready to watch"), 15_000)

        compose.onNode(hasText("Undo")).performClick()
        see(hasText("1 ready to watch"))
    }
}
