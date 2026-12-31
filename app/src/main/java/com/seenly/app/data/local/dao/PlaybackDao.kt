package com.seenly.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.seenly.app.data.local.entity.PlaybackEntity
import com.seenly.app.data.local.entity.TitleAliasEntity
import kotlinx.coroutines.flow.Flow

data class PlaybackRow(
    @Embedded val playback: PlaybackEntity,
    val mediaTitle: String?,
    val posterUrl: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val runtimeMinutes: Int?,
)

@Dao
interface PlaybackDao {

    @Insert
    suspend fun insert(playback: PlaybackEntity): Long

    @Update
    suspend fun update(playback: PlaybackEntity)

    @Query("SELECT * FROM playback WHERE id = :id")
    suspend fun get(id: Long): PlaybackEntity?

    @Query("SELECT * FROM playback WHERE videoKey = :key")
    suspend fun byKey(key: String): PlaybackEntity?

    @Query("SELECT * FROM playback WHERE state = :state ORDER BY lastAt DESC")
    suspend fun byState(state: String): List<PlaybackEntity>

    @Query("SELECT COUNT(*) FROM playback WHERE mediaId = :mediaId AND id != :except")
    suspend fun othersOn(mediaId: Long, except: Long): Int

    @Query("SELECT COUNT(*) FROM list_item WHERE mediaId = :mediaId")
    suspend fun listsWith(mediaId: Long): Int

    @Query("DELETE FROM playback WHERE id = :id")
    suspend fun delete(id: Long)

    /** What was watched long ago in a browser but arrived just now stays as long as the rest. */
    @Query("DELETE FROM playback WHERE lastAt < :before AND firstAt < :before")
    suspend fun deleteOlderThan(before: Long)

    @Query(
        """
        SELECT p.*, m.title AS mediaTitle, m.posterUrl AS posterUrl, s.number AS seasonNumber,
          e.number AS episodeNumber, COALESCE(e.runtimeMinutes, m.runtimeMinutes) AS runtimeMinutes
        FROM playback p
        LEFT JOIN media m ON m.id = p.mediaId
        LEFT JOIN episode e ON e.id = p.episodeId
        LEFT JOIN season s ON s.id = e.seasonId
        ORDER BY p.state = 'REVIEW' DESC, p.lastAt DESC LIMIT 200
        """,
    )
    fun observe(): Flow<List<PlaybackRow>>

    @Upsert
    suspend fun saveAlias(alias: TitleAliasEntity)

    @Query("SELECT * FROM title_alias WHERE name = :name")
    suspend fun alias(name: String): TitleAliasEntity?

    @Query("SELECT * FROM title_alias WHERE mediaId IS NULL ORDER BY shown")
    fun observeIgnored(): Flow<List<TitleAliasEntity>>

    @Query("SELECT * FROM title_alias")
    suspend fun allAliases(): List<TitleAliasEntity>

    @Query("DELETE FROM title_alias")
    suspend fun deleteAllAliases()

    @Query("DELETE FROM title_alias WHERE name = :name")
    suspend fun deleteAlias(name: String)
}
