package com.seenly.app.domain.recommendation

import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TasteLinkTest {

    private fun entry(
        title: String,
        status: WatchStatus,
        genres: List<String>,
        rating: Double? = null,
        lastActivity: Long = 0,
    ) = LibraryEntry(
        media = Media(
            id = title.hashCode().toLong(),
            type = MediaType.ANIME_SERIES,
            title = title,
            genres = genres,
            personalRating = rating,
        ),
        status = status,
        lastActivityAt = lastActivity,
    )

    @Test
    fun `names the title that shares most genres`() {
        val library = listOf(
            entry("One in common", WatchStatus.COMPLETED, listOf("Drama"), lastActivity = 9),
            entry("Two in common", WatchStatus.WATCHING, listOf("drama", "Fantasy", "Comedy"), lastActivity = 1),
        )
        assertEquals(
            TasteLink("Two in common", listOf("drama", "Fantasy")),
            tasteLink(listOf("Drama", "Fantasy"), library),
        )
    }

    @Test
    fun `a tie goes to what was watched last`() {
        val library = listOf(
            entry("Older", WatchStatus.COMPLETED, listOf("Drama"), lastActivity = 1),
            entry("Newer", WatchStatus.COMPLETED, listOf("Drama"), lastActivity = 2),
        )
        assertEquals("Newer", tasteLink(listOf("Drama"), library)?.title)
    }

    @Test
    fun `titles that were disliked, dropped or only planned are not a reason`() {
        val library = listOf(
            entry("Disliked", WatchStatus.COMPLETED, listOf("Drama"), rating = 3.0),
            entry("Dropped", WatchStatus.DROPPED, listOf("Drama")),
            entry("Planned", WatchStatus.PLAN_TO_WATCH, listOf("Drama")),
        )
        assertNull(tasteLink(listOf("Drama"), library))
    }
}
