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

    private fun i(done: Set<StepKind> = emptySet(), yesterday: Boolean = true, first: Boolean = false, passed: Set<StepKind> = emptySet(), light: Boolean = false) =
        DayInput(D, done, yesterday, first, ReminderTimes(), passed, light = light)

    private val usual = listOf(LESSON, MON_JOUR, MISSION, LISTEN, TALK, RACONTE, REVIEW)

    // plan

    @Test fun missedDayPutsMakeupFirstAndHoldsTheLesson() {
        val p = DayPlan.build(DayInput(D, emptySet(), yesterdayTalkDone = false, isFirstDay = false, times = ReminderTimes()))
        assertEquals(StepKind.MAKEUP, p.steps.first().kind); assertTrue(p.makeupRequired); assertTrue(p.holdLesson)
        assertEquals(listOf(MAKEUP) + usual, p.steps.map { it.kind })
        assertEquals(MAKEUP, p.next!!.kind)
    }

    @Test fun afterMakeupTheNewLessonOpens() {
        val p = DayPlan.build(i(done = setOf(StepKind.MAKEUP), yesterday = false))
        assertFalse(p.holdLesson)
        assertEquals(StepState.DONE, p.steps.first().state)
        assertEquals(LESSON, p.next!!.kind)
    }

    @Test fun firstDayHasNoMakeupAndOpensLessonOne() {
        val p = DayPlan.build(i(yesterday = false, first = true))
        assertFalse(p.makeupRequired)
        assertEquals(usual, p.steps.map { it.kind })
        assertFalse(p.holdLesson)
    }

    @Test fun noMakeupStepWhenYesterdayWasDone() {
        val p = DayPlan.build(i(done = setOf(MAKEUP)))
        assertFalse(p.makeupRequired)
        assertEquals(usual, p.steps.map { it.kind })
        assertFalse(p.holdLesson)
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
        val p = DayPlan.build(DayInput(D, emptySet(), false, false, t))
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
        val p = DayPlan.build(i(yesterday = false, passed = setOf(MAKEUP)))
        assertEquals(LESSON, p.next!!.kind)
        assertTrue(p.holdLesson) // no new lesson before the makeup is done
        assertEquals(StepState.PASSED, p.steps.first().state)
    }

    @Test fun nothingPassedByDefault() {
        assertEquals(emptySet<StepKind>(), DayInput(D, emptySet(), true, false, ReminderTimes()).passed)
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

    // R59: the day he comes back

    private fun away(n: Int, done: Set<StepKind> = emptySet(), light: Boolean = false) =
        DayPlan.build(DayInput(D, done, yesterdayTalkDone = n == 0, isFirstDay = false, times = ReminderTimes(), daysAway = n, light = light))

    @Test fun oneDayAwayStillOwesTheMakeup() {
        val p = away(1)
        assertTrue(p.makeupRequired); assertFalse(p.welcomeBack)
        assertEquals(MAKEUP, p.next!!.kind)
    }

    @Test fun backAfterTwoDaysOrMoreOwesNothingAndWelcomesHim() {
        for (n in listOf(2, 7, 60)) {
            val p = away(n)
            assertFalse("$n days", p.makeupRequired); assertFalse(p.holdLesson); assertTrue(p.welcomeBack)
            assertEquals(usual, p.steps.map { it.kind })
            assertEquals(LESSON, p.next!!.kind)
            assertEquals(30, p.steps.sumOf { it.kind.minutes })
        }
    }

    @Test fun theFirstDayIsNeverAReturn() {
        val p = DayPlan.build(DayInput(D, emptySet(), false, true, ReminderTimes(), daysAway = 5))
        assertFalse(p.welcomeBack); assertFalse(p.makeupRequired)
    }

    @Test fun daysAwayDefaultsFromYesterday() {
        assertEquals(1, DayInput(D, emptySet(), false, false, ReminderTimes()).daysAway)
        assertEquals(0, DayInput(D, emptySet(), true, false, ReminderTimes()).daysAway)
        assertEquals(0, DayInput(D, emptySet(), false, true, ReminderTimes()).daysAway)
    }

    // R60: «يوم ورشة»

    @Test fun aLightDayPutsTheConversationFirstWithATenMinuteGoal() {
        val p = DayPlan.build(i(light = true))
        assertTrue(p.light)
        assertEquals(TALK, p.next!!.kind)
        assertEquals(10, p.target)
        assertEquals(usual, p.steps.map { it.kind }) // the other steps stay, for whoever wants them
        assertEquals(30, DayPlan.build(i()).target)
    }

    @Test fun onALightDayTheRestIsOpenOnceTheConversationIsDone() {
        val p = DayPlan.build(i(done = setOf(TALK), light = true))
        assertTrue(p.talkDone)
        assertEquals(LESSON, p.next!!.kind)
    }

    @Test fun aLightDayOwesNoMakeupButKeepsOneAlreadyDone() {
        val owed = DayPlan.build(i(yesterday = false, light = true))
        assertFalse(owed.makeupRequired); assertFalse(owed.holdLesson)
        assertEquals(usual, owed.steps.map { it.kind })
        val done = DayPlan.build(i(done = setOf(MAKEUP), yesterday = false, light = true))
        assertEquals(StepState.DONE, done.steps.first { it.kind == MAKEUP }.state)
        assertFalse(done.holdLesson)
    }

    @Test fun aLightDayWithTheConversationPassedMovesOn() {
        assertEquals(LESSON, DayPlan.build(i(passed = setOf(TALK), light = true)).next!!.kind)
    }

    private val mon = LocalDate.of(2026, 12, 28) // a Monday

    @Test fun twoLightDaysAWeekMondayToSunday() {
        assertEquals(2, LightDay.PER_WEEK)
        val used = setOf(mon, mon.plusDays(2))
        assertEquals(2, LightDay.usedInWeek(used, mon.plusDays(6)))
        assertEquals(0, LightDay.left(used, mon.plusDays(4)))
        assertFalse(LightDay.canTake(used, mon.plusDays(4), goalMet = false))
        // The next Monday starts afresh; last Sunday belongs to the week before.
        assertEquals(2, LightDay.left(used, mon.plusDays(7)))
        assertEquals(0, LightDay.usedInWeek(setOf(mon.minusDays(1)), mon))
    }

    @Test fun aLightDayIsNotOfferedTwiceOrOnceTheGoalIsMet() {
        assertEquals(2, LightDay.left(emptySet(), mon))
        assertEquals(1, LightDay.left(setOf(mon), mon.plusDays(1)))
        assertEquals(0, LightDay.left(setOf(mon), mon)) // today already is one
        assertTrue(LightDay.canTake(emptySet(), mon, goalMet = false))
        assertFalse(LightDay.canTake(emptySet(), mon, goalMet = true))
    }

    @Test fun noLightDayOnSundayTheTestDay() {
        assertFalse(LightDay.canTake(emptySet(), mon.plusDays(6), goalMet = false))
        assertTrue(LightDay.canTake(emptySet(), mon.plusDays(5), goalMet = false))
    }

    @Test fun theReportNamesTheWeeksLightDaysInOrder() {
        val days = setOf(mon.plusDays(3), mon.minusDays(2), mon)
        assertEquals(listOf(mon, mon.plusDays(3)), LightDay.between(days, mon, mon.plusDays(6)))
        assertEquals(listOf(mon), LightDay.between(days, mon, mon.plusDays(2)))
    }
}
