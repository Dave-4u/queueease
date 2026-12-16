package com.officialdev.queueease.notify

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.officialdev.queueease.R
import com.officialdev.queueease.data.Api
import com.officialdev.queueease.data.ApiException
import com.officialdev.queueease.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/*
 * TicketWatchService.kt - keeps checking your ticket while the app is in the background.
 *
 * Android stops ordinary background work quickly to save battery. A "foreground
 * service" is allowed to keep running, as long as it shows a small notification
 * so you know it's there ("Keeping an eye on D-004 for you").
 *
 * Every 15 seconds it asks the server about the ticket, hands the answer to
 * Notifier (which buzzes for "next" and "called"), and stops by itself when the
 * ticket is served, marked no-show, or removed from the phone.
 */
class TicketWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = Prefs(this)
        val code = prefs.ticketCode
        if (code == null) { stopSelf(); return START_NOT_STICKY }
        Notifier.createChannels(this)
        try {
            ServiceCompat.startForeground(this, Notifier.WATCH_ID, watchNote("Keeping an eye on your ticket for you."),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (e: Exception) {
            stopSelf(); return START_NOT_STICKY   // Android refused (e.g. app in background); the open app still polls
        }
        if (loop?.isActive != true) loop = scope.launch { watch(prefs) }
        return START_STICKY
    }

    private suspend fun watch(prefs: Prefs) {
        val api = Api(prefs.serverUrl)
        while (scope.isActive) {
            val code = prefs.ticketCode ?: break
            try {
                val t = api.ticket(code, prefs.installationId)
                Notifier.check(this, prefs, t)
                if (t.isFinished) break
                val text = when (t.status) {
                    "called" -> t.label + ": you've been called to " + (t.counter_name ?: "a counter") + "."
                    "serving" -> t.label + ": you're being served."
                    else -> t.label + ": " + t.people_ahead + " ahead of you, about " + t.wait_minutes + " min."
                }
                updateNote(text)
            } catch (e: ApiException) {
                if (e.code == 404) break        // ticket no longer exists
                updateNote("Can't reach the server right now. Still trying...")
            }
            delay(15_000)
        }
        stopSelf()
    }

    private fun watchNote(text: String) = NotificationCompat.Builder(this, Notifier.WATCH)
        .setSmallIcon(R.drawable.ic_stat_ticket)
        .setColor(0xFFE4613F.toInt())
        .setContentTitle("QueueEase")
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(Notifier.openAppIntent(this))
        .build()

    private fun updateNote(text: String) {
        if (!Notifier.canPost(this)) return
        try { NotificationManagerCompat.from(this).notify(Notifier.WATCH_ID, watchNote(text)) } catch (e: SecurityException) { }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        fun start(context: Context) {
            try {
                androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, TicketWatchService::class.java))
            } catch (e: Exception) { /* not allowed right now; the open app keeps polling instead */ }
        }
        fun stop(context: Context) { context.stopService(Intent(context, TicketWatchService::class.java)) }
    }
}
