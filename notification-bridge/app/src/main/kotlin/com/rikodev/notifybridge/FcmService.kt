package com.rikodev.notifybridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * FCM push — আসল instant system, poll-এর cache দেরি নাই।
 * Sender data format (সব String):
 *   title, body, priority ("1" normal / "2" জরুরি), id (ঐচ্ছিক, dedupe-এর জন্য)
 * Topic: "riko-notify"
 */
class FcmService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = data["title"] ?: message.notification?.title ?: "Riko Notify"
        val body = data["body"] ?: message.notification?.body ?: ""
        val priority = data["priority"]?.toIntOrNull() ?: 1
        val id = data["id"] ?: message.messageId ?: "fcm-${System.currentTimeMillis()}"

        val seen = Bridge.seenIds(this)
        if (id in seen) return
        seen += id
        Bridge.markSeen(this, seen)

        val notice = Notice(id, title, body, priority, System.currentTimeMillis())
        Bridge.addHistory(this, notice)
        Bridge.prefs(this).edit()
            .putLong("last_poll", System.currentTimeMillis())
            .putBoolean("last_fetch_ok", true)
            .apply()

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(NotifyService.CHANNEL, "Riko Notify",
            NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notif: Notification = NotificationCompat.Builder(this, NotifyService.CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_notify)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true)
            .setPriority(if (priority >= 2) NotificationCompat.PRIORITY_HIGH
                         else NotificationCompat.PRIORITY_DEFAULT)
            .build()
        nm.notify(id.hashCode(), notif)
    }

    companion object {
        const val TOPIC = "riko-notify"
    }
}
