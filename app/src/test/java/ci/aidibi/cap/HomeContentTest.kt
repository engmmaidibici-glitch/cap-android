package ci.aidibi.cap

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Her track (R67), read in place like his: Gradle runs unit tests from the module directory (app/). */
private fun home(name: String): String = File("src/main/assets/content/home/$name").readText()

/** The same checks as [ContentTest], for the `home` track: lessons from zero about her day, ids 301 and up. */
class HomeContentTest {
    private val b = Content.parse(home("lessons.json"), home("chunks.json"), home("scenarios.json"))
    private val arabic = Regex("[\\u0600-\\u06FF]")
    private val latin = Regex("[A-Za-zÀ-ÿ]")

    @Test fun sizes() { assertTrue(b.lessons.size >= 16); assertTrue(b.chunks.size >= 100); assertTrue(b.scenarios.size >= 10) }

    @Test fun herIdsAreHerOwnAndTheFoundationsComeFirst() {
        assertTrue(b.order.toString(), b.order.all { it >= 301 })
        assertEquals(301, b.order.first())
        assertEquals((1..b.lessons.size).toList(), b.lessons.map { it.pos })
        val base = b.lessons.count { it.section == Section.BASE }
        assertTrue("both sections", base in 1 until b.lessons.size)
        assertEquals(base, b.lessons.takeWhile { it.section == Section.BASE }.size)
    }

    /** A day stored on one phone names a lesson by its id: hers never stand for one of his. */
    @Test fun herIdsNeverMeetHis() {
        fun his(name: String) = File("src/main/assets/content/$name").readText()
        val work = Content.parse(his("lessons.json"), his("chunks.json"), his("scenarios.json"))
        assertTrue(work.order.intersect(b.order.toSet()).isEmpty())
        assertTrue(work.chunks.map { it.id }.intersect(b.chunks.map { it.id }.toSet()).isEmpty())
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
            // What she is asked to say is asked of a woman (R68), and its meaning follows «: » as the night plan reads it.
            assertTrue("$name: ${l.tryPromptAr}", l.tryPromptAr.startsWith("قولي") && ": " in l.tryPromptAr)
        }
    }

    /** Every word of every shipped sentence has its colour and its meaning: nothing she touches is silent. */
    @Test fun everyWordOfEverySentenceIsExplained() {
        val shown = b.lessons.flatMap { l -> l.blocks.filterIsInstance<Block.Show>().map { it.line.fr } }
        for (fr in b.chunks.map { it.fr } + shown + b.lessons.flatMap { l -> l.examples.map { it.fr } + l.tryExpectedFr + l.trap.rightFr }) {
            val m = b.marks.getValue(Markup.key(fr))
            assertEquals(fr, m.marked.fr)
            val covered = BooleanArray(fr.length)
            for (p in m.marked.parts) {
                assertEquals(p.part.fr, fr.substring(p.start, p.end))
                assertTrue("${p.part.fr} in: $fr", p.part.ar.isNotEmpty())
                for (i in p.start until p.end) covered[i] = true
            }
            fr.forEachIndexed { i, c -> if (c.isLetterOrDigit()) assertTrue("«${fr.substring(i)}» in: $fr", covered[i]) }
            assertTrue(fr, m.lessonIds.isNotEmpty())
        }
    }

    /** Each phrase belongs to a lesson and needs only lessons taught before it, so it is ready the day its lesson is. */
    @Test fun aPhraseOnlyNeedsWhatWasTaughtBeforeIt() {
        val pos = b.lessons.associate { it.id to it.pos }
        for (c in b.chunks) {
            assertEquals(c.id, Source.LESSON, c.source)
            val own = c.lessonId?.let { pos[it] }
            assertTrue("${c.id} has no lesson", own != null)
            for (r in c.rules) assertTrue("${c.id} needs $r", (pos[r] ?: Int.MAX_VALUE) < own!!)
        }
        for (l in b.lessons) assertTrue("lesson ${l.id} has too few phrases", b.chunks.count { it.lessonId == l.id } >= 5)
    }

    @Test fun meaningsAreNotFrench() {
        // Inside a meaning, French stands only between parentheses: «في صفّ (CE1)».
        for (m in b.marks.values) for (p in m.marked.parts) assertFalse(p.part.ar, latin.containsMatchIn(p.part.ar.replace(Regex("\\([^)]*\\)"), "")))
    }

    @Test fun frenchHasNoArabicLetters() {
        (b.chunks.map { it.fr } + b.lessons.flatMap { l -> l.examples.map { it.fr } } + b.scenarios.flatMap { listOf(it.openingFr, it.roleFr) })
            .forEach { assertFalse(it, arabic.containsMatchIn(it)) }
    }

    @Test fun arabicSideIsArabic() {
        (b.chunks.map { it.ar } + b.lessons.map { it.introAr } + b.scenarios.flatMap { listOf(it.titleAr, it.roleAr, it.goalAr) })
            .forEach { assertTrue(it, arabic.containsMatchIn(it)) }
    }

    @Test fun noRealNames() {
        val caps = Regex("\\b[A-ZÉÈ'’-]{4,}\\b")
        (b.chunks.map { it.fr } + b.scenarios.map { it.openingFr }).forEach { s -> assertFalse(s, caps.containsMatchIn(s)) }
    }

    @Test fun scenariosCoverHerDay() {
        listOf("menage", "taxi", "marche", "pharmacie", "voisin", "ecole", "medecin").forEach { id -> assertTrue(id, b.scenarios.any { it.id.contains(id) }) }
    }

    /** The other person is gentle and starts with one short, easy line. */
    @Test fun conversationsAreGentle() {
        b.scenarios.forEach { assertEquals(it.id, 1, it.pressure); assertTrue(it.openingFr, it.openingFr.length <= 60) }
    }
}
