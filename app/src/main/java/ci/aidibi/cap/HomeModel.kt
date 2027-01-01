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
        val target = plan.target
        val left = Txt.minutesLeft(maxOf(0, target - practiceMin))
        val next = plan.next
        val nextLine = next?.let { Txt.NEXT_NOW + stepLabel(it, null) + "." }
        // A makeup he moved past (R51) no longer leads the line: the next step does.
        val makeupPending = plan.makeupRequired && plan.steps.any { it.kind == StepKind.MAKEUP && it.state == StepState.NOW }
        val line = when {
            // R60: the conversation is the whole goal; once it is done the rest is his choice.
            plan.light && plan.talkDone -> Txt.LIGHT_DONE
            plan.light -> listOfNotNull(Txt.LIGHT_ON, nextLine).joinToString(" ")
            makeupPending -> left + ". " + Txt.MAKEUP_FIRST
            // R59: back after days away, and nothing done yet today: a welcome, not a debt.
            plan.welcomeBack && plan.steps.none { it.state == StepState.DONE } -> listOfNotNull(Txt.WELCOME_BACK, nextLine).joinToString(" ")
            nextLine != null -> "$left. $nextLine"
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
        val minutes = Learner.profile.minutesOf(s.kind)
        if (minutes > 0) parts += Txt.minutes(minutes)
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

    /** The lesson taken on [today] once its step is done, else 0. */
    fun takenToday(logs: List<DayLog>, today: LocalDate): Int =
        logs.firstOrNull { it.date == today && StepKind.LESSON.name in it.doneSteps }?.lessonId ?: 0

    /**
     * Today's lesson, from the stored days ([logs]: every day since first use) and the lessons in the order they
     * are taught ([order]): the one taken today once done; the last one again while a makeup is owed; else the
     * first not done yet. When all are done they come round again (R57): the teacher file's [focus] lessons in
     * their order, or every lesson when it names none.
     */
    fun lessonOfDay(plan: Plan, logs: List<DayLog>, today: LocalDate, order: List<Int>, focus: List<Int> = emptyList()): Int {
        val first = order.firstOrNull() ?: return 1
        takenToday(logs, today).takeIf { it in order }?.let { return it }
        if (plan.holdLesson) return Curriculum.last(logs, today)?.takeIf { it in order } ?: first
        Curriculum.next(order, Curriculum.done(logs, today.minusDays(1)))?.let { return it }
        val round = focus.filter { it in order }.distinct().ifEmpty { order }
        return round[Math.floorMod(Curriculum.pastEnd(logs, today, order), round.size)]
    }

    /** What he has been taught by [today]: the lessons done, and [lessonOfDay], which opens the day. */
    fun taught(logs: List<DayLog>, today: LocalDate, lessonOfDay: Int): Set<Int> = Curriculum.done(logs, today) + lessonOfDay

    /**
     * The days left on the Claude key (below 0: expired that long ago) once the home screen should warn, from
     * 7 days before; null when there is nothing to say.
     */
    fun keyWarningDays(expiry: LocalDate?, today: LocalDate): Int? =
        expiry?.let { ChronoUnit.DAYS.between(today, it).toInt() }?.takeIf { it <= 7 }

    /**
     * The day's input for [DayPlan.build] from the stored days ([logs] may hold any dates); step names that are no
     * longer steps are ignored. [passed]: the steps he moved past today (R51).
     */
    fun dayInput(
        today: LocalDate,
        firstDay: LocalDate,
        logs: List<DayLog>,
        times: ReminderTimes,
        passed: Set<StepKind> = emptySet(),
        light: Boolean = false,
    ): DayInput {
        val names = StepKind.values().associateBy { it.name }
        val done = logs.firstOrNull { it.date == today }?.doneSteps.orEmpty().mapNotNull { names[it] }.toSet()
        val yesterdayTalk = logs.firstOrNull { it.date == today.minusDays(1) }?.talkDone == true
        return DayInput(today, done, yesterdayTalk, firstDay == today, times, passed, daysAway(logs, today, firstDay), light)
    }

    /**
     * The days in a row just before [today] without a conversation (R59), counted back to [firstDay] and no
     * further: 0 when yesterday had one, 1 when only yesterday was missed.
     */
    fun daysAway(logs: List<DayLog>, today: LocalDate, firstDay: LocalDate): Int {
        val talked = logs.filter { it.talkDone }.mapTo(HashSet()) { it.date }
        var day = today.minusDays(1)
        var n = 0
        while (!day.isBefore(firstDay) && day !in talked) {
            n++
            day = day.minusDays(1)
        }
        return n
    }

    /** After this many days without a sync that worked, the home says the teacher cannot see the week (R61). */
    const val SYNC_STALE_DAYS = 7

    /**
     * What the home says when the weekly teacher cannot see him (R61): no GitHub token, or no sync that worked
     * for [SYNC_STALE_DAYS] days ([lastOk] null: none ever did, so the count runs from the first day). Null:
     * nothing to say.
     */
    fun syncWarning(hasToken: Boolean, lastOk: LocalDate?, firstDay: LocalDate, today: LocalDate): String? {
        if (!hasToken) return Txt.SYNC_NO_TOKEN_HOME
        val days = ChronoUnit.DAYS.between(lastOk ?: firstDay, today).toInt()
        if (days < SYNC_STALE_DAYS) return null
        return Txt.syncStale(if (lastOk == null) null else days)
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
