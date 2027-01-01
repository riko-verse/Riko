package com.rikodev.notifybridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlin.concurrent.thread

class NotifyService : Service() {
    @Volatile private var running = true
    @Volatile private var threadStarted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Riko Notify",
            NotificationManager.IMPORTANCE_HIGH))
        startForeground(1, NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle("Riko Notify চলতেছে")
            .setContentText("Muse-এর খবরের জন্য শুনতেছি")
            .setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW).build())
        if (threadStarted) return START_STICKY
        threadStarted = true
        thread(isDaemon = true) {
            while (running) {
                try { poll(nm) } catch (e: Exception) {
                    Bridge.prefs(this).edit().putBoolean("last_fetch_ok", false).apply()
                }
                try { Thread.sleep(10_000) } catch (e: InterruptedException) { }
            }
        }
        return START_STICKY
    }

    private fun poll(nm: NotificationManager) {
        Bridge.prefs(this).edit().putLong("last_poll", System.currentTimeMillis()).apply()
        val seen = Bridge.seenIds(this)
        val fetched = Bridge.fetch(this)
        Bridge.prefs(this).edit().putBoolean("last_fetch_ok", true).apply()
        val fresh = fetched.filter { it.id !in seen }
        if (fresh.isEmpty()) return
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fresh.forEach { n ->
            seen += n.id; Bridge.addHistory(this, n)
            val notif: Notification = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(n.title).setContentText(n.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.body))
                .setContentIntent(open).setAutoCancel(true)
                .setPriority(if (n.priority >= 2) NotificationCompat.PRIORITY_HIGH
                             else NotificationCompat.PRIORITY_DEFAULT)
                .build()
            nm.notify(n.id.hashCode(), notif)
        }
        Bridge.markSeen(this, seen)
    }

    override fun onDestroy() { running = false; super.onDestroy() }

    companion object {
        const val CHANNEL = "riko_notify"
        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, NotifyService::class.java))
        }
    }
}
