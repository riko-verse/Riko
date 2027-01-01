package com.rikodev.notifybridge

import android.Manifest
import android.app.Activity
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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Riko Notify — professional dark-neon UI (UI/UX Pro Max design system:
 * minimal, high-contrast, card-based; Riko identity overrides palette to
 * neon cyan on deep navy, original over generic).
 */
class MainActivity : Activity() {

    private val bg = Color.parseColor("#05070F")
    private val card = Color.parseColor("#0E1626")
    private val cardStroke = Color.parseColor("#1C2E47")
    private val neon = Color.parseColor("#22D3EE")
    private val neonSoft = Color.parseColor("#67E8F9")
    private val fg = Color.parseColor("#F0F9FF")
    private val dim = Color.parseColor("#94A3B8")
    private val green = Color.parseColor("#34D399")
    private val amber = Color.parseColor("#FBBF24")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun cardBg(radius: Int = 20, fill: Int = card, stroke: Int = cardStroke) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(fill); setStroke(dp(1), stroke)
        }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = s; textSize = size; setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.25f)
        }

    private fun cardLayout(pad: Int = 20) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = cardBg(); setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(16) }
        elevation = dp(4).toFloat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val prefs = Bridge.prefs(this)
        val hasKey = !prefs.getString("key", "").isNullOrBlank()
        if (hasKey) NotifyService.start(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(28))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A1428"), bg, bg)
            )
        }

        // ---- Header: logo + wordmark ----
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(8), 0, dp(24))
        }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            layoutParams = LinearLayout.LayoutParams(dp(96), dp(96))
            contentDescription = "Riko Notify logo"
        })
        header.addView(label("RIKO NOTIFY", 30f, fg, bold = true).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.08f; setPadding(0, dp(10), 0, dp(4))
        })
        header.addView(label("রিকো মানেই আলাদা", 15f, neon, bold = true).apply {
            gravity = Gravity.CENTER
        })
        header.addView(label("Muse-এর খবর সরাসরি তোমার phone-এ", 13f, dim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0)
        })
        root.addView(header)

        // ---- Status card ----
        val statusCard = cardLayout()
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        }
        val lastPoll = prefs.getLong("last_poll", 0L)
        val alive = hasKey && lastPoll > 0 &&
            System.currentTimeMillis() - lastPoll < 90_000
        statusRow.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (alive) green else amber)
            }
            layoutParams = LinearLayout.LayoutParams(dp(12), dp(12))
                .apply { rightMargin = dp(10) }
        })
        statusRow.addView(label(
            when {
                !hasKey -> "Key বসানো হয়নি — নিচে key দাও"
                alive -> "সার্ভিস চলছে — খবরের জন্য শুনতেছে"
                else -> "সার্ভিস চালু হচ্ছে…"
            }, 16f, fg, bold = true))
        statusCard.addView(statusRow)
        val fmt = SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault())
        statusCard.addView(label(
            if (lastPoll > 0) "শেষ check: ${fmt.format(Date(lastPoll))}  •  প্রতি ১০ সেকেন্ডে"
            else "প্রতি ১০ সেকেন্ডে নতুন খবর check হয়",
            13f, dim).apply { setPadding(dp(22), dp(6), 0, 0) })
        root.addView(statusCard)

        // ---- Key card ----
        val keyCard = cardLayout()
        keyCard.addView(label("গোপন Key", 16f, fg, bold = true))
        keyCard.addView(label("Muse যেই key দিছে, ওইটা এখানে বসাও। Key শুধু এই phone-এই থাকে।",
            13f, dim).apply { setPadding(0, dp(4), 0, dp(14)) })
        val keyInput = EditText(this).apply {
            hint = "Key এখানে বসাও"
            setTextColor(fg); setHintTextColor(dim); textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            background = cardBg(14, Color.parseColor("#0A1220"), cardStroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            minHeight = dp(52)
            setText(prefs.getString("key", ""))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        keyCard.addView(keyInput)
        keyCard.addView(Button(this).apply {
            text = if (hasKey) "Key update কইরা চালু রাখ" else "Key save কইরা চালু কর"
            textSize = 16f; setTextColor(Color.parseColor("#04222B"))
            setTypeface(typeface, Typeface.BOLD)
            isAllCaps = false; minHeight = dp(54)
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(neon, neonSoft)
            ).apply { cornerRadius = dp(14).toFloat() }
            stateListAnimator = null
            setOnClickListener {
                val k = keyInput.text.toString().trim()
                if (k.isBlank()) {
                    Toast.makeText(this@MainActivity, "আগে key বসাও মামা", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                prefs.edit().putString("key", k).apply()
                NotifyService.start(this@MainActivity)
                Toast.makeText(this@MainActivity, "চালু হইছে মামা", Toast.LENGTH_SHORT).show()
                recreate()
            }
        })
        root.addView(keyCard)

        // ---- History ----
        root.addView(label("ইতিহাস", 20f, fg, bold = true)
            .apply { setPadding(dp(4), dp(8), 0, dp(12)) })
        val history = Bridge.history(this)
        if (history.isEmpty()) {
            val empty = cardLayout(28)
            empty.gravity = Gravity.CENTER_HORIZONTAL
            empty.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_stat_notify)
                setColorFilter(dim)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                contentDescription = null
            })
            empty.addView(label("এখনো কোনো খবর আসে নাই", 15f, dim).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(4))
            })
            empty.addView(label("খবর আসলেই এখানে দেখা যাইবো", 13f, dim).apply {
                gravity = Gravity.CENTER
            })
            root.addView(empty)
        } else {
            val timeFmt = SimpleDateFormat("dd MMM  •  HH:mm", Locale.getDefault())
            history.forEach { n ->
                val c = cardLayout(18)
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_stat_notify)
                    setColorFilter(if (n.priority >= 2) neon else dim)
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                        .apply { rightMargin = dp(10) }
                    contentDescription = null
                })
                top.addView(label(n.title, 16f, fg, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (n.priority >= 2) top.addView(label("জরুরি", 11f,
                    Color.parseColor("#04222B"), bold = true).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(999).toFloat(); setColor(neon)
                    }
                    setPadding(dp(10), dp(3), dp(10), dp(3))
                })
                c.addView(top)
                if (n.body.isNotBlank()) c.addView(label(n.body, 14f,
                    Color.parseColor("#CBD5E1")).apply { setPadding(dp(30), dp(6), 0, 0) })
                if (n.time > 0) c.addView(label(timeFmt.format(Date(n.time)), 12f, dim)
                    .apply { setPadding(dp(30), dp(8), 0, 0) })
                root.addView(c)
            }
        }

        root.addView(label("RikoDev  •  Riko মানেই আলাদা", 12f, dim).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
        })

        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg); isFillViewport = true; addView(root)
        })
    }
}
