package ci.aidibi.cap

/** What to listen to while falling asleep: today's lesson with today's own phrases, or the last lessons taken. */
enum class NightPick { TODAY, ALL }

/**
 * The words of «قبل النوم»: lessons already taken, told slowly in Arabic, each French sentence twice, then again
 * from the start. Only a review: nothing new is met there. Pure, tested on the JVM.
 */
object NightPlan {
    val MINUTES = listOf(15, 30, 45, 60)
    /** Silence between two pieces, and before the whole starts again. */
    const val PAUSE_MS = 2_500
    const val LOOP_PAUSE_MS = 5_000
    /** The sound fades over the last minute. */
    const val FADE_MS = 60_000L
    /** Lessons in [NightPick.ALL], the newest first. */
    const val LAST_LESSONS = 5
    /** One recording holds about this many letters: few requests, and a cut network loses little. */
    private const val PIECE = 380
    private const val MAX_ROWS = 8

    /** The lessons to tell: [taken] in the order they were taken. */
    fun lessons(taken: List<Int>, pick: NightPick): List<Int> {
        val newest = taken.reversed().distinct()
        return if (pick == NightPick.TODAY) newest.take(1) else newest.take(LAST_LESSONS)
    }

    /** The texts to record, each whole sentences only. */
    fun pieces(lessons: List<Lesson>, phrases: List<Phrase>): List<String> =
        lessons.flatMap { gather(told(it)) } + gather(phrases.map { twice(it.ar, it.fr) })

    private fun told(l: Lesson): List<String> {
        val out = ArrayList<String>()
        out += stop(l.titleAr)
        out += l.introAr
        for (b in l.blocks) when (b) {
            is Block.Say -> out += b.ar
            is Block.Show -> out += twice(b.line.ar, b.line.fr)
            is Block.Sum -> if (!b.result.ar.startsWith("(")) out += twice(b.result.ar, b.result.fr)
            is Block.Rows -> for (r in b.lines.take(MAX_ROWS)) out += stop(LexiconModel.speech(r.fr)) + "\n" + stop(r.ar)
        }
        for (e in l.examples) out += twice(e.ar, e.fr)
        out += Txt.IN_SHORT + ": " + l.shortAr
        out += twice(l.tryPromptAr.substringAfter(": "), l.tryExpectedFr)
        return out
    }

    private fun twice(ar: String, fr: String): String {
        val said = stop(LexiconModel.speech(fr))
        return stop(ar) + "\n" + said + "\n" + said
    }

    /** A full stop at the end, so the voice comes to rest. */
    private fun stop(s: String): String = s.trim().let { if (it.isEmpty() || it.last() in ".!?؟…") it else "$it." }

    /** Joins the lines into pieces of about [PIECE] letters. */
    private fun gather(lines: List<String>): List<String> {
        val out = ArrayList<String>()
        val now = StringBuilder()
        for (l in lines.filter { it.isNotBlank() }) {
            if (now.isNotEmpty() && now.length + l.length > PIECE) {
                out += now.toString()
                now.clear()
            }
            if (now.isNotEmpty()) now.append("\n\n")
            now.append(l)
        }
        if (now.isNotEmpty()) out += now.toString()
        return out
    }

    /** How loud the sound is [leftMs] before the end: whole, then fading to nothing. */
    fun volume(leftMs: Long): Float = (leftMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
}
