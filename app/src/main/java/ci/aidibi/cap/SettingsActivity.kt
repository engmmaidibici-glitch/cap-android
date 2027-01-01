package ci.aidibi.cap

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.LocalDate
import java.time.LocalTime

/**
 * The settings: his name, the keys, the reminder times, light or dark, the sync, and the family (R69). Rows as in
 * Masarif: a dot, the name and the value; a tap changes it. A key is never shown: only its last 4 characters.
 */
class SettingsActivity : Activity() {
    private lateinit var pal: Pal
    private lateinit var scroll: ScrollView
    private var testing = false
    private var testLines: List<Pair<String, String>> = emptyList()
    private var syncing = false
    private var syncLine = ""
    /** R69: why no setup code can be shown, "" when nothing was refused. */
    private var familyLine = ""
    /** R69: the setup code being pasted, kept while the page is built again. */
    private var pasted = ""

    override fun onCreate(b: Bundle?) {
        applyLook()
        super.onCreate(b)
        pal = Pal(this)
        paintBars(pal, pal.bg)
        scroll = ScrollView(this).apply {
            setBackgroundColor(pal.bg)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            isFillViewport = true
        }
        setContentView(scroll)
    }

    /** Back from the phone's own page for exact alarms: the alarm is set again, and the line goes. */
    override fun onResume() {
        super.onResume()
        Reminders.schedule(this)
        render()
    }

    private fun render() {
        val page = column().apply { setPadding(dp(18), dp(10), dp(18), dp(24)) }

        val top = row()
        top.addView(iconButton(R.drawable.ic_chevron, 0, pal.ink, Txt.BACK, glyph = 22).apply { setOnClickListener { finish() } }, lp(dp(44), dp(44)))
        top.addView(label(Txt.SETTINGS, 20f, pal.ink, 700), lp(0, WRAP, 1f, l = dp(8)))
        page.addView(top, lp(MATCH, WRAP))

        val you = section(page, Txt.SEC_YOU)
        val name = Prefs.name(this)
        setting(you, name.isNotEmpty(), Txt.NAME, name.ifEmpty { "—" }) {
            ask(Txt.NAME, Txt.NAME_HINT, name, secret = false) { Prefs.setName(this, it) }
        }

        keys(section(page, Txt.SEC_KEYS))
        sync(section(page, Txt.SEC_SYNC))
        family(section(page, TxtFamily.SEC_FAMILY))
        reminders(section(page, Txt.SEC_REMINDERS))
        look(section(page, Txt.SEC_LOOK))

        // On a wide screen the page stays readable and centred.
        val width = if (resources.displayMetrics.widthPixels > dp(680)) dp(640) else MATCH
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(page, FrameLayout.LayoutParams(width, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun keys(box: LinearLayout) {
        val claude = Prefs.claudeKey(this)
        keyRow(box, Txt.CLAUDE_KEY, claude) { Prefs.setClaudeKey(this, it) }
        if (claude.isNotEmpty()) {
            val expiry = Prefs.keyExpiry(this)
            val soon = HomeModel.keyWarningDays(expiry, LocalDate.now()) != null
            setting(box, expiry != null, Txt.KEY_EXPIRY, expiry?.let { ltr(it.toString()) } ?: Txt.NOT_SET, if (soon) pal.orange else null) { pickExpiry(expiry) }
        }
        keyRow(box, Txt.GEMINI_KEY, Prefs.geminiKey(this)) { Prefs.setGeminiKey(this, it) }
        keyRow(box, Txt.GITHUB_TOKEN, Prefs.githubToken(this)) { Prefs.setGithubToken(this, it) }
        val repo = Prefs.dataRepo(this)
        setting(box, true, Txt.DATA_REPO, "") { ask(Txt.DATA_REPO, Txt.DATA_REPO_HINT, repo, secret = false) { Prefs.setDataRepo(this, it) } }
        box.addView(fr(repo, 13f, pal.quiet).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }, lp(MATCH, WRAP))

        box.addView(pill(Txt.TEST_KEYS, pal.accent, pal.onAccent).apply { setOnClickListener { testKeys() } }, lp(MATCH, dp(44), t = dp(10)))
        if (testing) box.addView(label(Txt.TESTING_KEYS, 13f, pal.quiet, 500), lp(MATCH, WRAP, t = dp(8)))
        for ((what, result) in testLines) {
            val color = if (result == Txt.KEY_WORKS) pal.green else pal.red
            box.addView(label(mixed("$what: $result"), 14f, color, 600, 4), lp(MATCH, WRAP, t = dp(8)))
        }
    }

    private fun keyRow(box: LinearLayout, name: String, key: String, save: (String) -> Unit) {
        // Four characters of a very short paste would be all of it.
        val shown = when {
            key.isEmpty() -> Txt.NOT_SET
            key.length > 8 -> ltr("••••" + key.takeLast(4))
            else -> "••••"
        }
        // R55: an empty save changes nothing; «إزالة», with a confirmation, is the only way to remove a key.
        val remove: (() -> Unit)? = if (key.isEmpty()) null else fun() {
            save("")
            testLines = emptyList()
        }
        setting(box, key.isNotEmpty(), name, shown) {
            ask(name, Txt.PASTE_HINT, "", secret = true, remove = remove) {
                save(it)
                testLines = emptyList()
            }
        }
    }

    private fun sync(box: LinearLayout) {
        box.addView(label(Txt.SYNC_HINT, 13f, pal.quiet, 400, 3), lp(MATCH, WRAP))
        box.addView(pill(Txt.SYNC_NOW, pal.accentSoft, pal.accent).apply { setOnClickListener { syncNow() } }, lp(MATCH, dp(44), t = dp(10)))
        if (syncLine.isNotEmpty()) {
            val color = when {
                syncing -> pal.quiet
                syncLine == Txt.SYNC_DONE -> pal.green
                else -> pal.red
            }
            box.addView(label(mixed(syncLine), 14f, color, 600, 4), lp(MATCH, WRAP, t = dp(8)))
        }
    }

    /**
     * R69: on the owner's phone, «إضافة فرد من العائلة» shows a member's setup code. On every phone, a code can be
     * pasted when the camera could not open the app; it goes the same way as the camera's link ([SetupActivity]).
     */
    private fun family(box: LinearLayout) {
        val owner = Learner.profile == Profiles.OWNER
        if (owner) {
            setting(box, FamilyQrActivity.missing(this) == null, TxtFamily.ADD_MEMBER, "") { addMember() }
            if (familyLine.isNotEmpty()) box.addView(label(mixed(familyLine), 13f, pal.red, 600, 4), lp(MATCH, WRAP, t = dp(4)))
        }
        box.addView(label(TxtFamily.PASTE_TITLE, 15f, pal.ink, 600), lp(MATCH, WRAP, t = if (owner) dp(12) else 0))
        box.addView(label(TxtFamily.PASTE_HINT, 13f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(4)))
        // It holds the keys: typed as dots, and kept out of the keyboard's learning.
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            textDirection = View.TEXT_DIRECTION_LTR
            hint = SetupLink.PREFIX + "…"
            setText(pasted)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    pasted = s?.toString() ?: ""
                }
            })
        }
        box.addView(input, lp(MATCH, WRAP, t = dp(6)))
        box.addView(pill(TxtFamily.PASTE_GO, pal.accentSoft, pal.accent).apply { setOnClickListener { importCode() } }, lp(MATCH, dp(44), t = dp(8)))
    }

    /** Who the other phone is for, then the code, full screen; refused with a line when a key or the token is missing. */
    private fun addMember() {
        FamilyQrActivity.missing(this)?.let {
            familyLine = it
            render()
            return
        }
        if (familyLine.isNotEmpty()) {
            familyLine = ""
            render()
        }
        val members = Profiles.ALL.filter { it != Profiles.OWNER }
        val d = AlertDialog.Builder(this).setTitle(TxtFamily.PICK_MEMBER)
            .setItems(members.map { it.labelAr }.toTypedArray()) { _, which -> startActivity(FamilyQrActivity.of(this, members[which])) }
            .setNegativeButton(Txt.CANCEL, null)
            .create()
        d.show()
        rtl(d)
    }

    /** The pasted code opens the setup screen, which says when it is broken or too old. */
    private fun importCode() {
        val code = pasted.trim()
        if (code.isEmpty()) return
        pasted = ""
        startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_LINK, code))
    }

    private fun reminders(box: LinearLayout) {
        val t = Prefs.times(this)
        fun time(name: String, value: LocalTime, save: (LocalTime) -> ReminderTimes) {
            setting(box, true, name, ltr(value.toString())) {
                val d = TimePickerDialog(this, { _, h, m ->
                    Prefs.setTimes(this, save(LocalTime.of(h, m)))
                    Reminders.schedule(this)
                    Widget.update(this)
                    render()
                }, value.hour, value.minute, true)
                d.setTitle(name)
                d.setButton(DialogInterface.BUTTON_POSITIVE, Txt.SAVE, d)
                d.setButton(DialogInterface.BUTTON_NEGATIVE, Txt.CANCEL, d)
                d.show()
            }
        }
        time(Txt.REMIND_AT_MORNING, t.morning) { t.copy(morning = it) }
        time(Txt.REMIND_AT_NOON, t.noon) { t.copy(noon = it) }
        time(Txt.REMIND_AT_EVENING, t.evening) { t.copy(evening = it) }
        time(Txt.REMIND_AT_LAST, t.last) { t.copy(last = it) }
        box.addView(label(Txt.LAST_ONLY_IF_OPEN, 12f, pal.quiet, 400, 3), lp(MATCH, WRAP, t = dp(4)))
        if (Build.VERSION.SDK_INT >= 31 && !Reminders.exact(this)) {
            setting(box, false, Txt.EXACT_ALARMS, Txt.EXACT_OFF, pal.orange) {
                startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun look(box: LinearLayout) {
        val names = arrayOf(Txt.DARK_PHONE, Txt.DARK_LIGHT, Txt.DARK_DARK)
        setting(box, true, Txt.DARK_MODE, names[Prefs.dark(this)]) {
            val d = AlertDialog.Builder(this).setTitle(Txt.DARK_MODE).setItems(names) { _, which ->
                Prefs.setDark(this, which)
                recreate()
            }.create()
            d.show()
            rtl(d)
        }
    }

    // pieces

    private fun section(page: LinearLayout, title: String): LinearLayout {
        page.addView(label(title, 13f, pal.quiet, 700), lp(MATCH, WRAP, t = dp(16)))
        val c = card(pal, pal.card, 16, 14)
        page.addView(c, lp(MATCH, WRAP, t = dp(8)))
        return c
    }

    private fun setting(box: LinearLayout, set: Boolean, name: String, value: String, dot: Int? = null, click: () -> Unit) {
        val r = row().apply {
            minimumHeight = dp(48)
            background = ripple(0, pal.accent, 10)
            isClickable = true
            isFocusable = true
            setOnClickListener { click() }
        }
        r.addView(View(this).apply { background = circle(dot ?: if (set) pal.green else pal.muted) }, lp(dp(12), dp(12), r = dp(10)))
        r.addView(label(mixed(name), 15f, pal.ink, 600), lp(0, WRAP, 1f))
        r.addView(label(value, 13f, pal.quiet, 500), lp(WRAP, WRAP, l = dp(8)))
        box.addView(r, lp(MATCH, WRAP))
    }

    /** Numbers and Latin ends kept in their own order inside the right-to-left line. */
    private fun ltr(s: String) = "\u2066$s\u2069"

    /** A dialog follows the phone's language; this one is Arabic whatever that is. */
    private fun rtl(d: AlertDialog) {
        d.window?.decorView?.layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    /**
     * [secret]: typed as dots, never prefilled, and kept out of the keyboard's learning; saved empty, nothing
     * changes. [remove]: a «إزالة» button that asks before it removes.
     */
    private fun ask(title: String, hint: String, initial: String, secret: Boolean, remove: (() -> Unit)? = null, save: (String) -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            if (secret) imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setText(initial)
            setSelection(text.length)
        }
        val box = column().apply { setPadding(dp(22), dp(8), dp(22), 0) }
        box.addView(label(mixed(hint), 13f, pal.quiet, 400, 3), lp(MATCH, WRAP))
        box.addView(input, lp(MATCH, WRAP, t = dp(6)))
        val b = AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton(Txt.SAVE) { _, _ ->
                val v = input.text.toString().trim()
                if (secret && v.isEmpty()) return@setPositiveButton // a slip of the finger must not erase a key
                save(v)
                render()
            }
            .setNegativeButton(Txt.CANCEL, null)
        if (remove != null) b.setNeutralButton(Txt.REMOVE) { _, _ -> confirmRemove(title, remove) }
        val d = b.create()
        d.show()
        rtl(d)
    }

    /** «إزالة مفتاح Claude؟»: the key goes only once he confirms. */
    private fun confirmRemove(name: String, remove: () -> Unit) {
        val d = AlertDialog.Builder(this)
            .setTitle(Txt.removeAsk(name))
            .setMessage(Txt.REMOVE_NOTE)
            .setPositiveButton(Txt.REMOVE) { _, _ ->
                remove()
                render()
            }
            .setNegativeButton(Txt.CANCEL, null)
            .create()
        d.show()
        rtl(d)
    }

    private fun pickExpiry(expiry: LocalDate?) {
        val shown = expiry ?: LocalDate.now()
        val d = DatePickerDialog(this, { _, y, m, day ->
            Prefs.setKeyExpiry(this, LocalDate.of(y, m + 1, day))
            render()
        }, shown.year, shown.monthValue - 1, shown.dayOfMonth)
        d.setTitle(Txt.KEY_EXPIRY_PICK)
        d.setButton(DialogInterface.BUTTON_POSITIVE, Txt.SAVE, d)
        d.setButton(DialogInterface.BUTTON_NEUTRAL, Txt.NO_DATE) { _, _ ->
            Prefs.setKeyExpiry(this, null)
            render()
        }
        d.show()
    }

    // the key test and the sync

    /** One cheap call for each key, off the main thread. */
    private fun testKeys() {
        if (testing) return
        testing = true
        testLines = emptyList()
        render()
        val app = applicationContext
        val claude = Prefs.claudeKey(this)
        val gemini = Prefs.geminiKey(this)
        val token = Prefs.githubToken(this)
        val repo = Prefs.dataRepo(this)
        Thread {
            val lines = listOf(
                Txt.CLAUDE_KEY to check(claude) {
                    val resp = Http().post(ClaudeReq.ENDPOINT, ClaudeReq.headers(claude), ClaudeReq.probe())
                    KeyCheck.claude(resp.code, resp.body)
                },
                Txt.GEMINI_KEY to check(gemini) { checkGemini(app, gemini) },
                Txt.GITHUB_TOKEN to check(token) {
                    Sync(token, repo).checkRepo()
                    Txt.KEY_WORKS
                },
            )
            runOnUiThread {
                testing = false
                testLines = lines
                if (!isDestroyed) render()
            }
        }.start()
    }

    private fun check(key: String, call: () -> String): String {
        if (key.isEmpty()) return KeyCheck.failed(Txt.NO_KEY)
        return try {
            call()
        } catch (e: Offline) {
            KeyCheck.failed(Txt.NO_NETWORK)
        } catch (e: ApiError) {
            KeyCheck.failed(e.userMessageAr)
        } catch (e: Exception) {
            KeyCheck.failed(Txt.UNEXPECTED)
        }
    }

    /** ListModels; the models it names are kept for the next lesson. */
    private fun checkGemini(app: android.content.Context, key: String): String {
        if (key.any { it !in '!'..'~' }) return KeyCheck.failed(Txt.BAD_KEY)
        val resp = Http().get("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000", mapOf("x-goog-api-key" to key))
        if (resp.code == 200) {
            val (flash, tts) = GeminiParse.pickModels(resp.body)
            if (flash.isNotEmpty()) Prefs.setGeminiFlash(app, flash)
            if (tts.isNotEmpty()) Prefs.setGeminiTts(app, tts)
        }
        return KeyCheck.gemini(resp.code, resp.body)
    }

    private fun syncNow() {
        if (syncing) return
        if (Prefs.githubToken(this).isEmpty()) {
            syncLine = Txt.GITHUB_NO_TOKEN
            render()
            return
        }
        syncing = true
        syncLine = Txt.SYNCING
        render()
        SyncJob.run(this, force = true) { failed ->
            syncing = false
            syncLine = if (failed == null) Txt.SYNC_DONE else "${Txt.SYNC_FAILED}: $failed"
            if (!isDestroyed) render()
        }
    }
}
