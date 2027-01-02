package com.seenly.app.data.trakt

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.TestSupport
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.FixedAppClock
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.data.local.entity.ProviderIdEntity
import com.seenly.app.data.repository.CatalogRepositoryImpl
import com.seenly.app.data.repository.LibraryRepositoryImpl
import com.seenly.app.data.repository.ListsRepositoryImpl
import com.seenly.app.data.repository.WatchRepositoryImpl
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.SmartList
import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktStep
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.Paged
import com.seenly.app.domain.providers.ProviderEpisode
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.domain.providers.ProviderSeason
import com.seenly.app.domain.providers.ProviderSeasonBundle
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.seedMovie
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TraktImportRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: SeenlyDatabase
    private lateinit var library: LibraryRepositoryImpl
    private lateinit var watch: WatchRepositoryImpl
    private lateinit var lists: ListsRepositoryImpl
    private lateinit var catalog: FakeTraktCatalog
    private lateinit var repo: TraktImportRepositoryImpl
    private val clock = FixedAppClock(TestSupport.clock.nowMillis())
    private var signedIn = false
    private lateinit var zipFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.filesDir.resolve("trakt_import.json").delete()
        db = TestSupport.database(context)
        library = LibraryRepositoryImpl(db, clock, TestSupport.dispatchers)
        watch = WatchRepositoryImpl(db, clock, TestSupport.dispatchers)
        lists = ListsRepositoryImpl(db, clock, TestSupport.dispatchers)
        catalog = FakeTraktCatalog(db, clock)
        repo = TraktImportRepositoryImpl(
            context = context,
            db = db,
            catalog = catalog,
            library = library,
            watch = watch,
            lists = lists,
            clock = clock,
            dispatchers = TestSupport.dispatchers,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            isSignedIn = { signedIn },
            scheduleWork = {},
            cancelWork = {},
        )
        zipFile = File(context.cacheDir, "trakt-test.zip")
    }

    @After
    fun tearDown() {
        db.close()
        zipFile.delete()
        context.filesDir.resolve("trakt_import.json").delete()
    }

    @Test
    fun `imports titles, respects existing Seenly data, deduplicates, and undoes cleanly`() = runBlocking {
        // Pre-existing movie in Seenly with its own rating and review ("Seenly wins").
        val existingId = db.seedMovie(title = "Dune")
        db.mediaDao().insertProviderId(
            ProviderIdEntity(mediaId = existingId, provider = ProviderId.CINEMETA.name, externalId = "movie/tt1160419", linkedAt = clock.nowMillis()),
        )
        library.updatePersonalInfo(existingId, rating = 7.0, review = "My Seenly review", isSpoiler = false, notes = null)

        writeZip(
            "watched-history-1.json" to """
                [
                  {"watched_at":"2024-03-01T20:00:00.000Z","movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}},
                  {"watched_at":"2024-03-02T20:00:00.000Z","episode":{"season":1,"number":1,"title":"Ep 1"},"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}
                ]
            """,
            "ratings-movies.json" to """
                [{"rating":10,"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "comments-movies.json" to """
                [{"comment":{"comment":"Trakt review","spoiler":true,"parent_id":0},"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "notes-movies.json" to """
                [{"note":{"notes":"Trakt note"},"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "lists-favorites.json" to """
                [{"rank":1,"movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}}]
            """,
            "lists-lists.json" to """
                [{"name":"Weekend","ids":{"trakt":5}}]
            """,
            "lists-list-5-weekend.json" to """
                [{"rank":1,"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}]
            """,
        )

        assertTrue(repo.open(Uri.fromFile(zipFile)) is Outcome.Success)
        assertEquals(TraktStep.READY, repo.state.value.step)

        repo.start(TraktChoice())
        val doneState = repo.state.first { it.step == TraktStep.DONE }
        assertEquals(TraktStep.DONE, doneState.step)
        assertEquals(1, doneState.result.added)
        assertEquals(1, doneState.result.known)
        assertEquals(2, doneState.result.viewings)
        assertEquals(2, doneState.result.listed)

        // Existing Dune rating and review stay untouched; empty note is filled.
        val dune = library.getMedia(existingId)!!
        assertEquals(7.0, dune.personalRating)
        assertEquals("My Seenly review", dune.review)
        assertEquals("Trakt note", dune.personalNotes)

        // Dark was imported and episode 1 marked watched.
        val dark = db.mediaDao().getAll().first { it.title == "Dark" }
        assertEquals(1, db.watchEventDao().completedCountForMedia(dark.id))
        val weekendList = db.listDao().findByName("Weekend")!!
        assertEquals(listOf(dark.id), db.listDao().orderedMediaIds(weekendList.id))

        // Importing the same file a second time adds nothing twice.
        assertTrue(repo.open(Uri.fromFile(zipFile)) is Outcome.Success)
        repo.start(TraktChoice())
        val secondDone = repo.state.first { it.step == TraktStep.DONE }
        assertEquals(0, secondDone.result.viewings)
        assertEquals(0, secondDone.result.added)

        // Undo removes only what the last import added.
        repo.undo()
        assertEquals(TraktStep.NOTHING, repo.state.value.step)
        val duneAfterUndo = library.getMedia(existingId)!!
        assertEquals(7.0, duneAfterUndo.personalRating)
        assertEquals("My Seenly review", duneAfterUndo.review)
    }

    @Test
    fun `pauses on offline error, resumes with carryOn, and supports manual pick`() = runBlocking {
        writeZip(
            "watched-history-1.json" to """
                [
                  {"watched_at":"2024-03-01T20:00:00.000Z","movie":{"title":"Heat","year":1995,"ids":{"trakt":1,"imdb":"tt0113277"}}},
                  {"watched_at":"2024-03-02T20:00:00.000Z","movie":{"title":"Obscure","year":2020,"ids":{"trakt":2,"tmdb":999}}}
                ]
            """,
        )

        catalog.offline = true
        assertTrue(repo.open(Uri.fromFile(zipFile)) is Outcome.Success)
        repo.start(TraktChoice())
        assertEquals(TraktStep.WAITING, repo.state.first { it.step == TraktStep.WAITING }.step)

        catalog.offline = false
        assertTrue(repo.carryOn())
        assertEquals(TraktStep.DONE, repo.state.value.step)
        assertEquals(1, repo.state.value.result.added)
        assertEquals(1, repo.state.value.notFound.size)
        assertTrue(repo.state.value.notFound.single().needsAccount)

        // Manual pick resolves the missing title.
        assertTrue(repo.pick("movie/2", ProviderId.CINEMETA, "movie/tt0113277") is Outcome.Success)
        assertTrue(repo.state.value.notFound.isEmpty())
    }

    @Test
    fun `keeps the older viewing when an episode was already marked on Seenly`() = runBlocking {
        // Seed Dune with a newer 2026 watch, and Heat with an older 2020 watch.
        val duneId = db.seedMovie(title = "Dune")
        db.mediaDao().insertProviderId(
            ProviderIdEntity(mediaId = duneId, provider = ProviderId.CINEMETA.name, externalId = "movie/tt1160419", linkedAt = clock.nowMillis()),
        )
        watch.markMovieWatched(duneId, LocalDate.of(2026, 5, 1))

        val heatId = db.seedMovie(title = "Heat")
        db.mediaDao().insertProviderId(
            ProviderIdEntity(mediaId = heatId, provider = ProviderId.CINEMETA.name, externalId = "movie/tt0113277", linkedAt = clock.nowMillis()),
        )
        watch.markMovieWatched(heatId, LocalDate.of(2020, 1, 1))

        writeZip(
            "watched-history-1.json" to """
                [
                  {"watched_at":"2022-03-01T20:00:00.000Z","movie":{"title":"Dune","year":2021,"ids":{"trakt":1,"imdb":"tt1160419"}}},
                  {"watched_at":"2024-03-01T20:00:00.000Z","movie":{"title":"Heat","year":1995,"ids":{"trakt":2,"imdb":"tt0113277"}}}
                ]
            """,
        )

        repo.open(Uri.fromFile(zipFile))
        repo.start(TraktChoice())
        repo.state.first { it.step == TraktStep.DONE }

        // Dune: Trakt's 2022 watch is older than Seenly's 2026 watch, so 2022 replaces 2026 (1 viewing).
        val duneEvents = db.watchEventDao().completedForMedia(duneId)
        assertEquals(1, duneEvents.size)
        assertEquals("2022-03-01", duneEvents.single().localDate)

        // Heat: Seenly's 2020 watch is older than Trakt's 2024 watch, so 2020 stays (1 viewing).
        val heatEvents = db.watchEventDao().completedForMedia(heatId)
        assertEquals(1, heatEvents.size)
        assertEquals("2020-01-01", heatEvents.single().localDate)
    }

    @Test
    fun `undo removes newly added media and created lists`() = runBlocking {
        writeZip(
            "watched-history-1.json" to """
                [{"watched_at":"2024-03-02T20:00:00.000Z","episode":{"season":1,"number":1},"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}]
            """,
            "lists-lists.json" to """[{"name":"MyList","ids":{"trakt":7}}]""",
            "lists-list-7-mylist.json" to """[{"rank":1,"show":{"title":"Dark","year":2017,"ids":{"trakt":2,"imdb":"tt5753856"}}}]""",
        )
        repo.open(Uri.fromFile(zipFile))
        repo.start(TraktChoice())
        repo.state.first { it.step == TraktStep.DONE }
        assertNotNull(db.mediaDao().getAll().firstOrNull { it.title == "Dark" })
        assertNotNull(db.listDao().findByName("MyList"))

        repo.undo()
        assertNull(db.mediaDao().getAll().firstOrNull { it.title == "Dark" })
        assertNull(db.listDao().findByName("MyList"))
    }

    private fun writeZip(vararg entries: Pair<String, String>) {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        zipFile.writeBytes(out.toByteArray())
    }

    private class FakeTraktCatalog(
        private val dbField: SeenlyDatabase,
        private val clockField: FixedAppClock,
    ) : CatalogRepository by CatalogRepositoryImpl(dbField, clockField, TestSupport.dispatchers, emptyList()) {
        var offline = false

        private val heat = ProviderMediaDetails(
            media = ProviderMedia(
                provider = ProviderId.CINEMETA,
                externalId = "movie/tt0113277",
                type = MediaType.MOVIE,
                title = "Heat",
                releaseDate = LocalDate.of(1995, 12, 15),
                imdbId = "tt0113277",
            ),
        )
        private val dark = ProviderMediaDetails(
            media = ProviderMedia(
                provider = ProviderId.CINEMETA,
                externalId = "series/tt5753856",
                type = MediaType.TV_SERIES,
                title = "Dark",
                releaseDate = LocalDate.of(2017, 12, 1),
                imdbId = "tt5753856",
            ),
            seasons = listOf(
                ProviderSeasonBundle(
                    season = ProviderSeason(number = 1, title = "Season 1", episodeCount = 1),
                    episodes = listOf(ProviderEpisode(number = 1, title = "Secrets")),
                ),
            ),
        )

        override suspend fun details(provider: ProviderId, externalId: String): Outcome<ProviderMediaDetails> {
            if (offline) return Outcome.Failure(AppError.Offline)
            if (provider == ProviderId.TMDB) return Outcome.Failure(AppError.Auth("provider_not_configured"))
            return when (externalId) {
                "movie/tt0113277" -> Outcome.Success(heat)
                "series/tt5753856" -> Outcome.Success(dark)
                else -> Outcome.Failure(AppError.Http(404))
            }
        }

        override suspend fun importTitle(provider: ProviderId, externalId: String, linkToMediaId: Long?): Outcome<Long> {
            val details = (details(provider, externalId) as? Outcome.Success)?.value
                ?: return Outcome.Failure(AppError.Http(404))
            val existing = findPotentialLocalMatch(details.media)
            val id = com.seenly.app.data.repository.ProviderImport.persistDetails(
                db = dbField,
                details = details,
                now = clockField.nowMillis(),
                linkToMediaId = linkToMediaId ?: existing,
            )
            return Outcome.Success(id)
        }
    }
}
