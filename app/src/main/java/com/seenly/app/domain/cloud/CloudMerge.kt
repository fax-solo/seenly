package com.seenly.app.domain.cloud

import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.model.withoutSpecials

/**
 * Combines this phone's version of an item with the account's.
 *
 * [base] is what this phone and the account last agreed on, so a missing viewing can be told
 * apart: never known here, or deleted here. Null means they never agreed, for instance on the
 * first sign-in; then nothing counts as deleted.
 */
object CloudMerge {

    fun titles(base: CloudTitle?, mine: CloudTitle, theirs: CloudTitle): CloudTitle {
        val seen = seen(base, mine, theirs)
        val merged = mine.copy(
            about = if (mine.about.edited || theirs.about.edited) {
                choose(base?.about, mine.about, theirs.about) ?: mine.about
            } else {
                mine.about
            },
            links = (mine.links + theirs.links).distinct(),
            added = listOf(mine.added, theirs.added).filter { it > 0 }.minOrNull() ?: 0,
            progress = choose(base?.progress, mine.progress, theirs.progress, { it.at }) { it.copy(at = 0) },
            opinion = choose(base?.opinion, mine.opinion, theirs.opinion, { it.at }) { it.copy(at = 0) },
            notes = choose(base?.notes, mine.notes, theirs.notes),
            seen = seen,
        )
        // Half the episodes seen here and half there is a finished series on neither phone yet.
        val combined = seen.toSet() != mine.seen.toSet() && seen.toSet() != theirs.seen.toSet()
        return if (combined) merged.copy(progress = settle(merged, theirs)) else merged
    }

    private fun seen(base: CloudTitle?, mine: CloudTitle, theirs: CloudTitle): List<CloudSeen> {
        val here = mine.seen.toSet()
        val there = theirs.seen.toSet()
        val gone = base?.seen.orEmpty().filter { it !in here || it !in there }.toSet()
        val all = (here + there - gone).sortedBy { it.at }
        // The same episode ticked for the first time on both phones is one viewing.
        val first = all.filter { it.kind == EventType.FIRST_WATCH.name }.distinctBy { it.place }.toSet()
        return all.filter { it.kind != EventType.FIRST_WATCH.name || it in first }
    }

    private fun settle(title: CloudTitle, theirs: CloudTitle): CloudProgress? {
        val progress = title.progress ?: return null
        val status = WatchStatus.fromStorage(progress.status)
        if (status != WatchStatus.WATCHING && status != WatchStatus.PLAN_TO_WATCH) return progress
        val first = title.seen.filter { it.kind == EventType.FIRST_WATCH.name }
        if (first.isEmpty()) return progress
        val series = MediaType.fromStorage(title.about.type)?.hasEpisodes == true
        val seasons = if (title.seasons.sumOf { it.episodes.size } >= theirs.seasons.sumOf { it.episodes.size }) title.seasons else theirs.seasons
        val counted = seasons.withoutSpecials { (it.n ?: 0) == 0 }.flatMap { season -> season.episodes.map { it.place(season.n) } }.toSet()
        val watched = first.map { it.place }.toSet()
        val all = maxOf(counted.size, title.about.totalEpisodes ?: 0)
        val finished = if (series) all > 0 && watched.count { it in counted } >= all else CloudPlace() in watched
        return progress.copy(
            status = if (finished) WatchStatus.COMPLETED.name else WatchStatus.WATCHING.name,
            start = progress.start ?: first.minOf { it.day },
            end = if (finished) first.maxOf { it.day } else null,
        )
    }

    fun lists(base: CloudList?, mine: CloudList, theirs: CloudList): CloudList {
        val head = choose(base?.head(), mine.head(), theirs.head()) ?: mine.head()
        val here = mine.items.map { it.title }.toSet()
        val there = theirs.items.map { it.title }.toSet()
        val gone = base?.items.orEmpty().map { it.title }.filter { it !in here || it !in there }.toSet()
        val moved = base == null || base.items.map { it.title } != mine.items.map { it.title }
        val items = if (moved) mine.items + theirs.items else theirs.items + mine.items
        return head.copy(items = items.distinctBy { it.title }.filter { it.title !in gone })
    }

    private fun CloudList.head() = copy(items = emptyList())

    /**
     * Whoever changed it since [base] wins; when both did, the later one. [key] leaves out what
     * is no difference, such as the time itself. When one side removed what the other changed,
     * it stays.
     */
    fun <T : Any> choose(base: T?, mine: T?, theirs: T?, at: (T) -> Long = { 0 }, key: (T) -> T = { it }): T? {
        val b = base?.let(key)
        val m = mine?.let(key)
        val t = theirs?.let(key)
        return when {
            m == t -> mine
            base != null && m == b -> theirs
            base != null && t == b -> mine
            mine == null -> theirs
            theirs == null -> mine
            at(theirs) > at(mine) -> theirs
            else -> mine
        }
    }

    /** What would be worth an upload: everything but catalogue details and change times. */
    fun essence(title: CloudTitle): CloudTitle = title.copy(
        about = if (title.about.edited) title.about else CloudAbout(type = "", title = ""),
        links = emptyList(),
        genres = emptyList(),
        poster = null,
        backdrop = null,
        seasons = emptyList(),
        added = 0,
        progress = title.progress?.copy(at = 0),
        opinion = title.opinion?.copy(at = 0),
        seen = title.seen.sortedWith(compareBy({ it.at }, { it.place.s }, { it.place.e }, { it.place.name }, { it.kind })),
    )
}

/** Season 0 and no season are both the specials. */
fun CloudEpisode.place(season: Int?) =
    CloudPlace(s = season?.takeIf { it > 0 }, e = n, name = if (n == null) title.orEmpty() else null)
