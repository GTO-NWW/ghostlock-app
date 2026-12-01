package com.mmbox.xbrowser.user.data.local

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * 统一保存并应用应用内语言，默认使用简体中文。
 */
object AppLanguageStore {
    private const val PREFERENCES_NAME = "app_language"
    private const val KEY_LANGUAGE_TAG = "language_tag"
    const val SIMPLIFIED_CHINESE = "zh-Hans"
    const val ENGLISH = "en"

    @JvmStatic
    fun applySavedLanguage(context: Context) {
        applyLanguage(getLanguageTag(context))
    }

    fun getLanguageTag(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE_TAG, SIMPLIFIED_CHINESE)
            ?: SIMPLIFIED_CHINESE
    }

    fun saveLanguage(context: Context, languageTag: String) {
        context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE_TAG, languageTag)
            .apply()
        applyLanguage(languageTag)
    }

    private fun applyLanguage(languageTag: String) {
        val locales = LocaleListCompat.forLanguageTags(languageTag)
        if (AppCompatDelegate.getApplicationLocales() != locales) {
            AppCompatDelegate.setApplicationLocales(locales)
        }
    }
}
