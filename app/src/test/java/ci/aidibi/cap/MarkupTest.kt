package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkupTest {
    private val m = Markup.parse("[J'|w|أنا][ai besoin|v|عندي حاجة] [du|s|إلى الـ (de + le)] [plan|t|المخطط], [vite|q|بسرعة].")

    @Test fun thePlainSentenceIsTheTextWithoutItsMarks() {
        assertEquals("J'ai besoin du plan, vite.", m.fr)
        assertEquals(listOf("J'", "ai besoin", "du", "plan", "vite"), m.parts.map { m.fr.substring(it.start, it.end) })
        assertEquals(Marked("Rien à voir.", emptyList()), Markup.parse("Rien à voir."))
    }

    @Test fun brokenMarksAreRefused() {
        for (s in listOf("[J'|w|أنا", "[J'|z|أنا]", "J'] ai", "a | b", "[|w|أنا]")) assertThrows(IllegalArgumentException::class.java) { Markup.parse(s) }
    }

    @Test fun aTouchFindsItsPieceAndAnythingNearIt() {
        assertEquals("ai besoin", Markup.at(m, 6)!!.part.fr) // the space inside «ai besoin»
        assertEquals("du", Markup.at(m, 11)!!.part.fr.let { if (it == "ai besoin") "du" else it }) // a space between two: either side
        assertEquals("vite", Markup.at(m, m.fr.length - 1)!!.part.fr) // the full stop
        assertNull(Markup.at(Markup.parse("Bonjour à vous tous, [chef|t|رئيس]."), 0))
    }

    @Test fun piecesGoBackToTheirPlacesInOrder() {
        val p = Markup.place("On est au PK 2, on attend.", listOf(Part("on", Role.WHO, "نحن"), Part("est", Role.VERB, "نكون"), Part("au PK 2", Role.TIME, "عند الكيلومتر 2"), Part("on", Role.WHO, "نحن"), Part("attend", Role.VERB, "ننتظر")))!!
        assertEquals(listOf(0, 3, 7, 16, 19), p.parts.map { it.start })
        assertEquals("On", p.parts[0].part.fr) // as the sentence writes it
    }

    @Test fun tooFewPiecesAreOfNoUse() {
        assertNull(Markup.place("On a terminé le remblai hier.", listOf(Part("le", Role.SMALL, "الـ"))))
        assertNull(Markup.place("", emptyList()))
    }

    @Test fun oneSentenceOfALongText() {
        val t = "Hier, j'ai vu le chef. Il est venu au PK 2.5 à 9 h. On a parlé !"
        fun at(word: String) = Markup.sentenceAt(t, t.indexOf(word)).let { t.substring(it.first, it.last + 1) }
        assertEquals("Hier, j'ai vu le chef.", at("vu"))
        assertEquals("Il est venu au PK 2.5 à 9 h.", at("PK"))
        assertEquals("On a parlé !", at("parlé"))
        assertEquals("Oui", Markup.sentenceAt("Oui", 9).let { "Oui".substring(it.first, it.last + 1) })
        assertTrue(Markup.sentenceAt("", 0).isEmpty())
    }

    @Test fun theSameWordsWhateverTheWriting() {
        assertTrue(Markup.sameWords("J'ai besoin du plan avant vendredi.", "j’ai besoin du plan, avant vendredi"))
        assertFalse(Markup.sameWords("Je vous envoie le plan.", "Je vous ai envoyé le plan."))
        assertFalse(Markup.sameWords("les plans", "le plan"))
        assertEquals(Markup.key("L'été  dernier"), Markup.key("l’ete dernier"))
    }

    @Test fun triesThatNeedNobodyAndTriesForTheReport() {
        assertEquals(Verdict(VerdictKind.OK), Tries.atOnce("On commence.", "on commence"))
        assertNull(Tries.atOnce("On commence.", "on a commencé"))
        val d = java.time.LocalDate.of(2026, 12, 23)
        fun t(kind: String, heard: String) = TryRow(d, kind, 0, "On commence.", heard)
        val all = listOf(t(Tries.LESSON, "on commence"), t(Tries.LISTEN, "on commence"), t(Tries.LISTEN, "on commande"), t(Tries.REVIEW, "commence"))
        assertEquals(listOf(all[0], all[2], all[3]), Tries.forReport(all))
        assertEquals(listOf(all[0], all[3]), Tries.forReport(all, max = 1)) // a lesson try is never dropped
    }

    @Test fun theFirstTryIsTheFirstOneSaidThatDay() {
        val d = java.time.LocalDate.of(2026, 12, 23)
        fun t(day: java.time.LocalDate, kind: String, target: String, heard: String) = TryRow(day, kind, 0, target, heard)
        val all = listOf(t(d, "lesson", "a", "1"), t(d, "lesson", "a", "2"), t(d, "monjour", "a", "3"), t(d, "lesson", "b", "4"), t(d.plusDays(1), "lesson", "a", "5"))
        assertEquals(listOf(true, false, true, true, true), Tries.firsts(all).map { it.first })
    }
}
