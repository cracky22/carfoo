package de.cracky.carfoo

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

private const val CHANNEL_ID = "carfoo_reminders"
private const val PREF_NOTIF = "carfoo_notif"

object ReminderNotifier {
    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Erinnerungen (TÜV & Ölwechsel)", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { 
                        description = "Benachrichtigt bei fälligem TÜV, Ölwechsel oder eigenen Terminen"
                    }
            )
        }
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun isChannelEnabled(ctx: Context): Boolean {
        ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = nm.getNotificationChannel(CHANNEL_ID) ?: return false
        return nm.areNotificationsEnabled() && ch.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun clearDedup(ctx: Context) {
        ctx.getSharedPreferences(PREF_NOTIF, Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun sendTestNotification(ctx: Context, car: Car?, entries: List<Entry>): Boolean {
        if (!hasPermission(ctx)) return false
        ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).apply { 
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP 
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val km = car?.let { curKm(it, entries) } ?: 0
        val firstRem = car?.reminders?.firstOrNull { it.enabled }?.let { evalReminder(it, km) }
        val title = if (car != null && firstRem != null) {
            "Test: ${car.name} · ${firstRem.reminder.title}"
        } else {
            "carfoo Test-Benachrichtigung"
        }
        val text = if (firstRem != null) {
            reminderSummary(firstRem)
        } else {
            "Live-Test aus dem Debug-Menü · TÜV & Ölwechsel-Benachrichtigungen aktiv"
        }
        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        nm.notify(999999, n)
        return true
    }

    fun checkAndNotify(ctx: Context, cars: List<Car>, entries: List<Entry>, now: Long = System.currentTimeMillis()) {
        if (!hasPermission(ctx)) return
        ensureChannel(ctx)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sp = ctx.getSharedPreferences(PREF_NOTIF, Context.MODE_PRIVATE)
        val today = dayStart(now)
        val openIntent = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        for (car in cars.filter { !it.del }) {
            val km = curKm(car, entries)
            for (r in car.reminders.filter { it.enabled }) {
                val st = evalReminder(r, km, now)
                if (st.urgency != Urgency.OVERDUE && st.urgency != Urgency.DUE_SOON) continue
                val key = "${r.id}_${st.urgency}"
                if (sp.getLong(key, 0L) == today) continue
                val prefix = if (st.urgency == Urgency.OVERDUE) "Überfällig" else "Bald fällig"
                val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("${car.name}: ${r.title} ($prefix)")
                    .setContentText(reminderSummary(st))
                    .setContentIntent(openIntent)
                    .setAutoCancel(true)
                    .build()
                nm.notify(r.id.hashCode(), n)
                sp.edit().putLong(key, today).apply()
            }
        }
    }

    fun scheduleDaily(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            ctx, 42, Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val firstTrigger = System.currentTimeMillis() + AlarmManager.INTERVAL_HOUR
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, firstTrigger, AlarmManager.INTERVAL_DAY, pi)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val st = Store(context.applicationContext)
        ReminderNotifier.checkAndNotify(context.applicationContext, st.cars, st.entries)
    }
}
