package com.seenly.app.data.remote.ratings

import com.seenly.app.TestSupport
import com.seenly.app.core.network.ProviderException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RottenTomatoesClientTest {

    /** Addresses on Rotten Tomatoes, and what Wikidata answers; everything else is not found. */
    private val pages = mutableMapOf<String, String>()
    private var wikidata: List<String>? = emptyList()
    private val asked = mutableListOf<String>()

    private val client = RottenTomatoesClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            asked += if (url.host == "query.wikidata.org") url.queryParameter("query")!! else url.encodedPath
            val answer = if (url.host == "query.wikidata.org") {
                wikidata?.joinToString(",", """{"results":{"bindings":[""", "]}}") { """{"page":{"type":"literal","value":"$it"}}""" }
            } else {
                pages[url.encodedPath.drop(1)]
            }
            val code = if (answer != null) 200 else if (url.host == "query.wikidata.org") 503 else 404
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(answer.orEmpty().toResponseBody("text/html".toMediaType())).build()
        }.build(),
        TestSupport.dispatchers,
    )

    private fun page(name: String, date: String, critics: Int?, audience: Int?, type: String = "TVSeries"): String {
        fun score(value: Int?) = if (value == null) """{"ratingCount":0}""" else """{"ratingCount":9,"scorePercent":"$value%"}"""
        // Without critics the page's own summary holds the audience score, so it must not be read.
        return """
            <script type="application/ld+json">{"@type":"BreadcrumbList"}</script>
            <script type="application/ld+json">
              {"@type":"$type","name":"$name","dateCreated":"$date","aggregateRating":{"ratingValue":"${critics ?: audience}"}}
            </script>
            <script
              id="media-scorecard-json"
              data-json="mediaScorecard"
              type="application/json"
            > {"criticsScore":${score(critics)},"audienceScore":${score(audience)}} </script>
        """
    }

    private fun scores(vararg titles: String, year: Int? = 2016, isSeries: Boolean = true, ids: Map<String, String> = emptyMap()) =
        runBlocking { client.scores(TomatoQuestion(titles.toList(), year, isSeries, ids)) }

    @Test
    fun `Wikidata gives the page of a title with a common name`() {
        wikidata = listOf("tv/heat", "m/heat_1995")
        pages["m/heat_1995"] = page("Heat", "1995-12-15", 84, 94, "Movie")
        assertEquals(TomatoScores(84, 94), scores("Heat", year = 1995, isSeries = false, ids = mapOf("P345" to "tt0113277")))
        assertTrue(asked.first().contains("""wdt:P345 "tt0113277""""))
        assertTrue("the search page is off limits", asked.none { it.contains("search") })
    }

    @Test
    fun `without Wikidata the address is made from the English title`() {
        wikidata = null
        pages["tv/frieren_beyond_journeys_end"] = page("Frieren: Beyond Journey's End", "2023-09-29", 100, 92)
        val found = scores("Sousou no Frieren", "Frieren: Beyond Journey’s End", year = 2023, ids = mapOf("P8729" to "154587"))
        assertEquals(TomatoScores(100, 92), found)
    }

    @Test
    fun `a page of another title or year is not believed`() {
        pages["m/dune"] = page("Dune", "1984-12-14", 36, 65, "Movie")
        assertNull(scores("Dune", year = 2021, isSeries = false))
        pages["m/dune_2021"] = page("Dune (2021)", "2021-10-22", 83, 90, "Movie")
        assertEquals(83, scores("Dune", "Dune: Part One", year = 2021, isSeries = false)?.critics)
        pages["tv/monster"] = page("Monsters", "2004-04-07", 50, 50)
        assertNull(scores("Monster", year = 2004))
        assertNull("no year, no guess", scores("Dune", year = null, isSeries = false))
    }

    @Test
    fun `an audience score is never shown as one of critics`() {
        pages["tv/one_piece"] = page("One Piece", "1999-10-20", critics = null, audience = 92)
        assertEquals(TomatoScores(critics = null, audience = 92), scores("One Piece", year = 1999))
        pages["tv/blue_box"] = page("Blue Box", "2024-10-03", null, null)
        assertNull(scores("Blue Box", year = 2024))
    }

    @Test
    fun `an answer is asked for once`() {
        repeat(2) { assertNull(scores("Unknown Show")) }
        assertEquals(asked.distinct(), asked)
    }

    @Test
    fun `a site that refuses is an error, not an answer`() {
        val refused = RottenTomatoesClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(403).message("").body("".toResponseBody()).build()
            }.build(),
            TestSupport.dispatchers,
        )
        val failure = runCatching { runBlocking { refused.scores(TomatoQuestion(listOf("Loki"), 2021, true)) } }.exceptionOrNull()
        assertEquals(403, (failure as ProviderException.Http).code)
    }
}
