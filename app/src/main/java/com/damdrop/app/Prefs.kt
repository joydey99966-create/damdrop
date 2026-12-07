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

    fun themeScheduleStart(context: Context): Int =
        p(context).getInt(Constants.PREF_THEME_SCHEDULE_START, Constants.DEFAULT_THEME_SCHEDULE_START)
    fun setThemeScheduleStart(context: Context, v: Int) {
        p(context).edit().putInt(Constants.PREF_THEME_SCHEDULE_START, v).apply()
    }

    fun themeScheduleEnd(context: Context): Int =
        p(context).getInt(Constants.PREF_THEME_SCHEDULE_END, Constants.DEFAULT_THEME_SCHEDULE_END)
    fun setThemeScheduleEnd(context: Context, v: Int) {
        p(context).edit().putInt(Constants.PREF_THEME_SCHEDULE_END, v).apply()
    }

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

    fun alertsEnabled(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_ALERTS_ENABLED, true)

    fun setAlertsEnabled(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_ALERTS_ENABLED, v).apply()
    }

    fun clipboardEnabled(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_CLIPBOARD_ENABLED, true)

    fun setClipboardEnabled(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_CLIPBOARD_ENABLED, v).apply()
    }

    fun lastOfferedUrl(context: Context): String? =
        p(context).getString(Constants.PREF_LAST_OFFERED_URL, null)

    fun setLastOfferedUrl(context: Context, v: String?) {
        p(context).edit().putString(Constants.PREF_LAST_OFFERED_URL, v).apply()
    }

    fun onboardingDone(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_ONBOARDING_DONE, false)

    fun setOnboardingDone(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_ONBOARDING_DONE, v).apply()
    }

    fun saleRemindersEnabled(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_SALE_REMINDERS, true)

    fun setSaleRemindersEnabled(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_SALE_REMINDERS, v).apply()
    }

    fun weeklyDigestEnabled(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_WEEKLY_DIGEST, true)

    fun setWeeklyDigestEnabled(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_WEEKLY_DIGEST, v).apply()
    }

    fun batteryExemptionAsked(context: Context): Boolean =
        p(context).getBoolean(Constants.PREF_BATTERY_EXEMPTION_ASKED, false)

    fun setBatteryExemptionAsked(context: Context, v: Boolean) {
        p(context).edit().putBoolean(Constants.PREF_BATTERY_EXEMPTION_ASKED, v).apply()
    }

    fun lastWeeklyDigestAt(context: Context): Long =
        p(context).getLong(Constants.PREF_LAST_WEEKLY_DIGEST_AT, 0L)

    fun setLastWeeklyDigestAt(context: Context, v: Long) {
        p(context).edit().putLong(Constants.PREF_LAST_WEEKLY_DIGEST_AT, v).apply()
    }
}
