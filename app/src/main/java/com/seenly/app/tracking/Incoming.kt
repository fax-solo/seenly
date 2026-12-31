package com.seenly.app.tracking

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.seenly.app.domain.tracking.SharedPage

/** What another app handed to Seenly: a video to play, or a page about something watched. */
sealed interface Incoming {
    data class Video(val uri: Uri) : Incoming
    data class Page(val page: SharedPage) : Incoming

    companion object {
        /** [from] is the package of the app it came from, when Android says so. */
        fun read(intent: Intent, from: String?): Incoming? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }?.let(::Video)
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                val heading = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE)
                Page(SharedPage.read(text, heading, from.orEmpty()))
            }
            else -> null
        }
    }
}

data class VideoFile(val name: String, val size: Long)

/** The name of a chosen file. It is all Seenly needs to know which episode it is. */
fun Context.videoFile(uri: Uri): VideoFile {
    val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    val found = runCatching {
        contentResolver.query(uri, columns, null, null, null)?.use { row ->
            if (!row.moveToFirst()) return@use null
            val name = row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(row::getString)
            val size = row.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !row.isNull(it) }?.let(row::getLong)
            name?.let { VideoFile(it, size ?: 0) }
        }
    }.getOrNull()
    return found ?: VideoFile(uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "Video", 0)
}
