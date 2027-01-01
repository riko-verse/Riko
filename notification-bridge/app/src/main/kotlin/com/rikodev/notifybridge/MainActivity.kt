package com.rikodev.notifybridge

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.firebase.messaging.FirebaseMessaging
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * RIKO NOTIFY — light professional UI matching the reference design:
 * pale blue gradient, white rounded cards with soft shadow, blue R logo,
 * status card with green accent, encryption key card, history cards.
 */
class MainActivity : Activity() {

    private val ink = Color.parseColor("#0F1E3D")
    private val sub = Color.parseColor("#475569")
    private val muted = Color.parseColor("#64748B")
    private val blue = Color.parseColor("#2563EB")
    private val blueDark = Color.parseColor("#1D4ED8")
    private val blueSoft = Color.parseColor("#DBEAFE")
    private val green = Color.parseColor("#16A34A")
    private val greenBg = Color.parseColor("#DCFCE7")
    private val orange = Color.parseColor("#EA580C")
    private val orangeBg = Color.parseColor("#FFEDD5")
    private val line = Color.parseColor("#E2E8F0")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(fill: Int, radius: Int = 18, stroke: Int? = null) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat(); setColor(fill)
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun label(s: String, size: Float, color: Int = ink, bold: Boolean = false) =
        TextView(this).apply {
            text = s; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.2f)
        }

    private fun icon(res: Int, size: Int, tint: Int? = null) = ImageView(this).apply {
        setImageResource(res)
        if (tint != null) setColorFilter(tint)
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
        contentDescription = null
    }

    private fun iconBox(res: Int, box: Int = 52, iconSize: Int = 28) = FrameLayout(this).apply {
        background = round(blueSoft, 14)
        layoutParams = LinearLayout.LayoutParams(dp(box), dp(box))
        addView(icon(res, iconSize).apply {
            layoutParams = FrameLayout.LayoutParams(dp(iconSize), dp(iconSize), Gravity.CENTER)
        })
    }

    private fun card(pad: Int = 16) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = round(Color.WHITE, 20, line)
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        elevation = dp(3).toFloat()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun badge(text: String, fg: Int, bg: Int) = label(text, 11f, fg, bold = true).apply {
        background = round(bg, 999)
        setPadding(dp(12), dp(5), dp(12), dp(5))
        gravity = Gravity.CENTER
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    }

    private fun spacer(w: Int = 0, h: Int = 0) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(w), dp(h))
    }

    private fun weight1() = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        // FCM topic subscribe — key থাকুক বা না থাকুক, instant push-এর জন্য
        try {
            FirebaseMessaging.getInstance().subscribeToTopic(FcmService.TOPIC)
        } catch (e: Exception) { /* Firebase না থাকলেও app মরবে না */ }
        val prefs = Bridge.prefs(this)
        val hasKey = !prefs.getString("key", "").isNullOrBlank()
        if (hasKey) NotifyService.start(this)
        val showAll = intent?.getBooleanExtra("show_all", false) ?: false

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#EFF6FF"), Color.parseColor("#F8FAFC"),
                    Color.parseColor("#ECFDF5"))
            )
        }

        // ---------- Header ----------
        val header = row().apply { setPadding(dp(2), dp(2), dp(2), dp(14)) }
        header.addView(FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(blue, blueDark)
            ).apply { cornerRadius = dp(16).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
                .apply { rightMargin = dp(14) }
            elevation = dp(4).toFloat()
            addView(label("R", 32f, Color.WHITE, bold = true).apply {
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER)
            })
        })
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutParams = weight1()
            addView(label("RIKO NOTIFY", 23f, ink, bold = true).apply { letterSpacing = 0.01f })
            addView(label("রিকো মানেই আলাদা", 14f, sub).apply { setPadding(0, dp(2), 0, 0) })
        })
        header.addView(FrameLayout(this).apply {
            background = round(Color.WHITE, 999, line)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
            elevation = dp(2).toFloat(); isClickable = true; isFocusable = true
            contentDescription = "Settings"
            addView(icon(R.drawable.ic_gear, 24).apply {
                layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
            })
            setOnClickListener {
                Toast.makeText(this@MainActivity,
                    "Key আর status নিচের card-এই আছে মামা", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(header)

        // ---------- Status card ----------
        val lastPoll = prefs.getLong("last_poll", 0L)
        val lastOk = prefs.getBoolean("last_fetch_ok", false)
        val alive = hasKey && lastPoll > 0 && System.currentTimeMillis() - lastPoll < 90_000
        val statusOuter = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val statusCard = card().apply {
            (layoutParams as LinearLayout.LayoutParams).bottomMargin = 0
        }
        val sTop = row()
        sTop.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (alive) green else Color.parseColor("#F59E0B"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(14), dp(14)).apply { rightMargin = dp(10) }
        })
        sTop.addView(label(
            when {
                !hasKey -> "Key বসানো হয়নি"
                alive -> "Riko Notify চলছে"
                else -> "Riko Notify চালু হচ্ছে"
            }, 17f, ink, bold = true).apply { layoutParams = weight1() })
        sTop.addView(badge(if (alive) "RUNNING" else "STARTING",
            if (alive) green else orange, if (alive) greenBg else orangeBg))
        statusCard.addView(sTop)

        val timeFmt = SimpleDateFormat("h:mm:ss a", Locale.US)
        val checkRow = row().apply { setPadding(dp(24), dp(5), 0, dp(10)) }
        checkRow.addView(icon(R.drawable.ic_clock, 17).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(7)
        })
        checkRow.addView(label(
            if (lastPoll > 0) "সর্বশেষ check: আজ, ${timeFmt.format(Date(lastPoll))}"
            else "সর্বশেষ check: এখনো হয়নি", 13.5f, sub))
        statusCard.addView(checkRow)
        statusCard.addView(View(this).apply {
            setBackgroundColor(line)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                .apply { bottomMargin = dp(10) }
        })

        fun stat(res: Int, title: String, value: String, valueColor: Int): LinearLayout {
            val col = row().apply { layoutParams = weight1() }
            col.addView(icon(res, 20).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(5)
            })
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(title, 10f, muted).apply { maxLines = 1 })
                addView(label(value, 12f, valueColor, bold = true).apply {
                    maxLines = 1
                    setPadding(0, dp(2), 0, 0)
                })
            })
            return col
        }
        fun divider() = View(this).apply {
            setBackgroundColor(line)
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(34))
                .apply { leftMargin = dp(3); rightMargin = dp(3) }
        }
        val stats = row()
        stats.addView(stat(R.drawable.ic_tower, "FCM Push", "Instant", ink))
        stats.addView(divider())
        stats.addView(stat(R.drawable.ic_wifi, "Connection",
            if (lastOk) "Connected" else "Waiting",
            if (lastOk) green else orange))
        stats.addView(divider())
        stats.addView(stat(R.drawable.ic_check_circle, "Last Fetch",
            if (lastOk) "Successful" else "Pending",
            if (lastOk) ink else orange))
        statusCard.addView(stats)
        statusOuter.addView(statusCard)
        // green left accent like reference
        statusOuter.addView(View(this).apply {
            background = round(green, 999)
            layoutParams = FrameLayout.LayoutParams(dp(5), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL).apply { topMargin = dp(14); bottomMargin = dp(14) }
        })
        root.addView(statusOuter)

        // ---------- Encryption key card ----------
        val keyCard = card()
        val kTop = row()
        kTop.addView(iconBox(R.drawable.ic_key).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(14)
        })
        kTop.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutParams = weight1()
            addView(label("Encryption Key", 17f, ink, bold = true))
        })
        if (hasKey) kTop.addView(badge("✓ SAVED", green, greenBg))
        keyCard.addView(kTop)

        val keyRow = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val keyInput = EditText(this).apply {
            hint = "Key এখানে বসাও"
            setTextColor(ink); setHintTextColor(muted); textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = round(Color.parseColor("#F1F5F9"), 12, line)
            setPadding(dp(16), dp(10), dp(52), dp(10))
            minHeight = dp(48)
            setText(prefs.getString("key", ""))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT)
        }
        keyRow.addView(keyInput)
        var shown = false
        keyRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_eye_off)
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(26),
                Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = dp(14) }
            contentDescription = "Key দেখাও/লুকাও"; isClickable = true; isFocusable = true
            setOnClickListener {
                shown = !shown
                keyInput.inputType = InputType.TYPE_CLASS_TEXT or
                    if (shown) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_TEXT_VARIATION_PASSWORD
                keyInput.setSelection(keyInput.text.length)
            }
        })
        keyCard.addView(keyRow)

        val shieldRow = row().apply { setPadding(dp(2), dp(9), 0, dp(12)) }
        shieldRow.addView(icon(R.drawable.ic_shield, 18).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(8)
        })
        shieldRow.addView(label(
            "এই key ব্যবহার করে GitHub থেকে পাওয়া encrypted message decrypt করা হবে।",
            10.5f, sub).apply { layoutParams = weight1() })
        keyCard.addView(shieldRow)

        keyCard.addView(Button(this).apply {
            text = if (hasKey) "Key update কইরা চালু রাখ" else "Key save কইরা চালু কর"
            setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_refresh, 0, 0, 0)
            compoundDrawablePadding = dp(10)
            textSize = 16f; setTextColor(Color.WHITE)
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = false; minHeight = dp(50); stateListAnimator = null
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(blue, blueDark)
            ).apply { cornerRadius = dp(14).toFloat() }
            elevation = dp(3).toFloat()
            setOnClickListener {
                val k = keyInput.text.toString().trim()
                if (k.isBlank()) {
                    Toast.makeText(this@MainActivity, "আগে key বসাও মামা",
                        Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.edit().putString("key", k).apply()
                NotifyService.start(this@MainActivity)
                Toast.makeText(this@MainActivity, "চালু হইছে মামা", Toast.LENGTH_SHORT).show()
                recreate()
            }
        })
        root.addView(keyCard)

        // ---------- History header ----------
        val hHead = row().apply { setPadding(dp(2), dp(2), dp(2), dp(10)) }
        hHead.addView(iconBox(R.drawable.ic_bell, 46, 24).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(12)
        })
        hHead.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutParams = weight1()
            addView(label("নোটিফিকেশন ইতিহাস", 16f, ink, bold = true).apply { maxLines = 1 })
            addView(label("সাম্প্রতিক পাওয়া খবর", 13f, muted).apply {
                setPadding(0, dp(2), 0, 0)
            })
        })
        hHead.addView(label(if (showAll) "কম দেখুন ↑" else "সব দেখুন →", 13f, blue, bold = true).apply {
            background = round(Color.WHITE, 999, Color.parseColor("#BFDBFE"))
            setPadding(dp(16), dp(9), dp(16), dp(9))
            isClickable = true; isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@MainActivity, MainActivity::class.java)
                    .putExtra("show_all", !showAll))
                finish()
            }
        })
        root.addView(hHead)

        // ---------- History cards ----------
        val history = try { Bridge.history(this) } catch (e: Exception) { emptyList() }
        if (history.isEmpty()) {
            val empty = card(26).apply { gravity = Gravity.CENTER_HORIZONTAL }
            empty.addView(iconBox(R.drawable.ic_bell, 56, 30))
            empty.addView(label("এখনো কোনো খবর আসে নাই", 15f, sub, bold = true).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(4))
            })
            empty.addView(label("খবর আসলেই এখানে দেখা যাইবো", 13f, muted).apply {
                gravity = Gravity.CENTER
            })
            root.addView(empty)
        } else {
            val histFmt = SimpleDateFormat("h:mm a", Locale.US)
            val shownList = if (showAll) history else history.take(2)
            shownList.forEach { n ->
                val c = card(14)
                val top = row()
                top.addView(iconBox(R.drawable.ic_bell, 48, 26).apply {
                    (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(14)
                })
                top.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; layoutParams = weight1()
                    addView(label(n.title, 15f, ink, bold = true))
                    if (n.time > 0) addView(label("আজ, ${histFmt.format(Date(n.time))}",
                        12.5f, muted).apply { setPadding(0, dp(3), 0, 0) })
                    if (n.body.isNotBlank()) addView(label(n.body, 12.5f, sub).apply {
                        setPadding(0, dp(5), 0, 0); maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                })
                if (n.priority >= 2) top.addView(badge("জরুরি", orange, orangeBg).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { rightMargin = dp(6) }
                })
                top.addView(label("›", 26f, muted).apply { gravity = Gravity.CENTER })
                c.addView(top)
                c.addView(View(this).apply {
                    setBackgroundColor(line)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                        .apply { topMargin = dp(10); bottomMargin = dp(9) }
                })
                val bottom = row()
                bottom.addView(icon(R.drawable.ic_star, 18).apply {
                    (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(6)
                })
                bottom.addView(label("Priority ${n.priority}", 13f, sub)
                    .apply { layoutParams = weight1() })
                bottom.addView(icon(R.drawable.ic_check_circle, 18).apply {
                    (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(6)
                })
                bottom.addView(label("Delivered", 13f, green, bold = true))
                c.addView(bottom)
                root.addView(c)
            }
        }

        // ---------- Footer ----------
        val footer = row().apply {
            gravity = Gravity.CENTER; setPadding(dp(10), dp(8), dp(10), dp(4))
        }
        footer.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(1))
        })
        footer.addView(label("  RIKO NOTIFY  •  Powered by RIKO  ", 12f, muted))
        footer.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#CBD5E1"))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(1))
        })
        root.addView(footer)

        // pale blue / mint wave blobs behind content, like reference
        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F2F7FE"))
        }
        frame.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#93C5FD"), Color.parseColor("#EFF6FF"))
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(260).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(dp(520), dp(520),
                Gravity.TOP or Gravity.END).apply { topMargin = -dp(240); rightMargin = -dp(200) }
        })
        frame.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#6EE7B7"), Color.parseColor("#EFF6FF"))
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(240).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(dp(480), dp(480),
                Gravity.BOTTOM or Gravity.START).apply { bottomMargin = -dp(220); leftMargin = -dp(190) }
        })
        frame.addView(ScrollView(this).apply {
            isFillViewport = true; addView(root)
        })
        setContentView(frame)
    }
}
