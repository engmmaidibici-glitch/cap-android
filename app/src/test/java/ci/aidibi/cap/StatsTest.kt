package ci.aidibi.cap

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsTest {
    private val end = LocalDate.of(2026, 12, 21)

    private fun day(back: Int, min: Int = 0, words: Int = 0, spoken: Int = 0, pauses: Int = 0, mission: Boolean = false) =
        DayLog(end.minusDays(back.toLong()), practiceSec = min * 60, spokenSec = spoken, words = words, pauses = pauses, missionUsed = mission)

    /** 15 to 21 December 2026, stored newest first to show that order does not matter. */
    private val week = listOf(32, 30, 35, 30, 26, 33, 8).mapIndexed { i, m -> day(6 - i, m) }.reversed()

    @Test fun theWeekOfTheBrief() {
        val w = Stats.week(week, end)
        assertEquals(listOf(32, 30, 35, 30, 26, 33, 8), w.minutesPerDay)
        assertEquals(194, w.total)
        assertEquals(5, w.daysMet)
        assertEquals(7, w.missionsGiven)
    }

    @Test fun missingDaysAreZeroAndSecondsRoundDown() {
        val days = listOf(DayLog(end, practiceSec = 1799), DayLog(end.minusDays(7), practiceSec = 3600))
        val w = Stats.week(days, end)
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 29), w.minutesPerDay)
        assertEquals(29, w.total)
        assertEquals(0, w.daysMet)
    }

    @Test fun anEmptyWeekIsAllZeros() {
        val w = Stats.week(emptyList(), end, end)
        assertEquals(Week(List(7) { 0 }, 0, 0, 0, 0, 0, 0, 1), w)
    }

    @Test fun wordsPerSpokenMinuteRounded() {
        // 100 words in 110 s: 54.5 a minute
        assertEquals(55, Stats.week(listOf(day(0, words = 60, spoken = 60), day(1, words = 40, spoken = 50)), end).wpm)
        assertEquals(0, Stats.week(listOf(day(0, words = 12)), end).wpm)
    }

    @Test fun deltasAgainstThePreviousSevenDays() {
        val days = listOf(
            day(0, words = 120, spoken = 120, pauses = 7), // 60 a minute, 3.5 pauses a minute
            day(7, words = 54, spoken = 60, pauses = 4),   // 54 a minute, 4 pauses a minute
            day(14, words = 500, spoken = 60, pauses = 50), // too old to count
        )
        val w = Stats.week(days, end)
        assertEquals(60, w.wpm)
        assertEquals(6, w.wpmDelta)
        assertEquals(-12, w.pausesPerMinDeltaPct) // -12.5 rounds up
        assertTrue(Stats.hasSpeechBothWeeks(days, end))
        assertTrue(Stats.hasPauseBase(days, end))
    }

    @Test fun noDeltaWithoutBothWeeks() {
        for (days in listOf(listOf(day(0, words = 60, spoken = 60, pauses = 3)), listOf(day(7, words = 60, spoken = 60, pauses = 3)))) {
            val w = Stats.week(days, end)
            assertEquals(0, w.wpmDelta)
            assertEquals(0, w.pausesPerMinDeltaPct)
            assertFalse(Stats.hasSpeechBothWeeks(days, end))
            assertFalse(Stats.hasPauseBase(days, end))
        }
    }

    @Test fun noPauseDeltaAgainstAWeekWithoutPauses() {
        val days = listOf(day(0, words = 60, spoken = 60, pauses = 3), day(7, words = 60, spoken = 60))
        assertEquals(0, Stats.week(days, end).pausesPerMinDeltaPct)
        assertTrue(Stats.hasSpeechBothWeeks(days, end))
        assertFalse(Stats.hasPauseBase(days, end))
    }

    @Test fun missionsOfTheWeekFromTheFirstDay() {
        val days = listOf(day(0, mission = true), day(2, mission = true), day(7, mission = true))
        assertEquals(2, Stats.week(days, end).missionsUsed)
        assertEquals(3, Stats.week(days, end, end.minusDays(2)).missionsGiven)
        assertEquals(7, Stats.week(days, end, end.minusDays(30)).missionsGiven)
        // Without a first day, the earliest stored day stands for it.
        assertEquals(3, Stats.week(listOf(day(2), day(0)), end).missionsGiven)
    }

    @Test fun weekIds() {
        assertEquals("2026-W52", Stats.weekId(end))
        assertEquals("2026-W53", Stats.weekId(LocalDate.of(2027, 1, 1)))
        assertEquals("2027-W01", Stats.weekId(LocalDate.of(2027, 1, 4)))
        assertEquals("2025-W01", Stats.weekId(LocalDate.of(2024, 12, 30)))
    }
}
