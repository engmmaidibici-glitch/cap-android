package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Test

class LessonTextTest {
    private fun lesson(template: String, firstExample: String = "Tu dois m'envoyer le plan.") =
        Lesson(1, "", "", template, "", listOf(Phrase(firstExample, ""), Phrase("Autre.", "")), Trap("", "", ""), "", "", "")

    @Test fun templateIsSpokenWithoutTheDots() {
        assertEquals("J'ai besoin de", LessonText.templateSpeech(lesson("J'ai besoin de …")))
        assertEquals("Est-ce que ?", LessonText.templateSpeech(lesson("Est-ce que … ?")))
        assertEquals("Je ne peux pas, mais je vous propose de", LessonText.templateSpeech(lesson("Je ne peux pas …, mais je vous propose de …")))
    }

    @Test fun aTemplateWithPlusPlaysTheFirstExample() {
        assertEquals("Tu dois m'envoyer le plan.", LessonText.templateSpeech(lesson("Tu dois me + infinitif")))
        assertEquals("Tu dois m'envoyer le plan.", LessonText.templateSpeech(lesson("reporter à … · sans + infinitif")))
    }

    @Test fun slashesAndHoursOfABlankAreNotRead() {
        assertEquals("J'ai, Je suis", LessonText.templateSpeech(lesson("J'ai … / Je suis …")))
        assertEquals("On se voit à.", LessonText.templateSpeech(lesson("On se voit … à … h.")))
        assertEquals("Vers, nous avons constaté que", LessonText.templateSpeech(lesson("Vers … h, nous avons constaté que …")))
    }

    @Test fun latinRunsInArabicText() {
        val s = "ومعها: de + le تصبح du."
        assertEquals(listOf("de + le", "du"), LessonText.latinRuns(s).map { s.substring(it) })
        val t = "إلا في الأمر، فيأتي بعده: Envoie-moi، Excusez-moi."
        assertEquals(listOf("Envoie-moi", "Excusez-moi"), LessonText.latinRuns(t).map { t.substring(it) })
        assertEquals(emptyList<IntRange>(), LessonText.latinRuns("لا فرنسية هنا"))
    }
}
