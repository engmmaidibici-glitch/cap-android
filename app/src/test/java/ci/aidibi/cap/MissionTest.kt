package ci.aidibi.cap

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionTest {
    private val D = LocalDate.of(2026, 12, 22)

    private fun c(id: String, fr: String, lesson: Int?) = Chunk(id, fr, "عربي", Source.LESSON, lesson)

    private val chunks = listOf(
        c("l1-01", "J'ai besoin de …", 1),             // a template
        c("l1-02", "J'ai besoin du planning de la semaine.", 1),
        c("l1-03", "J'ai besoin de deux camions de plus demain.", 1),
        c("l1-04", "J'ai besoin des résultats du labo avant midi.", 1),
        c("l1-05", "avoir besoin de + nom", 1),        // a rule, not a sentence
        c("l1-06", "sans me prévenir", 1),             // a fragment
        c("l2-01", "Tu peux m'appeler ce soir ?", 2),
        c("l9-01", "On est au PK 12+350.", 9),
        c("r-03", "prendre la fuite", null),
        c("x-01", "Je vous rends compte.", null),
    )
    private val lesson1Sentences = setOf("l1-02", "l1-03", "l1-04")

    @Test fun sameDateGivesTheSameChunk() {
        val a = Mission.pick(1, chunks, emptySet(), D)
        assertEquals(a, Mission.pick(1, chunks, emptySet(), D))
        assertEquals(a, Mission.pick(1, chunks.shuffled(Random(7)), emptySet(), D))
        assertEquals(a, Mission.pick(1, chunks.reversed(), emptySet(), D))
    }

    @Test fun picksAWholeSentenceOfTodaysLesson() {
        for (i in 0 until 60) assertTrue(Mission.pick(1, chunks, emptySet(), D.plusDays(i.toLong())).id in lesson1Sentences)
    }

    @Test fun skipsTemplatesRulesAndFragments() {
        val picked = (0 until 60).map { Mission.pick(1, chunks, emptySet(), D.plusDays(it.toLong())).id }.toSet()
        assertTrue("l1-01" !in picked)
        assertTrue("l1-05" !in picked)
        assertTrue("l1-06" !in picked)
        assertEquals(lesson1Sentences, picked)
    }

    @Test fun avoidsChunksUsedBefore() {
        for (i in 0 until 10) assertEquals("l1-04", Mission.pick(1, chunks, setOf("l1-02", "l1-03"), D.plusDays(i.toLong())).id)
    }

    @Test fun fallsBackToTheLessonWhenAllAreUsed() {
        val used = lesson1Sentences + "l2-01"
        for (i in 0 until 10) assertTrue(Mission.pick(1, chunks, used, D.plusDays(i.toLong())).id in lesson1Sentences)
    }

    @Test fun fallsBackToAnySentenceWhenTheLessonHasNone() {
        // Lesson 9's only chunk holds a "+", and lesson 7 has none at all.
        val sentences = lesson1Sentences + setOf("l2-01", "x-01")
        for (lesson in listOf(7, 9)) for (i in 0 until 10) {
            assertTrue(Mission.pick(lesson, chunks, emptySet(), D.plusDays(i.toLong())).id in sentences)
        }
    }

    @Test fun consecutiveDatesSpreadOverTheCandidates() {
        val three = (0 until 3).map { Mission.pick(1, chunks, emptySet(), D.plusDays(it.toLong())).id }
        assertEquals(lesson1Sentences, three.toSet())
        assertNotEquals(three[0], three[1])
    }
}
