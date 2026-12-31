package com.seenly.app.ui

import android.app.Application
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.navigation.SeenlyRoot
import com.seenly.app.ui.theme.SeenlyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What everyone does first, on the real screens. Only the internet is replaced. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class MainPathTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var container: AppContainer

    @Before
    fun open() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        container = AppContainer(application, httpClient = ::pretendInternet)
        compose.setContent {
            SeenlyTheme(darkTheme = true) { SeenlyRoot(container) }
        }
    }

    @After
    fun close() = container.database.close()

    @Test
    fun `search a series, add it, mark an episode as seen and undo`() {
        search("Harbour")
        tap(hasText("Harbour Lights"))
        // The search knows only the year; the details know the day. Specials are not counted.
        see(hasText("TV series · Mar 5, 2021"))
        see(hasText("2 episodes"))
        tap(hasText("Add to library"))

        tap(hasText("Seen episode 1"))
        see(hasText("Episodes marked as seen: 1"))
        assertEquals(1 to WatchStatus.WATCHING, progress())

        tap(hasText("Undo"))
        compose.waitUntil(WAIT) { progress().first == 0 }
        see(hasText("Seen episode 1"))
    }

    @Test
    fun `finishing every episode completes the series`() {
        search("Harbour")
        tap(hasText("Harbour Lights"))
        tap(hasText("Add to library"))
        repeat(2) { seen ->
            tap(hasText("Seen episode ${seen + 1}"))
            compose.waitUntil(WAIT) { progress().first == seen + 1 }
        }
        assertEquals(2 to WatchStatus.COMPLETED, progress())
    }

    private fun search(text: String) {
        tap(hasText("Find"))
        see(hasSetTextAction())
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNode(hasSetTextAction()).performImeAction()
    }

    private fun see(what: SemanticsMatcher) {
        try {
            compose.waitUntilAtLeastOneExists(what, WAIT)
        } catch (missing: ComposeTimeoutException) {
            throw AssertionError("${what.description} is not among:\n" + shown(), missing)
        }
    }

    private fun shown(): String = compose.onAllNodes(isRoot()).fetchSemanticsNodes().joinToString("\n") { root ->
        fun texts(node: SemanticsNode): List<String> =
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } +
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } +
                node.children.flatMap(::texts)
        texts(root).joinToString(" | ")
    }

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().performClick()
    }

    private fun progress(): Pair<Int, WatchStatus?> = runBlocking {
        container.libraryRepository.observeLibrary().first().single().let { it.episodesWatched to it.status }
    }

    private fun pretendInternet(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url
        val path = url.encodedPath
        val answer = when {
            url.host != "v3-cinemeta.strem.io" -> null
            path.startsWith("/catalog/series/top/search=") ->
                """{"metas":[{"id":"tt0000001","type":"series","name":"Harbour Lights","releaseInfo":"2021–"}]}"""
            path == "/meta/series/tt0000001.json" ->
                """
                {"meta":{"id":"tt0000001","type":"series","name":"Harbour Lights","released":"2021-03-05T00:00:00.000Z",
                "releaseInfo":"2021–","runtime":"45 min","videos":[
                {"name":"Behind the scenes","season":0,"number":1,"firstAired":"2021-03-01T00:00:00.000Z"},
                {"name":"Fog","season":1,"number":1,"firstAired":"2021-03-05T00:00:00.000Z"},
                {"name":"Tide","season":1,"number":2,"firstAired":"2021-03-12T00:00:00.000Z"}]}}
                """
            path.startsWith("/catalog/") -> """{"metas":[]}"""
            else -> null
        }
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(if (answer == null) 404 else 200)
            .message("pretend")
            .body(answer.orEmpty().toResponseBody("application/json".toMediaType()))
            .build()
    }.build()

    private companion object {
        const val WAIT = 15_000L
    }
}
