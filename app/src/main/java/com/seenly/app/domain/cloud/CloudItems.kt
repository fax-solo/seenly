package com.seenly.app.domain.cloud

import kotlinx.serialization.Serializable

/**
 * What is saved to the account, one item per title, list, goal and learned name.
 *
 * Items know nothing of database ids: episodes are named by season and number, titles by the
 * item's key. Defaults are not written, so new fields can be added without a new version.
 */
@Serializable
data class CloudTitle(
    val about: CloudAbout,
    /** Enough to show the title before its details are fetched again. Not compared. */
    val links: List<CloudLink> = emptyList(),
    val genres: List<String> = emptyList(),
    val poster: String? = null,
    val backdrop: String? = null,
    val seasons: List<CloudSeason> = emptyList(),
    val added: Long = 0,
    val progress: CloudProgress? = null,
    val opinion: CloudOpinion? = null,
    val notes: String? = null,
    val seen: List<CloudSeen> = emptyList(),
)

@Serializable
data class CloudAbout(
    val type: String,
    val title: String,
    val original: String? = null,
    val released: String? = null,
    val runtime: Int? = null,
    val totalSeasons: Int? = null,
    val totalEpisodes: Int? = null,
    /** The user changed these; otherwise they come from the catalogue and are not compared. */
    val edited: Boolean = false,
)

@Serializable
data class CloudLink(val provider: String, val id: String)

@Serializable
data class CloudSeason(
    /** Null: specials. */
    val n: Int? = null,
    val title: String? = null,
    val episodes: List<CloudEpisode> = emptyList(),
)

@Serializable
data class CloudEpisode(
    val n: Int? = null,
    val title: String? = null,
    val absolute: Int? = null,
    val minutes: Int? = null,
    val airs: String? = null,
)

@Serializable
data class CloudProgress(
    val status: String,
    val start: String? = null,
    val end: String? = null,
    val paused: Long? = null,
    val at: Long = 0,
)

@Serializable
data class CloudOpinion(
    val rating: Double? = null,
    val review: String? = null,
    val spoiler: Boolean = false,
    val written: Long? = null,
    val rewritten: Long? = null,
    val at: Long = 0,
)

/** Where a viewing belongs. All null: the whole title, as for films. */
@Serializable
data class CloudPlace(
    val s: Int? = null,
    val e: Int? = null,
    /** The episode's name, only when it has no number. */
    val name: String? = null,
)

@Serializable
data class CloudSeen(
    val place: CloudPlace = CloudPlace(),
    val kind: String,
    val at: Long,
    val done: Long? = null,
    val day: String,
)

@Serializable
data class CloudList(
    val name: String,
    val about: String? = null,
    val created: Long = 0,
    val order: Int = 0,
    val smart: String? = null,
    val cover: String? = null,
    val items: List<CloudListItem> = emptyList(),
)

@Serializable
data class CloudListItem(val title: String, val at: Long = 0)

@Serializable
data class CloudGoal(val target: Int, val active: Boolean = true, val created: Long = 0)

@Serializable
data class CloudName(val shown: String, val title: String? = null, val season: Int? = null)

/** Choices that hold for the whole account. */
@Serializable
data class CloudChoice(val on: Boolean)
