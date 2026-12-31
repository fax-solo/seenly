package com.seenly.app.ui.player

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.provider.OpenableColumns
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.activity.ComponentActivity
import androidx.media3.ui.PlayerView
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.PretendVideoPlayer
import com.seenly.app.seedSeries
import com.seenly.app.tracking.Incoming
import com.seenly.app.tracking.ResumePoints
import com.seenly.app.tracking.VideoFile
import com.seenly.app.ui.navigation.SeenlyRoot
import com.seenly.app.ui.theme.SeenlyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.UnknownHostException
import java.time.Duration

/** Without a connection and without any permission: open a file, watch it, and it is seen. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w375dp-h812dp")
class PlayerTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val app: android.app.Application = ApplicationProvider.getApplicationContext()
    private val container = AppContainer(
        app,
        httpClient = { OkHttpClient.Builder().addInterceptor { throw UnknownHostException() }.build() },
        newPlayer = { PretendVideoPlayer(minutes = 25, speed = 50f) },
    )

    @After
    fun close() = container.database.close()

    @Test
    fun `a downloaded episode is counted while it plays, offline`() {
        val series = runBlocking { container.database.seedSeries("Dark") }
        Robolectric.buildContentProvider(Files::class.java).create(ProviderInfo().apply { authority = "files.test" })
        container.incoming.value = Incoming.read(Intent(Intent.ACTION_VIEW, Uri.parse("content://files.test/7%3A1")), null)
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }
        compose.waitUntilAtLeastOneExists(hasText("Dark"), WAIT)
        assertTrue("the bar at the bottom makes room", compose.onAllNodesWithText("Library").fetchSemanticsNodes().isEmpty())
        // Simulated Android's clock only moves when told to.
        compose.waitUntil(WAIT) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            runBlocking { container.database.watchEventDao().getAll().isNotEmpty() }
        }
        assertEquals(series.episodeIds[1], runBlocking { container.database.watchEventDao().getAll().single().episodeId })
        compose.waitUntilAtLeastOneExists(hasText("Seen", substring = true), WAIT)
        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Library"), WAIT)
    }

    @Test
    fun `the controls fade while it plays and stay while it is paused`() {
        Robolectric.buildContentProvider(Files::class.java).create(ProviderInfo().apply { authority = "files.test" })
        container.incoming.value = Incoming.Video(Uri.parse("content://files.test/7"))
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }
        val back = hasContentDescription("Back") and hasClickAction()
        compose.waitUntilAtLeastOneExists(back, WAIT)
        val screen = compose.runOnIdle { find(compose.activity.window.decorView)!! }
        repeat(12) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            compose.waitForIdle()
        }
        assertTrue(compose.onAllNodes(back).fetchSemanticsNodes().isEmpty())
        compose.runOnIdle { screen.performClick() }
        compose.waitUntilAtLeastOneExists(back, WAIT)
        compose.runOnIdle { screen.player!!.pause() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        compose.waitUntilAtLeastOneExists(back, WAIT)
    }

    private fun find(view: View): PlayerView? = view as? PlayerView
        ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(group.getChildAt(it)) } }

    @Test
    fun `a shared page opens the question and one tap marks it as seen`() {
        val series = runBlocking { container.database.seedSeries("Dark") }
        val share = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_SUBJECT, "Dark S1 E2 - Site").putExtra(Intent.EXTRA_TEXT, "https://site.example/x")
        container.incoming.value = Incoming.read(share, "org.mozilla.firefox")
        compose.setContent { SeenlyTheme(darkTheme = true) { SeenlyRoot(container) } }
        compose.waitUntilAtLeastOneExists(hasText("Mark as seen"), WAIT)
        val title = hasText("Dark") and hasClickAction() and !hasSetTextAction()
        compose.waitUntilAtLeastOneExists(title, WAIT)
        compose.onAllNodes(title).onFirst().performClick()
        compose.waitUntil(WAIT) { runBlocking { container.database.watchEventDao().getAll().isNotEmpty() } }
        assertEquals(series.episodeIds[1], runBlocking { container.database.watchEventDao().getAll().single().episodeId })
        assertTrue(runBlocking { container.trackingRepository.observeVideos().first().single().finished })
    }

    @Test
    fun `the app takes videos and shared pages, and cannot have notification access`() {
        val packages = app.packageManager
        fun takes(intent: Intent) = packages.queryIntentActivities(intent.setPackage(app.packageName), PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        assertTrue(takes(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://files.test/1"), "video/x-matroska")))
        assertTrue(takes(Intent(Intent.ACTION_SEND).setType("text/plain")))
        val services = packages.getPackageInfo(app.packageName, PackageManager.GET_SERVICES).services.orEmpty()
        assertTrue("Play Protect blocks a download that has this", services.none { it.permission?.contains("NOTIFICATION_LISTENER") == true })
        assertNull(Incoming.read(Intent(Intent.ACTION_VIEW, Uri.parse("https://site.example")), null))
        assertNull(Incoming.read(Intent(Intent.ACTION_MAIN), null))
        assertNotNull(Incoming.read(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "x"), null))
    }

    @Test
    fun `a file goes on where it was left, until it was finished`() {
        val points = ResumePoints(app)
        val file = VideoFile("Dark.S01E02.mkv", 7)
        points.save(file, 300_000, 1_500_000, now = 1)
        assertEquals(300_000, points.find(file))
        assertEquals(0, points.find(file.copy(size = 8)))
        repeat(120) { points.save(VideoFile("$it", 1), 20_000, 1_500_000, now = 2L + it) }
        assertEquals("the oldest go first", 0, points.find(file))
        assertEquals(20_000, points.find(VideoFile("119", 1)))
        points.save(VideoFile("119", 1), 1_450_000, 1_500_000, now = 200)
        assertEquals(0, points.find(VideoFile("119", 1)))
    }

    class Files : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, columns: Array<String>?, a: String?, b: Array<String>?, c: String?) =
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
                addRow(arrayOf<Any>("[Group] Dark.S01E02.1080p.mkv", 1234L))
            }
        override fun getType(uri: Uri) = "video/x-matroska"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, a: String?, b: Array<String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, a: String?, b: Array<String>?) = 0
    }

    private companion object {
        const val WAIT = 30_000L
    }
}
