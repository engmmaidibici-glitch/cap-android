package ci.aidibi.cap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView

/**
 * R69, on the owner's phone: the setup link of one family member as a QR code, full screen on white (even in dark mode)
 * so that any camera reads it. It holds his keys, so the window is secure (no screenshot, blank in the recent apps),
 * it closes by itself after 2 minutes, and leaving it closes it. Showing it also adds the member to `family.json` (R70),
 * off the main thread, quietly when offline.
 */
class FamilyQrActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var until = 0L
    private lateinit var left: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val p = Profiles.find(intent.getStringExtra(EXTRA_PROFILE))
        // Only the owner's phone, for someone else, with everything the other phone needs.
        if (Learner.profile != Profiles.OWNER || p == null || p == Profiles.OWNER || missing(this) != null) {
            finish()
            return
        }
        window.setBackgroundDrawable(ColorDrawable(WHITE))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 1f } // a bright screen reads better
        window.statusBarColor = WHITE
        window.navigationBarColor = WHITE
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val link = SetupLink.encode(setupFor(this, p), System.currentTimeMillis())
        setContentView(page(p, link))
        until = SystemClock.elapsedRealtime() + SHOW_MS
        tick()
        addToFamily(p)
    }

    /** The home button, another app, the screen turned off: the code goes. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun page(p: Profile, link: String): View {
        val dm = resources.displayMetrics
        val col = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(16), dp(20), dp(20))
        }
        col.addView(label(TxtFamily.qrFor(p.labelAr), 18f, INK, 700, 2).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(MATCH, WRAP))
        // As large as the screen allows, leaving room for the lines under it; whole pixels per module keep it sharp.
        val room = minOf(dm.widthPixels - dp(40), (dm.heightPixels * 0.62f).toInt())
        val qr = qrBitmap(link, room)
        col.addView(ImageView(this).apply {
            setImageBitmap(qr)
            scaleType = ImageView.ScaleType.FIT_XY
            contentDescription = TxtFamily.qrFor(p.labelAr)
        }, lp(qr.width, qr.height, t = dp(12)))
        left = label(TxtFamily.closesIn((SHOW_MS / 1000).toInt()), 14f, QUIET, 600).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }
        col.addView(left, lp(MATCH, WRAP, t = dp(12)))
        col.addView(label(TxtFamily.QR_WARNING, 14f, RED, 700, 4).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(MATCH, WRAP, t = dp(12)))
        col.addView(label(TxtFamily.QR_HOW, 13f, QUIET, 400, 4).apply { textAlignment = View.TEXT_ALIGNMENT_CENTER }, lp(MATCH, WRAP, t = dp(8)))
        col.addView(pill(TxtFamily.CLOSE, SOFT, INK).apply { setOnClickListener { finish() } }, lp(MATCH, dp(44), t = dp(16)))
        return ScrollView(this).apply {
            setBackgroundColor(WHITE)
            isFillViewport = true
            addView(col, FrameLayout.LayoutParams(MATCH, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
    }

    /** Once a second: the time left, and at 0 the screen closes. */
    private fun tick() {
        val ms = until - SystemClock.elapsedRealtime()
        if (ms <= 0) {
            finish()
            return
        }
        left.text = TxtFamily.closesIn(((ms + 999) / 1000).toInt())
        handler.postDelayed({ tick() }, 1000L)
    }

    /** R70: the member is in `family.json` from now on; offline or refused, nothing is said, the code still works. */
    private fun addToFamily(p: Profile) {
        val app = applicationContext
        val token = Prefs.githubToken(app)
        val repo = Prefs.dataRepo(app)
        Thread {
            try {
                Sync(token, repo).update(SyncReq.FAMILY_PATH, "Cap family " + p.id) { SyncReq.familyWith(it, p) }
                Prefs.setFamilyFetched(app, 0L) // the board reads the new family at the next home screen
            } catch (e: Exception) {
                // quiet: the next code shown tries again
            }
        }.start()
    }

    /** The modules as black on white, [QUIET_ZONE] modules of white around, in whole pixels per module up to [maxPx]. */
    private fun qrBitmap(text: String, maxPx: Int): Bitmap {
        val m = QrCode.encode(text, QrCode.Ecc.M)
        val n = m.size + 2 * QUIET_ZONE
        val scale = maxOf(1, maxPx / n)
        val size = n * scale
        val px = IntArray(size * size) { WHITE }
        for (y in m.indices) for (x in m[y].indices) {
            if (!m[y][x]) continue
            val x0 = (x + QUIET_ZONE) * scale
            val y0 = (y + QUIET_ZONE) * scale
            for (dy in 0 until scale) {
                val at = (y0 + dy) * size + x0
                px.fill(BLACK, at, at + scale)
            }
        }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    companion object {
        const val EXTRA_PROFILE = "profile"
        private const val SHOW_MS = 2 * 60 * 1000L
        private const val QUIET_ZONE = 4
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val BLACK = 0xFF000000.toInt()
        // The day colours of [Pal], whatever the phone's mode: the page is always white.
        private const val INK = 0xFF18202F.toInt()
        private const val QUIET = 0xFF5A6375.toInt()
        private const val RED = 0xFFB42318.toInt()
        private const val SOFT = 0xFFE3E7F0.toInt()

        /** Why no code can be made on this phone (a key or the token is missing), null when one can. */
        fun missing(ctx: Context): String? =
            if (Prefs.claudeKey(ctx).isBlank() || Prefs.geminiKey(ctx).isBlank() || Prefs.githubToken(ctx).isBlank()) TxtFamily.NEEDS_KEYS else null

        /** What the other phone is set up with: [p], and this phone's keys, token and repo. */
        fun setupFor(ctx: Context, p: Profile) = Setup(
            profileId = p.id,
            claudeKey = Prefs.claudeKey(ctx),
            keyExpiry = Prefs.keyExpiry(ctx),
            geminiKey = Prefs.geminiKey(ctx),
            githubToken = Prefs.githubToken(ctx),
            dataRepo = Prefs.dataRepo(ctx),
            createdAt = System.currentTimeMillis(),
        )

        fun of(ctx: Context, p: Profile): Intent = Intent(ctx, FamilyQrActivity::class.java).putExtra(EXTRA_PROFILE, p.id)
    }
}
