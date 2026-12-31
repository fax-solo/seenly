package com.seenly.app.data.remote.tmdb

import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.network.PlainJson
import com.seenly.app.core.network.ProviderException
import com.seenly.app.core.network.RateLimiter
import com.seenly.app.core.network.rateLimitedCall
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.providers.MetadataProvider
import com.seenly.app.domain.providers.Paged
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.providers.ProviderMediaDetails
import com.seenly.app.domain.providers.ProviderRelation
import com.seenly.app.domain.providers.TitleExtras
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.LocalDate

/**
 * Films and series from TMDB: exact dates, cast, trailers and where to watch. Our server holds
 * the key and answers only signed-in phones, so without an account the other sources do the work.
 */
class TmdbProvider(
    private val api: TmdbApi,
    private val dispatchers: AppDispatchers,
    private val signedIn: () -> Boolean,
    /** Language of the app ("ar") and country of the phone ("MA"). */
    private val language: suspend () -> String,
    private val country: () -> String,
    private val now: () -> Long = System::currentTimeMillis,
) : MetadataProvider {

    override val id: ProviderId = ProviderId.TMDB
    override val displayName: String = "TMDB"
    override val attributionKey: String = "tmdb"
    override val requiresCredential: Boolean = true

    private val limiter = RateLimiter(maxPerMinute = 120)

    @Volatile
    private var quietUntil = 0L

    /** After a failure of the server or its key, the others are not kept waiting for a while. */
    override fun isConfigured(): Boolean = signedIn() && now() >= quietUntil

    /** Searches are asked once, since the other sources answer too. A title has only this one. */
    private suspend fun <T> ask(attempts: Int = 1, block: suspend () -> T): T = try {
        rateLimitedCall(limiter, dispatchers, attempts) { block() }
    } catch (failure: ProviderException.Http) {
        if (failure.code >= 500) quietUntil = now() + QUIET_MS
        throw failure
    }

    override suspend fun search(query: String, type: MediaType?, page: Int): Paged<ProviderMedia> {
        val clean = query.trim().take(200)
        val kind = kind(type)
        if (clean.isEmpty() || kind == null) return Paged(emptyList(), page, false)
        return rows(ask { api.search(if (kind == "all") "multi" else kind, clean, page) }, kind, page)
    }

    override suspend fun trending(type: MediaType?, page: Int): Paged<ProviderMedia> {
        val kind = kind(type) ?: return Paged(emptyList(), page, false)
        return rows(ask { api.trending(kind, page) }, kind, page)
    }

    /** Null for anime: AniList answers that. */
    private fun kind(type: MediaType?): String? = when {
        type == null -> "all"
        type.category == MediaCategory.ANIME -> null
        type.hasEpisodes -> "tv"
        else -> "movie"
    }

    private fun rows(answer: TmdbPage, kind: String, page: Int) = Paged(
        items = answer.results.mapNotNull { row ->
            val isSeries = when (if (kind == "all") row.mediaType else kind) {
                "tv" -> true
                "movie" -> false
                else -> return@mapNotNull null // People.
            }
            if (TmdbMapper.isAnime(row.genreIds, row.originalLanguage)) null else TmdbMapper.toProviderMedia(row, isSeries)
        },
        page = page,
        hasMore = page < answer.totalPages,
    )

    override suspend fun upcoming(from: LocalDate, to: LocalDate): List<ProviderMedia> = emptyList()

    override suspend fun related(externalId: String): List<ProviderRelation> = emptyList()

    override suspend fun details(externalId: String): ProviderMediaDetails {
        val (kind, id) = split(externalId)
        val isSeries = kind == "tv"
        val title = title(kind, id)
        val seasons = if (isSeries) seasons(id, title.seasons) else emptyList()
        return TmdbMapper.toDetails(title, isSeries, seasons, language(), country())
            ?: throw ProviderException.Parse("unmappable title")
    }

    /** Cast, trailer and where to watch. */
    suspend fun extras(externalId: String): TitleExtras {
        val (kind, id) = split(externalId)
        return TmdbMapper.toExtras(title(kind, id), isSeries = kind == "tv", country = country())
    }

    /** TMDB's own id for a title known by its IMDb id. */
    suspend fun findByImdb(imdbId: String, isSeries: Boolean): String? {
        if (!imdbId.matches(IMDB)) return null
        val found = ask { api.find(imdbId) }
        return (if (isSeries) found.series else found.movies).firstOrNull()?.let { TmdbMapper.externalId(isSeries, it.id) }
    }

    private fun split(externalId: String) =
        TmdbMapper.splitExternalId(externalId) ?: throw ProviderException.Parse("invalid tmdb id")

    private suspend fun title(kind: String, id: String): TmdbTitle =
        PlainJson.decodeFromJsonElement(ask(TWICE) { api.title(kind, id, if (kind == "tv") SERIES_PARTS else FILM_PARTS) })

    /** Many seasons fit in one answer. Any that did not come along is asked for by itself. */
    private suspend fun seasons(id: String, listed: List<TmdbSeason>): List<TmdbSeason> {
        val wanted = listed.filter { (it.episodeCount ?: 0) > 0 }.map { it.number }.distinct()
        val whole = mutableMapOf<Int, TmdbSeason>()
        for (part in wanted.chunked(SEASONS_AT_ONCE)) {
            val answer: JsonObject = ask(TWICE) { api.title("tv", id, part.joinToString(",") { "season/$it" }) }
            whole += TmdbMapper.appendedSeasons(answer)
        }
        for (number in wanted - whole.keys) whole[number] = ask(TWICE) { api.season(id, number) }
        return listed.map { season ->
            whole[season.number]?.let { it.copy(number = season.number, poster = it.poster ?: season.poster) } ?: season
        }
    }

    private companion object {
        const val SERIES_PARTS = "external_ids,aggregate_credits,videos,translations,watch/providers,recommendations"
        const val FILM_PARTS = "external_ids,credits,videos,translations,watch/providers,recommendations"
        const val SEASONS_AT_ONCE = 10
        const val TWICE = 2
        const val QUIET_MS = 5 * 60_000L
        val IMDB = Regex("tt\\d{5,10}")
    }
}
