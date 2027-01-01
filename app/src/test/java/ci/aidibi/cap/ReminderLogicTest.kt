package ci.aidibi.cap

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderLogicTest {
    private val D = LocalDate.of(2026, 12, 21)
    private val t = ReminderTimes()

    private fun at(h: Int, m: Int, day: LocalDate = D) = LocalDateTime.of(day, LocalTime.of(h, m))

    private fun plan(done: Set<StepKind> = emptySet(), yesterday: Boolean = true) =
        DayPlan.build(DayInput(D, done, yesterday, false, t))

    private val evening = setOf(StepKind.TALK, StepKind.RACONTE, StepKind.REVIEW)

    // next

    @Test fun beforeTheMorningTheNextIsTheMorning() {
        assertEquals(Slot.MORNING to at(7, 5), ReminderLogic.next(at(6, 0), t))
    }

    @Test fun atASlotTheNextIsTheOneAfter() {
        assertEquals(Slot.NOON to at(13, 0), ReminderLogic.next(at(7, 5), t))
        assertEquals(Slot.EVENING to at(20, 30), ReminderLogic.next(at(13, 0), t))
        assertEquals(Slot.LAST to at(22, 0), ReminderLogic.next(at(20, 30), t))
    }

    @Test fun afterTheLastTheNextIsTomorrowMorning() {
        assertEquals(Slot.MORNING to at(7, 5, D.plusDays(1)), ReminderLogic.next(at(22, 30), t))
    }

    @Test fun customTimesAreUsed() {
        val own = ReminderTimes(LocalTime.of(6, 30), LocalTime.of(12, 15), LocalTime.of(19, 45), LocalTime.of(21, 10))
        assertEquals(Slot.MORNING to at(6, 30), ReminderLogic.next(at(6, 0), own))
        assertEquals(Slot.NOON to at(12, 15), ReminderLogic.next(at(6, 30), own))
        assertEquals(Slot.EVENING to at(19, 45), ReminderLogic.next(at(12, 15), own))
        assertEquals(Slot.LAST to at(21, 10), ReminderLogic.next(at(20, 0), own))
        assertEquals(Slot.MORNING to at(6, 30, D.plusDays(1)), ReminderLogic.next(at(21, 10), own))
    }

    // shouldNotify

    @Test fun morningUntilTheLessonIsDone() {
        assertTrue(ReminderLogic.shouldNotify(Slot.MORNING, plan()))
        assertFalse(ReminderLogic.shouldNotify(Slot.MORNING, plan(setOf(StepKind.LESSON))))
    }

    @Test fun morningWhileTheMakeupIsOwed() {
        assertTrue(ReminderLogic.shouldNotify(Slot.MORNING, plan(setOf(StepKind.LESSON), yesterday = false)))
        assertFalse(ReminderLogic.shouldNotify(Slot.MORNING, plan(setOf(StepKind.LESSON, StepKind.MAKEUP), yesterday = false)))
    }

    @Test fun noonUntilListeningIsDone() {
        assertTrue(ReminderLogic.shouldNotify(Slot.NOON, plan()))
        assertFalse(ReminderLogic.shouldNotify(Slot.NOON, plan(setOf(StepKind.LISTEN))))
    }

    @Test fun eveningAndLastWhileAnyEveningStepIsOpen() {
        for (slot in listOf(Slot.EVENING, Slot.LAST)) {
            for (open in evening) assertTrue("$slot with $open open", ReminderLogic.shouldNotify(slot, plan(evening - open + StepKind.LISTEN)))
            assertTrue("$slot with only the listening open", ReminderLogic.shouldNotify(slot, plan(evening)))
            assertFalse("$slot when done", ReminderLogic.shouldNotify(slot, plan(evening + StepKind.LISTEN)))
        }
    }

    // repost

    @Test fun aSwipedReminderComesBackAfterFifteenMinutesUntilElevenAtNight() {
        assertEquals(LocalTime.of(22, 55), ReminderLogic.repostAfterDismiss(LocalTime.of(22, 40)))
        assertEquals(LocalTime.of(23, 0), ReminderLogic.repostAfterDismiss(LocalTime.of(22, 45)))
        assertNull(ReminderLogic.repostAfterDismiss(LocalTime.of(22, 50)))
        assertNull("must not wrap past midnight", ReminderLogic.repostAfterDismiss(LocalTime.of(23, 50)))
    }

    // text

    @Test fun eveningText() {
        assertEquals(
            "جلسة المساء لم تكتمل" to "تبقّى 15 دقيقة. يبقى هذا التذكير ظاهراً حتى تنهي الجلسة.",
            ReminderLogic.text(Slot.EVENING, plan(setOf(StepKind.LISTEN)), 15),
        )
    }

    @Test fun theEveningAlsoSaysTheListeningMissedAtNoon() {
        val both = ReminderLogic.text(Slot.EVENING, plan(), 22).second
        assertTrue(both, both.startsWith("تبقّى 22 دقيقة. والاستماع والترديد ما زال مفتوحاً أيضاً."))
        assertTrue(ReminderLogic.text(Slot.LAST, plan(), 22).second.contains("والاستماع والترديد"))
        // Only the listening is left: it is not called the evening session.
        val only = ReminderLogic.text(Slot.EVENING, plan(evening), 7)
        assertEquals("الاستماع ما زال مفتوحاً", only.first)
        assertFalse(ReminderLogic.text(Slot.LAST, plan(evening), 7).second.contains("جلسة المساء"))
    }

    @Test fun morningTextSaysTheMakeupWhenOwed() {
        assertEquals(
            "يوم فائت" to "التعويض إلزامي: لا درس جديد قبل تعويض جلسة الأمس.",
            ReminderLogic.text(Slot.MORNING, plan(yesterday = false), 30),
        )
        val usual = ReminderLogic.text(Slot.MORNING, plan(), 30)
        assertTrue(usual.first.contains("درس اليوم"))
        assertTrue(usual.second.contains("جُمل يومك"))
    }

    @Test fun noonAndLastSayWhatIsOpen() {
        assertTrue(ReminderLogic.text(Slot.NOON, plan(), 20).second.contains("الاستماع"))
        assertTrue(ReminderLogic.text(Slot.LAST, plan(), 15).second.contains("جلسة المساء ما زالت مفتوحة"))
    }

    // widget

    private fun widget(min: Int, talk: Boolean, streak: Int = 6) = WidgetModel.build(min, talk, streak, t.morning)

    @Test fun widgetIsRedBeforeHeTalks() {
        assertEquals(
            WidgetView(Ring.RED, 0, "لم تتحدّث اليوم بعد", "سلسلة 6 أيام في خطر", "", true),
            widget(0, false),
        )
    }

    @Test fun widgetStaysRedWithTheRealMinutesUntilHeTalks() {
        for (min in listOf(1, 8)) {
            assertEquals(WidgetView(Ring.RED, min, "لم تتحدّث اليوم بعد", "سلسلة 6 أيام في خطر", "", true), widget(min, false))
        }
    }

    @Test fun widgetShowsTheMinutesOnTheWayAfterTheTalk() {
        assertEquals(WidgetView(Ring.GOING, 12, "تبقّى 18 دقيقة", "السلسلة: 7 أيام", "", false), widget(12, true, 7))
    }

    @Test fun widgetIsGreenWhenTheTargetIsMet() {
        assertEquals(
            WidgetView(Ring.MET, 30, "\u206630 / 30\u2069 دقيقة · أحسنت", "السلسلة: 7 أيام", "موعدك غداً \u20667:05\u2069 مع درس اليوم.", false),
            widget(30, true, 7),
        )
    }

    @Test fun minutesWithoutATalkAreNotGreen() {
        assertEquals(Ring.RED, widget(31, false).ring)
        assertTrue(widget(31, false).talkButton)
    }

    @Test fun noStreakToLoseIsNotCalledInDanger() {
        assertFalse(widget(0, false, 0).sub.contains("خطر"))
    }

    @Test fun theLastReminderStandsInTheEveningOnesPlace() {
        val t = ReminderTimes()
        assertEquals(listOf(Slot.MORNING, Slot.NOON, Slot.EVENING), ReminderLogic.standing(t.last.minusMinutes(1), t))
        assertEquals(listOf(Slot.MORNING, Slot.NOON, Slot.LAST), ReminderLogic.standing(t.last, t))
    }

    // R59, R60

    private fun light(done: Set<StepKind> = emptySet()) = DayPlan.build(DayInput(D, done, true, false, t, light = true))

    @Test fun aLightDayOnlyRemindsOfTheConversationInTheEvening() {
        assertFalse(ReminderLogic.shouldNotify(Slot.MORNING, light()))
        assertFalse(ReminderLogic.shouldNotify(Slot.NOON, light()))
        assertTrue(ReminderLogic.shouldNotify(Slot.EVENING, light()))
        assertTrue(ReminderLogic.shouldNotify(Slot.LAST, light()))
        assertFalse(ReminderLogic.shouldNotify(Slot.EVENING, light(setOf(StepKind.TALK))))
        assertFalse(ReminderLogic.shouldNotify(Slot.LAST, light(setOf(StepKind.TALK))))
    }

    @Test fun theTextOfALightDay() {
        assertEquals(
            "يوم ورشة: لم تتحدّث بعد" to "محادثة عشر دقائق وينتهي يومك. يبقى هذا التذكير ظاهراً حتى تنهي الجلسة.",
            ReminderLogic.text(Slot.EVENING, light(), 10),
        )
        assertEquals("محادثة عشر دقائق وينتهي يومك.", ReminderLogic.text(Slot.LAST, light(), 10).second)
    }

    @Test fun theMorningAfterDaysAwayWelcomesInsteadOfAskingAMakeup() {
        val back = DayPlan.build(DayInput(D, emptySet(), false, false, t, daysAway = 3))
        assertEquals("أهلاً بعودتك" to "لا تعويض ولا حساب لما فات. محادثة عشر دقائق تكفي لتعود.", ReminderLogic.text(Slot.MORNING, back, 30))
        assertTrue(ReminderLogic.shouldNotify(Slot.MORNING, back))
    }

    @Test fun theWidgetOfALightDayIsGreenOnceHeTalks() {
        assertEquals(
            WidgetView(Ring.RED, 0, "لم تتحدّث اليوم بعد", "سلسلة 6 أيام في خطر", "", true, 10),
            WidgetModel.build(0, false, 6, t.morning, light = true),
        )
        assertEquals(
            WidgetView(Ring.MET, 11, "يوم ورشة · أحسنت", "السلسلة: 7 أيام", "موعدك غداً \u20667:05\u2069 مع درس اليوم.", false, 10),
            WidgetModel.build(11, true, 7, t.morning, light = true),
        )
        assertEquals(Ring.MET, WidgetModel.build(4, true, 7, t.morning, light = true).ring) // the talk is the goal, not the minutes
    }
}
