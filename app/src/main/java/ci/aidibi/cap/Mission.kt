package ci.aidibi.cap

import java.time.LocalDate

/** The sentence of the day to use with a real person at work. Pure, tested on the JVM. */
object Mission {
    /**
     * A chunk of today's lesson not used before; else any of that lesson; else any sentence. The same
     * date and inputs always give the same chunk, and following days go round the candidates in id order.
     * [chunks] must not be empty.
     */
    fun pick(lessonId: Int, chunks: List<Chunk>, usedBefore: Set<String>, date: LocalDate): Chunk {
        require(chunks.isNotEmpty()) { "no chunk to pick a mission from" }
        val sentences = chunks.filter { isSentence(it.fr) }
        val ofLesson = sentences.filter { it.lessonId == lessonId }
        val candidates = ofLesson.filter { it.id !in usedBefore }
            .ifEmpty { ofLesson }
            .ifEmpty { sentences }
            .ifEmpty { chunks }
            .sortedBy { it.id }
        return candidates[Math.floorMod(date.toEpochDay(), candidates.size.toLong()).toInt()]
    }

    /**
     * Something to say as it is: no blank to fill («…»), no rule ("+ infinitif"), and a whole sentence
     * starting with a capital, not a fragment such as «sans me prévenir».
     */
    fun isSentence(fr: String): Boolean {
        val s = fr.trim()
        return s.isNotEmpty() && s[0].isUpperCase() && '…' !in s && '+' !in s
    }
}
