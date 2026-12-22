package ci.aidibi.cap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TeacherTest {
    @Test fun teacherRoundTrip() { assertEquals(TeacherJson.DEFAULT, TeacherJson.parse(TeacherJson.write(TeacherJson.DEFAULT))) }

    @Test fun roundTripWithNote() {
        val t = TeacherJson.DEFAULT.copy(
            level = "B1", focusLessonIds = listOf(5, 6), recurring = listOf("الضمير بعد الفعل."),
            note = Note(LocalDate.of(2026, 12, 27), "تحسّن الماضي، وركّز هذا الأسبوع على الضمائر.")
        )
        assertEquals(t, TeacherJson.parse(TeacherJson.write(t)))
    }

    @Test fun defaultHoldsTheTestAndTheRules() {
        val d = TeacherJson.DEFAULT
        assertEquals("A2", d.level)
        assertEquals("B1", d.target)
        assertEquals(listOf(1, 2, 3, 4), d.focusLessonIds)
        assertEquals(4, d.recurring.size)
        assertTrue(d.recurring[0].contains("«je besoin»"))
        assertTrue(d.recurring[1].contains("«me transmettre»"))
        assertTrue(d.recurring[2].contains("«nous avons mangé»"))
        assertTrue(d.recurring[3].contains("correspondre à"))
        val lines = d.rulesAr.split("\n")
        assertEquals(listOf("1. ", "2. ", "3. ", "4. "), lines.map { it.take(3) })
        assertTrue(lines[1].contains("«للتحقق»"))
        assertNull(d.note)
    }

    @Test fun missingFieldTakesTheDefault() {
        val t = TeacherJson.parse("""{"level": "B1", "note": {"date": "2026-12-27", "textAr": "أحسنت هذا الأسبوع."}}""")
        assertEquals(TeacherJson.DEFAULT.copy(level = "B1", note = Note(LocalDate.of(2026, 12, 27), "أحسنت هذا الأسبوع.")), t)
        assertEquals(TeacherJson.DEFAULT, TeacherJson.parse("{}"))
        assertEquals(TeacherJson.DEFAULT, TeacherJson.parse("""{"note": null}"""))
    }

    @Test fun wrongTypeTakesTheDefault() {
        val bad = """{"level": 2, "target": " ", "focusLessonIds": "1,2", "recurring": null, "rulesAr": "", "note": {"date": "demain", "textAr": "نص"}}"""
        assertEquals(TeacherJson.DEFAULT, TeacherJson.parse(bad))
        assertEquals(listOf(1, 3), TeacherJson.parse("""{"focusLessonIds": [1, "x", 3]}""").focusLessonIds)
    }

    @Test fun brokenJsonGivesTheDefault() {
        for (s in listOf("", "   ", "{\"level\": \"B1\"", "[1, 2]", "<html>", "null")) assertEquals(s, TeacherJson.DEFAULT, TeacherJson.parse(s))
    }

    @Test fun byteOrderMarkIsIgnored() {
        assertEquals("B1", TeacherJson.parse("\uFEFF{\"level\": \"B1\"}").level)
    }
}
