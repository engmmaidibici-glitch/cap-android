package ci.aidibi.cap

/** Lesson text helpers. Pure, tested on the JVM. */
object LessonText {
    /**
     * What the template's speaker says (R30b): only whole French, never «…» nor "+ infinitif". A template whose
     * only «…» is at the very end and that has no "+" is said without that «…» («J'ai besoin de …» → «J'ai besoin
     * de»). In every other case (a «…» in the middle, more than one, none, or a "+") the first example is said.
     */
    fun templateSpeech(l: Lesson): String {
        val t = l.templateFr.trim()
        val blankAtEndOnly = '+' !in t && t.count { it == '…' } == 1 && t.endsWith('…')
        return if (blankAtEndOnly) t.removeSuffix("…").trim() else l.examples.firstOrNull()?.fr ?: ""
    }

    /**
     * The French inside Arabic text, such as «de + le» in «ومعها: de + le تصبح du.», so it can be set in
     * Inter. A run starts and ends on a Latin letter and may hold spaces, apostrophes, hyphens, "+",
     * dots, commas and digits between them.
     */
    fun latinRuns(s: String): List<IntRange> {
        val runs = ArrayList<IntRange>()
        var i = 0
        while (i < s.length) {
            if (!isLatin(s[i])) {
                i++
                continue
            }
            var end = i
            var j = i + 1
            while (j < s.length && (isLatin(s[j]) || s[j].isDigit() || s[j] in JOIN)) {
                if (isLatin(s[j])) end = j
                j++
            }
            runs.add(i..end)
            i = end + 1
        }
        return runs
    }

    private const val JOIN = " '’-+.,"

    private fun isLatin(c: Char): Boolean =
        c.isLetter() && Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN
}
