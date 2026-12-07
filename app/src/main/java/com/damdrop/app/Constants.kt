package com.damdrop.app

/** Single home for magic numbers / ids. Nothing scattered. */
object Constants {
    // ---- WorkManager ----
    const val PRICE_CHECK_WORK_NAME = "damdrop_price_check"
    const val CHECK_INTERVAL_MINUTES = 15L
    const val WORK_TAG_PRICE_CHECK = PRICE_CHECK_WORK_NAME
    const val WORK_TAG_DAILY = "damdrop_daily"
    const val WORK_TAG_WEEKLY_DIGEST = "damdrop_weekly_digest"
    const val REMINDER_WORK_PREFIX = "damdrop_reminder_"           // WorkManager minimum
    const val PAGE_LOAD_TIMEOUT_MS = 30_000L         // §3.2.1
    const val PAGE_RETRY_COUNT = 3                   // retries for async-rendered pages
    const val PAGE_RETRY_DELAY_MS = 1_500L

    // ---- per-product interval options (minutes) ----
    const val INTERVAL_15_MIN = 15
    const val INTERVAL_1_HOUR = 60
    const val INTERVAL_6_HOURS = 360
    const val DEFAULT_INTERVAL_MINUTES = INTERVAL_15_MIN

    // ---- price-change rules ----
    const val SUSPICIOUS_CHANGE_FACTOR = 0.5         // >=50% swing -> re-verify once, never alert
    const val DEFAULT_THRESHOLD_PERCENT = 3.0        // 3%
    const val DEFAULT_THRESHOLD_ABSOLUTE = 50.0      // OR ৳50, whichever first

    // ---- history ----
    const val HISTORY_RETENTION_DAYS = 365L // 1 year (Phase 3 prune)

    // ---- failed checks ----
    const val FAILED_CHECK_NOTIFY_AFTER = 3

    // Product lifecycle (Room v4).
    const val STATUS_TRACKING = "TRACKING"
    const val STATUS_WISHLIST = "WISHLIST"

    // ---- check status values ----
    const val STATUS_NEVER = "never"
    const val STATUS_OK = "ok"
    const val STATUS_FAILED = "failed"
    const val STATUS_OUT_OF_STOCK = "out_of_stock"

    // ---- notifications ----
    const val NOTIFICATION_GROUP_PREFIX = "product_"
    const val NOTIFICATION_REQUEST_CODE = 0

    // ---- intent extras ----
    const val EXTRA_PRODUCT_ID = "com.damdrop.app.EXTRA_PRODUCT_ID"

    // ---- notification actions ----
    /** "Check now" action on price-alert notifications (feature 19). */
    const val ACTION_CHECK_NOW = "com.damdrop.app.ACTION_CHECK_NOW"

    // ---- navigation ----
    const val RESELECT_PRODUCT_ID_ARG = "reselectProductId"
    const val EXTRA_OPEN_ADD = "com.damdrop.app.EXTRA_OPEN_ADD"
    /** Open the Buy-list screen from a notification tap (feature 18). */
    const val EXTRA_OPEN_BUY_LIST = "com.damdrop.app.EXTRA_OPEN_BUY_LIST"

    // ---- widget ----
    const val WIDGET_REFRESH_ACTION = "com.damdrop.app.WIDGET_REFRESH"
    const val WIDGET_SMALL_ROWS = 3
    const val WIDGET_LARGE_ROWS = 6
    const val WIDGET_LARGE_WIDTH_DP = 300
    const val WIDGET_LARGE_HEIGHT_DP = 110

    // ---- backup ----
    const val BACKUP_FORMAT_VERSION = 1
    const val BACKUP_FILE_PREFIX = "damdrop-backup"
    const val BACKUP_MIME = "application/json"

    // ---- preferences ----
    const val PREFS_NAME = "damdrop_prefs"
    const val PREF_LANGUAGE = "language"     // system | en | bn
    const val PREF_THEME = "theme"           // system | light | dark | schedule
    // Theme schedule (feature 21): dark window start/end as minutes since midnight (0-1439).
    // Default: 18:00-06:00 (dark from 6 PM to 6 AM).
    const val PREF_THEME_SCHEDULE_START = "theme_schedule_start"
    const val PREF_THEME_SCHEDULE_END = "theme_schedule_end"
    const val DEFAULT_THEME_SCHEDULE_START = 18 * 60  // 1080 = 18:00
    const val DEFAULT_THEME_SCHEDULE_END = 6 * 60     // 360 = 06:00
    const val PREF_DEFAULT_INTERVAL = "default_interval"
    const val PREF_DEFAULT_THRESHOLD_PERCENT = "default_threshold_percent"
    const val PREF_DEFAULT_THRESHOLD_ABSOLUTE = "default_threshold_absolute"
    const val PREF_ALERTS_ENABLED = "alerts_enabled"
    const val PREF_CLIPBOARD_ENABLED = "clipboard_enabled"
    const val PREF_LAST_OFFERED_URL = "last_offered_url"
    const val PREF_ONBOARDING_DONE = "onboarding_done"
    const val PREF_SALE_REMINDERS = "sale_reminders"
    const val PREF_WEEKLY_DIGEST = "weekly_digest"
    const val PREF_BATTERY_EXEMPTION_ASKED = "battery_exemption_asked"
    const val PREF_LAST_WEEKLY_DIGEST_AT = "last_weekly_digest_at"
}
