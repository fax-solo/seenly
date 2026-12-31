package com.seenly.app.data.remote.tmdb

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.seenly.app.AppContainer
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.core.network.PlainJson
import com.seenly.app.data.cloud.PretendServer
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.ProviderIdEntity
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.providers.ProviderLink
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import java.time.LocalDate

/** The real app with an account; TMDB's answers are made up, in the form its documentation gives. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS")
class TmdbTest {

    private val account = PretendServer()
    private val asked = mutableListOf<Request>()
    private var tmdbStatus = 200

    /** How many requests in a row fail before TMDB answers again. */
    private var failures = 0
    private var appendsSeasons = true
    private val container = AppContainer(
        ApplicationProvider.getApplicationContext(),
        httpClient = { OkHttpClient.Builder().addInterceptor(::pretendTmdb).addInterceptor(account).build() },
        cloudUrl = "https://seenly.test",
    )
    private val catalog get() = container.catalogRepository

    @After
    fun close() = container.database.close()

    private suspend fun signUp() = assertTrue(container.cloudRepository.signUp("sam", "correct horse") is Outcome.Success)

    @Test
    fun `without an account TMDB is never asked`() = runBlocking {
        val found = catalog.search("Harbour", null, null).getOrNull()!!.items
        assertEquals(listOf(ProviderId.CINEMETA), found.map { it.provider })
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `one row for a title of two sources, recognised by either`() = runBlocking {
        val library = container.database.mediaDao()
        val mine = library.insert(MediaEntity(type = "TV_SERIES", title = "Harbour Lights", addedAt = 1, lastModifiedAt = 1))
        library.insertProviderId(ProviderIdEntity(mediaId = mine, provider = "CINEMETA", externalId = "series/tt0000001", linkedAt = 1))
        signUp()

        val found = catalog.search("Harbour", null, null).getOrNull()!!.items
        val row = found.single { it.title == "Harbour Lights" }
        assertEquals(ProviderId.TMDB, row.provider)
        assertEquals(listOf(ProviderLink(ProviderId.CINEMETA, "series/tt0000001")), row.sameAs)
        assertFalse("anime is AniList's, people are not titles", found.any { it.title in listOf("Harbour Anime", "Harbour Person") })
        assertTrue(asked.all { it.header("Authorization")?.startsWith("Bearer ") == true })

        // Adding it anyway finds the title that is there.
        assertEquals(mine, catalog.importTitle(ProviderId.TMDB, row.externalId).getOrNull())
        assertEquals(1, library.getAll().size)
    }

    @Test
    fun `a series comes with its seasons, dates and extras`() = runBlocking {
        signUp()
        for (together in listOf(true, false)) {
            appendsSeasons = together
            val details = catalog.details(ProviderId.TMDB, "tv/7").getOrNull()!!
            assertEquals(LocalDate.of(2021, 3, 5), details.media.releaseDate)
            assertEquals(MediaType.TV_SERIES, details.media.type)
            assertEquals(listOf(null to 1, 1 to 2, 2 to 1), details.seasons.map { it.season.number to it.episodes.size })
            assertEquals(listOf(null, 1, 2, 3), details.seasons.flatMap { it.episodes }.map { it.absoluteNumber })
            assertEquals(3, details.media.totalEpisodes)
            assertEquals(listOf("Sci-Fi", "Fantasy", "Drama"), details.media.genres)
            assertEquals("tt0000001", details.media.imdbId)
            val extras = details.extras!!
            assertEquals("https://www.youtube.com/watch?v=official123", extras.trailerUrl)
            assertEquals(listOf("Ana Reis" to "Marta", "Bo Lind" to null), extras.cast.map { it.name to it.role })
            assertEquals("US", extras.watch!!.country)
            assertEquals(listOf("Streamly", "Freebie"), extras.watch!!.stream.map { it.name })
            assertEquals(listOf("Shop"), extras.watch!!.rentOrBuy.map { it.name })
        }
        val id = catalog.importTitle(ProviderId.TMDB, "tv/7").getOrNull()!!
        assertEquals(4, container.database.episodeDao().orderedForMedia(id).size)
        val extras = catalog.extras(id).getOrNull()!!
        assertEquals("Ana Reis", extras.cast.first().name)
        assertEquals("not itself, and no anime", listOf("Quay"), extras.related.map { it.title })
        // It also has its name at Cinemeta, so it can be refreshed without an account.
        assertTrue(catalog.observeLibraryLinks().first().containsKey(ProviderLink(ProviderId.CINEMETA, "series/tt0000001")))
    }

    @Test
    fun `what was watched stays when the source changes, with nothing twice`() = runBlocking {
        val id = catalog.importTitle(ProviderId.CINEMETA, "series/tt0000001").getOrNull()!!
        val episodes = container.database.episodeDao()
        val seen = episodes.orderedForMedia(id).first { it.title == "Part 1" }.id
        assertTrue(container.watchRepository.markEpisodesWatched(id, listOf(seen)) is Outcome.Success)

        signUp()
        assertEquals(id, catalog.importTitle(ProviderId.TMDB, "tv/7").getOrNull())
        assertEquals(4, episodes.orderedForMedia(id).size)
        assertEquals(1, container.libraryRepository.observeLibrary().first().single().episodesWatched)
        assertEquals("TMDB", container.database.mediaDao().getById(id)!!.metadataSource)

        assertTrue(container.cloudRepository.signOut(everywhere = false) is Outcome.Success)
        assertTrue(catalog.refresh(id) is Outcome.Success)
        assertTrue(episodes.orderedForMedia(id).any { it.id == seen })
        assertEquals(1, container.libraryRepository.observeLibrary().first().single().episodesWatched)
    }

    @Test
    fun `a title from Cinemeta finds its extras by its IMDb number`() = runBlocking {
        val library = container.database.mediaDao()
        val mine = library.insert(MediaEntity(type = "TV_SERIES", title = "Harbour Lights", addedAt = 1, lastModifiedAt = 1))
        library.insertProviderId(ProviderIdEntity(mediaId = mine, provider = "CINEMETA", externalId = "series/tt0000001", linkedAt = 1))
        assertTrue(catalog.extras(mine).getOrNull()!!.isEmpty)
        signUp()
        assertEquals(2, catalog.extras(mine).getOrNull()!!.cast.size)
        val before = asked.size
        catalog.extras(mine)
        assertTrue("kept for a while", asked.size - before <= 1)
    }

    @Test
    fun `related anime come from AniList, without an account`() = runBlocking {
        val library = container.database.mediaDao()
        fun link(id: Long, external: String) = ProviderIdEntity(mediaId = id, provider = "ANILIST", externalId = external, linkedAt = 1)
        val mine = library.insert(MediaEntity(type = "ANIME_SERIES", title = "Blue Tide", addedAt = 1, lastModifiedAt = 1))
        library.insertProviderId(link(mine, "500"))
        val other = library.insert(MediaEntity(type = "ANIME_SERIES", title = "Already Here", addedAt = 1, lastModifiedAt = 1))
        library.insertProviderId(link(other, "502"))
        val extras = catalog.extras(mine).getOrNull()!!
        assertEquals(listOf("Blue Tide: The Film", "Red Tide"), extras.related.map { it.title })
        assertFalse(extras.fromTmdb)
    }

    @Test
    fun `when TMDB is down the others answer, and it is left alone for a while`() = runBlocking {
        signUp()
        tmdbStatus = 503
        assertEquals(listOf(ProviderId.CINEMETA), catalog.search("Harbour", null, null).getOrNull()!!.items.map { it.provider })
        val before = asked.size
        assertNotNull(catalog.search("Harbour", null, null).getOrNull())
        assertEquals(before, asked.size)
        assertTrue(container.cloudRepository.state.value.signedIn)
    }

    @Test
    fun `one short outage does not cost the title`() = runBlocking {
        signUp()
        failures = 1
        assertEquals("Harbour Lights", catalog.details(ProviderId.TMDB, "tv/7").getOrNull()!!.media.title)
        assertEquals(0, failures)
        assertTrue("and TMDB is still asked", catalog.search("Harbour", null, null).getOrNull()!!.items.any { it.provider == ProviderId.TMDB })
    }

    @Test
    fun `an announced season has no episodes yet, and empty specials are left out`() {
        val seasons = listOf(TmdbSeason(number = 0), PlainJson.decodeFromString<TmdbSeason>(season(1, 2)), TmdbSeason(number = 2))
        val details = TmdbMapper.toDetails(PlainJson.decodeFromString<TmdbTitle>(SERIES), true, seasons, "en", "US")!!
        assertEquals(listOf(1 to 2, 2 to 0), details.seasons.map { it.season.number to it.episodes.size })
        assertEquals(1, details.media.totalSeasons)
    }

    @Test
    fun `descriptions follow the language, and strange links are not opened`() {
        val title = PlainJson.decodeFromString<TmdbTitle>(SERIES.replace("https://www.themoviedb.org/", "https://elsewhere.test/"))
        fun text(language: String) = TmdbMapper.toDetails(title, true, emptyList(), language, "US")!!.media.synopsis
        assertEquals("وصف", text("ar"))
        assertEquals("English text", text("fr"))
        assertNull(TmdbMapper.toExtras(title, true, "US").watch!!.link)
        assertNull("no offers there", TmdbMapper.toExtras(title, true, "MA").watch)
        assertNull(TmdbMapper.splitExternalId("tv/7/../../account"))
    }

    private fun pretendTmdb(chain: okhttp3.Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val path = url.encodedPath
        val body = when {
            url.host == "v3-cinemeta.strem.io" && path.startsWith("/catalog/series/top/search=") ->
                """{"metas":[{"id":"tt0000001","type":"series","name":"Harbour Lights","releaseInfo":"2021–"}]}"""
            url.host == "v3-cinemeta.strem.io" && path == "/meta/series/tt0000001.json" -> CINEMETA
            url.host == "v3-cinemeta.strem.io" -> """{"metas":[]}"""
            url.host == "graphql.anilist.co" -> ANILIST
            url.host != "seenly.test" -> return answer(request, 404, "")
            !path.startsWith("/v1/tmdb/") -> return chain.proceed(request)
            else -> {
                asked += request
                if (failures > 0) return answer(request, 502, """{"error":"source_down"}""").also { failures-- }
                if (tmdbStatus != 200) return answer(request, tmdbStatus, """{"error":"no_key"}""")
                val append = url.queryParameter("append_to_response").orEmpty()
                when (path.removePrefix("/v1/tmdb/")) {
                    "search/multi" -> SEARCH
                    "find/tt0000001" -> """{"movie_results":[],"tv_results":[{"id":7,"name":"Harbour Lights"}]}"""
                    "tv/7" -> if (!append.startsWith("season/")) SERIES else if (!appendsSeasons) """{"id":7}""" else {
                        assertEquals("season/0,season/1,season/2", append)
                        """{"id":7,"season/0":${season(0, 1)},"season/1":${season(1, 2)},"season/2":${season(2, 1)}}"""
                    }
                    "tv/7/season/0" -> season(0, 1)
                    "tv/7/season/1" -> season(1, 2)
                    "tv/7/season/2" -> season(2, 1)
                    else -> return answer(request, 404, """{"error":"not_found"}""")
                }
            }
        }
        return answer(request, 200, body)
    }

    private fun answer(request: Request, status: Int, body: String) = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(status).message("").body(body.toResponseBody("application/json".toMediaType())).build()

    private fun season(number: Int, count: Int) = """{"season_number":$number,"name":"Season $number","air_date":"2021-03-05","episodes":[${
        (1..count).joinToString(",") { """{"episode_number":$it,"season_number":$number,"name":"Part $it","air_date":"2021-03-0$it","runtime":45}""" }
    }]}"""

    private companion object {
        const val ANILIST = """{"data":{"Media":{"id":500,"title":{"english":"Blue Tide"},"format":"TV",
            "recommendations":{"nodes":[{"mediaRecommendation":{"id":501,"title":{"english":"Red Tide"},"format":"TV"}},{"mediaRecommendation":{"id":502,"title":{"english":"Already Here"},"format":"TV"}}]},
            "relations":{"edges":[{"relationType":"CHARACTER","node":{"id":504,"title":{"english":"Cameo"},"format":"TV"}},{"relationType":"SIDE_STORY","node":{"id":503,"title":{"english":"Blue Tide: The Film"},"format":"MOVIE"}}]}}}}"""
        const val SEARCH = """{"page":1,"total_pages":3,"results":[
            {"id":7,"media_type":"tv","name":"Harbour Lights","first_air_date":"2021-03-05","genre_ids":[18],"vote_average":8.1,"vote_count":1200,"original_language":"en"},
            {"id":8,"media_type":"tv","name":"Harbour Anime","first_air_date":"2020-03-05","genre_ids":[16],"vote_count":10,"original_language":"ja"},
            {"id":9,"media_type":"person","name":"Harbour Person"}]}"""
        const val CINEMETA = """{"meta":{"id":"tt0000001","type":"series","name":"Harbour Lights","releaseInfo":"2021–","videos":[
            {"name":"Part 1","season":1,"number":1,"firstAired":"2021-03-01T00:00:00.000Z"},
            {"name":"Part 2","season":1,"number":2,"firstAired":"2021-03-02T00:00:00.000Z"}]}}"""
        const val SERIES = """{"id":7,"name":"Harbour Lights","original_name":"Harbour Lights","original_language":"en","overview":"English text",
            "first_air_date":"2021-03-05","last_air_date":"2022-01-01","status":"Returning Series","episode_run_time":[],"poster_path":"/p.jpg","backdrop_path":null,
            "genres":[{"id":10765,"name":"Sci-Fi & Fantasy"},{"id":18,"name":"Drama"}],"networks":[{"id":1,"name":"Net"}],"created_by":[{"id":1,"name":"Cy"}],
            "vote_average":8.1,"vote_count":1200,"next_episode_to_air":null,
            "seasons":[{"season_number":0,"name":"Specials","episode_count":1,"air_date":null},{"season_number":1,"name":"Season 1","episode_count":2,"air_date":"2021-03-05"},
              {"season_number":2,"name":"Season 2","episode_count":1,"air_date":"2022-01-01"}],
            "external_ids":{"imdb_id":"tt0000001"},
            "aggregate_credits":{"cast":[{"name":"Bo Lind","roles":[{"character":""}],"order":2},{"name":"Ana Reis","roles":[{"character":"Marta"}],"order":1,"profile_path":"/a.jpg"}],"crew":[]},
            "videos":{"results":[{"key":"teaser1234","site":"YouTube","type":"Teaser","official":true},{"key":"fanmade1234","site":"YouTube","type":"Trailer","official":false},
              {"key":"official123","site":"YouTube","type":"Trailer","official":true},{"key":"elsewhere12","site":"Vimeo","type":"Trailer","official":true}]},
            "translations":{"translations":[{"iso_639_1":"ar","data":{"overview":"وصف"}},{"iso_639_1":"fr","data":{"overview":""}}]},
            "recommendations":{"results":[{"id":70,"media_type":"tv","name":"Quay","genre_ids":[18]},{"id":7,"media_type":"tv","name":"Harbour Lights"},
              {"id":71,"media_type":"tv","name":"Anime Quay","genre_ids":[16],"original_language":"ja"}]},
            "watch/providers":{"results":{"US":{"link":"https://www.themoviedb.org/tv/7/watch?locale=US",
              "flatrate":[{"provider_name":"Streamly","logo_path":"/s.jpg","display_priority":1}],"free":[{"provider_name":"Freebie","display_priority":5}],
              "rent":[{"provider_name":"Shop","display_priority":3}],"buy":[{"provider_name":"Shop","display_priority":3}]}}}}"""
    }
}
