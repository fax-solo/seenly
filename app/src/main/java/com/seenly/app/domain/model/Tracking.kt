package com.seenly.app.domain.model

enum class TrackedState { PENDING, MATCHED, REVIEW }

/** An episode or film finished in a browser that is linked to the account. */
data class BrowserWatch(
    val id: String,
    val title: String,
    val season: Int?,
    val episode: Int?,
    val minutes: Int?,
    /** It played on an anime site, which settles which of two titles with one name it was. */
    val anime: Boolean,
    val at: Long,
)

/** An episode or film noticed while it played in another app. */
data class TrackedVideo(
    val id: Long,
    val app: String,
    /** The name the other app gave it. */
    val detectedTitle: String,
    val detectedSeason: Int?,
    val detectedEpisode: Int?,
    val state: TrackedState,
    val mediaId: Long?,
    val mediaTitle: String?,
    val posterUrl: String?,
    val season: Int?,
    val episode: Int?,
    /** 0..1 of the video that was really seen. */
    val seen: Double,
    val finished: Boolean,
    val lastAt: Long,
) {
    companion object {
        /** Stands in [app] for a browser linked to the account. */
        const val LINKED_BROWSER = "linked-browser"
    }
}

data class IgnoredTitle(val name: String, val shown: String)

/** What the user says a video is: a title from their library or from a catalogue. */
sealed interface TitleChoice {
    data class InLibrary(val mediaId: Long) : TitleChoice
    data class FromCatalogue(val provider: ProviderId, val externalId: String) : TitleChoice
}
