package com.seenly.app.data.remote.tmdb

import com.seenly.app.core.network.PlainJson
import com.seenly.app.core.time.IsoDates.toLocalDateOrNull
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.providers.CastMember
import com.seenly.app.domain.providers.ProviderEpisode
import com.seenly.app.domain.providers.ProviderLink
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.domain.providers.ProviderSeason
import com.seenly.app.domain.providers.ProviderSeasonBundle
import com.seenly.app.domain.providers.StreamingService
import com.seenly.app.domain.providers.TitleExtras
import com.seenly.app.domain.providers.WatchOptions
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/** TMDB -> domain mapping. Pure functions, unit tested with fixtures. */
object TmdbMapper {

    private const val ANIMATION = 16
    private const val DOCUMENTARY = 99
    private const val MAX_CAST = 15

    fun picture(path: String?, size: String): String? =
        path?.takeIf { it.startsWith("/") }?.let { "https://image.tmdb.org/t/p/$size$it" }

    fun externalId(isSeries: Boolean, id: Long) = (if (isSeries) "tv/" else "movie/") + id

    /** "tv" and "42" for "tv/42"; null for anything else. */
    fun splitExternalId(externalId: String): Pair<String, String>? =
        Regex("(tv|movie)/(\\d{1,9})").matchEntire(externalId)?.let { it.groupValues[1] to it.groupValues[2] }

    /** Japanese animation is left to AniList, which knows its seasons better. */
    fun isAnime(genres: List<Int>, language: String?) = ANIMATION in genres && language == "ja"

    fun toProviderMedia(row: TmdbRow, isSeries: Boolean): ProviderMedia? {
        val title = (if (isSeries) row.name else row.title)?.takeIf { it.isNotBlank() } ?: return null
        if (row.id <= 0 || row.adult) return null
        return ProviderMedia(
            provider = ProviderId.TMDB,
            externalId = externalId(isSeries, row.id),
            type = type(isSeries, row.genreIds, row.originalLanguage),
            title = title,
            originalTitle = (if (isSeries) row.originalName else row.originalTitle)?.takeIf { it != title },
            synopsis = row.overview?.takeIf { it.isNotBlank() },
            posterUrl = picture(row.poster, "w500"),
            backdropUrl = picture(row.backdrop, "w1280"),
            releaseDate = (if (isSeries) row.firstAirDate else row.releaseDate).toLocalDateOrNull(),
            score = row.score?.takeIf { row.votes > 0 },
            popularity = row.votes.toDouble(),
        )
    }

    private fun type(isSeries: Boolean, genres: List<Int>, language: String?) = MediaType.resolve(
        isSeries = isSeries,
        isAnimation = ANIMATION in genres,
        isAnime = isAnime(genres, language),
        isDocumentary = DOCUMENTARY in genres,
    )

    /** Seasons that came along in the same answer, under names like "season/3". */
    fun appendedSeasons(answer: JsonObject): Map<Int, TmdbSeason> = answer.entries.mapNotNull { (name, value) ->
        val number = name.removePrefix("season/").takeIf { it != name }?.toIntOrNull() ?: return@mapNotNull null
        runCatching { PlainJson.decodeFromJsonElement<TmdbSeason>(value) }.getOrNull()
            ?.takeIf { it.episodes.isNotEmpty() }?.let { number to it }
    }.toMap()

    fun toDetails(
        title: TmdbTitle,
        isSeries: Boolean,
        seasons: List<TmdbSeason>,
        language: String,
        country: String,
    ): ProviderMediaDetails? {
        val name = (if (isSeries) title.name else title.title)?.takeIf { it.isNotBlank() } ?: return null
        val genreIds = title.genres.map { it.id }
        val bundles = bundles(seasons)
        val regular = bundles.filter { it.season.number != null }.flatMap { it.episodes }
        val imdb = title.ids.imdb?.takeIf { it.startsWith("tt") }
        val media = ProviderMedia(
            provider = ProviderId.TMDB,
            externalId = externalId(isSeries, title.id),
            type = type(isSeries, genreIds, title.originalLanguage),
            title = name,
            originalTitle = (if (isSeries) title.originalName else title.originalTitle)?.takeIf { it != name },
            synopsis = overview(title, language),
            posterUrl = picture(title.poster, "w500"),
            backdropUrl = picture(title.backdrop, "w1280"),
            releaseDate = (if (isSeries) title.firstAirDate else title.releaseDate).toLocalDateOrNull(),
            endDate = title.lastAirDate.toLocalDateOrNull()?.takeIf { title.status == "Ended" || title.status == "Canceled" },
            runtimeMinutes = if (isSeries) {
                title.episodeRuntimes.firstOrNull() ?: regular.mapNotNull { it.runtimeMinutes }.sorted().let { it.getOrNull(it.size / 2) }
            } else {
                title.runtime?.takeIf { it > 0 }
            },
            totalSeasons = bundles.count { it.season.number != null && it.episodes.isNotEmpty() }.takeIf { isSeries && it > 0 },
            totalEpisodes = regular.size.takeIf { isSeries && it > 0 },
            studio = (if (isSeries) title.networks else title.companies).firstOrNull()?.name,
            genres = genres(title.genres.map { it.name }),
            score = title.score?.takeIf { title.votes > 0 },
            popularity = title.votes.toDouble(),
            statusText = title.status,
            nextEpisodeAirDate = title.next?.airDate.toLocalDateOrNull(),
            nextEpisodeNumber = title.next?.number,
            imdbId = imdb,
        )
        val extras = toExtras(title, isSeries, country)
        return ProviderMediaDetails(
            media = media,
            seasons = bundles,
            cast = extras.cast.map { it.name },
            directors = if (isSeries) title.creators.map { it.name } else title.credits.crew.filter { it.job == "Director" }.map { it.name },
            // The same title at IMDb, so one that came from Cinemeta is recognised.
            additionalLinks = listOfNotNull(
                imdb?.let { ProviderLink(ProviderId.CINEMETA, (if (isSeries) "series/" else "movie/") + it) },
            ),
            extras = extras,
        )
    }

    private fun bundles(seasons: List<TmdbSeason>): List<ProviderSeasonBundle> {
        var absolute = 0
        // An announced season is shown without episodes; empty specials are nothing to show.
        val listed = seasons.filter { it.number > 0 || it.episodes.isNotEmpty() || (it.episodeCount ?: 0) > 0 }
        return listed.sortedBy { it.number }.map { season ->
            val episodes = season.episodes.filter { it.number > 0 }.sortedBy { it.number }.map { episode ->
                ProviderEpisode(
                    number = episode.number,
                    absoluteNumber = if (season.number > 0) ++absolute else null,
                    title = episode.name?.takeIf { it.isNotBlank() },
                    synopsis = episode.overview?.takeIf { it.isNotBlank() },
                    runtimeMinutes = episode.runtime?.takeIf { it > 0 },
                    airDate = episode.airDate.toLocalDateOrNull(),
                    stillUrl = picture(episode.still, "w300"),
                )
            }
            ProviderSeasonBundle(
                season = ProviderSeason(
                    number = season.number.takeIf { it > 0 },
                    title = season.name?.takeIf { it.isNotBlank() },
                    synopsis = season.overview?.takeIf { it.isNotBlank() },
                    episodeCount = episodes.size.takeIf { it > 0 } ?: season.episodeCount,
                    airDate = season.airDate.toLocalDateOrNull(),
                    endDate = episodes.mapNotNull { it.airDate }.maxOrNull(),
                    posterUrl = picture(season.poster, "w500"),
                ),
                episodes = episodes,
            )
        }
    }

    /** In the app's language when someone translated it, otherwise in English. */
    private fun overview(title: TmdbTitle, language: String): String? =
        title.translations.translations.firstOrNull { it.language == language && !it.data.overview.isNullOrBlank() }?.data?.overview
            ?: title.overview?.takeIf { it.isNotBlank() }

    /** The names the other catalogues use, so one taste is not counted as two genres. */
    fun genres(names: List<String>): List<String> = names.flatMap { name ->
        when (name) {
            "Action & Adventure" -> listOf("Action", "Adventure")
            "Sci-Fi & Fantasy" -> listOf("Sci-Fi", "Fantasy")
            "Science Fiction" -> listOf("Sci-Fi")
            "War & Politics" -> listOf("War")
            "Kids" -> listOf("Family")
            "Reality" -> listOf("Reality-TV")
            "Talk" -> listOf("Talk-Show")
            else -> listOf(name)
        }
    }.filter { it.isNotBlank() }.distinct()

    fun toExtras(title: TmdbTitle, isSeries: Boolean, country: String): TitleExtras {
        val people = (if (isSeries) title.seriesCredits else title.credits).cast.sortedBy { it.order }
        return TitleExtras(
            cast = people.filter { it.name.isNotBlank() }.distinctBy { it.name }.take(MAX_CAST).map { person ->
                CastMember(
                    name = person.name,
                    role = (person.character ?: person.roles.firstOrNull()?.character)?.takeIf { it.isNotBlank() },
                    photoUrl = picture(person.photo, "w185"),
                )
            },
            trailerUrl = title.videos.results
                .filter { it.site == "YouTube" && it.type in TRAILERS && it.key.matches(VIDEO) }
                .minWithOrNull(compareBy({ TRAILERS.indexOf(it.type) }, { !it.official }, { it.language != "en" }))
                ?.let { "https://www.youtube.com/watch?v=${it.key}" },
            watch = title.watch.results[country]?.let { offers ->
                fun services(vararg lists: List<TmdbService>) = lists.asList().flatten().filter { it.name.isNotBlank() }
                    .sortedBy { it.priority }.distinctBy { it.name }.map { StreamingService(it.name, picture(it.logo, "w92")) }
                WatchOptions(
                    country = country,
                    link = offers.link?.takeIf { it.startsWith("https://www.themoviedb.org/") },
                    stream = services(offers.flatrate, offers.free, offers.ads),
                    rentOrBuy = services(offers.rent, offers.buy),
                ).takeIf { it.stream.isNotEmpty() || it.rentOrBuy.isNotEmpty() }
            },
            related = title.recommendations.results
                .filterNot { isAnime(it.genreIds, it.originalLanguage) }
                .mapNotNull { toProviderMedia(it, isSeries) },
        )
    }

    private val TRAILERS = listOf("Trailer", "Teaser")
    private val VIDEO = Regex("[A-Za-z0-9_-]{6,20}")
}
