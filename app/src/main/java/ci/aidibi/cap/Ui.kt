package ci.aidibi.cap

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.TypefaceSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The colours of the app, for day and night (the plan's Global Constraints; the night values are lighter
 * tints of the same hues on a dark ground). Dark follows the phone unless he chose light or dark in Settings.
 */
class Pal(ctx: Context) {
    val night: Boolean = when (Prefs.dark(ctx)) {
        1 -> false
        2 -> true
        else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
    private fun c(day: Long, dark: Long): Int = (if (night) dark else day).toInt()

    val bg = c(0xFFF4F6FB, 0xFF10141D)          // ground
    val card = c(0xFFFFFFFF, 0xFF1A2030)
    val ink = c(0xFF18202F, 0xFFE9EDF6)
    val quiet = c(0xFF5A6375, 0xFF9AA4B8)       // quiet ink
    val line = c(0xFFE3E7F0, 0xFF2A3244)
    /** The ring of a step still to come. */
    val muted = c(0xFFCFD6E4, 0xFF3B4558)

    val accent = c(0xFF2452D6, 0xFF8CA9F5)      // text, icons and buttons
    val onAccent = c(0xFFFFFFFF, 0xFF0E1424)
    val accentSoft = c(0xFFE8EEFD, 0xFF1E2A4A)
    /** A day under the goal on «التقدّم», and the edge of the teacher's note. */
    val pale = c(0xFFAFC2F5, 0xFF3D4F80)
    val noteLine = c(0xFFC9D6FB, 0xFF2F4070)
    /** The goal card: the accent as a fill, white on it in both modes. */
    val hero = c(0xFF2452D6, 0xFF2147BE)
    val onHero = 0xFFFFFFFF.toInt()

    val orange = 0xFFE8740C.toInt()               // the mission's fill, white text on it in both modes
    val onOrange = 0xFFFFFFFF.toInt()
    val orangeInk = c(0xFF8A4300, 0xFFF6B36E)   // orange text
    val orangeSoft = c(0xFFFFF1E2, 0xFF3A2614)

    val green = c(0xFF15803D, 0xFF5FD08F)
    val onGreen = c(0xFFFFFFFF, 0xFF0D1A12)
    val greenSoft = c(0xFFE5F6EC, 0xFF15301F)

    val red = c(0xFFB42318, 0xFFF97066)         // text
    val redFill = c(0xFFD92D20, 0xFFE5483D)
    val redSoft = c(0xFFFDECEC, 0xFF3A1B1B)

    /** The colour of what a piece of a sentence does: its words, and the ground under them. One role, one colour, everywhere. */
    fun roleInk(r: Role): Int = when (r) {
        Role.WHO -> c(0xFF5B34B5, 0xFFC7B5FA)
        Role.VERB -> c(0xFFB3261E, 0xFFFF9A92)
        Role.SMALL -> c(0xFF7A5200, 0xFFF3D07A)
        Role.THING -> c(0xFF146C34, 0xFF86DEA8)
        Role.TIME -> c(0xFF0B6470, 0xFF7FD9E3)
        Role.KEY -> c(0xFF1D46BD, 0xFFA3BBFB)
    }

    fun roleSoft(r: Role): Int = when (r) {
        Role.WHO -> c(0xFFEFE9FC, 0xFF2C2148)
        Role.VERB -> c(0xFFFDE7E5, 0xFF3F1D1C)
        Role.SMALL -> c(0xFFFFF1CC, 0xFF382C0E)
        Role.THING -> c(0xFFE1F4E8, 0xFF14301F)
        Role.TIME -> c(0xFFDBF3F5, 0xFF0F3138)
        Role.KEY -> c(0xFFE4EBFD, 0xFF1D2A4D)
    }
}

/** The bundled fonts: IBM Plex Sans Arabic in four weights for Arabic, Inter (variable) for French. */
object Fonts {
    private val cache = HashMap<Int, Typeface>()
    private fun get(ctx: Context, res: Int): Typeface = cache.getOrPut(res) { ctx.resources.getFont(res) }

    fun arabic(ctx: Context, weight: Int): Typeface = get(
        ctx,
        when {
            weight >= 700 -> R.font.ibm_plex_sans_arabic_bold
            weight >= 600 -> R.font.ibm_plex_sans_arabic_semibold
            weight >= 500 -> R.font.ibm_plex_sans_arabic_medium
            else -> R.font.ibm_plex_sans_arabic_regular
        },
    )

    fun inter(ctx: Context): Typeface = get(ctx, R.font.inter)
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun Context.sp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics).toInt()

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Margins are start/end, so they follow the right-to-left layout. */
fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(w, h, weight).apply { marginStart = l; topMargin = t; marginEnd = r; bottomMargin = b }

fun shape(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (strokeW > 0) setStroke(strokeW, strokeColor)
}

/** A circle of [color], with a ring of [strokeColor] inside its edge when [strokeW] > 0. */
fun circle(color: Int, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
    if (strokeW > 0) setStroke(strokeW, strokeColor)
}

fun alpha(color: Int, a: Int): Int = (color and 0x00FFFFFF) or (a shl 24)

/** Call before super.onCreate: when he chose light or dark in Settings, the window follows it, not the phone. */
fun Activity.applyLook() {
    when (Prefs.dark(this)) {
        1 -> setTheme(R.style.AppLight)
        2 -> setTheme(R.style.AppDark)
    }
}

/** System bars in the app's colours, with dark icons on the light theme and light icons on the dark one. */
fun Activity.paintBars(pal: Pal, navColor: Int = pal.card) {
    window.statusBarColor = pal.bg
    window.navigationBarColor = navColor
    @Suppress("DEPRECATION")
    window.decorView.systemUiVisibility =
        if (pal.night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
}

/** A line icon from res/drawable, in one colour. */
fun Context.icon(res: Int, color: Int, size: Int = 20): ImageView = ImageView(this).apply {
    setImageResource(res)
    setColorFilter(color, PorterDuff.Mode.SRC_IN)
    layoutParams = ViewGroup.LayoutParams(dp(size), dp(size))
}

/** Arabic text: IBM Plex Sans Arabic at [weight] (400, 500, 600 or 700), right to left, starting on the right. */
fun Context.label(text: CharSequence, sp: Float, color: Int, weight: Int = 400, lines: Int = 1): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    setTextColor(color)
    typeface = Fonts.arabic(context, weight)
    maxLines = lines
    ellipsize = TextUtils.TruncateAt.END
    layoutDirection = View.LAYOUT_DIRECTION_RTL
    textDirection = View.TEXT_DIRECTION_RTL
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    includeFontPadding = false // Plex Arabic's ascent already covers its marks
}

/**
 * French content: Inter at [weight] (100 to 900), read left to right. It keeps the parent's alignment, so in the
 * right-to-left screens it sits on the right like the artboards; set textAlignment for another side.
 */
fun Context.fr(text: CharSequence, sp: Float, color: Int, weight: Int = 400, lines: Int = Int.MAX_VALUE): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    setTextColor(color)
    typeface = Fonts.inter(context)
    setFontVariationSettings("'wght' $weight, 'opsz' ${sp.coerceIn(14f, 32f)}")
    maxLines = lines
    ellipsize = TextUtils.TruncateAt.END
    textDirection = View.TEXT_DIRECTION_LTR
    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    includeFontPadding = false
}

fun Context.column(pad: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(pad, pad, pad, pad)
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

/** A rounded block: 14 dp corners and 12 dp padding, as the step cards of artboard 1. */
fun Context.card(pal: Pal, color: Int = pal.card, radius: Int = 14, pad: Int = 12): LinearLayout =
    column(dp(pad)).apply { background = shape(color, dp(radius).toFloat()) }

/** A rounded fill that ripples in its ink when touched, even when the fill is transparent. */
fun Context.ripple(fill: Int, ink: Int, radius: Int): RippleDrawable {
    val r = dp(radius).toFloat()
    return RippleDrawable(ColorStateList.valueOf(alpha(ink, 60)), shape(fill, r), shape(0xFFFFFFFF.toInt(), r))
}

/** A filled button made of a TextView: 44 dp high, 12 dp corners, bold, with a ripple of its ink. */
fun Context.pill(text: String, fill: Int, ink: Int, sp: Float = 14f, radius: Int = 12): TextView = label(text, sp, ink, 700).apply {
    gravity = Gravity.CENTER
    textAlignment = View.TEXT_ALIGNMENT_CENTER
    minHeight = dp(44)
    setPadding(dp(18), 0, dp(18), 0)
    background = ripple(fill, ink, radius)
    isClickable = true
    isFocusable = true
}

/** A square button holding one icon, for a speaker or a gear. */
fun Context.iconButton(res: Int, fill: Int, ink: Int, desc: String, box: Int = 44, glyph: Int = 20, radius: Int = 12): LinearLayout = LinearLayout(this).apply {
    gravity = Gravity.CENTER
    background = ripple(fill, ink, radius)
    contentDescription = desc
    isClickable = true
    isFocusable = true
    addView(icon(res, ink, glyph), LinearLayout.LayoutParams(dp(glyph), dp(glyph)))
    layoutParams = ViewGroup.LayoutParams(dp(box), dp(box))
}

private const val LOADING_TAG = "loading"

/**
 * R52: a speaker shows «…» while its voice is fetched. On a button made of views (an icon button, «استمع»),
 * the icon gives way to «…», or «…» follows the words when there is no icon; anything else is left as it is.
 * [ink] colours «…» when the button has no words to take the colour from.
 */
fun Context.loading(v: View, on: Boolean, ink: Int) {
    val g = v as? ViewGroup ?: return
    val shown = g.findViewWithTag<View>(LOADING_TAG)
    val kids = (0 until g.childCount).map { g.getChildAt(it) }
    val icon = kids.firstOrNull { it is ImageView }
    if (!on) {
        if (shown != null) g.removeView(shown)
        icon?.visibility = View.VISIBLE
        return
    }
    if (shown != null) return
    val words = kids.firstOrNull { it is TextView } as? TextView
    val dots = TextView(this).apply {
        text = Brand.LOADING
        tag = LOADING_TAG
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(words?.currentTextColor ?: ink)
        typeface = Fonts.inter(context)
        includeFontPadding = false
    }
    val params = LinearLayout.LayoutParams(WRAP, WRAP).apply {
        marginEnd = (icon?.layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd ?: 0
        if (icon == null && words != null) marginStart = dp(4)
    }
    if (icon != null) {
        icon.visibility = View.GONE
        g.addView(dots, g.indexOfChild(icon), params)
    } else {
        g.addView(dots, params)
    }
}

/**
 * R63: a speaker that is speaking shows a square in place of its icon and «إيقاف» in place of its words, so that a
 * second touch is seen to stop it; [on] false puts back the speaker and the words. Anything else is left as it is.
 */
fun Context.stopLook(v: View, on: Boolean) {
    val g = v as? ViewGroup ?: return
    val kids = (0 until g.childCount).map { g.getChildAt(it) }
    // Only a speaker button: a word piece or a phrase bubble keeps its French.
    val icon = kids.firstOrNull { it is ImageView } as? ImageView ?: return
    icon.setImageResource(if (on) R.drawable.ic_stop else R.drawable.ic_speaker)
    val words = kids.firstOrNull { it is TextView && it.tag != LOADING_TAG } as? TextView ?: return
    if (on) {
        if (words.text.toString() != Txt.LISTEN) return
        if (words.getTag(R.id.words_before_stop) == null) words.setTag(R.id.words_before_stop, words.text)
        words.text = Txt.STOP
    } else {
        (words.getTag(R.id.words_before_stop) as? CharSequence)?.let { words.text = it }
        words.setTag(R.id.words_before_stop, null)
    }
}

/**
 * Arabic text whose French ([LessonText.frenchRuns]) is set in Inter, as in artboard 2's «de + le», and held apart
 * from the line around it by invisible marks (LRI … PDI): «l'» keeps its apostrophe after it, «-er» its hyphen
 * before it, and a French question its «?» at the end.
 */
fun Context.mixed(text: String): CharSequence {
    val runs = LessonText.frenchRuns(text)
    if (runs.isEmpty()) return text
    val inter = Fonts.inter(this)
    val s = SpannableStringBuilder()
    var at = 0
    for (r in runs) {
        s.append(text, at, r.first).append('\u2066')
        val from = s.length
        s.append(text, r.first, r.last + 1)
        s.setSpan(TypefaceSpan(inter), from, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.append('\u2069')
        at = r.last + 1
    }
    return s.append(text, at, text.length)
}

/** A track with a fill from the start side: the share of the day's goal. */
fun Context.meter(share: Float, color: Int, track: Int, h: Int = 8): LinearLayout = LinearLayout(this).apply {
    val s = share.coerceIn(0f, 1f)
    background = shape(track, dp(h).toFloat())
    clipToOutline = true
    weightSum = 1f
    addView(View(context).apply { background = shape(color, dp(h).toFloat()) }, LinearLayout.LayoutParams(0, dp(h), if (s > 0f) s.coerceAtLeast(0.02f) else 0f))
}

/** A small rounded tag, as artboard 3's «الضغط: متوسط». */
fun Context.chip(text: String, fill: Int, ink: Int): TextView = label(text, 12f, ink, 700).apply {
    background = shape(fill, dp(999).toFloat())
    setPadding(dp(10), dp(6), dp(10), dp(6))
}

/**
 * Children side by side, [gap] apart, wrapping onto new lines as artboard 4's chips; it follows the layout
 * direction, so in the app the first child sits on the right.
 */
class Flow(ctx: Context, private val gap: Int) : ViewGroup(ctx) {
    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = View.MeasureSpec.getSize(widthSpec) - paddingLeft - paddingRight
        var x = 0
        var y = 0
        var lineH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            c.measure(View.MeasureSpec.makeMeasureSpec(maxOf(0, width), View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            if (x > 0 && x + c.measuredWidth > width) {
                x = 0
                y += lineH + gap
                lineH = 0
            }
            x += c.measuredWidth + gap
            lineH = maxOf(lineH, c.measuredHeight)
        }
        setMeasuredDimension(View.MeasureSpec.getSize(widthSpec), View.resolveSize(y + lineH + paddingTop + paddingBottom, heightSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l - paddingLeft - paddingRight
        val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
        var x = 0
        var y = paddingTop
        var lineH = 0
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            if (c.visibility == View.GONE) continue
            val w = c.measuredWidth
            val h = c.measuredHeight
            if (x > 0 && x + w > width) {
                x = 0
                y += lineH + gap
                lineH = 0
            }
            val left = if (rtl) paddingLeft + width - x - w else paddingLeft + x
            c.layout(left, y, left + w, y + h)
            x += w + gap
            lineH = maxOf(lineH, h)
        }
    }
}
