package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Test

class LessonTextTest {
    private fun lesson(template: String, firstExample: String = "Tu dois m'envoyer le plan.") =
        Lesson(
            1, 1, Section.BASE, "", "", emptyList(), Line(Markup.parse(template), ""), listOf(Line(Markup.parse(firstExample), ""), Line(Markup.parse("Autre."), "")),
            Trap("", "", ""), "", "", Markup.parse(""), "",
        )

    // R30b: the template is said only when its one «…» ends it and it has no "+"; otherwise the first example.

    @Test fun lesson1TemplateIsSaidWithoutItsFinalBlank() {
        assertEquals("J'ai besoin de", LessonText.templateSpeech(lesson("J'ai besoin de …", "J'ai besoin du fichier des levés.")))
    }

    @Test fun lesson10BlanksInTheMiddlePlayTheFirstExample() {
        val first = "La réunion de chantier est jeudi à 9 h."
        assertEquals(first, LessonText.templateSpeech(lesson("On se voit … à … h.", first)))
    }

    @Test fun lesson16SeveralBlanksPlayTheFirstExample() {
        val first = "Il y a un écart de 300 m³ entre l'attachement et le levé."
        assertEquals(first, LessonText.templateSpeech(lesson("Il y a un écart de … entre … et …", first)))
    }

    @Test fun lesson18SeveralBlanksPlayTheFirstExample() {
        val first = "S'il pleut demain, on arrête le compactage."
        assertEquals(first, LessonText.templateSpeech(lesson("Si …, on va …", first)))
    }

    @Test fun aTemplateWithPlusPlaysTheFirstExample() {
        val first = "Tu dois m'envoyer le profil en long avant vendredi."
        assertEquals(first, LessonText.templateSpeech(lesson("Tu dois me + infinitif", first)))
        // Lesson 12: a "+" even with its only «…» at the end.
        assertEquals(first, LessonText.templateSpeech(lesson("D'abord tu vas + infinitif, ensuite …", first)))
    }

    @Test fun aBlankBeforeTheQuestionMarkPlaysTheFirstExample() {
        val first = "Est-ce que le camion est arrivé ?"
        assertEquals(first, LessonText.templateSpeech(lesson("Est-ce que … ?", first)))
    }

    @Test fun latinRunsInArabicText() {
        val s = "ومعها: de + le تصبح du."
        assertEquals(listOf("de + le", "du"), LessonText.latinRuns(s).map { s.substring(it) })
        val t = "إلا في الأمر، فيأتي بعده: Envoie-moi، Excusez-moi."
        assertEquals(listOf("Envoie-moi", "Excusez-moi"), LessonText.latinRuns(t).map { t.substring(it) })
        assertEquals(emptyList<IntRange>(), LessonText.latinRuns("لا فرنسية هنا"))
    }

    @Test fun frenchRunsKeepWhatBelongsToThem() {
        fun runs(s: String) = LessonText.frenchRuns(s).map { s.substring(it) }
        assertEquals(listOf("la", "l'"), runs("لكن مع la ومع l' لا يلتصق شيء."))
        assertEquals(listOf("-er", "je parle, nous parlons"), runs("ننزع -er ونضع النهاية: je parle, nous parlons."))
        assertEquals(listOf("Tu commences demain ?"), runs("وارفع صوتك في آخرها: Tu commences demain ?"))
        assertEquals(listOf("mais…"), runs("كلمة تُهدّئ: mais…"))
        assertEquals(listOf("au PK 2+500", "PK"), runs("نقول au PK 2+500. وعلامة PK تُقرأ"))
        assertEquals(listOf("Envoie-moi", "Excusez-moi"), runs("بعده: Envoie-moi، Excusez-moi."))
        assertEquals(listOf("ne", "n'"), runs("تُختصر ne وتصبح n'. قارن:"))
        assertEquals(listOf("ne … pas"), runs("كيف تقول لا: ne … pas"))
        assertEquals(listOf("de + le = du", "à + le = au", "la"), runs("de + le = du، و à + le = au. مع la لا يلتصق شيء."))
        assertEquals(listOf("être (je suis)", "avoir (j'ai)"), runs("تصف أو تقول أين: être (je suis). معك شيء: avoir (j'ai)."))
        assertEquals(listOf("de + le"), runs("إلى الـ (de + le)"))
        assertEquals(listOf("plus … que", "plus de … que de", "un écart de"), runs("plus … que للصفة، و plus de … que de للكمية، و un écart de للفرق."))
        assertEquals(listOf("je", "10 PV"), runs("كلمة je و 10 PV هنا"))
    }
}
