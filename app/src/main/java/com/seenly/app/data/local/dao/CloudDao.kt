package com.seenly.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.seenly.app.data.local.entity.CloudItemEntity

@Dao
interface CloudDao {

    @Upsert
    suspend fun save(item: CloudItemEntity)

    @Query("SELECT * FROM cloud_item")
    suspend fun getAll(): List<CloudItemEntity>

    @Query("SELECT * FROM cloud_item WHERE kind = :kind AND `key` = :key")
    suspend fun get(kind: String, key: String): CloudItemEntity?

    @Query("DELETE FROM cloud_item WHERE kind = :kind AND `key` = :key")
    suspend fun delete(kind: String, key: String)

    @Query("DELETE FROM cloud_item")
    suspend fun clear()

    /** Titles that came from the account and still miss their description and pictures. */
    @Query(
        """
        SELECT m.id FROM media m
        WHERE m.metadataUpdatedAt IS NULL AND EXISTS (SELECT 1 FROM provider_id p WHERE p.mediaId = m.id)
        ORDER BY RANDOM() LIMIT :limit
        """,
    )
    suspend fun withoutDetails(limit: Int): List<Long>
}
