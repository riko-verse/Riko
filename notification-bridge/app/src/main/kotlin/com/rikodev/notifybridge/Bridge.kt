package com.rikodev.notifybridge

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class Notice(val id: String, val title: String, val body: String, val priority: Int, val time: Long)

object Bridge {
    const val DEFAULT_URL =
        "https://raw.githubusercontent.com/riko-verse/Riko/Riko-agent/notification-bridge/notifications.json"

    fun prefs(ctx: Context) = ctx.getSharedPreferences("bridge", Context.MODE_PRIVATE)

    /** notifications.json: {"messages":[{"id":"..","iv":"b64","data":"b64"}]}
     *  data = AES-256-GCM(key, {"title","body","priority","time"}) */
    fun fetch(ctx: Context): List<Notice> {
        val keyB64 = prefs(ctx).getString("key", "") ?: ""
        if (keyB64.isBlank()) return emptyList()
        val url = prefs(ctx).getString("url", DEFAULT_URL) ?: DEFAULT_URL
        val conn = URL(url + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
        conn.connectTimeout = 10000; conn.readTimeout = 10000
        conn.setRequestProperty("Cache-Control", "no-cache")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val arr = JSONObject(text).optJSONArray("messages") ?: JSONArray()
        val key = SecretKeySpec(Base64.decode(keyB64, Base64.DEFAULT), "AES")
        val out = mutableListOf<Notice>()
        for (i in 0 until arr.length()) {
            try {
                val m = arr.getJSONObject(i)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key,
                    GCMParameterSpec(128, Base64.decode(m.getString("iv"), Base64.DEFAULT)))
                val plain = String(cipher.doFinal(Base64.decode(m.getString("data"), Base64.DEFAULT)))
                val j = JSONObject(plain)
                out += Notice(m.getString("id"), j.optString("title", "Riko"),
                    j.optString("body", ""), j.optInt("priority", 1), j.optLong("time", 0))
            } catch (e: Exception) { /* wrong key / corrupt entry: skip */ }
        }
        return out
    }

    fun seenIds(ctx: Context): MutableSet<String> =
        (prefs(ctx).getStringSet("seen", emptySet()) ?: emptySet()).toMutableSet()

    fun markSeen(ctx: Context, ids: Set<String>) {
        prefs(ctx).edit().putStringSet("seen", ids).apply()
    }

    fun history(ctx: Context): List<Notice> {
        val raw = prefs(ctx).getString("history", "[]") ?: "[]"
        val arr = try { JSONArray(raw) } catch (e: Exception) { return emptyList() }
        val out = mutableListOf<Notice>()
        for (i in 0 until arr.length()) {
            try {
                val j = arr.getJSONObject(i)
                out += Notice(j.optString("id", "$i"), j.optString("title", "Riko"),
                    j.optString("body", ""), j.optInt("priority", 1), j.optLong("time", 0))
            } catch (e: Exception) { /* one bad entry must not kill the app */ }
        }
        return out
    }

    fun addHistory(ctx: Context, n: Notice) {
        val list = (listOf(n) + history(ctx)).take(100)
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title)
            .put("body", it.body).put("priority", it.priority).put("time", it.time)) }
        prefs(ctx).edit().putString("history", arr.toString()).apply()
    }
}
