package com.seenly.app.domain.recommendation

import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.WatchStatus

/** A library title a suggestion resembles, and the genres they share. */
data class TasteLink(val title: String, val genres: List<String>)

/**
 * The liked title sharing most genres with [genres]; the most recently watched wins a tie.
 * Null when nothing in the library is like it, so the card claims nothing.
 */
fun tasteLink(genres: List<String>, library: List<LibraryEntry>): TasteLink? {
    val wanted = genres.map { it.lowercase() }.toSet()
    return library
        .filter { entry ->
            val rating = entry.media.personalRating
            if (rating != null) rating >= 7 else entry.status in setOf(WatchStatus.WATCHING, WatchStatus.COMPLETED)
        }
        .map { entry -> entry to entry.media.genres.filter { it.lowercase() in wanted } }
        .filter { (_, shared) -> shared.isNotEmpty() }
        .maxWithOrNull(compareBy({ (_, shared) -> shared.size }, { (entry, _) -> entry.lastActivityAt ?: 0L }))
        ?.let { (entry, shared) -> TasteLink(entry.media.title, shared) }
}
