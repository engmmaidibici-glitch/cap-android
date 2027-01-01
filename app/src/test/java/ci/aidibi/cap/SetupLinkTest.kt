package ci.aidibi.cap

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Base64

class SetupLinkTest {
    private val now = 1_800_000_000_000L
    private val claude = "sk-ant-api03-" + "AbCdEfGh12-_".repeat(8) + "wxyzAA"
    private val gemini = "AIzaSy" + "Q1w2E3r4T5y6U7i8O9p0".repeat(2).take(33)
    private val token = "github_pat_11ABCDEFG0" + "aBcDeFgHiJ".repeat(8)
    private val setup = Setup("wife", claude, LocalDate.of(2027, 3, 31), gemini, token, "someone/cap-data", now)

    private fun payload(link: String) = link.removePrefix(SetupLink.PREFIX)

    /** A link made by hand, to try what [SetupLink.encode] never writes. */
    private fun link(o: JSONObject) = SetupLink.PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(o.toString().toByteArray(Charsets.UTF_8))

    private fun json(at: Long = now) = JSONObject().put("v", 1).put("p", "wife").put("c", claude).put("g", gemini).put("t", token)
        .put("r", "someone/cap-data").put("at", at)

    private fun without(k: String) = json().also { it.remove(k) }

    @Test fun whatGoesInComesOut() {
        val link = SetupLink.encode(setup, now)
        assertTrue(link.startsWith("cap://setup?d="))
        assertEquals(setup, SetupLink.decode(link, now))
        // base64url: nothing a URL or a QR reader would change
        assertTrue(payload(link).all { it.isLetterOrDigit() || it == '-' || it == '_' })
    }

    @Test fun theLinkIsStampedWithTheTimeItIsMade() {
        val link = SetupLink.encode(setup.copy(createdAt = 0L), now)
        assertEquals(now, SetupLink.decode(link, now)?.createdAt)
    }

    @Test fun noExpiryAndMissingKeysAreKeptAsSuch() {
        val s = setup.copy(keyExpiry = null, geminiKey = "")
        assertEquals(s, SetupLink.decode(SetupLink.encode(s, now), now))
        assertFalse(payload(SetupLink.encode(s, now)).let { String(Base64.getUrlDecoder().decode(it)) }.contains("\"e\""))
    }

    @Test fun thePayloadAloneIsAcceptedWhenPasted() {
        val link = SetupLink.encode(setup, now)
        val d = payload(link)
        assertEquals(setup, SetupLink.decode(d, now))
        assertEquals(setup, SetupLink.decode("d=$d", now))
        assertEquals(setup, SetupLink.decode("  $link\n", now))
        // cut into lines by a messaging app, or with its padding back
        assertEquals(setup, SetupLink.decode(d.chunked(40).joinToString("\n"), now))
        assertEquals(setup, SetupLink.decode(d + "=".repeat((4 - d.length % 4) % 4), now))
        assertEquals(setup, SetupLink.decode("CAP://setup?x=1&d=$d", now))
    }

    @Test fun aLinkLivesTenMinutes() {
        val link = SetupLink.encode(setup, now)
        assertEquals(setup, SetupLink.decode(link, now + SetupLink.MAX_AGE_MS))
        assertNull(SetupLink.decode(link, now + SetupLink.MAX_AGE_MS + 1))
        assertTrue(SetupLink.expired(link, now + SetupLink.MAX_AGE_MS + 1))
        // made on a phone whose clock is ahead: a little is fine, more than 10 minutes is not
        assertEquals(setup, SetupLink.decode(link, now - SetupLink.MAX_AGE_MS))
        assertNull(SetupLink.decode(link, now - SetupLink.MAX_AGE_MS - 1))
        assertTrue(SetupLink.expired(link, now - SetupLink.MAX_AGE_MS - 1))
        assertFalse(SetupLink.expired(link, now))
    }

    @Test fun brokenLinksAreRefusedAndNotCalledExpired() {
        val good = SetupLink.encode(setup, now)
        for (bad in listOf(
            "", "cap://setup", "cap://setup?d=", "cap://other?d=" + payload(good), "https://example.com/?d=" + payload(good),
            "cap://setup?d=%%%%", "cap://setup?d=" + payload(good).dropLast(7), "hello", "{}",
            link(json().put("v", 2)), link(without("v")), link(without("p")), link(without("at")), link(json().put("at", "soon")),
            link(json().put("p", "cousin")), link(json().put("p", JSONObject.NULL)),
            link(json().put("c", "sk-ant-é")), link(json().put("t", "ab\ncd")), link(json().put("c", 12)),
            link(json().put("r", "not a repo")), link(json().put("e", "31/03/2027")),
        )) {
            assertNull(bad, SetupLink.decode(bad, now))
            assertFalse(bad, SetupLink.expired(bad, now + SetupLink.MAX_AGE_MS * 10))
        }
    }

    @Test fun aLinkFromANewerAppForALearnerThisOneDoesNotKnowIsRefused() {
        assertNull(SetupLink.decode(link(json().put("p", "child9")), now))
        assertEquals("owner", SetupLink.decode(link(json().put("p", "owner")), now)?.profileId)
    }

    @Test fun aRealLinkFitsAQrCodeAPhoneCanRead() {
        val link = SetupLink.encode(setup, now)
        val m = QrCode.encode(link, QrCode.Ecc.M)
        // version 20 at most: 97 modules, about 10 pixels each on a 1080-pixel screen
        assertTrue("${m.size} modules for ${link.length} characters", m.size <= 97)
    }

    @Test fun keysAreMaskedToTheirLastFour() {
        assertEquals("••••AbCd", SetupLink.mask("sk-ant-1234AbCd"))
        assertEquals("••••", SetupLink.mask("short"))
        assertEquals("", SetupLink.mask(""))
    }

    @Test fun familyStringsAreArabic() {
        val arabic = Regex("[\\u0600-\\u06FF]")
        TxtFamily::class.java.declaredFields.filter { it.type == String::class.java }.forEach {
            it.isAccessible = true
            assertTrue("${it.name} must be Arabic", arabic.containsMatchIn(it.get(null) as String))
        }
        assertEquals("يُغلق تلقائياً بعد \u20661:05\u2069", TxtFamily.closesIn(65))
        assertEquals("يُغلق تلقائياً بعد \u20662:00\u2069", TxtFamily.closesIn(120))
    }
}
