package ci.aidibi.cap

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class SyncTest {
    private val arabic = "{\"note\":{\"textAr\":\"أحسنت هذا الأسبوع، راجع الماضي\"}}"

    private fun getBody(text: String, sha: String = "abc123"): String {
        // GitHub wraps the base64 text in lines.
        val wrapped = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)).chunked(20).joinToString("\n") + "\n"
        return JSONObject().put("name", "teacher.json").put("sha", sha).put("encoding", "base64").put("content", wrapped).toString()
    }

    private class Fake(vararg answers: Resp) : Http() {
        private val left = ArrayDeque(answers.toList())
        val calls = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        var headers: Map<String, String> = emptyMap()

        override fun get(url: String, headers: Map<String, String>): Resp {
            calls.add("GET $url")
            this.headers = headers
            return left.removeFirst()
        }

        override fun put(url: String, headers: Map<String, String>, body: String): Resp {
            calls.add("PUT $url")
            bodies.add(body)
            this.headers = headers
            return left.removeFirst()
        }
    }

    private fun failure(block: () -> Unit): String = try {
        block()
        "no error"
    } catch (e: ApiError) {
        e.userMessageAr
    }

    @Test
    fun putBodyEncodesAndSendsShaOnlyWhenGiven() {
        val content = arabic.repeat(5).toByteArray(Charsets.UTF_8)
        val body = JSONObject(SyncReq.putBody(content, "Cap report 2026-W51", null))
        assertEquals("Cap report 2026-W51", body.getString("message"))
        val b64 = body.getString("content")
        assertFalse(b64.contains('\n'))
        assertEquals(arabic.repeat(5), String(Base64.getDecoder().decode(b64), Charsets.UTF_8))
        assertFalse(body.has("sha"))
        assertEquals("abc", JSONObject(SyncReq.putBody(content, "m", "abc")).getString("sha"))
    }

    @Test
    fun readsShaAndWrappedContent() {
        val body = getBody(arabic)
        assertEquals("abc123", SyncReq.shaOf(body))
        assertEquals(arabic, SyncReq.contentOf(body))
        assertEquals(arabic, SyncReq.contentOf(body.replace("\\n", "\\r\\n")))
        assertNull(SyncReq.shaOf("{}"))
        assertNull(SyncReq.shaOf("[]"))
    }

    @Test
    fun refusedTokenIsNamed() {
        for (code in listOf(401, 403)) {
            val sync = Sync("tok", "me/data", Fake(Resp(code, "{}")))
            assertTrue(failure { sync.get("teacher.json") }.startsWith("رمز GitHub غير صالح"))
        }
        assertTrue(failure { Sync("tok", "me/data", Fake(Resp(500, ""))).get("x") }.contains("500"))
        // A token with a line break would crash the request: refused before it is sent.
        val fake = Fake()
        assertTrue(failure { Sync("to\nk", "me/data", fake).get("x") }.startsWith("رمز GitHub غير صالح"))
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun getReadsTheFileAndAMissingOneIsNull() {
        val fake = Fake(Resp(200, getBody(arabic)), Resp(404, "{}"))
        val sync = Sync("tok", "me/data", fake)
        assertEquals(arabic, sync.get("teacher.json"))
        assertNull(sync.get("teacher.json"))
        assertEquals("GET https://api.github.com/repos/me/data/contents/teacher.json", fake.calls[0])
        assertEquals("Bearer tok", fake.headers["Authorization"])
        assertEquals("application/vnd.github+json", fake.headers["Accept"])
        assertEquals("2022-11-28", fake.headers["X-GitHub-Api-Version"])
        assertEquals("Cap", fake.headers["User-Agent"])
    }

    @Test
    fun putSendsTheCurrentShaAndRetriesOnceAfterARace() {
        val fresh = Fake(Resp(404, "{}"), Resp(201, "{}"))
        Sync("tok", "me/data", fresh).put("reports/a.json", "x".toByteArray(), "m")
        assertFalse(JSONObject(fresh.bodies[0]).has("sha"))

        val raced = Fake(Resp(200, getBody("a", "one")), Resp(409, "{}"), Resp(200, getBody("b", "two")), Resp(200, "{}"))
        Sync("tok", "me/data", raced).put("reports/a.json", "x".toByteArray(), "m")
        assertEquals("one", JSONObject(raced.bodies[0]).getString("sha"))
        assertEquals("two", JSONObject(raced.bodies[1]).getString("sha"))

        val twice = Fake(Resp(200, getBody("a")), Resp(422, "{}"), Resp(200, getBody("a")), Resp(422, "{}"))
        assertTrue(failure { Sync("tok", "me/data", twice).put("p", "x".toByteArray(), "m") }.contains("422"))
        assertEquals(4, twice.calls.size)
    }

    @Test
    fun onlyAPrivateRepoIsAccepted() {
        Sync("tok", "me/data", Fake(Resp(200, "{\"private\":true}"))).checkRepo()
        assertEquals(Txt.REPO_PUBLIC, failure { Sync("tok", "me/data", Fake(Resp(200, "{\"private\":false}"))).checkRepo() })
        assertEquals(Txt.REPO_MISSING, failure { Sync("tok", "me/data", Fake(Resp(404, "{}"))).checkRepo() })
        assertEquals(Txt.REPO_MISSING, failure { Sync("tok", "not a repo", Fake()).checkRepo() })
    }

    @Test
    fun lastSundayIsTodayOrBefore() {
        assertEquals(LocalDate.of(2026, 12, 20), SyncReq.lastSunday(LocalDate.of(2026, 12, 21)))
        assertEquals(LocalDate.of(2026, 12, 20), SyncReq.lastSunday(LocalDate.of(2026, 12, 26)))
        assertEquals(LocalDate.of(2026, 12, 27), SyncReq.lastSunday(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun aSyncSendsTheLastWeekAndTheWeekInProgress() {
        val first = LocalDate.of(2026, 12, 21)
        // Wednesday: last Sunday's week, and the one that ends next Sunday.
        assertEquals(listOf(LocalDate.of(2026, 12, 27), LocalDate.of(2027, 1, 3)), SyncReq.weeksToSend(LocalDate.of(2026, 12, 30), first))
        // Sunday: both are the same week, sent once.
        assertEquals(listOf(LocalDate.of(2027, 1, 3)), SyncReq.weeksToSend(LocalDate.of(2027, 1, 3), first))
        // A week that ended before the first day is not sent.
        assertEquals(listOf(LocalDate.of(2026, 12, 27)), SyncReq.weeksToSend(LocalDate.of(2026, 12, 23), first))
    }

    @Test
    fun reportIsUploadedOnlyWhenItChanged() {
        val first = SyncReq.hash("me/data", "{\"a\":1}")
        assertTrue(SyncReq.changed("me/data", "{\"a\":1}", ""))
        assertFalse(SyncReq.changed("me/data", "{\"a\":1}", first))
        assertTrue(SyncReq.changed("me/data", "{\"a\":2}", first))
        assertTrue(SyncReq.changed("me/other", "{\"a\":1}", first))
    }

    @Test
    fun unaskedSyncRunsAtMostEveryTenMinutes() {
        val last = 1_000_000_000L
        assertTrue(SyncReq.due(last, 0))
        assertFalse(SyncReq.due(last, last))
        assertFalse(SyncReq.due(last + 599_999, last))
        assertTrue(SyncReq.due(last + 600_000, last))
        assertTrue(SyncReq.due(last - 1, last)) // the clock was set back
    }

    @Test
    fun keyWarningStartsSevenDaysBefore() {
        val today = LocalDate.of(2026, 12, 21)
        assertNull(HomeModel.keyWarningDays(null, today))
        assertNull(HomeModel.keyWarningDays(today.plusDays(8), today))
        assertEquals(7, HomeModel.keyWarningDays(today.plusDays(7), today))
        assertEquals(0, HomeModel.keyWarningDays(today, today))
        assertEquals(-3, HomeModel.keyWarningDays(today.minusDays(3), today))
    }

    @Test
    fun keyTestSaysWhy() {
        assertEquals(Txt.KEY_WORKS, KeyCheck.claude(200))
        assertTrue(KeyCheck.claude(401).contains("مفتاح غير صالح"))
        assertTrue(KeyCheck.gemini(400, "API_KEY_INVALID").contains("مفتاح غير صالح"))
        assertEquals(Txt.KEY_WORKS, KeyCheck.gemini(200, ""))
        assertTrue(KeyCheck.failed(Txt.NO_NETWORK).contains("لا اتصال"))
    }

    /** Item 12: the Claude key test is a real message, so an empty credit or an unknown model shows there. */
    @Test
    fun claudeKeyTestNamesCreditAndModel() {
        val credit = """{"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API."}}"""
        assertTrue(KeyCheck.claude(400, credit).contains("نفد الرصيد"))
        val model = """{"type":"error","error":{"type":"not_found_error","message":"model: claude-sonnet-5-5"}}"""
        assertTrue(KeyCheck.claude(404, model).contains("النموذج"))
        assertEquals(Txt.KEY_WORKS, KeyCheck.claude(200, """{"content":[{"type":"text","text":"B"}]}"""))
    }
}
