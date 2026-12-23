package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject

/** One line of a conversation: [fromMe] is him, otherwise the other person (played by Claude). */
data class Turn(val fromMe: Boolean, val fr: String)

/** The other person's next line, with its Arabic meaning ("" if Claude gave none). */
data class Reply(val fr: String, val ar: String)

/** One correction: what he said, the correct form, and the reason in Arabic. */
data class Point(val saidFr: String, val betterFr: String, val whyAr: String)

/**
 * The review after a session: at most 3 sure corrections, phrases to learn, what Claude was not sure of («للتحقق»),
 * and [errorLines], how many of his lines hold an error Claude is sure of (-1 when Claude did not say).
 */
data class Bilan(val points: List<Point>, val chunks: List<Phrase>, val unsure: List<String>, val errorLines: Int = -1)

/** The better version of his evening story, at most 3 sure corrections, and what Claude was not sure of («للتحقق»). */
data class Raconte(val betterFr: String, val points: List<Point>, val unsure: List<String> = emptyList())

/** Claude's text and its stop_reason («end_turn», «max_tokens» when it was cut short). */
data class Answer(val text: String, val stop: String)

/**
 * How a request is answered. Thinking is counted inside max_tokens, so an analysis gets room for both (a tight
 * limit cut the reviews of 22 Dec). LIVE: he waits for the other side's next line, so nothing is thought up
 * front. DEEP: a review, a story, a verdict or the grammar of a sentence. The second number is for the one retry.
 */
enum class Think(val type: String, val effort: String, val maxTokens: Int, val retryTokens: Int) {
    LIVE("between_tools", "low", 1_200, 2_400),
    DEEP("adaptive", "medium", 8_000, 16_000),
}

/**
 * Reads Claude's answers. Pure, so it is tested on recorded text. Every function returns a usable result or
 * throws [ApiError] with an Arabic message; nothing else escapes.
 */
object ClaudeParse {
    private const val MAX_POINTS = 3
    private const val MAX_PHRASES = 5

    /** An answer that cannot be used: [Claude] asks once more, then keeps it for the weekly review. */
    private fun bad() = ApiError(Txt.CLAUDE_BAD_ANSWER, unreadable = true)

    /** Mon jour: {"phrases":[{"fr","ar"}]}, at most 5; none usable is an error. */
    fun phrases(raw: String): List<Phrase> = told(raw, emptySet()).map { it.first }

    /**
     * Mon jour's phrases with their breakdowns, which come in the same answer: null for a phrase whose pieces are
     * missing or do not fit, and it is then taken apart when he asks.
     */
    fun told(raw: String, lessons: Set<Int>): List<Pair<Phrase, Breakdown?>> = read(raw) { o ->
        objects(o.optJSONArray("phrases")).mapNotNull { p ->
            val fr = str(p, "fr")
            val ar = str(p, "ar")
            if (fr == null || ar == null) null else Phrase(fr, ar) to Explained.read(p, fr, ar, lessons)
        }.take(MAX_PHRASES).ifEmpty { throw bad() }
    }

    /** {"verdict":"ok|other|error|check","better":"…","why":"…"}. A mistake without its right form is a doubt. */
    fun verdict(raw: String): Verdict = read(raw) { o ->
        val kind = VerdictKind.of(str(o, "verdict")?.lowercase()) ?: throw bad()
        val better = str(o, "better") ?: ""
        val why = str(o, "why") ?: ""
        when {
            kind == VerdictKind.OK -> Verdict(kind)
            kind == VerdictKind.ERROR && (better.isEmpty() || why.isEmpty()) -> Verdict(VerdictKind.CHECK, better, why)
            else -> Verdict(kind, better, why)
        }
    }

    /** One sentence taken apart, as [Explained.read] reads it. */
    fun explained(raw: String, fr: String, ar: String, lessons: Set<Int>): Breakdown = read(raw) { o ->
        Explained.read(o, fr, ar, lessons) ?: throw bad()
    }

    /** Talk and SOS: {"fr","ar"}; "fr" is required. */
    fun reply(raw: String): Reply = read(raw) { o ->
        Reply(str(o, "fr") ?: throw bad(), str(o, "ar") ?: "")
    }

    /**
     * {"points":[{"said","better","why"}], "chunks":[{"fr","ar"}], "unsure":["…"], "errorLines": n}. Empty lists mean
     * nothing to correct. "errorLines" is at least the number of sure points kept (each is a line with an error)
     * and at most [myLines] (his lines in the talk); missing or not a whole number from 0 up, it is -1, and the
     * review then shows no count of lines without error.
     */
    fun bilan(raw: String, myLines: Int): Bilan = read(raw) { o ->
        val points = points(o.optJSONArray("points"))
        val counted = count(o.opt("errorLines"), myLines)
        Bilan(
            points,
            phraseList(o.optJSONArray("chunks")).take(MAX_PHRASES),
            strings(o.optJSONArray("unsure")),
            if (counted < 0) -1 else minOf(maxOf(counted, points.size), maxOf(0, myLines)),
        )
    }

    fun bilan(raw: String): Bilan = bilan(raw, Int.MAX_VALUE)

    /** {"better":"…","points":[…],"unsure":["…"]}; "better" is required. */
    fun raconte(raw: String): Raconte = read(raw) { o ->
        Raconte(str(o, "better") ?: throw bad(), points(o.optJSONArray("points")), strings(o.optJSONArray("unsure")))
    }

    /**
     * The answer of a Messages API body: every text block, joined (thinking blocks are left out), and why Claude
     * stopped. A refusal has no usable text and asking again would not help.
     */
    fun answer(body: String): Answer {
        val o = try {
            JSONObject(body)
        } catch (e: Exception) {
            throw bad()
        }
        val stop = o.opt("stop_reason") as? String ?: ""
        if (stop == "refusal") throw ApiError(Txt.CLAUDE_REFUSED)
        val blocks = o.optJSONArray("content") ?: throw bad()
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            if (b.optString("type") == "text") sb.append(b.opt("text") as? String ?: "")
        }
        return Answer(sb.toString(), stop)
    }

    fun text(body: String): String = answer(body).text

    /** A refused request, in Arabic, naming the Claude key when the key is the cause. */
    fun error(code: Int, body: String): ApiError = ApiError(
        when {
            code == 401 || code == 403 -> Txt.CLAUDE_BAD_KEY
            code == 429 -> Txt.CLAUDE_LIMIT
            code == 400 && body.contains("credit balance", ignoreCase = true) -> Txt.CLAUDE_NO_CREDIT
            code == 529 || code >= 500 -> Txt.CLAUDE_BUSY
            else -> "${Txt.CLAUDE_ERROR} $code"
        }
    )

    /** The JSON object between the first '{' and the last '}', as Masarif's Reader cuts it. */
    private fun <T> read(raw: String, build: (JSONObject) -> T): T {
        try {
            val a = raw.indexOf('{')
            val z = raw.lastIndexOf('}')
            if (a < 0 || z <= a) throw bad()
            return build(JSONObject(raw.substring(a, z + 1)))
        } catch (e: ApiError) {
            throw e
        } catch (e: Exception) {
            throw bad()
        }
    }

    private fun str(o: JSONObject, name: String): String? = (o.opt(name) as? String)?.trim()?.takeIf { it.isNotEmpty() }

    private fun objects(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    /** Phrases with both sides; others are dropped. */
    private fun phraseList(a: JSONArray?): List<Phrase> = objects(a).mapNotNull { o ->
        val fr = str(o, "fr")
        val ar = str(o, "ar")
        if (fr == null || ar == null) null else Phrase(fr, ar)
    }

    /**
     * The first 3 complete points that change something. Claude puts the most useful first. A point whose
     * better form differs from what he said only by capitals or punctuation is no correction of speech.
     */
    private fun points(a: JSONArray?): List<Point> = objects(a).mapNotNull { o ->
        val said = str(o, "said")
        val better = str(o, "better")
        val why = str(o, "why")
        if (said == null || better == null || why == null || spoken(said) == spoken(better)) null else Point(said, better, why)
    }.take(MAX_POINTS)

    /** A whole number from 0 up, at most [max]; anything else (missing, negative, a fraction, words) is -1. */
    private fun count(v: Any?, max: Int): Int {
        val n = when (v) {
            is Number -> {
                val d = v.toDouble()
                if (d >= 0 && d == Math.floor(d) && d <= Int.MAX_VALUE) d.toInt() else -1
            }
            is String -> v.trim().toIntOrNull() ?: -1
            else -> -1
        }
        return if (n < 0) -1 else minOf(n, maxOf(0, max))
    }

    private fun strings(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { (a.opt(it) as? String)?.trim()?.takeIf { s -> s.isNotEmpty() } }

    /** What is heard: lower case, punctuation and spacing ignored (accents and letters kept). */
    private fun spoken(s: String): String = s.lowercase().replace(Regex("[\\p{P}\\p{S}\\s]+"), " ").trim()
}

/** The Messages API request. Pure, so the key check and the body are tested. */
object ClaudeReq {
    const val ENDPOINT = "https://api.anthropic.com/v1/messages"
    const val MODEL = "claude-sonnet-5-5"
    const val VERSION = "2023-06-01"

    /** A missing key, or a pasted one with a line break or Arabic letters (which would crash the request), is refused here. */
    fun headers(key: String): Map<String, String> {
        val k = key.trim()
        if (k.isEmpty()) throw ApiError(Txt.CLAUDE_NO_KEY)
        if (k.any { it !in '!'..'~' }) throw ApiError(Txt.CLAUDE_BAD_KEY)
        return mapOf("x-api-key" to k, "anthropic-version" to VERSION, "content-type" to "application/json")
    }

    fun body(system: String, prompt: String, think: Think = Think.DEEP, maxTokens: Int = think.maxTokens): String = JSONObject()
        .put("model", MODEL)
        .put("max_tokens", maxTokens)
        .put("thinking", JSONObject().put("type", think.type)) // this model refuses "disabled"
        .put("output_config", JSONObject().put("effort", think.effort))
        .put("system", system)
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        .toString()

    /**
     * «اختبار المفاتيح»: one real message of one token with the app's [MODEL], so the test fails as a lesson
     * would: a wrong model id, an empty credit balance, a refused key.
     */
    fun probe(): String = JSONObject()
        .put("model", MODEL)
        .put("max_tokens", 1)
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", "Bonjour")))
        .toString()
}

/**
 * The brain. Every request carries the whole teacher file in its system prompt, and the grammar he has been
 * taught ([grammar], see [Prompts.grammar]; [lessons] are the ids it may name). Blocking calls: run them off the main thread. They throw [Offline]
 * when the network fails, or [ApiError] with an Arabic message. An answer cut short or not in the form asked for
 * is asked for once more with more room; still unreadable, it goes to [onBad] (task, stop reason, text) so that
 * the weekly review sees what happened.
 */
class Claude(
    private val key: String,
    private val teacher: Teacher,
    private val http: Http = Http(),
    private val grammar: String = "",
    private val lessons: Set<Int> = emptySet(),
    private val deepHttp: Http = Http(readMs = DEEP_READ_MS),
    private val onBad: (String, String, String) -> Unit = { _, _, _ -> },
) {
    /** The day's phrases, each with its breakdown when Claude gave a usable one. */
    fun monJour(dayAr: String): List<Pair<Phrase, Breakdown?>> =
        ask(Prompts.MON_JOUR, Prompts.monJour(dayAr), Think.DEEP) { ClaudeParse.told(it, lessons) }

    /** What he said against what was asked: [askAr] is what he was asked to say, in Arabic. */
    fun verdict(targetFr: String, askAr: String, heardFr: String, unclear: List<String>): Verdict =
        ask(Prompts.CHECK, Prompts.check(targetFr, askAr, heardFr, unclear), Think.DEEP) { ClaudeParse.verdict(it) }

    /** Why [fr] is built as it is, piece by piece. */
    fun explain(fr: String, ar: String): Breakdown =
        ask(Prompts.EXPLAIN, Prompts.explain(fr, ar), Think.DEEP) { ClaudeParse.explained(it, fr, ar, lessons) }

    fun talk(s: Scenario, lesson: Lesson?, history: List<Turn>): Reply =
        ask(Prompts.TALK, Prompts.talk(s, lesson, history), Think.LIVE) { ClaudeParse.reply(it) }

    /**
     * The French for what he said in Arabic, as his answer to the last line of [history]; without Claude's
     * Arabic, his own words stand for its meaning.
     */
    fun sos(ar: String, s: Scenario, history: List<Turn> = emptyList()): Phrase {
        val r = ask(Prompts.SOS, Prompts.sos(ar, s, history), Think.LIVE) { ClaudeParse.reply(it) }
        return Phrase(r.fr, r.ar.ifEmpty { ar.trim() })
    }

    fun bilan(history: List<Turn>, lesson: Lesson?): Bilan =
        ask(Prompts.BILAN, Prompts.bilan(history, lesson), Think.DEEP) { t -> ClaudeParse.bilan(t, history.count { it.fromMe }) }

    fun raconte(heardFr: String): Raconte = ask(Prompts.RACONTE, Prompts.raconte(heardFr), Think.DEEP) { ClaudeParse.raconte(it) }

    private fun <T> ask(task: String, prompt: String, think: Think, parse: (String) -> T): T {
        val system = Prompts.system(teacher, task, grammar)
        return try {
            once(task, system, prompt, think, think.maxTokens, last = false, parse)
        } catch (e: ApiError) {
            if (!e.unreadable) throw e
            once(task, system, prompt, think, think.retryTokens, last = true, parse)
        }
    }

    private fun <T> once(task: String, system: String, prompt: String, think: Think, maxTokens: Int, last: Boolean, parse: (String) -> T): T {
        val h = if (think == Think.DEEP) deepHttp else http
        val resp = try {
            h.post(ClaudeReq.ENDPOINT, ClaudeReq.headers(key), ClaudeReq.body(system, prompt, think, maxTokens))
        } catch (e: Offline) {
            if (!e.slow) throw e
            onBad(task, "timeout", "")
            throw ApiError(Txt.CLAUDE_SLOW)
        }
        if (resp.code != 200) throw ClaudeParse.error(resp.code, resp.body)
        var stop = "?"
        var text = resp.body
        try {
            val a = ClaudeParse.answer(resp.body)
            stop = a.stop
            text = a.text
            // A cut answer is never used, even when what came of it happens to read.
            if (a.stop == "max_tokens") throw ApiError(Txt.CLAUDE_CUT, unreadable = true)
            return parse(a.text)
        } catch (e: ApiError) {
            if (e.unreadable && last) onBad(task, stop, text.take(MAX_BAD))
            throw e
        }
    }

    private companion object {
        /** An analysis thinks before it writes: it gets three minutes. */
        const val DEEP_READ_MS = 180_000
        const val MAX_BAD = 1_500
    }
}
