package ci.aidibi.cap

import android.content.Context
import java.time.LocalDate
import java.time.LocalTime

/**
 * The app's settings and keys, in its private SharedPreferences on this phone only (backup is off in the
 * manifest). Nothing here is ever written to the repo.
 */
object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("cap", Context.MODE_PRIVATE)
    private fun str(ctx: Context, key: String, def: String = ""): String = sp(ctx).getString(key, def) ?: def
    private fun put(ctx: Context, key: String, v: String) { sp(ctx).edit().putString(key, v).apply() }

    /** His name for the greeting; empty by default, so the greeting is «مرحباً» alone. */
    fun name(ctx: Context): String = str(ctx, "name")
    fun setName(ctx: Context, v: String) = put(ctx, "name", v.trim())

    fun claudeKey(ctx: Context): String = str(ctx, "claude_key")
    /** Removing the key forgets its expiry date too. */
    fun setClaudeKey(ctx: Context, v: String) {
        put(ctx, "claude_key", v.trim())
        if (v.isBlank()) setKeyExpiry(ctx, null)
    }

    /** The day the Claude key stops working, as the Claude Console shows it; null when not set. */
    fun keyExpiry(ctx: Context): LocalDate? = try { LocalDate.parse(str(ctx, "key_expiry")) } catch (e: Exception) { null }
    fun setKeyExpiry(ctx: Context, v: LocalDate?) = put(ctx, "key_expiry", v?.toString() ?: "")

    fun geminiKey(ctx: Context): String = str(ctx, "gemini_key")
    /** A new key may see other models, so the saved ones are forgotten. */
    fun setGeminiKey(ctx: Context, v: String) {
        put(ctx, "gemini_key", v.trim())
        setGeminiFlash(ctx, "")
        setGeminiTts(ctx, "")
    }

    /** The Gemini models found for the key, kept so they are not looked up again on every call. Empty: not found yet. */
    fun geminiFlash(ctx: Context): String = str(ctx, "gemini_flash")
    fun setGeminiFlash(ctx: Context, v: String) = put(ctx, "gemini_flash", v)
    fun geminiTts(ctx: Context): String = str(ctx, "gemini_tts")
    fun setGeminiTts(ctx: Context, v: String) = put(ctx, "gemini_tts", v)

    /** The French voice Gemini speaks with. */
    fun voice(ctx: Context): String = str(ctx, "voice", "Kore")
    fun setVoice(ctx: Context, v: String) = put(ctx, "voice", v)

    /** Ears and voice for the saved key and models, or null when there is no Gemini key. Call [saveModels] after using it. */
    fun gemini(ctx: Context): Gemini? {
        val key = geminiKey(ctx)
        if (key.isBlank()) return null
        return Gemini(
            key,
            flashModel = geminiFlash(ctx).ifBlank { null },
            ttsModel = geminiTts(ctx).ifBlank { null },
            voice = voice(ctx),
        )
    }

    /** Keeps the models a Gemini call found (or forgot after a 404), so the next one starts with them. */
    fun saveModels(ctx: Context, g: Gemini) {
        sp(ctx).edit().putString("gemini_flash", g.flashModel ?: "").putString("gemini_tts", g.ttsModel ?: "").apply()
    }

    fun githubToken(ctx: Context): String = str(ctx, "github_token")
    fun setGithubToken(ctx: Context, v: String) = put(ctx, "github_token", v.trim())

    /** The private repo that carries the weekly report out and the teacher file in. */
    fun dataRepo(ctx: Context): String = str(ctx, "data_repo", "engmmaidibici-glitch/cap-data")
    fun setDataRepo(ctx: Context, v: String) {
        if (v.isBlank()) sp(ctx).edit().remove("data_repo").apply() else put(ctx, "data_repo", v.trim())
    }

    /** When the last sync started, in epoch milliseconds; 0 when none did. */
    fun lastSync(ctx: Context): Long = sp(ctx).getLong("last_sync", 0L)
    fun setLastSync(ctx: Context, v: Long) { sp(ctx).edit().putLong("last_sync", v).apply() }

    /** When the last sync that worked ended, in epoch milliseconds; 0 when none did (R61). */
    fun lastSyncOk(ctx: Context): Long = sp(ctx).getLong("last_sync_ok", 0L)
    fun setLastSyncOk(ctx: Context, v: Long) { sp(ctx).edit().putLong("last_sync_ok", v).apply() }

    /** The «يوم ورشة» days (R60). Only the last [LIGHT_KEEP_DAYS] days are kept: the report needs one week. */
    fun lightDays(ctx: Context): Set<LocalDate> =
        str(ctx, "light_days").split(",").mapNotNull { try { LocalDate.parse(it.trim()) } catch (e: Exception) { null } }.toSet()

    fun setLight(ctx: Context, date: LocalDate, on: Boolean) {
        val days = (if (on) lightDays(ctx) + date else lightDays(ctx) - date).filter { !it.isBefore(date.minusDays(LIGHT_KEEP_DAYS)) }
        put(ctx, "light_days", days.sorted().joinToString(","))
    }

    private const val LIGHT_KEEP_DAYS = 60L

    /** The hash of the report last uploaded for [weekId], "" when none was. */
    fun reportHash(ctx: Context, weekId: String): String = str(ctx, "report_hash_$weekId")
    fun setReportHash(ctx: Context, weekId: String, v: String) = put(ctx, "report_hash_$weekId", v)

    /** R69: the phone now learns for someone else: every report is sent again, to that learner's path. */
    fun forgetReportHashes(ctx: Context) {
        val e = sp(ctx).edit()
        sp(ctx).all.keys.filter { it.startsWith("report_hash_") }.forEach { e.remove(it) }
        e.apply()
    }

    /**
     * R71: the family board as last fetched ([FamilyBoard.cache]): the members, and the board's part of their reports,
     * never a conversation or a mistake. "" before the first fetch.
     */
    fun familyBoard(ctx: Context): String = str(ctx, "family_board")
    fun setFamilyBoard(ctx: Context, v: String) = put(ctx, "family_board", v)

    /** When the family board was last fetched, in epoch milliseconds; 0: never, or fetch it at the next home screen. */
    fun familyFetched(ctx: Context): Long = sp(ctx).getLong("family_fetched", 0L)
    fun setFamilyFetched(ctx: Context, v: Long) { sp(ctx).edit().putLong("family_fetched", v).apply() }

    /** The four reminder times, «7:05» style text in storage; a missing or broken one is its default. */
    fun times(ctx: Context): ReminderTimes {
        val d = ReminderTimes()
        fun t(key: String, def: LocalTime) = try { LocalTime.parse(str(ctx, key, def.toString())) } catch (e: Exception) { def }
        return ReminderTimes(t("t_morning", d.morning), t("t_noon", d.noon), t("t_evening", d.evening), t("t_last", d.last))
    }

    fun setTimes(ctx: Context, v: ReminderTimes) {
        sp(ctx).edit()
            .putString("t_morning", v.morning.toString())
            .putString("t_noon", v.noon.toString())
            .putString("t_evening", v.evening.toString())
            .putString("t_last", v.last.toString())
            .apply()
    }

    /** Whether the permission to notify was already asked for: it is asked only once. */
    fun askedToNotify(ctx: Context): Boolean = sp(ctx).getBoolean("asked_notify", false)
    fun setAskedToNotify(ctx: Context) { sp(ctx).edit().putBoolean("asked_notify", true).apply() }

    /** 0: dark follows the phone, 1: always light, 2: always dark. */
    fun dark(ctx: Context): Int = sp(ctx).getInt("dark", 0).coerceIn(0, 2)
    fun setDark(ctx: Context, v: Int) { sp(ctx).edit().putInt("dark", v.coerceIn(0, 2)).apply() }

    /**
     * «أعِدها غداً مع التصحيحات»: the scenario to talk again on [date], with the session whose corrections are
     * recalled before it starts; null when none was asked for that date.
     */
    fun repeatFor(ctx: Context, date: LocalDate): Pair<String, Long>? {
        if (str(ctx, "repeat_date") != date.toString()) return null
        val id = str(ctx, "repeat_id").ifBlank { return null }
        return id to sp(ctx).getLong("repeat_session", 0L)
    }

    fun setRepeat(ctx: Context, date: LocalDate, scenarioId: String, sessionId: Long) {
        sp(ctx).edit().putString("repeat_date", date.toString()).putString("repeat_id", scenarioId).putLong("repeat_session", sessionId).apply()
    }

    /**
     * The network steps he moved past on [date] with «تابع بالخطوة التالية» (R51). Only one date is kept: an
     * older date's steps are forgotten.
     */
    fun passed(ctx: Context, date: LocalDate): Set<StepKind> {
        if (str(ctx, "passed_date") != date.toString()) return emptySet()
        val names = str(ctx, "passed_steps").split(",").toSet()
        return StepKind.values().filter { it.name in names }.toSet()
    }

    fun addPassed(ctx: Context, date: LocalDate, step: StepKind) {
        val steps = passed(ctx, date) + step
        sp(ctx).edit().putString("passed_date", date.toString()).putString("passed_steps", steps.joinToString(",") { it.name }).apply()
    }

    /** The last choices of «قبل النوم». */
    fun nightPick(ctx: Context): NightPick = NightPick.values().firstOrNull { it.name == str(ctx, "night_pick") } ?: NightPick.TODAY
    fun nightMinutes(ctx: Context): Int = sp(ctx).getInt("night_minutes", 30).let { if (it in NightPlan.MINUTES) it else 30 }
    fun setNight(ctx: Context, pick: NightPick, minutes: Int) { sp(ctx).edit().putString("night_pick", pick.name).putInt("night_minutes", minutes).apply() }

    /** Who learns on this phone (R66): a [Profile] id, "" on the owner's phone. */
    fun profileId(ctx: Context): String = str(ctx, "profile")

    /** Saves who learns on this phone, and makes it the current learner at once. */
    fun setProfile(ctx: Context, id: String) {
        put(ctx, "profile", id)
        applyProfile(ctx)
    }

    /** The saved learner becomes [Learner.profile], and the text speaks to them ([Txt.female]). */
    fun applyProfile(ctx: Context) {
        val p = Profiles.of(profileId(ctx))
        Learner.profile = p
        Txt.female = p.female
    }

    /** A new learner on this phone starts their days today (R69). */
    fun setFirstDay(ctx: Context, d: LocalDate) = put(ctx, "first_day", d.toString())

    /** The day the app was first opened, saved then; a missed day can only come after it. */
    fun firstDay(ctx: Context): LocalDate {
        val saved = try { LocalDate.parse(str(ctx, "first_day")) } catch (e: Exception) { null }
        return saved ?: LocalDate.now().also { put(ctx, "first_day", it.toString()) }
    }
}
