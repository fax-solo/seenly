package com.seenly.app.domain.statistics

import com.seenly.app.domain.model.MediaCategory
import java.time.LocalDate
import java.time.YearMonth

data class CategoryMinutes(val category: MediaCategory, val minutes: Int)

/** What was seen in one calendar month. */
data class MonthSummary(
    val month: YearMonth,
    val minutes: Int,
    /** Largest first; categories without known time are left out. */
    val categories: List<CategoryMinutes>,
    /** Known minutes per day. A day whose lengths are unknown is present with 0. */
    val days: Map<LocalDate, Int>,
)

fun StatisticsSnapshot.monthSummary(month: YearMonth): MonthSummary {
    val seen = dailyActivity.keys.filter { YearMonth.from(it) == month }
    val byCategory = mutableMapOf<MediaCategory, Int>()
    seen.forEach { date ->
        dailyMinutes[date].orEmpty().forEach { (category, minutes) ->
            byCategory[category] = (byCategory[category] ?: 0) + minutes
        }
    }
    return MonthSummary(
        month = month,
        minutes = byCategory.values.sum(),
        categories = byCategory
            .filterValues { it > 0 }
            .map { CategoryMinutes(it.key, it.value) }
            .sortedWith(compareByDescending<CategoryMinutes> { it.minutes }.thenBy { it.category }),
        days = seen.associateWith { dailyMinutes[it].orEmpty().values.sum() },
    )
}

/** The last [count] months up to [last]; a month without viewings is a zero, not a gap. */
fun StatisticsSnapshot.recentMonths(last: YearMonth, count: Int = 12): List<MonthlyViewing> {
    val known = monthly.associateBy { YearMonth.of(it.year, it.month) }
    return (count - 1 downTo 0).map { back ->
        val month = last.minusMonths(back.toLong())
        known[month] ?: MonthlyViewing(month.year, month.monthValue, 0, 0, 0, 0)
    }
}
