package com.venomai.free.shortcuts

import android.content.Context

class ShortcutsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<ShortcutItem> {
        val raw = prefs.getString(KEY_ITEMS, null)
        return ShortcutsCatalog.deserializeJson(raw)
    }

    fun save(items: List<ShortcutItem>) {
        prefs.edit().putString(KEY_ITEMS, ShortcutsCatalog.serializeJson(items)).apply()
    }

    fun resetToDefaults(): List<ShortcutItem> {
        save(ShortcutsCatalog.DEFAULT_SHORTCUTS)
        return ShortcutsCatalog.DEFAULT_SHORTCUTS
    }

    companion object {
        private const val PREFS_NAME = "venom_shortcuts_hub_prefs"
        private const val KEY_ITEMS = "pinned_shortcuts_v1"
    }
}
