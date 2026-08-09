package com.muffle.scada.data

import android.content.Context

/** Сохранение настроек SCADA между запусками. */
class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var progId: Int
        get() = prefs.getInt(KEY_PROG, 1).coerceIn(1, 99)
        set(value) = prefs.edit().putInt(KEY_PROG, value.coerceIn(1, 99)).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_URL, FurnaceApi.DEFAULT_BASE_URL)
            ?.takeIf { it.isNotBlank() }
            ?: FurnaceApi.DEFAULT_BASE_URL
        set(value) {
            val n = value.trim().trimEnd('/')
            prefs.edit().putString(KEY_URL, n).apply()
        }

    var voiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_VOICE, value).apply()

    var tempVoiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_TEMP_VOICE, true)
        set(value) = prefs.edit().putBoolean(KEY_TEMP_VOICE, value).apply()

    var tempStepC: Int
        get() {
            val v = prefs.getInt(KEY_TEMP_STEP, 10)
            return if (v == 5 || v == 10 || v == 20) v else 10
        }
        set(value) {
            val v = if (value == 5 || value == 10 || value == 20) value else 10
            prefs.edit().putInt(KEY_TEMP_STEP, v).apply()
        }

    companion object {
        private const val PREFS = "muffle_scada_settings"
        private const val KEY_PROG = "prog_id"
        private const val KEY_URL = "base_url"
        private const val KEY_VOICE = "voice_enabled"
        private const val KEY_TEMP_VOICE = "temp_voice_enabled"
        private const val KEY_TEMP_STEP = "temp_step_c"
    }
}
