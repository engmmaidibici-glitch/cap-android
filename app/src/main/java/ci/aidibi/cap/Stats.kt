package ci.aidibi.cap

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * The 7 days ending on one date. [minutesPerDay] is oldest first. [wpmDelta] and [pausesPerMinDeltaPct]
 * compare with the 7 days before, and are 0 when there is nothing to compare.
 */
data class Week(
    val minutesPerDay: List<Int>,
    val total: Int,
    val daysMet: Int,
    val wpm: Int,
    val wpmDelta: Int,
    val pausesPerMinDeltaPct: Int,
    val missionsUsed: Int,
    val missionsGiven: Int,
)

/** The progress numbers, all from the stored days. Pure, so it is tested on the JVM. */
object Stats {
    private const val DAYS = 7L

    /**
     * The week ending on [end]; [days] may hold any dates, and needs the 14 up to [end] for the deltas. A mission
     * is given each day from [firstDay] on (the earliest day in [days] when not passed).
     */
    fun week(days: List<DayLog>, end: LocalDate, firstDay: LocalDate? = null): Week {
        val now = window(days, end)
        val before = window(days, end.minusDays(DAYS))
        val byDate = now.associateBy { it.date }
        val from = end.minusDays(DAYS - 1)
        val minutes = (0 until DAYS).map { (byDate[from.plusDays(it)]?.practiceSec ?: 0) / 60 }
        val wpm = wpm(now)
        val wpm0 = wpm(before)
        val p = pausesPerMin(now)
        val p0 = pausesPerMin(before)
        val first = firstDay ?: days.minOfOrNull { it.date }
        val start = if (first == null || first < from) from else first
        return Week(
            minutesPerDay = minutes,
            total = minutes.sum(),
            daysMet = minutes.count { it >= DayPlan.TARGET_MIN },
            wpm = wpm ?: 0,
            wpmDelta = if (wpm == null || wpm0 == null) 0 else wpm - wpm0,
            pausesPerMinDeltaPct = if (p == null || p0 == null || p0 == 0.0) 0 else Math.round(100 * (p - p0) / p0).toInt(),
            missionsUsed = now.count { it.missionUsed },
            missionsGiven = maxOf(0L, ChronoUnit.DAYS.between(start, end) + 1).toInt(),
        )
    }

    /** Whether the words per minute have something to compare with: speech in this week and in the one before. */
    fun hasSpeechBothWeeks(days: List<DayLog>, end: LocalDate): Boolean =
        wpm(window(days, end)) != null && wpm(window(days, end.minusDays(DAYS))) != null

    /** Whether the pauses can be compared: speech in both weeks, and pauses in the earlier one. */
    fun hasPauseBase(days: List<DayLog>, end: LocalDate): Boolean =
        hasSpeechBothWeeks(days, end) && window(days, end.minusDays(DAYS)).sumOf { it.pauses } > 0

    /** The ISO week of [d], such as "2026-W52". */
    fun weekId(d: LocalDate): String =
        String.format(Locale.ROOT, "%d-W%02d", d.get(IsoFields.WEEK_BASED_YEAR), d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    private fun window(days: List<DayLog>, end: LocalDate): List<DayLog> {
        val from = end.minusDays(DAYS - 1)
        return days.filter { it.date >= from && it.date <= end }
    }

    /** Words per minute of speech, or null without any. */
    private fun wpm(days: List<DayLog>): Int? {
        val sec = days.sumOf { it.spokenSec }
        return if (sec <= 0) null else Math.round(days.sumOf { it.words } * 60.0 / sec).toInt()
    }

    private fun pausesPerMin(days: List<DayLog>): Double? {
        val sec = days.sumOf { it.spokenSec }
        return if (sec <= 0) null else days.sumOf { it.pauses } * 60.0 / sec
    }
}
