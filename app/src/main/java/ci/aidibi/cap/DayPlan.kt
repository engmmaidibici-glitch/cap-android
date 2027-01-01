package ci.aidibi.cap

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** The steps of a day, in the order they are done. [Db] stores their names, so do not rename them. */
enum class StepKind(val minutes: Int) { MAKEUP(10), LESSON(3), MON_JOUR(5), MISSION(0), LISTEN(7), TALK(10), RACONTE(2), REVIEW(3) }

/** PASSED: a network step that could not run today and that he moved past (R51); not done, and still open. */
enum class StepState { DONE, NOW, LATER, PASSED }

/** When to remind him. [last] is only for a day whose evening steps are not done. */
data class ReminderTimes(
    val morning: LocalTime = LocalTime.of(7, 5),
    val noon: LocalTime = LocalTime.of(13, 0),
    val evening: LocalTime = LocalTime.of(20, 30),
    val last: LocalTime = LocalTime.of(22, 0),
)

data class Step(val kind: StepKind, val at: LocalTime, val state: StepState)

/**
 * [passed]: the network steps he moved past today because the network or a key failed (R51); a passed step is not
 * done. [daysAway]: the days in a row just before today without a conversation, counted from the first day (R59);
 * its default agrees with [yesterdayTalkDone]. [light]: today is a «يوم ورشة» (R60).
 */
data class DayInput(
    val date: LocalDate,
    val done: Set<StepKind>,
    val yesterdayTalkDone: Boolean,
    val isFirstDay: Boolean,
    val times: ReminderTimes,
    val passed: Set<StepKind> = emptySet(),
    val daysAway: Int = if (yesterdayTalkDone || isFirstDay) 0 else 1,
    val light: Boolean = false,
)

/**
 * [holdLesson]: a makeup is owed, so no new lesson yet ([HomeModel.lessonOfDay] stays on the last one).
 * [welcomeBack]: he comes back after [DayPlan.RETURN_AFTER] days or more away, so nothing is owed (R59).
 * [light]: a «يوم ورشة», whose goal is the conversation alone (R60).
 */
data class Plan(
    val steps: List<Step>,
    val holdLesson: Boolean,
    val makeupRequired: Boolean,
    val welcomeBack: Boolean = false,
    val light: Boolean = false,
) {
    val next: Step? get() = steps.firstOrNull { it.state == StepState.NOW }

    /** The day's goal in minutes: the conversation's on a light day, else the learner's (R66; 30 for the owner). */
    val target: Int get() = if (light) Learner.profile.minutesOf(StepKind.TALK) else Learner.profile.goalMin

    /** Whether the day's conversation is done: on a light day, that is the whole goal. */
    val talkDone: Boolean get() = steps.any { it.kind == StepKind.TALK && it.state == StepState.DONE }
}

object DayPlan {
    const val TARGET_MIN = 30

    /**
     * From this many days away in a row, the day he comes back owes no makeup and says «أهلاً بعودتك» (R59): the
     * day of return must be the lightest, not the heaviest. One day missed still owes its makeup.
     */
    const val RETURN_AFTER = 2

    /** A screen left this long and resumed on a later date closes itself (R53). */
    const val STALE_MS = 10 * 60 * 1000L

    /**
     * The clock plays no part: he may do the evening steps early. A passed step (R51) is skipped by [Plan.next]
     * but stays open: it is not done, and «ابدأ» still opens it. On a light day (R60) the conversation comes first,
     * no makeup is owed (one already done stays shown), and the other steps stay open for whoever wants them.
     */
    fun build(i: DayInput): Plan {
        val welcomeBack = !i.isFirstDay && i.daysAway >= RETURN_AFTER
        val own = Learner.profile.steps // R66: not every learner has every step
        val missedOne = !i.yesterdayTalkDone && !i.isFirstDay && !welcomeBack && StepKind.MAKEUP in own
        val makeupRequired = missedOne && (!i.light || StepKind.MAKEUP in i.done)
        val kinds = StepKind.values().filter { it in own && (it != StepKind.MAKEUP || makeupRequired) }
        // The mission is used during the day at work, so it never blocks the steps after it.
        fun open(k: StepKind) = k != StepKind.MISSION && k !in i.done && k !in i.passed
        val next = if (i.light && open(StepKind.TALK)) StepKind.TALK else kinds.firstOrNull { open(it) }
        val steps = kinds.map {
            val state = when (it) {
                in i.done -> StepState.DONE
                next -> StepState.NOW
                in i.passed -> StepState.PASSED
                else -> StepState.LATER
            }
            Step(it, timeOf(it, i.times), state)
        }
        return Plan(steps, makeupRequired && StepKind.MAKEUP !in i.done, makeupRequired, welcomeBack, i.light)
    }

    /** A session belongs to the local date it started on, even if it ends after midnight. */
    fun sessionDay(start: LocalDateTime): LocalDate = start.toLocalDate()

    /**
     * Whether a practice screen of [screenDay], resumed on [today] after [pausedMs] away, should close rather
     * than count for the old day (R53). A screen paused for a call just after midnight stays.
     */
    fun isStale(screenDay: LocalDate, today: LocalDate, pausedMs: Long): Boolean = today != screenDay && pausedMs >= STALE_MS

    private fun timeOf(kind: StepKind, t: ReminderTimes): LocalTime = when (kind) {
        StepKind.MAKEUP, StepKind.LESSON, StepKind.MON_JOUR, StepKind.MISSION -> t.morning
        StepKind.LISTEN -> t.noon
        StepKind.TALK, StepKind.RACONTE, StepKind.REVIEW -> t.evening
    }
}

/** When each step counts as done. */
object Completion {
    fun lesson(triedRecordings: Int): Boolean = triedRecordings >= 1
    fun monJour(phrasesHeard: Int, repeats: Int): Boolean = phrasesHeard >= 3 && repeats >= 3
    fun listen(shadowed: Int, total: Int): Boolean = total > 0 && shadowed >= total
    /** Ten turns or ten minutes for the owner; shorter for a beginner (R66). */
    fun talk(myTurns: Int, activeSec: Int): Boolean = myTurns >= Learner.profile.talkTurns || activeSec >= Learner.profile.talkSec
    fun raconte(longestSec: Double): Boolean = longestSec >= 60.0
    fun review(answered: Int, due: Int): Boolean = answered >= due
}

object Streak {
    /** Consecutive days with talk done, up to [today]. A today not yet done does not break the streak. */
    fun count(talkDoneByDate: Map<LocalDate, Boolean>, today: LocalDate): Int {
        var day = if (talkDoneByDate[today] == true) today else today.minusDays(1)
        var n = 0
        while (talkDoneByDate[day] == true) {
            n++
            day = day.minusDays(1)
        }
        return n
    }
}

/**
 * «يوم ورشة» (R60): on a day taken by work, the goal is the conversation alone. At most [PER_WEEK] in an ISO week
 * (Monday to Sunday), so that it stays the exception and 30 minutes stays the rule. Pure, tested on the JVM.
 */
object LightDay {
    const val PER_WEEK = 2

    /** The light days among [days] in the ISO week of [date]. */
    fun usedInWeek(days: Set<LocalDate>, date: LocalDate): Int {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return days.count { !it.isBefore(monday) && !it.isAfter(monday.plusDays(6)) }
    }

    /** How many he may still take this week, today included; 0 when today already is one. */
    fun left(days: Set<LocalDate>, today: LocalDate): Int =
        if (today in days) 0 else maxOf(0, PER_WEEK - usedInWeek(days, today))

    /**
     * Whether today may become a light day: not one already, the full goal not met yet, the week's not used up,
     * and not a Sunday, whose conversation step is the 3-minute test (R38).
     */
    fun canTake(days: Set<LocalDate>, today: LocalDate, goalMet: Boolean): Boolean =
        !(today.dayOfWeek == DayOfWeek.SUNDAY && Learner.profile.sundayTest) && !goalMet && left(days, today) > 0

    /** The light days from [from] to [to], oldest first: what the weekly report names. */
    fun between(days: Set<LocalDate>, from: LocalDate, to: LocalDate): List<LocalDate> =
        days.filter { !it.isBefore(from) && !it.isAfter(to) }.sorted()
}
