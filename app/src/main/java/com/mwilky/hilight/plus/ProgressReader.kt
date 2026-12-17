package com.mwilky.hilight.plus

/** Something a notification says is under way, for the ring to drain or fill while it runs. */
sealed interface ProgressReading

/**
 * A timer as of when its notification was posted: whether it is counting down, how long is left,
 * and how long it was set for when the notification says.
 */
data class TimerReading(val running: Boolean, val remainingMs: Long, val totalMs: Long? = null) : ProgressReading

/**
 * A progress bar part way along: [fraction] done, from 0 to just under 1, plus an optional
 * stage [color] (opaque ARGB) from an Android Live Update segment when one is set.
 */
data class BarReading(val fraction: Float, val color: Long? = null) : ProgressReading

/** One segment of an Android Live Update (`Notification.ProgressStyle.Segment`). */
data class ProgressSegment(val length: Int, val color: Int)

/**
 * Reads what a notification says is under way. The Android types (a timer metric) are read by
 * the notification listener; these are the parts that only need plain values.
 */
object ProgressReader {
    const val CLOCK_PACKAGE = "com.google.android.deskclock"

    private const val STATE_RUNNING = "RUNNING"
    private val STATES = setOf(STATE_RUNNING, "PAUSED", "EXPIRED", "MISSED", "RESET")
    private const val TOTAL_MARK = 'Σ'
    private const val REMAINING_MARK = '⏳'

    /**
     * Older Google Clock draws its timer in a custom view, so the usual title and text are empty,
     * but it sorts its notifications by a key that spells the timer out, as of the moment it posted:
     * `1 0|↺3|RUNNING|▶12:16:12.338|Σ0:05:00|Δ0:00:06|⏳0:04:54` (state, then Σ the length it was
     * set for, Δ the time gone and ⏳ the time left). Null when [sortKey] isn't one of those.
     */
    fun fromSortKey(sortKey: String?): TimerReading? {
        val parts = sortKey?.split('|') ?: return null
        val state = parts.firstOrNull { it in STATES } ?: return null
        val remaining = parts.firstOrNull { it.startsWith(REMAINING_MARK) }?.let(::parseDuration) ?: return null
        val total = parts.firstOrNull { it.startsWith(TOTAL_MARK) }?.let(::parseDuration)?.takeIf { it > 0L }
        return TimerReading(running = state == STATE_RUNNING, remainingMs = remaining, totalMs = total)
    }

    /**
     * A notification showing the system's own countdown clock: [whenMs] is when it reaches zero.
     * It doesn't say how long the timer was set for. Null when it isn't counting down.
     */
    fun fromChronometer(showsChronometer: Boolean, countsDown: Boolean, whenMs: Long, postedAtMs: Long): TimerReading? {
        if (!showsChronometer || !countsDown || whenMs <= postedAtMs) return null
        return TimerReading(running = true, remainingMs = whenMs - postedAtMs)
    }

    /**
     * A progress bar that is under way. A full bar is finished rather than in progress, and a bar
     * with no length says nothing about how far along it is, so both are null.
     */
    fun fromProgressBar(progress: Int, max: Int, indeterminate: Boolean): BarReading? {
        if (indeterminate || max <= 0 || progress >= max) return null
        return BarReading(progress.coerceAtLeast(0).toFloat() / max)
    }

    /**
     * An Android Live Update (`Notification.ProgressStyle`) progress bar, optionally split into
     * coloured [segments]. Returns null while indeterminate, empty, or already at/past [max].
     * When the active segment has an opaque non-black colour, it is carried on [BarReading.color]
     * so auto-colour and progress-only rules can match the live update's stage.
     */
    fun fromProgressStyle(
        progress: Int,
        max: Int,
        indeterminate: Boolean,
        segments: List<ProgressSegment> = emptyList()
    ): BarReading? {
        if (indeterminate) return null
        val effectiveMax = if (max > 0) max else segments.sumOf { it.length.coerceAtLeast(0) }
        if (effectiveMax <= 0 || progress >= effectiveMax) return null
        val clamped = progress.coerceAtLeast(0)
        var cursor = 0
        var activeColor: Long? = null
        for (segment in segments) {
            if (segment.length <= 0) continue
            val next = cursor + segment.length
            if (clamped < next) {
                activeColor = usableSegmentColor(segment.color)
                break
            }
            cursor = next
        }
        return BarReading(fraction = clamped.toFloat() / effectiveMax, color = activeColor)
    }

    /**
     * Unset `ProgressStyle.Segment` colours default to transparent (0), and pure black would
     * blank the ring; ignore both so callers fall back to the app icon or rule colour.
     */
    private fun usableSegmentColor(argb: Int): Long? {
        val alpha = (argb ushr 24) and 0xFF
        val rgb = argb and 0x00FFFFFF
        if (alpha == 0 || rgb == 0) return null
        return 0xFF000000L or rgb.toLong()
    }

    /** `Σ0:05:00` or `⏳-0:00:03` as milliseconds; null if it isn't hours, minutes and seconds. */
    private fun parseDuration(part: String): Long? {
        val text = part.drop(1).trim()
        val fields = text.removePrefix("-").split(':').map { it.toLongOrNull() ?: return null }
        if (fields.size != 3) return null
        val ms = ((fields[0] * 60 + fields[1]) * 60 + fields[2]) * 1000L
        return if (text.startsWith("-")) -ms else ms
    }
}

/**
 * What the ring's progress slot should show for one notification: a timer ([totalMs] long,
 * ending at [endsAtElapsedMs] on the elapsed-realtime clock) or a bar ([fraction] done, with
 * [totalMs] 0), with the look and conditions of the app rule it came through.
 */
data class ProgressShow(
    val key: String,
    val totalMs: Long,
    val endsAtElapsedMs: Long,
    val fraction: Float,
    val color: Long,
    val brightness: Float,
    val requiresFaceDown: Boolean,
    val dndMode: DndMode,
    val quietHoursMode: QuietHoursMode,
    val quietStartMinutes: Int?,
    val quietEndMinutes: Int?
) {
    val isTimer: Boolean get() = totalMs > 0L
}
