package ci.aidibi.cap

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatsTest {
    private val end = LocalDate.of(2026, 12, 21)

    private fun day(back: Int, min: Int = 0, words: Int = 0, spoken: Int = 0, pauses: Int = 0, mission: Boolean = false) =
        DayLog(end.minusDays(back.toLong()), practiceSec = min * 60, spokenSec = spoken, words = words, pauses = pauses, missionUsed = mission)

    /** 15 to 21 December 2026, stored newest first to show that order does not matter. */
    private val week = listOf(32, 30, 35, 30, 26, 33, 8).mapIndexed { i, m -> day(6 - i, m) }.reversed()

    @Test fun theWeekOfTheBrief() {
        val w = Stats.week(week, end, end.minusDays(6))
        assertEquals(listOf(32, 30, 35, 30, 26, 33, 8), w.minutesPerDay)
        assertEquals(194, w.total)
        assertEquals(5, w.daysMet)
        assertEquals(7, w.missionsGiven)
    }

    @Test fun missingDaysAreZeroAndSecondsRoundDown() {
        val days = listOf(DayLog(end, practiceSec = 1799), DayLog(end.minusDays(7), practiceSec = 3600))
        val w = Stats.week(days, end, end.minusDays(30))
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 29), w.minutesPerDay)
        assertEquals(29, w.total)
        assertEquals(0, w.daysMet)
    }

    @Test fun anEmptyWeekHasNothingMeasured() {
        val w = Stats.week(emptyList(), end, end)
        assertEquals(Week(List(7) { 0 }, 0, 0, null, null, null, 0, 1, 0.0, null), w)
    }

    @Test fun wordsPerSpokenMinuteRounded() {
        // 100 words in 110 s: 54.5 a minute
        assertEquals(55, Stats.week(listOf(day(0, words = 60, spoken = 60), day(1, words = 40, spoken = 50)), end, end).wpm)
        assertNull(Stats.week(listOf(day(0, words = 12)), end, end).wpm)
    }

    @Test fun deltasAgainstThePreviousSevenDays() {
        val days = listOf(
            day(0, words = 120, spoken = 120, pauses = 7), // 60 a minute, 3.5 pauses a minute
            day(7, words = 54, spoken = 60, pauses = 4),   // 54 a minute, 4 pauses a minute
            day(14, words = 500, spoken = 60, pauses = 50), // too old to count
        )
        val w = Stats.week(days, end, end.minusDays(30))
        assertEquals(60, w.wpm)
        assertEquals(6, w.wpmDelta)
        assertEquals(-12, w.pausesPerMinDeltaPct) // -12.5 rounds up
        assertEquals(2.0, w.spokenMinutes, 0.0)
        assertEquals(3.5, w.pausesPerMin!!, 0.0)
    }

    @Test fun spokenMinutesAndPausesToOneDecimal() {
        val w = Stats.week(listOf(day(0, words = 90, spoken = 100, pauses = 4)), end, end)
        assertEquals(1.7, w.spokenMinutes, 0.0)
        assertEquals(2.4, w.pausesPerMin!!, 0.0)
    }

    @Test fun noDeltaWithoutThePreviousWeek() {
        val w = Stats.week(listOf(day(0, words = 54, spoken = 60, pauses = 3)), end, end)
        assertEquals(54, w.wpm)
        assertNull(w.wpmDelta)
        assertNull(w.pausesPerMinDeltaPct)
        assertEquals(3.0, w.pausesPerMin!!, 0.0)
    }

    @Test fun noDeltaWithoutSpeechThisWeek() {
        val w = Stats.week(listOf(day(7, words = 60, spoken = 60, pauses = 3)), end, end.minusDays(7))
        assertNull(w.wpm)
        assertNull(w.wpmDelta)
        assertNull(w.pausesPerMinDeltaPct)
        assertNull(w.pausesPerMin)
    }

    @Test fun noPauseDeltaAgainstAWeekWithoutPauses() {
        val days = listOf(day(0, words = 60, spoken = 60, pauses = 3), day(7, words = 60, spoken = 60))
        val w = Stats.week(days, end, end.minusDays(7))
        assertEquals(0, w.wpmDelta) // a real "no change"
        assertNull(w.pausesPerMinDeltaPct)
    }

    @Test fun missionsOfTheWeekFromTheFirstDay() {
        val days = listOf(day(0, mission = true), day(2, mission = true), day(7, mission = true))
        assertEquals(2, Stats.week(days, end, end.minusDays(30)).missionsUsed)
        assertEquals(3, Stats.week(days, end, end.minusDays(2)).missionsGiven)
        assertEquals(7, Stats.week(days, end, end.minusDays(30)).missionsGiven)
        assertEquals(0, Stats.week(days, end, end.plusDays(1)).missionsGiven)
    }

    @Test fun todaysOpenMissionIsNotMissed() {
        fun missed(days: List<DayLog>, first: LocalDate) = Stats.missed(Stats.week(days, end, first), days, end)
        // The first morning: given, not used, not missed.
        assertEquals(0, missed(emptyList(), end))
        // Three days, one used earlier, today's still open: one missed.
        assertEquals(1, missed(listOf(day(2, mission = true), day(0)), end.minusDays(2)))
        // Today's used: the two earlier days are missed.
        assertEquals(2, missed(listOf(day(0, mission = true)), end.minusDays(2)))
    }

    @Test fun weekIds() {
        assertEquals("2026-W52", Stats.weekId(end))
        assertEquals("2026-W53", Stats.weekId(LocalDate.of(2027, 1, 1)))
        assertEquals("2027-W01", Stats.weekId(LocalDate.of(2027, 1, 4)))
        assertEquals("2025-W01", Stats.weekId(LocalDate.of(2024, 12, 30)))
    }

    @Test fun aWeekInProgressHasGivenOnlyTheMissionsUpToToday() {
        val wednesday = end.minusDays(4) // the week of [end] runs from end - 6
        assertEquals(3, Stats.week(emptyList(), end, end.minusDays(30), asOf = wednesday).missionsGiven)
        assertEquals(7, Stats.week(emptyList(), end, end.minusDays(30), asOf = end).missionsGiven)
        assertEquals(0, Stats.week(emptyList(), end, end, asOf = wednesday).missionsGiven) // first used after today
    }
}
