package ci.aidibi.cap

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class FamilyBoardTest {
    private val friday = LocalDate.of(2027, 1, 1) // in the week of Monday 28 December to Sunday 3 January, 2026-W53

    /** This week up to Friday: Saturday and Sunday are not measured yet (null), Wednesday was a light day. */
    private val thisWeek = """
        {"week":"2026-W53","asOf":"2027-01-01",
         "minutes":{"perDay":[12,30,0,18,9,null,null],"total":69},
         "corrections":[{"said":"je besoin","better":"j'ai besoin","why":"الفعل ناقص"}],
         "talks":[
           {"date":"2026-12-28","scenario":"السوق","kind":"TALK","reviewed":true,"errorLines":1,"lines":["Moi: Bonjour","Lui: Bonjour madame"]},
           {"date":"2026-12-29","scenario":"التاكسي","kind":"TALK","reviewed":true,"errorLines":0,"lines":["Moi: À la gare"]},
           {"date":"2026-12-30","scenario":"الصيدلية","kind":"TALK","reviewed":false,"errorLines":null,"lines":["Moi: Merci"]},
           {"date":"2026-12-31","scenario":"الجيران","kind":"MAKEUP","reviewed":true,"errorLines":0,"lines":["Moi: Bonsoir"]},
           {"date":"2027-01-01","scenario":"المدرسة","kind":"TALK","reviewed":true,"errorLines":2,"lines":["Moi: Il a des devoirs ?"]}
         ],
         "lightDays":["2026-12-30"]}
    """.trimIndent()

    private val lastWeek = """
        {"week":"2026-W52","asOf":"2026-12-27",
         "minutes":{"perDay":[15,15,0,15,20,15,16],"total":96},
         "talks":[{"date":"2026-12-24","lines":[]},{"date":"2026-12-26","lines":[]},{"date":"2026-12-27","lines":[]}],
         "lightDays":[]}
    """.trimIndent()

    @Test fun theTwoWeeksReadEndOnSundays() {
        assertEquals(listOf(LocalDate.of(2027, 1, 3), LocalDate.of(2026, 12, 27)), FamilyBoard.weekEnds(friday))
        // On a Sunday, the week in progress ends today.
        assertEquals(listOf(LocalDate.of(2027, 1, 3), LocalDate.of(2026, 12, 27)), FamilyBoard.weekEnds(LocalDate.of(2027, 1, 3)))
        assertEquals(LocalDate.of(2027, 1, 10), FamilyBoard.weekEnds(LocalDate.of(2027, 1, 4))[0])
        assertEquals(listOf("reports/wife/2026-W53.json", "reports/wife/2026-W52.json"), FamilyBoard.paths(Profiles.WIFE, friday))
        assertEquals(listOf("reports/2026-W53.json", "reports/2026-W52.json"), FamilyBoard.paths(Profiles.OWNER, friday))
    }

    @Test fun aRowFromThisWeekAndTheWeekBefore() {
        val r = FamilyBoard.row("wife", thisWeek, lastWeek, friday)
        assertTrue(r.arrived)
        assertTrue(r.talkedToday)
        assertEquals(7, r.streak) // Friday back to last Saturday, across the two reports; not last Friday (no talk on the 25th)
        assertEquals(69, r.weekMinutes) // the nulls of the days to come count for nothing
        assertEquals(1, r.lightDays)
        assertEquals(LocalDate.of(2027, 1, 1), r.asOf)
    }

    @Test fun theStreakEndsTodayOrYesterday() {
        // Saturday, nothing sent since Friday: no talk today, the streak still holds.
        val saturday = FamilyBoard.row("wife", thisWeek, lastWeek, friday.plusDays(1))
        assertFalse(saturday.talkedToday)
        assertEquals(7, saturday.streak)
        // Sunday: nor yesterday, it is broken.
        assertEquals(0, FamilyBoard.row("wife", thisWeek, lastWeek, friday.plusDays(2)).streak)
    }

    @Test fun onMondayOnlyLastWeekHasArrived() {
        val monday = LocalDate.of(2026, 12, 28)
        val r = FamilyBoard.row("wife", null, lastWeek, monday)
        assertTrue(r.arrived)
        assertFalse(r.talkedToday)
        assertEquals(2, r.streak) // Sunday and Saturday
        assertEquals(0, r.weekMinutes)
        assertEquals(0, r.lightDays)
        assertEquals(LocalDate.of(2026, 12, 27), r.asOf)
    }

    @Test fun nothingArrivedYet() {
        assertEquals(BoardRow("wife", arrived = false), FamilyBoard.row("wife", null, null, friday))
        assertEquals(BoardRow("wife", arrived = false), FamilyBoard.row("wife", "not json", "[]", friday))
    }

    @Test fun oddValuesAreSkippedNotCounted() {
        val odd = """{"asOf":null,"minutes":{"perDay":[null,5,"7",null,10.0]},"talks":[{"date":"hier"},{},"x",{"date":"2027-01-01"}],"lightDays":["x",3]}"""
        val r = FamilyBoard.row("owner", odd, null, friday)
        assertEquals(15, r.weekMinutes)
        assertTrue(r.talkedToday)
        assertEquals(1, r.streak)
        assertEquals(0, r.lightDays)
        assertNull(r.asOf)
        assertEquals(0, FamilyBoard.row("owner", "{}", null, friday).weekMinutes)
    }

    @Test fun theDigestKeepsTheBoardAndNothingPrivate() {
        val d = FamilyBoard.digest(thisWeek)!!
        for (word in listOf("corrections", "besoin", "lines", "Moi", "scenario", "السوق")) assertFalse(word, d.contains(word))
        assertEquals(FamilyBoard.row("wife", thisWeek, lastWeek, friday), FamilyBoard.row("wife", d, FamilyBoard.digest(lastWeek), friday))
        val o = JSONObject(d)
        assertEquals("2026-W53", o.getString("week"))
        assertTrue(o.getJSONObject("minutes").getJSONArray("perDay").isNull(6))
        assertNull(FamilyBoard.digest(null))
        assertNull(FamilyBoard.digest("<html>"))
    }

    /** The board reads the report as [Report.weekly] writes it: a week in progress, measured up to Friday. */
    @Test fun aRowFromARealReport() {
        val week = Week(listOf(12, 30, 0, 18, 9, 0, 0), 69, 2, null, null, null, 1, 5, 0.0, null)
        val talk = TalkLine(friday, "المدرسة", Db.KIND_TALK, true, 0, listOf(Turn(true, "Bonjour madame")))
        val report = Report.weekly(
            "2026-W53", week, listOf(Point("je besoin", "j'ai besoin", "")), emptyList(), emptyList(), emptyList(),
            Details(talks = listOf(talk), asOf = friday, daysMeasured = 5, lightDays = listOf(friday.minusDays(2)), talkDays = listOf(friday)),
        )
        val r = FamilyBoard.row("owner", report, null, friday)
        assertEquals(BoardRow("owner", arrived = true, talkedToday = true, streak = 1, weekMinutes = 69, lightDays = 1, asOf = friday), r)
        assertFalse(FamilyBoard.digest(report)!!.contains("Bonjour"))
        // A conversation that did not do the day's step (one line, or a practice one) gives no tick.
        val noStep = Report.weekly("2026-W53", week, emptyList(), emptyList(), emptyList(), emptyList(), Details(talks = listOf(talk), asOf = friday, daysMeasured = 5))
        assertFalse(FamilyBoard.row("owner", noStep, null, friday).talkedToday)
    }

    @Test fun theBoardFromWhatAFetchKept() {
        val members = listOf(FamilyMember("owner", "work"), FamilyMember("wife", "home"))
        val cache = FamilyBoard.cache(
            members,
            mapOf(
                "reports/2026-W53.json" to null,
                "reports/2026-W52.json" to FamilyBoard.digest(lastWeek),
                "reports/wife/2026-W53.json" to FamilyBoard.digest(thisWeek),
                "reports/wife/2026-W52.json" to FamilyBoard.digest(lastWeek),
            ),
        )
        val rows = FamilyBoard.rows(cache, friday)
        assertEquals(listOf("owner", "wife"), rows.map { it.id })
        assertEquals(0, rows[0].weekMinutes)
        assertEquals(LocalDate.of(2026, 12, 27), rows[0].asOf)
        assertEquals(FamilyBoard.row("wife", thisWeek, lastWeek, friday), rows[1])
        // A week later the kept reports are last week's and the one before: this week has not been fetched yet.
        val later = FamilyBoard.rows(cache, friday.plusDays(7))
        assertFalse(later[0].arrived)
        assertEquals(0, later[1].weekMinutes)
        assertEquals(LocalDate.of(2027, 1, 1), later[1].asOf)
    }

    @Test fun noBoardForAFamilyOfOneOrBeforeAnyFetch() {
        assertTrue(FamilyBoard.rows("", friday).isEmpty())
        assertTrue(FamilyBoard.rows(FamilyBoard.cache(listOf(FamilyMember("owner", "work")), emptyMap()), friday).isEmpty())
        // A member of a newer app's family that this one does not know is left out.
        val cache = FamilyBoard.cache(listOf(FamilyMember("owner", "work"), FamilyMember("child9", "school")), emptyMap())
        assertTrue(FamilyBoard.rows(cache, friday).isEmpty())
    }

    // family.json (R70)

    @Test fun theFamilyAlwaysHasTheOwnerFirst() {
        assertEquals(listOf(FamilyMember("owner", "work")), SyncReq.family(null))
        assertEquals(listOf(FamilyMember("owner", "work")), SyncReq.family("oops"))
        assertEquals(
            listOf(FamilyMember("owner", "work"), FamilyMember("wife", "home")),
            SyncReq.family("""{"members":[{"id":"wife","track":"home"},{"id":"owner","track":"work"},{"id":"wife"},{"track":"x"},"y"]}"""),
        )
    }

    @Test fun addingAMemberKeepsEverythingElse() {
        val first = SyncReq.familyWith(null, Profiles.WIFE)
        assertEquals(listOf(FamilyMember("owner", "work"), FamilyMember("wife", "home")), SyncReq.family(first))
        // Shown a second time: nothing changes, so nothing is written.
        assertEquals(first, SyncReq.familyWith(first, Profiles.WIFE))

        val theirs = """{"note":"kept","members":[{"id":"wife","track":"work","since":"2027-01-01"},{"id":"child9","track":"school"}]}"""
        val o = JSONObject(SyncReq.familyWith(theirs, Profiles.WIFE))
        assertEquals("kept", o.getString("note"))
        val m = o.getJSONArray("members")
        assertEquals(3, m.length())
        assertEquals("owner", m.getJSONObject(0).getString("id"))
        assertEquals("work", m.getJSONObject(0).getString("track"))
        assertEquals("home", m.getJSONObject(1).getString("track")) // her track, corrected
        assertEquals("2027-01-01", m.getJSONObject(1).getString("since"))
        assertEquals("child9", m.getJSONObject(2).getString("id"))
    }

    private class Fake(vararg answers: Resp) : Http() {
        private val left = ArrayDeque(answers.toList())
        val bodies = mutableListOf<String>()

        override fun get(url: String, headers: Map<String, String>): Resp = left.removeFirst()

        override fun put(url: String, headers: Map<String, String>, body: String): Resp {
            bodies.add(body)
            return left.removeFirst()
        }
    }

    private fun getBody(text: String, sha: String) =
        JSONObject().put("sha", sha).put("content", Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))).toString()

    private fun sent(body: String) = String(Base64.getDecoder().decode(JSONObject(body).getString("content")), Charsets.UTF_8)

    @Test fun updateReadsChangesAndWritesWithTheSha() {
        val fake = Fake(Resp(200, getBody("""{"members":[{"id":"owner","track":"work"}]}""", "s1")), Resp(200, "{}"))
        Sync("tok", "me/data", fake).update(SyncReq.FAMILY_PATH, "Cap family wife") { SyncReq.familyWith(it, Profiles.WIFE) }
        assertEquals("s1", JSONObject(fake.bodies[0]).getString("sha"))
        assertEquals(2, SyncReq.family(sent(fake.bodies[0])).size)
    }

    @Test fun updateOfANewFileAndOfAnUnchangedOne() {
        val fresh = Fake(Resp(404, "{}"), Resp(201, "{}"))
        Sync("tok", "me/data", fresh).update("family.json", "m") { SyncReq.familyWith(it, Profiles.WIFE) }
        assertFalse(JSONObject(fresh.bodies[0]).has("sha"))

        val same = SyncReq.familyWith(null, Profiles.WIFE)
        val unchanged = Fake(Resp(200, getBody(same, "s1")))
        Sync("tok", "me/data", unchanged).update("family.json", "m") { SyncReq.familyWith(it, Profiles.WIFE) }
        assertTrue(unchanged.bodies.isEmpty())
    }

    @Test fun updateAfterARaceReadsAndChangesAgainOnce() {
        val other = """{"members":[{"id":"owner","track":"work"},{"id":"child9","track":"school"}]}"""
        val raced = Fake(Resp(404, "{}"), Resp(409, "{}"), Resp(200, getBody(other, "s2")), Resp(200, "{}"))
        Sync("tok", "me/data", raced).update("family.json", "m") { SyncReq.familyWith(it, Profiles.WIFE) }
        assertEquals("s2", JSONObject(raced.bodies[1]).getString("sha"))
        assertEquals(listOf("owner", "child9", "wife"), SyncReq.family(sent(raced.bodies[1])).map { it.id })

        val twice = Fake(Resp(404, "{}"), Resp(422, "{}"), Resp(404, "{}"), Resp(422, "{}"))
        val why = try {
            Sync("tok", "me/data", twice).update("family.json", "m") { SyncReq.familyWith(it, Profiles.WIFE) }
            "no error"
        } catch (e: ApiError) {
            e.userMessageAr
        }
        assertTrue(why, why.contains("422"))
    }

    @Test fun talkDaysWinOverTheConversationsWhenTheReportHasThem() {
        val today = java.time.LocalDate.of(2027, 1, 3) // a Sunday: the owner's test, not a conversation
        val report = """{"asOf":"2027-01-03","minutes":{"perDay":[30,31,30,32,30,33,12]},"talks":[{"date":"2027-01-02"}],"talkDays":["2026-12-28","2026-12-29","2026-12-30","2026-12-31","2027-01-01","2027-01-02","2027-01-03"]}"""
        val row = FamilyBoard.row("owner", report, null, today)
        assertTrue(row.talkedToday)
        assertEquals(7, row.streak)
        assertEquals(row, FamilyBoard.row("owner", FamilyBoard.digest(report), null, today))
    }
}
