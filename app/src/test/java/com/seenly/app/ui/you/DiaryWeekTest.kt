package com.seenly.app.ui.you

import com.seenly.app.domain.statistics.DayTitle
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** The last seven days as tapes: which days, in which order, and how long each row is. */
class DiaryWeekTest {

    private val today = LocalDate.of(2026, 5, 20)
    private fun title(id: Long, minutes: Int) = DayTitle(id, "Title $id", minutes, 1)

    @Test
    fun `seven days up to today, the busiest one fills its row`() {
        val week = diaryWeek(mapOf(today to listOf(title(1, 30), title(2, 90)), today.minusDays(3) to listOf(title(1, 60)), today.minusDays(7) to listOf(title(1, 600))), today)
        assertEquals((14..20).toList(), week.map { it.date.dayOfMonth })
        assertEquals(listOf(0f, 0f, 0f, 0.5f, 0f, 0f, 1f), week.map { it.length })
        assertEquals(listOf(2L, 1L), week.last().titles.map { it.mediaId })
        assertEquals(120, week.last().minutes)
    }

    @Test
    fun `short days can still be seen, several titles stay wide enough to touch`() {
        val week = diaryWeek(mapOf(today to listOf(title(1, 900)), today.minusDays(1) to listOf(title(2, 5)), today.minusDays(2) to listOf(title(3, 0), title(4, 0))), today)
        assertEquals(0.04f, week[5].length, 0.001f)
        assertEquals(0.48f, week[4].length, 0.001f)
        assertEquals(List(7) { 0f }, diaryWeek(emptyMap(), today).map { it.length })
    }
}
