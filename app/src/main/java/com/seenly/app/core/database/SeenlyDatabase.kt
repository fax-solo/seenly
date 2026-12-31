package com.seenly.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import com.seenly.app.data.local.dao.CloudDao
import com.seenly.app.data.local.dao.EpisodeDao
import com.seenly.app.data.local.dao.GoalDao
import com.seenly.app.data.local.dao.ListDao
import com.seenly.app.data.local.dao.MediaDao
import com.seenly.app.data.local.dao.PlaybackDao
import com.seenly.app.data.local.dao.ProgressDao
import com.seenly.app.data.local.dao.SeasonDao
import com.seenly.app.data.local.dao.WatchEventDao
import com.seenly.app.data.local.entity.CloudItemEntity
import com.seenly.app.data.local.entity.EpisodeEntity
import com.seenly.app.data.local.entity.GoalEntity
import com.seenly.app.data.local.entity.GenreEntity
import com.seenly.app.data.local.entity.ListItemEntity
import com.seenly.app.data.local.entity.MediaEntity
import com.seenly.app.data.local.entity.MediaGenreCrossRef
import com.seenly.app.data.local.entity.MediaListEntity
import com.seenly.app.data.local.entity.PlaybackEntity
import com.seenly.app.data.local.entity.ProgressEntity
import com.seenly.app.data.local.entity.ProviderIdEntity
import com.seenly.app.data.local.entity.RemoteCacheEntity
import com.seenly.app.data.local.entity.SeasonEntity
import com.seenly.app.data.local.entity.TitleAliasEntity
import com.seenly.app.data.local.entity.WatchEventEntity

/**
 * The single Room database. Local data is the source of truth for everything
 * personal; provider metadata is cached in the same schema.
 *
 * Migration policy: SQLite is additive-only. Never delete or rewrite user data
 * during migrations. Every schema change must ship a Migration in [MIGRATIONS]
 * and a migration test. Destructive fallback is deliberately NOT configured:
 * losing the library is worse than an explicit, visible failure.
 */
@Database(
    entities = [
        MediaEntity::class,
        GenreEntity::class,
        MediaGenreCrossRef::class,
        ProviderIdEntity::class,
        RemoteCacheEntity::class,
        SeasonEntity::class,
        EpisodeEntity::class,
        ProgressEntity::class,
        WatchEventEntity::class,
        MediaListEntity::class,
        ListItemEntity::class,
        GoalEntity::class,
        PlaybackEntity::class,
        TitleAliasEntity::class,
        CloudItemEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class SeenlyDatabase : RoomDatabase() {

    abstract fun mediaDao(): MediaDao
    abstract fun seasonDao(): SeasonDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun progressDao(): ProgressDao
    abstract fun watchEventDao(): WatchEventDao
    abstract fun listDao(): ListDao
    abstract fun goalDao(): GoalDao
    abstract fun playbackDao(): PlaybackDao
    abstract fun cloudDao(): CloudDao

    companion object {
        const val NAME = "seenly.db"

        /**
         * v1 -> v2: external ratings (IMDb, Rotten Tomatoes, MyAnimeList). Purely
         * additive columns; existing rows keep null ratings.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN imdbId TEXT")
                db.execSQL("ALTER TABLE media ADD COLUMN imdbRating REAL")
                db.execSQL("ALTER TABLE media ADD COLUMN rottenTomatoesRating INTEGER")
                db.execSQL("ALTER TABLE media ADD COLUMN malRating REAL")
                db.execSQL("ALTER TABLE media ADD COLUMN ratingsUpdatedAt INTEGER")
            }
        }

        /** v2 -> v3: what was noticed playing in other apps. Two new tables, nothing else changes. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playback` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`videoKey` TEXT NOT NULL, `app` TEXT NOT NULL, `title` TEXT NOT NULL, `season` INTEGER, " +
                        "`episode` INTEGER, `state` TEXT NOT NULL, `durationSeconds` REAL, `playedSeconds` REAL NOT NULL, " +
                        "`ranges` TEXT NOT NULL, `instance` TEXT NOT NULL, `firstAt` INTEGER NOT NULL, " +
                        "`lastAt` INTEGER NOT NULL, `mediaId` INTEGER, `episodeId` INTEGER, `addedTitle` INTEGER NOT NULL, " +
                        "`completedAt` INTEGER, `viewingAt` INTEGER, " +
                        "FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`episodeId`) REFERENCES `episode`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_playback_videoKey` ON `playback` (`videoKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_mediaId` ON `playback` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_episodeId` ON `playback` (`episodeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_lastAt` ON `playback` (`lastAt`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `title_alias` (`name` TEXT NOT NULL, `shown` TEXT NOT NULL, " +
                        "`mediaId` INTEGER, `seasonNumber` INTEGER, `confirmed` INTEGER NOT NULL, PRIMARY KEY(`name`), " +
                        "FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_title_alias_mediaId` ON `title_alias` (`mediaId`)")
                db.takeSpecialsOutOfTotals()
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cloud_item` (`kind` TEXT NOT NULL, `key` TEXT NOT NULL, " +
                        "`mediaId` INTEGER, `listId` INTEGER, `body` TEXT NOT NULL, PRIMARY KEY(`kind`, `key`), " +
                        "FOREIGN KEY(`mediaId`) REFERENCES `media`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
                        "FOREIGN KEY(`listId`) REFERENCES `media_list`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_item_mediaId` ON `cloud_item` (`mediaId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_item_listId` ON `cloud_item` (`listId`)")
            }
        }

        /**
         * v4 -> v5: the Rotten Tomatoes audience score, beside the critics' one. Ratings found before
         * could be of a similar title, or the audience's; they are looked up again.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN rottenTomatoesAudience INTEGER")
                db.execSQL("UPDATE media SET rottenTomatoesRating = NULL")
            }
        }

        /** Registered migrations. Schema v1 is the initial full schema. */
        val MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        fun build(context: Context, name: String = NAME): SeenlyDatabase =
            Room.databaseBuilder(context.applicationContext, SeenlyDatabase::class.java, name)
                .addMigrations(*MIGRATIONS)
                .build()
    }
}
