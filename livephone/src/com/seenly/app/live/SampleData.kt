package com.seenly.app.live

import com.seenly.app.AppContainer
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.GenreEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.MediaGenreCrossRef
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.domain.model.GoalMetric
import com.seenly.app.domain.model.GoalType
import com.seenly.app.domain.model.WatchStatus
import java.time.LocalDate

/** A made-up library, so nothing in the live phone is anyone's real data. */
internal suspend fun AppContainer.addSampleData() {
    val today = LocalDate.now()
    val now = System.currentTimeMillis()

    suspend fun media(title: String, type: String, art: String, ago: Long, seasons: Int? = null) = database.mediaDao().insert(
        MediaEntity(
            type = type, title = title, posterUrl = "$SAMPLE_PICTURE$art", totalSeasons = seasons, runtimeMinutes = 24,
            releaseDate = "2024-10-03", metadataUpdatedAt = now, addedAt = now - ago, lastModifiedAt = now,
            synopsis = "Two students keep meeting in the school gym in the early morning, long before anyone else has arrived.",
        ),
    )

    suspend fun season(mediaId: Long, number: Int, count: Int, airsFrom: LocalDate? = null): List<Long> {
        val id = database.seasonDao().insert(SeasonEntity(mediaId = mediaId, number = number, title = "Season $number", episodeCount = count))
        return (1..count).map { episode ->
            database.episodeDao().insert(
                EpisodeEntity(
                    mediaId = mediaId, seasonId = id, number = episode, runtimeMinutes = 24,
                    title = if (episode % 2 == 1) "The Morning Match" else "Episode $episode",
                    airDate = airsFrom?.plusWeeks(episode - 1L)?.toString(),
                ),
            )
        }
    }

    suspend fun genres(mediaId: Long, vararg names: String) = names.forEach { name ->
        database.mediaDao().insertGenre(GenreEntity(name = name))
        database.mediaDao().linkGenre(MediaGenreCrossRef(mediaId, database.mediaDao().genreIdByName(name)!!))
    }

    val oni = media("Tougen Anki", "ANIME_SERIES", "oni", 9)
    season(oni, 1, 24).take(2).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(4)) }
    val blue = media("Blue Box", "ANIME_SERIES", "blue", 8, 2)
    season(blue, 1, 25)
    season(blue, 2, 12, today.minusWeeks(10).plusDays(1)).take(8).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(3)) }
    genres(blue, "Drama", "Romance")
    val tokyo = media("Tokyo Revengers", "ANIME_SERIES", "tokyo", 7, 4)
    (1..3).forEach { number -> season(tokyo, number, 13).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(20)) } }
    season(tokyo, 4, 13, today.minusWeeks(5).plusDays(3)).take(2).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(1)) }
    listOf("field" to "Frieren", "lantern" to "Spirited Away", "dune" to "Dune").forEach { (art, title) ->
        watchRepository.setStatus(media(title, "MOVIE", art, 1), WatchStatus.PLAN_TO_WATCH)
    }
    listOf(Triple("Arrival", "field", 5L), Triple("Paprika", "lantern", 9L), Triple("Heat", "dune", 14L), Triple("Akira", "tokyo", 44L))
        .forEachIndexed { index, (title, art, ago) ->
            val id = database.mediaDao().insert(
                MediaEntity(
                    type = if (index % 2 == 0) "MOVIE" else "ANIME_MOVIE", title = title, posterUrl = "$SAMPLE_PICTURE$art",
                    runtimeMinutes = 110 + 20 * index, personalRating = 9.5 - index / 2.0, metadataUpdatedAt = now,
                    addedAt = now - 100 - index, lastModifiedAt = now, reviewUpdatedAt = now, reviewIsSpoiler = index == 1,
                    review = if (index < 2) "It stays with you for days. The ending changes everything that came before it." else null,
                ),
            )
            watchRepository.markMovieWatched(id, today.minusDays(ago))
            genres(id, "Drama", if (index % 2 == 0) "Science fiction" else "Mystery")
        }
    val severance = media("Severance", "TV_SERIES", "blue", 30, 2)
    season(severance, 1, 9).forEachIndexed { index, id -> watchRepository.markEpisodeWatched(id, today.minusDays(6L + index)) }
    season(severance, 2, 10)
    watchRepository.setStatus(severance, WatchStatus.ON_HOLD)
    goalsRepository.saveGoal(GoalType.MONTHLY, GoalMetric.EPISODES, 60)
    goalsRepository.saveGoal(GoalType.YEARLY, GoalMetric.MOVIES, 20)
}
