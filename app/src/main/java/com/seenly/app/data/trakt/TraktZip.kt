package com.seenly.app.data.trakt

import com.seenly.app.core.network.PlainJson
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeToSequence

/**
 * Reads the ZIP of Trakt's "Raw Export" (`watched-history-1.json` and so on) and of its older
 * backup, which has the same files in folders (`watched/history-movies.json`).
 *
 * Every file is a list. The entries are read one by one, so a history of many years does not have
 * to fit in memory, and one damaged file does not spoil the others.
 */
internal object TraktZip {

    class TooLarge : IOException()
    class NotFromTrakt : IOException()

    fun read(input: InputStream): TraktExport {
        val found = Collected()
        var files = 0
        var known = 0
        ZipInputStream(input.buffered()).use { zip ->
            val limited = Limited(zip, MAX_BYTES)
            val rest = ByteArray(16 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++files > MAX_FILES) throw TooLarge()
                val name = if (entry.isDirectory) null else nameOf(entry.name)
                val use = name?.let(found::reader)
                if (use != null) {
                    known++
                    if (!eachIn(limited, use)) found.incomplete = true
                }
                // Also what is skipped counts towards the limit.
                while (limited.read(rest) >= 0) Unit
            }
        }
        if (known == 0) throw NotFromTrakt()
        return found.export()
    }

    /** "watched-history-1" for both "trakt-export/watched-history-1.json" and "watched/history-1.json". */
    internal fun nameOf(path: String): String? {
        val parts = path.split('/', '\\').filter { it.isNotEmpty() }
        val file = parts.lastOrNull()?.lowercase() ?: return null
        if (!file.endsWith(".json") || file.startsWith("._")) return null
        val name = file.removeSuffix(".json")
        val folder = parts.getOrNull(parts.size - 2)?.lowercase()
        return if (folder in FOLDERS && !name.startsWith("$folder-")) "$folder-$name" else name
    }

    /** False when it is no list, or breaks off. What came before that has been used. */
    @OptIn(ExperimentalSerializationApi::class)
    private fun eachIn(stream: InputStream, use: (JsonObject) -> Unit): Boolean = try {
        PlainJson.decodeToSequence<JsonElement>(stream, DecodeSequenceMode.ARRAY_WRAPPED)
            .forEach { entry -> if (entry is JsonObject) use(entry) }
        true
    } catch (_: SerializationException) {
        false
    }

    private class Limited(source: InputStream, private var left: Long) : FilterInputStream(source) {
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count(it) }

        private fun count(bytes: Int) {
            left -= bytes
            if (left < 0) throw TooLarge()
        }

        /** The ZIP behind it goes on with the next file. */
        override fun close() = Unit
    }

    /** One title while the files are read: each of them knows something else about it. */
    private class Gathered(
        val key: String,
        val series: Boolean,
        val title: String,
        val year: Int?,
        val imdb: String?,
        val tmdb: Long?,
    ) {
        val plays = mutableListOf<TraktPlay>()

        /** From the overview of what was watched: the last time for each (season, number). */
        val lastSeen = mutableMapOf<Pair<Int?, Int?>, Long?>()
        var rating: Int? = null
        var watchlist = false
        var review: String? = null
        var reviewIsSpoiler = false
        var reviewedAt: Long? = null
        var notes: String? = null
        var hidden = false
        var since: Long? = null

        fun knownAt(time: Long?) {
            if (time != null) since = minOf(time, since ?: time)
        }

        fun done(): TraktTitle {
            val played = plays.mapTo(mutableSetOf()) { it.season to it.number }
            val lacking = lastSeen.filterKeys { it !in played }.map { (place, at) -> TraktPlay(place.first, place.second, at = at) }
            return TraktTitle(
                key = key, series = series, title = title, year = year, imdb = imdb, tmdb = tmdb,
                plays = plays + lacking, rating = rating, watchlist = watchlist, review = review,
                reviewIsSpoiler = reviewIsSpoiler, reviewedAt = reviewedAt, notes = notes, hidden = hidden, since = since,
            )
        }
    }

    private class Collected {
        var incomplete = false
        private var leftOut = 0
        private val titles = linkedMapOf<String, Gathered>()
        private val favorites = mutableListOf<Pair<Int, String>>()

        private class ListName(val name: String, val description: String?, val slug: String?)

        /** By Trakt's number of the list. */
        private val listNames = linkedMapOf<String, ListName>()

        /** By that number too, or by the short name where a file lacks the number. */
        private val listItems = linkedMapOf<String, MutableList<Pair<Int, String>>>()
        private val fileNames = mutableMapOf<String, String>()

        /** What to do with each entry of the file [name]; null for a file that says nothing to Seenly. */
        fun reader(name: String): ((JsonObject) -> Unit)? {
            LIST_FILE.matchEntire(name)?.let { match ->
                val id = match.groupValues[1].ifEmpty { match.groupValues[2] }
                fileNames[id] = match.groupValues[2].replace('-', ' ').replaceFirstChar(Char::uppercase)
                val items = listItems.getOrPut(id) { mutableListOf() }
                return each { entry -> title(entry)?.let { items.add((entry.number("rank") ?: Int.MAX_VALUE) to it.key) } }
            }
            // A long list comes in pages: "watched-history-12".
            return when (name.replace(PAGE, "")) {
                "watched-history", "watched-history-movies", "watched-history-shows", "watched-history-episodes" -> ::play
                "watched-movies" -> each { entry ->
                    title(entry, "movie")?.let { it.lastSeen[null to null] = time(entry.text("last_watched_at")) }
                }
                "watched-shows" -> ::watchedShow
                "ratings-movies", "ratings-shows" -> ::rating
                "lists-watchlist" -> each { entry ->
                    title(entry)?.let {
                        it.watchlist = true
                        it.knownAt(time(entry.text("listed_at")))
                    }
                }
                "lists-favorites" -> each { entry ->
                    title(entry)?.let {
                        favorites.add((entry.number("rank") ?: Int.MAX_VALUE) to it.key)
                        it.knownAt(time(entry.text("listed_at")))
                    }
                }
                "lists-lists" -> ::list
                "comments-movies", "comments-shows" -> ::review
                "notes-movies", "notes-shows" -> ::note
                "hidden-progress-watched", "hidden-dropped" -> each { entry -> title(entry, "show")?.hidden = true }
                // Trakt writes this one only when it could not fetch everything.
                "_errors" -> each { incomplete = true }
                in NO_PLACE -> each { leftOut++ }
                else -> null
            }
        }

        private fun each(use: (JsonObject) -> Unit) = use

        /** The film or series of an entry. For an episode or season that is its series. */
        private fun title(entry: JsonObject, only: String? = null): Gathered? {
            val kind = only ?: if (entry["show"] is JsonObject) "show" else "movie"
            val about = entry[kind] as? JsonObject ?: return null
            val name = about.text("title") ?: return null
            val year = about.number("year")
            val ids = about["ids"] as? JsonObject
            val imdb = ids?.text("imdb")?.takeIf { it.matches(IMDB) }
            val tmdb = ids?.text("tmdb")?.toLongOrNull()?.takeIf { it > 0 }
            val series = kind == "show"
            val id = ids?.text("trakt") ?: imdb ?: tmdb?.let { "tmdb$it" } ?: "$name|$year"
            return titles.getOrPut("$kind/$id") { Gathered("$kind/$id", series, name, year, imdb, tmdb) }
        }

        private fun play(entry: JsonObject) {
            val of = title(entry) ?: return
            val at = time(entry.text("watched_at"))
            if (of.series) {
                val episode = entry["episode"] as? JsonObject ?: return
                val number = episode.number("number") ?: return
                of.plays += TraktPlay(episode.number("season"), number, episode.text("title"), at)
            } else {
                of.plays += TraktPlay(at = at)
            }
            of.knownAt(at)
        }

        private fun watchedShow(entry: JsonObject) {
            val of = title(entry, "show") ?: return
            for (season in entry.list("seasons")) {
                for (episode in season.list("episodes")) {
                    val number = episode.number("number") ?: continue
                    of.lastSeen[season.number("number") to number] = time(episode.text("last_watched_at"))
                }
            }
        }

        private fun rating(entry: JsonObject) {
            val of = title(entry) ?: return
            of.rating = entry.number("rating")?.takeIf { it in 1..10 } ?: return
            of.knownAt(time(entry.text("rated_at")))
        }

        private fun list(entry: JsonObject) {
            val ids = entry["ids"] as? JsonObject ?: return
            val name = entry.text("name") ?: return
            val id = ids.text("trakt") ?: ids.text("slug") ?: return
            listNames[id] = ListName(name, entry.text("description"), ids.text("slug"))
        }

        private fun review(entry: JsonObject) {
            val of = title(entry) ?: return
            val comment = entry["comment"] as? JsonObject ?: return
            val text = comment.text("comment")
            // A reply to somebody is no review.
            if (text == null || (comment.number("parent_id") ?: 0) != 0) return
            val kept = of.review
            if (kept != null) leftOut++
            // Seenly keeps one for each title: the longest.
            if (kept != null && kept.length >= text.length) return
            of.review = text
            of.reviewIsSpoiler = comment.text("spoiler") == "true"
            of.reviewedAt = time(comment.text("created_at"))
        }

        private fun note(entry: JsonObject) {
            val of = title(entry) ?: return
            val text = (entry["note"] as? JsonObject)?.text("notes") ?: entry.text("notes") ?: return
            of.notes = listOfNotNull(of.notes, text).joinToString("\n\n")
        }

        fun export() = TraktExport(
            titles = titles.values.map { it.done() },
            favorites = inOrder(favorites),
            lists = lists().filter { it.items.isNotEmpty() },
            leftOut = leftOut,
            incomplete = incomplete,
        )

        private fun lists(): List<TraktList> {
            val left = LinkedHashMap(listItems)
            val named = listNames.map { (id, list) ->
                TraktList(list.name, list.description, inOrder((left.remove(id) ?: list.slug?.let(left::remove)).orEmpty()))
            }
            return named + left.map { (id, items) -> TraktList(fileNames.getValue(id), items = inOrder(items)) }
        }

        private fun inOrder(items: List<Pair<Int, String>>) = items.sortedBy { it.first }.map { it.second }.distinct()
    }

    // Trakt has changed numbers to text and back before, so both are read.

    private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.number(name: String): Int? = text(name)?.toDoubleOrNull()?.toInt()

    private fun JsonObject.list(name: String): List<JsonObject> = (this[name] as? List<*>).orEmpty().filterIsInstance<JsonObject>()

    /** Null for "unknown", and for 1970, which stood for that before. */
    private fun time(text: String?): Long? =
        text?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }?.takeIf { it > A_DAY }

    private const val A_DAY = 24L * 60 * 60 * 1000
    private const val MAX_BYTES = 600L * 1024 * 1024
    private const val MAX_FILES = 20_000
    private val IMDB = Regex("tt\\d{5,10}")
    private val PAGE = Regex("-\\d+$")
    private val LIST_FILE = Regex("lists-list-(?:(\\d+)-)?(.+)")
    private val FOLDERS = setOf("watched", "ratings", "lists", "comments", "notes", "hidden", "collection")
    private val NO_PLACE = setOf(
        "ratings-seasons", "ratings-episodes", "collection-movies", "collection-shows", "comments-seasons",
        "comments-episodes", "notes-seasons", "notes-episodes",
    )
}
