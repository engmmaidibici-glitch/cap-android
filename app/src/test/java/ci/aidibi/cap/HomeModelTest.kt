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

    private fun plan(done: Set<StepKind>, yesterday: Boolean = true, last: Int = 3) =
        DayPlan.build(DayInput(D, done, last, yesterday, false, ReminderTimes()))

    /** Every usual step before [k] done, except the mission, which never blocks. */
    private fun planWithNext(k: StepKind): Plan {
        val p = plan(StepKind.values().filter { it.ordinal < k.ordinal && it != MAKEUP && it != MISSION }.toSet())
        assertEquals(k, p.next?.kind)
        return p
    }

    private fun planAllDone() = plan(StepKind.values().toSet() - MAKEUP)
    private fun planMakeup() = plan(emptySet(), yesterday = false)

    private fun lesson(id: Int, title: String) =
        Lesson(id, title, "", "", "", emptyList(), Trap("", "", ""), "", "", "")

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
        val p = DayPlan.build(DayInput(D, emptySet(), 3, false, false, ReminderTimes(), passed = setOf(MAKEUP)))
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

    // the lesson shown

    @Test fun lessonIdIsClamped() {
        assertEquals(1, HomeModel.lessonNo(plan(emptySet(), yesterday = false, last = 0), 20)) // 0: missed day before any lesson
        assertEquals(1, HomeModel.lessonNo(plan(emptySet(), last = 20), 20))                   // 21: past the last lesson, round again from 1 (R57; was 20)
        assertEquals(4, HomeModel.lessonNo(plan(emptySet(), last = 3), 20))
        assertEquals(3, HomeModel.lessonNo(plan(emptySet(), last = 3), 20, takenToday = 3))     // the one he took today wins
        assertEquals(20, HomeModel.lessonNo(plan(emptySet(), last = 3), 20, takenToday = 25))
    }

    // past the last lesson (R57)

    @Test fun pastTheEndTheFocusLessonsComeRound() {
        val p = plan(emptySet(), last = 20)
        assertEquals(listOf(2, 5, 9, 2), (0..3).map { HomeModel.lessonNo(p, 20, pastEnd = it, focus = listOf(2, 5, 9)) })
        assertEquals(listOf(3, 3), (0..1).map { HomeModel.lessonNo(p, 20, pastEnd = it, focus = listOf(25, 3, 3)) }) // unknown and repeated ids ignored
    }

    @Test fun pastTheEndWithNoFocusTheLessonsStartAgainAtOne() {
        val p = plan(emptySet(), last = 20)
        assertEquals(listOf(1, 2, 20, 1), listOf(0, 1, 19, 20).map { HomeModel.lessonNo(p, 20, pastEnd = it) })
    }

    @Test fun lessonsDoneSinceTheLastOneCountTheRound() {
        val logs = listOf(
            log(D.minusDays(6), setOf("LESSON"), lessonId = 19),
            log(D.minusDays(5), setOf("LESSON"), lessonId = 20), // the last lesson reached
            log(D.minusDays(4), setOf("LESSON"), lessonId = 2),
            log(D.minusDays(3), setOf("TALK"), lessonId = 0),
            log(D.minusDays(2), setOf("LESSON"), lessonId = 5),
            log(D.minusDays(1), setOf("TALK")),                  // no makeup today
            log(D, setOf("LESSON"), lessonId = 9),               // today: not counted
        )
        assertEquals(2, HomeModel.lessonsPastEnd(logs, D, 20))
        assertEquals(0, HomeModel.lessonsPastEnd(logs.take(1), D, 20))
        val p = DayPlan.build(HomeModel.dayInput(D, D.minusDays(30), logs.dropLast(1), ReminderTimes()))
        assertEquals(9, HomeModel.lessonOfDay(p, logs.dropLast(1), D, 20, listOf(2, 5, 9)))
        assertEquals(9, HomeModel.lessonOfDay(p, logs, D, 20, listOf(2, 5, 9))) // once taken today, it stays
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
        assertEquals(3, i.lastLessonId)
        assertEquals(setOf(LESSON, MON_JOUR), i.done)
        assertTrue(i.yesterdayTalkDone)
        assertFalse(i.isFirstDay)
        assertEquals(D, i.date)
    }

    @Test fun firstDayWithNothingStored() {
        val i = HomeModel.dayInput(D, D, emptyList(), ReminderTimes())
        assertTrue(i.isFirstDay)
        assertEquals(0, i.lastLessonId)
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
}
