package ci.aidibi.cap

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Base64

class GeminiTest {
    private fun res(name: String): String = javaClass.getResource("/gemini/$name")!!.readText()

    /** A generateContent answer whose only part is this JSON. */
    private fun answer(part: String) = """{"candidates":[{"content":{"parts":[$part],"role":"model"}}]}"""

    private fun quoted(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun said(text: String) = answer("""{"text":${quoted(text)}}""")

    @Test fun readsHeard() {
        assertEquals(Heard("Nous avons fait les levés", listOf("levés"), "fr"), GeminiParse.heard(res("listen_ok.json")))
    }

    @Test fun arabicAnswerIsMarkedArabic() {
        assertEquals("ar", GeminiParse.heard(res("listen_arabic.json")).lang)
    }

    @Test fun textThatIsNotJsonStillGivesText() {
        assertEquals("bonjour", GeminiParse.heard(res("listen_plain_text.json")).text)
    }

    @Test fun speechRateFromMime() {
        val (pcm, rate) = GeminiParse.speech(res("tts_ok.json"))
        assertEquals(24000, rate)
        assertArrayEquals(shortArrayOf(0, 1000, -1000, 32767, -32768), pcm)
    }

    @Test fun picksNewestFlashAndTts() {
        assertEquals("gemini-3.8-flash" to "gemini-3.8-flash-tts", GeminiParse.pickModels(res("models.json")))
    }

    @Test fun keyErrorsSpeakArabic() {
        assertTrue(GeminiParse.error(400, res("bad_key.json")).userMessageAr.contains("مفتاح Gemini"))
        assertTrue(GeminiParse.error(401, "").userMessageAr.contains("مفتاح Gemini"))
        assertTrue(GeminiParse.error(403, "{}").userMessageAr.contains("مفتاح Gemini"))
    }

    @Test fun otherErrorsSpeakArabic() {
        assertEquals(Txt.GEMINI_QUOTA, GeminiParse.error(429, "").userMessageAr)
        assertEquals(Txt.GEMINI_BUSY, GeminiParse.error(503, "<html>").userMessageAr)
        assertEquals("${Txt.GEMINI_ERROR} 400", GeminiParse.error(400, "bad request").userMessageAr)
    }

    @Test fun speechReadsWavFile() {
        val samples = shortArrayOf(5, -6, 700)
        val data = Base64.getEncoder().encodeToString(Wav.wrap(samples, 22050))
        val (pcm, rate) = GeminiParse.speech(answer("""{"inlineData":{"mimeType":"audio/wav","data":"$data"}}"""))
        assertEquals(22050, rate)
        assertArrayEquals(samples, pcm)
    }

    @Test fun speechWithoutAudioIsAnError() {
        for (body in listOf(said("no audio"), "{}", "not json")) {
            try {
                GeminiParse.speech(body)
                fail("no error for $body")
            } catch (e: ApiError) {
                assertEquals(Txt.GEMINI_NO_AUDIO, e.userMessageAr)
            }
        }
    }

    @Test fun noCandidatesIsEmpty() {
        val empty = Heard("", emptyList(), "other")
        assertEquals(empty, GeminiParse.heard("""{"promptFeedback":{"blockReason":"SAFETY"}}"""))
        assertEquals(empty, GeminiParse.heard("<html>"))
        assertEquals(empty, GeminiParse.heard(said("  ")))
    }

    @Test fun brokenJsonGivesRawText() {
        val raw = """{"heard": "Bonjour chef"""
        assertEquals(Heard(raw, emptyList(), "fr"), GeminiParse.heard(said(raw)))
    }

    @Test fun missingFieldsNeverCrash() {
        val raw = """{"lang":"fr"}"""
        assertEquals(raw, GeminiParse.heard(said(raw)).text)
        assertEquals(Heard("Oui", emptyList(), "fr"), GeminiParse.heard(said("""{"heard":"Oui"}""")))
        assertEquals("ar", GeminiParse.heard(said("""{"heard":"نعم chef طبعاً","lang":"xx"}""")).lang)
        assertEquals("other", GeminiParse.heard(said("""{"heard":"12"}""")).lang)
    }

    @Test fun versionsCompareAsNumbers() {
        val names = listOf("gemini-3.8-flash", "gemini-3.10-flash", "gemini-3.10-flash-tts", "gemini-3.8-flash-tts")
        val list = names.joinToString(",", """{"models":[""", "]}") { """{"name":"models/$it"}""" }
        assertEquals("gemini-3.10-flash" to "gemini-3.10-flash-tts", GeminiParse.pickModels(list))
    }
}
