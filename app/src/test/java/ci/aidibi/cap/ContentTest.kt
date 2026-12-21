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
    @Test fun sizes() { assertTrue(b.lessons.size >= 20); assertTrue(b.chunks.size >= 150); assertTrue(b.scenarios.size >= 12) }
    @Test fun firstFourLessonsAreTheTestProblems() {
        assertEquals(listOf("J'ai besoin de …"), b.lessons.take(1).map { it.templateFr })
        assertEquals(listOf(1, 2, 3, 4), b.lessons.take(4).map { it.id })   // 1 verb, 2 pronoun before verb, 3 passé composé, 4 missing templates
    }
    @Test fun frenchHasNoArabicLetters() { (b.chunks.map { it.fr } + b.lessons.flatMap { l -> l.examples.map { it.fr } }).forEach { assertFalse(it, arabic.containsMatchIn(it)) } }
    @Test fun arabicSideIsArabic() { (b.chunks.map { it.ar } + b.lessons.map { it.explainAr }).forEach { assertTrue(it, arabic.containsMatchIn(it)) } }
    @Test fun noRealNames() {
        val allowed = setOf("PK", "HSE", "DQE", "PV", "GPS", "RAS", "BTP", "SMS")
        val caps = Regex("\\b[A-ZÉÈ'’-]{4,}\\b")
        (b.chunks.map { it.fr } + b.scenarios.map { it.openingFr }).forEach { s -> caps.findAll(s).forEach { assertTrue("${it.value} in: $s", it.value in allowed) } }
    }
    @Test fun scenariosCoverWork() { listOf("controle", "incident", "pression").forEach { id -> assertTrue(id, b.scenarios.any { it.id.contains(id) }) } }
    @Test fun pressureInRange() { b.scenarios.forEach { assertTrue(it.pressure in 1..3) } }
}
