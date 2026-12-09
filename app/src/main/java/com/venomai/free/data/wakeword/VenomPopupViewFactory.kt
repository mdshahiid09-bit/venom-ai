package com.venomai.free.data.wakeword

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

data class VenomPopupHandle(
    val rootView: View,
    val updateStatus: (String) -> Unit,
    val updateLevel: (Float) -> Unit,
    val stopAnimations: () -> Unit
)

/**
 * Shared compact Gemini-inspired dark bottom popup card used by both:
 * 1) WindowManager Wake Overlay (VenomOverlayController)
 * 2) Android Default Digital Assistant (VenomVoiceInteractionSession)
 *
 * Intentionally has NO text input field: glowing circular orb, live waveform bars,
 * "Venom AI" title, live status label, and an explicit X close button.
 */
object VenomPopupViewFactory {

    fun create(
        context: Context,
        initialStatus: String = "I'm listening...",
        animate: Boolean = true,
        onCloseClicked: () -> Unit
    ): VenomPopupHandle {
        fun dp(value: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()

        val outerContainer = FrameLayout(context).apply {
            setPadding(dp(14), dp(8), dp(14), dp(22))
        }

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(26).toFloat()
            setColor(Color.parseColor("#EE10141F"))
            setStroke(dp(1), Color.parseColor("#6638BDF8"))
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg
            elevation = dp(12).toFloat()
            setPadding(dp(16), dp(14), dp(14), dp(14))
        }

        // Glowing circular Venom orb
        val orbContainer = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginEnd = dp(12)
            }
        }
        val haloBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#4038BDF8"))
        }
        val haloView = View(context).apply {
            background = haloBg
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER)
        }
        val coreBg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.parseColor("#38BDF8"),
                Color.parseColor("#8B5CF6"),
                Color.parseColor("#10B981")
            )
        ).apply {
            shape = GradientDrawable.OVAL
        }
        val coreView = View(context).apply {
            background = coreBg
            layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
        }
        orbContainer.addView(haloView)
        orbContainer.addView(coreView)

        // Title + live status label column
        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleView = TextView(context).apply {
            text = "Venom AI"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val statusView = TextView(context).apply {
            text = initialStatus
            setTextColor(Color.parseColor("#93C5FD"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(2), 0, 0)
        }
        textCol.addView(titleView)
        textCol.addView(statusView)

        // Compact animated 5-bar waveform
        val waveRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(28)
            ).apply {
                marginEnd = dp(10)
            }
        }
        val barMultipliers = floatArrayOf(0.45f, 0.85f, 1.0f, 0.75f, 0.5f)
        val bars = barMultipliers.mapIndexed { idx, _ ->
            val barBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(4).toFloat()
                setColor(if (idx % 2 == 0) Color.parseColor("#38BDF8") else Color.parseColor("#A78BFA"))
            }
            View(context).apply {
                background = barBg
                layoutParams = LinearLayout.LayoutParams(dp(4), dp(8)).apply {
                    marginStart = dp(3)
                }
            }.also { waveRow.addView(it) }
        }

        // Visible X close button
        val closeBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#26FFFFFF"))
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = closeBg
            contentDescription = "Close Venom AI popup"
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
            setOnClickListener { onCloseClicked() }
        }

        card.addView(orbContainer)
        card.addView(textCol)
        card.addView(waveRow)
        card.addView(closeBtn)

        outerContainer.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )

        val orbPulse = if (animate) {
            ValueAnimator.ofFloat(0.88f, 1.14f).apply {
                duration = 950L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { anim ->
                    val s = anim.animatedValue as Float
                    haloView.scaleX = s
                    haloView.scaleY = s
                    haloView.alpha = (1.3f - s).coerceIn(0.25f, 0.85f)
                }
                start()
            }
        } else null

        if (animate) {
            card.alpha = 0f
            card.translationY = dp(24).toFloat()
            ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f).setDuration(180L).start()
            ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, dp(24).toFloat(), 0f).setDuration(200L).start()
        }

        return VenomPopupHandle(
            rootView = outerContainer,
            updateStatus = { label ->
                statusView.post { statusView.text = label }
            },
            updateLevel = { rawLevel ->
                val clamped = rawLevel.coerceIn(0.05f, 1f)
                waveRow.post {
                    val minH = dp(6)
                    val maxH = dp(24)
                    bars.forEachIndexed { idx, bar ->
                        val targetH = (minH + (maxH - minH) * clamped * barMultipliers[idx]).toInt()
                            .coerceIn(minH, maxH)
                        val lp = bar.layoutParams
                        if (lp.height != targetH) {
                            lp.height = targetH
                            bar.layoutParams = lp
                        }
                    }
                }
            },
            stopAnimations = {
                orbPulse?.cancel()
            }
        )
    }
}
