package com.zelife.android.data.db

import android.content.Context
import com.zelife.android.data.model.AppSettings
import com.zelife.android.data.model.ThemePreference
import com.zelife.android.data.model.VoiceApiConfig
import com.zelife.android.security.CryptoEngine

class SettingsStore(
    context: Context,
    private val crypto: CryptoEngine
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val encryptedKey = prefs.getString(KEY_VOICE_API_KEY_ENC, "").orEmpty()
        val decryptedKey = runCatching { crypto.decrypt(encryptedKey) }.getOrDefault("")
        val activeSleep = prefs.getLong(KEY_ACTIVE_SLEEP_START, -1L).takeIf { it > 0L }

        return AppSettings(
            themePreference = ThemePreference.fromName(prefs.getString(KEY_THEME, ThemePreference.LIGHT.name)),
            monthlyBudgetCents = prefs.getLong(KEY_MONTHLY_BUDGET_CENTS, 350_000L),
            sleepTargetMinutes = prefs.getInt(KEY_SLEEP_TARGET_MIN, 450),
            hideAmounts = prefs.getBoolean(KEY_HIDE_AMOUNTS, false),
            activeSleepStartMillis = activeSleep,
            sleepBedtimeGoalMinutes = prefs.getInt("sleepBedtimeGoalMinutes", 1380),
            sleepWakeGoalMinutes = prefs.getInt("sleepWakeGoalMinutes", 420),
            sleepBedtimeReminderEnabled = prefs.getBoolean("sleepBedtimeReminderEnabled", false),
            buttonSoundEnabled = prefs.getBoolean("buttonSoundEnabled", true),
            buttonSoundVolume = prefs.getFloat("buttonSoundVolume", 0.85f),
            pixelTransitionEnabled = prefs.getBoolean("pixelTransitionEnabled", true),
            voiceApiConfig = VoiceApiConfig(
                enabled = prefs.getBoolean(KEY_VOICE_ENABLED, false),
                providerName = prefs.getString(KEY_VOICE_PROVIDER, "OpenAI 兼容接口").orEmpty(),
                baseUrl = prefs.getString(KEY_VOICE_BASE_URL, "https://api.openai.com/v1").orEmpty(),
                llmModel = prefs.getString(KEY_VOICE_LLM_MODEL, "gpt-4o-mini").orEmpty(),
                asrModel = prefs.getString(KEY_VOICE_ASR_MODEL, "whisper-1").orEmpty(),
                apiKey = decryptedKey
            )
        )
    }

    fun save(settings: AppSettings) {
        val stored = prefs.getString(KEY_VOICE_API_KEY_ENC, "").orEmpty()
        val encKey = protectedApiKey(stored, settings.voiceApiConfig.apiKey, crypto::decrypt, crypto::encrypt)
        prefs.edit()
            .putString(KEY_THEME, settings.themePreference.name)
            .putLong(KEY_MONTHLY_BUDGET_CENTS, settings.monthlyBudgetCents)
            .putInt(KEY_SLEEP_TARGET_MIN, settings.sleepTargetMinutes)
            .putBoolean(KEY_HIDE_AMOUNTS, settings.hideAmounts)
            .putLong(KEY_ACTIVE_SLEEP_START, settings.activeSleepStartMillis ?: -1L)
            .putBoolean(KEY_VOICE_ENABLED, settings.voiceApiConfig.enabled)
            .putString(KEY_VOICE_PROVIDER, settings.voiceApiConfig.providerName)
            .putString(KEY_VOICE_BASE_URL, settings.voiceApiConfig.baseUrl)
            .putString(KEY_VOICE_LLM_MODEL, settings.voiceApiConfig.llmModel)
            .putString(KEY_VOICE_ASR_MODEL, settings.voiceApiConfig.asrModel)
            .putString(KEY_VOICE_API_KEY_ENC, encKey)
            .putInt("sleepBedtimeGoalMinutes", settings.sleepBedtimeGoalMinutes)
            .putInt("sleepWakeGoalMinutes", settings.sleepWakeGoalMinutes)
            .putBoolean("sleepBedtimeReminderEnabled", settings.sleepBedtimeReminderEnabled)
            .putBoolean("buttonSoundEnabled", settings.buttonSoundEnabled)
            .putFloat("buttonSoundVolume", settings.buttonSoundVolume)
            .putBoolean("pixelTransitionEnabled", settings.pixelTransitionEnabled)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "zelife_settings_v1"
        private const val KEY_THEME = "theme_pref"
        private const val KEY_MONTHLY_BUDGET_CENTS = "monthly_budget_cents"
        private const val KEY_SLEEP_TARGET_MIN = "sleep_target_min"
        private const val KEY_HIDE_AMOUNTS = "hide_amounts"
        private const val KEY_ACTIVE_SLEEP_START = "active_sleep_start"
        private const val KEY_VOICE_ENABLED = "voice_enabled"
        private const val KEY_VOICE_PROVIDER = "voice_provider"
        private const val KEY_VOICE_BASE_URL = "voice_base_url"
        private const val KEY_VOICE_LLM_MODEL = "voice_llm_model"
        private const val KEY_VOICE_ASR_MODEL = "voice_asr_model"
        private const val KEY_VOICE_API_KEY_ENC = "voice_api_key_enc"
    }
}

// Unrelated settings writes must not erase a key when the Keystore is temporarily unavailable.
internal fun protectedApiKey(
    stored: String, requested: String, decrypt: (String) -> String, encrypt: (String) -> String
): String {
    if (stored.isNotBlank()) {
        val previous = runCatching { decrypt(stored) }.getOrNull()
        if (previous == requested || (previous == null && requested.isBlank())) return stored
    }
    if (requested.isBlank()) return ""
    return encrypt(requested).also { check(it.isNotBlank()) { "无法安全保存 API 密钥" } }
}
