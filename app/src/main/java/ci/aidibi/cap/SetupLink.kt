package ci.aidibi.cap

import org.json.JSONObject
import java.time.LocalDate
import java.util.Base64

/**
 * What a family member's phone is set up with (R69): who learns on it ([profileId], a [Profile] id), the owner's keys
 * and their expiry, the data repo, and when the owner's phone made the link ([createdAt], epoch milliseconds).
 */
data class Setup(
    val profileId: String,
    val claudeKey: String,
    val keyExpiry: LocalDate?,
    val geminiKey: String,
    val githubToken: String,
    val dataRepo: String,
    val createdAt: Long,
)

/**
 * R69: the setup link the owner's phone shows as a QR code, `cap://setup?d=` and base64url JSON. It carries the keys,
 * so it lives 10 minutes: an older one (a photo found later), or one from more than 10 minutes in the future (a clock
 * far off), is refused. Pure, tested on the JVM.
 */
object SetupLink {
    const val PREFIX = "cap://setup?d="
    const val VERSION = 1
    const val MAX_AGE_MS = 10 * 60 * 1000L

    /** No real link comes near this; a longer paste is not read at all. */
    private const val MAX_PAYLOAD = 4000
    private val PRINTABLE = '!'..'~'
    private val REPO = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")

    /**
     * The link for [s], stamped with [now] as the time it was made ([Setup.createdAt] is what [decode] gives back).
     * Short keys keep the QR code small; an absent expiry is left out.
     */
    fun encode(s: Setup, now: Long): String {
        val o = JSONObject()
            .put("v", VERSION)
            .put("p", s.profileId)
            .put("c", s.claudeKey)
            .put("g", s.geminiKey)
            .put("t", s.githubToken)
            .put("r", s.dataRepo)
            .put("at", now)
        if (s.keyExpiry != null) o.put("e", s.keyExpiry.toString())
        val d = Base64.getUrlEncoder().withoutPadding().encodeToString(o.toString().toByteArray(Charsets.UTF_8))
        return PREFIX + d
    }

    /**
     * The setup in [link], a whole link or only its `d` payload (pasted, with or without `d=`, padding or line
     * breaks); null when it is broken, of another version, for a learner this app does not know, or not made within
     * 10 minutes of [now].
     */
    fun decode(link: String, now: Long): Setup? = read(link)?.takeIf { fresh(it.createdAt, now) }

    /** Whether [link] is a good one that is only out of its 10 minutes: said apart from a broken one. */
    fun expired(link: String, now: Long): Boolean = read(link)?.let { !fresh(it.createdAt, now) } ?: false

    /** How a key is shown before it is saved: its last 4 characters at most, "" for none. */
    fun mask(key: String): String = when {
        key.isEmpty() -> ""
        key.length > 8 -> "••••" + key.takeLast(4)
        else -> "••••"
    }

    private fun fresh(at: Long, now: Long): Boolean = now - at <= MAX_AGE_MS && at - now <= MAX_AGE_MS

    private fun read(link: String): Setup? = try {
        payload(link)?.let { parse(it) }
    } catch (e: Exception) {
        null
    }

    /** The base64url text: after `d=` in a `cap://setup` link, else the paste itself; all blanks taken out. */
    private fun payload(link: String): String? {
        val t = link.filterNot { it.isWhitespace() }
        val d = if (t.startsWith("cap:", ignoreCase = true)) {
            val host = t.substringAfter("://", "").substringBefore('?')
            if (!host.equals("setup", ignoreCase = true)) return null
            t.substringAfter('?', "").split('&').firstOrNull { it.startsWith("d=") }?.removePrefix("d=") ?: return null
        } else {
            t.removePrefix("d=")
        }
        return d.trimEnd('=').takeIf { it.isNotEmpty() && it.length <= MAX_PAYLOAD }
    }

    private fun parse(d: String): Setup? {
        val o = JSONObject(String(Base64.getUrlDecoder().decode(d), Charsets.UTF_8))
        if (o.optInt("v", -1) != VERSION) return null
        val id = text(o, "p") ?: return null
        if (Profiles.find(id) == null) return null
        val claude = key(o, "c") ?: return null
        val gemini = key(o, "g") ?: return null
        val token = key(o, "t") ?: return null
        val repo = text(o, "r") ?: ""
        if (repo.isNotEmpty() && !REPO.matches(repo)) return null
        val expiry = if (o.isNull("e")) null else LocalDate.parse(text(o, "e") ?: return null)
        if (!o.has("at") || o.isNull("at")) return null
        val at = o.getLong("at")
        return Setup(id, claude, expiry, gemini, token, repo, at)
    }

    /** A string field; null when absent, null or not text. */
    private fun text(o: JSONObject, k: String): String? = o.opt(k) as? String

    /** A key or token: printable ASCII only, "" when not given. A Latin letter look-alike or a line break is refused. */
    private fun key(o: JSONObject, k: String): String? {
        if (o.isNull(k)) return ""
        val v = text(o, k) ?: return null
        return v.takeIf { s -> s.all { it in PRINTABLE } }
    }
}
