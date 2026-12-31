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
        tap(tab("You"))
        for (page in listOf("Calendar", "Lists", "Goals", "Reviews")) {
            tap(hasText(page) and hasClickAction())
            see(back)
            compose.onNode(tab("You")).assertIsDisplayed().assertIsSelected()
            tap(tab("You"))
            see(hasContentDescription("Settings"))
        }
        tap(hasText("Calendar") and hasClickAction())
        see(back)
        tap(tab("Home"))
        see(hasText("Planned"))
        compose.onNode(tab("Home")).assertIsSelected()
    }

    @Test
    fun `a tab opens where it was left, and tapping it again goes to its first page`() {
        tap(tab("Library"))
        tap(hasText("Harbour Lights"))
        see(back)
        tap(tab("Discover"))
        compose.waitUntil(WAIT) { compose.onAllNodes(back).fetchSemanticsNodes().isEmpty() }
        tap(tab("Library"))
        see(back)
        compose.onNode(tab("Library")).assertIsSelected()
        tap(tab("Library"))
        see(hasContentDescription("Search your library"))
    }

    @Test
    fun `Home behaves like the other tabs`() {
        tap(hasText("Harbour Lights"))
        see(back)
        tap(tab("Library"))
        see(hasContentDescription("Search your library"))
        // Where it was left, then its first page.
        tap(tab("Home"))
        see(back)
        tap(tab("Home"))
        see(hasText("seenly"))
        // From its first page it opens there, and not on the tab that was open in between.
        tap(tab("Library"))
        see(hasContentDescription("Search your library"))
        tap(tab("Home"))
        see(hasText("seenly"))
        compose.onNode(tab("Home")).assertIsSelected()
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
