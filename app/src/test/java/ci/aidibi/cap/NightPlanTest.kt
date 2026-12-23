package ci.aidibi.cap

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NightPlanTest {
    private fun read(name: String) = File("src/main/assets/content/$name").readText()
    private val b = Content.parse(read("lessons.json"), read("chunks.json"), read("scenarios.json"))

    @Test fun tonightIsTheLessonTakenLast() {
        val taken = listOf(1, 101, 102, 103, 104, 105, 102)
        assertEquals(listOf(102), NightPlan.lessons(taken, NightPick.TODAY))
        assertEquals(listOf(102, 105, 104, 103, 101), NightPlan.lessons(taken, NightPick.ALL))
        assertEquals(emptyList<Int>(), NightPlan.lessons(emptyList(), NightPick.ALL))
    }

    @Test fun everyLessonIsToldInAFewPiecesWithItsExamplesTwice() {
        for (l in b.lessons) {
            val p = NightPlan.pieces(listOf(l), emptyList())
            assertTrue("lesson ${l.id}: ${p.size}", p.size in 2..14)
            assertTrue("lesson ${l.id}: ${p.maxOf { it.length }}", p.all { it.length <= 700 })
            val all = p.joinToString("\n")
            for (e in l.examples) assertTrue("lesson ${l.id}", all.split("\n").count { it == e.fr } >= 2)
            assertFalse("lesson ${l.id}", all.contains("+ infinitif"))
        }
    }

    @Test fun hisOwnPhrasesFollowTheLesson() {
        val p = NightPlan.pieces(emptyList(), listOf(Phrase("On coule le dalot demain", "نصبّ العبّارة غداً")))
        assertEquals(listOf("نصبّ العبّارة غداً.\nOn coule le dalot demain.\nOn coule le dalot demain."), p)
        assertTrue(NightPlan.pieces(emptyList(), emptyList()).isEmpty())
    }

    @Test fun theSoundFadesOverTheLastMinute() {
        assertEquals(1f, NightPlan.volume(20 * 60_000L), 0f)
        assertEquals(0.5f, NightPlan.volume(30_000L), 0.001f)
        assertEquals(0f, NightPlan.volume(-5L), 0f)
    }

    @Test fun aLongFileHoldsItsPiecesAndSilences() {
        val f = File.createTempFile("night", ".wav")
        try {
            WavFile(f).use {
                it.add(shortArrayOf(1, 2, 3, 4), 1000)
                it.silence(2)                       // 2 samples
                it.add(shortArrayOf(10, 20), 500)  // brought to 1000 a second: 4 samples
            }
            val bytes = f.readBytes()
            assertEquals(44 + 10 * 2, bytes.size)
            assertTrue(bytes.copyOf(44).contentEquals(Wav.header(20, 1000)))
            assertEquals(listOf<Short>(1, 2, 3, 4, 0, 0, 10, 15, 20, 20), Wav.unwrap(bytes).toList())
        } finally {
            f.delete()
        }
    }
}
