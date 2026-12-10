package com.rikodev.business.book.android.app

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/** Per-app language (Bangla default, English optional). Persisted by AppCompat. */
object LanguageManager {
    const val BANGLA = "bn"
    const val ENGLISH = "en"
    private const val PREFS = "app_language"
    private const val KEY_INIT = "initialized"

    /** First launch → Bangla, regardless of device language. Later launches respect the user's choice. */
    fun applyDefaultOnce(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_INIT, false)) return
        prefs.edit().putBoolean(KEY_INIT, true).apply()
        if (AppCompatDelegate.getApplicationLocales().isEmpty) set(BANGLA)
    }

    fun current(): String = AppCompatDelegate.getApplicationLocales()[0]?.language ?: BANGLA

    fun set(tag: String) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }
}
