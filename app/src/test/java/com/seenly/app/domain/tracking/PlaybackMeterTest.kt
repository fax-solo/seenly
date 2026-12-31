package com.seenly.app.domain.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlaybackMeterTest {

    private val video = PlayerSnapshot(app = "player", title = "Dark S1 E1", durationMs = 1_440_000, playing = true)
    private fun at(second: Int, playing: Boolean = true) = video.copy(positionMs = second * 1000L, playing = playing)

    @Test
    fun `counts what was played, not how far it was dragged`() {
        val meter = PlaybackMeter()
        meter.update(at(0), 0)
        meter.update(at(14), 14_000)
        // Dragged from 0:20 to 20:00, then ten more seconds.
        meter.update(at(1200), 20_000)
        val report = meter.update(at(1210, playing = false), 30_000).single()
        assertEquals(30.0, report.seconds, 0.01)
        assertEquals(listOf(0..4, 240..242), report.ranges)
    }

    @Test
    fun `a pause, and waiting for the video to load, count nothing`() {
        val meter = PlaybackMeter()
        meter.update(at(0, playing = false), 0)
        meter.update(at(0), 60_000)
        assertEquals(3.0, meter.update(at(3), 70_000).single().seconds, 0.01)
    }

    @Test
    fun `without a position it still counts the time`() {
        val meter = PlaybackMeter()
        val unknown = video.copy(durationMs = null, positionMs = null)
        meter.update(unknown, 0)
        val report = meter.update(unknown, 15_000).single()
        assertEquals(15.0, report.seconds, 0.01)
        assertEquals(emptyList<IntRange>(), report.ranges)
        meter.stored(report)
        assertEquals(5.0, meter.update(unknown, 20_000).single().seconds, 0.01)
    }

    @Test
    fun `the next episode starts a new count`() {
        val meter = PlaybackMeter()
        meter.update(at(0), 0)
        val (ended, started) = meter.update(at(0).copy(title = "Dark S1 E2"), 12_000)
        assertEquals("Dark S1 E1", ended.video.title)
        assertEquals(12.0, ended.seconds, 0.01)
        assertEquals(0.0, started.seconds, 0.01)
        assertNotEquals(ended.instance, started.instance)
    }

    @Test
    fun `double speed covers twice as much`() {
        val meter = PlaybackMeter()
        meter.update(at(0).copy(speed = 2f), 0)
        val report = meter.update(at(20).copy(speed = 2f), 10_000).single()
        assertEquals(10.0, report.seconds, 0.01)
        assertEquals(listOf(0..4), report.ranges)
    }
}
