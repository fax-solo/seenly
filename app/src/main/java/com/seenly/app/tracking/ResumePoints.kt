package com.seenly.app.tracking

import android.content.Context
import androidx.core.content.edit

/** Where each file was left, so it goes on from there. Kept on this phone only. */
class ResumePoints(context: Context) {
    // App-private and excluded from device backups (data_extraction_rules.xml).
    private val prefs = context.getSharedPreferences("resume_points", Context.MODE_PRIVATE)

    fun find(file: VideoFile): Long = prefs.getString(key(file), null)?.substringBefore(';')?.toLongOrNull() ?: 0

    fun save(file: VideoFile, positionMs: Long, durationMs: Long?, now: Long) {
        val started = positionMs >= 10_000
        val ended = durationMs != null && positionMs >= durationMs * 0.95
        prefs.edit {
            if (started && !ended) putString(key(file), "$positionMs;$now") else remove(key(file))
            val saved = prefs.all
            if (saved.size > MOST) {
                saved.entries.sortedBy { (it.value as? String)?.substringAfter(';')?.toLongOrNull() ?: 0 }
                    .take(saved.size - MOST).forEach { remove(it.key) }
            }
        }
    }

    private fun key(file: VideoFile) = "${file.name}|${file.size}"

    private companion object {
        const val MOST = 100
    }
}
