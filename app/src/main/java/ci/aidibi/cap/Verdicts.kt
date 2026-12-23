package ci.aidibi.cap

import java.time.LocalDate

/** What Claude says of one try. The report uses [code]. */
enum class VerdictKind(val code: String) {
    /** Right. */
    OK("ok"),
    /** Good French, but not what was asked: another word, number or tense. */
    OTHER("other"),
    /** A mistake Claude is sure of. */
    ERROR("error"),
    /** Not sure, or perhaps heard wrong: for the weekly review («للتحقّق»). */
    CHECK("check");

    companion object {
        fun of(code: String?): VerdictKind? = values().firstOrNull { it.code == code }
    }
}

/** [betterFr]: the right form when there is one to give, else ""; [whyAr]: the reason, "" when it is simply right. */
data class Verdict(val kind: VerdictKind, val betterFr: String = "", val whyAr: String = "")

/**
 * One try as it was heard, never replaced by a later one: [first] is the first of the day for that sentence (see
 * [Tries.firsts]), so the weekly review sees where he stumbled and not only the retry. [verdict] is null when none came (no network,
 * no key): the weekly review then judges it.
 */
data class TryRow(
    val date: LocalDate,
    val kind: String,
    val lessonId: Int,
    val targetFr: String,
    val heardFr: String,
    val first: Boolean = false,
    val verdict: Verdict? = null,
)

/** A recording on its way to be heard: what he was asked to say, and when he said it. [id] once it is kept. */
class Attempt(val kind: String, val lessonId: Int, val targetFr: String, val saidAt: Long) {
    @Volatile var id = 0L
}

/** The tries, and which of them need Claude. Pure, tested on the JVM. */
object Tries {
    const val LESSON = "lesson"
    const val MON_JOUR = "monjour"
    const val YESTERDAY = "yesterday"
    const val LISTEN = "listen"
    const val REVIEW = "review"

    /** The same words as the target need nobody's opinion; null: ask Claude. */
    fun atOnce(targetFr: String, heardFr: String): Verdict? =
        if (Markup.sameWords(targetFr, heardFr)) Verdict(VerdictKind.OK) else null

    /** [all], in the order he said them, with the first try of each day at each sentence marked. */
    fun firsts(all: List<TryRow>): List<TryRow> {
        val seen = HashSet<Triple<LocalDate, String, String>>()
        return all.map { it.copy(first = seen.add(Triple(it.date, it.kind, it.targetFr))) }
    }

    private fun TryRow.main() = kind == LESSON || kind == MON_JOUR

    /**
     * What the report carries: every try of the lesson and of Mon jour, and of the rest only those that were not
     * said word for word, the newest [max] of them.
     */
    fun forReport(all: List<TryRow>, max: Int = 100): List<TryRow> {
        val rest = all.filter { !it.main() && !Markup.sameWords(it.targetFr, it.heardFr) }
        val old = maxOf(0, rest.size - max)
        val dropped = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<TryRow, Boolean>()).apply { addAll(rest.take(old)) }
        return all.filter { it.main() || (!Markup.sameWords(it.targetFr, it.heardFr) && it !in dropped) }
    }
}
