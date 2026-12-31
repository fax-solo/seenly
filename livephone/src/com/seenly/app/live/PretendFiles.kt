package com.seenly.app.live

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import org.robolectric.Robolectric

/**
 * Names of downloaded episodes, as a phone's file picker hands them over. There is no video behind
 * them: [com.seenly.app.PretendVideoPlayer] lets the time pass, forty times as fast.
 */
internal class PretendFiles : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, columns: Array<String>?, where: String?, values: Array<String>?, order: String?) =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply {
            addRow(arrayOf<Any>(names[uri.lastPathSegment!!.toInt()], 300_000_000L))
        }

    override fun getType(uri: Uri) = "video/x-matroska"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, values: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, more: Array<String>?) = 0

    companion object {
        private const val AUTHORITY = "videos.seenly.test"
        private val names = listOf(
            "[Group] Blue.Box.S02E10.1080p.WEB-DL.x265.mkv",
            "Tougen Anki - 04 [1080p].mp4",
            "02.mkv",
        )
        private var chosen = 0

        fun install() {
            Robolectric.buildContentProvider(PretendFiles::class.java).create(ProviderInfo().apply { authority = AUTHORITY })
        }

        fun name(number: Int) = names[number]
        fun address(number: Int): Uri = Uri.parse("content://$AUTHORITY/$number")

        /** The file picker: another file every time. */
        fun next(): Int = chosen.also { chosen = (chosen + 1) % names.size }

        /** What another app would send, by the number on the page. */
        fun intent(kind: String, number: Int): Intent? = if (kind == "open") {
            Intent(Intent.ACTION_VIEW).setDataAndType(address(number), "video/x-matroska")
        } else {
            val (title, link) = listOf(
                "Tougen Anki Episode 5 English Subbed - AnimeSite" to "https://animesite.example/watch/tougen-anki-episode-5",
                "Watch Dune - StreamSite" to "https://streamsite.example/film/dune",
                null to "https://streamsite.example/w/8f3k2",
            )[number]
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, link)
        }
    }
}
