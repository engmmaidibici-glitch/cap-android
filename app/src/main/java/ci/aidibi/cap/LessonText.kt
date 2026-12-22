package ci.aidibi.cap

/** Lesson text helpers. Pure, tested on the JVM. */
object LessonText {
    /**
     * What the template's speaker says (R30): never «…» nor "+ infinitif". A template with "+" is a rule,
     * so its first example is said instead. Otherwise the template without its blanks; an hour mark that
     * belongs to a blank («… h») and the separators « / » and « · » are not read either.
     */
    fun templateSpeech(l: Lesson): String {
        if ('+' in l.templateFr) return l.examples.firstOrNull()?.fr ?: ""
        return l.templateFr
            .replace(Regex("…\\s*h\\b"), "…")
            .replace("…", " ")
            .replace(Regex("\\s*[/·]\\s*"), ", ")
            .replace(Regex("\\s+"), " ")
            .replace(Regex(" ([,.])"), "$1")
            .trim(' ', ',')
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
