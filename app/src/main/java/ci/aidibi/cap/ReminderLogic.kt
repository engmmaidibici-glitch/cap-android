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

    private fun Plan.open(vararg kinds: StepKind) = steps.any { it.kind in kinds && it.state != StepState.DONE }

    private fun Plan.eveningOpen() = open(StepKind.TALK, StepKind.RACONTE, StepKind.REVIEW)

    /**
     * True while what the slot reminds of is not done. The noon reminder can be swiped away at work, so the
     * evening ones also stand for the listening.
     */
    fun shouldNotify(slot: Slot, plan: Plan): Boolean = when {
        // R60: a light day asks for the conversation alone, so only the evening ones speak, and only until it is done.
        plan.light -> (slot == Slot.EVENING || slot == Slot.LAST) && plan.open(StepKind.TALK)
        slot == Slot.MORNING -> plan.open(StepKind.LESSON, StepKind.MAKEUP) // the makeup is a step only when it is owed
        slot == Slot.NOON -> plan.open(StepKind.LISTEN)
        else -> plan.eveningOpen() || plan.open(StepKind.LISTEN)
    }

    /** The slots whose reminders may be on the screen at [now]: the last one takes the evening one's place. */
    fun standing(now: LocalTime, t: ReminderTimes): List<Slot> =
        listOf(Slot.MORNING, Slot.NOON, if (now >= t.last) Slot.LAST else Slot.EVENING)

    /** When a reminder swiped away at [now] comes back, or null when that would be after 23:00. */
    fun repostAfterDismiss(now: LocalTime): LocalTime? =
        // Compared before adding, so that 23:50 does not wrap round to 00:05.
        if (now > QUIET_FROM.minusMinutes(REPOST_MIN)) null else now.plusMinutes(REPOST_MIN)

    /** (title, body) of the slot's notification. */
    fun text(slot: Slot, plan: Plan, minutesLeft: Int): Pair<String, String> =
        if (plan.light) Txt.REMIND_LIGHT_TITLE to Txt.REMIND_LIGHT + (if (slot == Slot.EVENING) " " + Txt.REMIND_EVENING_STAYS else "")
        else usualText(slot, plan, minutesLeft)

    private fun usualText(slot: Slot, plan: Plan, minutesLeft: Int): Pair<String, String> = when (slot) {
        Slot.MORNING ->
            if (plan.steps.any { it.kind == StepKind.MAKEUP && it.state != StepState.DONE })
                Txt.MISSED_DAY to Txt.REMIND_MAKEUP
            else if (plan.welcomeBack && plan.steps.none { it.state == StepState.DONE })
                Txt.REMIND_WELCOME_TITLE to Txt.REMIND_WELCOME
            else Txt.STEP_LESSON to Txt.REMIND_MORNING
        Slot.NOON -> Txt.REMIND_NOON_TITLE to Txt.REMIND_NOON
        Slot.EVENING ->
            if (!plan.eveningOpen()) Txt.REMIND_LISTEN_TITLE to Txt.REMIND_NOON + " " + Txt.REMIND_EVENING_STAYS
            else Txt.REMIND_EVENING_TITLE to listOfNotNull(Txt.minutesLeft(minutesLeft) + ".", listenToo(plan), Txt.REMIND_EVENING_STAYS).joinToString(" ")
        Slot.LAST ->
            if (!plan.eveningOpen()) Txt.REMIND_LAST_TITLE to Txt.REMIND_LISTEN_TITLE + ". " + Txt.REMIND_NOON
            else Txt.REMIND_LAST_TITLE to listOfNotNull(Txt.REMIND_LAST, listenToo(plan), Txt.minutesLeft(minutesLeft) + ".").joinToString(" ")
    }

    private fun listenToo(plan: Plan): String? = if (plan.open(StepKind.LISTEN)) Txt.REMIND_LISTEN_TOO else null
}

/** The widget's ring: not talked today (red), talked but under the target (accent), both done (green). */
enum class Ring { RED, GOING, MET }

/** What the widget says; [note] is empty when there is nothing to add; [target]: the day's goal in minutes. */
data class WidgetView(
    val ring: Ring,
    val minutes: Int,
    val title: String,
    val sub: String,
    val note: String,
    val talkButton: Boolean,
    val target: Int = DayPlan.TARGET_MIN,
)

/** The widget of artboard «7 · التذكيرات», worked out from the day. Pure, tested on the JVM. */
object WidgetModel {
    /**
     * Red until today's conversation, whatever else was practised: without it the day counts as missed. On a
     * light day (R60) the conversation is the whole goal, so it turns green with it.
     */
    fun build(minutes: Int, talkDone: Boolean, streak: Int, morning: LocalTime, light: Boolean = false): WidgetView {
        val target = if (light) Learner.profile.minutesOf(StepKind.TALK) else Learner.profile.goalMin
        val ring = when {
            !talkDone -> Ring.RED
            !light && minutes < target -> Ring.GOING
            else -> Ring.MET
        }
        val sub = when {
            talkDone -> Txt.streak(streak)
            streak > 0 -> Txt.streakAtRisk(streak)
            else -> Txt.STREAK_START
        }
        val title = when {
            ring == Ring.MET -> if (light) Txt.LIGHT_MET else Txt.goalMet(minutes, target)
            !talkDone -> Txt.NOT_TALKED
            else -> Txt.minutesLeft(target - minutes)
        }
        val note = if (ring == Ring.MET) Txt.tomorrowAt("${morning.hour}:" + morning.minute.toString().padStart(2, '0')) else ""
        return WidgetView(ring, minutes, title, sub, note, !talkDone, target)
    }
}
