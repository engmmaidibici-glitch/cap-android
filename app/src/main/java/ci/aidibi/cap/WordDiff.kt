package ci.aidibi.cap

/** One word of a sentence, as it was written, and whether it is shared with the other sentence. */
data class DiffWord(val text: String, val same: Boolean)

/**
 * R65: where the mistake is. What he said and the right form, word by word: the words kept in both (the longest
 * common run, in order) are plain; in what he said the others are his mistakes (wrong or extra), in the right form
 * they are what was missing or should replace them. What he said is a transcription of speech, so words are
 * compared by their sound ([ReadCheck.key]): «terminer» for «terminé», «a» for «à», «le» for «les» are not his
 * mistakes. Pure, tested on the JVM.
 */
object WordDiff {
    fun of(said: String, right: String): Pair<List<DiffWord>, List<DiffWord>> {
        val a = split(said)
        val b = split(right)
        val ka = a.map { key(it) }
        val kb = b.map { key(it) }
        // Longest common subsequence, filled from the end so that the walk below goes forward.
        val n = ka.size
        val m = kb.size
        val len = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            len[i][j] = if (ka[i] == kb[j]) len[i + 1][j + 1] + 1 else maxOf(len[i + 1][j], len[i][j + 1])
        }
        val sameA = BooleanArray(n)
        val sameB = BooleanArray(m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                ka[i] == kb[j] -> { sameA[i] = true; sameB[j] = true; i++; j++ }
                len[i + 1][j] >= len[i][j + 1] -> i++
                else -> j++
            }
        }
        return a.mapIndexed { k, w -> DiffWord(w, sameA[k]) } to b.mapIndexed { k, w -> DiffWord(w, sameB[k]) }
    }

    /** Whether the two differ at all, word for word. */
    fun differs(said: String, right: String): Boolean = split(said).map { key(it) } != split(right).map { key(it) }

    private fun split(s: String): List<String> = s.trim().split(Regex("\\s+")).filter { key(it).isNotEmpty() }

    /** The sounds of a written word; «j'ai» gives the sounds of «j» and «ai» together. */
    private fun key(w: String): String = ReadCheck.words(w).joinToString("") { ReadCheck.key(it) }
}
