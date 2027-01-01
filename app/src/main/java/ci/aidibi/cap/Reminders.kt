package ci.aidibi.cap

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Where the day stands, read from the stored days: what the reminders and the widget go by. */
data class Today(val date: LocalDate, val plan: Plan, val practiceMin: Int, val talkDone: Boolean, val streak: Int)

/**
 * The alarms and notifications. One alarm at a time is set for the next slot; when it rings, [AlarmReceiver]
 * shows the reminder and sets the following one. Alarms are exact, so they ring on the minute: an inexact one may
 * be held back an hour or more. Where exact alarms are refused
 * (Android 12 lets him turn them off), an inexact one is set and Settings says so.
 */
object Reminders {
    const val ACTION_SLOT = "ci.aidibi.cap.SLOT"
    /** A swiped evening reminder coming back. */
    const val ACTION_REPOST = "ci.aidibi.cap.REPOST"
    const val EXTRA_SLOT = "slot"
    /** The day the alarm or notification belongs to, ISO text. */
    const val EXTRA_DATE = "date"

    private const val CHANNEL_ID = "reminders"
    private const val REQ_SLOT = 1
    private const val REQ_REPOST = 2
    private const val REQ_OPEN = 3
    private const val REQ_DISMISS = 4

    fun today(ctx: Context): Today {
        val date = LocalDate.now()
        val first = Prefs.firstDay(ctx)
        val db = Db(ctx)
        val logs = try { db.days(first, date) } finally { db.close() }
        val plan = DayPlan.build(HomeModel.dayInput(date, first, logs, Prefs.times(ctx), light = date in Prefs.lightDays(ctx)))
        val talk = logs.firstOrNull { it.date == date }?.talkDone == true
        return Today(date, plan, HomeModel.practiceMin(logs, date), talk, HomeModel.streak(logs, date))
    }

    /** Sets the alarm for the next slot, replacing the one set before. */
    fun schedule(ctx: Context) {
        val (slot, at) = ReminderLogic.next(LocalDateTime.now(), Prefs.times(ctx))
        setAlarm(ctx, REQ_SLOT, ACTION_SLOT, slot, at)
    }

    /** Sets the return of a reminder swiped away now, unless it is too late in the day. */
    fun scheduleRepost(ctx: Context, slot: Slot) {
        val now = LocalDateTime.now()
        val at = ReminderLogic.repostAfterDismiss(now.toLocalTime()) ?: return
        setAlarm(ctx, REQ_REPOST, ACTION_REPOST, slot, now.toLocalDate().atTime(at))
    }

    private fun setAlarm(ctx: Context, request: Int, action: String, slot: Slot, at: LocalDateTime) {
        val intent = Intent(ctx, AlarmReceiver::class.java).setAction(action)
            .putExtra(EXTRA_SLOT, slot.name)
            .putExtra(EXTRA_DATE, at.toLocalDate().toString())
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarms = ctx.getSystemService(AlarmManager::class.java)
        val ring = PendingIntent.getBroadcast(ctx, request, intent, FLAGS)
        if (exact(ctx)) {
            try {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, ring)
                return
            } catch (e: SecurityException) {
                // refused between the check and the call: the inexact one below
            }
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, ring)
    }

    /** Whether alarms may ring on the minute; always, except when he turned them off on Android 12. */
    fun exact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Shows the slot's reminder if what it reminds of is still not done. [quietly]: it is on the screen already and only its words change. */
    fun show(ctx: Context, slot: Slot, quietly: Boolean = false) {
        val t = today(ctx)
        if (!ReminderLogic.shouldNotify(slot, t.plan)) return
        val (title, body) = ReminderLogic.text(slot, t.plan, maxOf(0, t.plan.target - t.practiceMin))
        val manager = ctx.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, Txt.CHANNEL, NotificationManager.IMPORTANCE_DEFAULT))

        val app = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName) ?: Intent(ctx, MainActivity::class.java)
        val open = PendingIntent.getActivity(ctx, REQ_OPEN, app, FLAGS)
        val evening = slot == Slot.EVENING || slot == Slot.LAST
        val midnight = t.date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val b = Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_mic)
            .setColor(ctx.getColor(R.color.accent))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_mic), Txt.START_NOW, open).build())
            .setCategory(Notification.CATEGORY_REMINDER)
            .setAutoCancel(!evening)
            .setOngoing(evening)
            .setOnlyAlertOnce(quietly)
            // Yesterday's reminder does not stay into today.
            .setTimeoutAfter(maxOf(1L, midnight - System.currentTimeMillis()))
        if (evening) {
            // Android 14+ lets an ongoing notification be swiped away: it then comes back.
            val gone = Intent(ctx, DismissReceiver::class.java)
                .putExtra(EXTRA_SLOT, slot.name)
                .putExtra(EXTRA_DATE, t.date.toString())
            b.setDeleteIntent(PendingIntent.getBroadcast(ctx, REQ_DISMISS, gone, FLAGS))
        }
        manager.notify(id(slot), b.build())
        if (evening) manager.cancel(id(Slot.NOON)) // the evening one speaks of the listening too
    }

    /**
     * After a step: a reminder with nothing left to say goes away, one that still stands says what is left now,
     * and the next alarm and widget are refreshed.
     */
    fun stepDone(ctx: Context) {
        val plan = today(ctx).plan
        val manager = ctx.getSystemService(NotificationManager::class.java)
        val shown = manager.activeNotifications.map { it.id }.toSet()
        for (slot in ReminderLogic.standing(LocalDateTime.now().toLocalTime(), Prefs.times(ctx))) when {
            !ReminderLogic.shouldNotify(slot, plan) -> manager.cancel(id(slot))
            id(slot) in shown -> show(ctx, slot, quietly = true)
        }
        schedule(ctx)
        Widget.update(ctx)
    }

    /** The last reminder takes the evening one's place: there is never more than one evening notification. */
    private fun id(slot: Slot): Int = when (slot) {
        Slot.MORNING -> 1
        Slot.NOON -> 2
        Slot.EVENING, Slot.LAST -> 3
    }

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    /** The slot and date an alarm or a swipe carries; null when the slot is missing or unknown. */
    fun slotOf(i: Intent): Slot? = Slot.values().firstOrNull { it.name == i.getStringExtra(EXTRA_SLOT) }

    /** False for a broadcast left over from another day (an alarm held back past midnight). */
    fun isForToday(i: Intent): Boolean = i.getStringExtra(EXTRA_DATE) == LocalDate.now().toString()
}
