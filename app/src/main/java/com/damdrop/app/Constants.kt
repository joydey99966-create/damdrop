package com.damdrop.app

/** Single home for magic numbers / ids. Nothing scattered. */
object Constants {
    // ---- WorkManager ----
    const val PRICE_CHECK_WORK_NAME = "damdrop_price_check"
    const val CHECK_INTERVAL_MINUTES = 15L           // WorkManager minimum
    const val PAGE_LOAD_TIMEOUT_MS = 30_000L         // §3.2.1
    const val PAGE_RETRY_COUNT = 3                   // retries for async-rendered pages
    const val PAGE_RETRY_DELAY_MS = 1_500L

    // ---- per-product interval options (minutes) ----
    const val INTERVAL_15_MIN = 15
    const val INTERVAL_1_HOUR = 60
    const val INTERVAL_6_HOURS = 360
    const val DEFAULT_INTERVAL_MINUTES = INTERVAL_15_MIN

    // ---- price-change rules ----
    const val SUSPICIOUS_CHANGE_FACTOR = 0.5         // >50% swing -> re-verify once
    const val DEFAULT_THRESHOLD_PERCENT = 3.0        // 3%
    const val DEFAULT_THRESHOLD_ABSOLUTE = 50.0      // OR ৳50, whichever first

    // ---- history ----
    const val PRICE_HISTORY_RETENTION_MS = 365L * 24 * 60 * 60 * 1000  // 1 year (Phase 3 prune)

    // ---- failed checks ----
    const val RESELECT_NOTIFY_AFTER_FAILURES = 3

    // ---- check status values ----
    const val STATUS_NEVER = "never"
    const val STATUS_OK = "ok"
    const val STATUS_FAILED = "failed"
    const val STATUS_OUT_OF_STOCK = "out_of_stock"

    // ---- notifications ----
    const val PRICE_ALERT_CHANNEL_ID = "price_alerts"
    const val NOTIFICATION_GROUP_PREFIX = "product_"
    const val NOTIFICATION_REQUEST_CODE = 0

    // ---- intent extras ----
    const val EXTRA_PRODUCT_ID = "com.damdrop.app.EXTRA_PRODUCT_ID"

    // ---- navigation ----
    const val RESELECT_PRODUCT_ID_ARG = "reselectProductId"
    const val EXTRA_OPEN_ADD = "com.damdrop.app.EXTRA_OPEN_ADD"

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
    const val PREF_THEME = "theme"           // system | light | dark
    const val PREF_DEFAULT_INTERVAL = "default_interval"
    const val PREF_DEFAULT_THRESHOLD_PERCENT = "default_threshold_percent"
    const val PREF_DEFAULT_THRESHOLD_ABSOLUTE = "default_threshold_absolute"
}
