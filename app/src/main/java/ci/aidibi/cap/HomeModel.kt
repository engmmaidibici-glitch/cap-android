package ci.aidibi.cap

import java.time.temporal.ChronoUnit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The blue card of the home screen: minutes practised today out of [target], the streak, and one line on what comes next. */
data class Hero(val minutes: Int, val target: Int, val streak: Int, val line: String)

/** What the home screen says, worked out from the day's plan and the stored days. Pure: no Context, tested on the JVM. */
object HomeModel {
    /** Between the parts of a step's line. */
    const val SEP = " · "
    fun hero(plan: Plan, practiceMin: Int, streak: Int): Hero {
        val target = DayPlan.TARGET_MIN
        val left = Txt.minutesLeft(maxOf(0, target - practiceMin))
        val next = plan.next
        // A makeup he moved past (R51) no longer leads the line: the next step does.
        val makeupPending = plan.makeupRequired && plan.steps.any { it.kind == StepKind.MAKEUP && it.state == StepState.NOW }
        val line = when {
            makeupPending -> left + ". " + Txt.MAKEUP_FIRST
            next != null -> left + ". " + Txt.NEXT_NOW + stepLabel(next, null) + "."
            else -> left
        }
        return Hero(practiceMin, target, streak, line)
    }

    /** The step's name; today's lesson also gets its title when [lesson] is given. */
    fun stepLabel(s: Step, lesson: Lesson?): String = when (s.kind) {
        StepKind.MAKEUP -> Txt.STEP_MAKEUP
        StepKind.LESSON -> if (lesson == null) Txt.STEP_LESSON else Txt.STEP_LESSON + ": " + lesson.titleAr
        StepKind.MON_JOUR -> Txt.STEP_SENTENCES
        StepKind.MISSION -> Txt.STEP_MISSION
        StepKind.LISTEN -> Txt.STEP_LISTEN
        StepKind.TALK -> Txt.STEP_TALK
        StepKind.RACONTE -> Txt.STEP_TELL
        StepKind.REVIEW -> Txt.STEP_REVIEW
    }

    /** One line on what the step is, under its name on the card of the step to do now. */
    fun stepHint(kind: StepKind): String = when (kind) {
        StepKind.MAKEUP -> Txt.HINT_MAKEUP
        StepKind.LESSON -> Txt.HINT_LESSON
        StepKind.MON_JOUR -> Txt.HINT_SENTENCES
        StepKind.MISSION -> Txt.STEP_MISSION
        StepKind.LISTEN -> Txt.HINT_LISTEN
        StepKind.TALK -> Txt.HINT_TALK
        StepKind.RACONTE -> Txt.HINT_TELL
        StepKind.REVIEW -> Txt.HINT_REVIEW
    }

    /**
     * When the step is: «7:05 · تمّ» once done, «الظهر 13:00 · 7 دقائق · الآن» for the step to do now,
     * «المساء 20:30 · 10 دقائق» for a later one, «… · فاتت» for one he moved past (R51). Done times are the step's
     * reminder time: the day's log keeps no time per step. The mission is used at work, so it has no time and no
     * minutes. [withTime] false leaves the time out of a step that is not done (see [whens]).
     */
    fun stepWhen(s: Step, withTime: Boolean = true): String {
        if (s.kind == StepKind.MISSION) return if (s.state == StepState.DONE) Txt.SLOT_WORK + SEP + Txt.STEP_DONE else Txt.SLOT_WORK
        if (s.state == StepState.DONE) return clock(s.at) + SEP + Txt.STEP_DONE
        val parts = mutableListOf(if (withTime) slot(s.kind) + " " + clock(s.at) else slot(s.kind))
        if (s.kind.minutes > 0) parts += Txt.minutes(s.kind.minutes)
        if (s.state == StepState.NOW) parts += Txt.STEP_NOW
        if (s.state == StepState.PASSED) parts += Txt.STEP_PASSED
        return parts.joinToString(SEP)
    }

    /** [stepWhen] for each step; as in artboard 1, a step that follows an open step of the same part of the day does not repeat its time. */
    fun whens(steps: List<Step>): List<String> = steps.mapIndexed { i, s ->
        val before = steps.getOrNull(i - 1)
        val sameOpenSlot = before != null && before.state != StepState.DONE && slot(before.kind) == slot(s.kind)
        stepWhen(s, withTime = !sameOpenSlot)
    }

    /** «الاثنين 21 كانون الأول · 13:05» */
    fun dateLine(now: LocalDateTime): String =
        Txt.dayName(now.toLocalDate()) + " " + now.dayOfMonth + " " + Txt.monthName(now.monthValue) + SEP + clock(now.toLocalTime())

    /**
     * The lesson to show: the one taken today once done ([takenToday], 0 if none), else the plan's; the plan's 0
     * (no lesson done yet and a missed day) is lesson 1. Past the last lesson the lessons come round again (R57):
     * the teacher file's [focus] lessons in their order, or every lesson from 1 when it names none, taken by
     * [pastEnd], the number of lessons done since the last one was reached.
     */
    fun lessonNo(plan: Plan, lessonCount: Int, takenToday: Int = 0, pastEnd: Int = 0, focus: List<Int> = emptyList()): Int {
        val count = maxOf(1, lessonCount)
        if (takenToday > 0) return takenToday.coerceIn(1, count)
        if (plan.lessonId <= count) return plan.lessonId.coerceIn(1, count)
        val round = focus.filter { it in 1..count }.distinct().ifEmpty { (1..count).toList() }
        return round[Math.floorMod(pastEnd, round.size)]
    }

    /** The lesson taken on [today] once its step is done, else 0. */
    fun takenToday(logs: List<DayLog>, today: LocalDate): Int =
        logs.firstOrNull { it.date == today && StepKind.LESSON.name in it.doneSteps }?.lessonId ?: 0

    /**
     * The lessons done before [today] on the days after the last lesson ([lessonCount]) was first done: how far
     * the lessons have come round since (R57); 0 until the last lesson is done.
     */
    fun lessonsPastEnd(logs: List<DayLog>, today: LocalDate, lessonCount: Int): Int {
        val done = logs.filter { it.date < today && StepKind.LESSON.name in it.doneSteps }
        val end = done.filter { it.lessonId >= lessonCount }.minOfOrNull { it.date } ?: return 0
        return done.count { it.date > end }
    }

    /**
     * Today's lesson, as the home shows it, from the stored days ([logs]: every day since first use) and the
     * teacher file's focus lessons ([focus]).
     */
    fun lessonOfDay(plan: Plan, logs: List<DayLog>, today: LocalDate, lessonCount: Int, focus: List<Int> = emptyList()): Int =
        lessonNo(plan, lessonCount, takenToday(logs, today), lessonsPastEnd(logs, today, lessonCount), focus)

    /**
     * The days left on the Claude key (below 0: expired that long ago) once the home screen should warn, from
     * 7 days before; null when there is nothing to say.
     */
    fun keyWarningDays(expiry: LocalDate?, today: LocalDate): Int? =
        expiry?.let { ChronoUnit.DAYS.between(today, it).toInt() }?.takeIf { it <= 7 }

    /**
     * The day's input for [DayPlan.build] from the stored days ([logs] may hold any dates). The last lesson is the
     * highest lesson done on a day before [today]; step names that are no longer steps are ignored. [passed]: the
     * steps he moved past today (R51).
     */
    fun dayInput(today: LocalDate, firstDay: LocalDate, logs: List<DayLog>, times: ReminderTimes, passed: Set<StepKind> = emptySet()): DayInput {
        val names = StepKind.values().associateBy { it.name }
        val done = logs.firstOrNull { it.date == today }?.doneSteps.orEmpty().mapNotNull { names[it] }.toSet()
        val lastLesson = logs.filter { it.date < today && StepKind.LESSON.name in it.doneSteps }.maxOfOrNull { it.lessonId } ?: 0
        val yesterdayTalk = logs.firstOrNull { it.date == today.minusDays(1) }?.talkDone == true
        return DayInput(today, done, lastLesson, yesterdayTalk, firstDay == today, times, passed)
    }

    /** Days in a row with a conversation, from all the stored days ([logs]: every day since first use). */
    fun streak(logs: List<DayLog>, today: LocalDate): Int =
        Streak.count(logs.filter { it.date <= today }.associate { it.date to it.talkDone }, today)

    /** Whole minutes practised today. */
    fun practiceMin(logs: List<DayLog>, today: LocalDate): Int = (logs.firstOrNull { it.date == today }?.practiceSec ?: 0) / 60

    /** 7:05, 13:00: the hour without a leading zero, always in Latin digits. */
    private fun clock(t: LocalTime): String = "${t.hour}:" + (if (t.minute < 10) "0" else "") + t.minute

    private fun slot(kind: StepKind): String = when (kind) {
        StepKind.MAKEUP, StepKind.LESSON, StepKind.MON_JOUR -> Txt.SLOT_MORNING
        StepKind.MISSION -> Txt.SLOT_WORK
        StepKind.LISTEN -> Txt.SLOT_NOON
        StepKind.TALK, StepKind.RACONTE, StepKind.REVIEW -> Txt.SLOT_EVENING
    }
}
