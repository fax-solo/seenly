package com.seenly.app.data.trakt

import com.seenly.app.domain.model.TraktChoice
import com.seenly.app.domain.model.TraktContents
import kotlinx.serialization.Serializable

/** Everything in a Trakt export that has a place in Seenly, put together by title. */
@Serializable
internal data class TraktExport(
    val titles: List<TraktTitle> = emptyList(),
    /** Keys of titles, in the user's order. */
    val favorites: List<String> = emptyList(),
    val lists: List<TraktList> = emptyList(),
    val leftOut: Int = 0,
    val incomplete: Boolean = false,
) {
    fun contents() = TraktContents(
        films = titles.count { !it.series },
        series = titles.count { it.series },
        viewings = titles.sumOf { it.plays.size },
        ratings = titles.count { it.rating != null },
        watchlist = titles.count { it.watchlist },
        favorites = favorites.size,
        lists = lists.size,
        reviews = titles.count { it.review != null },
        notes = titles.count { it.notes != null },
        hidden = titles.count { it.hidden },
        leftOut = leftOut,
        incomplete = incomplete,
    )

    /** The titles that [choice] gives a reason to bring in. */
    fun wanted(choice: TraktChoice): List<TraktTitle> {
        val listed = if (choice.lists) (favorites + lists.flatMap { it.items }).toSet() else emptySet()
        return titles.filter {
            choice.history && it.plays.isNotEmpty() ||
                choice.ratings && it.rating != null ||
                choice.watchlist && it.watchlist ||
                choice.words && (it.review != null || it.notes != null) ||
                choice.dropped && it.hidden ||
                it.key in listed
        }
    }
}

@Serializable
internal data class TraktList(val name: String, val description: String? = null, val items: List<String> = emptyList())

@Serializable
internal data class TraktTitle(
    val key: String,
    val series: Boolean,
    val title: String,
    val year: Int? = null,
    val imdb: String? = null,
    val tmdb: Long? = null,
    val plays: List<TraktPlay> = emptyList(),
    val rating: Int? = null,
    val watchlist: Boolean = false,
    val review: String? = null,
    val reviewIsSpoiler: Boolean = false,
    val reviewedAt: Long? = null,
    val notes: String? = null,
    val hidden: Boolean = false,
    /** The first time that Trakt heard of it from this user. */
    val since: Long? = null,
)

@Serializable
internal data class TraktPlay(
    /** Both null for a film. */
    val season: Int? = null,
    val number: Int? = null,
    val name: String? = null,
    /** Null when the user told Trakt that the date is unknown. */
    val at: Long? = null,
)
