package ci.aidibi.cap

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LexiconModelTest {
    private val today = LocalDate.of(2026, 12, 22)

    private fun chunk(id: String, fr: String = "phrase $id", ar: String = "جملة", source: Source = Source.LESSON, lesson: Int? = null) =
        Chunk(id, fr, ar, source, lesson)

    private val lesson3 = (1..5).map { chunk("l3-$it", lesson = 3) }
    private val other = (1..20).map { chunk("o-$it", lesson = 9) }
    private val reports = (1..6).map { chunk("r-$it", source = Source.REPORT) } +
        (1..3).map { chunk("t-$it", source = Source.TEST, lesson = 1) }
    private val blanks = listOf(
        chunk("b-1", "J'ai besoin de …", lesson = 3),
        chunk("b-2", "avant de + infinitif", lesson = 3),
    )
    private val all = blanks + other + reports + lesson3

    private fun set(cards: List<Card> = emptyList(), chunks: List<Chunk> = all, date: LocalDate = today) =
        LexiconModel.listenSet(cards, chunks, 3, date)

    // Mon jour without Claude (R51)

    @Test fun lessonPhrasesAreItsWholeSentencesInIdOrder() {
        val more = (6..7).map { chunk("l3-$it", lesson = 3) }
        val p = LexiconModel.lessonPhrases(all.reversed() + more, 3, emptyList())
        assertEquals(listOf("l3-1", "l3-2", "l3-3", "l3-4", "l3-5").map { "phrase $it" }, p.map { it.fr }) // at most 5, no «…» or " + "
        assertEquals(p, LexiconModel.lessonPhrases(all + more, 3, emptyList()))
    }

    @Test fun aShortLessonIsCompletedByItsExamples() {
        val ex = listOf(Phrase("Exemple un.", "مثال"), Phrase("Exemple deux.", "مثال"))
        val p = LexiconModel.lessonPhrases(blanks + chunk("l3-1", lesson = 3), 3, ex)
        assertEquals(listOf("phrase l3-1", "Exemple un.", "Exemple deux."), p.map { it.fr })
        assertTrue(LexiconModel.lessonPhrases(blanks, 4, emptyList()).isEmpty())
    }

    // the listen set

    @Test fun listenSetHasTwelveWithTodaysLessonFirst() {
        val s = set()
        assertEquals(12, s.size)
        assertEquals(lesson3.map { it.id }.toSet(), s.take(5).map { it.id }.toSet())
    }

    @Test fun listenSetIsTheSameForTheSameDateWhateverTheInputOrder() {
        assertEquals(set(), set())
        assertEquals(set(), set(chunks = all.reversed()))
        assertFalse(set() == set(date = today.plusDays(1)))
    }

    @Test fun listenSetSkipsBlanksAndDuplicates() {
        val s = set(chunks = all + lesson3 + chunk("copy", "phrase l3-1", lesson = 3))
        assertTrue(s.none { '…' in it.fr || " + " in it.fr })
        assertEquals(12, s.map { it.id }.toSet().size)
        assertEquals(12, s.map { it.fr }.toSet().size)
    }

    @Test fun listenSetKeepsPointKilometresButNotInfinitiveTemplates() {
        val pk = chunk("pk", "On est au PK 12+350.", lesson = 3)
        val s = set(chunks = all + pk).map { it.id }
        assertTrue("pk" in s)
        assertFalse("b-2" in s)
    }

    @Test fun listenSetTakesDueCardsOldestFirstThenTwoNewReportsThenOtherCards() {
        val cards = listOf(
            Card("o-2", 1, today),
            Card("o-1", 1, today.minusDays(3)),
            Card("o-3", 3, today.plusDays(2)),
            Card("gone", 1, today),
        )
        val s = set(cards).map { it.id }
        assertEquals(listOf("o-1", "o-2"), s.subList(5, 7))
        val new = reports.map { it.id }.toSet()
        assertTrue(s.subList(7, 9).all { it in new })
        assertEquals("o-3", s[9])
        assertEquals(2, s.count { it in new })
    }

    @Test fun listenSetIsShortOnlyWhenTheBundleIs() {
        assertEquals(9, set(chunks = reports).size)
        assertEquals(0, set(chunks = blanks).size)
    }

    /** Day by day through the shipped lessons, as he will take them: never a sentence too soon, always enough of them. */
    @Test fun listenSetFromTheShippedContentWaitsForItsGrammar() {
        fun read(name: String) = File("src/main/assets/content/$name").readText()
        val b = Content.parse(read("lessons.json"), read("chunks.json"), read("scenarios.json"))
        val taught = mutableSetOf(1) // his first day
        for (id in b.order.filter { it != 1 }) {
            taught += id
            val ready = b.chunks.filter { Curriculum.ready(it, taught) }
            val s = LexiconModel.listenSet(emptyList(), ready, id, today)
            assertEquals("lesson $id", 12, s.size)
            assertEquals("lesson $id", id, s.first().lessonId)
            assertTrue("lesson $id", s.all { c -> (c.lessonId == null || c.lessonId in taught) && taught.containsAll(c.rules) })
        }
        assertEquals(b.chunks.size, b.chunks.count { Curriculum.ready(it, taught) }) // nothing waits for ever
    }

    @Test fun aWordAddedByTouchIsReviewedButNotListenedTo() {
        val w = chunk("w-camion", "le camion", source = Source.TALK)
        assertFalse(w in set(chunks = all + w))
        assertEquals(listOf("w-camion"), LexiconModel.due(listOf(w), listOf(Card("w-camion", 1, today)), today).map { it.chunkId })
    }

    @Test fun beyondTheReviewTheWeakestCardsAreFirst() {
        val cards = listOf(Card("o-1", 3, today), Card("o-2", 1, today.plusDays(4)), Card("o-3", 1, today), Card("gone", 1, today))
        assertEquals(listOf("o-3", "o-2", "o-1"), LexiconModel.weakest(all, cards).map { it.chunkId })
    }

    // search and filters

    private val words = listOf(
        chunk("a", "les levés", "أعمال المساحة"),
        chunk("b", "Le Chauffeur est là.", "السَّائِقُ هنا", Source.TALK),
        chunk("c", "prendre la fuite", "هــرب", Source.REPORT),
        chunk("d", "sans me prévenir", "من دون أن تُعلمني", Source.TEST),
    )

    private fun ids(query: String, tab: LexTab = LexTab.LESSON, cards: List<Card> = emptyList()) =
        LexiconModel.filter(words, cards, query, tab, today).map { it.id }

    @Test fun searchIgnoresAccentsAndCase() {
        assertEquals(listOf("a"), ids("levés"))
        assertEquals(listOf("a"), ids("leves"))
        assertEquals(listOf("a"), ids("LEVÉS "))
        assertEquals(listOf("b"), ids("chauffeur est la"))
        assertEquals(emptyList<String>(), ids("zzz"))
    }

    @Test fun searchIgnoresTashkeelAndTatweel() {
        assertEquals(listOf("b"), ids("السائق"))
        assertEquals(listOf("c"), ids("هرب"))
        assertEquals(listOf("d"), ids("تعلمني"))
        assertEquals(listOf("d"), ids("تُعْلِمُني"))
    }

    @Test fun searchLooksAtEveryChunkWhateverTheTab() {
        assertEquals(listOf("c"), ids("fuite", LexTab.DUE))
    }

    @Test fun dueTabListsOnlyCardsDueTodayOldestFirst() {
        val cards = listOf(Card("a", 2, today), Card("b", 2, today.plusDays(1)), Card("c", 1, today.minusDays(2)))
        assertEquals(listOf("c", "a"), ids("", LexTab.DUE, cards))
        assertEquals(listOf("c", "a"), ids("  ", LexTab.DUE, cards))
    }

    @Test fun sourceTabs() {
        assertEquals(listOf("a"), ids("", LexTab.LESSON))
        assertEquals(listOf("b"), ids("", LexTab.TALK))
        assertEquals(listOf("c"), ids("", LexTab.REPORT))
    }

    // review

    @Test fun reviewCardsAreTheDueOnesThatStillHaveAChunk() {
        val cards = listOf(Card("gone", 1, today.minusDays(9)), Card("a", 1, today), Card("b", 1, today.plusDays(1)))
        assertEquals(listOf("a"), LexiconModel.due(words, cards, today).map { it.chunkId })
        val many = other.map { Card(it.id, 1, today) }
        assertEquals(12, LexiconModel.due(other, many, today).size)
    }

    @Test fun newCardsComeAtMostSixADay() {
        val made = LexiconModel.newCards(other.take(8), listOf(Card("x", 1, today)), today)
        assertEquals(8, made.size)
        assertEquals(List(5) { today } + List(3) { today.plusDays(1) }, made.map { it.due }) // one box-1 card was already due today
        assertTrue(made.all { it.box == 1 })
    }

    @Test fun newCardsOnlyForChunksWithoutOne() {
        val new = LexiconModel.newCards(words, listOf(Card("a", 4, today.plusDays(8))), today)
        assertEquals(listOf("b", "c", "d").map { Srs.fresh(it, today) }, new)
    }

    // the shadow check

    @Test fun aRepeatNeedsSixtyPercentOfTheWords() {
        val s = "Le camion est en panne." // 5 words
        assertTrue(LexiconModel.shadowed(s, "le camion est"))      // 3 of 5: 60 %
        assertFalse(LexiconModel.shadowed(s, "le camion"))         // 2 of 5
        assertFalse(LexiconModel.shadowed(s, ""))
        assertFalse(LexiconModel.shadowed("…", "bonjour"))
    }

    @Test fun overlapCountsDistinctWordsWithoutAccentsOrPunctuation() {
        assertEquals(1.0, LexiconModel.overlap("J’ai vérifié, j'ai vérifié !", "j'ai verifie"), 0.001)
        assertEquals(0.5, LexiconModel.overlap("Oui oui non.", "OUI oui oui"), 0.001)
    }

    @Test fun aSentenceMissedTwiceCountsAtTheNextRepeat() {
        assertTrue(LexiconModel.counts(true, 0))
        assertFalse(LexiconModel.counts(false, 0))
        assertFalse(LexiconModel.counts(false, 1))
        assertTrue(LexiconModel.counts(false, 2))
    }

    // what the speaker says

    @Test fun speechNeverSaysTheBlank() {
        assertEquals("J'ai besoin de", LexiconModel.speech("J'ai besoin de …"))
        assertEquals("avant de", LexiconModel.speech("avant de + infinitif"))
        assertEquals("On est au PK 12+350.", LexiconModel.speech("On est au PK 12+350."))
    }
}
