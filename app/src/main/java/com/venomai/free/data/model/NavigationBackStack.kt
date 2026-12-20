package com.venomai.free.data.model

/**
 * Pure-Kotlin, bounded navigation backstack for Venom AI's Compose single-activity router.
 * Ensures multi-level back navigation works identically for ALL AppScreen routes
 * (e.g. Main -> MenuHub -> VenomLabSection -> DiagnosticsLabSection -> Back -> Back -> Back).
 */
class NavigationBackStack(private val maxDepth: Int = 24) {
    private val stack = ArrayDeque<AppScreen>()

    @Synchronized
    fun onNavigate(current: AppScreen, target: AppScreen) {
        if (target == current) return
        if (target == AppScreen.Main) {
            stack.clear()
            return
        }
        if (current != AppScreen.Splash && stack.lastOrNull() != current) {
            stack.addLast(current)
            while (stack.size > maxDepth) {
                stack.removeFirst()
            }
        }
    }

    @Synchronized
    fun pop(current: AppScreen): AppScreen {
        if (current == AppScreen.Main || current == AppScreen.Splash) {
            stack.clear()
            return AppScreen.Main
        }
        while (stack.isNotEmpty()) {
            val prev = stack.removeLast()
            if (prev != current && prev != AppScreen.Splash) {
                return prev
            }
        }
        return AppScreen.Main
    }

    @Synchronized
    fun peek(): AppScreen = stack.lastOrNull() ?: AppScreen.Main

    @Synchronized
    fun clear() {
        stack.clear()
    }

    @Synchronized
    fun size(): Int = stack.size
}
