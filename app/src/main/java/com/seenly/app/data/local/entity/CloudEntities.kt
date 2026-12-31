package com.seenly.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/**
 * What this phone and the account last agreed on, per saved item. Comparing with it shows what
 * changed or was deleted since, so no other table needs change times or deletion marks.
 */
@Entity(
    tableName = "cloud_item",
    primaryKeys = ["kind", "key"],
    foreignKeys = [
        ForeignKey(
            entity = MediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = MediaListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("mediaId"), Index("listId")],
)
data class CloudItemEntity(
    val kind: String,
    val key: String,
    /** The title or list here. Null after it was deleted. */
    val mediaId: Long? = null,
    val listId: Long? = null,
    val body: String,
)
