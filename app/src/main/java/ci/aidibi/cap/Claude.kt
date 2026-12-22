package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject

/** One line of a conversation: [fromMe] is him, otherwise the other person (played by Claude). */
data class Turn(val fromMe: Boolean, val fr: String)

/** The other person's next line, with its Arabic meaning ("" if Claude gave none). */
data class Reply(val fr: String, val ar: String)

/** One correction: what he said, the correct form, and the reason in Arabic. */
data class Point(val saidFr: String, val betterFr: String, val whyAr: String)

/** The review after a session: at most 3 sure corrections, phrases to learn, and what Claude was not sure of («للتحقق»). */
data class Bilan(val points: List<Point>, val chunks: List<Phrase>, val unsure: List<String>)

/** The better version of his evening story, at most 3 sure corrections, and what Claude was not sure of («للتحقق»). */
data class Raconte(val betterFr: String, val points: List<Point>, val unsure: List<String> = emptyList())

/**
 * Reads Claude's answers. Pure, so it is tested on recorded text. Every function returns a usable result or
 * throws [ApiError] with an Arabic message; nothing else escapes.
 */
object ClaudeParse {
    private const val MAX_POINTS = 3
    private const val MAX_PHRASES = 5

    /** Mon jour: {"phrases":[{"fr","ar"}]}, at most 5; none usable is an error. */
    fun phrases(raw: String): List<Phrase> = read(raw) { o ->
        phraseList(o.optJSONArray("phrases")).take(MAX_PHRASES).ifEmpty { throw ApiError(Txt.CLAUDE_BAD_ANSWER) }
    }

    /** Talk and SOS: {"fr","ar"}; "fr" is required. */
    fun reply(raw: String): Reply = read(raw) { o ->
        Reply(str(o, "fr") ?: throw ApiError(Txt.CLAUDE_BAD_ANSWER), str(o, "ar") ?: "")
    }

    /** {"points":[{"said","better","why"}], "chunks":[{"fr","ar"}], "unsure":["…"]}. Empty lists mean nothing to correct. */
    fun bilan(raw: String): Bilan = read(raw) { o ->
        Bilan(points(o.optJSONArray("points")), phraseList(o.optJSONArray("chunks")).take(MAX_PHRASES), strings(o.optJSONArray("unsure")))
    }

    /** {"better":"…","points":[…],"unsure":["…"]}; "better" is required. */
    fun raconte(raw: String): Raconte = read(raw) { o ->
        Raconte(str(o, "better") ?: throw ApiError(Txt.CLAUDE_BAD_ANSWER), points(o.optJSONArray("points")), strings(o.optJSONArray("unsure")))
    }

    /** The answer text of a Messages API body: every text block, joined. */
    fun text(body: String): String {
        val blocks = try {
            JSONObject(body).getJSONArray("content")
        } catch (e: Exception) {
            throw ApiError(Txt.CLAUDE_BAD_ANSWER)
        }
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            if (b.optString("type") == "text") sb.append(b.opt("text") as? String ?: "")
        }
        return sb.toString()
    }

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
            if (a < 0 || z <= a) throw ApiError(Txt.CLAUDE_BAD_ANSWER)
            return build(JSONObject(raw.substring(a, z + 1)))
        } catch (e: ApiError) {
            throw e
        } catch (e: Exception) {
            throw ApiError(Txt.CLAUDE_BAD_ANSWER)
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
    const val MAX_TOKENS = 1200

    /** A missing key, or a pasted one with a line break or Arabic letters (which would crash the request), is refused here. */
    fun headers(key: String): Map<String, String> {
        val k = key.trim()
        if (k.isEmpty()) throw ApiError(Txt.CLAUDE_NO_KEY)
        if (k.any { it !in '!'..'~' }) throw ApiError(Txt.CLAUDE_BAD_KEY)
        return mapOf("x-api-key" to k, "anthropic-version" to VERSION, "content-type" to "application/json")
    }

    fun body(system: String, prompt: String): String = JSONObject()
        .put("model", MODEL)
        .put("max_tokens", MAX_TOKENS)
        .put("system", system)
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        .toString()
}

/**
 * The brain. Every request carries the whole teacher file in its system prompt. Blocking calls: run them off
 * the main thread. They throw [Offline] when the network fails, or [ApiError] with an Arabic message.
 */
class Claude(private val key: String, private val teacher: Teacher, private val http: Http = Http()) {
    fun monJour(dayAr: String): List<Phrase> = ClaudeParse.phrases(ask(Prompts.MON_JOUR, Prompts.monJour(dayAr)))

    fun talk(s: Scenario, lesson: Lesson?, history: List<Turn>): Reply =
        ClaudeParse.reply(ask(Prompts.TALK, Prompts.talk(s, lesson, history)))

    /**
     * The French for what he said in Arabic, as his answer to the last line of [history]; without Claude's
     * Arabic, his own words stand for its meaning.
     */
    fun sos(ar: String, s: Scenario, history: List<Turn> = emptyList()): Phrase {
        val r = ClaudeParse.reply(ask(Prompts.SOS, Prompts.sos(ar, s, history)))
        return Phrase(r.fr, r.ar.ifEmpty { ar.trim() })
    }

    fun bilan(history: List<Turn>, lesson: Lesson?): Bilan =
        ClaudeParse.bilan(ask(Prompts.BILAN, Prompts.bilan(history, lesson)))

    fun raconte(heardFr: String): Raconte = ClaudeParse.raconte(ask(Prompts.RACONTE, Prompts.raconte(heardFr)))

    private fun ask(task: String, prompt: String): String {
        val headers = ClaudeReq.headers(key)
        val resp = http.post(ClaudeReq.ENDPOINT, headers, ClaudeReq.body(Prompts.system(teacher, task), prompt))
        if (resp.code != 200) throw ClaudeParse.error(resp.code, resp.body)
        return ClaudeParse.text(resp.body)
    }
}
