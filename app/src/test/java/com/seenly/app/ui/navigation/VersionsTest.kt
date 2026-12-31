package com.seenly.app.ui.navigation

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.ui.theme.SeenlyTheme
import java.net.UnknownHostException
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Following other apps needs notification access, which only an own build can have. */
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
    fun `the released app plays files and asks for no access`() {
        open(canTrack = false)
        compose.onNode(hasText("Open a video") and hasClickAction()).assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithText("Allow access").fetchSemanticsNodes().size)
    }

    @Test
    fun `a build that follows other apps asks for access on the same page`() {
        open(canTrack = true)
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("Allow access"))
    }

    private fun open(canTrack: Boolean) {
        val opened = AppContainer(
            ApplicationProvider.getApplicationContext(),
            httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
            canTrack = canTrack,
        ).also { container = it }
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(opened) } }
        val you = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText("Diary")
        compose.waitUntilAtLeastOneExists(you, 15_000)
        compose.onNode(you).performClick()
        val profile = hasContentDescription("Profile") and hasClickAction()
        compose.waitUntilAtLeastOneExists(profile, 15_000)
        compose.onNode(profile).performClick()
        val link = hasText("Play and track") and hasClickAction()
        compose.waitUntilAtLeastOneExists(link, 15_000)
        compose.onNode(link).performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Open a video"), 15_000)
    }
}
