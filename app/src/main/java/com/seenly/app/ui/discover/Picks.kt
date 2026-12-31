package com.seenly.app.ui.discover

import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.WatchStatus
import com.seenly.app.domain.providers.ProviderMedia
import com.seenly.app.ui.recommendations.deckKey

/** How long someone has got. */
enum class FreeTime { SHORT, HOUR, FILM }

/** A source does not always say how long an episode is; then its kind decides. */
internal fun ProviderMedia.fits(time: FreeTime): Boolean {
    if (!type.hasEpisodes) return time == FreeTime.FILM
    val drawn = type.category == MediaCategory.ANIME || type.category == MediaCategory.CARTOONS
    val minutes = runtimeMinutes?.takeIf { it > 0 } ?: if (drawn) 24 else 45
    return time == if (minutes <= 32) FreeTime.SHORT else FreeTime.HOUR
}

/** What suits [time], in the order it is offered: what was [skipped] comes back last, the oldest first. */
internal fun picksFor(time: FreeTime, titles: List<ProviderMedia>, skipped: List<String>): List<ProviderMedia> =
    titles.filter { it.fits(time) }.distinctBy { it.deckKey }.sortedBy { skipped.indexOf(it.deckKey) }

/** Titles of the user that match [query] in any of their names: names that begin with it first, then what is being watched. */
internal fun ownTitles(query: String, library: List<LibraryEntry>): List<LibraryEntry> {
    val wanted = query.trim()
    if (wanted.isEmpty()) return emptyList()
    fun names(entry: LibraryEntry) = listOfNotNull(entry.media.title, entry.media.originalTitle) + entry.media.alternateTitles
    return library.filter { entry -> names(entry).any { it.contains(wanted, ignoreCase = true) } }
        .sortedWith(
            compareByDescending<LibraryEntry> { entry -> names(entry).any { it.startsWith(wanted, ignoreCase = true) } }
                .thenByDescending { it.status == WatchStatus.WATCHING }
                .thenBy { it.media.title.lowercase() },
        )
}

internal const val RECENT_KEPT = 6

/** The last searches, newest first, each once. */
internal fun withSearch(recent: List<String>, query: String): List<String> {
    val said = query.trim().replace('\n', ' ')
    if (said.isEmpty()) return recent
    return (listOf(said) + recent.filterNot { it.equals(said, ignoreCase = true) }).take(RECENT_KEPT)
}
