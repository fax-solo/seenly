package com.seenly.app.domain.statistics

import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.MediaCategory
import com.seenly.app.domain.model.MediaType
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonthSummaryTest {

    private val december = YearMonth.of(2026, 12)

    private fun viewing(day: LocalDate, type: MediaType, minutes: Int?) = CompletedViewing(
        mediaId = 1,
        mediaType = type,
        episodeId = if (type.hasEpisodes) 7 else null,
        eventType = EventType.FIRST_WATCH,
        localDate = day,
        minutes = minutes,
    )

    private fun snapshot(vararg viewings: CompletedViewing, today: LocalDate = LocalDate.of(2026, 12, 20)) =
        StatisticsEngine.calculate(StatisticsInput(viewings = viewings.toList()), today)

    @Test
    fun `a month adds up its days and categories`() {
        val fifth = LocalDate.of(2026, 12, 5)
        val month = snapshot(
            viewing(fifth, MediaType.ANIME_SERIES, 24),
            viewing(fifth, MediaType.MOVIE, 150),
            viewing(LocalDate.of(2026, 12, 6), MediaType.ANIME_MOVIE, 100),
            viewing(LocalDate.of(2026, 11, 30), MediaType.TV_SERIES, 45),
        ).monthSummary(december)

        assertEquals(274, month.minutes)
        assertEquals(mapOf(fifth to 174, LocalDate.of(2026, 12, 6) to 100), month.days)
        assertEquals(
            listOf(CategoryMinutes(MediaCategory.MOVIES, 150), CategoryMinutes(MediaCategory.ANIME, 124)),
            month.categories,
        )
    }

    @Test
    fun `a day of unknown length still counts as a day with viewings`() {
        val day = LocalDate.of(2026, 12, 2)
        val month = snapshot(viewing(day, MediaType.ANIME_SERIES, null)).monthSummary(december)

        assertEquals(mapOf(day to 0), month.days)
        assertEquals(0, month.minutes)
        assertTrue(month.categories.isEmpty())
    }

    @Test
    fun `viewings dated after today are left out`() {
        val month = snapshot(viewing(LocalDate.of(2026, 12, 25), MediaType.MOVIE, 90)).monthSummary(december)
        assertTrue(month.days.isEmpty())
    }

    @Test
    fun `months without viewings are shown as zero`() {
        val months = snapshot(
            viewing(LocalDate.of(2026, 9, 1), MediaType.MOVIE, 60),
            viewing(LocalDate.of(2026, 12, 1), MediaType.MOVIE, 90),
        ).recentMonths(december, count = 4)

        assertEquals(listOf(9, 10, 11, 12), months.map { it.month })
        assertEquals(listOf(60L, 0L, 0L, 90L), months.map { it.knownMinutes })
    }
}
