package ci.aidibi.cap

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** What the talk screens are for: a conversation, yesterday's makeup, the evening story, or Sunday's test. */
enum class TalkMode { SCENARIO, MAKEUP, RACONTE, SUNDAY_TEST }

/** What to do with what was heard, or with a call that failed. */
sealed class Action {
    /** French from him: his turn of the conversation. */
    data class Answer(val fr: String) : Action()
    /** Arabic from him (or after «SOS»): Claude gives the French to say. */
    data class Sos(val ar: String) : Action()
    /** Nothing usable was heard: «لم أسمع شيئاً، أعد المحاولة». */
    object Retry : Action()
    /** No network: what he said is kept, and the same step is sent again on «إعادة المحاولة». */
    object RetryKeep : Action()
    /** A key, quota or service problem: its Arabic message is shown; he can try again or end. */
    data class Paused(val messageAr: String) : Action()
}

/** The decisions of the conversation screens. Pure: tested on the JVM. */
object TalkModel {
    const val TEST_ID = "test-dimanche"
    /** The 10:00 of «04:12 / 10:00», and of [Completion.talk]. */
    const val TALK_TARGET_SEC = 600
    const val RACONTE_TARGET_SEC = 120
    const val TEST_TARGET_SEC = 180
    /** The Sunday test counts once it holds two minutes of speech. */
    const val TEST_MIN_SEC = 120.0
    /** The recorder keeps at most five minutes. */
    const val MAX_RECORDING_SEC = 300

    /**
     * SUNDAY_TEST: the examiner. MAKEUP: yesterday's scenario; when it is unknown, the one yesterday's plan
     * gave, so the makeup differs from today's own conversation. SCENARIO (and RACONTE, which has none): a
     * conversation scenario picked by the date, never yesterday's when another exists. [lessonId] is not used
     * by the pick: Claude steers every scenario towards the lesson. [all] must hold a scenario.
     */
    @Suppress("UNUSED_PARAMETER")
    fun scenarioFor(date: LocalDate, mode: TalkMode, lessonId: Int, all: List<Scenario>, yesterdayId: String?): Scenario = when (mode) {
        TalkMode.SUNDAY_TEST -> all.firstOrNull { it.id == TEST_ID } ?: pick(date, all, yesterdayId)
        TalkMode.MAKEUP -> all.firstOrNull { it.id == yesterdayId && it.id != TEST_ID } ?: pick(date.minusDays(1), all, null)
        TalkMode.SCENARIO, TalkMode.RACONTE -> pick(date, all, yesterdayId)
    }

    /** The conversations sorted by id; the date's epoch day picks one, and yesterday's gives way to the next. */
    private fun pick(date: LocalDate, all: List<Scenario>, avoid: String?): Scenario {
        require(all.isNotEmpty()) { "no scenario to pick from" }
        val talks = all.filter { it.id != TEST_ID }.ifEmpty { all }.sortedBy { it.id }
        val i = Math.floorMod(date.toEpochDay(), talks.size.toLong()).toInt()
        return if (talks[i].id == avoid && talks.size > 1) talks[(i + 1) % talks.size] else talks[i]
    }

    /** The talk screen that a step of the home opens; on Sundays the conversation step is the test. */
    fun modeFor(kind: StepKind, date: LocalDate): TalkMode? = when (kind) {
        // R66: the Sunday test is for a learner who can already speak for three minutes.
        StepKind.TALK -> if (date.dayOfWeek == DayOfWeek.SUNDAY && Learner.profile.sundayTest) TalkMode.SUNDAY_TEST else TalkMode.SCENARIO
        StepKind.MAKEUP -> TalkMode.MAKEUP
        StepKind.RACONTE -> TalkMode.RACONTE
        else -> null
    }

    /**
     * The day's step that a talk screen completes (R38): on Sundays the conversation step is the test, so a
     * conversation (from the tab or anywhere) only adds practice minutes that day. Makeup completes MAKEUP.
     */
    fun stepFor(mode: TalkMode, date: LocalDate): StepKind? = when (mode) {
        TalkMode.SCENARIO -> if (date.dayOfWeek == DayOfWeek.SUNDAY && Learner.profile.sundayTest) null else StepKind.TALK
        TalkMode.SUNDAY_TEST -> StepKind.TALK
        TalkMode.MAKEUP -> StepKind.MAKEUP
        TalkMode.RACONTE -> StepKind.RACONTE
    }

    /** Whether finishing a talk screen of [mode] on [date] does the day's conversation. */
    fun countsAsTalk(mode: TalkMode, date: LocalDate): Boolean = stepFor(mode, date) == StepKind.TALK

    /** Arabic is a call for help, French is his turn, anything else was not heard. */
    fun onHeard(h: Heard): Action {
        val text = h.text.trim()
        return when {
            text.isEmpty() -> Action.Retry
            h.lang == "ar" -> Action.Sos(text)
            h.lang == "fr" -> Action.Answer(text)
            else -> Action.Retry
        }
    }

    /** After «SOS» he speaks Arabic, whatever language Gemini thinks it heard. */
    fun onSosHeard(h: Heard): Action {
        val text = h.text.trim()
        return if (text.isEmpty()) Action.Retry else Action.Sos(text)
    }

    /** 1 for the first two weeks, 2 for the next two, then 3. */
    fun pressureFor(weekIndex: Int): Int = minOf(3, 1 + maxOf(0, weekIndex) / 2)

    /** Whole weeks from the first day of use to [date]; 0 if the phone's clock went back. */
    fun weekIndex(firstDay: LocalDate, date: LocalDate): Int =
        maxOf(0L, ChronoUnit.DAYS.between(firstDay, date) / 7).toInt()

    /** The scenario as Claude gets it: its own pressure, or the week's if higher (R36). */
    fun effective(s: Scenario, weekIndex: Int): Scenario =
        s.copy(pressure = maxOf(s.pressure, pressureFor(weekIndex)).coerceIn(1, Learner.profile.maxPressure.coerceIn(1, 3)))

    /** The Arabic under the other side's French stays while his level is A1 or A2 (R36); then it hides behind «الترجمة». */
    fun showTranslation(level: String): Boolean = level.trim().uppercase().startsWith("A")

    /** «04:12» */
    fun clock(sec: Int): String {
        val s = maxOf(0, sec)
        return String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60) // Latin digits on any phone
    }

    /** Words said: pieces between spaces holding a letter or a digit. */
    fun words(text: String): Int = text.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }

    /** Whole minutes for the review, at least one once he spoke at all. */
    fun minutes(sec: Int): Int = if (sec <= 0) 0 else maxOf(1, (sec + 30) / 60)

    /**
     * The «بلا خطأ» tile (R39): his [lines] minus those Claude counted with a sure error, or null (no tile) when
     * Claude gave no count. The count is kept within 0..[lines].
     */
    fun withoutError(lines: Int, errorLines: Int): Int? =
        if (errorLines < 0) null else maxOf(0, lines) - errorLines.coerceIn(0, maxOf(0, lines))
}

/** Offline keeps the turn to send again; a refused call pauses with its Arabic message; nothing else is thrown on. */
fun TalkModel.onError(e: Exception): Action = when (e) {
    is Offline -> Action.RetryKeep
    is ApiError -> Action.Paused(e.userMessageAr)
    else -> Action.Paused(Txt.UNEXPECTED)
}
