package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadCheckTest {
    @Test fun theSameSentenceHeardBackMatches() {
        assertTrue(ReadCheck.matches("J'ai besoin du plan de l'ouvrage.", "j'ai besoin du plan de l'ouvrage"))
    }

    @Test fun caseAccentsPunctuationAndSilentEndingsDoNotCount() {
        assertTrue(ReadCheck.matches("Nous avons terminé le compactage.", "nous avons terminer le compactage"))
        assertTrue(ReadCheck.matches("Les résultats sont arrivés ?", "les resultat sont arrive"))
        assertTrue(ReadCheck.matches("L’eau stagne au PK.", "l'eau stagne au pk"))
    }

    @Test fun aWordLeftOutAddedOrReplacedIsAMisreading() {
        assertFalse(ReadCheck.matches("Le camion arrive demain matin.", "le camion arrive demain"))
        assertFalse(ReadCheck.matches("Le camion arrive demain.", "le gros camion arrive demain"))
        assertFalse(ReadCheck.matches("Le camion arrive demain.", "le chantier arrive demain"))
        assertFalse(ReadCheck.matches("Bonjour.", ""))
    }

    @Test fun figuresAreNotChecked() {
        assertTrue(ReadCheck.matches("Tous les 20 mètres.", "tous les vingt mètres"))
        assertTrue(ReadCheck.matches("Deux camions arrivent.", "2 camions arrivent")) // heard as a figure
        assertFalse(ReadCheck.checkable("Au PK 12."))
        assertTrue(ReadCheck.checkable("Au point kilométrique douze."))
    }

    @Test fun theSameLettersCutOtherwiseMatch() {
        assertTrue(ReadCheck.matches("Aujourd'hui, c'est fini.", "aujourdhui cest fini"))
    }

    @Test fun aLongTextMayDifferByOneWordInTwenty() {
        val words = ReadCheck.words("La couche de base est posée sur toute la largeur de la chaussée et le compactage se fait demain matin avant la pluie qui arrive")
        assertEquals(25, words.size)
        val long = words.joinToString(" ")
        assertTrue(ReadCheck.matches(long, long.replace("pluie", "pluis")))
        assertTrue(ReadCheck.matches(long, long.replace("largeur", "longueur"))) // one word in 25
        assertFalse(ReadCheck.matches(long, long.replace("largeur", "longueur").replace("chaussee", "route")))
        assertFalse(ReadCheck.matches(long, long.substringBefore(" et le compactage"))) // a part left out
    }

    @Test fun distanceCountsWords() {
        assertEquals(0, ReadCheck.distance(listOf("a", "b"), listOf("a", "b")))
        assertEquals(1, ReadCheck.distance(listOf("a", "b", "c"), listOf("a", "c")))
        assertEquals(2, ReadCheck.distance(listOf("a", "b"), listOf("c", "d")))
    }

    @Test fun keysDropSilentEndings() {
        assertEquals(ReadCheck.key("parle"), ReadCheck.key("parlent"))
        assertEquals(ReadCheck.key("parle"), ReadCheck.key("parler"))
        assertEquals(ReadCheck.key("parle"), ReadCheck.key("parlez"))
        assertEquals("e", ReadCheck.key("et"))
    }
}
