package com.seenly.app.ui.navigation

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.ui.theme.SeenlyTheme
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

/** The version that installs on every phone has no notification access, so it offers no tracking. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class VersionsTest {

    @get:Rule
    val compose = createComposeRule()

    private var container: AppContainer? = null

    @After
    fun close() {
        container?.database?.close()
    }

    @Test
    fun `with tracking, You links to it`() = assertEquals(1, trackingLinks(canTrack = true))

    @Test
    fun `without tracking, You does not mention it`() = assertEquals(0, trackingLinks(canTrack = false))

    private fun trackingLinks(canTrack: Boolean): Int {
        val opened = AppContainer(
            ApplicationProvider.getApplicationContext(),
            httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
            canTrack = canTrack,
        ).also { container = it }
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(opened) } }
        val you = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("You")
        compose.waitUntilAtLeastOneExists(you, 15_000)
        compose.onNode(you).performClick()
        val backup = hasText("Backup", substring = true) and hasClickAction()
        val page = hasScrollToNodeAction()
        compose.waitUntilAtLeastOneExists(page, 15_000)
        compose.onAllNodes(page).onFirst().performScrollToNode(backup)
        return compose.onAllNodesWithText("Tracking").fetchSemanticsNodes().size
    }
}
