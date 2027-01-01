package ci.aidibi.cap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** R66/R68: Claude is told who this phone's learner is; the owner's prompts stay as they were. */
class PromptsProfileTest {
    private val tasks = listOf(Prompts.MON_JOUR, Prompts.TALK, Prompts.SOS, Prompts.BILAN, Prompts.RACONTE, Prompts.CHECK, Prompts.EXPLAIN)
    private val ownerWho = "He is an Arabic speaker, a civil engineer and project coordinator on road construction sites in Côte d'Ivoire"
    private val app = "What he says reaches you through speech recognition, uncorrected"

    @Test fun theOwnerIsDescribedAsBefore() {
        for (task in tasks) {
            val s = Prompts.system(TeacherJson.DEFAULT, task)
            assertTrue(task, s.startsWith("You are the French teacher inside Cap, a personal Android app with a single learner. $ownerWho"))
            assertTrue(task, s.contains("Cap trains his speaking, 30 minutes a day. $app"))
            assertTrue(task, s.contains("as colleagues speak it at work in Côte d'Ivoire"))
        }
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.TALK).contains("on an Ivorian work site"))
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.MON_JOUR).contains("an ordinary site day"))
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.BILAN).contains("reusable at work"))
    }

    @Test fun herPromptsSayWhoSheIsAndSpeakOfHerDay() {
        try {
            Learner.profile = Profiles.WIFE
            for (task in tasks) {
                val s = Prompts.system(TeacherJson.DEFAULT, task)
                assertTrue(task, s.contains(Profiles.WIFE.whoEn))
                assertTrue(task, s.contains(app))
                assertTrue(task, s.contains("# Teacher file"))
                for (work in listOf(ownerWho, "civil engineer", "30 minutes a day", "work site", "work situation", "at work", "site day", "mission de contrôle", "chef de chantier", "les levés")) {
                    assertFalse("$task: $work", s.contains(work))
                }
            }
            assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.TALK).contains("a situation of his everyday life"))
            assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.MON_JOUR).contains("an ordinary day at home"))
        } finally {
            Learner.profile = Profiles.OWNER
        }
        assertTrue(Prompts.system(TeacherJson.DEFAULT, Prompts.TALK).contains(ownerWho))
    }
}
