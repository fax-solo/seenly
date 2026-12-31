package com.seenly.app.ui.details

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.core.common.getOrNull
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.WatchEvent
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.ui.navigation.SeenlyRoot
import com.seenly.app.ui.theme.SeenlyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException
import java.time.LocalDate

/** The title page and Discover on the real screens, with a made-up internet that can be cut off. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w375dp-h812dp")
class TitlePageTest {

    @get:Rule
    val compose = createComposeRule()

    @Volatile
    private var online = true
    private val container = AppContainer(ApplicationProvider.getApplicationContext(), httpClient = ::pretendInternet)

    @After
    fun close() = container.database.close()

    private fun openApp() = compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }

    private fun openTitle(): Long {
        val id = runBlocking { container.catalogRepository.importTitle(ProviderId.CINEMETA, "series/tt0000001").getOrNull()!! }
        openApp()
        tap(hasText("Library"))
        tap(hasText("Harbour Lights"))
        return id
    }

    @Test
    fun `episodes show names and dates, and the circle marks up to one`() {
        openTitle()
        scrollTo(hasText("2 · Tide"))
        see(hasText("Mar 12, 2021", substring = true))
        tap(hasContentDescription("Episode 2 · Tide"))
        compose.waitUntil(WAIT) { seen() == 2 }
        see(hasText("2 of 3 seen"))
        // The message with Undo lies over the last rows for a few seconds.
        compose.waitUntil(WAIT) { compose.onAllNodes(hasText("Undo")).fetchSemanticsNodes().isEmpty() }

        // Tapping the seen circle only offers to take it back.
        tap(hasContentDescription("Episode 2 · Tide"))
        see(hasText("Mark as not seen", ignoreCase = true) or hasText("Watch again"))
        assertEquals(2, seen())
    }

    @Test
    fun `the choice for squares is remembered`() {
        openTitle()
        scrollTo(hasContentDescription("Show as squares"))
        tap(hasContentDescription("Show as squares"))
        see(hasContentDescription("Show as a list"))
        assertTrue(runBlocking { container.settingsRepository.current().episodeSquares })
        for (row in listOf("1 · Fog", "2 · Tide")) assertEquals(0, compose.onAllNodes(hasText(row)).fetchSemanticsNodes().size)
        tap(hasContentDescription("Show as a list"))
        scrollTo(hasText("1 · Fog"))
        scrollTo(hasText("2 · Tide"))
    }

    @Test
    fun `deleting a viewing is behind a menu`() {
        val id = openTitle()
        runBlocking {
            val first = container.libraryRepository.observeEpisodes(id).first().first { it.title == "Fog" }
            container.watchRepository.markEpisodesWatched(id, listOf(first.id))
        }
        tap(tab("Activity"))
        scrollTo(hasText("1 viewing", substring = true))
        compose.onAllNodes(hasText("Delete")).fetchSemanticsNodes().let { assertEquals(0, it.size) }
        val more = hasContentDescription("More")
        page().performScrollToNode(hasText("First watch", substring = true))
        compose.onAllNodes(more).fetchSemanticsNodes().let { assertEquals("the page's own menu and the row's", 2, it.size) }
        compose.onAllNodes(more).fetchSemanticsNodes().maxBy { it.positionInRoot.y }.let { lowest ->
            compose.onNode(SemanticsMatcher("the row's menu") { it.id == lowest.id }).performClick()
        }
        tap(hasText("Delete"))
        see(hasText("Cancel"))
        compose.onAllNodes(hasText("Delete")).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        assertEquals("nothing is gone before the question is answered", 1, seen())
    }


    @Test
    fun `a series opens on its episodes, a film on what it is about`() {
        val id = openTitle()
        for ((name, content) in listOf("About" to "Metadata source", "Activity" to "Your review", "Episodes" to "0 of 3 seen")) {
            tap(tab(name))
            see(tab(name) and isSelected())
            scrollTo(hasText(content, substring = true))
        }
        runBlocking { container.database.mediaDao().run { update(getById(id)!!.copy(type = "MOVIE")) } }
        compose.waitUntil(WAIT) { compose.onAllNodes(tab("Episodes")).fetchSemanticsNodes().isEmpty() }
        see(tab("About") and isSelected())
    }

    @Test
    fun `status and favourite are one tap away`() {
        val id = openTitle()
        val favorite = hasText("Favorite") and hasClickAction()
        tap(favorite)
        see(favorite and isSelected())
        tap(hasContentDescription("Change status"))
        tap(hasText("On hold"))
        compose.waitUntil(WAIT) {
            runBlocking { container.libraryRepository.observeLibrary().first().single { it.media.id == id }.status } == WatchStatus.ON_HOLD
        }
    }

    @Test
    fun `offline Discover says so once, and tries again`() {
        online = false
        openApp()
        tap(hasText("Discover"))
        see(hasText("No internet connection"))
        online = true
        tap(hasText("Try again"))
        see(hasText("Lantern Street"))
    }

    @Test
    fun `a real episode date replaces a guess`() {
        val id = runBlocking { container.catalogRepository.importTitle(ProviderId.ANILIST, "900").getOrNull()!! }
        // The names and dates of episodes arrive shortly after the title itself.
        val episodes = runBlocking {
            withTimeout(WAIT) { container.libraryRepository.observeEpisodes(id).first { all -> all.any { it.title == "Two" } } }
        }
        val dates = episodes.map { it.airDate }
        assertEquals(listOf(LocalDate.of(2023, 9, 29), LocalDate.of(2023, 9, 29), LocalDate.of(2023, 10, 13)), dates)
    }

    @Test
    fun `history is grouped by season, newest first`() {
        fun episode(id: Long, season: Long) = Episode(id = id, mediaId = 1, seasonId = season, number = id.toInt())
        fun event(id: Long, episode: Long?, day: Int) = WatchEvent(
            id = id, mediaId = 1, episodeId = episode, eventType = EventType.entries.first(), startedAt = id, completedAt = id,
            localDate = LocalDate.of(2026, 1, day),
        )
        val episodes = listOf(episode(1, 10), episode(2, 10), episode(3, 20)).associateBy { it.id }
        val groups = groupHistory(listOf(event(1, 1, 1), event(2, 2, 2), event(3, 3, 5), event(4, null, 3)), episodes)
        assertEquals(listOf(20L, WHOLE_TITLE, 10L), groups.map { it.seasonId })
        assertEquals(listOf(2L, 1L), groups.last().events.map { it.id })
        assertEquals(3, openGroups(null, groups).size)
        assertEquals(emptyList<Long>(), openGroups(null, listOf(HistoryGroup(10, List(9) { event(it.toLong(), 1, 1) }))))
    }

    @Test
    fun `Episode 3 is not a name`() {
        fun named(title: String?) = Episode(id = 1, mediaId = 1, seasonId = 1, number = 3, title = title).ownTitle
        listOf(null, " ", "Episode 3", "episode 3 ", "Ep. 3", "الحلقة 3").forEach { assertEquals(null, named(it)) }
        listOf("Fog", "Episode 3: Fog", "Episode of Fog").forEach { assertEquals(it, named(it)) }
    }

    @Test
    fun `a long season opens around the next episode`() {
        val season = (1L..100L).map { Episode(id = it, mediaId = 1, seasonId = 1, number = it.toInt(), watched = it <= 50) }
        assertEquals((50L..59L).toList(), season.aroundNext(columns = 1, rows = 10, longerThan = 15).map { it.id })
        assertEquals(12, season.take(12).aroundNext(columns = 1, rows = 10, longerThan = 15).size)
        val finished = season.map { it.copy(watched = true) }
        assertTrue(finished.aroundNext(columns = 1, rows = 10, longerThan = 15).isNotEmpty())
    }

    private fun tab(name: String) = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and hasText(name)

    private fun seen() = runBlocking { container.libraryRepository.observeLibrary().first().single().episodesWatched }
    private fun see(what: SemanticsMatcher) = try {
        compose.waitUntilAtLeastOneExists(what, WAIT)
    } catch (missing: ComposeTimeoutException) {
        throw AssertionError("${what.description} is not among: " + shown(), missing)
    }

    private fun shown(): String = compose.onAllNodes(isRoot()).fetchSemanticsNodes().joinToString(" || ") { root ->
        fun texts(node: SemanticsNode): List<String> =
            node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } +
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text } + node.children.flatMap(::texts)
        texts(root).joinToString(" | ")
    }

    private fun tap(what: SemanticsMatcher) {
        see(what)
        compose.onAllNodes(what).onFirst().assertIsDisplayed().performClick()
    }

    /** The page itself: the tallest thing that scrolls. */
    private fun page() = compose.onAllNodes(hasScrollToNodeAction()).fetchSemanticsNodes().maxBy { it.size.height }
        .let { tallest -> compose.onNode(SemanticsMatcher("the page") { it.id == tallest.id }) }

    private fun scrollTo(what: SemanticsMatcher) {
        see(hasText("Mark as seen"))
        compose.waitUntil(WAIT) { runCatching { page().performScrollToNode(what) }.isSuccess }
    }

    private fun pretendInternet(): OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
        if (!online) throw UnknownHostException("made-up")
        val url = chain.request().url
        val answer = when {
            url.host == "graphql.anilist.co" -> """
                {"data":{"Media":{"id":900,"title":{"english":"Lantern Street"},"format":"TV","episodes":3,"startDate":{"year":2023,"month":9,"day":29}}}}"""
            url.host != "v3-cinemeta.strem.io" -> null
            url.encodedPath == "/meta/series/tt0000002.json" -> """
                {"meta":{"id":"tt0000002","type":"series","name":"Lantern Street","videos":[
                {"name":"One","season":1,"number":1,"firstAired":"2023-09-29T00:00:00.000Z"},
                {"name":"Two","season":1,"number":2,"firstAired":"2023-09-29T00:00:00.000Z"}]}}"""
            url.encodedPath == "/meta/series/tt0000001.json" -> """
                {"meta":{"id":"tt0000001","type":"series","name":"Harbour Lights","releaseInfo":"2021–","runtime":"45 min","videos":[
                {"name":"Fog","season":1,"number":1,"firstAired":"2021-03-05T00:00:00.000Z"},
                {"name":"Tide","season":1,"number":2,"firstAired":"2021-03-12T00:00:00.000Z"},
                {"name":"Salt","season":1,"number":3,"firstAired":"2021-03-19T00:00:00.000Z"}]}}"""
            url.encodedPath.startsWith("/catalog/") ->
                """{"metas":[{"id":"tt0000002","type":"series","name":"Lantern Street","releaseInfo":"2023–"}]}"""
            else -> null
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(if (answer == null) 404 else 200).message("")
            .body(answer.orEmpty().toResponseBody("application/json".toMediaType())).build()
    }.build()

    private companion object {
        const val WAIT = 15_000L
    }
}
