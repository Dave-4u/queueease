package com.officialdev.queueease.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.officialdev.queueease.MainActivity
import com.officialdev.queueease.R
import com.officialdev.queueease.data.Prefs
import com.officialdev.queueease.data.TicketView

/*
 * Notifier.kt - the local alerts on the customer's phone.
 *
 * No Firebase, no cloud. The app itself asks the server "how's my ticket?"
 * every few seconds, and when the answer changes to "you're next" or
 * "you've been called", THIS file shows an Android notification.
 *
 * Each alert is shown once per ticket (Prefs remembers), so a phone doesn't
 * buzz every 15 seconds with the same news.
 */
object Notifier {
    const val ALERTS = "ticket_alerts"   // loud: "It's your turn"
    const val WATCH = "ticket_watch"     // quiet: the "keeping an eye on it" note
    const val WATCH_ID = 1

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(ALERTS, "Your turn alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Tells you when you're next and when you're called"
            })
        manager.createNotificationChannel(
            NotificationChannel(WATCH, "Watching your ticket", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A quiet note while QueueEase follows your ticket"
            })
    }

    fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Look at the latest ticket news and buzz if something new happened. */
    fun check(context: Context, prefs: Prefs, t: TicketView) {
        when {
            t.status == "called" && !prefs.alreadyNotified(t.code, "called") -> {
                prefs.markNotified(t.code, "called")
                prefs.markNotified(t.code, "next") // no point saying "next" after "called"
                show(context, t.id * 10 + 2, "It's your turn, " + t.label + "!",
                    "Please go to " + (t.counter_name ?: "the counter") + " now.")
            }
            t.status == "waiting" && t.is_next && !prefs.alreadyNotified(t.code, "next") -> {
                prefs.markNotified(t.code, "next")
                show(context, t.id * 10 + 1, "You're next! (" + t.label + ")",
                    "Start making your way over. We'll buzz again when you're called.")
            }
        }
    }

    private fun show(context: Context, id: Int, title: String, text: String) {
        if (!canPost(context)) return
        val n = NotificationCompat.Builder(context, ALERTS)
            .setSmallIcon(R.drawable.ic_stat_ticket)
            .setColor(0xFFE4613F.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (e: SecurityException) { /* permission was taken away */ }
    }
}
