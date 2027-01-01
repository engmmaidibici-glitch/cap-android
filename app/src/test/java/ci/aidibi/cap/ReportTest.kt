package ci.aidibi.cap

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {
    private val week = Week(listOf(32, 30, 35, 30, 26, 33, 8), 194, 5, 54, 6, -12, 5, 7, 21.5, 3.4)
    private val date = LocalDate.of(2026, 12, 20)
    private val doubt = "«on a fini les levés» → «on a fini les relevés» ? reconnaissance vocale"
    private val rows = listOf(
        PointRow(Point("je besoin", "j'ai besoin", "الفعل ناقص"), false),
        PointRow(Point(doubt, "", ""), true),
    )

    private fun report(): JSONObject {
        val (points, unsure) = Report.split(rows)
        return JSONObject(
            Report.weekly(
                "2026-W52", week, points, unsure,
                listOf(StoryLine(date, "Aujourd'hui, j'ai visité le chantier.")),
                listOf(TestLine(date, 160, 170, 9, "bonjour, cette semaine \"nous\" avons\nmangé")),
            ),
        )
    }

    @Test fun exactlyTheKeysOfTheReview() {
        assertEquals(
            setOf(
                "week", "asOf", "minutes", "daysMet", "wpm", "pauses", "missions", "corrections", "toCheck", "raconte", "tests",
                "lessons", "nextLesson", "tries", "talks", "unreadable", "lightDays", "talkDays",
            ),
            report().keySet(),
        )
    }

    @Test fun theNumbers() {
        val o = report()
        assertEquals("2026-W52", o.getString("week"))
        assertEquals(194, o.getJSONObject("minutes").getInt("total"))
        val perDay = o.getJSONObject("minutes").getJSONArray("perDay")
        assertEquals(listOf(32, 30, 35, 30, 26, 33, 8), (0 until perDay.length()).map { perDay.getInt(it) })
        assertEquals(5, o.getInt("daysMet"))
        assertEquals(54, o.getJSONObject("wpm").getInt("value"))
        assertEquals(6, o.getJSONObject("wpm").getInt("delta"))
        assertEquals(21.5, o.getJSONObject("wpm").getDouble("spokenMinutes"), 0.0)
        assertEquals(-12, o.getJSONObject("pauses").getInt("perMinDeltaPct"))
        assertEquals(3.4, o.getJSONObject("pauses").getDouble("perMin"), 0.0)
        assertEquals(5, o.getJSONObject("missions").getInt("used"))
        assertEquals(7, o.getJSONObject("missions").getInt("given"))
    }

    @Test fun doubtsAreNeverCorrections() {
        val o = report()
        val c = o.getJSONArray("corrections")
        assertEquals(1, c.length())
        assertEquals("je besoin", c.getJSONObject(0).getString("said"))
        assertEquals("j'ai besoin", c.getJSONObject(0).getString("better"))
        assertEquals("الفعل ناقص", c.getJSONObject(0).getString("why"))
        assertEquals(1, o.getJSONArray("toCheck").length())
        assertEquals(doubt, o.getJSONArray("toCheck").getString(0))
    }

    /** R58: a story Claude never answered for still reaches the review, as it was heard. */
    @Test fun aStoryWithoutItsBetterVersionKeepsWhatWasHeard() {
        val o = JSONObject(Report.weekly("2026-W52", week, emptyList(), emptyList(), listOf(StoryLine(date, "", "aujourd'hui nous faire le décapage")), emptyList()))
        val r = o.getJSONArray("raconte").getJSONObject(0)
        assertEquals("", r.getString("better"))
        assertEquals("aujourd'hui nous faire le décapage", r.getString("heard"))
    }

    @Test fun storiesAndTestsCarryTheirDateAndWords() {
        val o = report()
        val r = o.getJSONArray("raconte").getJSONObject(0)
        assertEquals("2026-12-20", r.getString("date"))
        assertEquals("Aujourd'hui, j'ai visité le chantier.", r.getString("better"))
        val t = o.getJSONArray("tests").getJSONObject(0)
        assertEquals("2026-12-20", t.getString("date"))
        assertEquals(160, t.getInt("words"))
        assertEquals(170, t.getInt("seconds"))
        assertEquals(9, t.getInt("pauses"))
        assertEquals("bonjour, cette semaine \"nous\" avons\nmangé", t.getString("transcript"))
    }

    private fun bare(w: Week) = JSONObject(Report.weekly("2026-W52", w, emptyList(), emptyList(), emptyList(), emptyList()))

    @Test fun nothingToCompareIsNullNotZero() {
        val o = bare(week.copy(wpmDelta = null, pausesPerMinDeltaPct = null))
        assertEquals(54, o.getJSONObject("wpm").getInt("value"))
        assertTrue(o.getJSONObject("wpm").has("delta"))
        assertTrue(o.getJSONObject("wpm").isNull("delta"))
        assertTrue(o.getJSONObject("pauses").has("perMinDeltaPct"))
        assertTrue(o.getJSONObject("pauses").isNull("perMinDeltaPct"))
    }

    @Test fun anEmptyWeekStillHasEveryListAndNoFalseNumbers() {
        val o = bare(Week(List(7) { 0 }, 0, 0, null, null, null, 0, 7, 0.0, null))
        for ((obj, key) in listOf("wpm" to "value", "wpm" to "delta", "pauses" to "perMinDeltaPct", "pauses" to "perMin")) {
            assertTrue("$obj.$key", o.getJSONObject(obj).has(key))
            assertTrue("$obj.$key", o.getJSONObject(obj).isNull(key))
        }
        assertEquals(0.0, o.getJSONObject("wpm").getDouble("spokenMinutes"), 0.0)
        for (k in listOf("corrections", "toCheck", "raconte", "tests")) assertEquals(0, o.getJSONArray(k).length())
    }

    @Test fun theTeacherSeesFirstTriesConversationsAndUnusableAnswers() {
        val d = LocalDate.of(2026, 12, 23)
        val more = Details(
            lessons = listOf(LessonLine(d, 101, "الضمائر")),
            nextLesson = 102,
            tries = listOf(
                TryRow(d, Tries.LESSON, 101, "On commence demain.", "on commencer demain", true, Verdict(VerdictKind.ERROR, "On commence demain.", "الفعل يتغيّر.")),
                TryRow(d, Tries.LESSON, 101, "On commence demain.", "on commence demain"),
            ),
            talks = listOf(TalkLine(d, "نتائج الاختبارات", "TALK", false, -1, listOf(Turn(false, "Bonjour."), Turn(true, "chaque 20 mètres")))),
            unreadable = listOf(BadAnswer(d, "bilan", "max_tokens", "{")),
        )
        val week = Stats.week(emptyList(), d, d)
        val o = org.json.JSONObject(Report.weekly("2026-W52", week, emptyList(), emptyList(), emptyList(), emptyList(), more))
        val t = o.getJSONArray("tries")
        assertEquals("on commencer demain", t.getJSONObject(0).getString("heard"))
        assertEquals(true, t.getJSONObject(0).getBoolean("first"))
        assertEquals("error", t.getJSONObject(0).getString("verdict"))
        assertEquals(true, t.getJSONObject(1).isNull("verdict"))
        val talk = o.getJSONArray("talks").getJSONObject(0)
        assertEquals(false, talk.getBoolean("reviewed"))
        assertEquals(true, talk.isNull("errorLines"))
        assertEquals("Moi: chaque 20 mètres", talk.getJSONArray("lines").getString(1))
        assertEquals(102, o.getInt("nextLesson"))
        assertEquals("max_tokens", o.getJSONArray("unreadable").getJSONObject(0).getString("stop"))
    }

    // R62: the week in progress

    @Test fun aWeekInProgressSaysHowFarItGoesAndLeavesTheDaysToComeNull() {
        val wednesday = LocalDate.of(2027, 1, 6)
        val more = Details(asOf = wednesday, daysMeasured = Report.daysMeasured(LocalDate.of(2027, 1, 4), wednesday), lightDays = listOf(LocalDate.of(2027, 1, 5)))
        val o = JSONObject(Report.weekly("2027-W01", week, emptyList(), emptyList(), emptyList(), emptyList(), more))
        assertEquals("2027-01-06", o.getString("asOf"))
        val perDay = o.getJSONObject("minutes").getJSONArray("perDay")
        assertEquals(listOf(32, 30, 35), (0 until 3).map { perDay.getInt(it) })
        assertTrue((3 until 7).all { perDay.isNull(it) })
        assertEquals("2027-01-05", o.getJSONArray("lightDays").getString(0))
    }

    @Test fun daysMeasuredStayWithinTheWeek() {
        val monday = LocalDate.of(2027, 1, 4)
        assertEquals(1, Report.daysMeasured(monday, monday))
        assertEquals(7, Report.daysMeasured(monday, monday.plusDays(6)))
        assertEquals(7, Report.daysMeasured(monday, monday.plusDays(20)))
        assertEquals(0, Report.daysMeasured(monday, monday.minusDays(1)))
    }

    @Test fun aFinishedWeekIsMeasuredWholeByDefault() {
        val o = report()
        assertTrue(o.isNull("asOf"))
        assertEquals(0, o.getJSONArray("lightDays").length())
        val perDay = o.getJSONObject("minutes").getJSONArray("perDay")
        assertTrue((0 until 7).none { perDay.isNull(it) })
    }
}
