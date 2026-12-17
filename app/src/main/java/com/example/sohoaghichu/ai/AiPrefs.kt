package com.example.sohoaghichu.ai

import android.content.Context
import com.example.sohoaghichu.BuildConfig

/**
 * Lưu cấu hình AI (Gemini API Key và tên model) trong SharedPreferences của ứng dụng.
 * Nếu người dùng chưa nhập khóa, dùng khóa cài sẵn lúc build (GEMINI_API_KEY trong local.properties).
 */
object AiPrefs {

    private const val PREF_NAME = "ai_settings"
    private const val KEY_API_KEY = "gemini_api_key"
    private const val KEY_MODEL = "gemini_model"

    /** Alias luôn trỏ tới bản Flash-Lite mới nhất: nhanh (~1 giây) và không lỗi khi Google ngừng model cũ. */
    const val DEFAULT_MODEL = "gemini-flash-lite-latest"

    /** Dùng khi model chính quá tải, hết lượt hoặc phản hồi quá lâu. */
    const val BACKUP_MODEL = "gemini-3.1-flash-lite"
    private val RETIRED_PREFIXES = listOf("gemini-1.", "gemini-2.0", "gemini-2.5")
    private val RETIRED_NAMES = setOf("gemini-pro", "gemini-pro-vision")

    @JvmStatic
    fun getSavedApiKey(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_API_KEY, "")
            ?.trim()
            .orEmpty()

    @JvmStatic
    fun getApiKey(context: Context): String =
        getSavedApiKey(context).ifEmpty { BuildConfig.GEMINI_API_KEY.trim() }

    @JvmStatic
    fun isUsingBuiltInKey(context: Context): Boolean =
        getSavedApiKey(context).isEmpty() && BuildConfig.GEMINI_API_KEY.isNotBlank()

    @JvmStatic
    fun setApiKey(context: Context, apiKey: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_API_KEY, apiKey.trim())
            .apply()
    }

    /** Model người dùng tự nhập; chuỗi rỗng nghĩa là dùng model mặc định. */
    @JvmStatic
    fun getSavedModel(context: Context): String =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MODEL, "")
            ?.trim()
            .orEmpty()

    @JvmStatic
    fun getModel(context: Context): String = normalizeModel(getSavedModel(context))

    @JvmStatic
    fun setModel(context: Context, model: String) {
        val value = normalizeModel(model)
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODEL, if (value == DEFAULT_MODEL) "" else value)
            .apply()
    }

    /** Ô trống hoặc model đời cũ (Google đã ngừng/giới hạn) thì dùng model mặc định. */
    @JvmStatic
    fun normalizeModel(model: String?): String {
        val value = model?.trim().orEmpty().removePrefix("models/")
        if (value.isEmpty() || value in RETIRED_NAMES || RETIRED_PREFIXES.any { value.startsWith(it) }) {
            return DEFAULT_MODEL
        }
        return value
    }

    @JvmStatic
    fun hasApiKey(context: Context): Boolean = getApiKey(context).isNotEmpty()
}
