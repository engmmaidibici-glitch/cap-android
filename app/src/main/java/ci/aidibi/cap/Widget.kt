package ci.aidibi.cap

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews

/**
 * The home screen widget (artboard «7 · التذكيرات»): today's ring, the streak, today's mission and, until he has
 * talked, a «تحدّث» button. It follows the phone's light or dark. The system also updates it every half hour,
 * which is what turns it red again after midnight.
 */
class Widget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) { update(ctx) }

    companion object {
        fun update(context: Context) {
            val ctx = context.applicationContext // the phone's light or dark, not the screen's
            try {
                val mgr = AppWidgetManager.getInstance(ctx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, Widget::class.java))
                if (ids.isEmpty()) return
                mgr.updateAppWidget(ids, views(ctx))
            } catch (e: Exception) {
                // A widget that cannot be drawn must not take down the lesson or the alarm that asked for it.
            }
        }

        private fun views(ctx: Context): RemoteViews {
            val today = Reminders.today(ctx)
            val w = WidgetModel.build(today.practiceMin, today.talkDone, today.streak, Prefs.times(ctx).morning, today.plan.light)
            val color = ctx.getColor(
                when (w.ring) {
                    Ring.RED -> R.color.w_red
                    Ring.GOING -> R.color.w_accent
                    Ring.MET -> R.color.w_green
                },
            )
            val rv = RemoteViews(ctx.packageName, R.layout.widget)
            rv.setImageViewBitmap(R.id.w_ring, ring(ctx, w, color))
            rv.setContentDescription(R.id.w_ring, Txt.minutes(w.minutes))
            rv.setTextViewText(R.id.w_title, w.title)
            rv.setTextColor(R.id.w_title, color)
            rv.setTextViewText(R.id.w_sub, w.sub)
            rv.setTextViewText(R.id.w_note, w.note)
            rv.setViewVisibility(R.id.w_note, if (w.note.isEmpty()) View.GONE else View.VISIBLE)
            val mission = mission(ctx, today)
            rv.setTextViewText(R.id.w_mission, mission?.let { "«\u00A0$it\u00A0»" } ?: "")
            rv.setViewVisibility(R.id.w_mission, if (mission == null || w.ring == Ring.MET) View.GONE else View.VISIBLE)
            rv.setTextViewText(R.id.w_talk, Txt.TAB_TALK)
            rv.setViewVisibility(R.id.w_talk, if (w.talkButton) View.VISIBLE else View.GONE)

            val app = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent(ctx, MainActivity::class.java)
            val open = PendingIntent.getActivity(ctx, 0, app, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            rv.setOnClickPendingIntent(R.id.w_root, open)
            rv.setOnClickPendingIntent(R.id.w_talk, open)
            return rv
        }

        /** Today's mission sentence, once the home screen has given one. */
        private fun mission(ctx: Context, today: Today): String? {
            val db = Db(ctx)
            try {
                val id = db.missionFor(today.date) ?: return null
                return db.allChunks(Content.fromAssets(ctx)).firstOrNull { it.id == id }?.fr
            } finally {
                db.close()
            }
        }

        /** RemoteViews cannot hold a custom view, so the ring is drawn into a picture of 72 dp. */
        private fun ring(ctx: Context, w: WidgetView, color: Int): Bitmap {
            val size = ctx.dp(72)
            val stroke = ctx.dp(7).toFloat()
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val oval = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
            }
            line.color = alpha(color, 51)
            canvas.drawOval(oval, line)
            line.color = color
            // No minutes yet still shows a short arc.
            val sweep = if (w.ring == Ring.MET) 360f else maxOf(12f, 360f * w.minutes / w.target).coerceAtMost(360f)
            canvas.drawArc(oval, -90f, sweep, false, line)

            val mid = size / 2f
            if (w.ring == Ring.MET) {
                val u = size / 72f
                line.strokeWidth = 4 * u
                line.strokeJoin = Paint.Join.ROUND
                canvas.drawPath(Path().apply { moveTo(24 * u, 37 * u); lineTo(32 * u, 45 * u); lineTo(48 * u, 28 * u) }, line)
            } else {
                val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    textAlign = Paint.Align.CENTER
                    textSize = ctx.dp(20).toFloat()
                    typeface = Fonts.arabic(ctx, 700)
                }
                canvas.drawText(w.minutes.toString(), mid, mid + ctx.dp(3), text)
                text.textSize = ctx.dp(10).toFloat()
                canvas.drawText(Txt.ringOf(w.target), mid, mid + ctx.dp(17), text)
            }
            return bitmap
        }
    }
}
