package com.example.sohoaghichu.ai

import android.content.Context

/**
 * Lưu cấu hình AI (Gemini API Key và tên model) trong SharedPreferences của ứng dụng.
 */
object AiPrefs {

    private const val PREF_NAME = "ai_settings"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"
    const val DEFAULT_MODEL = "gemini-2.5-flash"

    @JvmStatic
    fun getApiKey(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")
            ?.trim()
            .orEmpty()

    @JvmStatic
    fun setApiKey(context: Context, apiKey: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, apiKey.trim())
            .apply()
    }

    @JvmStatic
    fun getModel(context: Context): String {
        val saved = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODEL, DEFAULT_MODEL)
            ?.trim()
            .orEmpty()
        return saved.ifEmpty { DEFAULT_MODEL }
    }

    @JvmStatic
    fun setModel(context: Context, model: String) {
        val value = model.trim().ifEmpty { DEFAULT_MODEL }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODEL, value)
            .apply()
    }

    @JvmStatic
    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotEmpty()
}
