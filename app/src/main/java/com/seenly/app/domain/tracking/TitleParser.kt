package com.seenly.app.domain.tracking

import java.net.URLDecoder
import java.text.Normalizer

/** What a player's own words say is playing. */
data class DetectedTitle(
    val title: String,
    val season: Int? = null,
    val episode: Int? = null,
)

/**
 * Turns what a web page, streaming app or video file calls itself into a title, season and
 * episode. The rules are the ones the browser extension uses, with file names added.
 */
object TitleParser {

    private const val SEP = """[\s,:|·•.\-–—]*"""
    private const val NUM = """(\d{1,4})(?!\d|\.\d)"""
    private val LATIN = setOf(RegexOption.IGNORE_CASE)

    private val ARABIC_ORDINALS =
        listOf("الأول", "الثاني", "الثالث", "الرابع", "الخامس", "السادس", "السابع", "الثامن", "التاسع", "العاشر")

    private val seasonAndEpisode = listOf(
        Regex("""\bS(\d{1,2})$SEP(?:E(?:p(?:isode)?\.?)?)?\s*$NUM""", LATIN),
        Regex("""\bSeason\s*(\d{1,2})$SEP(?:Episode|Ep\.?|E)\s*$NUM""", LATIN),
        Regex("""(?<!\d)(\d{1,2})x(\d{2,3})(?!\d)""", LATIN),
        Regex("""(?:الموسم|موسم)\s*(\d{1,2})$SEP(?:الحلقة|حلقة|الحلقه|حلقه)\s*$NUM"""),
    )
    private val episodeOnly = listOf(
        Regex("""\b(?:Episode|Epis[oó]dio|Episodio|[ÉéE]pisode|Folge|Ep\.?)\s*#?\s*$NUM""", LATIN),
        Regex("""(?:الحلقة|حلقة|الحلقه|حلقه)\s*$NUM"""),
        Regex("""第\s*(\d{1,4})\s*[話话集]"""),
        Regex("""(?<![\p{L}\d])E$NUM"""),
    )
    private val seasonOnly = listOf(
        Regex("""\bSeason\s*(\d{1,2})\b""", LATIN),
        Regex("""\b(\d{1,2})(?:st|nd|rd|th)\s+Season\b""", LATIN),
        Regex("""(?:الموسم|موسم)\s*(\d{1,2})"""),
        Regex("""(?<![\p{L}\d])S(\d{1,2})(?![\p{L}\d])"""),
    )
    private val splitSeason =
        Regex("""(?:Season\s*\d+|\d(?:st|nd|rd|th) Season)\s*[:,\-]?\s*(?:Part|Cour)\s*\d""", LATIN)

    private val noise = Regex(
        """\b(?:watch(?:ing)?|online|free|full (?:movie|episode)|in hd|hd|1080p|720p|english|eng|subbed|dubbed|sub(?:title)?s?|dub|streaming|stream|official|anime)\b""",
        LATIN,
    )
    private val noiseArabic =
        Regex("""(?:مشاهدة|مسلسل|انمي|أنمي|فيلم|مترجمة|مترجم|مدبلجة|مدبلج|اون لاين|أون لاين|كاملة|كامل|بجودة عالية)""")
    private val leadIn =
        Regex("""^\s*(?:watch(?:ing)?|مشاهدة(?:\s+(?:مسلسل|انمي|أنمي|فيلم))?|انمي|أنمي|مسلسل|فيلم)\s+""", LATIN)
    private val leadOut = Regex(
        """[\s(\[]*(?:(?:english|eng)\s+)?(?:subbed|dubbed|sub|dub|online(?:\s+free)?|(?:watch\s+)?full movie|in hd|مترجمة?|مدبلجة?|اون لاين|أون لاين)[\s)\]]*(?:online(?:\s+free)?)?\s*$""",
        LATIN,
    )
    private val edges = Regex("""^[\s:|,.\-–—]+|[\s:|,\-–—(\[]+$""")
    private val leadingMarks = Regex("""^[\s:|,.\-–—]+""")
    private val segmentBreak = Regex("""\s+[|·•–—\-]\s+|\s*\|\s*""")
    private val emptyBrackets = Regex("""\(\s*\)|\[\s*]""")
    private val onSite = Regex("""^(?:on|at) """, LATIN)
    private val spaces = Regex("""\s+""")
    private val smallWords = setOf("on", "at", "in", "and", "with")

    private val videoFile = Regex("""\.(?:mkv|mp4|m4v|avi|webm|mov|ts|wmv|flv|3gp|ogv)$""", LATIN)
    private val technical = Regex(
        """[(\[]?\b(?:\d{3,4}p|[48]k|uhd|x\.?26[45]|h\.?26[45]|hevc|av1|xvid|web[ \-]?(?:dl|rip)?|blu-?ray|b[dr]rip|dvdrip|hdtv|remux|10bit|aac|flac|multi|dual audio)\b.*$""",
        LATIN,
    )
    private val fileEpisode = Regex("""^(.*\S)\s+-\s+(\d{1,4})(?:v\d)?(?=\s|$|\[|\()""")
    private val fileNumber = Regex("""^(.*[^\d\s])\s+(\d{2,3})(?:v\d)?$""")
    private val fileYear = Regex("""^(.+?)\s*[(\[]?\b(?:19|20)\d{2}\b[)\]]?\s*$""")

    fun normalize(text: String?): String = Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFKD)
        .replace(Regex("""\p{M}"""), "")
        .lowercase()
        .replace("&", " and ")
        .replace(Regex("""['’`]"""), "")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
        .removePrefix("the ")

    /** 0..1: 1 means the same words, otherwise how many letter pairs they share. */
    fun similarity(a: String?, b: String?): Double {
        val x = normalize(a).replace(" ", "")
        val y = normalize(b).replace(" ", "")
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (x.length < 2 || y.length < 2) return 0.0
        val pairs = x.zipWithNext().groupingBy { it }.eachCount().toMutableMap()
        val shared = y.zipWithNext().count { pair ->
            val left = pairs[pair] ?: 0
            if (left > 0) pairs[pair] = left - 1
            left > 0
        }
        return minOf(0.99, 2.0 * shared / (x.length + y.length - 2))
    }

    /**
     * Reads the lines a player shows. [title] is its main line, [others] are the lines around it
     * (artist, album, subtitle), and [address] is the web page, when the browser gives it.
     */
    fun detect(title: String, others: List<String> = emptyList(), host: String? = null, path: String? = null): DetectedTitle {
        val main = parse(title, host)
        val rest = others.filter { it.isNotBlank() && it != title }
        if (main.episode != null) {
            // "E2 - The Truth" by "TOUGEN ANKI": the series is on the other line.
            val series = if (main.leads) rest.map { parse(it, host) }.firstOrNull { it.title.isNotEmpty() } else null
            val name = series?.title ?: main.title.ifEmpty { fromAddress(path)?.title.orEmpty() }
            return DetectedTitle(name, main.season ?: series?.season, main.episode)
        }
        // "Dark" with "S1:E3 Past and Present" on the line below.
        rest.map { parse(it, host) }.firstOrNull { it.episode != null }?.let { found ->
            return DetectedTitle(main.title.ifEmpty { found.title }, found.season ?: main.season, found.episode)
        }
        fromAddress(path)?.let { found ->
            return DetectedTitle(found.title.ifEmpty { main.title }, found.season, found.episode)
        }
        return DetectedTitle(main.title, main.season, null)
    }

    /** [leads] is true when the episode number came first, so the title may stand elsewhere. */
    internal data class Parsed(val title: String, val season: Int?, val episode: Int?, val leads: Boolean = false)

    internal fun parse(text: String?, host: String? = null): Parsed {
        val prepared = prepare(text)
        if (prepared.isEmpty()) return Parsed("", null, null)
        val isFile = looksLikeFile(prepared)
        val value = if (isFile) tidyFileName(prepared) else prepared
        var season: Int? = null
        var episode: Int? = null
        var match = seasonAndEpisode.firstNotNullOfOrNull { it.find(value) }
        if (match != null) {
            season = match.groupValues[1].toInt()
            episode = match.groupValues[2].toInt()
        } else {
            match = episodeOnly.firstNotNullOfOrNull { it.find(value) }
            episode = match?.groupValues?.get(1)?.toInt()
        }
        var before = if (match != null) value.substring(0, match.range.first) else value
        val after = if (match != null) value.substring(match.range.last + 1) else ""
        if (match == null && isFile) {
            (fileEpisode.find(value) ?: fileNumber.find(value))?.let {
                before = it.groupValues[1]
                episode = it.groupValues[2].toInt()
            }
            if (episode == null) fileYear.find(value)?.let { before = it.groupValues[1] }
        }
        // "Season 3 Part 2" is the name of one catalogue entry, so it stays in the title.
        if (season == null && !splitSeason.containsMatchIn(before)) {
            val found = seasonOnly.firstNotNullOfOrNull { pattern ->
                pattern.find(before)?.takeIf { it.range.first > 0 || match != null }
            }
            if (found != null) {
                season = found.groupValues[1].toInt()
                before = before.replaceRange(found.range, " ")
            }
        }
        val title = clean(before, host)
        val leads = title.isEmpty() && episode != null
        return Parsed(if (leads) clean(after.replace(leadingMarks, ""), host) else title, season, episode, leads)
    }

    /** /watch/tougen-anki-episode-2 or /show/dark/season-1/episode-3 */
    internal fun fromAddress(path: String?): Parsed? {
        val decoded = runCatching { URLDecoder.decode(path.orEmpty().replace("+", " "), "UTF-8") }.getOrNull() ?: return null
        val text = decoded.split('/')
            .filterNot { it.isEmpty() || addressWord.matches(it) }
            .joinToString(" ")
            .replace(Regex("""\.(?:html?|php)$""", LATIN), "")
            .replace(Regex("""[-_]+"""), " ")
        return parse(text).takeIf { it.episode != null }
    }

    private val addressWord =
        Regex("""(?:watch|videos?|play|episodes?|series|anime|show|tv|movies?|[a-z]{2}(?:-[a-z]{2})?)""", LATIN)

    private fun prepare(text: String?): String {
        var value = Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFC)
            .map { if (it in '٠'..'٩') '0' + (it - '٠') else it }.joinToString("")
            .replace(Regex("""[\u200e\u200f\u202a-\u202e]"""), "")
            .replace(Regex("""^\(\d+\)\s*"""), "")
            .replace(spaces, " ")
            .trim()
        ARABIC_ORDINALS.forEachIndexed { index, word -> value = value.replace("الموسم $word", "الموسم ${index + 1}") }
        return value.take(300)
    }

    private fun looksLikeFile(text: String) = videoFile.containsMatchIn(text) ||
        (text.startsWith("[") && text.indexOf(']') in 2..40) ||
        (' ' !in text && text.count { it == '.' || it == '_' } >= 2)

    /** "[Group] Tougen Anki - 02 (1080p) [A1B2].mkv" becomes "Tougen Anki - 02". */
    private fun tidyFileName(name: String): String {
        var value = name.replace(videoFile, "").replace(Regex("""^(?:\[[^\]]*]\s*)+"""), "")
        value = value.replace('_', ' ')
        if (' ' !in value.trim()) value = value.replace('.', ' ')
        val cut = technical.find(value)
        if (cut != null && cut.range.first > 0) value = value.substring(0, cut.range.first)
        return value.replace(Regex("""\[[^\]]*]"""), " ").replace(spaces, " ").trim()
    }

    /** Drops "- SiteName" endings and the usual streaming words. */
    internal fun clean(text: String, host: String? = null): String {
        val labels = host.orEmpty().removePrefix("www.").split('.')
        val site = (if (labels.size > 1) labels.dropLast(1) else labels)
            .map { normalize(it).replace(" ", "") }.filter { it.length > 2 }
        val kept = text.split(segmentBreak).mapNotNull { segment ->
            val bare = segment.replace(noise, " ").replace(noiseArabic, " ").replace(emptyBrackets, " ")
                .replace(spaces, " ").trim()
            val words = normalize(bare).split(' ').filter { it.isNotEmpty() && it !in smallWords }
            val isSite = words.isEmpty() || words.joinToString("") in site || onSite.containsMatchIn(bare)
            if (isSite) null else segment to bare
        }
        val (segment, bare) = kept.firstOrNull() ?: return ""
        // Keep the original wording when removing noise would eat a real title ("Free Guy").
        return segment.replace(leadIn, "").replace(leadOut, "").replace(edges, "").trim().ifEmpty { bare }
    }
}
