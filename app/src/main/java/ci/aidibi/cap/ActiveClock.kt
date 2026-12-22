package ci.aidibi.cap

/**
 * Practice time that counts only while he is at it: while a sound records or plays, and for up to
 * [graceMs] after each touch and after each sound ends. Spans that overlap count once. Times are
 * milliseconds of one clock that never goes back (SystemClock.elapsedRealtime on the phone).
 * Pure, tested on the JVM; screens call it on every touch and around recording and playback.
 */
class ActiveClock(private val graceMs: Long = 60_000L) {
    private var closedMs = 0L // spans already over
    private var from = -1L    // start of the current span; -1 before the first
    private var until = -1L   // end of the current span, maybe still to come
    private var sounds = 0    // sounds running now

    fun tap(nowMs: Long) = add(nowMs, nowMs + graceMs)

    fun startAudio(nowMs: Long) {
        add(nowMs, nowMs)
        sounds++
    }

    /** A stop with no sound running counts as a touch. */
    fun stopAudio(nowMs: Long) {
        add(nowMs, nowMs + graceMs) // while the sound still runs, the span first reaches now
        if (sounds > 0) sounds--
    }

    fun seconds(nowMs: Long): Int {
        follow(nowMs)
        val open = if (from < 0) 0L else (minOf(until, nowMs) - from).coerceAtLeast(0L)
        return ((closedMs + open) / 1000L).toInt()
    }

    /** While a sound runs, the current span lasts until now. */
    private fun follow(nowMs: Long) {
        if (sounds > 0 && from >= 0 && nowMs > until) until = nowMs
    }

    private fun add(start: Long, end: Long) {
        follow(start)
        if (from < 0 || start > until) {
            if (from >= 0) closedMs += until - from
            from = start
            until = end
        } else if (end > until) {
            until = end
        }
    }
}
