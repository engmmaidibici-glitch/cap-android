package ci.aidibi.cap

import ci.aidibi.cap.StepKind.LESSON
import ci.aidibi.cap.StepKind.LISTEN
import ci.aidibi.cap.StepKind.MAKEUP
import ci.aidibi.cap.StepKind.MISSION
import ci.aidibi.cap.StepKind.MON_JOUR
import ci.aidibi.cap.StepKind.RACONTE
import ci.aidibi.cap.StepKind.REVIEW
import ci.aidibi.cap.StepKind.TALK
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayPlanTest {
    private val D = LocalDate.of(2026, 12, 21)

    private fun i(done: Set<StepKind> = emptySet(), last: Int = 3, yesterday: Boolean = true, first: Boolean = false, passed: Set<StepKind> = emptySet()) =
        DayInput(D, done, last, yesterday, first, ReminderTimes(), passed)

    private val usual = listOf(LESSON, MON_JOUR, MISSION, LISTEN, TALK, RACONTE, REVIEW)

    // plan

    @Test fun missedDayPutsMakeupFirstAndHoldsTheLesson() {
        val p = DayPlan.build(DayInput(D, emptySet(), lastLessonId = 3, yesterdayTalkDone = false, isFirstDay = false, times = ReminderTimes()))
        assertEquals(StepKind.MAKEUP, p.steps.first().kind); assertTrue(p.makeupRequired); assertEquals(3, p.lessonId)
        assertEquals(listOf(MAKEUP) + usual, p.steps.map { it.kind })
        assertEquals(MAKEUP, p.next!!.kind)
    }

    @Test fun afterMakeupTheNewLessonOpens() {
        val p = DayPlan.build(i(done = setOf(StepKind.MAKEUP), last = 3, yesterday = false))
        assertEquals(4, p.lessonId)
        assertEquals(StepState.DONE, p.steps.first().state)
        assertEquals(LESSON, p.next!!.kind)
    }

    @Test fun firstDayHasNoMakeupAndOpensLessonOne() {
        val p = DayPlan.build(i(last = 0, yesterday = false, first = true))
        assertFalse(p.makeupRequired)
        assertEquals(usual, p.steps.map { it.kind })
        assertEquals(1, p.lessonId)
    }

    @Test fun noMakeupStepWhenYesterdayWasDone() {
        val p = DayPlan.build(i(done = setOf(MAKEUP)))
        assertFalse(p.makeupRequired)
        assertEquals(usual, p.steps.map { it.kind })
        assertEquals(4, p.lessonId)
    }

    @Test fun missionDoesNotBlock() { assertEquals(StepKind.LISTEN, DayPlan.build(i(done = setOf(LESSON, MON_JOUR))).next!!.kind) }

    @Test fun missionIsLaterUntilDoneAndNeverNow() {
        val open = DayPlan.build(i(done = setOf(LESSON, MON_JOUR)))
        assertEquals(StepState.LATER, open.steps.first { it.kind == MISSION }.state)
        val used = DayPlan.build(i(done = setOf(MISSION)))
        assertEquals(StepState.DONE, used.steps.first { it.kind == MISSION }.state)
        assertEquals(LESSON, used.next!!.kind)
    }

    @Test fun nextFollowsDoneStepsNotTheClock() {
        val p = DayPlan.build(i(done = setOf(LESSON, MON_JOUR, TALK, RACONTE, REVIEW)))
        assertEquals(LISTEN, p.next!!.kind)
        assertEquals(
            listOf(StepState.DONE, StepState.DONE, StepState.LATER, StepState.NOW, StepState.DONE, StepState.DONE, StepState.DONE),
            p.steps.map { it.state },
        )
    }

    @Test fun onlyTheNextStepIsNow() {
        val p = DayPlan.build(i())
        assertEquals(StepState.NOW, p.steps.first().state)
        assertTrue(p.steps.drop(1).all { it.state == StepState.LATER })
        assertEquals(p.steps.first(), p.next)
    }

    @Test fun allDoneButTheMissionHasNoNext() {
        assertNull(DayPlan.build(i(done = setOf(LESSON, MON_JOUR, LISTEN, TALK, RACONTE, REVIEW))).next)
    }

    @Test fun stepsCarryTheReminderTimes() {
        val t = ReminderTimes(LocalTime.of(6, 0), LocalTime.of(12, 0), LocalTime.of(19, 0), LocalTime.of(23, 0))
        val p = DayPlan.build(DayInput(D, emptySet(), 3, false, false, t))
        assertEquals(listOf(t.morning, t.morning, t.morning, t.morning, t.noon, t.evening, t.evening, t.evening), p.steps.map { it.at })
    }

    @Test fun defaultReminderTimes() {
        val t = ReminderTimes()
        assertEquals(
            listOf(LocalTime.of(7, 5), LocalTime.of(13, 0), LocalTime.of(20, 30), LocalTime.of(22, 0)),
            listOf(t.morning, t.noon, t.evening, t.last),
        )
    }

    @Test fun normalDayIsThirtyMinutes() {
        assertEquals(30, DayPlan.build(i()).steps.sumOf { it.kind.minutes })
        assertEquals(30, DayPlan.TARGET_MIN)
    }

    @Test fun makeupDayIsFortyMinutes() { assertEquals(40, DayPlan.build(i(yesterday = false)).steps.sumOf { it.kind.minutes }) }

    // passed steps (R51)

    @Test fun passedTalkMovesOnButIsNotDone() {
        val p = DayPlan.build(i(done = setOf(LESSON, MON_JOUR, LISTEN), passed = setOf(TALK)))
        assertEquals(RACONTE, p.next!!.kind)
        val talk = p.steps.first { it.kind == TALK }
        assertEquals(StepState.PASSED, talk.state)
        assertFalse(talk.state == StepState.DONE)
    }

    @Test fun passedMonJourGoesToListen() {
        val p = DayPlan.build(i(done = setOf(LESSON), passed = setOf(MON_JOUR)))
        assertEquals(LISTEN, p.next!!.kind)
        assertEquals(StepState.PASSED, p.steps.first { it.kind == MON_JOUR }.state)
    }

    @Test fun aPassedStepDoneLaterIsDone() {
        val p = DayPlan.build(i(done = setOf(LESSON, MON_JOUR), passed = setOf(MON_JOUR)))
        assertEquals(StepState.DONE, p.steps.first { it.kind == MON_JOUR }.state)
        assertEquals(LISTEN, p.next!!.kind)
    }

    @Test fun passedMakeupHoldsTheLesson() {
        val p = DayPlan.build(i(yesterday = false, last = 3, passed = setOf(MAKEUP)))
        assertEquals(LESSON, p.next!!.kind)
        assertEquals(3, p.lessonId) // no new lesson before the makeup is done
        assertEquals(StepState.PASSED, p.steps.first().state)
    }

    @Test fun nothingPassedByDefault() {
        assertEquals(emptySet<StepKind>(), DayInput(D, emptySet(), 3, true, false, ReminderTimes()).passed)
    }

    // a screen left open across midnight (R53)

    @Test fun aScreenResumedOnALaterDateAfterTenMinutesIsStale() {
        val ten = 10 * 60 * 1000L
        assertTrue(DayPlan.isStale(D, D.plusDays(1), ten))
        assertFalse(DayPlan.isStale(D, D.plusDays(1), ten - 1)) // a short call over midnight
        assertFalse(DayPlan.isStale(D, D, 5 * ten))              // same day, however long
    }

    @Test fun lateSessionKeepsItsDay() { assertEquals(LocalDate.of(2026, 12, 20), DayPlan.sessionDay(LocalDateTime.of(2026, 12, 20, 23, 50))) }

    // completion

    @Test fun lessonNeedsOneTry() {
        assertFalse(Completion.lesson(0))
        assertTrue(Completion.lesson(1))
    }

    @Test fun monJourNeedsThreeHeardAndThreeRepeats() {
        assertFalse(Completion.monJour(2, 3))
        assertFalse(Completion.monJour(3, 2))
        assertTrue(Completion.monJour(3, 3))
    }

    @Test fun listenNeedsEveryLineShadowed() {
        assertFalse(Completion.listen(7, 8))
        assertTrue(Completion.listen(8, 8))
        assertFalse(Completion.listen(0, 0))
    }

    @Test fun talkNeedsTenTurnsOrTenMinutes() {
        assertFalse(Completion.talk(9, 599))
        assertTrue(Completion.talk(10, 0))
        assertTrue(Completion.talk(0, 600))
    }

    @Test fun raconteNeedsOneMinute() {
        assertFalse(Completion.raconte(59.9))
        assertTrue(Completion.raconte(60.0))
    }

    @Test fun reviewNeedsEveryDueCardAnswered() {
        assertFalse(Completion.review(11, 12))
        assertTrue(Completion.review(12, 12))
        assertTrue(Completion.review(0, 0))
    }

    // streak

    /** The [n] days before D, all with talk done. */
    private fun daysBefore(n: Int) = (1..n).associate { D.minusDays(it.toLong()) to true }

    @Test fun streakSkipsTodayUntilDone() {
        val sixDaysThenTodayNotDone = daysBefore(6) + (D to false)
        assertEquals(6, Streak.count(sixDaysThenTodayNotDone, D))
        assertEquals(6, Streak.count(daysBefore(6), D))
    }

    @Test fun streakCountsTodayOnceDone() { assertEquals(7, Streak.count(daysBefore(6) + (D to true), D)) }

    @Test fun streakStopsAtAMissedDay() {
        assertEquals(2, Streak.count(daysBefore(6) + (D.minusDays(3) to false), D))
        assertEquals(2, Streak.count(daysBefore(6) - D.minusDays(3), D))
    }

    @Test fun streakIsZeroAfterAMissedYesterday() {
        assertEquals(0, Streak.count(daysBefore(6) - D.minusDays(1), D))
        assertEquals(1, Streak.count(mapOf(D to true), D))
        assertEquals(0, Streak.count(emptyMap(), D))
    }
}
