package com.seenly.app.data.cloud

import androidx.room.withTransaction
import com.seenly.app.core.common.AppClock
import com.seenly.app.core.database.SeenlyDatabase
import com.seenly.app.core.time.IsoDates.toLocalDateOrNull
import com.seenly.app.data.backup.BackupEpisode
import com.seenly.app.data.backup.BackupFile
import com.seenly.app.data.backup.BackupGenre
import com.seenly.app.data.backup.BackupMedia
import com.seenly.app.data.backup.BackupMediaGenre
import com.seenly.app.data.backup.BackupProviderId
import com.seenly.app.data.backup.BackupRepositoryImpl
import com.seenly.app.data.backup.BackupSeason
import com.seenly.app.data.local.entity.CloudItemEntity
import com.seenly.app.data.local.entity.GoalEntity
import com.seenly.app.data.local.entity.ListItemEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.MediaListEntity
import com.seenly.app.data.local.entity.ProgressEntity
import com.seenly.app.data.local.entity.TitleAliasEntity
import com.seenly.app.data.local.entity.WatchEventEntity
import com.seenly.app.domain.cloud.CloudAbout
import com.seenly.app.domain.cloud.CloudEpisode
import com.seenly.app.domain.cloud.CloudGoal
import com.seenly.app.domain.cloud.CloudLink
import com.seenly.app.domain.cloud.CloudList
import com.seenly.app.domain.cloud.CloudListItem
import com.seenly.app.domain.cloud.CloudMerge
import com.seenly.app.domain.cloud.CloudName
import com.seenly.app.domain.cloud.CloudOpinion
import com.seenly.app.domain.cloud.CloudPlace
import com.seenly.app.domain.cloud.CloudProgress
import com.seenly.app.domain.cloud.CloudSeason
import com.seenly.app.domain.cloud.CloudSeen
import com.seenly.app.domain.cloud.CloudTitle
import com.seenly.app.domain.cloud.CloudChoice
import com.seenly.app.domain.cloud.place
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.GoalMetric
import com.seenly.app.domain.model.GoalType
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.Rating
import com.seenly.app.domain.model.SmartList
import com.seenly.app.domain.model.WatchStatus
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * The library as saved items, and back.
 *
 * Every item keeps the text the account last had (`cloud_item`). [changes] compares the library
 * with it to find what to upload; [apply] uses it to combine what comes in with what changed
 * here. An item whose title or list is gone from this phone was deleted here.
 */
internal class CloudLibrary(
    private val db: SeenlyDatabase,
    private val backup: BackupRepositoryImpl,
    private val clock: AppClock,
) {
    private val mediaDao = db.mediaDao()
    private val eventDao = db.watchEventDao()
    private val progressDao = db.progressDao()
    private val listDao = db.listDao()
    private val goalDao = db.goalDao()
    private val playbackDao = db.playbackDao()
    private val dao = db.cloudDao()

    class Change(val item: CloudItem, val mediaId: Long? = null, val listId: Long? = null)

    /** How far this phone has read the account's changes. */
    suspend fun cursor(): Long = dao.getAll().firstOrNull { it.kind == CURSOR }?.body?.toLongOrNull() ?: 0

    /** The next sync combines everything anew. Nothing here is deleted by that. */
    suspend fun forget() = dao.clear()

    // --- What to upload ---

    suspend fun changes(notes: Boolean?): List<Change> = db.withTransaction {
        val rows = dao.getAll()
        val saved = rows.filter { it.kind == TITLE }
        val titles = readTitles(notes == true)
        val keys = saved.mapNotNull { row -> row.mediaId?.let { it to row.key } }.toMap().toMutableMap()
        // After "replace with a backup" the same titles have new rows here.
        val orphans = saved.filter { it.mediaId == null }.toMutableList()
        for ((id, title) in titles) {
            if (id in keys) continue
            val again = orphans.firstOrNull { row -> decode<CloudTitle>(row.body)?.let { isSame(it, title) } == true }
            if (again != null) orphans -= again
            keys[id] = again?.key ?: newKey()
        }

        val result = mutableListOf<Change>()
        val byKey = saved.associateBy { it.key }
        for ((id, title) in titles) {
            val key = keys.getValue(id)
            val before = byKey[key]?.let { decode<CloudTitle>(it.body) }
            if (before == null || CloudMerge.essence(before) != CloudMerge.essence(title)) {
                fit(title)?.let { result += Change(CloudItem(TITLE, key, it), mediaId = id) }
            }
        }
        orphans.forEach { result += Change(CloudItem(TITLE, it.key)) }

        val lists = rows.filter { it.kind == LIST }
        val knownTitles = saved.map { it.key }.toSet()
        val items = listDao.getAllItems().groupBy { it.listId }
        for (list in listDao.getAllLists()) {
            if (list.smartFilter == SmartList.PLAN_TO_WATCH.name) continue
            val row = lists.firstOrNull { it.listId == list.id }
            val before = row?.let { decode<CloudList>(it.body) }
            val now = read(list, items[list.id].orEmpty(), keys, before, knownTitles)
            if (now == before) continue
            // An untouched built-in list is on every phone anyway.
            if (before == null && now.smart != null && now.items.isEmpty()) continue
            result += Change(CloudItem(LIST, row?.key ?: newKey(), JSON.encodeToString(now)), listId = list.id)
        }
        lists.filter { it.listId == null }.forEach { result += Change(CloudItem(LIST, it.key)) }

        val names = playbackDao.allAliases().filter { it.confirmed && it.name.length <= MAX_KEY }
        result += plain(rows, NAME, names.associate { it.name to read(it, keys) })
        result += plain(rows, GOAL, readGoals())
        if (notes != null) result += plain(rows, SETTING, mapOf(NOTES to CloudChoice(notes)))
        result
    }

    private inline fun <reified T : Any> plain(rows: List<CloudItemEntity>, kind: String, now: Map<String, T>): List<Change> {
        val before = rows.filter { it.kind == kind }.associate { it.key to decode<T>(it.body) }
        val changed = now.filter { (key, value) -> before[key] != value }
            .map { (key, value) -> Change(CloudItem(kind, key, JSON.encodeToString(value))) }
        return changed + (before.keys - now.keys).map { Change(CloudItem(kind, it)) }
    }

    /** The server accepted [changes]. */
    suspend fun agreed(changes: List<Change>, seq: Long) = db.withTransaction {
        for (change in changes) {
            val (kind, key, body) = change.item
            // Deleted here while the upload was on its way: the next one says so.
            val media = change.mediaId?.takeIf { mediaDao.getById(it) != null }
            val list = change.listId?.takeIf { listDao.getById(it) != null }
            if (body == null) dao.delete(kind, key) else dao.save(CloudItemEntity(kind, key, media, list, body))
        }
        saveCursor(seq)
    }

    private suspend fun saveCursor(seq: Long) = dao.save(CloudItemEntity(CURSOR, "", body = seq.toString()))

    // --- What comes in ---

    /**
     * [items]: everything new on the account, the last version of each. All or nothing.
     * [notes]: whether private notes are saved, as chosen here; null when never chosen.
     * Returns that choice after combining it with the account's.
     */
    suspend fun apply(items: List<CloudItem>, seq: Long, notes: Boolean?): Boolean? = db.withTransaction {
        val incoming = items.groupBy { it.kind }
        val choice = incoming[SETTING].orEmpty().firstOrNull { it.key == NOTES }
            ?.let { combine(it, notes?.let(::CloudChoice))?.on } ?: notes
        applyTitles(incoming[TITLE].orEmpty(), choice ?: false)

        val titles = dao.getAll().filter { it.kind == TITLE && it.mediaId != null }.associate { it.key to it.mediaId!! }
        incoming[LIST].orEmpty().forEach { applyList(it, titles) }

        val keys = titles.entries.associate { it.value to it.key }
        val names = playbackDao.allAliases().filter { it.confirmed }.associate { it.name to read(it, keys) }
        for (item in incoming[NAME].orEmpty()) {
            val mine = names[item.key]
            val merged = combine(item, mine)
            if (merged == mine) continue
            if (merged == null) {
                playbackDao.deleteAlias(item.key)
            } else if (merged.title == null || merged.title in titles) {
                val media = merged.title?.let(titles::get)
                playbackDao.saveAlias(TitleAliasEntity(item.key, merged.shown, media, merged.season, confirmed = true))
            }
        }

        val goals = readGoals()
        for (item in incoming[GOAL].orEmpty()) {
            val mine = goals[item.key]
            val merged = combine(item, mine)
            if (merged != mine) writeGoal(item.key, merged)
        }
        if (GOAL in incoming) oneGoalPerPeriod()
        saveCursor(seq)
        choice
    }

    /** For items without a row of their own here. Remembers the item and returns what should be here now. */
    private suspend inline fun <reified T : Any> combine(item: CloudItem, mine: T?): T? {
        val base = dao.get(item.kind, item.key)?.let { decode<T>(it.body) }
        if (item.body == null) {
            dao.delete(item.kind, item.key)
            // Deleted elsewhere, but changed here since: it stays, and is uploaded again.
            return if (mine == base) null else mine
        }
        val theirs = decode<T>(item.body) ?: return mine
        dao.save(CloudItemEntity(item.kind, item.key, body = item.body))
        return CloudMerge.choose(base, mine, theirs)
    }

    private class Incoming(val item: CloudItem, val title: CloudTitle, val base: CloudTitle?, val mediaId: Long?)

    private suspend fun applyTitles(items: List<CloudItem>, notes: Boolean) {
        if (items.isEmpty()) return
        val rows = dao.getAll().filter { it.kind == TITLE }.associateBy { it.key }
        val here = readTitles(notes)
        val free = here.filterKeys { id -> rows.values.none { it.mediaId == id } }.toMutableMap()
        // Titles matched by a name or link rather than by their key, found quickly.
        val byLink = free.flatMap { (id, title) -> title.links.map { it to id } }.toMap()
        val byName = free.entries.groupBy({ it.value.about.type to it.value.about.title.lowercase() }, { it.key })

        val arriving = mutableListOf<Incoming>()
        for (item in items) {
            val row = rows[item.key]
            val base = row?.let { decode<CloudTitle>(it.body) }
            val mine = row?.mediaId?.let(here::get)
            if (item.body == null) {
                dao.delete(TITLE, item.key)
                // Changed here since: it stays, and is uploaded again as a new item.
                if (mine != null && base != null && CloudMerge.essence(mine) == CloudMerge.essence(base)) {
                    mediaDao.deleteById(row.mediaId)
                }
                continue
            }
            val theirs = decode<CloudTitle>(item.body)?.takeIf { it.isValid() } ?: continue
            if (row != null && row.mediaId == null && base != null && CloudMerge.essence(theirs) == CloudMerge.essence(base)) {
                // Deleted here and unchanged there: the next upload deletes it there too.
                dao.save(row.copy(body = item.body))
                continue
            }
            val match = row?.mediaId
                ?: theirs.links.firstNotNullOfOrNull { byLink[it]?.takeIf(free::containsKey) }
                ?: byName[theirs.about.type to theirs.about.title.lowercase()].orEmpty()
                    .firstOrNull { id -> free[id]?.let { isSame(it, theirs) } == true }
            if (match != null) free -= match
            arriving += Incoming(item, theirs, base, match)
        }
        if (arriving.isEmpty()) return

        val added = backup.addTitles(
            toBackup(arriving, here),
            clock.nowMillis(),
            known = arriving.withIndex().mapNotNull { (i, one) -> one.mediaId?.let { i + 1L to it } }.toMap(),
        )
        val places = places()
        val keyed = rows.values.mapNotNull { it.mediaId }.toMutableSet()
        arriving.forEachIndexed { i, one ->
            val mediaId = added.media.getValue(i + 1L)
            val mine = here[mediaId]
            val merged = if (mine != null) CloudMerge.titles(one.base, mine, one.title) else one.title
            write(mediaId, mine, merged, notes, places[mediaId].orEmpty())
            // Two saved items for one title: keep the first, and let the next upload delete this one.
            val second = one.mediaId == null && mediaId in keyed
            keyed += mediaId
            dao.save(CloudItemEntity(TITLE, one.item.key, mediaId.takeIf { !second }, body = one.item.body!!))
        }
    }

    private suspend fun write(mediaId: Long, mine: CloudTitle?, merged: CloudTitle, notes: Boolean, places: Map<CloudPlace, Long>) {
        val media = mediaDao.getById(mediaId) ?: return
        val opinion = merged.opinion
        val about = merged.about
        var next = media.copy(
            personalRating = opinion?.rating,
            review = opinion?.review,
            reviewIsSpoiler = opinion?.spoiler ?: false,
            reviewCreatedAt = opinion?.written,
            reviewUpdatedAt = opinion?.rewritten,
            personalNotes = if (notes) merged.notes else media.personalNotes,
        )
        if (about.edited) {
            next = next.copy(
                type = about.type, title = about.title, originalTitle = about.original, releaseDate = about.released,
                runtimeMinutes = about.runtime, totalSeasons = about.totalSeasons, totalEpisodes = about.totalEpisodes,
                locallyEdited = true,
            )
        }
        if (next != media) mediaDao.update(next.copy(lastModifiedAt = opinion?.at?.takeIf { it > 0 } ?: media.lastModifiedAt))

        val progress = merged.progress
        if (progress == null) {
            progressDao.delete(mediaId)
        } else if (progress != mine?.progress) {
            progressDao.upsert(
                ProgressEntity(
                    mediaId = mediaId, status = progress.status, startDate = progress.start, completionDate = progress.end,
                    pausedAt = progress.paused, notes = progressDao.get(mediaId)?.notes, updatedAt = progress.at,
                ),
            )
        }

        val wanted = merged.seen.toSet()
        val had = mine?.seen.orEmpty().toSet()
        if (wanted == had) return
        val names = places.entries.associate { it.value to it.key }
        eventDao.allForMedia(mediaId).forEach { event ->
            val seen = read(event, names)
            if (seen != null && seen !in wanted) eventDao.deleteById(event.id)
        }
        (wanted - had).forEach { seen ->
            val episode = if (seen.place == CloudPlace()) null else places[seen.place] ?: return@forEach
            eventDao.insert(
                WatchEventEntity(
                    mediaId = mediaId, episodeId = episode, eventType = seen.kind,
                    startedAt = seen.at, completedAt = seen.done, localDate = seen.day,
                ),
            )
        }
    }

    /**
     * New titles come whole. A title that is here already keeps its own seasons and gets only
     * the episodes that were seen elsewhere and are missing here.
     */
    private fun toBackup(arriving: List<Incoming>, here: Map<Long, CloudTitle>): BackupFile {
        val media = mutableListOf<BackupMedia>()
        val genres = arriving.flatMap { it.title.genres }.distinct()
        val seasons = mutableListOf<BackupSeason>()
        val episodes = mutableListOf<BackupEpisode>()
        arriving.forEachIndexed { index, one ->
            val id = index + 1L
            val about = one.title.about
            media += BackupMedia(
                id = id, type = about.type, title = about.title, originalTitle = about.original,
                posterUrl = one.title.poster, backdropUrl = one.title.backdrop, releaseDate = about.released,
                runtimeMinutes = about.runtime, totalSeasons = about.totalSeasons, totalEpisodes = about.totalEpisodes,
                locallyEdited = about.edited, addedAt = one.title.added, lastModifiedAt = one.title.added,
            )
            val mine = one.mediaId?.let(here::get)
            val known = mine?.seasons.orEmpty().flatMap { s -> s.episodes.map { it.place(s.n) } }.toSet()
            val seen = one.title.seen.map { it.place }.toSet()
            for (season in one.title.seasons) {
                val wanted = season.episodes.filter { mine == null || (it.place(season.n) !in known && it.place(season.n) in seen) }
                if (wanted.isEmpty() && mine != null) continue
                val seasonId = seasons.size + 1L
                seasons += BackupSeason(
                    id = seasonId, mediaId = id, number = season.n, title = season.title,
                    episodeCount = season.episodes.size.takeIf { it > 0 }, sortOrder = seasons.size,
                )
                wanted.forEach {
                    episodes += BackupEpisode(
                        id = episodes.size + 1L, mediaId = id, seasonId = seasonId, number = it.n, absoluteNumber = it.absolute,
                        title = it.title, runtimeMinutes = it.minutes, airDate = it.airs,
                    )
                }
            }
        }
        return BackupFile(
            media = media,
            genres = genres.mapIndexed { i, name -> BackupGenre(i + 1L, name) },
            mediaGenres = arriving.flatMapIndexed { i, one -> one.title.genres.distinct().map { BackupMediaGenre(i + 1L, genres.indexOf(it) + 1L) } },
            providerIds = arriving.flatMapIndexed { i, one -> one.title.links.map { BackupProviderId(mediaId = i + 1L, provider = it.provider, externalId = it.id) } },
            seasons = seasons,
            episodes = episodes,
        )
    }

    private suspend fun applyList(item: CloudItem, titles: Map<String, Long>) {
        val row = dao.get(LIST, item.key)
        val base = row?.let { decode<CloudList>(it.body) }
        val keys = titles.entries.associate { it.value to it.key }
        suspend fun mine(id: Long) = listDao.getById(id)?.let { read(it, listDao.getAllItems().filter { i -> i.listId == id }, keys, base, titles.keys) }

        if (item.body == null) {
            dao.delete(LIST, item.key)
            row?.listId?.let { if (mine(it) == base) listDao.deleteById(it) }
            return
        }
        val theirs = decode<CloudList>(item.body)?.takeIf { it.name.isNotBlank() } ?: return
        if (row != null && row.listId == null && theirs == base) return dao.save(row.copy(body = item.body))

        val taken = dao.getAll().filter { it.kind == LIST }.mapNotNull { it.listId }
        val match = row?.listId ?: (theirs.smart?.let { listDao.findSmartList(it) } ?: listDao.findByName(theirs.name))?.id?.takeIf { it !in taken }
        val now = match?.let { mine(it) }
        val merged = now?.let { CloudMerge.lists(base, it, theirs) } ?: theirs
        val old = match?.let { listDao.getById(it) }
        val entity = (old ?: MediaListEntity(name = "", createdAt = merged.created.takeIf { it > 0 } ?: clock.nowMillis())).let {
            if (merged.smart != null && old != null) {
                it
            } else {
                it.copy(
                    name = freeName(merged.name, except = match), description = merged.about, sortOrder = merged.order,
                    coverUrl = merged.cover, smartFilter = merged.smart, isBuiltin = merged.smart != null,
                )
            }
        }
        val id = if (old == null) listDao.insert(entity) else old.id.also { if (entity != old) listDao.update(entity) }

        val wanted = merged.items.mapNotNull { one -> titles[one.title]?.let { it to one.at } }
        if (wanted.map { it.first } != now?.items.orEmpty().mapNotNull { titles[it.title] }) {
            listDao.getAllItems().filter { it.listId == id }.forEach { listDao.removeItem(id, it.mediaId) }
            wanted.forEachIndexed { i, (media, at) -> listDao.addItem(ListItemEntity(id, media, i + 1, at)) }
        }
        dao.save(CloudItemEntity(LIST, item.key, listId = id, body = item.body))
    }

    /** List names are unique here, but two phones can each have made a "Favourites 2024". */
    private suspend fun freeName(name: String, except: Long?): String = generateSequence(1) { it + 1 }
        .map { if (it == 1) name else "$name ($it)" }
        .first { candidate -> listDao.findByName(candidate).let { it == null || it.id == except } }

    private suspend fun writeGoal(key: String, goal: CloudGoal?) {
        val (type, metric) = key.split('|').takeIf { it.size == 2 } ?: return
        if (GoalType.entries.none { it.name == type } || GoalMetric.entries.none { it.name == metric }) return
        val old = goalDao.getAll().firstOrNull { it.type == type && it.metric == metric }
        when {
            goal == null -> old?.let { goalDao.delete(it) }
            goal.target < 1 -> return
            old == null -> goalDao.insert(GoalEntity(type = type, metric = metric, target = goal.target, active = goal.active, createdAt = goal.created))
            else -> goalDao.update(old.copy(target = goal.target, active = goal.active))
        }
    }

    private suspend fun oneGoalPerPeriod() = goalDao.getAll().filter { it.active }.groupBy { it.type }.values.forEach { active ->
        active.sortedByDescending { it.createdAt }.drop(1).forEach { goalDao.update(it.copy(active = false)) }
    }

    // --- Reading the library ---

    private suspend fun readTitles(notes: Boolean): Map<Long, CloudTitle> {
        val links = mediaDao.getAllProviderIds().groupBy({ it.mediaId }, { CloudLink(it.provider, it.externalId) })
        val genreNames = mediaDao.getAllGenres().associate { it.id to it.name }
        val genres = mediaDao.getAllMediaGenres().groupBy({ it.mediaId }, { genreNames[it.genreId] })
        val seasons = db.seasonDao().getAll().groupBy { it.mediaId }
        val episodes = db.episodeDao().getAll().groupBy { it.seasonId }
        val progress = progressDao.getAll().associateBy { it.mediaId }
        val events = eventDao.getAll().groupBy { it.mediaId }
        val names = places().mapValues { (_, places) -> places.entries.associate { it.value to it.key } }
        return mediaDao.getAll().associate { media ->
            media.id to CloudTitle(
                about = CloudAbout(
                    type = media.type, title = media.title, original = media.originalTitle, released = media.releaseDate,
                    runtime = media.runtimeMinutes, totalSeasons = media.totalSeasons, totalEpisodes = media.totalEpisodes,
                    edited = media.locallyEdited,
                ),
                links = links[media.id].orEmpty(),
                genres = genres[media.id].orEmpty().filterNotNull(),
                poster = media.posterUrl,
                backdrop = media.backdropUrl,
                seasons = seasons[media.id].orEmpty().sortedWith(compareBy({ it.number == null }, { it.number }, { it.sortOrder })).map { season ->
                    CloudSeason(
                        n = season.number?.takeIf { it > 0 },
                        title = season.title,
                        episodes = episodes[season.id].orEmpty().sortedWith(compareBy({ it.number == null }, { it.number }))
                            .map { CloudEpisode(it.number, it.title, it.absoluteNumber, it.runtimeMinutes, it.airDate) },
                    )
                },
                added = media.addedAt,
                progress = progress[media.id]?.let { CloudProgress(it.status, it.startDate, it.completionDate, it.pausedAt, it.updatedAt) },
                opinion = opinion(media),
                notes = media.personalNotes.takeIf { notes },
                seen = events[media.id].orEmpty().mapNotNull { read(it, names[media.id].orEmpty()) },
            )
        }
    }

    private fun opinion(media: MediaEntity) = if (media.personalRating == null && media.review == null) {
        null
    } else {
        CloudOpinion(media.personalRating, media.review, media.reviewIsSpoiler, media.reviewCreatedAt, media.reviewUpdatedAt, media.lastModifiedAt)
    }

    /** Null for a viewing that is still going on; it is saved once it is finished. */
    private fun read(event: WatchEventEntity, names: Map<Long, CloudPlace>): CloudSeen? {
        val done = event.completedAt ?: return null
        val place = if (event.episodeId == null) CloudPlace() else names[event.episodeId] ?: return null
        return CloudSeen(place, event.eventType, event.startedAt, done, event.localDate)
    }

    private suspend fun places(): Map<Long, Map<CloudPlace, Long>> {
        val numbers = db.seasonDao().getAll().associate { it.id to it.number }
        return db.episodeDao().getAll().groupBy { it.mediaId }.mapValues { (_, episodes) ->
            episodes.associate { CloudEpisode(it.number, it.title).place(numbers[it.seasonId]) to it.id }
        }
    }

    private fun read(list: MediaListEntity, items: List<ListItemEntity>, keys: Map<Long, String>, before: CloudList?, known: Set<String>): CloudList {
        val here = items.sortedWith(compareBy({ it.position }, { it.addedAt })).mapNotNull { item -> keys[item.mediaId]?.let { CloudListItem(it, item.addedAt) } }
        // Titles this phone has never had, for instance because a newer app added them.
        val elsewhere = before?.items.orEmpty().filter { it.title !in known }
        val builtIn = list.smartFilter != null
        return CloudList(
            name = list.smartFilter ?: list.name,
            about = list.description.takeIf { !builtIn },
            created = if (builtIn) 0 else list.createdAt,
            order = if (builtIn) 0 else list.sortOrder,
            smart = list.smartFilter,
            cover = list.coverUrl.takeIf { !builtIn },
            items = here + elsewhere,
        )
    }

    private fun read(alias: TitleAliasEntity, keys: Map<Long, String>) = CloudName(alias.shown, alias.mediaId?.let(keys::get), alias.seasonNumber)

    private suspend fun readGoals(): Map<String, CloudGoal> =
        goalDao.getAll().associate { "${it.type}|${it.metric}" to CloudGoal(it.target, it.active, it.createdAt) }

    // --- Helpers ---

    private fun isSame(a: CloudTitle, b: CloudTitle): Boolean {
        if (a.links.any { it in b.links }) return true
        if (a.about.type != b.about.type || !a.about.title.equals(b.about.title, ignoreCase = true)) return false
        val year = a.about.released.toLocalDateOrNull()?.year
        val other = b.about.released.toLocalDateOrNull()?.year
        return year == null || other == null || year == other
    }

    private fun CloudTitle.isValid() = about.title.isNotBlank() && MediaType.fromStorage(about.type) != null &&
        (progress == null || WatchStatus.fromStorage(progress.status) != null) && Rating.isValidOrNull(opinion?.rating) &&
        seen.all { one -> EventType.entries.any { it.name == one.kind } && one.day.toLocalDateOrNull() != null }

    /** Episode names are the first thing to go when a title is too long for one item. */
    private fun fit(title: CloudTitle): String? {
        val whole = JSON.encodeToString(title)
        if (whole.length <= MAX_BODY) return whole
        val short = title.copy(seasons = title.seasons.map { s -> s.copy(episodes = s.episodes.map { if (it.n == null) it else it.copy(title = null) }) })
        return JSON.encodeToString(short).takeIf { it.length <= MAX_BODY }
    }

    private fun newKey() = UUID.randomUUID().toString()

    private inline fun <reified T> decode(body: String): T? = runCatching { JSON.decodeFromString<T>(body) }.getOrNull()

    companion object {
        const val TITLE = "title"
        const val LIST = "list"
        const val NAME = "name"
        const val GOAL = "goal"
        const val SETTING = "setting"
        const val NOTES = "notes"
        private const val CURSOR = "cursor"
        private const val MAX_BODY = 400_000
        private const val MAX_KEY = 200
        val JSON = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}
