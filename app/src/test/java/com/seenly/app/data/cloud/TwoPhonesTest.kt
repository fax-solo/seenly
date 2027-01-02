package com.seenly.app.data.cloud

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.TestSupport
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.FixedAppClock
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.data.backup.BackupRepositoryImpl
import com.seenly.app.data.local.entity.ProviderIdEntity
import com.seenly.app.data.local.entity.TitleAliasEntity
import com.seenly.app.data.repository.GoalsRepositoryImpl
import com.seenly.app.data.repository.LibraryRepositoryImpl
import com.seenly.app.data.repository.ListsRepositoryImpl
import com.seenly.app.data.repository.WatchRepositoryImpl
import com.seenly.app.domain.model.BrowserWatch
import com.seenly.app.domain.model.GoalMetric
import com.seenly.app.domain.model.GoalType
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.repository.ImportMode
import com.seenly.app.domain.repository.LinkedBrowser
import com.seenly.app.seedMovie
import com.seenly.app.seedSeries
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

/** Two phones with one account, each with its own library. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TwoPhonesTest {

    private val server = PretendServer()
    private val http = OkHttpClient.Builder().addInterceptor(server).build()
    private val clock = FixedAppClock(Instant.parse("2026-05-20T12:00:00Z").toEpochMilli(), ZoneOffset.UTC)
    private val a = Phone("a")
    private val b = Phone("b")

    private inner class Phone(label: String) {
        private val context: Context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String?, mode: Int) = super.getSharedPreferences("$label-$name", mode)
        }
        val db: SeenlyDatabase = TestSupport.database(context)
        val backup = BackupRepositoryImpl(context, db, clock, TestSupport.dispatchers, "test")
        val watch = WatchRepositoryImpl(db, clock, TestSupport.dispatchers)
        val library = LibraryRepositoryImpl(db, clock, TestSupport.dispatchers)
        val lists = ListsRepositoryImpl(db, clock, TestSupport.dispatchers)
        val goals = GoalsRepositoryImpl(db, clock, TestSupport.dispatchers)
        val cloud = CloudRepositoryImpl(
            context, CloudLibrary(db, backup, clock), CloudClient("https://seenly.test", http),
            catalog = java.lang.reflect.Proxy.newProxyInstance(
                javaClass.classLoader, arrayOf(com.seenly.app.domain.repository.CatalogRepository::class.java),
            ) { _, _, _ -> error("not used") } as com.seenly.app.domain.repository.CatalogRepository,
            withoutDetails = { emptyList() }, clock = clock, dispatchers = TestSupport.dispatchers,
            takeIn = { taken += it }, lookUp = { onLookUp() },
        )
        val taken = mutableListOf<BrowserWatch>()
        var onLookUp: suspend () -> Unit = {}

        suspend fun sync() = cloud.sync().also { assertTrue("$it", it is Outcome.Success) }
        suspend fun titles(): List<LibraryEntry> = library.observeLibrary().first().sortedBy { it.media.title }
        suspend fun title(name: String) = titles().single { it.media.title == name }
        suspend fun episodes(name: String): List<Long> = db.episodeDao().orderedForMedia(title(name).media.id).map { it.id }
        suspend fun seen(name: String) = title(name).episodesWatched to title(name).status
    }

    @After
    fun close() { a.db.close(); b.db.close() }

    private suspend fun bothIn() {
        assertTrue(a.cloud.signUp("Sam", PASSWORD) is Outcome.Success)
        a.sync()
        assertTrue(b.cloud.signIn("sam", PASSWORD) is Outcome.Success)
        b.sync()
    }

    private fun later() = clock.advanceTo(clock.nowMillis() + 60_000)

    @Test
    fun `a new phone gets everything back`() = runBlocking {
        val series = a.db.seedSeries("Harbour Lights", seasonCount = 2, episodesPerSeason = 3)
        a.db.mediaDao().insertProviderId(ProviderIdEntity(mediaId = series.mediaId, provider = "CINEMETA", externalId = "tt1", linkedAt = 1))
        val film = a.db.seedMovie("Night Train")
        a.watch.markEpisodesWatched(series.mediaId, series.episodeIds.take(4))
        a.watch.markMovieWatched(film)
        a.watch.recordRewatch(film, null)
        a.library.updatePersonalInfo(film, 8.5, "Loved it", isSpoiler = true, notes = "private")
        a.lists.ensureBuiltinLists()
        val list = (a.lists.createList("Best", "of all") as Outcome.Success).value
        a.lists.addToList(list, film)
        a.lists.addToList(list, series.mediaId)
        a.goals.saveGoal(GoalType.WEEKLY, GoalMetric.EPISODES, 5)
        a.db.playbackDao().saveAlias(TitleAliasEntity("harbor", "Harbor", series.mediaId, 2, confirmed = true))
        a.db.playbackDao().saveAlias(TitleAliasEntity("guess", "Guess", series.mediaId))

        b.lists.ensureBuiltinLists()
        bothIn()

        assertEquals(4 to WatchStatus.WATCHING, b.seen("Harbour Lights"))
        assertEquals(6, b.title("Harbour Lights").episodesTotal)
        val back = b.title("Night Train")
        assertEquals(WatchStatus.COMPLETED, back.status)
        assertEquals(1, back.rewatchCount)
        assertEquals(8.5, back.media.personalRating!!, 0.0)
        assertEquals("Loved it" to true, back.media.review to back.media.reviewIsSpoiler)
        assertNull("notes are private until switched on", back.media.personalNotes)
        val best = b.lists.observeLists().first().single { it.name == "Best" }
        assertEquals(listOf("Night Train", "Harbour Lights"), b.lists.observeListItems(best.id).first().map { it.media.title })
        assertEquals(5, b.goals.observeGoals().first().single().target)
        assertEquals(b.title("Harbour Lights").media.id, b.db.playbackDao().alias("harbor")!!.mediaId)
        assertNull(b.db.playbackDao().alias("guess"))
        assertNotNull(b.db.mediaDao().findProviderId("CINEMETA", "tt1"))
        assertFalse(server.bodies("title").any { "private" in it })

        val before = server.uploads
        a.sync(); b.sync(); a.sync()
        assertEquals("nothing changed, nothing sent", before, server.uploads)
    }

    @Test
    fun `changes on both phones without a connection are combined`() = runBlocking {
        val series = a.db.seedSeries("Harbour Lights", episodesPerSeason = 4)
        a.watch.markEpisodeWatched(series.episodeIds[0])
        bothIn()

        server.online = false
        assertEquals(AppError.Offline, (a.cloud.sync() as Outcome.Failure).error)
        a.watch.markEpisodeWatched(series.episodeIds[1])
        a.watch.markEpisodesUnwatched(series.mediaId, listOf(series.episodeIds[0]))
        later()
        val there = b.episodes("Harbour Lights")
        b.watch.markEpisodesWatched(b.title("Harbour Lights").media.id, listOf(there[2], there[3]))
        b.library.updatePersonalInfo(b.title("Harbour Lights").media.id, 9.0, null, false, null)
        server.online = true

        a.sync(); b.sync(); a.sync()
        for (phone in listOf(a, b)) {
            assertEquals(3 to WatchStatus.WATCHING, phone.seen("Harbour Lights"))
            assertEquals(9.0, phone.title("Harbour Lights").media.personalRating!!, 0.0)
        }
        a.watch.markEpisodeWatched(series.episodeIds[0])
        a.sync(); b.sync()
        assertEquals(4 to WatchStatus.COMPLETED, b.seen("Harbour Lights"))
    }

    @Test
    fun `two libraries become one, without doubles`() = runBlocking {
        val one = a.db.seedSeries("Harbour Lights", episodesPerSeason = 4)
        a.watch.markEpisodesWatched(one.mediaId, one.episodeIds.take(2))
        a.db.seedMovie("Only here")
        b.db.seedMovie("Only there")
        val two = b.db.seedSeries("harbour lights", episodesPerSeason = 4)
        b.watch.markEpisodesWatched(two.mediaId, two.episodeIds.drop(1))
        bothIn()
        a.sync()

        assertEquals(3, a.titles().size)
        assertEquals(3, b.titles().size)
        assertEquals(4 to WatchStatus.COMPLETED, a.seen("Harbour Lights"))
        assertEquals("episode 2 was one viewing", 4, a.db.watchEventDao().getAll().size)
        assertEquals(4, b.db.watchEventDao().getAll().size)
    }

    @Test
    fun `deleting works on every phone, unless the other one changed it`() = runBlocking {
        for (name in listOf("Gone", "Kept", "Stays")) a.db.seedMovie(name)
        bothIn()
        a.library.deleteMedia(a.title("Gone").media.id)
        a.library.deleteMedia(a.title("Kept").media.id)
        b.watch.markMovieWatched(b.title("Kept").media.id)

        a.sync(); b.sync(); a.sync()
        assertEquals(listOf("Kept", "Stays"), a.titles().map { it.media.title })
        assertEquals(listOf("Kept", "Stays"), b.titles().map { it.media.title })
        assertEquals(WatchStatus.COMPLETED, a.title("Kept").status)
    }

    @Test
    fun `a lost answer and a faster phone do no harm`() = runBlocking {
        bothIn()
        a.db.seedMovie("First")
        server.loseNextAnswer = true
        assertTrue(a.cloud.sync() is Outcome.Failure)
        a.sync()
        assertEquals("not uploaded twice", 1, server.bodies("title").size)
        assertEquals(1, a.titles().size)

        a.db.seedMovie("Second")
        b.db.seedMovie("Third")
        server.beforeUpload = { runBlocking { b.sync() } }
        a.sync(); b.sync()
        assertEquals(listOf("First", "Second", "Third"), a.titles().map { it.media.title })
        assertEquals(listOf("First", "Second", "Third"), b.titles().map { it.media.title })
    }

    @Test
    fun `bringing back a backup keeps the account in step`() = runBlocking {
        a.db.seedMovie("Old")
        val file = File.createTempFile("backup", ".json")
        a.backup.export(Uri.fromFile(file))
        a.db.seedMovie("New")
        bothIn()

        assertTrue(a.backup.import(Uri.fromFile(file), ImportMode.REPLACE) is Outcome.Success)
        a.sync(); b.sync()
        assertEquals(listOf("Old"), a.titles().map { it.media.title })
        assertEquals(listOf("Old"), b.titles().map { it.media.title })
    }

    @Test
    fun `notes are saved only after switching it on, and removed after switching it off`() = runBlocking {
        val film = a.db.seedMovie("Night Train")
        a.library.updatePersonalInfo(film, null, null, false, "private")
        bothIn()
        a.cloud.setSavesNotes(true)
        b.sync()
        assertTrue(b.cloud.state.value.savesNotes)
        assertEquals("private", b.title("Night Train").media.personalNotes)

        b.cloud.setSavesNotes(false)
        assertFalse(server.bodies("title").any { "private" in it })
        a.sync()
        assertFalse(a.cloud.state.value.savesNotes)
        assertEquals("the phone keeps them", "private", a.title("Night Train").media.personalNotes)
    }

    @Test
    fun `lists changed on both phones, and one deleted`() = runBlocking {
        val films = listOf("A", "B", "C").map { a.db.seedMovie(it) }
        val best = (a.lists.createList("Best", null) as Outcome.Success).value
        val old = (a.lists.createList("Old", null) as Outcome.Success).value
        a.lists.addToList(best, films[0])
        a.lists.addToList(old, films[0])
        bothIn()
        a.lists.addToList(best, films[1])
        a.lists.deleteList(old)
        val there = b.lists.observeLists().first().single { it.name == "Best" }.id
        b.lists.addToList(there, b.title("C").media.id)
        a.sync(); b.sync(); a.sync()
        for (phone in listOf(a, b)) {
            val list = phone.lists.observeLists().first().single()
            assertEquals(setOf("A", "B", "C"), phone.lists.observeListItems(list.id).first().map { it.media.title }.toSet())
        }
    }

    @Test
    fun `a new password with the recovery code ends other sessions, and nothing deleted returns`() = runBlocking {
        a.db.seedMovie("Gone")
        a.db.seedMovie("Stays")
        bothIn()
        val code = a.cloud.state.value.recoveryCode!!
        a.cloud.recoveryCodeKept()
        assertNull(a.cloud.state.value.recoveryCode)

        b.library.deleteMedia(b.title("Gone").media.id)
        b.sync()
        assertEquals("wrong_recovery", b.error(b.cloud.recover("sam", "00000-00000-00000-00000", "another password")))
        assertTrue(b.cloud.recover("Sam", code.lowercase().replace("-", " "), "another password") is Outcome.Success)

        assertEquals("signed_out", a.error(a.cloud.sync()))
        assertFalse(a.cloud.state.value.signedIn)
        assertEquals("wrong_login", a.error(a.cloud.signIn("sam", PASSWORD)))
        assertTrue(a.cloud.signIn("sam", "another password") is Outcome.Success)
        a.sync()
        assertEquals(listOf("Stays"), a.titles().map { it.media.title })
    }

    @Test
    fun `what a linked browser saw is collected once, and what it brings is saved at once`() = runBlocking {
        bothIn()
        a.sync()
        assertEquals(0, a.taken.size)
        server.watched += listOf(Triple(1L, "Dark", 1), Triple(2L, "Dark", 2), Triple(3L, "Dark", 3))
        a.onLookUp = { a.db.seedMovie("Found") }
        a.sync()
        assertEquals(listOf("w-1", "w-2", "w-3"), a.taken.map { it.id })
        assertEquals(BrowserWatch("w-1", "Dark", null, 1, 24, true, 1001), a.taken.first())
        b.sync()
        assertEquals("only one phone gets them, the library brings them to the other", 0, b.taken.size)
        assertEquals(listOf("Found"), b.titles().map { it.media.title })
    }

    @Test
    fun `a break while collecting loses nothing`() = runBlocking {
        bothIn()
        server.watched += Triple(1L, "Dark", 1)
        server.loseNextKept = true
        assertEquals(AppError.Offline, (a.cloud.sync() as Outcome.Failure).error)
        a.sync()
        assertEquals("stored twice; storing it again changes nothing", listOf("w-1", "w-1"), a.taken.map { it.id })
        assertTrue(server.watched.isEmpty())
    }

    @Test
    fun `linking and unlinking a browser`() = runBlocking {
        bothIn()
        assertEquals("wrong_code", a.error(a.cloud.linkBrowser("AAAA2345")))
        assertEquals(LinkedBrowser(7, "Firefox (Windows)", 5), (a.cloud.linkBrowser("ABCD2345") as Outcome.Success).value)
        assertEquals(listOf(LinkedBrowser(7, "Firefox (Windows)", 5)), (a.cloud.devices() as Outcome.Success).value.browsers)
        assertTrue(a.cloud.unlinkBrowser(7) is Outcome.Success)
        assertTrue((a.cloud.devices() as Outcome.Success).value.browsers.isEmpty())
        server.online = false
        assertEquals(AppError.Offline, (a.cloud.linkBrowser("ABCD2345") as Outcome.Failure).error)
    }

    private fun Phone.error(outcome: Outcome<*>) = ((outcome as Outcome.Failure).error as AppError.Invalid).message

    private companion object {
        const val PASSWORD = "correct horse"
    }
}
