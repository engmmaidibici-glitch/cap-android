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
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeModelTest {
    private val D = LocalDate.of(2026, 12, 21)

    private fun plan(done: Set<StepKind>, yesterday: Boolean = true) =
        DayPlan.build(DayInput(D, done, yesterday, false, ReminderTimes()))

    /** Every usual step before [k] done, except the mission, which never blocks. */
    private fun planWithNext(k: StepKind): Plan {
        val p = plan(StepKind.values().filter { it.ordinal < k.ordinal && it != MAKEUP && it != MISSION }.toSet())
        assertEquals(k, p.next?.kind)
        return p
    }

    private fun planAllDone() = plan(StepKind.values().toSet() - MAKEUP)
    private fun planMakeup() = plan(emptySet(), yesterday = false)

    private fun lesson(id: Int, title: String) =
        Lesson(id, 1, Section.BASE, title, "", emptyList(), Line(Marked("", emptyList()), ""), emptyList(), Trap("", "", ""), "", "", Marked("", emptyList()), "")

    // hero

    @Test fun heroLineAtNoon() { assertEquals("تبقّى 22 دقيقة. الجلسة التالية الآن: الاستماع والترديد.", HomeModel.hero(planWithNext(StepKind.LISTEN), 8, 6).line) }
    @Test fun heroLineWhenDone() { assertEquals("أنجزتَ هدف اليوم", HomeModel.hero(planAllDone(), 31, 7).line) }
    @Test fun makeupLine() { assertTrue(HomeModel.hero(planMakeup(), 0, 0).line.contains("تعويض")) }

    @Test fun makeupLineSaysWhy() {
        assertEquals("تبقّى 30 دقيقة. يوم فائت: ابدأ بالتعويض.", HomeModel.hero(planMakeup(), 0, 0).line)
    }

    @Test fun afterMakeupTheLineNamesTheNextStep() {
        assertEquals(
            "تبقّى 20 دقيقة. الجلسة التالية الآن: درس اليوم.",
            HomeModel.hero(plan(setOf(MAKEUP), yesterday = false), 10, 0).line,
        )
    }

    @Test fun goalMetWithStepsLeftStillNamesTheNext() {
        assertEquals("أنجزتَ هدف اليوم. الجلسة التالية الآن: مراجعة.", HomeModel.hero(planWithNext(REVIEW), 31, 6).line)
    }

    @Test fun heroCarriesTheNumbers() {
        assertEquals(Hero(8, 30, 6, "تبقّى 22 دقيقة. الجلسة التالية الآن: الاستماع والترديد."), HomeModel.hero(planWithNext(LISTEN), 8, 6))
    }

    // when and what each step says

    @Test fun stepWhenShowsDoneTime() { assertEquals("7:05 · تمّ", HomeModel.stepWhen(Step(StepKind.LESSON, LocalTime.of(7, 5), StepState.DONE))) }

    @Test fun stepWhenNow() {
        assertEquals("الظهر 13:00 · 7 دقائق · الآن", HomeModel.stepWhen(Step(LISTEN, LocalTime.of(13, 0), StepState.NOW)))
    }

    @Test fun stepWhenLater() {
        assertEquals("المساء 20:30 · 10 دقائق", HomeModel.stepWhen(Step(TALK, LocalTime.of(20, 30), StepState.LATER)))
        assertEquals("الصباح 7:05 · 5 دقائق", HomeModel.stepWhen(Step(MON_JOUR, LocalTime.of(7, 5), StepState.LATER)))
    }

    @Test fun aPassedStepSaysSo() {
        assertEquals("المساء 20:30 · 10 دقائق · فاتت", HomeModel.stepWhen(Step(TALK, LocalTime.of(20, 30), StepState.PASSED)))
    }

    @Test fun aPassedMakeupNoLongerLeadsTheLine() {
        val p = DayPlan.build(DayInput(D, emptySet(), false, false, ReminderTimes(), passed = setOf(MAKEUP)))
        assertEquals("تبقّى 30 دقيقة. الجلسة التالية الآن: درس اليوم.", HomeModel.hero(p, 0, 0).line)
    }

    @Test fun passedStepsReachThePlan() {
        assertEquals(setOf(TALK), HomeModel.dayInput(D, D.minusDays(3), emptyList(), ReminderTimes(), setOf(TALK)).passed)
    }

    @Test fun missionIsDuringWork() {
        assertEquals("خلال العمل", HomeModel.stepWhen(Step(MISSION, LocalTime.of(7, 5), StepState.LATER)))
        assertEquals("خلال العمل · تمّ", HomeModel.stepWhen(Step(MISSION, LocalTime.of(7, 5), StepState.DONE)))
    }

    /** As artboard 1: a later step in the same part of the day as the one before it does not repeat the time. */
    @Test fun whensFollowTheArtboard() {
        assertEquals(
            listOf("7:05 · تمّ", "7:05 · تمّ", "خلال العمل", "الظهر 13:00 · 7 دقائق · الآن", "المساء 20:30 · 10 دقائق", "المساء · دقيقتان", "المساء · 3 دقائق"),
            HomeModel.whens(planWithNext(LISTEN).steps),
        )
    }

    @Test fun aStepAfterADoneOneShowsItsTime() {
        val w = HomeModel.whens(plan(setOf(LESSON, MON_JOUR, LISTEN, TALK)).steps)
        assertEquals("المساء 20:30 · دقيقتان · الآن", w[5])
        assertEquals("المساء · 3 دقائق", w[6])
    }

    @Test fun stepLabels() {
        val now = LocalTime.of(7, 5)
        assertEquals("درس اليوم: كل جملة تحتاج فعلاً", HomeModel.stepLabel(Step(LESSON, now, StepState.DONE), lesson(1, "كل جملة تحتاج فعلاً")))
        assertEquals("درس اليوم", HomeModel.stepLabel(Step(LESSON, now, StepState.NOW), null))
        assertEquals(
            listOf("تعويض", "جُمل يومك", "مهمّة اليوم", "الاستماع والترديد", "محادثة", "احكِ يومك", "مراجعة"),
            listOf(MAKEUP, MON_JOUR, MISSION, LISTEN, TALK, RACONTE, REVIEW).map { HomeModel.stepLabel(Step(it, now, StepState.LATER), null) },
        )
    }

    @Test fun minutesPluralForms() {
        assertEquals("دقيقة", Txt.minutes(1))
        assertEquals("دقيقتان", Txt.minutes(2))
        assertEquals("3 دقائق", Txt.minutes(3))
        assertEquals("10 دقائق", Txt.minutes(10))
        assertEquals("11 دقيقة", Txt.minutes(11))
        assertEquals("30 دقيقة", Txt.minutes(30))
    }

    @Test fun daysPluralForms() {
        assertEquals("يوم واحد", Txt.days(1))
        assertEquals("يومان", Txt.days(2))
        assertEquals("6 أيام", Txt.days(6))
        assertEquals("11 يوماً", Txt.days(11))
    }

    @Test fun dateLineAsTheArtboard() {
        assertEquals("الاثنين 21 كانون الأول · 13:05", HomeModel.dateLine(LocalDateTime.of(2026, 12, 21, 13, 5)))
        assertEquals("الخميس 1 كانون الثاني · 7:05", HomeModel.dateLine(LocalDateTime.of(2026, 1, 1, 7, 5)))
    }

    // the lesson shown: the order they are taught in, not the ids

    private val order = listOf(101, 102, 103, 3, 2, 1, 4)

    private fun day(logs: List<DayLog>, focus: List<Int> = emptyList(), today: LocalDate = D): Int {
        val p = DayPlan.build(HomeModel.dayInput(today, D.minusDays(60), logs, ReminderTimes()))
        return HomeModel.lessonOfDay(p, logs, today, order, focus)
    }

    private fun did(ago: Long, lessonId: Int) = log(D.minusDays(ago), setOf("LESSON", "TALK"), lessonId = lessonId)

    @Test fun theFoundationsComeFirstAndALessonAlreadyDoneIsNotRepeated() {
        assertEquals(101, day(listOf(log(D.minusDays(1), setOf("TALK")))))
        assertEquals(101, day(listOf(did(1, 1)))) // his first day under v1 was lesson 1
        assertEquals(102, day(listOf(did(2, 1), did(1, 101))))
        assertEquals(4, day(listOf(did(6, 1), did(5, 101), did(4, 102), did(3, 103), did(2, 3), did(1, 2)))) // past lesson 1, done long ago
    }

    @Test fun theLessonTakenTodayStays() {
        assertEquals(101, day(listOf(did(1, 1), log(D, setOf("LESSON"), lessonId = 101))))
    }

    @Test fun aMissedDayHoldsTheLastLessonUntilTheMakeup() {
        val logs = listOf(did(3, 1), did(2, 101))
        assertEquals(101, day(logs))
        assertEquals(102, day(logs + log(D, setOf("MAKEUP"))))
        assertEquals(101, day(emptyList())) // a missed day before any lesson: the first one
    }

    @Test fun afterTheLastLessonTheFocusOnesComeRound() {
        val all = order.mapIndexed { i, id -> did(20L - i, id) } // days 20 to 14 ago
        val between = (2L..13L).map { log(D.minusDays(it), setOf("TALK")) }
        assertEquals(2, day(all + between + log(D.minusDays(1), setOf("TALK")), listOf(2, 3)))
        assertEquals(3, day(all + between + did(1, 2), listOf(2, 3)))
        assertEquals(2, day(all + between.drop(1) + did(2, 2) + did(1, 3), listOf(2, 99, 3))) // an unknown id is ignored
        assertEquals(101, day(all + between + log(D.minusDays(1), setOf("TALK")))) // none named: from the first again
    }

    @Test fun taughtIsWhatWasDoneAndTodaysLesson() {
        val logs = listOf(did(2, 1), log(D.minusDays(1), setOf("TALK"), lessonId = 102))
        assertEquals(setOf(1, 101), HomeModel.taught(logs, D, 101)) // 102 was not done that day
    }

    // the day built from the stored days

    private fun log(date: LocalDate, steps: Set<String>, lessonId: Int = 0, sec: Int = 0) = DayLog(date, practiceSec = sec, doneSteps = steps, lessonId = lessonId)

    @Test fun dayInputFromTheStoredDays() {
        val logs = listOf(
            log(D.minusDays(3), setOf("LESSON", "TALK"), lessonId = 2),
            log(D.minusDays(2), setOf("TALK"), lessonId = 7),          // lesson not done that day: does not count
            log(D.minusDays(1), setOf("LESSON", "TALK"), lessonId = 3),
            log(D, setOf("LESSON", "SOMETHING_OLD", "MON_JOUR"), lessonId = 4),
        )
        val i = HomeModel.dayInput(D, D.minusDays(10), logs, ReminderTimes())
        assertEquals(setOf(LESSON, MON_JOUR), i.done)
        assertTrue(i.yesterdayTalkDone)
        assertFalse(i.isFirstDay)
        assertEquals(D, i.date)
    }

    @Test fun firstDayWithNothingStored() {
        val i = HomeModel.dayInput(D, D, emptyList(), ReminderTimes())
        assertTrue(i.isFirstDay)
        assertFalse(i.yesterdayTalkDone)
        assertTrue(i.done.isEmpty())
    }

    @Test fun streakAndMinutesFromTheStoredDays() {
        val logs = (1..6).map { log(D.minusDays(it.toLong()), setOf("TALK")) } + log(D, setOf("LESSON"), sec = 539)
        assertEquals(6, HomeModel.streak(logs, D))
        assertEquals(8, HomeModel.practiceMin(logs, D))
        assertEquals(0, HomeModel.practiceMin(emptyList(), D))
    }

    @Test fun streakLongerThanSixtyDaysCountsFully() {
        val withToday = (0..74).map { log(D.minusDays(it.toLong()), setOf("TALK")) }
        assertEquals(75, HomeModel.streak(withToday, D))
        val todayNotDone = (1..74).map { log(D.minusDays(it.toLong()), setOf("TALK")) } + log(D, setOf("LESSON"))
        assertEquals(74, HomeModel.streak(todayNotDone, D))
    }

    // R59: days away

    @Test fun daysAwayCountBackToTheLastConversationOrTheFirstDay() {
        val first = D.minusDays(10)
        assertEquals(0, HomeModel.daysAway(listOf(log(D.minusDays(1), setOf("TALK"))), D, first))
        assertEquals(1, HomeModel.daysAway(listOf(log(D.minusDays(2), setOf("TALK")), log(D.minusDays(1), setOf("LESSON"))), D, first))
        assertEquals(4, HomeModel.daysAway(listOf(log(D.minusDays(5), setOf("TALK"))), D, first))
        assertEquals(10, HomeModel.daysAway(emptyList(), D, first)) // nothing since the first day
        assertEquals(0, HomeModel.daysAway(emptyList(), D, D)) // today is the first day
        assertEquals(1, HomeModel.daysAway(emptyList(), D, D.minusDays(1)))
    }

    @Test fun theDayInputCarriesTheDaysAwayAndTheLightDay() {
        val i = HomeModel.dayInput(D, D.minusDays(10), listOf(log(D.minusDays(4), setOf("TALK"))), ReminderTimes(), light = true)
        assertEquals(3, i.daysAway)
        assertTrue(i.light)
        assertTrue(DayPlan.build(i).welcomeBack)
    }

    @Test fun theHeroWelcomesHimBackUntilHeDoesAStep() {
        val back = DayPlan.build(DayInput(D, emptySet(), false, false, ReminderTimes(), daysAway = 5))
        assertEquals("أهلاً بعودتك. لا تعويض اليوم: تابِع من حيث توقّفت. الجلسة التالية الآن: درس اليوم.", HomeModel.hero(back, 0, 0).line)
        val started = DayPlan.build(DayInput(D, setOf(LESSON), false, false, ReminderTimes(), daysAway = 5))
        assertEquals("تبقّى 27 دقيقة. الجلسة التالية الآن: جُمل يومك.", HomeModel.hero(started, 3, 0).line)
    }

    // R60: «يوم ورشة»

    @Test fun theHeroOfALightDay() {
        val open = DayPlan.build(DayInput(D, setOf(LESSON), true, false, ReminderTimes(), light = true))
        val h = HomeModel.hero(open, 3, 4)
        assertEquals(10, h.target)
        assertEquals("يوم ورشة: تكفي المحادثة وحدها اليوم. الجلسة التالية الآن: محادثة.", h.line)
        val done = DayPlan.build(DayInput(D, setOf(TALK), true, false, ReminderTimes(), light = true))
        assertEquals("أنجزتَ المطلوب في يوم الورشة. ما بقي اختياري.", HomeModel.hero(done, 11, 5).line)
    }

    // R61: the teacher cannot see him

    @Test fun syncWarningWithoutATokenOrAfterAWeekWithoutASyncThatWorked() {
        assertEquals("لا يصل تقريرك إلى الأستاذ: رمز GitHub غير مضبوط. اضغط هنا لضبطه.", HomeModel.syncWarning(false, D, D.minusDays(30), D))
        assertEquals(null, HomeModel.syncWarning(true, D.minusDays(6), D.minusDays(30), D))
        assertEquals(
            "آخر مزامنة ناجحة قبل 7 أيام، فلا يرى الأستاذ أسبوعك. اضغط هنا ثم «مزامنة الآن».",
            HomeModel.syncWarning(true, D.minusDays(7), D.minusDays(30), D),
        )
        // None ever worked: counted from the first day, so a new phone is not warned at once.
        assertEquals(null, HomeModel.syncWarning(true, null, D.minusDays(3), D))
        assertTrue(HomeModel.syncWarning(true, null, D.minusDays(8), D)!!.startsWith("لم تنجح أي مزامنة بعد"))
    }
}
