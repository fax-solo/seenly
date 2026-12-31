package com.seenly.app.domain.tracking

import java.util.UUID

/** What a player reports at one moment. Times are in milliseconds. */
data class PlayerSnapshot(
    /** The player's package name. */
    val app: String,
    val title: String,
    val others: List<String> = emptyList(),
    val host: String? = null,
    val path: String? = null,
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    val speed: Float = 1f,
    val playing: Boolean = false,
    /** The user opened this file in Seenly, so it is worth a question when its name says little. */
    val chosen: Boolean = false,
) {
    /** Playing on a site where almost nothing is a series or film. */
    val isSocial: Boolean get() = host != null && socialSites.containsMatchIn(host)
}

private val socialSites = Regex(
    """(?:^|\.)(?:youtube\.com|youtu\.be|twitch\.tv|kick\.com|tiktok\.com|instagram\.com|facebook\.com|x\.com|twitter\.com|reddit\.com|vimeo\.com|dailymotion\.com|udemy\.com|coursera\.org|linkedin\.com|spotify\.com|soundcloud\.com)$""",
)

/** What was watched of one video since it started. Safe to send twice: only [seconds] adds up. */
data class PlaybackReport(
    val video: PlayerSnapshot,
    /** One uninterrupted stay on the same video. */
    val instance: String,
    /** Seconds of playback since the last report that was kept. */
    val seconds: Double,
    /** The parts seen during this stay, in steps of [BUCKET_SECONDS]. */
    val ranges: List<IntRange>,
) {
    val durationSeconds: Double? get() = video.durationMs?.takeIf { it > 0 }?.div(1000.0)
}

const val BUCKET_SECONDS = 5

/** Measures one player: how long it really played, and which parts, not how far it was dragged. */
class PlaybackMeter {
    private var last: PlayerSnapshot? = null
    private var lastAt = 0L
    private var instance = UUID.randomUUID().toString()
    private var seconds = 0.0
    private var seen = emptyList<IntRange>()

    /**
     * Counts the time since the previous call. Returns the video that just ended, if another one
     * took its place, followed by the current one.
     */
    fun update(now: PlayerSnapshot, elapsedRealtimeMs: Long): List<PlaybackReport> {
        val before = last
        val same = before != null && before.isSameVideo(now)
        if (before != null) count(before, elapsedRealtimeMs - lastAt, now.positionMs.takeIf { same })
        val ended = if (before != null && !same) report().takeIf { it.seconds > 0 } else null
        if (!same) {
            instance = UUID.randomUUID().toString()
            seconds = 0.0
            seen = emptyList()
        }
        // Players often learn the length a moment after they start.
        last = if (same && now.durationMs == null) now.copy(durationMs = before.durationMs) else now
        lastAt = elapsedRealtimeMs
        return listOfNotNull(ended, report())
    }

    /** Called once a report was stored, so its seconds are not counted again. */
    fun stored(report: PlaybackReport) {
        if (report.instance == instance) seconds = (seconds - report.seconds).coerceAtLeast(0.0)
    }

    private fun report() = PlaybackReport(last!!, instance, seconds, seen)

    private fun count(from: PlayerSnapshot, elapsedMs: Long, positionMs: Long?) {
        if (!from.playing || elapsedMs <= 0) return
        val speed = from.speed.takeIf { it > 0f && it.isFinite() } ?: 1f
        var played = minOf(elapsedMs, MAX_GAP_MS) / 1000.0
        val start = from.positionMs
        if (start != null && start >= 0) {
            var end = start + played * 1000 * speed
            // Stopped to load: the player got less far than the clock.
            if (positionMs != null && positionMs >= start && positionMs < end) end = positionMs.toDouble()
            from.durationMs?.takeIf { it > 0 }?.let { end = minOf(end, it.toDouble()) }
            if (end <= start) return
            played = minOf(played, (end - start) / 1000 / speed)
            val first = (start / 1000 / BUCKET_SECONDS).toInt()
            seen = merge(seen, listOf(first..(end / 1000 / BUCKET_SECONDS).toInt()))
        }
        seconds += played
    }

    private fun PlayerSnapshot.isSameVideo(other: PlayerSnapshot): Boolean {
        if (app != other.app || title != other.title || others != other.others || path != other.path) return false
        val a = durationMs ?: return true
        val b = other.durationMs ?: return true
        return kotlin.math.abs(a - b) <= 2_000
    }

    companion object {
        /** A longer silence means the phone was asleep, not that someone watched. */
        private const val MAX_GAP_MS = 5 * 60_000L

        fun merge(a: List<IntRange>, b: List<IntRange>): List<IntRange> {
            val out = mutableListOf<IntRange>()
            for (range in (a + b).filter { it.first in 0..it.last }.sortedBy { it.first }) {
                val top = out.lastOrNull()
                if (top != null && range.first <= top.last + 1) {
                    out[out.lastIndex] = top.first..maxOf(top.last, range.last)
                } else {
                    out += range
                }
            }
            return out
        }

        fun secondsIn(ranges: List<IntRange>): Double =
            ranges.sumOf { it.last - it.first + 1 }.toDouble() * BUCKET_SECONDS
    }
}
