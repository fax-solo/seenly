package com.seenly.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One episode or film noticed while it played in another app. */
@Entity(
    tableName = "playback",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["videoKey"], unique = true),
        Index("mediaId"),
        Index("episodeId"),
        Index("lastAt"),
    ],
)
data class PlaybackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Same title, season and episode: the same video, whichever app plays it. */
    val videoKey: String,
    /** Package name of the app it last played in. */
    val app: String,
    val title: String,
    val season: Int? = null,
    val episode: Int? = null,
    /** PENDING, MATCHED or REVIEW. */
    val state: String,
    val durationSeconds: Double? = null,
    val playedSeconds: Double = 0.0,
    /** Parts seen, as "0-12,40-44" in five-second steps. */
    val ranges: String = "",
    val instance: String,
    val firstAt: Long,
    val lastAt: Long,
    val mediaId: Long? = null,
    val episodeId: Long? = null,
    /** Tracking put this title in the library, so a wrong guess may take it out again. */
    val addedTitle: Boolean = false,
    val completedAt: Long? = null,
    /** Time of the viewing this added to the history; null when it was already there. */
    val viewingAt: Long? = null,
)

/** What a name in another app stands for, so the question is asked once and works offline. */
@Entity(
    tableName = "title_alias",
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("mediaId")],
)
data class TitleAliasEntity(
    @PrimaryKey val name: String,
    /** The name as it was shown. */
    val shown: String,
    /** Null: not a series or film, leave it out. */
    val mediaId: Long? = null,
    val seasonNumber: Int? = null,
    /** The user said so, rather than a search. */
    val confirmed: Boolean = false,
)
