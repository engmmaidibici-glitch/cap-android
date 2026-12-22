package ci.aidibi.cap

import java.time.LocalDateTime
import java.time.LocalTime

/** The four reminders of a day; [LAST] only speaks when the evening steps are not done. */
enum class Slot { MORNING, NOON, EVENING, LAST }

/** When to remind him and what to say. Pure: no Context, tested on the JVM. */
object ReminderLogic {
    /** A swiped evening reminder comes back after this long… */
    private const val REPOST_MIN = 15L
    /** …but not later than this. */
    private val QUIET_FROM: LocalTime = LocalTime.of(23, 0)

    /** The first slot strictly after [now]: one of today's, else tomorrow's first (the morning). */
    fun next(now: LocalDateTime, t: ReminderTimes): Pair<Slot, LocalDateTime> {
        val times = listOf(Slot.MORNING to t.morning, Slot.NOON to t.noon, Slot.EVENING to t.evening, Slot.LAST to t.last)
        return listOf(now.toLocalDate(), now.toLocalDate().plusDays(1))
            .flatMap { day -> times.map { (slot, time) -> slot to day.atTime(time) } }
            .filter { it.second > now }
            .minByOrNull { it.second }!!
    }

    /** True while what the slot reminds of is not done. */
    fun shouldNotify(slot: Slot, plan: Plan): Boolean {
        fun open(vararg kinds: StepKind) = plan.steps.any { it.kind in kinds && it.state != StepState.DONE }
        return when (slot) {
            Slot.MORNING -> open(StepKind.LESSON, StepKind.MAKEUP) // the makeup is a step only when it is owed
            Slot.NOON -> open(StepKind.LISTEN)
            Slot.EVENING, Slot.LAST -> open(StepKind.TALK, StepKind.RACONTE, StepKind.REVIEW)
        }
    }

    /** When a reminder swiped away at [now] comes back, or null when that would be after 23:00. */
    fun repostAfterDismiss(now: LocalTime): LocalTime? =
        // Compared before adding, so that 23:50 does not wrap round to 00:05.
        if (now > QUIET_FROM.minusMinutes(REPOST_MIN)) null else now.plusMinutes(REPOST_MIN)

    /** (title, body) of the slot's notification. */
    fun text(slot: Slot, plan: Plan, minutesLeft: Int): Pair<String, String> = when (slot) {
        Slot.MORNING ->
            if (plan.steps.any { it.kind == StepKind.MAKEUP && it.state != StepState.DONE })
                Txt.MISSED_DAY to Txt.REMIND_MAKEUP
            else Txt.STEP_LESSON to Txt.REMIND_MORNING
        Slot.NOON -> Txt.REMIND_NOON_TITLE to Txt.REMIND_NOON
        Slot.EVENING -> Txt.REMIND_EVENING_TITLE to Txt.minutesLeft(minutesLeft) + ". " + Txt.REMIND_EVENING_STAYS
        Slot.LAST -> Txt.REMIND_LAST_TITLE to Txt.REMIND_LAST + " " + Txt.minutesLeft(minutesLeft) + "."
    }
}

/** The widget's ring: nothing done yet (red), on the way (accent), the day's target met (green). */
enum class Ring { NONE, GOING, MET }

/** What the widget says; [note] is empty when there is nothing to add. */
data class WidgetView(val ring: Ring, val minutes: Int, val title: String, val sub: String, val note: String, val talkButton: Boolean)

/** The widget of artboard «7 · التذكيرات», worked out from the day. Pure, tested on the JVM. */
object WidgetModel {
    /** Green needs the conversation too: without it the day still counts as missed. */
    fun build(minutes: Int, talkDone: Boolean, streak: Int, morning: LocalTime): WidgetView {
        val ring = when {
            talkDone && minutes >= DayPlan.TARGET_MIN -> Ring.MET
            talkDone || minutes > 0 -> Ring.GOING
            else -> Ring.NONE
        }
        val sub = when {
            talkDone || ring == Ring.MET -> Txt.streak(streak)
            streak > 0 -> Txt.streakAtRisk(streak)
            else -> Txt.STREAK_START
        }
        val title = when {
            ring == Ring.MET -> Txt.goalMet(minutes, DayPlan.TARGET_MIN)
            !talkDone -> Txt.NOT_TALKED
            else -> Txt.minutesLeft(DayPlan.TARGET_MIN - minutes)
        }
        val note = if (ring == Ring.MET) Txt.tomorrowAt("${morning.hour}:" + morning.minute.toString().padStart(2, '0')) else ""
        return WidgetView(ring, minutes, title, sub, note, !talkDone)
    }
}
