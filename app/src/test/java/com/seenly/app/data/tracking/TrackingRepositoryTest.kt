package com.seenly.app.data.tracking

import android.content.Context
import android.media.MediaMetadata
import android.media.session.PlaybackState
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.TestSupport
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.FixedAppClock
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.data.repository.CatalogRepositoryImpl
import com.seenly.app.data.repository.WatchRepositoryImpl
import com.seenly.app.domain.model.BrowserWatch
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.TitleChoice
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.Paged
import com.seenly.app.domain.providers.ProviderEpisode
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.domain.providers.ProviderSeason
import com.seenly.app.domain.providers.ProviderSeasonBundle
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.domain.tracking.PlaybackReport
import com.seenly.app.domain.tracking.PlayerSnapshot
import com.seenly.app.seedMovie
import com.seenly.app.seedSeries
import com.seenly.app.domain.tracking.SharedPage
import com.seenly.app.tracking.PlaybackListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TrackingRepositoryTest {

    private lateinit var db: SeenlyDatabase
    private lateinit var watch: WatchRepositoryImpl
    private lateinit var catalog: FakeCatalog
    private lateinit var tracking: TrackingRepositoryImpl
    private val clock = FixedAppClock(TestSupport.clock.nowMillis())
    private var stay = 0

    @Before
    fun setUp() {
        db = TestSupport.database(ApplicationProvider.getApplicationContext<Context>())
        watch = WatchRepositoryImpl(db, clock, TestSupport.dispatchers)
        catalog = FakeCatalog(db, clock)
        tracking = TrackingRepositoryImpl(db, catalog, watch, clock, TestSupport.dispatchers)
    }

    @After
    fun tearDown() = db.close()

    /** Plays [from]..[to] (shares of the video) in one stay. */
    private suspend fun play(
        title: String, minutes: Int? = 25, from: Double = 0.0, to: Double = 1.0,
        host: String? = null, others: List<String> = emptyList(), instance: String = "stay ${stay++}",
    ): Boolean {
        val length = minutes?.times(60)
        val buckets = length?.let { listOf((it * from / 5).toInt() until (it * to / 5).toInt()) }.orEmpty()
        clock.advanceTo(clock.nowMillis() + 61_000)
        return tracking.report(
            PlaybackReport(
                PlayerSnapshot("browser", title, others, host, durationMs = length?.times(1000L)),
                instance, (length ?: 1500) * (to - from), buckets,
            ),
        )
    }

    private suspend fun videos(): List<TrackedVideo> = tracking.observeVideos().first()
    private suspend fun events() = db.watchEventDao().getAll()
    private suspend fun titles() = db.mediaDao().getAll().map { it.title }

    // ---- Linked browsers ----

    private var handed = 0
    private fun inBrowser(
        title: String, episode: Int?, season: Int? = null, minutes: Int? = 25, anime: Boolean = false,
        at: Long = clock.nowMillis(), id: String = "watch-${handed++}",
    ) = BrowserWatch(id, title, season, episode, minutes, anime, at)

    @Test
    fun `an episode finished in a linked browser is seen at that time, once`() = runBlocking {
        val series = db.seedSeries("Dark")
        val yesterday = clock.nowMillis() - 24 * 3_600_000L
        val first = inBrowser("Dark", 1, season = 1, at = yesterday)
        tracking.takeIn(listOf(first))
        tracking.retryPending()
        val event = events().single()
        assertEquals(series.episodeIds[0] to yesterday, event.episodeId to event.completedAt)
        assertEquals(TrackedVideo.LINKED_BROWSER to true, videos().single().let { it.app to it.finished })
        assertEquals(WatchStatus.WATCHING.name, db.progressDao().get(series.mediaId)!!.status)

        tracking.takeIn(listOf(first)) // Handed in twice: the connection broke before the answer.
        tracking.takeIn(listOf(inBrowser("Dark", 1, season = 1, at = yesterday + 3_600_000)))
        tracking.retryPending()
        assertEquals("the same evening is one viewing", 1, events().size)

        tracking.takeIn(listOf(inBrowser("Dark", 1, season = 1, at = yesterday + 72 * 3_600_000L)))
        assertEquals("days later it is a rewatch", listOf(EventType.FIRST_WATCH.name, EventType.REWATCH.name), events().map { it.eventType })
    }

    @Test
    fun `what a browser finished waits for a connection, and one lookup serves the whole series`() = runBlocking {
        catalog.add(anime("Tougen Anki", "ta", 12))
        catalog.online = false
        tracking.takeIn((1..5).map { inBrowser("Tougen Anki", it, anime = true, at = clock.nowMillis() - 100_000 + it) })
        tracking.retryPending()
        assertEquals(5, videos().count { it.state == TrackedState.PENDING })
        catalog.online = true
        catalog.searches = 0
        tracking.retryPending(names = 1)
        assertEquals(listOf("Tougen Anki"), titles())
        assertEquals(5, events().size)
        assertEquals("AniList and Cinemeta once each", 2, catalog.searches)
    }

    @Test
    fun `an anime site settles which of two titles with one name it was`() = runBlocking {
        catalog.add(anime("One Piece", "op", 100))
        catalog.add(show("One Piece", "live", runtime = 24))
        tracking.takeIn(listOf(inBrowser("One Piece", 3, minutes = 24, anime = true)))
        tracking.retryPending()
        assertEquals(MediaType.ANIME_SERIES.name, db.mediaDao().getAll().single().type)
        assertEquals(1, events().size)
    }

    @Test
    fun `an unknown name from a browser is asked about, however long ago it was, and then counted`() = runBlocking {
        val series = db.seedSeries("Harbour Lights")
        val longAgo = clock.nowMillis() - 200L * 24 * 3_600_000
        tracking.takeIn(listOf(inBrowser("hl fansub", 2, at = longAgo), inBrowser("Left out", 1)))
        tracking.retryPending()
        tracking.removeOld()
        val asked = videos().first { it.detectedTitle == "hl fansub" }
        assertEquals(TrackedState.REVIEW, asked.state)
        assertTrue(tracking.answer(asked.id, TitleChoice.InLibrary(series.mediaId), null, 2) is Outcome.Success)
        assertEquals(series.episodeIds[1] to longAgo, events().single().let { it.episodeId to it.completedAt })

        tracking.ignore(videos().first { it.detectedTitle == "Left out" }.id)
        tracking.takeIn(listOf(inBrowser("Left out", 2)))
        assertEquals(listOf("hl fansub"), videos().map { it.detectedTitle })
    }

    @Test
    fun `an episode ticked on the phone and finished in the browser counts once`() = runBlocking {
        val series = db.seedSeries("Dark")
        watch.markEpisodesWatched(series.mediaId, series.episodeIds.take(1))
        tracking.takeIn(listOf(inBrowser("Dark", 1, season = 1)))
        tracking.retryPending()
        assertEquals(1, events().size)
        // Half played here, the rest in the browser.
        play("Dark S1 E2", to = 0.5)
        tracking.takeIn(listOf(inBrowser("Dark", 2, season = 1)))
        assertEquals(2, events().size)
        play("Dark S1 E2", from = 0.5)
        assertEquals(2, events().size)
    }

    @Test
    fun `an episode counts once 80 percent was played, over several sittings`() = runBlocking {
        val series = db.seedSeries("Dark", seasonCount = 2, episodesPerSeason = 3)
        assertTrue(play("Dark S2 E1 - Site", to = 0.5))
        assertTrue(events().isEmpty())
        assertEquals(0.5, videos().single().seen, 0.01)
        play("Dark S2 E1 - Site", from = 0.3, to = 0.6)
        assertTrue("the same part twice counts once", events().isEmpty())
        play("Dark S2 E1 - Site", from = 0.6, to = 0.85)
        assertEquals(series.episodeIds[3], events().single().episodeId)
        play("Dark S2 E1 - Site", from = 0.85)
        assertEquals(1, events().size)
        assertTrue(videos().single().finished)
        assertEquals(WatchStatus.WATCHING.name, db.progressDao().get(series.mediaId)!!.status)
    }

    @Test
    fun `skipping to the end, trailers and adverts complete nothing`() = runBlocking {
        db.seedSeries("Dark")
        play("Dark S1 E1", from = 0.9)
        play("Dark S1 E2", minutes = 3)
        assertFalse(play("Dark S1 E2", minutes = 1))
        assertTrue(events().isEmpty())
    }

    @Test
    fun `a player that hides the length is measured by time`() = runBlocking {
        db.seedSeries("Dark", episodeRuntime = 30)
        play("Dark S1 E1", minutes = null, to = 0.9) // 22 of 30 minutes
        assertTrue(events().isEmpty())
        play("Dark S1 E1", minutes = null, to = 0.2)
        assertEquals(1, events().size)
    }

    @Test
    fun `a later visit is a rewatch, the same one left open is not`() = runBlocking {
        db.seedSeries("Dark")
        play("Dark S1 E1", instance = "tab")
        clock.advanceTo(clock.nowMillis() + 30 * 3_600_000L)
        play("Dark S1 E1", instance = "tab")
        assertEquals(1, events().size)
        clock.advanceTo(clock.nowMillis() + 30 * 3_600_000L)
        play("Dark S1 E1", instance = "another day")
        assertEquals(listOf(EventType.FIRST_WATCH.name, EventType.REWATCH.name), events().map { it.eventType })
    }

    @Test
    fun `an episode ticked by hand is not counted twice`() = runBlocking {
        val series = db.seedSeries("Dark")
        watch.markEpisodeWatched(series.episodeIds[0])
        play("Dark S1 E1")
        assertEquals(1, events().size)
        // Taking it back must not remove what the user ticked.
        tracking.ignore(videos().single().id)
        assertEquals(1, events().size)
    }

    @Test
    fun `an unknown anime is found, added and its seasons told apart`() = runBlocking {
        catalog.add(anime("TOUGEN ANKI", "1", 24, 12))
        play("Tougen Anki Episode 3 English Subbed", host = "animesite.example")
        assertEquals(listOf("TOUGEN ANKI"), titles())
        assertEquals(1 to 3, videos()[0].let { it.season to it.episode })
        val searches = catalog.searches
        play("Tougen Anki Episode 25")
        assertEquals(2 to 1, videos()[0].let { it.season to it.episode })
        play("Tougen Anki S2 E4")
        assertEquals(2 to 4, videos()[0].let { it.season to it.episode })
        assertEquals("a known name needs no connection", searches, catalog.searches)
        assertEquals(3, events().size)
        assertEquals(1, titles().size)
    }

    @Test
    fun `a season split into parts follows the numbering sites use`() = runBlocking {
        val names = listOf("Titan", "Titan Season 2", "Titan Season 3", "Titan Season 3 Part 2", "Titan Final Season")
        catalog.add(anime("Titan", "1", 25, 12, 12, 12, 12, names = names))
        suspend fun at(title: String) = play(title).let { videos()[0].season to videos()[0].episode }
        assertEquals(4 to 2, at("Titan Season 3 Episode 14"))
        assertEquals(5 to 1, at("Titan S4 E1"))
        assertEquals(4 to 5, at("Titan Season 3 Part 2 Episode 5"))
        assertEquals(2 to 3, at("Titan Season 2 Episode 3"))
    }

    @Test
    fun `anime and live action with one name are told apart by length`() = runBlocking {
        catalog.add(anime("One Piece", "1", 24).from(1999))
        catalog.add(show("One Piece", "tt1", runtime = 60, genres = listOf("Drama")).from(2023))
        play("One Piece Episode 2", minutes = 58)
        assertEquals(MediaType.TV_SERIES.name, db.mediaDao().getAll().single().type)
        play("One Piece Episode 3", minutes = 24)
        assertEquals(2, db.mediaDao().getAll().size)
        assertEquals(1 to 3, videos()[0].let { it.season to it.episode })
        // Nothing to go by: ask.
        catalog.add(anime("Avatar", "2", 24))
        catalog.add(show("Avatar", "tt2", runtime = 24, genres = listOf("Drama")))
        play("Avatar Episode 2", minutes = 24)
        assertEquals(TrackedState.REVIEW, videos()[0].state)
    }

    @Test
    fun `an unknown name waits for an answer, which is remembered`() = runBlocking {
        catalog.add(anime("TOUGEN ANKI", "1", 24))
        play("TGNK Episode 1")
        play("TGNK Episode 2")
        assertEquals(listOf(TrackedState.REVIEW, TrackedState.REVIEW), videos().map { it.state })
        val choice = TitleChoice.FromCatalogue(ProviderId.ANILIST, "1")
        val wrong = tracking.answer(videos()[0].id, choice, null, 99)
        assertEquals(AppError.Invalid("tracking_which_episode"), (wrong as Outcome.Failure).error)
        assertTrue("a failed answer leaves nothing behind", titles().isEmpty())
        assertTrue(tracking.answer(videos()[0].id, choice, null, 2) is Outcome.Success)
        assertEquals("the other one is placed too", 2, events().size)
        play("TGNK Episode 3")
        assertEquals(3, events().size)
    }

    @Test
    fun `not a title takes everything back and is not asked again`() = runBlocking {
        catalog.add(anime("Lecture", "1", 24))
        play("Lecture Episode 1")
        assertEquals(1, events().size)
        tracking.ignore(videos().single().id)
        assertTrue(events().isEmpty())
        assertTrue(titles().isEmpty())
        assertFalse(play("Lecture Episode 2"))
        assertTrue(videos().isEmpty())
        tracking.stopIgnoring(tracking.observeIgnored().first().single().name)
        assertTrue(play("Lecture Episode 2"))
    }

    @Test
    fun `correcting a title moves the viewing`() = runBlocking {
        val right = db.seedSeries("Dark (2017)")
        catalog.add(show("Dark", "tt9", runtime = 25))
        play("Dark S1 E1")
        assertEquals(2, titles().size)
        tracking.answer(videos().single().id, TitleChoice.InLibrary(right.mediaId), 1, 2)
        assertEquals(right.episodeIds[1], events().single().episodeId)
        assertEquals("the wrong title goes, because only tracking added it", listOf("Dark (2017)"), titles())
    }

    @Test
    fun `without a connection it waits and is looked up later`() = runBlocking {
        catalog.add(anime("TOUGEN ANKI", "1", 24))
        catalog.online = false
        play("Tougen Anki Episode 1")
        assertEquals(TrackedState.PENDING, videos().single().state)
        catalog.online = true
        tracking.retryPending()
        assertEquals(1, events().size)
    }

    @Test
    fun `films need the length of a film, and clips and social sites are left alone`() = runBlocking {
        val film = db.seedMovie("Dune", runtime = 155)
        assertFalse(play("Dune", minutes = 10))
        assertFalse(play("Dune Episode 4", host = "youtube.com"))
        assertTrue(videos().isEmpty())
        assertTrue(play("Dune", minutes = 155))
        assertEquals(film, events().single().mediaId)
        assertEquals(WatchStatus.COMPLETED.name, db.progressDao().get(film)!!.status)
        tracking.ignore(videos().single().id)
        assertTrue(events().isEmpty())
        assertEquals("it was in the library before", listOf("Dune"), titles())
        assertEquals(WatchStatus.PLAN_TO_WATCH.name, db.progressDao().get(film)!!.status)
    }

    @Test
    fun `a file opened on purpose is asked about when its name says little`() = runBlocking {
        val series = db.seedSeries("Dark")
        suspend fun open(name: String, minutes: Int) = tracking.report(
            PlaybackReport(PlayerSnapshot("seenly", name, durationMs = minutes * 60_000L, chosen = true), "stay ${stay++}", minutes * 60.0, listOf(0..minutes * 12)),
        )
        assertFalse("a clip", open("VID_2026.mp4", 5))
        assertTrue(open("01.mkv", 24))
        assertEquals(TrackedState.REVIEW, videos().single().state)
        tracking.answer(videos().single().id, TitleChoice.InLibrary(series.mediaId), 1, 1)
        assertEquals(series.episodeIds[0], events().single().episodeId)
        assertNull("a bare number means another series next time", db.playbackDao().alias("01"))
    }

    @Test
    fun `a downloaded episode of a known series counts without a connection`() = runBlocking {
        val series = db.seedSeries("Dark")
        catalog.online = false
        tracking.report(PlaybackReport(PlayerSnapshot("seenly", "Dark.S01E02.1080p.WEB.x265.mkv", durationMs = 1_500_000, chosen = true), "a", 1300.0, listOf(0..259)))
        assertEquals(series.episodeIds[1], events().single().episodeId)
    }

    @Test
    fun `a shared page is seen once the user says what it is`() = runBlocking {
        catalog.add(anime("TOUGEN ANKI", "1", 24))
        val page = SharedPage("org.mozilla.firefox", "TGNK", null, 3)
        val choice = TitleChoice.FromCatalogue(ProviderId.ANILIST, "1")
        catalog.online = false
        assertEquals(AppError.Offline, (tracking.markSeen(page, choice, null, 3) as Outcome.Failure).error)
        catalog.online = true
        assertTrue(tracking.markSeen(page, choice, null, 99) is Outcome.Failure)
        assertTrue("nothing is left behind", videos().isEmpty() && titles().isEmpty())
        assertTrue(tracking.markSeen(page, choice, null, 3) is Outcome.Success)
        assertTrue(videos().single().finished)
        assertEquals(1, events().size)
        clock.advanceTo(clock.nowMillis() + 60_000)
        tracking.markSeen(page, choice, null, 3)
        assertEquals("shared twice, seen once", 1, events().size)
        // A site that gives every page the same name.
        tracking.markSeen(page, choice, null, 4)
        tracking.markSeen(SharedPage("", "", null, null), choice, null, 5)
        tracking.markSeen(SharedPage("", "", null, null), choice, null, 6)
        assertEquals(4, events().size)
    }

    @Test
    fun `reads what players tell Android`() {
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, "Player")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "https://www.site.example/watch/dark-episode-2?token=1")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 1_440_000).build()
        val state = PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 10_000, 2f, 5_000).build()
        val now = PlaybackListener.snapshot("org.mozilla.firefox", metadata, state, 8_000)!!
        assertEquals("site.example", now.host)
        assertEquals("/watch/dark-episode-2", now.path)
        assertEquals(16_000L, now.positionMs)
        assertEquals(1_440_000L, now.durationMs)
        assertTrue(now.playing && now.others.isEmpty())

        val song = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "E2 - The Truth")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "TOUGEN ANKI").putLong(MediaMetadata.METADATA_KEY_DURATION, -1).build()
        val other = PlaybackListener.snapshot("app", song, state, 8_000)!!
        assertNull(other.host)
        assertNull(other.durationMs)
        assertEquals(listOf("TOUGEN ANKI"), other.others)
        assertNotNull(other.positionMs)
    }

    private fun anime(title: String, id: String, vararg seasons: Int, names: List<String>? = null): ProviderMediaDetails {
        var absolute = 0
        return details(
            ProviderMedia(ProviderId.ANILIST, id, MediaType.ANIME_SERIES, title, runtimeMinutes = 24),
            seasons.mapIndexed { index, count ->
                ProviderSeasonBundle(
                    ProviderSeason(index + 1, names?.get(index) ?: if (index == 0) title else "$title Season ${index + 1}", episodeCount = count),
                    (1..count).map { ProviderEpisode(it, ++absolute, runtimeMinutes = 24) },
                )
            },
        )
    }

    private fun show(title: String, id: String, runtime: Int, genres: List<String> = emptyList()) = details(
        ProviderMedia(ProviderId.CINEMETA, id, MediaType.TV_SERIES, title, runtimeMinutes = runtime, genres = genres),
        listOf(ProviderSeasonBundle(ProviderSeason(1), (1..10).map { ProviderEpisode(it, runtimeMinutes = runtime) })),
    )

    private fun ProviderMediaDetails.from(year: Int) =
        copy(media = media.copy(releaseDate = java.time.LocalDate.of(year, 1, 1)))

    private fun details(media: ProviderMedia, seasons: List<ProviderSeasonBundle>) =
        ProviderMediaDetails(media, seasons, selectedSeasonNumber = 1)

    /** The app's own catalogue code, with made-up catalogues behind it. */
    private class FakeCatalog private constructor(
        private val sources: Map<ProviderId, FakeSource>,
        private val real: CatalogRepository,
    ) : CatalogRepository by real {
        var searches = 0
        var online = true
            set(value) { field = value; sources.values.forEach { it.online = value } }

        constructor(db: SeenlyDatabase, clock: FixedAppClock) : this(
            listOf(ProviderId.ANILIST, ProviderId.CINEMETA).associateWith(::FakeSource), db, clock,
        )

        private constructor(sources: Map<ProviderId, FakeSource>, db: SeenlyDatabase, clock: FixedAppClock) : this(
            sources,
            CatalogRepositoryImpl(
                db = db, clock = clock, dispatchers = TestSupport.dispatchers, providers = sources.values.toList(),
                enricher = null, backgroundScope = CoroutineScope(Dispatchers.Unconfined),
            ),
        )

        fun add(details: ProviderMediaDetails) { sources.getValue(details.media.provider).titles += details }

        override suspend fun search(query: String, provider: ProviderId?, type: MediaType?, page: Int): Outcome<Paged<ProviderMedia>> {
            searches++
            return real.search(query, provider, type, page)
        }
    }

    private class FakeSource(override val id: ProviderId) : com.seenly.app.domain.providers.MetadataProvider {
        val titles = mutableListOf<ProviderMediaDetails>()
        var online = true
        override val displayName = id.name
        override val attributionKey = ""
        override val requiresCredential = false
        override fun isConfigured() = true
        private fun check() { if (!online) throw java.io.IOException("offline") }
        override suspend fun search(query: String, type: MediaType?, page: Int): Paged<ProviderMedia> {
            check()
            return Paged(titles.map { it.media }, 1, false)
        }
        override suspend fun details(externalId: String): ProviderMediaDetails {
            check()
            return titles.first { it.media.externalId == externalId }
        }
        override suspend fun trending(type: MediaType?, page: Int) = Paged(emptyList<ProviderMedia>(), 1, false)
        override suspend fun upcoming(from: java.time.LocalDate, to: java.time.LocalDate) = emptyList<ProviderMedia>()
        override suspend fun related(externalId: String) = emptyList<com.seenly.app.domain.providers.ProviderRelation>()
    }
}
