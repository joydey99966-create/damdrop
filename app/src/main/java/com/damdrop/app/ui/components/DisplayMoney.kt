package com.damdrop.app.ui.components

import com.damdrop.app.util.MoneyFormatter
import java.util.Locale

/**
 * Display prices. All stored prices are BDT; the currency toggle converts
 * at 120 taka = 1 dollar (demo prompt section 3). Bangla digits come from
 * the locale: NumberFormat with a bn locale renders Bengali digits.
 */
object DisplayMoney {
    const val BDT_PER_USD = 120.0

    fun format(amountBdt: Double, currencyMode: String, locale: Locale): String {
        return if (currencyMode == "USD") {
            MoneyFormatter.format(amountBdt / BDT_PER_USD, "$", locale)
        } else {
            MoneyFormatter.format(amountBdt, "৳", locale)
        }
    }

    fun localeFor(language: String): Locale = if (language == "bn") Locale("bn") else Locale.ENGLISH
}
