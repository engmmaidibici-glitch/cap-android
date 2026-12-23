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

    /**
     * [latinRuns] with what belongs to each: the hyphen of «-er», the apostrophe of «l'», a number beside it, and the
     * French «?», «!» or «…» after it; and one run where only signs stand between two («ne … pas», «de + le = du»,
     * «être (je suis)»). Kept together they read from the left, as French does, inside an Arabic line.
     */
    fun frenchRuns(s: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (r in latinRuns(s)) {
            var from = r.first
            var to = r.last + 1
            val last = out.lastOrNull()
            BEFORE.find(s.substring(0, from))?.let { from -= it.value.length }
            AFTER.find(s.substring(to))?.let { to += it.value.length }
            from = maxOf(from, last?.let { it.last + 1 } ?: 0)
            if (last != null && SIGNS.matches(s.substring(last.last + 1, from))) {
                val both = s.substring(last.first, to)
                val open = both.count { it == '(' } - both.count { it == ')' }
                if (open == 0) {
                    out[out.size - 1] = last.first until to
                    continue
                }
                if (open == 1 && s.getOrNull(to) == ')') {
                    out[out.size - 1] = last.first..to
                    continue
                }
            }
            out.add(from until to)
        }
        return out
    }

    /** What may stand between two pieces of one French line; an Arabic comma, a colon or a full stop parts them. */
    private val SIGNS = Regex("[ =…/→·+(]*")
    private val BEFORE = Regex("(?:(?<![\\p{L}\\d])-|(?<![\\p{L}\\d+.,])\\d+(?:[+.,]\\d+)* )$")
    private val AFTER = Regex("^['’]?(?: ?\\d+(?:[+.,]\\d+)*)?(?: ?[?!…])?")

    private const val JOIN = " '’-+.,"

    private fun isLatin(c: Char): Boolean =
        c.isLetter() && Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN
}
