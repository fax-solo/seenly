package com.seenly.app.data.tracking

import androidx.room.withTransaction
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.common.AppDispatchers
import com.seenly.app.core.common.AppError
import com.seenly.app.core.common.Outcome
import com.seenly.app.core.common.getOrNull
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.data.local.dao.PlaybackRow
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.PlaybackEntity
import com.seenly.app.data.local.entity.TitleAliasEntity
import com.seenly.app.domain.model.BrowserWatch
import com.seenly.app.domain.model.IgnoredTitle
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.ProviderId
import com.seenly.app.domain.model.SyncedWatch
import com.seenly.app.domain.model.TitleChoice
import com.seenly.app.domain.model.TrackedState
import com.seenly.app.domain.model.TrackedVideo
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderLink
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.domain.repository.CatalogRepository
import com.seenly.app.domain.repository.TrackingRepository
import com.seenly.app.domain.repository.WatchRepository
import com.seenly.app.domain.tracking.PlaybackMeter
import com.seenly.app.domain.tracking.PlaybackReport
import com.seenly.app.domain.tracking.SharedPage
import com.seenly.app.domain.tracking.TitleParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.math.abs
import java.util.UUID

/**
 * The same rules as the browser extension's PC app: a video counts once 80% of it was really
 * played, a name is looked up in the library first and then in the catalogues, and anything
 * doubtful waits for the user instead of being guessed.
 */
class TrackingRepositoryImpl(
    private val db: SeenlyDatabase,
    private val catalog: CatalogRepository,
    private val watch: WatchRepository,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
) : TrackingRepository {

    private val dao = db.playbackDao()
    private val mediaDao = db.mediaDao()
    private val seasonDao = db.seasonDao()
    private val episodeDao = db.episodeDao()
    private val eventDao = db.watchEventDao()

    /** Everything that changes a video waits its turn, so an answer and a report cannot collide. */
    private val turn = Mutex()
    private val lookedUpAt = mutableMapOf<Long, Long>()

    override fun observeVideos(): Flow<List<TrackedVideo>> =
        dao.observe().map { rows -> rows.map { it.toDomain() } }.flowOn(dispatchers.io)

    override fun observeIgnored(): Flow<List<IgnoredTitle>> =
        dao.observeIgnored().map { list -> list.map { IgnoredTitle(it.name, it.shown) } }.flowOn(dispatchers.io)

    override suspend fun report(report: PlaybackReport): Boolean = withContext(dispatchers.io) {
        turn.withLock {
            val row = store(report) ?: return@withLock false
            if (row.state == PENDING) {
                val now = clock.nowMillis()
                if (now - (lookedUpAt[row.id] ?: 0) >= LOOK_UP_AGAIN_MS) {
                    lookedUpAt[row.id] = now
                    resolve(row, report.video.host)
                }
            } else {
                completeIfDone(row.id)
            }
            true
        }
    }

    private suspend fun store(report: PlaybackReport): PlaybackEntity? {
        val video = report.video
        if (video.isSocial) return null
        val duration = report.durationSeconds
        if (duration != null && duration < SHORTEST_SECONDS) return null // An advert or a clip.
        val found = TitleParser.detect(video.title, video.others, video.host, video.path)
        val name = TitleParser.normalize(found.title)
        if (name.isEmpty()) return null
        val key = keyOf(name, found.season, found.episode)
        val now = clock.nowMillis()
        return db.withTransaction {
            val known = dao.byKey(key)
            if (known == null) {
                // Without an episode number, only something as long as a film is worth looking up.
                val enough = when {
                    found.episode != null -> report.seconds >= SETTLED_SECONDS
                    // Opened in Seenly on purpose: ask, unless it is a clip.
                    video.chosen -> (duration ?: 0.0) >= CHOSEN_SECONDS && report.seconds >= SETTLED_SECONDS
                    duration != null -> duration >= FILM_SECONDS && report.seconds >= FILM_SETTLED_SECONDS
                    else -> report.seconds >= FILM_SECONDS
                }
                if (!enough || dao.alias(name)?.let { it.mediaId == null } == true) return@withTransaction null
                val id = dao.insert(
                    PlaybackEntity(
                        videoKey = key, app = video.app, title = found.title.take(200),
                        season = found.season, episode = found.episode, state = PENDING,
                        durationSeconds = duration, playedSeconds = report.seconds, ranges = write(report.ranges),
                        instance = report.instance, firstAt = now, lastAt = now,
                    ),
                )
                return@withTransaction dao.get(id)
            }
            if (report.seconds <= 0.0) return@withTransaction known
            val later = known.instance != report.instance && now - known.lastAt > REWATCH_AFTER_MS
            val again = known.completedAt != null && later
            val next = known.copy(
                app = video.app,
                durationSeconds = duration ?: known.durationSeconds,
                playedSeconds = report.seconds + if (again) 0.0 else known.playedSeconds,
                ranges = write(PlaybackMeter.merge(if (again) emptyList() else read(known.ranges), report.ranges)),
                // Left running after the end, the same stay never counts as a second viewing.
                instance = if (known.completedAt != null && !again) known.instance else report.instance,
                lastAt = now,
                completedAt = known.completedAt.takeUnless { again },
                viewingAt = known.viewingAt.takeUnless { again },
            )
            dao.update(next)
            next
        }
    }

    // ---- Linked browsers ----

    override suspend fun takeIn(watched: List<BrowserWatch>) = withContext(dispatchers.io) {
        turn.withLock { watched.sortedBy { it.at }.forEach { takeIn(it) } }
    }

    private suspend fun takeIn(item: BrowserWatch) {
        val name = TitleParser.normalize(item.title)
        if (name.isEmpty() || dao.alias(name)?.let { it.mediaId == null } == true) return
        val key = keyOf(name, item.season, item.episode)
        val known = dao.byKey(key)
        if (known != null) {
            // Handed in before, or counted here already: shared from the same page, for example.
            val counted = known.completedAt != null && item.at - known.lastAt < REWATCH_AFTER_MS
            if (counted || known.completedAt == null && known.instance.startsWith(LINKED)) return
        }
        val row = (known ?: PlaybackEntity(
            videoKey = key, app = TrackedVideo.LINKED_BROWSER, title = item.title, season = item.season, episode = item.episode,
            state = PENDING, instance = "", firstAt = clock.nowMillis(), lastAt = item.at,
        )).copy(
            app = TrackedVideo.LINKED_BROWSER,
            instance = (if (item.anime) LINKED_ANIME else LINKED) + item.id,
            // The browser counted the 80% already.
            durationSeconds = item.minutes?.takeIf { it > 0 }?.times(60.0), playedSeconds = ALL_OF_IT_SECONDS, ranges = "",
            lastAt = item.at, completedAt = null, viewingAt = null,
        )
        completeIfDone(if (known == null) dao.insert(row) else row.id.also { dao.update(row) })
    }

    // ---- Which title is it? ----

    private class Place(val mediaId: Long, val episodeId: Long?)

    private suspend fun resolve(row: PlaybackEntity, host: String?) {
        val name = TitleParser.normalize(row.title)
        val alias = dao.alias(name)
        if (alias != null && alias.mediaId == null) return dao.delete(row.id)
        val local = alias?.let { it.mediaId!! to it.seasonNumber } ?: inLibrary(row, name)
        if (local != null) {
            // Far longer or shorter than the title we know: maybe another work with the same name.
            val runtime = mediaDao.getById(local.first)?.runtimeMinutes
            val length = row.durationSeconds
            val fits = runtime == null || length == null || length / (runtime * 60) in 0.6..1.6
            if (alias?.confirmed == true || fits) {
                val place = locate(local.first, local.second, row.season, row.episode)
                return if (place != null) attach(row, place, added = false) else setState(row, REVIEW)
            }
        }
        val ranked = search(row, host) ?: return // No connection: it stays waiting.
        val pick = if (ranked.isEmpty()) null else choose(ranked, row, host)
        if (pick == null) return setState(row, REVIEW)
        val (mediaId, season, added) = bringIn(pick.provider, pick.externalId) ?: return
        val place = locate(mediaId, season, row.season, row.episode)
        if (place == null) {
            if (added) removeIfUnused(mediaId, row.id)
            return setState(row, REVIEW)
        }
        dao.saveAlias(TitleAliasEntity(name = name, shown = row.title, mediaId = mediaId, seasonNumber = season))
        attach(row, place, added)
    }

    private suspend fun inLibrary(row: PlaybackEntity, name: String): Pair<Long, Int?>? {
        val all = mediaDao.getAll().filter { MediaType.fromStorage(it.type)?.isSeries == (row.episode != null) }
        val named = all.filter { media -> media.names().any { TitleParser.normalize(it) == name } }
        if (named.isNotEmpty()) return named.singleOrNull()?.let { it.id to null }
        if (row.episode == null) return null
        // Anime seasons have names of their own.
        val ids = all.map { it.id }.toSet()
        val season = seasonDao.getAll().filter {
            it.mediaId in ids && it.number != null && !plainSeason.matches(it.title.orEmpty().trim()) &&
                TitleParser.normalize(it.title) == name
        }
        return season.singleOrNull()?.let { it.mediaId to it.number }
    }

    private class Ranked(val item: ProviderMedia, val score: Double)

    /** Null when the catalogues could not be reached. */
    private suspend fun search(row: PlaybackEntity, host: String?): List<Ranked>? {
        val series = row.episode != null
        val anime = catalog.search(row.title, ProviderId.ANILIST, null)
        val other = catalog.search(row.title, ProviderId.CINEMETA, if (series) MediaType.TV_SERIES else MediaType.MOVIE)
        val pool = listOf(anime, other).flatMap { it.getOrNull()?.items.orEmpty() }
        if (pool.isEmpty() && (anime is Outcome.Failure || other is Outcome.Failure)) return null
        val preferAnime = isAnimeSite(host)
        // Rather later than wrong: without AniList an anime would become a series of the same name.
        if (preferAnime && anime is Outcome.Failure) return null
        return pool.filter { it.type.isSeries == series }
            .map { item -> Ranked(item, item.names().maxOf { TitleParser.similarity(it, row.title) }) }
            .filter { it.score >= 0.45 }
            .sortedWith(
                compareByDescending<Ranked> { it.score }
                    .thenByDescending { preferAnime && it.item.provider == ProviderId.ANILIST },
            )
    }

    /** Picks one result, or null when the user should decide. */
    private suspend fun choose(ranked: List<Ranked>, row: PlaybackEntity, host: String?): ProviderMedia? {
        val exact = ranked.filter { it.score == 1.0 }.map { it.item }
        if (exact.isEmpty()) {
            val clear = ranked[0].score >= 0.93 && (ranked.getOrNull(1)?.score ?: 0.0) < ranked[0].score - 0.1
            return ranked[0].item.takeIf { clear }
        }
        val anime = exact.firstOrNull { it.provider == ProviderId.ANILIST }
        val others = exact.filter { it.provider != ProviderId.ANILIST }
        if (anime != null && (isAnimeSite(host) || others.isEmpty())) return anime
        if (anime == null && others.size == 1) return others[0]
        // Same name twice (anime and live action, or remakes): the length decides.
        val details = others.take(5).mapNotNull { catalog.details(it.provider, it.externalId).getOrNull()?.media }
        val minutes = row.durationSeconds?.div(60)
        fun close(runtime: Int?) = runtime != null && minutes != null && abs(runtime - minutes) <= maxOf(4.0, minutes * 0.06)
        // An animated entry next to an anime of the same name is that same anime.
        val rivals = if (anime != null) details.filterNot { "Animation" in it.genres } else details
        val fits = rivals.filter { close(it.runtimeMinutes) }
        return when {
            anime != null && (details.isNotEmpty() && rivals.isEmpty() || close(anime.runtimeMinutes) && fits.isEmpty()) -> anime
            fits.size == 1 && !close(anime?.runtimeMinutes) -> fits[0]
            else -> null
        }
    }

    private data class BroughtIn(val mediaId: Long, val season: Int?, val added: Boolean)

    /** The library title for a catalogue entry, added when it is not there. Null without a connection. */
    private suspend fun bringIn(provider: ProviderId, externalId: String): BroughtIn? {
        val details = catalog.details(provider, externalId).getOrNull() ?: return null
        val season = details.openedSeason?.season?.number
        val linked = catalog.observeLibraryLinks().first()[ProviderLink(provider, externalId)]
        if (linked != null && (season == null || seasonDao.findByNumber(linked, season) != null)) {
            return BroughtIn(linked, season, added = false)
        }
        val known = linked ?: catalog.findPotentialLocalMatch(details.media)
        val id = catalog.importTitle(provider, externalId, known).getOrNull() ?: return null
        return BroughtIn(id, season, added = known == null)
    }

    /**
     * Finds the episode. [named] is the season a season-specific name stands for; [season] and
     * [episode] are what the site or file says, which often counts straight through.
     */
    private suspend fun locate(mediaId: Long, named: Int?, season: Int?, episode: Int?): Place? {
        val media = mediaDao.getById(mediaId) ?: return null
        if (MediaType.fromStorage(media.type)?.hasEpisodes != true) return Place(mediaId, null)
        if (episode == null) return null
        val keys = episodeDao.orderedEpisodeKeys(mediaId)
        fun inSeason(number: Int) = keys.firstOrNull { it.seasonNumber == number && it.episodeNumber == episode }?.episodeId
        val groups = siteSeasons(mediaId)
        fun onSite(number: Int): Long? {
            if (groups == null) return inSeason(number)
            val parts = groups.getOrNull(number - 1) ?: return null
            return keys.filter { it.seasonNumber in parts }.getOrNull(episode - 1)?.episodeId
        }
        var id = if (named != null && named > 1) inSeason(named) else null
        if (id == null && season != null) id = onSite(season)
        if (id == null && season == null) id = inSeason(named ?: 1)
        // Sites that never start again: episode 25 of a season with 24.
        if (id == null && (season ?: 1) <= 1) {
            id = episodeDao.orderedForMedia(mediaId).firstOrNull { it.absoluteNumber == episode }?.id
                ?: keys.filter { (it.seasonNumber ?: 0) > 0 }.getOrNull(episode - 1)?.episodeId
        }
        return id?.let { Place(mediaId, it) }
    }

    /** [[1], [2], [3, 4]] when the fourth is "Season 3 Part 2"; null when nothing is split. */
    private suspend fun siteSeasons(mediaId: Long): List<List<Int>>? {
        val seasons = seasonDao.listForMedia(mediaId).filter { (it.number ?: 0) > 0 }
        val groups = mutableListOf<MutableList<Int>>()
        for (season in seasons) {
            if (groups.isNotEmpty() && laterPart.containsMatchIn(TitleParser.normalize(season.title))) {
                groups.last() += season.number!!
            } else {
                groups += mutableListOf(season.number!!)
            }
        }
        return groups.takeIf { it.size != seasons.size }
    }

    // ---- Seen or not ----

    private suspend fun attach(row: PlaybackEntity, place: Place, added: Boolean) {
        dao.update(row.copy(state = MATCHED, mediaId = place.mediaId, episodeId = place.episodeId, addedTitle = added))
        val status = db.progressDao().get(place.mediaId)?.status
        val seen = eventDao.completedForMedia(place.mediaId).any { it.episodeId == place.episodeId }
        if (!seen && status != WatchStatus.COMPLETED.name && status != WatchStatus.WATCHING.name) {
            watch.setStatus(place.mediaId, WatchStatus.WATCHING)
        }
        completeIfDone(row.id)
    }

    private suspend fun completeIfDone(id: Long) {
        val row = dao.get(id) ?: return
        val mediaId = row.mediaId ?: return
        if (row.state != MATCHED || row.completedAt != null) return
        val runtime = row.episodeId?.let { episodeDao.getById(it)?.runtimeMinutes } ?: mediaDao.getById(mediaId)?.runtimeMinutes
        if (seen(row, runtime) < SEEN_AT) return
        // A two-minute "Episode 5" is a trailer, not the episode.
        if (runtime != null && row.durationSeconds != null && row.durationSeconds < runtime * 60 * 0.4) return
        val added = watch.recordSynced(
            listOf(
                SyncedWatch(
                    mediaId = mediaId, episodeId = row.episodeId, rewatch = false, played = true, at = row.lastAt,
                    localDate = Instant.ofEpochMilli(row.lastAt).atZone(clock.zone()).toLocalDate().toString(),
                ),
            ),
        ).getOrNull() ?: return
        dao.update(row.copy(completedAt = row.lastAt, viewingAt = row.lastAt.takeIf { added > 0 }))
    }

    private fun seen(row: PlaybackEntity, runtimeMinutes: Int?): Double {
        val ranges = read(row.ranges)
        val length = row.durationSeconds
        val share = when {
            length != null && ranges.isNotEmpty() -> PlaybackMeter.secondsIn(ranges) / length
            length != null -> row.playedSeconds / length
            // Some players keep the length to themselves.
            else -> row.playedSeconds / ((runtimeMinutes ?: if (row.episode != null) 24 else 100) * 60)
        }
        return share.coerceIn(0.0, 1.0)
    }

    // ---- The user's answers ----

    override suspend fun answer(id: Long, choice: TitleChoice, season: Int?, episode: Int?): Outcome<Unit> =
        withContext(dispatchers.io) { turn.withLock { place(id, choice, season, episode) } }

    override suspend fun markSeen(page: SharedPage, choice: TitleChoice, season: Int?, episode: Int?): Outcome<Unit> =
        withContext(dispatchers.io) {
            turn.withLock {
                val now = clock.nowMillis()
                val name = TitleParser.normalize(page.title)
                val key = keyOf(name, page.season, page.episode)
                val same = dao.byKey(key).takeIf { name.isNotEmpty() }
                // What was counted before stays as it is: some sites call every page the same.
                val known = same?.takeIf { it.completedAt == null }
                val row = (known ?: PlaybackEntity(
                    videoKey = if (name.isEmpty() || same != null) "$key|${UUID.randomUUID()}" else key,
                    app = page.app, title = page.title, season = page.season, episode = page.episode,
                    state = REVIEW, instance = "shared", firstAt = now, lastAt = now,
                )).copy(
                    app = page.app, durationSeconds = null, playedSeconds = ALL_OF_IT_SECONDS, ranges = "", lastAt = now,
                )
                val id = if (known == null) dao.insert(row) else row.id.also { dao.update(row) }
                val result = place(id, choice, season, episode)
                // Without a connection, or with a wrong number, it is as if nothing was shared.
                if (result is Outcome.Failure) if (known == null) dao.delete(id) else dao.update(known)
                result
            }
        }

    private suspend fun place(id: Long, choice: TitleChoice, season: Int?, episode: Int?): Outcome<Unit> {
        val row = dao.get(id) ?: return Outcome.Failure(AppError.Invalid("not_found"))
        val found = when (choice) {
            is TitleChoice.InLibrary -> BroughtIn(choice.mediaId, null, added = false)
            is TitleChoice.FromCatalogue -> bringIn(choice.provider, choice.externalId)
                ?: return Outcome.Failure(AppError.Offline)
        }
        // A season typed by the user is meant literally.
        val place = locate(found.mediaId, season ?: found.season, season, episode)
        if (place == null) {
            if (found.added) removeIfUnused(found.mediaId, id)
            return Outcome.Failure(AppError.Invalid("tracking_which_episode"))
        }
        val name = TitleParser.normalize(row.title)
        // Only a season the name itself lacks belongs to the name.
        val seasonOfName = found.season ?: season.takeIf { row.season == null && it != null && it > 1 }
        val clean = takeBack(row, keep = found.mediaId)
        // "01.mkv" is the first episode of anything, so a bare number is not worth remembering.
        if (name.any(Char::isLetter)) dao.saveAlias(TitleAliasEntity(name, row.title, found.mediaId, seasonOfName, confirmed = true))
        attach(clean, place, found.added || (row.addedTitle && row.mediaId == found.mediaId))
        // Other episodes waiting under the same name can be placed now.
        dao.byState(REVIEW).filter { it.id != id && TitleParser.normalize(it.title) == name }
            .forEach { resolve(it, null) }
        return Outcome.Success(Unit)
    }

    override suspend fun ignore(id: Long) = withContext(dispatchers.io) {
        turn.withLock {
            val row = dao.get(id) ?: return@withLock
            val name = TitleParser.normalize(row.title)
            // Saved first: removing the title below also removes what pointed to it.
            dao.saveAlias(TitleAliasEntity(name, row.title, confirmed = true))
            takeBack(row, keep = null)
            dao.delete(id)
            dao.byState(REVIEW).filter { TitleParser.normalize(it.title) == name }.forEach { dao.delete(it.id) }
        }
    }

    override suspend fun stopIgnoring(name: String) = withContext(dispatchers.io) { dao.deleteAlias(name) }

    /** Undoes what this video did: its viewing, and a title that only it brought in. */
    private suspend fun takeBack(row: PlaybackEntity, keep: Long?): PlaybackEntity {
        val clean = row.copy(mediaId = null, episodeId = null, completedAt = null, viewingAt = null, addedTitle = false, state = REVIEW)
        dao.update(clean)
        val mediaId = row.mediaId ?: return clean
        if (row.viewingAt != null) {
            eventDao.completedForMedia(mediaId)
                .filter { it.episodeId == row.episodeId && it.startedAt == row.viewingAt }
                .forEach { watch.deleteEvent(it.id) }
            val film = mediaDao.getById(mediaId)?.let { MediaType.fromStorage(it.type)?.hasEpisodes } == false
            if (film && eventDao.completedForMedia(mediaId).isEmpty()) watch.setStatus(mediaId, WatchStatus.PLAN_TO_WATCH)
        }
        if (row.addedTitle && mediaId != keep) removeIfUnused(mediaId, row.id)
        return clean
    }

    private suspend fun removeIfUnused(mediaId: Long, playbackId: Long) {
        val media = mediaDao.getById(mediaId) ?: return
        val untouched = media.personalRating == null && media.review == null && media.personalNotes == null && !media.locallyEdited
        val unused = eventDao.allForMedia(mediaId).isEmpty() && dao.listsWith(mediaId) == 0 && dao.othersOn(mediaId, playbackId) == 0
        if (untouched && unused) mediaDao.deleteById(mediaId)
    }

    override suspend fun retryPending(names: Int) = withContext(dispatchers.io) {
        var failed = 0
        for ((_, rows) in dao.byState(PENDING).groupBy { TitleParser.normalize(it.title) }.entries.take(names)) {
            // The first of a name brings in its title; the other episodes then need no connection.
            for (row in rows) {
                // Let go in between, so an answer or a report does not wait for all of them.
                val found = turn.withLock {
                    val now = dao.get(row.id)?.takeIf { it.state == PENDING } ?: return@withLock true
                    resolve(now, if (now.instance.startsWith(LINKED_ANIME)) "anime" else null)
                    dao.get(row.id)?.state != PENDING
                }
                if (found) failed = 0 else { failed++; break }
            }
            if (failed == GIVE_UP_AFTER) break // No connection, or too many questions at once.
        }
    }

    override suspend fun removeOld() = withContext(dispatchers.io) {
        dao.deleteOlderThan(clock.nowMillis() - KEEP_MS)
    }

    private suspend fun setState(row: PlaybackEntity, state: String) = dao.update(row.copy(state = state))

    private fun PlaybackRow.toDomain() = TrackedVideo(
        id = playback.id,
        app = playback.app,
        detectedTitle = playback.title,
        detectedSeason = playback.season,
        detectedEpisode = playback.episode,
        state = TrackedState.entries.first { it.name == playback.state },
        mediaId = playback.mediaId,
        mediaTitle = mediaTitle,
        posterUrl = posterUrl,
        season = seasonNumber,
        episode = episodeNumber,
        seen = seen(playback, runtimeMinutes),
        finished = playback.completedAt != null,
        lastAt = playback.lastAt,
    )

    private fun MediaEntity.names() = listOfNotNull(title, originalTitle) + alternateTitles
    private fun ProviderMedia.names() = listOfNotNull(title, originalTitle) + alternateTitles

    companion object {
        private const val LINKED = "linked:"
        private const val LINKED_ANIME = "linked:anime:"
        private const val GIVE_UP_AFTER = 3

        private val PENDING = TrackedState.PENDING.name
        private val MATCHED = TrackedState.MATCHED.name
        private val REVIEW = TrackedState.REVIEW.name

        private const val SEEN_AT = 0.8
        private const val SHORTEST_SECONDS = 120.0
        private const val FILM_SECONDS = 3000.0
        private const val SETTLED_SECONDS = 20.0
        private const val CHOSEN_SECONDS = 600.0
        /** More than any film: a shared page was watched to the end. */
        private const val ALL_OF_IT_SECONDS = 36_000.0
        private const val FILM_SETTLED_SECONDS = 300.0
        private const val LOOK_UP_AGAIN_MS = 60_000L
        private const val REWATCH_AFTER_MS = 6 * 3_600_000L
        private const val KEEP_MS = 60L * 24 * 3_600_000

        private val plainSeason = Regex("""(?:season|الموسم)?\s*\d*""", RegexOption.IGNORE_CASE)
        private val laterPart = Regex("""(?:part|cour) (?:[2-9]|ii|iii)$|(?:2nd|3rd|second|third) (?:part|cour)$""")

        private val animeSite =
            Regex("""anime|crunchyroll|hidive|aniwatch|hianime|gogo|zoro|anilist|wakanim|adn""", RegexOption.IGNORE_CASE)

        private fun isAnimeSite(host: String?) = host != null && animeSite.containsMatchIn(host)

        private fun keyOf(name: String, season: Int?, episode: Int?) = "$name|${season ?: ""}|${episode ?: ""}"

        internal fun write(ranges: List<IntRange>) = ranges.joinToString(",") { "${it.first}-${it.last}" }
        internal fun read(text: String): List<IntRange> = text.split(',').filter { it.isNotEmpty() }.map {
            val (first, last) = it.split('-')
            first.toInt()..last.toInt()
        }
    }
}
