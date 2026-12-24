/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */

package io.github.litecast

import android.content.Context
import android.content.res.Configuration
import androidx.core.content.edit
import io.github.jqssun.airplay.Prefs
import java.util.Locale

internal object AppLanguage {
    private const val KEY = "litecast_language"
    fun current(context: Context): String {
        val prefs = context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY, null)?.takeIf { it == "zh" || it == "en" }
            ?: if (Locale.getDefault().language == "zh") "zh" else "en"
    }
    fun label(context: Context): String = if (current(context) == "zh") "简体中文" else "English"
    fun select(context: Context, language: String) {
        require(language == "zh" || language == "en")
        context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE).edit { putString(KEY, language) }
    }
    fun wrap(context: Context): Context {
        val locale = if (current(context) == "zh") Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
    }
}
