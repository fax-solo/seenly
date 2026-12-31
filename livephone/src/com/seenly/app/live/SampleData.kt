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

    suspend fun media(title: String, type: String, art: String, ago: Long, seasons: Int? = null, minutes: Int = 24, year: Int = 2024) = database.mediaDao().insert(
        MediaEntity(
            type = type, title = title, posterUrl = "$SAMPLE_PICTURE$art", totalSeasons = seasons, runtimeMinutes = minutes,
            backdropUrl = "$SAMPLE_PICTURE$art/wide".takeIf { SampleArt.hasWide(art) },
            releaseDate = "${YEARS[title] ?: year}-10-03", metadataUpdatedAt = now, addedAt = now - ago, lastModifiedAt = now,
            synopsis = SUMMARIES[title], imdbRating = SCORES[title], malRating = SCORES[title]?.takeIf { type.startsWith("ANIME") }?.minus(0.3),
            ratingsUpdatedAt = now,
        ),
    )

    suspend fun season(mediaId: Long, number: Int, count: Int, airsFrom: LocalDate? = null, still: String? = null): List<Long> {
        val id = database.seasonDao().insert(SeasonEntity(mediaId = mediaId, number = number, title = "Season $number", episodeCount = count))
        return (1..count).map { episode ->
            database.episodeDao().insert(
                EpisodeEntity(
                    mediaId = mediaId, seasonId = id, number = episode, runtimeMinutes = 24,
                    title = EPISODE_NAMES.getOrNull(episode - 1) ?: "Episode $episode",
                    airDate = airsFrom?.plusWeeks(episode - 1L)?.toString(),
                    stillUrl = still?.takeIf { SampleArt.hasStill(it, episode) }?.let { "$SAMPLE_PICTURE$it/$episode" },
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
    season(blue, 2, 12, today.minusWeeks(10).plusDays(1), still = "blue").take(8).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(3)) }
    genres(blue, "Drama", "Romance")
    genres(oni, "Action", "Fantasy")
    val tokyo = media("Tokyo Revengers", "ANIME_SERIES", "tokyo", 7, 4)
    genres(tokyo, "Action", "Drama")
    (1..3).forEach { number -> season(tokyo, number, 13).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(20)) } }
    season(tokyo, 4, 13, today.minusWeeks(5).plusDays(3), still = "tokyo").take(2).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(1)) }
    listOf(Triple("Your Name", "field", 2016), Triple("Spirited Away", "lantern", 2001), Triple("Dune: Part Two", "dune", 2024)).forEach { (title, art, year) ->
        val id = media(title, if (art == "dune") "MOVIE" else "ANIME_MOVIE", art, 1, minutes = 125, year = year)
        watchRepository.setStatus(id, WatchStatus.PLAN_TO_WATCH)
        genres(id, *(if (art == "dune") arrayOf("Science fiction", "Adventure") else arrayOf("Fantasy", "Drama")))
    }
    listOf(Triple("Arrival", "arrival", 5L), Triple("Paprika", "paprika", 9L), Triple("Heat", "heat", 14L), Triple("Akira", "akira", 44L))
        .forEachIndexed { index, (title, art, ago) ->
            val id = database.mediaDao().insert(
                MediaEntity(
                    type = if (index % 2 == 0) "MOVIE" else "ANIME_MOVIE", title = title, posterUrl = "$SAMPLE_PICTURE$art",
                    releaseDate = "${YEARS[title]}-10-03", runtimeMinutes = 110 + 20 * index, personalRating = 9.5 - index / 2.0, metadataUpdatedAt = now,
                    addedAt = now - 100 - index, lastModifiedAt = now, reviewUpdatedAt = now, reviewIsSpoiler = index == 1,
                    review = if (index < 2) "It stays with you for days. The ending changes everything that came before it." else null,
                ),
            )
            watchRepository.markMovieWatched(id, today.minusDays(ago))
            genres(id, "Drama", if (index % 2 == 0) "Science fiction" else "Mystery")
        }
    val severance = media("Severance", "TV_SERIES", "severance", 30, 2)
    season(severance, 1, 9).forEachIndexed { index, id -> watchRepository.markEpisodeWatched(id, today.minusDays(6L + index)) }
    season(severance, 2, 10)
    watchRepository.setStatus(severance, WatchStatus.ON_HOLD)
    // Nothing to watch until its next episode is out, and without a picture.
    val waiting = database.mediaDao().insert(
        MediaEntity(type = "TV_SERIES", title = "Harbour Lights", totalSeasons = 1, metadataUpdatedAt = now, addedAt = now - 50, lastModifiedAt = now, ratingsUpdatedAt = now),
    )
    season(waiting, 1, 8, today.minusWeeks(2).plusDays(3)).take(2).forEach { watchRepository.markEpisodeWatched(it, today.minusDays(2)) }
    goalsRepository.saveGoal(GoalType.MONTHLY, GoalMetric.EPISODES, 60)
    goalsRepository.saveGoal(GoalType.YEARLY, GoalMetric.MOVIES, 20)
}

private val EPISODE_NAMES = listOf(
    "First Light", "The Empty Court", "A Promise", "Rain Delay", "Two Tickets", "Out of Reach", "The Long Way Home", "Unsaid",
    "Exam Week", "Festival Night", "The Visitor", "One More Point",
)

private val YEARS = mapOf(
    "Tougen Anki" to 2025, "Tokyo Revengers" to 2021, "Severance" to 2022, "Arrival" to 2016, "Paprika" to 2006, "Heat" to 1995, "Akira" to 1988,
)

private val SCORES = mapOf("Blue Box" to 8.3, "Tokyo Revengers" to 7.9, "Tougen Anki" to 7.4, "Your Name" to 8.4, "Spirited Away" to 8.6, "Dune: Part Two" to 8.5, "Severance" to 8.7)

private val SUMMARIES = mapOf(
    "Blue Box" to "Every morning Taiki practises badminton in the same gym as Chinatsu, the star of the basketball team. " +
        "Then one day she moves in with his family, and both have a national tournament to reach.",
    "Tokyo Revengers" to "Takemichi can go twelve years back, to his days at school. To save the girl he loved then, he has to rise " +
        "in the gang that will one day cause her death.",
    "Tougen Anki" to "Shiki learns that he carries the blood of the oni, and that the family of Momotaro has hunted them for centuries.",
    "Your Name" to "A boy in Tokyo and a girl in the mountains wake up in each other's lives, and start leaving notes behind.",
    "Spirited Away" to "Chihiro has to work in a bathhouse for spirits until she finds a way to free her parents and go home.",
    "Dune: Part Two" to "Paul Atreides joins the Fremen in the desert and has to choose between the one he loves and a war he has foreseen.",
    "Severance" to "At Lumon, some employees have their memories of work cut off from the rest of their lives.",
)
