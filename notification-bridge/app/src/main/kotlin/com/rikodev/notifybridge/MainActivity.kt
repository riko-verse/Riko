package com.rikodev.notifybridge

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val bg = Color.parseColor("#05070F"); val neon = Color.parseColor("#22D3EE")
        val text = Color.parseColor("#E5F6FF"); val dim = Color.parseColor("#8AA3B8")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(48, 64, 48, 48)
        }
        root.addView(TextView(this).apply {
            this.text = "RIKO NOTIFY"; textSize = 30f; setTextColor(neon)
            gravity = Gravity.CENTER; setPadding(0, 0, 0, 8)
        })
        root.addView(TextView(this).apply {
            this.text = "রিকো মানেই আলাদা — Muse-এর খবর সরাসরি phone-এ"
            textSize = 14f; setTextColor(dim); gravity = Gravity.CENTER; setPadding(0, 0, 0, 40)
        })
        val keyInput = EditText(this).apply {
            hint = "গোপন key বসা (Muse দিবে)"; setTextColor(text); setHintTextColor(dim)
            setText(Bridge.prefs(this@MainActivity).getString("key", ""))
        }
        root.addView(keyInput)
        root.addView(Button(this).apply {
            this.text = "Key save কইরা চালু কর"
            setOnClickListener {
                Bridge.prefs(this@MainActivity).edit()
                    .putString("key", keyInput.text.toString().trim()).apply()
                NotifyService.start(this@MainActivity)
                Toast.makeText(this@MainActivity, "চালু হইছে মামা", Toast.LENGTH_SHORT).show()
                recreate()
            }
        })
        root.addView(TextView(this).apply {
            this.text = "ইতিহাস"; textSize = 20f; setTextColor(neon); setPadding(0, 48, 0, 16)
        })
        val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
        val history = Bridge.history(this)
        if (history.isEmpty()) {
            root.addView(TextView(this).apply {
                this.text = "এখনো কোনো খবর আসে নাই"; setTextColor(dim)
            })
        } else history.forEach { n ->
            root.addView(TextView(this).apply {
                this.text = "• ${n.title}\n${n.body}\n${if (n.time > 0) fmt.format(Date(n.time)) else ""}"
                setTextColor(text); textSize = 15f; setPadding(0, 0, 0, 28)
            })
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(bg); addView(root) })
        if (!Bridge.prefs(this).getString("key", "").isNullOrBlank()) NotifyService.start(this)
    }
}
