package ci.aidibi.cap

import java.time.LocalDate

/**
 * The order of the lessons and what it allows: the grammar comes before the sentences that need it. A lesson is
 * named by its id for ever; its place is [Lesson.pos]. Pure, tested on the JVM.
 */
object Curriculum {
    /** The lessons done on the days of [logs], up to [until] (included) when given. */
    fun done(logs: List<DayLog>, until: LocalDate? = null): Set<Int> =
        logs.filter { StepKind.LESSON.name in it.doneSteps && it.lessonId > 0 && (until == null || !it.date.isAfter(until)) }
            .mapTo(LinkedHashSet()) { it.lessonId }

    /** The first lesson of [order] not done yet, or null when all are. */
    fun next(order: List<Int>, done: Set<Int>): Int? = order.firstOrNull { it !in done }

    /** The lesson done last before [today], or null. */
    fun last(logs: List<DayLog>, today: LocalDate): Int? =
        logs.filter { it.date < today && StepKind.LESSON.name in it.doneSteps && it.lessonId > 0 }.maxByOrNull { it.date }?.lessonId

    /** The lessons done before [today] since the day every lesson of [order] had been done: how far they have come round (R57). */
    fun pastEnd(logs: List<DayLog>, today: LocalDate, order: List<Int>): Int {
        val seen = HashSet<Int>()
        var n = 0
        for (d in logs.filter { it.date < today && StepKind.LESSON.name in it.doneSteps }.sortedBy { it.date }) {
            if (order.isNotEmpty() && seen.containsAll(order)) n++
            seen.add(d.lessonId)
        }
        return n
    }

    /** Whether he has been taught what [c] needs: its own lesson and every lesson it names. His own phrases always are. */
    fun ready(c: Chunk, taught: Set<Int>): Boolean = (c.lessonId == null || c.lessonId in taught) && taught.containsAll(c.rules)
}
