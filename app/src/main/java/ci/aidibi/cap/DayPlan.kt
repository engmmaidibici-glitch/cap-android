package ci.aidibi.cap

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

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
 * [lastLessonId] is the last lesson completed before [date], 0 on the first day. [passed]: the network steps he
 * moved past today because the network or a key failed (R51); a passed step is not done.
 */
data class DayInput(
    val date: LocalDate,
    val done: Set<StepKind>,
    val lastLessonId: Int,
    val yesterdayTalkDone: Boolean,
    val isFirstDay: Boolean,
    val times: ReminderTimes,
    val passed: Set<StepKind> = emptySet(),
)

/** [lessonId] is not limited to the lessons that exist: the screen does that. */
data class Plan(val steps: List<Step>, val lessonId: Int, val makeupRequired: Boolean) {
    val next: Step? get() = steps.firstOrNull { it.state == StepState.NOW }
}

object DayPlan {
    const val TARGET_MIN = 30

    /** A screen left this long and resumed on a later date closes itself (R53). */
    const val STALE_MS = 10 * 60 * 1000L

    /**
     * The clock plays no part: he may do the evening steps early. A passed step (R51) is skipped by [Plan.next]
     * but stays open: it is not done, and «ابدأ» still opens it.
     */
    fun build(i: DayInput): Plan {
        val makeupRequired = !i.yesterdayTalkDone && !i.isFirstDay
        val kinds = StepKind.values().filter { it != StepKind.MAKEUP || makeupRequired }
        // The mission is used during the day at work, so it never blocks the steps after it.
        val next = kinds.firstOrNull { it != StepKind.MISSION && it !in i.done && it !in i.passed }
        val steps = kinds.map {
            val state = when (it) {
                in i.done -> StepState.DONE
                next -> StepState.NOW
                in i.passed -> StepState.PASSED
                else -> StepState.LATER
            }
            Step(it, timeOf(it, i.times), state)
        }
        val holdLesson = makeupRequired && StepKind.MAKEUP !in i.done
        return Plan(steps, if (holdLesson) i.lastLessonId else i.lastLessonId + 1, makeupRequired)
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
    fun talk(myTurns: Int, activeSec: Int): Boolean = myTurns >= 10 || activeSec >= 600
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
