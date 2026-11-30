package com.damdrop.app.ui.detail

import android.text.format.DateUtils

/** Honest relative time ("15 min ago") from a real timestamp. */
object RelativeTime {
    fun format(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String =
        DateUtils.getRelativeTimeSpanString(
            timestampMs, nowMs, DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
}
