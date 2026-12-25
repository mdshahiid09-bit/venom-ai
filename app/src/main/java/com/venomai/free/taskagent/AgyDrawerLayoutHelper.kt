package com.venomai.free.taskagent

/**
 * Pure, unit-testable responsive sizing & system-inset helpers for the full-height
 * Venom AI Navigation Drawer (`AgyDrawerOverlay`).
 *
 * Root cause prevented:
 * - On several Android OEM skins, Compose `Dialog` windows return `0.dp` for
 *   `statusBarsPadding()` / `navigationBarsPadding()` or ignore keyboard height,
 *   causing the bottom footer (`Settings` + `+ New`) to clip behind the Android
 *   navigation bar or keyboard.
 * - Taking the safe maximum of Compose window insets, Dialog root insets, and
 *   host Activity root insets (plus IME bottom inset) keeps the drawer height
 *   strictly within the visible screen bounds across every Android screen size.
 */
object AgyDrawerLayoutHelper {

    fun computeDrawerWidthDp(screenWidthDp: Int): Float {
        if (screenWidthDp <= 0) return 320f
        val maxCap = if (screenWidthDp >= 720) 400f else 368f
        val minWidth = if (screenWidthDp < 320) (screenWidthDp * 0.90f) else 260f
        return (screenWidthDp * 0.86f).coerceIn(minWidth, maxCap).coerceAtMost(screenWidthDp.toFloat())
    }

    fun computeEffectiveTopInsetDp(
        composeStatusTopDp: Float,
        composeCutoutTopDp: Float,
        compatRootTopDp: Float
    ): Float = maxOf(0f, composeStatusTopDp, composeCutoutTopDp, compatRootTopDp)

    fun computeEffectiveBottomInsetDp(
        composeNavBottomDp: Float,
        composeTappableBottomDp: Float,
        compatNavBottomDp: Float,
        compatGestureBottomDp: Float,
        imeBottomDp: Float = 0f
    ): Float {
        val barBottom = maxOf(0f, composeNavBottomDp, composeTappableBottomDp, compatNavBottomDp)
        val systemBottom = if (barBottom > 0f) barBottom else maxOf(0f, compatGestureBottomDp)
        return maxOf(systemBottom, maxOf(0f, imeBottomDp))
    }

    fun computeDrawerContentHeightBudgetDp(
        screenHeightDp: Float,
        topInsetDp: Float,
        bottomInsetDp: Float,
        headerHeightDp: Float,
        footerHeightDp: Float
    ): Float = (screenHeightDp - maxOf(0f, topInsetDp) - maxOf(0f, bottomInsetDp) - headerHeightDp - footerHeightDp)
        .coerceAtLeast(0f)
}
