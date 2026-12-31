package com.seenly.app.core.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Specials (a season without a number, or number 0) can be ticked but are no part of the
 * progress: a series is finished when its real episodes are seen. Only a title that has
 * nothing but specials is counted by them.
 */
private const val COUNTS =
    "(s.number > 0 OR NOT EXISTS (SELECT 1 FROM episode x JOIN season r ON r.id = x.seasonId " +
        "WHERE x.mediaId = m.id AND r.number > 0))"

/** Column expressions for queries on `media m`. */
internal const val EPISODES_WATCHED =
    "(SELECT COUNT(DISTINCT w.episodeId) FROM watch_event w JOIN episode e ON e.id = w.episodeId " +
        "JOIN season s ON s.id = e.seasonId WHERE w.mediaId = m.id AND w.completedAt IS NOT NULL " +
        "AND w.eventType = 'FIRST_WATCH' AND $COUNTS)"

internal const val EPISODES_TOTAL =
    "(SELECT COUNT(*) FROM episode e JOIN season s ON s.id = e.seasonId WHERE e.mediaId = m.id AND $COUNTS)"

/**
 * Corrects titles saved when specials still counted, also from an older backup: their total was
 * too high, so finishing every real episode did not finish the series.
 */
internal fun SupportSQLiteDatabase.takeSpecialsOutOfTotals() {
    fun real(media: String) =
        "(SELECT COUNT(*) FROM episode e JOIN season s ON s.id = e.seasonId WHERE e.mediaId = $media AND s.number > 0)"
    fun all(media: String) = "(SELECT COUNT(*) FROM episode e WHERE e.mediaId = $media)"
    val seen = "FROM watch_event w JOIN episode e ON e.id = w.episodeId JOIN season s ON s.id = e.seasonId " +
        "WHERE w.mediaId = progress.mediaId AND w.completedAt IS NOT NULL AND w.eventType = 'FIRST_WATCH' AND s.number > 0"
    execSQL(
        "UPDATE media SET totalEpisodes = ${real("media.id")} WHERE totalEpisodes = ${all("media.id")} " +
            "AND ${real("media.id")} > 0 AND ${real("media.id")} < ${all("media.id")}",
    )
    execSQL(
        "UPDATE progress SET status = 'COMPLETED', completionDate = (SELECT MAX(w.localDate) $seen) " +
            "WHERE status = 'WATCHING' AND ${real("progress.mediaId")} > 0 " +
            "AND ${real("progress.mediaId")} < ${all("progress.mediaId")} " +
            "AND (SELECT COUNT(DISTINCT w.episodeId) $seen) >= MAX(${real("progress.mediaId")}, " +
            "COALESCE((SELECT totalEpisodes FROM media WHERE id = progress.mediaId), 0))",
    )
}
