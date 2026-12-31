package com.seenly.app.domain.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudMergeTest {

    private fun first(e: Int, at: Long = e.toLong()) = CloudSeen(CloudPlace(1, e), "FIRST_WATCH", at, at, "2026-01-0$e")
    private fun series(vararg seen: CloudSeen, status: String = "WATCHING", at: Long = 1) = CloudTitle(
        about = CloudAbout("TV_SERIES", "Harbour Lights", totalEpisodes = 4),
        seasons = listOf(
            CloudSeason(1, episodes = (1..4).map { CloudEpisode(it) }),
            CloudSeason(null, episodes = listOf(CloudEpisode(1))),
        ),
        progress = CloudProgress(status, at = at),
        seen = seen.toList(),
    )

    @Test
    fun `viewings from both phones are kept`() {
        val base = series(first(1))
        val merged = CloudMerge.titles(base, series(first(1), first(2)), series(first(1), first(3)))
        assertEquals(listOf(1, 2, 3), merged.seen.map { it.place.e })
        assertEquals("WATCHING", merged.progress?.status)
    }

    @Test
    fun `an episode unticked on one phone stays unticked, whichever phone combines`() {
        val base = series(first(1), first(2))
        val without = series(first(1))
        val more = series(first(1), first(2), first(3))
        assertEquals(listOf(1, 3), CloudMerge.titles(base, without, more).seen.map { it.place.e })
        assertEquals(listOf(1, 3), CloudMerge.titles(base, more, without).seen.map { it.place.e })
    }

    @Test
    fun `a first sign-in deletes nothing`() {
        val merged = CloudMerge.titles(null, series(first(1)), series(first(2)))
        assertEquals(listOf(1, 2), merged.seen.map { it.place.e })
    }

    @Test
    fun `the same episode ticked on both phones is one viewing, the earlier one`() {
        val merged = CloudMerge.titles(series(), series(first(1, at = 50)), series(first(1, at = 20)))
        assertEquals(listOf(20L), merged.seen.map { it.at })
    }

    @Test
    fun `a rewatch is never dropped`() {
        val again = first(1, at = 90).copy(kind = "REWATCH")
        val merged = CloudMerge.titles(series(first(1)), series(first(1), again), series(first(1), first(2)))
        assertEquals(3, merged.seen.size)
    }

    @Test
    fun `halves seen on two phones finish the series`() {
        val merged = CloudMerge.titles(null, series(first(1), first(2)), series(first(3), first(4)))
        assertEquals("COMPLETED", merged.progress?.status)
        assertEquals("2026-01-04", merged.progress?.end)
    }

    @Test
    fun `specials do not finish the series`() {
        val special = CloudSeen(CloudPlace(null, 1), "FIRST_WATCH", 9, 9, "2026-01-09")
        val merged = CloudMerge.titles(null, series(first(1), first(2)), series(first(3), special))
        assertEquals("WATCHING", merged.progress?.status)
    }

    @Test
    fun `a dropped series is not picked up again by combining`() {
        val merged = CloudMerge.titles(null, series(first(1), status = "DROPPED", at = 9), series(first(2), at = 5))
        assertEquals("DROPPED", merged.progress?.status)
    }

    @Test
    fun `the later change wins only when both changed`() {
        val base = series(at = 1)
        val hold = series(status = "ON_HOLD", at = 5)
        val dropped = series(status = "DROPPED", at = 8)
        assertEquals("DROPPED", CloudMerge.titles(base, hold, dropped).progress?.status)
        assertEquals("DROPPED", CloudMerge.titles(base, dropped, hold).progress?.status)
        // Unchanged there, however late it was touched.
        assertEquals("ON_HOLD", CloudMerge.titles(base, hold, series(at = 99)).progress?.status)
    }

    @Test
    fun `a removed rating stays removed`() {
        val rated = series().copy(opinion = CloudOpinion(rating = 8.0))
        assertNull(CloudMerge.titles(rated, series(), rated).opinion)
        assertNull(CloudMerge.titles(rated, rated, series()).opinion)
        assertEquals(8.0, CloudMerge.titles(null, series(), rated).opinion?.rating)
    }

    @Test
    fun `combining the other way round gives the same viewings and status`() {
        val base = series(first(1), first(2))
        val a = series(first(1), first(3))
        val b = series(first(1), first(2), first(4), status = "ON_HOLD", at = 7)
        val ab = CloudMerge.titles(base, a, b)
        val ba = CloudMerge.titles(base, b, a)
        assertEquals(ab.seen, ba.seen)
        assertEquals(ab.progress, ba.progress)
    }

    @Test
    fun `lists keep additions and removals from both`() {
        fun list(vararg titles: String, name: String = "Best") = CloudList(name, items = titles.map { CloudListItem(it) })
        val base = list("a", "b", "c")
        val merged = CloudMerge.lists(base, list("c", "a", "d"), list("a", "b", "c", "e", name = "Best ever"))
        assertEquals(listOf("c", "a", "d", "e"), merged.items.map { it.title })
        assertEquals("Best ever", merged.name)
    }

    @Test
    fun `new catalogue details alone are not worth an upload`() {
        val old = series(first(1))
        val refreshed = old.copy(poster = "new", seasons = emptyList(), genres = listOf("Drama"), progress = old.progress?.copy(at = 50))
        assertEquals(CloudMerge.essence(old), CloudMerge.essence(refreshed))
        assertNotEquals(CloudMerge.essence(old), CloudMerge.essence(series(first(1), first(2))))
        val renamed = old.copy(about = old.about.copy(title = "My name", edited = true))
        assertNotEquals(CloudMerge.essence(old), CloudMerge.essence(renamed))
    }
}
