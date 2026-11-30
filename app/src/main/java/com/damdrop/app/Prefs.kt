package com.damdrop.app

import android.content.Context

/** Local-only settings. No account, no server. */
object Prefs {
    private fun p(context: Context) =
        context.applicationContext.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)

    fun language(context: Context) = p(context).getString(Constants.PREF_LANGUAGE, "system") ?: "system"
    fun setLanguage(context: Context, v: String) { p(context).edit().putString(Constants.PREF_LANGUAGE, v).apply() }

    fun theme(context: Context) = p(context).getString(Constants.PREF_THEME, "system") ?: "system"
    fun setTheme(context: Context, v: String) { p(context).edit().putString(Constants.PREF_THEME, v).apply() }

    fun defaultInterval(context: Context) = p(context).getInt(Constants.PREF_DEFAULT_INTERVAL, Constants.DEFAULT_INTERVAL_MINUTES)
    fun setDefaultInterval(context: Context, v: Int) { p(context).edit().putInt(Constants.PREF_DEFAULT_INTERVAL, v).apply() }

    fun defaultThresholdPercent(context: Context) =
        (p(context).getString(Constants.PREF_DEFAULT_THRESHOLD_PERCENT, null) ?: Constants.DEFAULT_THRESHOLD_PERCENT.toString()).toDoubleOrNull()
            ?: Constants.DEFAULT_THRESHOLD_PERCENT
    fun setDefaultThresholdPercent(context: Context, v: Double) {
        p(context).edit().putString(Constants.PREF_DEFAULT_THRESHOLD_PERCENT, v.toString()).apply()
    }

    fun defaultThresholdAbsolute(context: Context) =
        (p(context).getString(Constants.PREF_DEFAULT_THRESHOLD_ABSOLUTE, null) ?: Constants.DEFAULT_THRESHOLD_ABSOLUTE.toString()).toDoubleOrNull()
            ?: Constants.DEFAULT_THRESHOLD_ABSOLUTE
    fun setDefaultThresholdAbsolute(context: Context, v: Double) {
        p(context).edit().putString(Constants.PREF_DEFAULT_THRESHOLD_ABSOLUTE, v.toString()).apply()
    }
}
