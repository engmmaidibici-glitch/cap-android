package ci.aidibi.cap

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gradle runs unit tests from the module directory (app/), so the shipped assets are read in place. */
private fun read(name: String): String = File("src/main/assets/content/$name").readText()

class ContentTest {
    private val b = Content.parse(read("lessons.json"), read("chunks.json"), read("scenarios.json"))
    private val arabic = Regex("[\\u0600-\\u06FF]")
    private val latin = Regex("[A-Za-zÀ-ÿ]")

    @Test fun sizes() { assertTrue(b.lessons.size >= 30); assertTrue(b.chunks.size >= 240); assertTrue(b.scenarios.size >= 12) }

    @Test fun theOldLessonsKeepTheirIdsAndTheFoundationsComeFirst() {
        assertTrue(b.order.containsAll((1..20).toList())) // the days already stored name them
        assertEquals((1..b.lessons.size).toList(), b.lessons.map { it.pos })
        assertEquals(listOf(101, 102, 103, 104, 105, 106, 107, 108, 109, 3, 17, 2, 112, 1), b.order.take(14))
        assertEquals(b.lessons.count { it.section == Section.BASE }, b.lessons.takeWhile { it.section == Section.BASE }.size)
        assertEquals("J'ai besoin de …", b.lesson(1)!!.templateFr)
    }

    @Test fun everyLessonIsWhole() {
        for (l in b.lessons) {
            val lines = l.blocks.flatMap { x -> when (x) { is Block.Rows -> x.lines; is Block.Show -> listOf(x.line); else -> emptyList() } } + l.examples + l.template
            val name = "lesson ${l.id}"
            assertTrue(name, l.blocks.size >= 2 && l.examples.size == 2)
            for (t in listOf(l.titleAr, l.introAr, l.shortAr, l.tryPromptAr, l.trap.noteAr) + lines.map { it.ar }) assertTrue("$name: $t", arabic.containsMatchIn(t))
            for (f in lines.map { it.fr } + l.tryExpectedFr + l.trap.wrongFr + l.trap.rightFr) assertFalse("$name: $f", arabic.containsMatchIn(f))
            for (m in lines.map { it.marked } + l.expected) assertTrue("$name: ${m.fr}", m.parts.isNotEmpty())
            assertFalse("$name repeats its mistake", l.trap.wrongFr == l.trap.rightFr)
            assertTrue(name, l.examples.all { it.tense != null })
        }
    }

    /** Every word of every shipped sentence has its colour and its meaning: nothing he touches is silent. */
    @Test fun everyWordOfEverySentenceIsExplained() {
        for (fr in b.chunks.map { it.fr } + b.lessons.flatMap { l -> l.examples.map { it.fr } + l.tryExpectedFr + l.trap.rightFr }) {
            val m = b.marks.getValue(Markup.key(fr))
            assertEquals(fr, m.marked.fr)
            val covered = BooleanArray(fr.length)
            for (p in m.marked.parts) {
                assertEquals(p.part.fr, fr.substring(p.start, p.end))
                assertTrue("${p.part.fr} in: $fr", p.part.ar.isNotEmpty())
                for (i in p.start until p.end) covered[i] = true
            }
            fr.forEachIndexed { i, c -> if (c.isLetterOrDigit()) assertTrue("«${fr.substring(i)}» in: $fr", covered[i]) }
            assertTrue(fr, m.lessonIds.isNotEmpty() || b.chunks.first { it.fr == fr }.lessonId == null)
        }
    }

    @Test fun aPhraseNeverNeedsALessonThatDoesNotExist() {
        val pos = b.lessons.associate { it.id to it.pos }
        for (c in b.chunks) for (r in c.rules) assertTrue(c.id, r in pos)
        // A foundation's own sentences need nothing taught after it.
        for (l in b.lessons.filter { it.section == Section.BASE && it.id > 100 }) for (c in b.chunks.filter { it.lessonId == l.id }) assertTrue(c.id, c.rules.isEmpty())
    }

    @Test fun meaningsAreNotFrench() {
        // Inside a meaning, French stands only between parentheses: «الـ (de + le)».
        for (m in b.marks.values) for (p in m.marked.parts) assertFalse(p.part.ar, latin.containsMatchIn(p.part.ar.replace(Regex("\\([^)]*\\)"), "")))
    }

    @Test fun frenchHasNoArabicLetters() { (b.chunks.map { it.fr } + b.lessons.flatMap { l -> l.examples.map { it.fr } }).forEach { assertFalse(it, arabic.containsMatchIn(it)) } }
    @Test fun arabicSideIsArabic() { (b.chunks.map { it.ar } + b.lessons.map { it.introAr }).forEach { assertTrue(it, arabic.containsMatchIn(it)) } }
    @Test fun noRealNames() {
        val allowed = setOf("PK", "HSE", "DQE", "PV", "GPS", "RAS", "BTP", "SMS")
        val caps = Regex("\\b[A-ZÉÈ'’-]{4,}\\b")
        (b.chunks.map { it.fr } + b.scenarios.map { it.openingFr }).forEach { s -> caps.findAll(s).forEach { assertTrue("${it.value} in: $s", it.value in allowed) } }
    }
    @Test fun scenariosCoverWork() { listOf("controle", "incident", "pression").forEach { id -> assertTrue(id, b.scenarios.any { it.id.contains(id) }) } }
    @Test fun pressureInRange() { b.scenarios.forEach { assertTrue(it.pressure in 1..3) } }
}
