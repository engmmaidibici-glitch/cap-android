package ci.aidibi.cap

import java.text.Normalizer
import java.util.Locale

/**
 * R64: whether Gemini's voice said the text, judged from what Gemini's ears heard of the recording. Words are
 * compared by their sound: case, accents, punctuation and silent endings do not count, so that «parlé» heard as
 * «parler» is not taken for a misreading; a word left out, added or replaced is. Pure, tested on the JVM.
 */
object ReadCheck {
    /** Words of a long text (a story) for which one word may differ: the ears can slip too. */
    const val WORDS_PER_SLIP = 20

    /**
     * A sentence must be heard word for word; a long text may differ by one word in [WORDS_PER_SLIP], no more, so
     * that a sentence left out is still caught. A text with figures is not checked: «20» may be heard as «vingt».
     */
    fun matches(text: String, heard: String): Boolean {
        if (!checkable(text) || heard.any { it.isDigit() }) return true // «deux camions» may be heard as «2 camions»
        val said = keys(text)
        if (said.isEmpty()) return false
        val got = keys(heard)
        // «aujourd'hui» heard as «aujourdhui», «c'est» as «cest»: the same letters, cut otherwise.
        if (words(text).joinToString("") == words(heard).joinToString("")) return true
        return distance(said, got) <= said.size / WORDS_PER_SLIP
    }

    /** Whether a text can be checked at all: not with figures in it. */
    fun checkable(text: String): Boolean = text.none { it.isDigit() }

    /** Words to add, remove or replace to go from [a] to [b]. */
    fun distance(a: List<String>, b: List<String>): Int {
        var prev = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val cur = IntArray(b.size + 1)
            cur[0] = i
            for (j in 1..b.size) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.size]
    }

    fun keys(s: String): List<String> = words(s).map { key(it) }

    /** Lower case, without accents, split on anything that is not a letter or a figure («l'eau» gives «l», «eau»). */
    fun words(s: String): List<String> =
        Normalizer.normalize(s.lowercase(Locale.FRENCH), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace("œ", "oe").replace("æ", "ae")
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }

    private val SILENT_END = Regex("(ent|es|er|ez|et|ai|s|x|t|d|e)$")

    /** The word without what is usually not heard at its end, taken off at most twice; «e» when nothing is left. */
    fun key(word: String): String {
        var k = word
        repeat(2) { k = k.replace(SILENT_END, "") }
        return k.ifEmpty { "e" }
    }
}
