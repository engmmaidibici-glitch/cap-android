package ci.aidibi.cap

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** What was heard, word for word. [lang] is "fr", "ar" or "other". */
data class Heard(val text: String, val unclear: List<String>, val lang: String)

/** Reads Gemini's answers. Pure, so it is tested on recorded bodies. */
object GeminiParse {
    private val LANGS = setOf("fr", "ar", "other")
    private const val DEFAULT_RATE = 24000

    /** Never throws: anything unexpected becomes the raw text, or an empty answer. */
    fun heard(body: String): Heard {
        val text = try {
            val parts = parts(body)
            parts.filter { !it.optBoolean("thought", false) }
                .joinToString("") { it.opt("text") as? String ?: "" }
                .trim()
        } catch (e: Exception) {
            ""
        }
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            null
        }
        val said = (json?.opt("heard") as? String)?.trim()
        if (json == null || said == null) return Heard(text, emptyList(), detect(text))
        val list = json.optJSONArray("unclear")
        val unclear = if (list == null) emptyList() else (0 until list.length()).mapNotNull { list.opt(it) as? String }
        val lang = json.opt("lang") as? String
        return Heard(said, unclear, if (lang != null && lang in LANGS) lang else detect(said))
    }

    /** The samples and their rate, from a WAV file or from bare little-endian PCM16. */
    fun speech(body: String): Pair<ShortArray, Int> {
        try {
            val audio = parts(body).firstNotNullOfOrNull { it.optJSONObject("inlineData") ?: it.optJSONObject("inline_data") }
                ?: throw ApiError(Txt.GEMINI_NO_AUDIO)
            val bytes = Base64.getDecoder().decode(audio.getString("data"))
            val mime = audio.optString("mimeType", audio.optString("mime_type"))
            val isWav = bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF"
            val sound = if (isWav) wav(bytes) else pcm(bytes, 0, bytes.size) to mimeRate(mime)
            if (sound.first.isEmpty()) throw ApiError(Txt.GEMINI_NO_AUDIO)
            return sound
        } catch (e: ApiError) {
            throw e
        } catch (e: Exception) {
            throw ApiError(Txt.GEMINI_NO_AUDIO)
        }
    }

    /**
     * The newest "gemini-X.Y-flash" for listening and the newest flash TTS model for the voice
     * (any TTS model if there is none). A model that is not found is an empty string.
     */
    fun pickModels(listBody: String): Pair<String, String> {
        val names = try {
            val models = JSONObject(listBody).getJSONArray("models")
            (0 until models.length()).mapNotNull { i ->
                val m = models.optJSONObject(i) ?: return@mapNotNull null
                val methods = m.optJSONArray("supportedGenerationMethods")?.toString()
                if (methods != null && !methods.contains("generateContent")) null
                else m.optString("name").removePrefix("models/")
            }
        } catch (e: Exception) {
            emptyList<String>()
        }
        val exact = Regex("^gemini-\\d+(\\.\\d+)?-flash$")
        val flash = newest(names.filter { exact.matches(it) })
        val tts = names.filter { it.contains("tts") }
        val flashTts = tts.filter {
            val words = it.split('-')
            "flash" in words && "lite" !in words && "pro" !in words
        }
        return flash to newest(flashTts.ifEmpty { tts })
    }

    fun error(code: Int, body: String): ApiError = ApiError(
        when {
            code == 400 && (body.contains("API_KEY_INVALID") || body.contains("API key")) -> Txt.GEMINI_BAD_KEY
            code == 401 || code == 403 -> Txt.GEMINI_NO_PERMISSION
            code == 429 -> Txt.GEMINI_QUOTA
            code >= 500 -> Txt.GEMINI_BUSY
            else -> "${Txt.GEMINI_ERROR} $code"
        }
    )

    /** The parts of the first candidate; none when the answer was blocked. */
    private fun parts(body: String): List<JSONObject> {
        val parts = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return emptyList()
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }
    }

    private fun detect(text: String): String {
        var arabic = 0
        var latin = 0
        for (c in text) {
            if (!c.isLetter()) continue
            when (Character.UnicodeScript.of(c.code)) {
                Character.UnicodeScript.ARABIC -> arabic++
                Character.UnicodeScript.LATIN -> latin++
                else -> {}
            }
        }
        return when {
            arabic > latin -> "ar"
            latin > 0 -> "fr"
            else -> "other"
        }
    }

    /** Highest version number first (3.10 is above 3.8), then the shortest name (not a preview). */
    private fun newest(names: List<String>): String {
        val version = Regex("-(\\d+)(?:\\.(\\d+))?-")
        fun number(name: String, group: Int) = version.find(name)?.groupValues?.get(group)?.toIntOrNull() ?: 0
        return names.maxWithOrNull(
            compareBy<String>({ number(it, 1) }, { number(it, 2) }).thenByDescending { it.length }
        ) ?: ""
    }

    private fun mimeRate(mime: String): Int =
        Regex("rate=(\\d+)").find(mime)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_RATE

    /** Walks the chunks of a WAV file: the rate from "fmt ", the samples from "data". */
    private fun wav(bytes: ByteArray): Pair<ShortArray, Int> {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var rate = DEFAULT_RATE
        var at = 12
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4, Charsets.US_ASCII)
            val size = b.getInt(at + 4)
            val start = at + 8
            val left = bytes.size - start
            if (id == "data") {
                // A streamed file may not know its own length: then the rest is sound.
                return pcm(bytes, start, if (size in 1..left) size else left) to rate
            }
            if (size < 0 || size > left) break
            if (id == "fmt " && size >= 8) rate = b.getInt(start + 4).takeIf { it > 0 } ?: DEFAULT_RATE
            at = start + size + (size and 1) // chunks are padded to even lengths
        }
        return ShortArray(0) to rate
    }

    private fun pcm(bytes: ByteArray, from: Int, length: Int): ShortArray {
        val out = ShortArray(length / 2)
        ByteBuffer.wrap(bytes, from, length).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out)
        return out
    }
}

/**
 * The ears and the voice. Blocking calls: run them off the main thread. They throw [Offline] or
 * [ApiError]. A model left null is looked up on first use; the caller may save both afterwards.
 * [quickHttp] serves a voice asked for while he waits (R52): on a weak network it gives up soon, and the
 * phone's own voice speaks instead.
 */
class Gemini(
    key: String,
    private val http: Http = Http(),
    @Volatile var flashModel: String? = null,
    @Volatile var ttsModel: String? = null,
    private val voice: String = "Kore",
    private val quickHttp: Http = Http(QUICK_CONNECT_MS, QUICK_READ_MS),
) {
    private val key = key.trim()

    /**
     * Transcribes a WAV recording exactly as said, never corrected. [quick]: with the short timeouts of a voice he
     * waits for (R52), as when checking how Gemini's own voice read a sentence (R64).
     */
    fun listen(wav: ByteArray, quick: Boolean = false): Heard {
        val h = if (quick) quickHttp else http
        val audio = JSONObject().put("mime_type", "audio/wav").put("data", Base64.getEncoder().encodeToString(wav))
        val parts = JSONArray()
            .put(JSONObject().put("text", LISTEN_PROMPT))
            .put(JSONObject().put("inline_data", audio))
        val config = JSONObject().put("responseMimeType", "application/json").put("temperature", 0)
        val body = request(parts, config)
        val resp = withModel(h, { flashModel }, { flashModel = null }) { generate(h, it, body) }
        if (resp.code != 200) throw GeminiParse.error(resp.code, resp.body)
        return GeminiParse.heard(resp.body)
    }

    /**
     * French speech for [fr]: the samples and their rate. Short timeouts unless [patient] (a fetch in the
     * background, which nobody waits for). [style] is how to say it.
     */
    fun speak(fr: String, patient: Boolean = false, style: String = PLAIN): Pair<ShortArray, Int> {
        val h = if (patient) http else quickHttp
        val resp = withModel(h, { ttsModel }, { ttsModel = null }) { model ->
            val first = generate(h, model, speechBody(fr, style))
            // Older TTS models refuse the new shape.
            if (first.code == 400) generate(h, model, legacySpeechBody(fr, style)) else first
        }
        if (resp.code != 200) throw GeminiParse.error(resp.code, resp.body)
        return GeminiParse.speech(resp.body)
    }

    private fun speechBody(fr: String, style: String): String {
        val part = JSONObject()
            .put("text", fr)
            .put("speech_metadata", JSONObject().put("style", style))
        return request(JSONArray().put(part), audioConfig(JSONObject().put("voice", voice)))
    }

    private fun legacySpeechBody(fr: String, style: String): String {
        val part = JSONObject().put("text", (if (style == PLAIN) "Say clearly, at a natural pace: " else "Read aloud, $style:\n") + fr)
        val prebuilt = JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice))
        return request(JSONArray().put(part), audioConfig(prebuilt))
    }

    private fun audioConfig(voiceConfig: JSONObject) = JSONObject()
        .put("responseModalities", JSONArray().put("AUDIO"))
        .put("speechConfig", JSONObject().put("voiceConfig", voiceConfig))

    private fun request(parts: JSONArray, config: JSONObject): String = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
        .put("generationConfig", config)
        .toString()

    private fun generate(h: Http, model: String, body: String): Resp =
        h.post("${BASE}models/$model:generateContent", headers(), body)

    /** Runs [call] with the model; a saved model that no longer exists (404) is looked up again, through [h]. */
    private fun withModel(h: Http, model: () -> String?, forget: () -> Unit, call: (String) -> Resp): Resp {
        val saved = model()
        if (saved != null) {
            val resp = call(saved)
            if (resp.code != 404) return resp
            forget()
        }
        discover(h)
        return call(model() ?: throw ApiError(Txt.GEMINI_NO_MODEL))
    }

    private fun discover(h: Http) {
        val resp = h.get("${BASE}models?pageSize=1000", headers())
        if (resp.code != 200) throw GeminiParse.error(resp.code, resp.body)
        val (flash, tts) = GeminiParse.pickModels(resp.body)
        if (flashModel == null && flash.isNotEmpty()) flashModel = flash
        if (ttsModel == null && tts.isNotEmpty()) ttsModel = tts
    }

    /** A pasted key with a line break or Arabic letters would crash the request: refuse it here. */
    private fun headers(): Map<String, String> {
        if (key.isEmpty() || key.any { it !in '!'..'~' }) throw ApiError(Txt.GEMINI_BAD_KEY)
        return mapOf("x-goog-api-key" to key)
    }

    private companion object {
        /** R52: a voice he waits for gets 5 s to connect and 8 s to answer. */
        const val QUICK_CONNECT_MS = 5_000
        const val QUICK_READ_MS = 8_000
        const val PLAIN = "clear, natural pace, standard French"
        const val BASE = "https://generativelanguage.googleapis.com/v1beta/"
        const val LISTEN_PROMPT = "Transcribe exactly what was said, without correcting it. " +
            "Mark words whose pronunciation was unclear. " +
            "Return {\"heard\": \"...\", \"unclear\": [\"...\"], \"lang\": \"fr|ar|other\"}"
    }
}
