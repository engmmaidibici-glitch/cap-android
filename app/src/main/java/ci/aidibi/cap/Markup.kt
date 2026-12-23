package ci.aidibi.cap

/**
 * What a piece of a French sentence does. Each has one colour, the same on every screen: who acts, the verb, the
 * small words (le, de, à, mon…), the thing and what it is like, time and place, and the key words that turn a
 * sentence (negation, question, link).
 */
enum class Role(val code: String) { WHO("w"), VERB("v"), SMALL("s"), THING("t"), TIME("q"), KEY("k") }

/** The time a sentence speaks of, said beside its breakdown. */
enum class Tense(val code: String) {
    PRESENT("P"), PAST("H"), FUTURE("F"), ORDER("I"), POLITE("C");

    companion object {
        fun of(code: String?): Tense? = values().firstOrNull { it.code == code }
    }
}

/** A piece of a sentence with what it means there, in Arabic («du» is «إلى الـ» in one sentence and «من الـ» in another). */
data class Part(val fr: String, val role: Role, val ar: String)

/** A [part] and where it stands in the plain sentence. */
data class Placed(val part: Part, val start: Int, val end: Int)

/** A plain French sentence and its pieces in order; what is between them is spaces and punctuation. */
data class Marked(val fr: String, val parts: List<Placed>)

/** A sentence, its meaning, its time, and its pieces. */
data class Line(val marked: Marked, val ar: String, val tense: Tense? = null) {
    val fr: String get() = marked.fr
    val phrase: Phrase get() = Phrase(fr, ar)
}

/**
 * Why a sentence is built as it is («لماذا هكذا؟»): its coloured pieces, its time, the lessons that explain it,
 * and one more line in Arabic when there is something to add ("" when not).
 */
data class Breakdown(val marked: Marked, val ar: String, val tense: Tense?, val lessonIds: List<Int>, val noteAr: String = "")

/**
 * Marked French, as the shipped content writes it: «[J'|w|أنا][ai besoin|v|عندي حاجة] [du|s|de + le] …». Each piece
 * is [French|role|Arabic]; the rest is kept as it is. Pure, tested on the JVM.
 */
object Markup {
    private val piece = Regex("\\[([^\\]|\\[]*)\\|([a-z])\\|([^\\]|\\[]*)\\]")

    /** Throws on a broken mark or an unknown role, so broken content fails the tests. Text without marks has no pieces. */
    fun parse(s: String): Marked {
        val plain = StringBuilder()
        val parts = ArrayList<Placed>()
        var at = 0
        for (m in piece.findAll(s)) {
            plain.append(s, at, m.range.first)
            val (fr, code, ar) = m.destructured
            val role = requireNotNull(Role.values().firstOrNull { it.code == code }) { "unknown role «$code» in: $s" }
            require(fr.isNotBlank()) { "empty piece in: $s" }
            val start = plain.length
            plain.append(fr)
            parts.add(Placed(Part(fr, role, ar.trim()), start, plain.length))
            at = m.range.last + 1
        }
        plain.append(s, at, s.length)
        val text = plain.toString()
        require(text.none { it == '[' || it == ']' || it == '|' }) { "broken mark in: $s" }
        return Marked(text, parts)
    }

    /**
     * The pieces Claude gave for [fr], put back in their places: each is looked for after the one before it, and
     * one that is not in the sentence is left out. Null when too little of the sentence is covered to be of use.
     */
    fun place(fr: String, parts: List<Part>): Marked? {
        val low = straight(fr)
        val out = ArrayList<Placed>()
        var from = 0
        for (p in parts) {
            val text = p.fr.trim()
            if (text.isEmpty() || p.ar.isBlank()) continue
            val at = low.indexOf(straight(text), from)
            if (at < 0) continue
            out.add(Placed(p.copy(fr = fr.substring(at, at + text.length), ar = p.ar.trim()), at, at + text.length))
            from = at + text.length
        }
        val letters = fr.count { it.isLetterOrDigit() }
        val covered = out.sumOf { o -> o.part.fr.count { it.isLetterOrDigit() } }
        return if (letters == 0 || covered * 2 < letters) null else Marked(fr, out)
    }

    /** Same length as [s], so that places found in it hold in [s]. */
    private fun straight(s: String): String = buildString { for (c in s) append(if (c == '’') '\'' else c.lowercaseChar()) }

    /** The piece at [index] of the plain sentence, or the nearest one when a space or a comma was touched. */
    fun at(m: Marked, index: Int): Placed? =
        m.parts.firstOrNull { index >= it.start && index < it.end }
            ?: m.parts.minByOrNull { if (index < it.start) it.start - index else index - it.end + 1 }
                ?.takeIf { (if (index < it.start) it.start - index else index - it.end + 1) <= NEAR }

    /** What identifies a sentence whatever its accents, capitals and kind of apostrophe. */
    fun key(fr: String): String = LexiconModel.norm(fr).replace(Regex("\\s+"), " ")

    /** Two sentences said the same: the words in order, without punctuation or capitals (accents count). */
    fun sameWords(a: String, b: String): Boolean = spoken(a) == spoken(b)

    private fun spoken(s: String): String = straight(s).replace(Regex("[\\p{P}\\p{S}\\s]+"), " ").trim()

    /**
     * The sentence of a longer text that holds [index]: from after the last «. ! ? …» before it to the next one,
     * so that a word touched in the evening story is explained with its own sentence only.
     */
    fun sentenceAt(text: String, index: Int): IntRange {
        if (text.isEmpty()) return IntRange.EMPTY
        val i = index.coerceIn(0, text.length - 1)
        fun ends(at: Int) = text[at] in ".!?…\n" && (at + 1 >= text.length || text[at + 1].isWhitespace())
        var from = i
        while (from > 0 && !ends(from - 1)) from--
        var to = i
        while (to < text.length - 1 && !ends(to)) to++
        while (from < to && text[from].isWhitespace()) from++
        while (to > from && text[to].isWhitespace()) to--
        return from..to
    }

    private const val NEAR = 2
}
