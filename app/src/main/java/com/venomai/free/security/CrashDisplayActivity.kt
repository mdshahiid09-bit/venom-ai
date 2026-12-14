package com.venomai.free.security

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.venomai.free.MainActivity

/**
 * Zero-Compose, zero-ViewModel crash reporter Activity running in an isolated `:crash` process.
 * Ensures Venom AI never silently closes without showing the exact exception + stacktrace.
 */
class CrashDisplayActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val crashText = intent?.getStringExtra(EXTRA_CRASH_REPORT)
            ?.takeIf { it.isNotBlank() }
            ?: VenomCrashGuard.readLastCrash(this)
            ?: "Unknown crash (no stacktrace captured)."

        val dp = resources.displayMetrics.density
        fun Int.dp(): Int = (this * dp).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B1020"))
            setPadding(16.dp(), 44.dp(), 16.dp(), 24.dp())
        }

        val title = TextView(this).apply {
            text = "Venom AI — Crash Diagnostics"
            setTextColor(Color.parseColor("#FB7185"))
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Exact error captured below. Copy karke bhej do to 100% fix ho jayega:"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 13f
            setPadding(0, 6.dp(), 0, 12.dp())
        }
        root.addView(subtitle)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12.dp())
        }

        val copyBtn = Button(this).apply {
            text = "Copy Error"
            setBackgroundColor(Color.parseColor("#0EA5E9"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Venom Crash Log", crashText))
                    Toast.makeText(this@CrashDisplayActivity, "Crash log copied!", Toast.LENGTH_SHORT).show()
                }
            }
        }
        val restartBtn = Button(this).apply {
            text = "Restart App"
            setBackgroundColor(Color.parseColor("#10B981"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                runCatching {
                    val i = Intent(this@CrashDisplayActivity, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    startActivity(i)
                    finish()
                }
            }
        }
        val lpBtn = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = 8.dp()
        }
        val lpBtn2 = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        btnRow.addView(copyBtn, lpBtn)
        btnRow.addView(restartBtn, lpBtn2)
        root.addView(btnRow)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(12.dp(), 12.dp(), 12.dp(), 12.dp())
        }
        val logView = TextView(this).apply {
            text = crashText
            setTextColor(Color.parseColor("#F8FAFC"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        scroll.addView(logView)
        val lpScroll = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        )
        root.addView(scroll, lpScroll)

        setContentView(root)
    }

    companion object {
        const val EXTRA_CRASH_REPORT = "extra_crash_report"
    }
}
