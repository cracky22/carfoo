package de.cracky.carfoo

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

private const val CHANNEL_ID = "carfoo_reminders"
private const val PREF_NOTIF = "carfoo_notif"

private const val REQUEST_OPEN_APP = 0
private const val REQUEST_DAILY_ALARM = 42
private const val NOTIFICATION_ID_TEST = 999999

/** Nur bei diesen Dringlichkeitsstufen wird eine Benachrichtigung ausgelöst. */
private val NOTIFY_URGENCIES = setOf(Urgency.OVERDUE, Urgency.DUE_SOON)

object ReminderNotifier {

    // ---------------------------------------------------------------- Setup

    fun ensureChannel(ctx: Context) {
        val nm = ctx.notificationManager()
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Erinnerungen (TÜV & Ölwechsel)",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Benachrichtigt bei fälligem TÜV, Ölwechsel oder eigenen Terminen"
        }
        nm.createNotificationChannel(channel)
    }

    fun hasPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun isChannelEnabled(ctx: Context): Boolean {
        ensureChannel(ctx)
        val nm = ctx.notificationManager()
        val channel = nm.getNotificationChannel(CHANNEL_ID) ?: return false
        return nm.areNotificationsEnabled() &&
            channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun clearDedup(ctx: Context) {
        ctx.dedupPrefs().edit().clear().apply()
    }

    // ----------------------------------------------------- Test-Benachrichtigung

    fun sendTestNotification(ctx: Context, car: Car?, entries: List<Entry>): Boolean {
        if (!hasPermission(ctx)) return false
        ensureChannel(ctx)

        val (title, text) = testNotificationContent(car, entries)
        val notification = buildNotification(ctx, title, text)
        ctx.notificationManager().notify(NOTIFICATION_ID_TEST, notification)
        return true
    }

    /** Titel und Text der Test-Benachrichtigung; nutzt, falls vorhanden, die erste aktive Erinnerung. */
    private fun testNotificationContent(car: Car?, entries: List<Entry>): Pair<String, String> {
        val km = car?.let { curKm(it, entries) } ?: 0
        val status = car?.reminders
            ?.firstOrNull { it.enabled }
            ?.let { evalReminder(it, km) }

        if (car == null || status == null) {
            return "carfoo Test-Benachrichtigung" to
                "Live-Test aus dem Debug-Menü · TÜV & Ölwechsel-Benachrichtigungen aktiv"
        }
        return "Test: ${car.name} · ${status.reminder.title}" to reminderSummary(status)
    }

    // ------------------------------------------------- Echte Benachrichtigungen

    fun checkAndNotify(
        ctx: Context,
        cars: List<Car>,
        entries: List<Entry>,
        now: Long = System.currentTimeMillis()
    ) {
        if (!hasPermission(ctx)) return
        ensureChannel(ctx)

        val nm = ctx.notificationManager()
        val dedup = ctx.dedupPrefs()
        val today = dayStart(now)

        for (car in cars.filter { !it.del }) {
            val km = curKm(car, entries)

            for (reminder in car.reminders.filter { it.enabled }) {
                val status = evalReminder(reminder, km, now)
                if (status.urgency !in NOTIFY_URGENCIES) continue

                val key = dedupKey(reminder.id, status.urgency)
                if (dedup.wasNotifiedOn(key, today)) continue

                val title = "${car.name}: ${reminder.title} (${urgencyLabel(status.urgency)})"
                val notification = buildNotification(ctx, title, reminderSummary(status))
                nm.notify(reminder.id.hashCode(), notification)

                dedup.markNotified(key, today)
            }
        }
    }

    private fun urgencyLabel(urgency: Urgency): String =
        if (urgency == Urgency.OVERDUE) "Überfällig" else "Bald fällig"

    // ------------------------------------------------------------ Scheduling

    fun scheduleDaily(ctx: Context) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pendingIntent = PendingIntent.getBroadcast(
            ctx,
            REQUEST_DAILY_ALARM,
            Intent(ctx, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val firstTrigger = System.currentTimeMillis() + AlarmManager.INTERVAL_HOUR
        am.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            firstTrigger,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }

    // --------------------------------------------------------------- Helfer

    private fun buildNotification(ctx: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent(ctx))
            .setAutoCancel(true)
            .build()

    private fun openAppIntent(ctx: Context): PendingIntent =
        PendingIntent.getActivity(
            ctx,
            REQUEST_OPEN_APP,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun dedupKey(reminderId: String, urgency: Urgency) = "${reminderId}_$urgency"

    private fun SharedPreferences.wasNotifiedOn(key: String, day: Long) = getLong(key, 0L) == day

    private fun SharedPreferences.markNotified(key: String, day: Long) {
        edit().putLong(key, day).apply()
    }

    private fun Context.notificationManager() =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun Context.dedupPrefs(): SharedPreferences =
        getSharedPreferences(PREF_NOTIF, Context.MODE_PRIVATE)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext
        val store = Store(app)
        ReminderNotifier.checkAndNotify(app, store.cars, store.entries)
    }
}