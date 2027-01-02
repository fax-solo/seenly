package com.seenly.app.domain.model

import kotlinx.serialization.Serializable

/** A viewing that took place before Seenly knew about it. */
data class PastWatch(
    /** Null for a film. */
    val episodeId: Long?,
    val at: Long,
    val localDate: String,
    /** Seen, but nobody knows when: [at] is then only the day it came out. */
    val guessed: Boolean = false,
)

/** What to bring in from a Trakt export. */
@Serializable
data class TraktChoice(
    val history: Boolean = true,
    val ratings: Boolean = true,
    val watchlist: Boolean = true,
    /** Favorites and the user's own lists. */
    val lists: Boolean = true,
    /** Reviews and private notes. */
    val words: Boolean = true,
    /** Trakt only knows that a series was hidden, so calling it dropped is for the user to say. */
    val dropped: Boolean = false,
)

/** How much of everything a Trakt export holds. */
@Serializable
data class TraktContents(
    val films: Int = 0,
    val series: Int = 0,
    val viewings: Int = 0,
    val ratings: Int = 0,
    val watchlist: Int = 0,
    val favorites: Int = 0,
    val lists: Int = 0,
    val reviews: Int = 0,
    val notes: Int = 0,
    val hidden: Int = 0,
    /** Ratings of episodes, the collection and the like, which have no place in Seenly. */
    val leftOut: Int = 0,
    /** Trakt could not write everything, or part of a file cannot be read. */
    val incomplete: Boolean = false,
)

enum class TraktStep {
    NOTHING,
    READING,

    /** The file is read, and nothing has been brought in yet. */
    READY,
    RUNNING,

    /** Goes on by itself once the sources can be reached. */
    WAITING,
    DONE,
    UNDOING,
}

data class TraktImportState(
    val step: TraktStep = TraktStep.NOTHING,
    val contents: TraktContents = TraktContents(),
    val choice: TraktChoice = TraktChoice(),
    val done: Int = 0,
    val total: Int = 0,
    /** The title that is being looked up. */
    val current: String? = null,
    val result: TraktResult = TraktResult(),
    val notFound: List<TraktNotFound> = emptyList(),
)

/** What came in. */
data class TraktResult(
    val added: Int = 0,
    /** Titles that were in the library before. */
    val known: Int = 0,
    val viewings: Int = 0,
    val ratings: Int = 0,
    val words: Int = 0,
    /** Places in lists, Favorites included. */
    val listed: Int = 0,
    /** Viewings of episodes that the sources do not have. */
    val missedEpisodes: Int = 0,
)

data class TraktNotFound(
    val key: String,
    val title: String,
    val year: Int?,
    val series: Boolean,
    val viewings: Int,
    /** TMDB may know it, which needs an account. */
    val needsAccount: Boolean,
)
