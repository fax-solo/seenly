package com.seenly.app.ui.now

import com.seenly.app.domain.model.ActivityItem
import com.seenly.app.domain.model.ContinueWatchingItem
import com.seenly.app.domain.model.Episode
import com.seenly.app.domain.model.EventType
import com.seenly.app.domain.model.LibraryEntry
import com.seenly.app.domain.model.Media
import com.seenly.app.domain.model.MediaType
import com.seenly.app.domain.model.UpcomingEpisode
import com.seenly.app.domain.model.WatchStatus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class NowListTest {

    private val today = LocalDate.of(2026, 12, 31)

    private fun show(id: Long, airs: LocalDate? = null, seen: Int = 0, of: Int = 12, minutes: Int? = 24) = ContinueWatchingItem(
        entry = LibraryEntry(Media(id = id, type = MediaType.TV_SERIES, title = "Show $id"), WatchStatus.WATCHING),
        nextEpisode = Episode(id = id * 10, mediaId = id, seasonId = 1, number = seen + 1, airDate = airs, runtimeMinutes = minutes),
        seasonNumber = 1, seasonWatched = seen, seasonTotal = of,
    )

    private fun coming(id: Long, date: LocalDate, episode: Int = 5) =
        UpcomingEpisode(id, "Show $id", null, MediaType.TV_SERIES, id * 100 + episode, 1, 1, episode, null, date)

    private fun seen(id: Long, date: LocalDate, episode: Int) =
        ActivityItem(id * 100 + episode, id, "Show $id", null, MediaType.TV_SERIES, id * 10, 1, episode, null, 0, date, EventType.FIRST_WATCH)

    private fun ids(items: List<ContinueWatchingItem>) = items.map { it.entry.media.id }

    @Test
    fun `only what is out is ready, in the chosen order`() {
        val shows = listOf(show(1, seen = 2), show(2, airs = today.plusDays(1)), show(3, airs = today, seen = 11, minutes = null), show(4, seen = 5, minutes = 10))
        assertEquals(listOf(1L, 3L, 4L), ids(readyToWatch(shows, today, NowSort.LAST_WATCHED)))
        assertEquals(listOf(3L, 4L, 1L), ids(readyToWatch(shows, today, NowSort.LEAST_LEFT)))
        assertEquals(listOf(4L, 1L, 3L), ids(readyToWatch(shows, today, NowSort.SHORTEST)))
    }

    @Test
    fun `marking a show does not move it`() {
        assertEquals(listOf(1L, 2L, 3L), keepPlaces(emptyList(), listOf(1, 2, 3)))
        // 3 was marked and is now the last one watched.
        assertEquals(listOf(1L, 2L, 3L), keepPlaces(listOf(1, 2, 3), listOf(3, 1, 2)))
        // 2 is finished; then that is undone, and another one was added.
        assertEquals(listOf(1L, 3L), keepPlaces(listOf(1, 2, 3), listOf(1, 3)))
        assertEquals(listOf(9L, 1L, 2L, 3L), keepPlaces(listOf(1, 3), listOf(9, 1, 2, 3)))
    }

    @Test
    fun `coming names each show once and leaves out what is ready`() {
        val upcoming = listOf(coming(1, today.plusDays(1)), coming(2, today.plusDays(2)), coming(2, today.plusDays(9), 6))
        assertEquals(listOf(2L), comingSoon(upcoming, listOf(show(1))).map { it.mediaId })
    }

    @Test
    fun `the week has what was seen, what is out and what comes`() {
        val week = weekAround(
            today,
            recent = listOf(seen(1, today, 3), seen(1, today.minusDays(1), 2), seen(1, today.minusDays(1), 1), seen(1, today.minusDays(5), 1)),
            watching = listOf(show(2, airs = today.minusDays(2)), show(3, airs = today)),
            upcoming = listOf(coming(3, today), coming(4, today.plusDays(6)), coming(5, today.plusDays(7))),
        )
        assertEquals(listOf(-2L, -1L, 0L, 6L), week.map { it.date.toEpochDay() - today.toEpochDay() })
        assertEquals(listOf(WeekState.OUT), week[0].entries.map { it.state })
        assertEquals(listOf(2 to WeekState.SEEN), week[1].entries.map { it.count to it.state })
        assertEquals(listOf(1L to WeekState.SEEN, 3L to WeekState.OUT), week[2].entries.map { it.mediaId to it.state })
        assertEquals(listOf(WeekState.COMING), week[3].entries.map { it.state })
    }

    @Test
    fun `today is there also without anything`() {
        assertEquals(listOf(WeekDay(today, emptyList())), weekAround(today, emptyList(), emptyList(), emptyList()))
    }
}
