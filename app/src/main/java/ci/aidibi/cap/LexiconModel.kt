package ci.aidibi.cap

import java.text.Normalizer
import java.time.LocalDate
import java.util.Random

/** The chips of «المفردات». */
enum class LexTab { DUE, LESSON, TALK, REPORT }

/**
 * What the midday listening, the review and the lexicon decide: which sentences to listen to, what a search or a
 * chip shows, which cards to make and review, and whether a repeat was close enough. Pure, tested on the JVM.
 */
object LexiconModel {
    const val LISTEN_SIZE = 12
    /** The ids of single words he added by a long touch: learnt in the review, too short to listen to. */
    const val WORD_PREFIX = "w-"
    private const val NEW_PER_SET = 2
    private const val MAX_MISSES = 2

    private val marks = Regex("[\\p{Mn}\u0640]")
    private val notWord = Regex("[^\\p{L}\\p{Nd}]+")
    private val infinitive = Regex("\\s\\+\\s.*$")

    /** A REPORT or TEST chunk gets its card the first time it is listened to; the others with their lesson or talk. */
    fun entersByListening(c: Chunk): Boolean = c.source == Source.REPORT || c.source == Source.TEST

    /**
     * The sentences of the day, never a template with «…» or " + ": today's lesson, then the cards due (the longest overdue
     * first), then up to two REPORT or TEST chunks not met yet, then other carded chunks, then any other, up to
     * [LISTEN_SIZE]. Within a group the order is shuffled by the date, so the same day gives the same list.
     * [chunks] are those he has been taught ([Curriculum.ready]): fewer than twelve early on, never one too soon.
     */
    fun listenSet(cards: List<Card>, chunks: List<Chunk>, lessonId: Int, date: LocalDate): List<Chunk> {
        val pool = chunks.filter { '…' !in it.fr && " + " !in it.fr && !it.id.startsWith(WORD_PREFIX) } // "PK 12+350" is a whole sentence
            .sortedBy { it.id }
            .distinctBy { it.id }
            .distinctBy { norm(it.fr) }
            .shuffled(Random(date.toEpochDay()))
        val byId = cards.associateBy { it.chunkId }
        val out = LinkedHashSet<Chunk>()
        fun add(more: List<Chunk>) {
            for (c in more) if (out.size < LISTEN_SIZE) out.add(c)
        }
        add(pool.filter { it.lessonId == lessonId })
        add(pool.filter { byId[it.id]?.due?.isAfter(date) == false }.sortedBy { byId.getValue(it.id).due })
        add(pool.filter { entersByListening(it) && it.id !in byId && it !in out }.take(NEW_PER_SET))
        add(pool.filter { it.id in byId })
        add(pool.sortedBy { entersByListening(it) }) // only when nothing else is left do more new ones come in
        return out.toList()
    }

    /**
     * R51: Mon jour's phrases when Claude cannot prepare them: the whole sentences of the lesson (no «…», no
     * " + "), in id order, at most [max]; when the lesson has fewer than 3, its [examples] complete them.
     */
    fun lessonPhrases(chunks: List<Chunk>, lessonId: Int, examples: List<Phrase>, max: Int = 5): List<Phrase> {
        val own = chunks.filter { it.lessonId == lessonId && '…' !in it.fr && " + " !in it.fr }
            .sortedBy { it.id }
            .map { Phrase(it.fr, it.ar) }
        return (if (own.size < 3) own + examples else own).distinctBy { norm(it.fr) }.take(max)
    }

    /** Lower case without French accents, Arabic harakat or tatweel, for search and comparison. */
    fun norm(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase()
            .replace('’', '\'')
            .replace("œ", "oe")
            .trim()

    /** A search looks everywhere, in French and Arabic; without one the chip [tab] decides. */
    fun filter(chunks: List<Chunk>, cards: List<Card>, query: String, tab: LexTab, today: LocalDate): List<Chunk> {
        val q = norm(query)
        if (q.isNotEmpty()) return chunks.filter { q in norm(it.fr) || q in norm(it.ar) }
        return when (tab) {
            LexTab.DUE -> {
                val byId = chunks.associateBy { it.id }
                due(chunks, cards, today, Int.MAX_VALUE).mapNotNull { byId[it.chunkId] }
            }
            LexTab.LESSON -> chunks.filter { it.source == Source.LESSON }
            LexTab.TALK -> chunks.filter { it.source == Source.TALK }
            LexTab.REPORT -> chunks.filter { it.source == Source.REPORT }
        }
    }

    /** The cards to review today, leaving out any whose chunk no longer exists. */
    fun due(chunks: List<Chunk>, cards: List<Card>, today: LocalDate, limit: Int = 12): List<Card> {
        val known = chunks.mapTo(HashSet()) { it.id }
        return Srs.dueToday(cards.filter { it.chunkId in known }, today, limit)
    }

    /** For practice beyond the day's review: the cards he knows least, due or not. */
    fun weakest(chunks: List<Chunk>, cards: List<Card>, limit: Int = 12): List<Card> {
        val known = chunks.mapTo(HashSet()) { it.id }
        return cards.filter { it.chunkId in known }.sortedWith(compareBy<Card>({ it.box }, { it.due }, { it.chunkId })).take(limit)
    }

    /**
     * A fresh card for each of [chunks] that has none (R41), in box 1, due on [Srs.freshDue]: at most
     * [Srs.NEW_PER_DAY] new phrases come due on one day, the rest on the days after (R56).
     */
    fun newCards(chunks: List<Chunk>, cards: List<Card>, today: LocalDate): List<Card> {
        val have = cards.mapTo(HashSet()) { it.chunkId }
        val all = cards.toMutableList()
        val made = ArrayList<Card>()
        for (c in chunks) {
            if (!have.add(c.id)) continue
            val card = Srs.fresh(c.id, Srs.freshDue(all, today))
            all += card
            made += card
        }
        return made
    }

    private fun words(s: String): Set<String> = norm(s).split(notWord).filterTo(HashSet()) { it.isNotEmpty() }

    /** The share (0..1) of the distinct words of [sentence] found in [heard]. */
    fun overlap(sentence: String, heard: String): Double {
        val want = words(sentence)
        if (want.isEmpty()) return 0.0
        val got = words(heard)
        return want.count { it in got }.toDouble() / want.size
    }

    /** A repeat heard by Gemini counts from 60 % of the words. */
    fun shadowed(sentence: String, heard: String): Boolean = overlap(sentence, heard) >= 0.6 - 1e-9

    /**
     * Whether a usable repeat that Gemini can check counts: enough words heard, or he already missed this sentence
     * twice, so that one Gemini keeps mishearing never blocks the step.
     */
    fun counts(overlapOk: Boolean, misses: Int): Boolean = overlapOk || misses >= MAX_MISSES

    /** What the speaker says for a chunk: never «…» nor "+ infinitif" aloud (R30b). */
    fun speech(fr: String): String = fr.replace("…", "").replace(infinitive, "").trim()
}
