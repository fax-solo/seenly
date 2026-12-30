package com.seenly.app.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.TestSupport
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.data.backup.BackupRepositoryImpl
import com.seenly.app.data.repository.WatchRepositoryImpl
import com.seenly.app.domain.model.SyncedWatch
import com.seenly.app.seedMovie
import com.seenly.app.seedSeries
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PcSyncRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: SeenlyDatabase
    private lateinit var watch: WatchRepositoryImpl
    private var pc: Process? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = TestSupport.database(context)
        watch = WatchRepositoryImpl(db, TestSupport.clock, TestSupport.dispatchers)
    }

    @After
    fun tearDown() {
        pc?.destroy()
        db.close()
    }

    private fun repository(port: Int) = PcSyncRepositoryImpl(
        context,
        BackupRepositoryImpl(context, db, TestSupport.clock, TestSupport.dispatchers, "test"),
        watch,
        TestSupport.clock,
        TestSupport.dispatchers,
        PcSyncClient(port),
    )

    @Test
    fun `viewings from the PC follow the rules of ticking by hand`() = runBlocking {
        val series = db.seedSeries()
        val (one, two) = series.episodeIds
        watch.markEpisodeWatched(one)
        val now = TestSupport.clock.nowMillis()
        val hour = 3_600_000L
        fun seen(episode: Long, at: Long) =
            SyncedWatch(series.mediaId, episode, rewatch = false, played = true, at = at, localDate = "2026-05-20")

        // Ticked by hand an hour before the PC finished it: one viewing, not two.
        assertEquals(0, watch.recordSynced(listOf(seen(one, now + hour))).getOrNull())
        assertEquals("WATCHING", db.progressDao().get(series.mediaId)?.status)
        // Days later it is a rewatch.
        assertEquals(1, watch.recordSynced(listOf(seen(one, now + 72 * hour))).getOrNull())
        val batch = listOf(seen(two, now + 73 * hour))
        assertEquals(1, watch.recordSynced(batch).getOrNull())
        assertEquals(0, watch.recordSynced(batch).getOrNull())
        assertEquals("COMPLETED", db.progressDao().get(series.mediaId)?.status)
        assertEquals(
            listOf("FIRST_WATCH", "FIRST_WATCH", "REWATCH"),
            db.watchEventDao().allForMedia(series.mediaId).map { it.eventType }.sorted(),
        )

        val film = db.seedMovie()
        watch.recordSynced(listOf(SyncedWatch(film, null, rewatch = false, played = true, at = now, localDate = "2026-05-19")))
        val progress = db.progressDao().get(film)
        assertEquals("COMPLETED" to "2026-05-19", progress?.status to progress?.completionDate)
    }

    /** Runs the real PC server (web/) against the real phone code. */
    @Test
    fun `syncs with the PC app`() = runBlocking {
        val fixture = File("../web/test/sync-fixture.mjs")
        val port = ServerSocket(0).use { it.localPort }
        val process = runCatching {
            ProcessBuilder("node", fixture.path, port.toString()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        }.getOrNull()
        assumeTrue("needs Node.js and the web folder", fixture.exists() && process != null)
        pc = process
        val lines = process!!.inputStream.bufferedReader()
        fun tell(command: String): String {
            process.outputStream.apply { write("$command\n".toByteArray()); flush() }
            return lines.readLine()
        }
        val code = lines.readLine()
        val sync = repository(port)

        assertEquals(AppError.Invalid("sync_code_incomplete"), (sync.pair("abc", "127.0.0.1") as Outcome.Failure).error)
        assertEquals(
            AppError.Invalid("sync_wrong_code"),
            (sync.pair("WRON-GCOD-E000-0000", "127.0.0.1") as Outcome.Failure).error,
        )
        assertFalse(sync.state.value.paired)

        assertEquals(Outcome.Success(1), sync.pair(code.lowercase(), "127.0.0.1"))
        assertTrue(sync.state.value.paired)
        val media = db.mediaDao().getAll().single()
        assertEquals("TOUGEN ANKI", media.title)
        assertEquals("WATCHING", db.progressDao().get(media.id)?.status)
        assertEquals(Outcome.Success(0), sync.sync())

        tell("watch 2")
        assertEquals(Outcome.Success(1), sync.sync())
        assertEquals(1, db.mediaDao().getAll().size)

        // Removed on the phone stays removed, also after pairing again.
        val second = db.episodeDao().getAll().first { it.number == 2 && it.absoluteNumber == 2 }
        watch.markEpisodeUnwatched(second.id)
        sync.unpair()
        assertEquals(Outcome.Success(0), sync.pair(tell("pair"), "127.0.0.1"))
        assertEquals(1, db.watchEventDao().getAll().size)

        // More than one batch, and a film.
        tell("many")
        assertEquals(Outcome.Success(251), sync.sync())
        assertEquals("COMPLETED", db.mediaDao().getAll().first { it.type == "MOVIE" }.let { db.progressDao().get(it.id)?.status })

        process.destroy()
        process.waitFor()
        assertEquals(AppError.Invalid("sync_pc_not_found"), (sync.sync() as Outcome.Failure).error)
        assertTrue(sync.state.value.paired)
    }
}
