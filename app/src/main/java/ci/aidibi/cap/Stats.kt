package ci.aidibi.cap

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale

/**
 * The 7 days ending on one date. [minutesPerDay] is oldest first. [wpm] and [pausesPerMin] are null without any
 * speech. [wpmDelta] and [pausesPerMinDeltaPct] compare with the 7 days before, and are null, never 0, when
 * there is nothing to compare.
 */
data class Week(
    val minutesPerDay: List<Int>,
    val total: Int,
    val daysMet: Int,
    val wpm: Int?,
    val wpmDelta: Int?,
    val pausesPerMinDeltaPct: Int?,
    val missionsUsed: Int,
    val missionsGiven: Int,
    val spokenMinutes: Double,
    val pausesPerMin: Double?,
)

/** The progress numbers, all from the stored days. Pure, so it is tested on the JVM. */
object Stats {
    private const val DAYS = 7L

    /**
     * The week ending on [end]; [days] may hold any dates, and needs the 14 up to [end] for the deltas. A mission
     * is given each day from [firstDay], the day the app was first opened, up to [asOf]: a week in progress (R62)
     * has not given the missions of the days still to come.
     */
    fun week(days: List<DayLog>, end: LocalDate, firstDay: LocalDate, asOf: LocalDate = end): Week {
        val now = window(days, end)
        val before = window(days, end.minusDays(DAYS))
        val byDate = now.associateBy { it.date }
        val from = end.minusDays(DAYS - 1)
        val minutes = (0 until DAYS).map { (byDate[from.plusDays(it)]?.practiceSec ?: 0) / 60 }
        val wpm = wpm(now)
        val wpm0 = wpm(before)
        val p = pausesPerMin(now)
        val p0 = pausesPerMin(before)
        val start = maxOf(firstDay, from)
        return Week(
            minutesPerDay = minutes,
            total = minutes.sum(),
            daysMet = minutes.count { it >= Learner.profile.goalMin },
            wpm = wpm,
            wpmDelta = if (wpm == null || wpm0 == null) null else wpm - wpm0,
            // No percentage of a week without pauses.
            pausesPerMinDeltaPct = if (p == null || p0 == null || p0 == 0.0) null else Math.round(100 * (p - p0) / p0).toInt(),
            missionsUsed = now.count { it.missionUsed },
            missionsGiven = maxOf(0L, ChronoUnit.DAYS.between(start, minOf(end, asOf)) + 1).toInt(),
            spokenMinutes = tenth(now.sumOf { it.spokenSec } / 60.0),
            pausesPerMin = p?.let { tenth(it) },
        )
    }

    /**
     * The missions of [w] that are really missed, as seen on [end] while it is today: today's mission is still
     * open until the day is over, so it does not count.
     */
    fun missed(w: Week, days: List<DayLog>, end: LocalDate): Int {
        val open = days.none { it.date == end && it.missionUsed }
        return maxOf(0, w.missionsGiven - w.missionsUsed - if (open) 1 else 0)
    }

    /** The ISO week of [d], such as "2026-W52". */
    fun weekId(d: LocalDate): String =
        String.format(Locale.ROOT, "%d-W%02d", d.get(IsoFields.WEEK_BASED_YEAR), d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    private fun tenth(x: Double): Double = Math.round(x * 10) / 10.0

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
