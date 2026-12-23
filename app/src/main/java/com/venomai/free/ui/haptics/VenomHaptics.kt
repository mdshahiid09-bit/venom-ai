package com.venomai.free.ui.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Enterprise-grade tactile feedback engine for Venom AI.
 * Uses Android's native low-latency linear haptic actuator (HapticFeedbackConstants / predefined VibrationEffects)
 * with a zero-disk-latency RAM StateFlow so taps never block the UI thread.
 */
enum class HapticStyle(val fallbackDurationMs: Long, val fallbackAmplitude: Int) {
    /** Ultra-light tick for bottom bar tabs, chips, wheels, and sliders. */
    TICK(fallbackDurationMs = 8L, fallbackAmplitude = 60),
    /** Crisp subtle tap for section cards, navigation buttons, and send actions. */
    CLICK(fallbackDurationMs = 12L, fallbackAmplitude = 95),
    /** Mechanical snap for switches and feature toggles. */
    TOGGLE(fallbackDurationMs = 10L, fallbackAmplitude = 110),
    /** Satisfying confirmation tap for Live Orb start, Save, and Verification success. */
    CONFIRM(fallbackDurationMs = 16L, fallbackAmplitude = 140),
    /** Distinct firm thump for delete, clear, error, or lock rejection. */
    REJECT(fallbackDurationMs = 22L, fallbackAmplitude = 180),
    /** Medium thump for long-press menus. */
    LONG_PRESS(fallbackDurationMs = 18L, fallbackAmplitude = 130)
}

object VenomHaptics {
    private const val PREFS_NAME = "venom_haptics_prefs"
    private const val KEY_ENABLED = "haptics_enabled"

    private val _enabledFlow = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabledFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _enabledFlow.value = prefs.getBoolean(KEY_ENABLED, true)
            initialized = true
        }
    }

    fun isEnabled(): Boolean = _enabledFlow.value

    fun setEnabled(context: Context, enabled: Boolean) {
        _enabledFlow.value = enabled
        initialized = true
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ENABLED, enabled)
                .apply()
        }
    }

    /** Pure-JVM helper for unit testing and policy checks. */
    internal fun setEnabledForTest(enabled: Boolean) {
        _enabledFlow.value = enabled
    }

    fun perform(view: View?, style: HapticStyle) {
        if (!_enabledFlow.value || view == null) return
        val constant = resolveViewConstant(style)
        val ok = runCatching {
            view.performHapticFeedback(
                constant,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
            )
        }.getOrDefault(false)
        if (!ok) {
            perform(view.context, style)
        }
    }

    fun perform(context: Context?, style: HapticStyle) {
        if (!_enabledFlow.value || context == null) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                when (style) {
                    HapticStyle.TICK -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
                    HapticStyle.CLICK, HapticStyle.TOGGLE -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                    HapticStyle.CONFIRM -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
                    HapticStyle.REJECT, HapticStyle.LONG_PRESS -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
                }
            } else {
                VibrationEffect.createOneShot(style.fallbackDurationMs, style.fallbackAmplitude)
            }
            vibrator.vibrate(effect)
        }
    }

    private fun resolveViewConstant(style: HapticStyle): Int = when (style) {
        HapticStyle.TICK -> HapticFeedbackConstants.CLOCK_TICK
        HapticStyle.CLICK -> HapticFeedbackConstants.CONTEXT_CLICK
        HapticStyle.TOGGLE -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                HapticFeedbackConstants.SEGMENT_TICK
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
        }
        HapticStyle.CONFIRM -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.CONTEXT_CLICK
            }
        }
        HapticStyle.REJECT -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.LONG_PRESS
            }
        }
        HapticStyle.LONG_PRESS -> HapticFeedbackConstants.LONG_PRESS
    }
}
