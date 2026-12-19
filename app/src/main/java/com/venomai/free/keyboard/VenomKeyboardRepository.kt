package com.venomai.free.keyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.venomai.free.data.storage.SecurePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.venomKeyboardDataStore by preferencesDataStore(name = "venom_keyboard_prefs")

object VenomKeyboardRepository {
    private const val SECURE_VAULT_NAME = "venom_keyboard_secure_vault"
    private const val SECURE_VAULT_FALLBACK = "venom_keyboard_secure_fallback"
    private const val SEC_GEMINI_KEY = "vk_custom_gemini_api_key"
    private const val SEC_GROQ_KEY = "vk_groq_api_key"
    private const val SEC_OPENROUTER_KEY = "vk_openrouter_api_key"

    private val KEY_ENABLED = booleanPreferencesKey("vk_live_typing_enabled")
    private val KEY_SPEED = stringPreferencesKey("vk_speed_preset")
    private val KEY_HEIGHT = stringPreferencesKey("vk_height_preset")
    private val KEY_THEME = stringPreferencesKey("vk_glow_theme")
    private val KEY_NUMBER_ROW = booleanPreferencesKey("vk_show_number_row")
    private val KEY_HAPTICS = booleanPreferencesKey("vk_haptics_enabled")
    private val KEY_HAPTIC_MS = intPreferencesKey("vk_haptic_strength_ms")
    private val KEY_SOUND = booleanPreferencesKey("vk_key_sound_enabled")
    private val KEY_LONG_PRESS_MS = intPreferencesKey("vk_long_press_delay_ms")
    private val KEY_AUTO_SEND = booleanPreferencesKey("vk_auto_send")
    private val KEY_TRANSLATOR_LANG = stringPreferencesKey("vk_translator_target_lang")
    private val KEY_PROVIDER = stringPreferencesKey("vk_ai_provider")
    private val KEY_SELECTED_MODEL_MAP = stringPreferencesKey("vk_selected_models_map_json")
    private val KEY_AVAILABLE_MODELS_MAP = stringPreferencesKey("vk_available_models_map_json")

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _settingsFlow = MutableStateFlow(VenomKeyboardSettings())
    val settingsFlow: StateFlow<VenomKeyboardSettings> = _settingsFlow.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var cachedVault: SharedPreferences? = null

    @Volatile
    private var selectedModelsByProvider: Map<String, String> = emptyMap()

    @Volatile
    private var availableModelsByProvider: Map<String, List<String>> = emptyMap()

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: fallback

    private fun getSecureVault(context: Context): SharedPreferences {
        cachedVault?.let { return it }
        synchronized(this) {
            cachedVault?.let { return it }
            val appCtx = context.applicationContext
            val created = try {
                val masterKey = MasterKey.Builder(appCtx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appCtx,
                    SECURE_VAULT_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Throwable) {
                runCatching { appCtx.deleteSharedPreferences(SECURE_VAULT_NAME) }
                appCtx.getSharedPreferences(SECURE_VAULT_FALLBACK, Context.MODE_PRIVATE)
            }
            cachedVault = created
            return created
        }
    }

    fun getCustomApiKey(context: Context, provider: KeyboardAiProvider): String {
        val vault = getSecureVault(context)
        val key = when (provider) {
            KeyboardAiProvider.GEMINI -> SEC_GEMINI_KEY
            KeyboardAiProvider.GROQ -> SEC_GROQ_KEY
            KeyboardAiProvider.OPENROUTER -> SEC_OPENROUTER_KEY
        }
        return vault.getString(key, "").orEmpty().trim()
    }

    fun setCustomApiKey(context: Context, provider: KeyboardAiProvider, apiKey: String) {
        val vault = getSecureVault(context)
        val key = when (provider) {
            KeyboardAiProvider.GEMINI -> SEC_GEMINI_KEY
            KeyboardAiProvider.GROQ -> SEC_GROQ_KEY
            KeyboardAiProvider.OPENROUTER -> SEC_OPENROUTER_KEY
        }
        vault.edit().putString(key, apiKey.trim()).apply()
    }

    /**
     * Resolves the active API key for the provider.
     * For Gemini, if custom keyboard Gemini key is blank, automatically reuses the app's
     * existing encrypted Gemini key from SecurePreferences.
     */
    fun resolveEffectiveApiKey(context: Context, provider: KeyboardAiProvider): String {
        val custom = getCustomApiKey(context, provider)
        if (custom.isNotEmpty()) return custom
        return if (provider == KeyboardAiProvider.GEMINI) {
            runCatching { SecurePreferences(context.applicationContext).loadSettings().apiKey.trim() }
                .getOrDefault("")
        } else {
            ""
        }
    }

    fun isUsingAppGeminiKey(context: Context): Boolean {
        val custom = getCustomApiKey(context, KeyboardAiProvider.GEMINI)
        if (custom.isNotEmpty()) return false
        return runCatching { SecurePreferences(context.applicationContext).loadSettings().apiKey.isNotBlank() }
            .getOrDefault(false)
    }

    fun getCachedModelsForProvider(provider: KeyboardAiProvider): List<String> =
        availableModelsByProvider[provider.name].orEmpty()

    fun getSelectedModelForProvider(provider: KeyboardAiProvider): String =
        selectedModelsByProvider[provider.name].orEmpty()

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appCtx = context.applicationContext
        scope.launch {
            appCtx.venomKeyboardDataStore.data.map { prefs ->
                val provider = parseEnum(prefs[KEY_PROVIDER], KeyboardAiProvider.GEMINI)
                val selMap = runCatching {
                    val raw = prefs[KEY_SELECTED_MODEL_MAP].orEmpty()
                    if (raw.isBlank()) emptyMap()
                    else json.decodeFromString<Map<String, String>>(raw)
                }.getOrDefault(emptyMap())
                val availMap = runCatching {
                    val raw = prefs[KEY_AVAILABLE_MODELS_MAP].orEmpty()
                    if (raw.isBlank()) emptyMap()
                    else json.decodeFromString<Map<String, List<String>>>(raw)
                }.getOrDefault(emptyMap())
                selectedModelsByProvider = selMap
                availableModelsByProvider = availMap

                VenomKeyboardSettings(
                    liveTypingEnabled = prefs[KEY_ENABLED] ?: true,
                    speedPreset = parseEnum(prefs[KEY_SPEED], KeyboardSpeedPreset.GHOST_LIGHTNING),
                    heightPreset = parseEnum(prefs[KEY_HEIGHT], KeyboardHeightPreset.NORMAL),
                    glowTheme = parseEnum(prefs[KEY_THEME], KeyboardGlowTheme.VENOM_PRISM),
                    showNumberRow = prefs[KEY_NUMBER_ROW] ?: true,
                    hapticsEnabled = prefs[KEY_HAPTICS] ?: true,
                    hapticStrengthMs = (prefs[KEY_HAPTIC_MS] ?: 14).coerceIn(6, 35),
                    keySoundEnabled = prefs[KEY_SOUND] ?: false,
                    longPressDelayMs = (prefs[KEY_LONG_PRESS_MS] ?: 340).coerceIn(220, 600),
                    autoSend = prefs[KEY_AUTO_SEND] ?: false,
                    translatorTargetLanguage = parseEnum(
                        prefs[KEY_TRANSLATOR_LANG],
                        KeyboardTranslatorLanguage.ENGLISH
                    ),
                    selectedProvider = provider,
                    selectedModelId = selMap[provider.name].orEmpty(),
                    availableModels = availMap[provider.name].orEmpty()
                )
            }.collect { loaded ->
                _settingsFlow.value = loaded
            }
        }
    }

    fun selectProvider(context: Context, provider: KeyboardAiProvider) {
        update(context) { cur ->
            cur.copy(
                selectedProvider = provider,
                selectedModelId = selectedModelsByProvider[provider.name].orEmpty(),
                availableModels = availableModelsByProvider[provider.name].orEmpty()
            )
        }
    }

    fun saveFetchedModels(context: Context, provider: KeyboardAiProvider, models: List<String>) {
        val clean = models.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val nextAvail = availableModelsByProvider.toMutableMap().apply { put(provider.name, clean) }
        availableModelsByProvider = nextAvail

        val existingModel = selectedModelsByProvider[provider.name].orEmpty()
        val pickedModel = if (existingModel.isNotBlank() && existingModel in clean) {
            existingModel
        } else {
            clean.firstOrNull().orEmpty()
        }
        val nextSel = selectedModelsByProvider.toMutableMap().apply { put(provider.name, pickedModel) }
        selectedModelsByProvider = nextSel

        update(context) { cur ->
            if (cur.selectedProvider == provider) {
                cur.copy(availableModels = clean, selectedModelId = pickedModel)
            } else {
                cur
            }
        }
    }

    fun selectModel(context: Context, provider: KeyboardAiProvider, modelId: String) {
        val clean = modelId.trim()
        val nextSel = selectedModelsByProvider.toMutableMap().apply { put(provider.name, clean) }
        selectedModelsByProvider = nextSel
        update(context) { cur ->
            if (cur.selectedProvider == provider) cur.copy(selectedModelId = clean) else cur
        }
    }

    fun update(context: Context, transform: (VenomKeyboardSettings) -> VenomKeyboardSettings) {
        init(context)
        val appCtx = context.applicationContext
        val updated = transform(_settingsFlow.value)
        _settingsFlow.value = updated

        val nextSel = selectedModelsByProvider.toMutableMap()
        if (updated.selectedModelId.isNotBlank()) {
            nextSel[updated.selectedProvider.name] = updated.selectedModelId
        }
        selectedModelsByProvider = nextSel

        val selJson = runCatching { json.encodeToString(selectedModelsByProvider) }.getOrDefault("{}")
        val availJson = runCatching { json.encodeToString(availableModelsByProvider) }.getOrDefault("{}")

        scope.launch {
            appCtx.venomKeyboardDataStore.edit { prefs ->
                prefs[KEY_ENABLED] = updated.liveTypingEnabled
                prefs[KEY_SPEED] = updated.speedPreset.name
                prefs[KEY_HEIGHT] = updated.heightPreset.name
                prefs[KEY_THEME] = updated.glowTheme.name
                prefs[KEY_NUMBER_ROW] = updated.showNumberRow
                prefs[KEY_HAPTICS] = updated.hapticsEnabled
                prefs[KEY_HAPTIC_MS] = updated.hapticStrengthMs.coerceIn(6, 35)
                prefs[KEY_SOUND] = updated.keySoundEnabled
                prefs[KEY_LONG_PRESS_MS] = updated.longPressDelayMs.coerceIn(220, 600)
                prefs[KEY_AUTO_SEND] = updated.autoSend
                prefs[KEY_TRANSLATOR_LANG] = updated.translatorTargetLanguage.name
                prefs[KEY_PROVIDER] = updated.selectedProvider.name
                prefs[KEY_SELECTED_MODEL_MAP] = selJson
                prefs[KEY_AVAILABLE_MODELS_MAP] = availJson
            }
        }
    }
}
