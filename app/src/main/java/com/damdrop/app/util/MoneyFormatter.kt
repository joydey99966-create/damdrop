package com.damdrop.app.util

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Money / percent formatting. Never converts currencies: the [currency]
 * string is printed exactly as detected from the price text.
 *
 * Bengali digits are used whenever the locale language is "bn" (via the
 * locale's [NumberFormat], which also supplies Bangladeshi grouping).
 * Whole amounts print without decimals (৳26,990, not ৳26,990.00).
 * The two-argument [format] overload exists for the home product card,
 * which calls `MoneyFormatter.format(amount, currency)`.
 */
object MoneyFormatter {

    /**
     * Format [amount] with its [currency] symbol/code in front of the number.
     * [locale] defaults to the device locale.
     */
    fun format(amount: Double, currency: String, locale: Locale = Locale.getDefault()): String {
        val number = NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = true
            val whole = amount == kotlin.math.floor(amount) && !amount.isInfinite() && !amount.isNaN()
            maximumFractionDigits = if (whole) 0 else 2
            minimumFractionDigits = 0
        }.format(amount)
        return (currency + number).trim()
    }

    /** Format a percent value such as 12.5 as "12.5%" (Bengali digits for bn). */
    fun formatPercent(value: Double, locale: Locale = Locale.getDefault()): String {
        val number = NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            maximumFractionDigits = 1
            minimumFractionDigits = 0
        }.format(abs(value))
        return "$number%"
    }
}
