package com.seenly.app.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RatingsMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        SeenlyDatabase::class.java,
        emptyList(),
        FullPathOpenHelperFactory(),
    )

    @Test
    fun `migrate 1 to 2 keeps media and adds nullable ratings`() {
        helper.createDatabase(TEST_DB, 1).use { database ->
            database.execSQL(
                """
                INSERT INTO media (
                    id, type, title, alternateTitles, tags, directorNames,
                    castNames, locallyEdited, addedAt, lastModifiedAt, reviewIsSpoiler
                ) VALUES (1, 'MOVIE', 'Before migration', '[]', '[]', '[]', '[]', 0, 10, 10, 0)
                """.trimIndent(),
            )
        }

        val migrated = helper.runMigrationsAndValidate(
            TEST_DB,
            2,
            true,
            SeenlyDatabase.MIGRATION_1_2,
        )
        migrated.query(
            """
            SELECT title, imdbId, imdbRating, rottenTomatoesRating, malRating, ratingsUpdatedAt
            FROM media WHERE id = 1
            """.trimIndent(),
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Before migration", cursor.getString(0))
            for (column in 1..5) {
                assertTrue("rating column $column should default to null", cursor.isNull(column))
            }
        }
        migrated.close()
    }

    @Test
    fun `migrate 4 to 5 keeps the title and looks up Rotten Tomatoes again`() {
        helper.createDatabase(TEST_DB, 4).use { database ->
            database.execSQL(
                """
                INSERT INTO media (
                    id, type, title, alternateTitles, tags, directorNames, castNames, locallyEdited, addedAt, lastModifiedAt,
                    reviewIsSpoiler, rottenTomatoesRating, imdbRating
                ) VALUES (1, 'MOVIE', 'Before migration', '[]', '[]', '[]', '[]', 0, 10, 10, 0, 94, 8.1)
                """.trimIndent(),
            )
        }
        helper.runMigrationsAndValidate(TEST_DB, 5, true, SeenlyDatabase.MIGRATION_4_5).use { migrated ->
            migrated.query("SELECT title, imdbRating, rottenTomatoesRating, rottenTomatoesAudience FROM media").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Before migration", cursor.getString(0))
                assertEquals(8.1, cursor.getDouble(1), 0.0)
                assertTrue(cursor.isNull(2))
                assertTrue(cursor.isNull(3))
            }
        }
    }

    @Test
    fun `migrate 2 to 3 keeps the library and adds tracking`() {
        helper.createDatabase(TEST_DB, 2).use { database ->
            database.execSQL(
                """
                INSERT INTO media (
                    id, type, title, alternateTitles, tags, directorNames,
                    castNames, locallyEdited, addedAt, lastModifiedAt, reviewIsSpoiler
                ) VALUES (1, 'MOVIE', 'Before migration', '[]', '[]', '[]', '[]', 0, 10, 10, 0)
                """.trimIndent(),
            )
        }

        val migrated = helper.runMigrationsAndValidate(TEST_DB, 3, true, SeenlyDatabase.MIGRATION_2_3)
        migrated.query(
            "SELECT (SELECT title FROM media WHERE id = 1), (SELECT COUNT(*) FROM playback), (SELECT COUNT(*) FROM title_alias)",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Before migration", cursor.getString(0))
            assertEquals(0, cursor.getInt(1) + cursor.getInt(2))
        }
        migrated.close()
    }

    @Test
    fun `migrate 3 to 4 keeps the library and adds the saved items`() {
        helper.createDatabase(TEST_DB, 3).use { database ->
            database.execSQL(
                "INSERT INTO media (id, type, title, alternateTitles, tags, directorNames, castNames, locallyEdited, addedAt, " +
                    "lastModifiedAt, reviewIsSpoiler) VALUES (1, 'MOVIE', 'Kept', '[]', '[]', '[]', '[]', 0, 1, 1, 0)",
            )
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 4, true, SeenlyDatabase.MIGRATION_3_4)
        migrated.query("SELECT (SELECT title FROM media), (SELECT COUNT(*) FROM cloud_item)").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Kept", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        migrated.close()
    }

    @Test
    fun `migrate 2 to 3 finishes a series that only specials kept open`() {
        helper.createDatabase(TEST_DB, 2).use { database ->
            for (id in 1..2) {
                database.execSQL(
                    "INSERT INTO media (id, type, title, alternateTitles, tags, directorNames, castNames, locallyEdited, addedAt, " +
                        "lastModifiedAt, reviewIsSpoiler, totalEpisodes) VALUES ($id, 'TV_SERIES', 'Series $id', '[]', '[]', '[]', '[]', 0, 1, 1, 0, 3)",
                )
                database.execSQL("INSERT INTO season (id, mediaId, number, sortOrder) VALUES (${id}1, $id, 1, 0), (${id}2, $id, NULL, 1)")
                database.execSQL("INSERT INTO episode (id, mediaId, seasonId, number) VALUES (${id}1, $id, ${id}1, 1), (${id}2, $id, ${id}1, 2), (${id}3, $id, ${id}2, 1)")
                database.execSQL("INSERT INTO progress (mediaId, status, updatedAt) VALUES ($id, 'WATCHING', 1)")
                database.execSQL("INSERT INTO watch_event (mediaId, episodeId, eventType, startedAt, completedAt, localDate) VALUES ($id, ${id}1, 'FIRST_WATCH', 1, 1, '2026-01-02')")
            }
            database.execSQL("INSERT INTO watch_event (mediaId, episodeId, eventType, startedAt, completedAt, localDate) VALUES (1, 12, 'FIRST_WATCH', 2, 2, '2026-01-03')")
        }
        val migrated = helper.runMigrationsAndValidate(TEST_DB, 3, true, SeenlyDatabase.MIGRATION_2_3)
        migrated.query("SELECT p.status, p.completionDate, m.totalEpisodes FROM progress p JOIN media m ON m.id = p.mediaId ORDER BY m.id").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(listOf("COMPLETED", "2026-01-03", "2"), (0..2).map { cursor.getString(it) })
            assertTrue(cursor.moveToNext())
            assertEquals(listOf("WATCHING", null, "2"), (0..2).map { cursor.getString(it) })
        }
        migrated.close()
    }

    /**
     * Room asks for the database by its full path and compares that with the open helper's
     * name. It only understands "/" there, so on Windows the helper must give the full path.
     */
    private class FullPathOpenHelperFactory : SupportSQLiteOpenHelper.Factory {
        override fun create(
            configuration: SupportSQLiteOpenHelper.Configuration,
        ): SupportSQLiteOpenHelper {
            val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
            val path = configuration.name?.let { configuration.context.getDatabasePath(it).path }
            return object : SupportSQLiteOpenHelper by helper {
                override val databaseName: String? = path
            }
        }
    }

    private companion object {
        const val TEST_DB = "ratings-migration-test.db"
    }
}
