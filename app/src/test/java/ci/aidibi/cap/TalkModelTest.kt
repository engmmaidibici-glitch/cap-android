package ci.aidibi.cap

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TalkModelTest {
    private val D = LocalDate.of(2026, 12, 22)      // a Tuesday
    private val SUNDAY = LocalDate.of(2026, 12, 27)

    private fun s(id: String, pressure: Int = 2) = Scenario(id, "موقف", "le rôle", "الدور", "Bonjour.", "الهدف", pressure)

    private val all = listOf(
        s("mission-controle"), s("fournisseur"), s("test-dimanche", 1), s("pression-collegue", 3), s("projeteur-retard", 1),
    )

    // the plan's six

    @Test fun arabicBecomesSos() { assertEquals(Action.Sos("أحتاج الملف"), TalkModel.onHeard(Heard("أحتاج الملف", emptyList(), "ar"))) }
    @Test fun emptyIsRetry() { assertEquals(Action.Retry, TalkModel.onHeard(Heard("", emptyList(), "other"))) }
    @Test fun makeupRepeatsYesterday() { assertEquals("fournisseur", TalkModel.scenarioFor(D, TalkMode.MAKEUP, 3, all, "fournisseur").id) }
    @Test fun sundayIsTheTest() { assertEquals("test-dimanche", TalkModel.scenarioFor(SUNDAY, TalkMode.SUNDAY_TEST, 3, all, null).id) }
    @Test fun offlineKeepsTheTurn() { assertEquals(Action.RetryKeep, TalkModel.onError(Offline())) }
    @Test fun pressureCaps() { assertEquals(1, TalkModel.pressureFor(0)); assertEquals(2, TalkModel.pressureFor(2)); assertEquals(3, TalkModel.pressureFor(9)) }

    // what he said

    @Test fun frenchIsAnAnswer() {
        assertEquals(Action.Answer("Les quantités sont correctes."), TalkModel.onHeard(Heard(" Les quantités sont correctes. ", listOf("quantités"), "fr")))
    }

    @Test fun otherLanguageIsRetry() { assertEquals(Action.Retry, TalkModel.onHeard(Heard("hmm okay", emptyList(), "other"))) }

    @Test fun blankFrenchIsRetry() { assertEquals(Action.Retry, TalkModel.onHeard(Heard("  ", emptyList(), "fr"))) }

    @Test fun afterTheSosButtonAnythingHeardIsSos() {
        assertEquals(Action.Sos("Je besoin le fichier"), TalkModel.onSosHeard(Heard("Je besoin le fichier", emptyList(), "fr")))
        assertEquals(Action.Sos("أحتاج الملف"), TalkModel.onSosHeard(Heard("أحتاج الملف", emptyList(), "ar")))
        assertEquals(Action.Retry, TalkModel.onSosHeard(Heard(" ", emptyList(), "other")))
    }

    // errors

    @Test fun apiErrorPausesWithItsMessage() {
        assertEquals(Action.Paused(Txt.CLAUDE_BAD_KEY), TalkModel.onError(ApiError(Txt.CLAUDE_BAD_KEY)))
        assertEquals(Action.Paused(Txt.GEMINI_QUOTA), TalkModel.onError(ApiError(Txt.GEMINI_QUOTA)))
    }

    @Test fun anyOtherErrorPausesInArabic() {
        assertEquals(Action.Paused(Txt.UNEXPECTED), TalkModel.onError(IllegalStateException("boom")))
    }

    // which scenario

    @Test fun scenarioPickIsDeterministicAndNeverTheTest() {
        for (i in 0L until 60L) {
            val d = D.plusDays(i)
            val a = TalkModel.scenarioFor(d, TalkMode.SCENARIO, 3, all, null)
            assertEquals(a, TalkModel.scenarioFor(d, TalkMode.SCENARIO, 3, all.reversed(), null))
            assertNotEquals("test-dimanche", a.id)
        }
    }

    @Test fun followingDaysGiveOtherScenarios() {
        val a = TalkModel.scenarioFor(D, TalkMode.SCENARIO, 3, all, null)
        val b = TalkModel.scenarioFor(D.plusDays(1), TalkMode.SCENARIO, 3, all, null)
        assertNotEquals(a.id, b.id)
    }

    @Test fun scenarioPickSkipsYesterdays() {
        for (i in 0L until 8L) {
            val d = D.plusDays(i)
            val usual = TalkModel.scenarioFor(d, TalkMode.SCENARIO, 3, all, null)
            val next = TalkModel.scenarioFor(d, TalkMode.SCENARIO, 3, all, usual.id)
            assertNotEquals(usual.id, next.id)
            assertNotEquals("test-dimanche", next.id)
        }
    }

    @Test fun theOnlyScenarioIsKeptEvenIfDoneYesterday() {
        val two = listOf(s("fournisseur"), s("test-dimanche", 1))
        assertEquals("fournisseur", TalkModel.scenarioFor(D, TalkMode.SCENARIO, 3, two, "fournisseur").id)
    }

    @Test fun makeupWithoutYesterdaysScenarioTakesYesterdaysPick() {
        val yesterdays = TalkModel.scenarioFor(D.minusDays(1), TalkMode.SCENARIO, 3, all, null)
        assertEquals(yesterdays, TalkModel.scenarioFor(D, TalkMode.MAKEUP, 3, all, null))
        assertEquals(yesterdays, TalkModel.scenarioFor(D, TalkMode.MAKEUP, 3, all, "no-longer-shipped"))
        // so the makeup and the day's own conversation differ
        assertNotEquals(TalkModel.scenarioFor(D, TalkMode.SCENARIO, 3, all, null).id, TalkModel.scenarioFor(D, TalkMode.MAKEUP, 3, all, null).id)
    }

    @Test fun makeupIsNeverTheTest() {
        assertNotEquals("test-dimanche", TalkModel.scenarioFor(D, TalkMode.MAKEUP, 3, all, "test-dimanche").id)
    }

    @Test fun homeStepsOpenTheirMode() {
        assertEquals(TalkMode.SCENARIO, TalkModel.modeFor(StepKind.TALK, D))
        assertEquals(TalkMode.SUNDAY_TEST, TalkModel.modeFor(StepKind.TALK, SUNDAY))
        assertEquals(TalkMode.MAKEUP, TalkModel.modeFor(StepKind.MAKEUP, SUNDAY))
        assertEquals(TalkMode.RACONTE, TalkModel.modeFor(StepKind.RACONTE, D))
        assertNull(TalkModel.modeFor(StepKind.LESSON, D))
    }

    // pressure and translation

    @Test fun pressureRisesEveryTwoWeeks() {
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 3), listOf(0, 1, 2, 3, 4, 5, 10).map { TalkModel.pressureFor(it) })
        assertEquals(1, TalkModel.pressureFor(-1))
    }

    @Test fun weekIndexCountsWholeWeeks() {
        assertEquals(0, TalkModel.weekIndex(D, D))
        assertEquals(0, TalkModel.weekIndex(D, D.plusDays(6)))
        assertEquals(1, TalkModel.weekIndex(D, D.plusDays(7)))
        assertEquals(2, TalkModel.weekIndex(D, D.plusDays(20)))
        assertEquals(0, TalkModel.weekIndex(D, D.minusDays(3))) // clock moved back
    }

    @Test fun effectivePressureIsNeverBelowTheScenarios() {
        assertEquals(3, TalkModel.effective(s("pression-collegue", 3), 0).pressure)
        assertEquals(2, TalkModel.effective(s("projeteur-retard", 1), 2).pressure)
        assertEquals(3, TalkModel.effective(s("projeteur-retard", 1), 9).pressure)
        assertEquals("projeteur-retard", TalkModel.effective(s("projeteur-retard", 1), 9).id)
    }

    @Test fun translationShownWhileTheLevelIsA() {
        assertTrue(TalkModel.showTranslation("A2"))
        assertTrue(TalkModel.showTranslation(" a1"))
        assertFalse(TalkModel.showTranslation("B1"))
        assertFalse(TalkModel.showTranslation(""))
    }

    // what the screens show

    @Test fun clockShowsMinutesAndSeconds() {
        assertEquals("04:12", TalkModel.clock(252))
        assertEquals("00:00", TalkModel.clock(0))
        assertEquals("10:00", TalkModel.clock(600))
        assertEquals("00:00", TalkModel.clock(-5))
    }

    @Test fun wordsCountsWhatWasSaid() {
        assertEquals(6, TalkModel.words("J'ai besoin du fichier, avant jeudi."))
        assertEquals(5, TalkModel.words("On est au PK 12 ?")) // a number said is a word, a lone mark is not
        assertEquals(0, TalkModel.words("  … "))
    }

    @Test fun bilanMinutesRound() {
        assertEquals(listOf(0, 1, 1, 2, 6), listOf(0, 20, 89, 90, 372).map { TalkModel.minutes(it) })
    }

    @Test fun linesWithoutErrorComeFromClaudesCount() {
        assertEquals(11, TalkModel.withoutError(14, 3))
        assertEquals(14, TalkModel.withoutError(14, 0))
        assertEquals(0, TalkModel.withoutError(5, 9)) // more than his lines: kept within them
        assertEquals(0, TalkModel.withoutError(0, 0))
        assertNull(TalkModel.withoutError(14, -1))    // Claude gave no count: no tile
    }

    // R38: on Sundays the conversation step is the test

    @Test fun onSundaysOnlyTheTestDoesTheConversation() {
        assertTrue(TalkModel.countsAsTalk(TalkMode.SCENARIO, D))
        assertFalse(TalkModel.countsAsTalk(TalkMode.SCENARIO, SUNDAY))
        assertTrue(TalkModel.countsAsTalk(TalkMode.SUNDAY_TEST, SUNDAY))
        assertFalse(TalkModel.countsAsTalk(TalkMode.MAKEUP, D))
        assertFalse(TalkModel.countsAsTalk(TalkMode.RACONTE, SUNDAY))
        assertNull(TalkModel.stepFor(TalkMode.SCENARIO, SUNDAY))
        assertEquals(StepKind.TALK, TalkModel.stepFor(TalkMode.SCENARIO, SUNDAY.minusDays(1)))
        assertEquals(StepKind.MAKEUP, TalkModel.stepFor(TalkMode.MAKEUP, SUNDAY))
        assertEquals(StepKind.RACONTE, TalkModel.stepFor(TalkMode.RACONTE, D))
    }
}
