package com.seenly.app.data.remote.ratings

import com.seenly.app.BuildConfig
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.network.ProviderException
import com.seenly.app.core.network.RateLimiter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/** Percentages 0..100. Critics (Tomatometer) and audience (Popcornmeter) are never mixed. */
data class TomatoScores(val critics: Int? = null, val audience: Int? = null)

/** What is known about a title. [ids] are its numbers in other catalogues, by Wikidata property. */
data class TomatoQuestion(
    val titles: List<String>,
    val year: Int?,
    val isSeries: Boolean,
    val ids: Map<String, String> = emptyMap(),
)

/**
 * Best-effort Rotten Tomatoes ratings.
 *
 * Rotten Tomatoes has no open API, and asks programs to stay off its search page (robots.txt).
 * So this never searches. Wikidata, which is free to use, knows the address of the title's page
 * for many IMDb, MyAnimeList, AniList and TMDB numbers. Otherwise the address is made from the
 * title, and only believed when the name and the year on that page agree.
 *
 * One page per title, spaced by a rate limiter; answers are kept while the app runs.
 */
class RottenTomatoesClient(
    private val client: OkHttpClient,
    private val dispatchers: AppDispatchers,
) {

    private val limiter = RateLimiter(maxPerMinute = 20, minIntervalMillis = 1_000)
    private val kept = ConcurrentHashMap<TomatoQuestion, TomatoScores>()

    /** Null when the title has no page there; throws when that could not be found out. */
    suspend fun scores(question: TomatoQuestion): TomatoScores? = withContext(dispatchers.io) {
        kept[question] ?: find(question).also { kept[question] = it ?: TomatoScores() }
    }?.takeIf { it != TomatoScores() }

    private suspend fun find(question: TomatoQuestion): TomatoScores? {
        val known = try {
            address(question)
        } catch (_: ProviderException) {
            null // The title itself may still lead there.
        }
        if (known != null) page(known)?.let { return it.scores }
        if (question.year == null) return null
        return guesses(question.titles, question.year, question.isSeries).firstNotNullOfOrNull { path ->
            page(path)?.takeIf { it.isAbout(question.titles, question.year) }?.scores
        }
    }

    /** Asks Wikidata, by exact number. */
    private suspend fun address(question: TomatoQuestion): String? {
        val ids = question.ids.filter { (property, id) -> PROPERTY.matches(property) && ID.matches(id) }
        if (ids.isEmpty()) return null
        val either = ids.entries.joinToString(" UNION ") { (property, id) -> "{ ?item wdt:$property \"$id\" }" }
        val url = "https://query.wikidata.org/sparql".toHttpUrl().newBuilder()
            .addQueryParameter("format", "json")
            .addQueryParameter("query", "SELECT DISTINCT ?page WHERE { $either ?item wdt:P1258 ?page } LIMIT 10")
            .build()
        return fetch(url.toString(), "application/sparql-results+json")?.let { parseAddress(it, question.isSeries) }
    }

    private suspend fun page(path: String): Page? {
        limiter.acquire()
        return fetch("https://www.rottentomatoes.com/$path", "text/html")?.let(::parsePage)
    }

    private fun fetch(url: String, accept: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Seenly/${BuildConfig.VERSION_NAME}")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Accept", accept)
            .build()
        client.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body?.string()
                response.code == 404 -> null
                else -> throw ProviderException.Http(response.code)
            }
        }
    } catch (failure: IOException) {
        throw ProviderException.Offline(failure)
    }

    internal data class Page(val name: String?, val year: Int?, val scores: TomatoScores) {
        /** Films often came out a year later in the United States. */
        fun isAbout(titles: List<String>, wanted: Int): Boolean =
            name != null && year != null && abs(year - wanted) <= 1 && titles.any { slug(it) == slug(name) }
    }

    internal companion object {
        private const val MAX_GUESSES = 3
        private val PROPERTY = Regex("P\\d+")
        private val ID = Regex("[A-Za-z0-9]+")
        private val PATH = Regex("(m|tv)/[A-Za-z0-9_-]+")
        private val DATA = Regex("<script[^>]*type=\"application/ld\\+json\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
        private val SCORES = Regex("<script[^>]*id=\"media-scorecard-json\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
        private val YEAR_IN_NAME = Regex("\\s*\\(\\d{4}\\)$")
        private val MARKS = Regex("\\p{Mn}+")
        private val APOSTROPHES = Regex("['’‘`]")
        private val OTHER = Regex("[^a-z0-9]+")

        internal fun parseAddress(answer: String, isSeries: Boolean): String? {
            val rows = (read(answer)?.get("results") as? JsonObject)?.get("bindings") as? JsonArray ?: return null
            return rows.mapNotNull { ((it as? JsonObject)?.get("page") as? JsonObject)?.text("value") }
                .filter { PATH.matches(it) && it.startsWith("tv/") == isSeries }
                .minByOrNull { it.length }
        }

        internal fun parsePage(html: String): Page? {
            val about = DATA.findAll(html).mapNotNull { read(it.groupValues[1]) }
                .firstOrNull { it.text("@type") in setOf("Movie", "TVSeries") } ?: return null
            val scores = SCORES.find(html)?.let { read(it.groupValues[1]) }
            return Page(
                name = about.text("name")?.replace(YEAR_IN_NAME, ""),
                year = about.text("dateCreated")?.take(4)?.toIntOrNull(),
                scores = TomatoScores(critics = scores.percent("criticsScore"), audience = scores.percent("audienceScore")),
            )
        }

        /** "Frieren: Beyond Journey's End" is at tv/frieren_beyond_journeys_end. */
        internal fun guesses(titles: List<String>, year: Int, isSeries: Boolean): List<String> {
            val names = titles.map(::slug).filter { it.isNotEmpty() }.distinct()
            val prefix = if (isSeries) "tv/" else "m/"
            return (names.take(2) + names.take(1).map { "${it}_$year" }).map { prefix + it }.take(MAX_GUESSES)
        }

        internal fun slug(title: String): String = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase(Locale.ROOT)
            .replace(APOSTROPHES, "")
            .replace("&", " and ")
            .replace(OTHER, "_")
            .trim('_')

        private fun read(json: String): JsonObject? = try {
            Json.parseToJsonElement(json.trim()) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        }

        private fun JsonObject.text(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull

        private fun JsonElement?.percent(name: String): Int? = ((this as? JsonObject)?.get(name) as? JsonObject)
            ?.text("scorePercent")?.removeSuffix("%")?.toIntOrNull()?.takeIf { it in 0..100 }
    }
}
