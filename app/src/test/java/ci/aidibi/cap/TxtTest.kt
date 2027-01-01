package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Modifier

class TxtTest {
    private val arabic = Regex("[\\u0600-\\u06FF]")
    @Test fun everyUiStringIsArabic() {
        Txt::class.java.declaredFields.filter { it.type == String::class.java }.forEach {
            it.isAccessible = true
            assertTrue("${it.name} must be Arabic", arabic.containsMatchIn(it.get(null) as String))
        }
    }
    @Test fun minutesLeftReadsNaturally() {
        assertEquals("تبقّى 22 دقيقة", Txt.minutesLeft(22))
        assertEquals("تبقّى دقيقتان", Txt.minutesLeft(2))
        assertEquals("أنجزتَ هدف اليوم", Txt.minutesLeft(0))
    }

    /** The strings read each time (R68): getters, which [everyUiStringIsArabic] does not see as fields. */
    private fun readAll(): Map<String, String> =
        Txt::class.java.declaredMethods
            .filter { it.parameterCount == 0 && it.returnType == String::class.java && it.name.startsWith("get") && Modifier.isPublic(it.modifiers) }
            .associate { it.name.removePrefix("get") to it.invoke(Txt) as String }

    /** R68: what addresses her is in the feminine, and on her track what spoke of the work site speaks of her day. */
    @Test fun whatSpeaksToHerIsFeminineAndAboutHerDay() {
        val his = readAll()
        assertTrue(his.size > 100)
        try {
            Txt.female = true
            val feminine = readAll()
            Learner.profile = Profiles.WIFE
            val hers = readAll()
            for ((name, text) in feminine + hers.mapKeys { it.key + " (home)" }) assertTrue("$name must be Arabic", arabic.containsMatchIn(text))
            // every string made to be read each time is there for her: it changes for a woman or on her track
            for (name in his.keys) assertNotEquals("$name is the same for her", his[name], hers[name])
            // said to a woman, whatever the track
            val gendered = listOf(
                "START", "GOAL_DONE", "DIFF_SAID", "YOU_SAID", "HOLD_TO_TALK", "NOT_HEARD", "LISTEN", "SHOULD_SAY", "SAY_THIS",
                "NOT_TALKED", "TALK_DONE", "STEP_TELL", "RECORDING", "HEARD_YOU", "UNEXPECTED", "CLAUDE_BAD_ANSWER", "SKIP",
                "TAB_TALK", "LESSON_TAKEN", "WELCOME_BACK", "REMIND_LIGHT_TITLE", "LIGHT_MET", "START_REC", "TAP_TO_START",
            )
            for (name in gendered) assertNotEquals("$name must be said to a woman", his[name], feminine[name])
            assertEquals("ابدئي", feminine["START"])
            assertEquals("أنجزتِ هدف اليوم", feminine["GOAL_DONE"])
            assertEquals("قلتِ:", feminine["YOU_SAID"])
            assertEquals("اضغطي مطوّلاً وتحدّثي", feminine["HOLD_TO_TALK"])
            assertEquals("لم أسمع شيئاً، أعيدي المحاولة", feminine["NOT_HEARD"])
            assertEquals("لم تتحدّثي اليوم بعد", feminine["NOT_TALKED"])
            assertEquals("احكي يومك", feminine["STEP_TELL"])
            assertEquals("أنجزتِ هدف اليوم", Txt.minutesLeft(0))
            assertEquals("أخذتِ 3 دروس من 30", Txt.lessonsTaken(3, 30))
            assertEquals("لم تأخذي درساً بعد", Txt.lessonsTaken(0, 30))
            assertEquals("نقطتان تتذكّرينهما", Txt.pointsTitle(2))
            assertEquals("ردّدتِ 2 من 5", Txt.shadowCount(2, 5))
            assertEquals("ابدئي المراجعة · 4", Txt.startReview(4))
            // her track: her day, not the site; her light day is «يوم مشغول», her goal and conversation her own
            assertEquals("قوالب الحياة اليومية", hers["SECTION_WORK"])
            assertEquals("خلال اليوم", hers["SLOT_WORK"])
            assertEquals("يوم مشغول", hers["LIGHT_DAY"])
            assertEquals("يوم مشغول: لم تتحدّثي بعد", hers["REMIND_LIGHT_TITLE"])
            assertEquals("يومك مزدحم في البيت؟ اجعليه «يوماً مشغولاً»: تكفي المحادثة وحدها اليوم (5 دقائق).", hers["LIGHT_OFFER"])
            assertEquals("الهدف: 15 دقيقة يومياً", hers["DAILY_GOAL"])
            assertEquals("يبقى لك يومان مشغولان هذا الأسبوع.", Txt.lightLeft(2))
            for ((name, text) in hers) {
                for (site in listOf("ورشة", "العمل؟", "عملك", "مكتب الرقابة")) assertTrue("$name speaks of the site: $text", site !in text)
            }
        } finally {
            Txt.female = false
            Learner.profile = Profiles.OWNER
        }
        assertEquals(his, readAll())
    }

    /** R68: his text stays word for word as it was. */
    @Test fun hisTextIsUnchanged() {
        assertEquals("ابدأ", Txt.START)
        assertEquals("قوالب العمل", Txt.SECTION_WORK)
        assertEquals("خلال العمل", Txt.SLOT_WORK)
        assertEquals("يوم مزدحم بالعمل؟ اجعله «يوم ورشة»: تكفي المحادثة وحدها اليوم (10 دقائق).", Txt.LIGHT_OFFER)
        assertEquals("يوم ورشة: لم تتحدّث بعد", Txt.REMIND_LIGHT_TITLE)
        assertEquals("محادثة عشر دقائق وينتهي يومك.", Txt.REMIND_LIGHT)
        assertEquals("لا تعويض ولا حساب لما فات. محادثة عشر دقائق تكفي لتعود.", Txt.REMIND_WELCOME)
        assertEquals("الهدف: 30 دقيقة يومياً", Txt.DAILY_GOAL)
        assertEquals("الاستماع والترديد: 7 دقائق.", Txt.REMIND_NOON)
        assertEquals("احكِ يومك بالفرنسية: ماذا فعلتَ اليوم في العمل؟", Txt.RACONTE_PROMPT)
        assertEquals("اختر موقفاً من عملك وتحدّث. تُحسب الدقائق في محادثة اليوم.", Txt.TALK_TAB_HINT)
        assertEquals("يبقى لك يوما ورشة هذا الأسبوع.", Txt.lightLeft(2))
        assertEquals("انتهت صلاحية مفتاح Claude. أنشئ مفتاحاً جديداً في Claude Console والصقه في الإعدادات.", Txt.keyExpiry(-1))
        assertEquals("\u206630 / 30\u2069 دقيقة · أحسنت", Txt.goalMet(30, 30))
    }
}
