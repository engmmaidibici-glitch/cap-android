package ci.aidibi.cap

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportTest {
    private val week = Week(listOf(32, 30, 35, 30, 26, 33, 8), 194, 5, 54, 6, -12, 5, 7)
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
            setOf("week", "minutes", "daysMet", "wpm", "pauses", "missions", "corrections", "toCheck", "raconte", "tests"),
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
        assertEquals(-12, o.getJSONObject("pauses").getInt("perMinDeltaPct"))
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

    @Test fun anEmptyWeekStillHasEveryList() {
        val o = JSONObject(Report.weekly("2026-W52", Week(List(7) { 0 }, 0, 0, 0, 0, 0, 0, 7), emptyList(), emptyList(), emptyList(), emptyList()))
        for (k in listOf("corrections", "toCheck", "raconte", "tests")) assertEquals(0, o.getJSONArray(k).length())
    }
}
