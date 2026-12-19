package com.venomai.free.keyboard

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.venomKeyboardDataStore by preferencesDataStore(name = "venom_keyboard_prefs")

object VenomKeyboardRepository {
    private val KEY_ENABLED = booleanPreferencesKey("vk_live_typing_enabled")
    private val KEY_SPEED = stringPreferencesKey("vk_speed_preset")
    private val KEY_HEIGHT = stringPreferencesKey("vk_height_preset")
    private val KEY_THEME = stringPreferencesKey("vk_glow_theme")
    private val KEY_NUMBER_ROW = booleanPreferencesKey("vk_show_number_row")
    private val KEY_HAPTICS = booleanPreferencesKey("vk_haptics_enabled")
    private val KEY_SOUND = booleanPreferencesKey("vk_key_sound_enabled")
    private val KEY_AUTO_SEND = booleanPreferencesKey("vk_auto_send")
    private val KEY_TRANSLATOR_LANG = stringPreferencesKey("vk_translator_target_lang")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _settingsFlow = MutableStateFlow(VenomKeyboardSettings())
    val settingsFlow: StateFlow<VenomKeyboardSettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        scope.launch {
            appCtx.venomKeyboardDataStore.data.map { prefs ->
                VenomKeyboardSettings(
                    liveTypingEnabled = prefs[KEY_ENABLED] ?: true,
                    speedPreset = parseEnum(prefs[KEY_SPEED], KeyboardSpeedPreset.PRO_FAST),
                    heightPreset = parseEnum(prefs[KEY_HEIGHT], KeyboardHeightPreset.NORMAL),
                    glowTheme = parseEnum(prefs[KEY_THEME], KeyboardGlowTheme.VENOM_PRISM),
                    showNumberRow = prefs[KEY_NUMBER_ROW] ?: true,
                    hapticsEnabled = prefs[KEY_HAPTICS] ?: true,
                    keySoundEnabled = prefs[KEY_SOUND] ?: false,
                    autoSend = prefs[KEY_AUTO_SEND] ?: false,
                    translatorTargetLanguage = parseEnum(
                        prefs[KEY_TRANSLATOR_LANG],
                        KeyboardTranslatorLanguage.ENGLISH
                    )
                )
            }.collect { loaded ->
                _settingsFlow.value = loaded
            }
        }
    }

    fun update(context: Context, transform: (VenomKeyboardSettings) -> VenomKeyboardSettings) {
        init(context)
        val appCtx = context.applicationContext
        val updated = transform(_settingsFlow.value)
        _settingsFlow.value = updated
        scope.launch {
            appCtx.venomKeyboardDataStore.edit { prefs ->
                prefs[KEY_ENABLED] = updated.liveTypingEnabled
                prefs[KEY_SPEED] = updated.speedPreset.name
                prefs[KEY_HEIGHT] = updated.heightPreset.name
                prefs[KEY_THEME] = updated.glowTheme.name
                prefs[KEY_NUMBER_ROW] = updated.showNumberRow
                prefs[KEY_HAPTICS] = updated.hapticsEnabled
                prefs[KEY_SOUND] = updated.keySoundEnabled
                prefs[KEY_AUTO_SEND] = updated.autoSend
                prefs[KEY_TRANSLATOR_LANG] = updated.translatorTargetLanguage.name
            }
        }
    }
}
