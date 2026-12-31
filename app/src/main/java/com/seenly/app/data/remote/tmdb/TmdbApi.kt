package com.seenly.app.data.remote.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** TMDB by way of our own server (`server/src/tmdb.js`), which adds the key. */
interface TmdbApi {

    @GET("search/{kind}")
    suspend fun search(@Path("kind") kind: String, @Query("query") query: String, @Query("page") page: Int): TmdbPage

    @GET("trending/{kind}/week")
    suspend fun trending(@Path("kind") kind: String, @Query("page") page: Int): TmdbPage

    @GET("find/{imdbId}")
    suspend fun find(@Path("imdbId") imdbId: String, @Query("external_source") source: String = "imdb_id"): TmdbFound

    /** Read as plain JSON, because appended seasons have names like "season/3". */
    @GET("{kind}/{id}")
    suspend fun title(
        @Path("kind") kind: String,
        @Path("id") id: String,
        @Query("append_to_response") append: String,
    ): JsonObject

    @GET("tv/{id}/season/{number}")
    suspend fun season(@Path("id") id: String, @Path("number") number: Int): TmdbSeason
}

/** Every request carries the account's token; [token] is null when signed out. */
internal fun tmdbClient(http: OkHttpClient, token: () -> String?): OkHttpClient = http.newBuilder().apply {
    // First, so everything after it sees the whole request.
    interceptors().add(0, Interceptor { chain ->
        val request = chain.request().newBuilder()
        token()?.let { request.header("Authorization", "Bearer $it") }
        chain.proceed(request.build())
    })
}.build()

@Serializable
data class TmdbPage(
    val page: Int = 1,
    @SerialName("total_pages") val totalPages: Int = 1,
    val results: List<TmdbRow> = emptyList(),
)

@Serializable
data class TmdbFound(
    @SerialName("movie_results") val movies: List<TmdbRow> = emptyList(),
    @SerialName("tv_results") val series: List<TmdbRow> = emptyList(),
)

/** A film has a title and a release date, a series a name and a first air date. */
@Serializable
data class TmdbRow(
    val id: Long = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val poster: String? = null,
    @SerialName("backdrop_path") val backdrop: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("vote_average") val score: Double? = null,
    @SerialName("vote_count") val votes: Int = 0,
    val adult: Boolean = false,
)

@Serializable
data class TmdbTitle(
    val id: Long = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val poster: String? = null,
    @SerialName("backdrop_path") val backdrop: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRuntimes: List<Int> = emptyList(),
    val status: String? = null,
    val genres: List<TmdbNamed> = emptyList(),
    val networks: List<TmdbNamed> = emptyList(),
    @SerialName("production_companies") val companies: List<TmdbNamed> = emptyList(),
    @SerialName("created_by") val creators: List<TmdbNamed> = emptyList(),
    @SerialName("vote_average") val score: Double? = null,
    @SerialName("vote_count") val votes: Int = 0,
    val seasons: List<TmdbSeason> = emptyList(),
    @SerialName("next_episode_to_air") val next: TmdbEpisode? = null,
    // Appended to the same answer.
    @SerialName("external_ids") val ids: TmdbIds = TmdbIds(),
    val credits: TmdbCredits = TmdbCredits(),
    @SerialName("aggregate_credits") val seriesCredits: TmdbCredits = TmdbCredits(),
    val videos: TmdbVideos = TmdbVideos(),
    val translations: TmdbTranslations = TmdbTranslations(),
    @SerialName("watch/providers") val watch: TmdbWatch = TmdbWatch(),
    val recommendations: TmdbPage = TmdbPage(),
)

@Serializable
data class TmdbNamed(val id: Int = 0, val name: String = "")

@Serializable
data class TmdbIds(@SerialName("imdb_id") val imdb: String? = null)

@Serializable
data class TmdbSeason(
    @SerialName("season_number") val number: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
    @SerialName("poster_path") val poster: String? = null,
    val episodes: List<TmdbEpisode> = emptyList(),
)

@Serializable
data class TmdbEpisode(
    @SerialName("episode_number") val number: Int = 0,
    @SerialName("season_number") val season: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("still_path") val still: String? = null,
)

@Serializable
data class TmdbCredits(val cast: List<TmdbPerson> = emptyList(), val crew: List<TmdbPerson> = emptyList())

@Serializable
data class TmdbPerson(
    val name: String = "",
    val character: String? = null,
    /** Series list every part a person played. */
    val roles: List<TmdbRole> = emptyList(),
    val job: String? = null,
    @SerialName("profile_path") val photo: String? = null,
    val order: Int = Int.MAX_VALUE,
)

@Serializable
data class TmdbRole(val character: String? = null)

@Serializable
data class TmdbVideos(val results: List<TmdbVideo> = emptyList())

@Serializable
data class TmdbVideo(
    val key: String = "",
    val site: String = "",
    val type: String = "",
    val official: Boolean = false,
    @SerialName("iso_639_1") val language: String? = null,
)

@Serializable
data class TmdbTranslations(val translations: List<TmdbTranslation> = emptyList())

@Serializable
data class TmdbTranslation(@SerialName("iso_639_1") val language: String = "", val data: Text = Text()) {
    @Serializable
    data class Text(val overview: String? = null)
}

/** By country code. The offers come from JustWatch. */
@Serializable
data class TmdbWatch(val results: Map<String, TmdbOffers> = emptyMap())

@Serializable
data class TmdbOffers(
    val link: String? = null,
    val flatrate: List<TmdbService> = emptyList(),
    val free: List<TmdbService> = emptyList(),
    val ads: List<TmdbService> = emptyList(),
    val rent: List<TmdbService> = emptyList(),
    val buy: List<TmdbService> = emptyList(),
)

@Serializable
data class TmdbService(
    @SerialName("provider_name") val name: String = "",
    @SerialName("logo_path") val logo: String? = null,
    @SerialName("display_priority") val priority: Int = Int.MAX_VALUE,
)
