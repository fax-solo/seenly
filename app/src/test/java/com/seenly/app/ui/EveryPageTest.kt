package com.seenly.app.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.navigation.SeenlyRoot
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Every page with 200 titles, names of all lengths and no internet: a screen reader finds a name
 * for each thing that can be tapped, and a finger finds it too.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp")
class EveryPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(
        ApplicationProvider.getApplicationContext(),
        httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
    )
    private val page = TestPage(compose, container)
    private val problems = sortedSetOf<String>()

    @After
    fun close() = page.end { setShelfAsList(false) }

    private fun open(large: Boolean) {
        runBlocking {
            val statuses = WatchStatus.entries
            repeat(TITLES) { n ->
                val name = when (n % 4) {
                    0 -> "Title $n"
                    1 -> "The Extraordinarily Long and Winding Journey of Title Number $n, Which Nobody Ever Finished"
                    2 -> "رحلة طويلة جدًا إلى آخر العالم $n"
                    else -> "Supercalifragilisticexpialidocious$n"
                }
                val series = n % 3 != 0
                val id = container.database.mediaDao().insert(
                    MediaEntity(
                        type = if (series) "TV_SERIES" else "MOVIE", title = name, runtimeMinutes = 40, personalRating = (n % 10 + 1).toDouble(),
                        review = "A thought about $n".takeIf { n < 5 }, addedAt = n + 1L, lastModifiedAt = n + 1L,
                    ),
                )
                if (series) {
                    val season = container.database.seasonDao().insert(SeasonEntity(mediaId = id, number = 1, episodeCount = 2))
                    val episodes = (1..2).map { container.database.episodeDao().insert(EpisodeEntity(mediaId = id, seasonId = season, number = it, runtimeMinutes = 40)) }
                    if (n < 40) container.watchRepository.markEpisodeWatched(episodes[0], LocalDate.now().minusDays(n % 9L))
                }
                if (!series || n >= 40) container.watchRepository.setStatus(id, statuses[n % statuses.size])
            }
        }
        page.show {
            if (large) {
                CompositionLocalProvider(
                    LocalDensity provides Density(LocalDensity.current.density, 1.5f),
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) { SeenlyRoot(container) }
            } else {
                SeenlyRoot(container)
            }
        }
    }

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, WAIT)

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().performClick()
        compose.waitForIdle()
    }

    private fun tab(name: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(name)

    /** Looks at everything on the screen. */
    private fun look(name: String) {
        compose.waitForIdle()
        val density = compose.density.density
        fun words(node: SemanticsNode): String {
            val own = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                listOfNotNull(node.config.getOrNull(SemanticsProperties.EditableText)?.text, node.config.getOrNull(SemanticsActions.OnClick)?.label)
            return own.joinToString(" ")
        }
        fun visit(node: SemanticsNode) {
            if (node.config.getOrNull(SemanticsActions.OnClick) != null) {
                val said = words(node)
                if (said.isBlank()) problems += "$name: something without a name at ${node.boundsInRoot}"
                val touch = node.touchBoundsInRoot
                // What is partly scrolled away is smaller; its full size counts.
                val height = maxOf(touch.height, node.size.height.toFloat()) / density
                val width = maxOf(touch.width, node.size.width.toFloat()) / density
                if (height < 43.5f || width < 43.5f) problems += "$name: “${said.take(40)}” is only ${width.toInt()} × ${height.toInt()}"
            }
            node.children.forEach(::visit)
        }
        compose.onAllNodes(isRoot()).fetchSemanticsNodes().forEach(::visit)
    }

    private fun toStart() = scroll(-10_000_000f)

    private fun toEnd() = scroll(10_000_000f)

    private fun scroll(by: Float) {
        val lists = compose.onAllNodes(hasScrollToIndexAction())
        if (lists.fetchSemanticsNodes().isEmpty()) return
        val list = lists.fetchSemanticsNodes().maxBy { it.size.height * it.size.width }
        compose.runOnUiThread { list.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, by) }
        compose.waitForIdle()
    }

    private fun everyPage() {
        see(hasText("Ready"))
        look("Now")
        toEnd()
        look("Now, the end")
        toStart()
        tap(hasText("Week"))
        look("Week")

        tap(tab("Shelf"))
        see(hasContentDescription("Title", substring = true))
        look("Shelf")
        tap(hasText("List") and hasClickAction())
        look("Shelf as a list")
        toEnd()
        look("Shelf as a list, the end")
        tap(hasClickAction() and hasText("Title", substring = true))
        see(back)
        look("Title")
        toEnd()
        look("Title, the end")

        tap(tab("Find"))
        see(hasText("Try again"))
        look("Find")

        tap(tab("Diary"))
        see(hasText("Last 7 days"))
        look("Diary")
        for (name in listOf("Calendar", "Lists", "Goals", "Reviews")) {
            compose.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText(name) and hasClickAction())
            tap(hasText(name) and hasClickAction())
            see(back)
            look(name)
            tap(back)
            see(hasScrollToIndexAction())
            toStart()
            see(hasContentDescription("Profile"))
        }
        toEnd()
        look("Diary, the end")
        toStart()
        tap(hasContentDescription("Profile"))
        see(back)
        look("Profile")
        for (name in listOf("Backup", "Play and track", "Sync with PC")) {
            compose.onNode(hasText(name) and hasClickAction()).performScrollTo().performClick()
            compose.waitForIdle()
            look(name)
            toEnd()
            look("$name, the end")
            tap(back)
            see(hasText("Sync with PC") and hasClickAction())
        }
        tap(hasContentDescription("Settings"))
        see(hasText("Appearance"))
        look("Settings")
        toEnd()
        look("Settings, the end")
        assertEquals("", problems.joinToString("\n"))
    }

    private val back = hasContentDescription("Back")

    @Test
    fun `200 titles`() {
        open(large = false)
        everyPage()
    }

    @Test
    fun `200 titles in large letters, from right to left`() {
        open(large = true)
        everyPage()
    }

    private companion object {
        const val TITLES = 200
        const val WAIT = 20_000L
    }
}
