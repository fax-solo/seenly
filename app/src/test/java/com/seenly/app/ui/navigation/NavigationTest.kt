package com.seenly.app.ui.navigation

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.theme.SeenlyTheme
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

/** Getting from any page to any other with the bar at the bottom. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class NavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = AppContainer(
        ApplicationProvider.getApplicationContext(),
        httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
    )

    @Before
    fun open() {
        runBlocking {
            val id = container.database.mediaDao().insert(MediaEntity(type = "MOVIE", title = "Harbour Lights", addedAt = 1, lastModifiedAt = 1))
            container.watchRepository.setStatus(id, WatchStatus.PLAN_TO_WATCH)
        }
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }
    }

    @After
    fun close() = container.database.close()

    @Test
    fun `the bar is on every page and marks where it was opened from`() {
        tap(tab("Diary"))
        for (page in listOf("Calendar", "Lists", "Goals", "Reviews")) {
            tap(hasText(page) and hasClickAction())
            see(back)
            compose.onNode(tab("Diary")).assertIsDisplayed().assertIsSelected()
            tap(tab("Diary"))
            see(hasContentDescription("Profile"))
        }
        tap(hasText("Calendar") and hasClickAction())
        see(back)
        tap(tab("Now"))
        see(hasText("Planned"))
        compose.onNode(tab("Now")).assertIsSelected()
    }

    @Test
    fun `a tab opens where it was left, and tapping it again goes to its first page`() {
        tap(tab("Shelf"))
        tap(hasContentDescription("Harbour Lights", substring = true))
        see(back)
        tap(tab("Find"))
        compose.waitUntil(WAIT) { compose.onAllNodes(back).fetchSemanticsNodes().isEmpty() }
        tap(tab("Shelf"))
        see(back)
        compose.onNode(tab("Shelf")).assertIsSelected()
        tap(tab("Shelf"))
        see(hasContentDescription("Search your library"))
    }

    @Test
    fun `Now behaves like the other tabs`() {
        tap(hasText("Harbour Lights"))
        see(back)
        tap(tab("Shelf"))
        see(hasContentDescription("Search your library"))
        // Where it was left, then its first page.
        tap(tab("Now"))
        see(back)
        tap(tab("Now"))
        see(hasText("Planned"))
        // From its first page it opens there, and not on the tab that was open in between.
        tap(tab("Shelf"))
        see(hasContentDescription("Search your library"))
        tap(tab("Now"))
        see(hasText("Planned"))
        compose.onNode(tab("Now")).assertIsSelected()
        // The account is one tap away from the first page.
        tap(hasContentDescription("Profile"))
        see(back)
        compose.onNode(tab("Now")).assertIsSelected()
    }

    private val back = hasContentDescription("Back")

    private fun tab(name: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(name)

    private fun see(what: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(what, WAIT)

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().performClick()
        compose.waitForIdle()
    }

    private companion object {
        const val WAIT = 15_000L
    }
}
