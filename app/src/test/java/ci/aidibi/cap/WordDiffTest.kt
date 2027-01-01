package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WordDiffTest {
    private fun wrong(words: List<DiffWord>) = words.filter { !it.same }.map { it.text }

    @Test fun aMissingVerbIsShownInTheRightForm() {
        val (said, right) = WordDiff.of("je besoin du plan", "J'ai besoin du plan.")
        assertEquals(listOf("je"), wrong(said))
        assertEquals(listOf("J'ai"), wrong(right))
        assertEquals(listOf("J'ai", "besoin", "du", "plan."), right.map { it.text }) // written as it is, punctuation kept
    }

    @Test fun aWrongWordIsMarkedOnBothSides() {
        val (said, right) = WordDiff.of("nous monge à midi", "nous avons mangé à midi")
        assertEquals(listOf("monge"), wrong(said))
        assertEquals(listOf("avons", "mangé"), wrong(right))
    }

    @Test fun anExtraWordIsHisMistake() {
        val (said, right) = WordDiff.of("il faut de vérifier le niveau", "il faut vérifier le niveau")
        assertEquals(listOf("de"), wrong(said))
        assertTrue(right.all { it.same })
    }

    @Test fun whatSoundsTheSameIsNotHisMistake() {
        assertFalse(WordDiff.differs("On commence demain", "on commence demain."))
        assertFalse(WordDiff.differs("l’eau", "l'eau"))
        assertFalse(WordDiff.differs("il a fini", "il à fini")) // the transcription chose the spelling, not him
        val (said, right) = WordDiff.of("nous avons terminer le compactage", "Nous avons terminé les compactages.")
        assertTrue(said.all { it.same } && right.all { it.same })
        assertTrue(WordDiff.differs("je besoin", "j'ai besoin"))
    }

    @Test fun nothingSaidIsAllMissing() {
        val (said, right) = WordDiff.of("", "Bonjour monsieur")
        assertTrue(said.isEmpty())
        assertEquals(listOf("Bonjour", "monsieur"), wrong(right))
    }
}
