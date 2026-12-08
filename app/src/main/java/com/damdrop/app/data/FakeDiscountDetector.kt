package com.damdrop.app.data

/** Verdict of the fake-discount check (Part 1 of the fake-discount + deal-score prompt). */
enum class FakeDiscountVerdict { CONFIRMED_FAKE, SUSPECTED, NONE, NOT_ENOUGH_DATA }

data class FakeDiscountResult(
    val verdict: FakeDiscountVerdict,
    /** Median price of the points 30 -> 7 days ago; null when there is not enough data. */
    val baseline: Double?,
    /** Highest price seen in the last 7 days; null when there is not enough data. */
    val peak7: Double?,
    /** (baseline - current) / baseline * 100; null when there is not enough data. */
    val realDiscountPercent: Double?,
    /** True when the shop's shown original price was never observed in the recorded history. */
    val unverifiedOriginal: Boolean,
)

/**
 * Pure fake-discount detection from the product's own price history. No network, no model.
 *
 * Baseline = median of the points from 30 days ago up to 7 days ago. The raise-then-cut
 * pattern is present when the peak of the last 7 days is >= baseline * 1.10 AND the current
 * price is back at <= baseline * 1.02. An original price shown by the shop that exceeds
 * every recorded price is unverified. Fewer than 7 days of history or fewer than 3 price
 * points -> NOT_ENOUGH_DATA (never guess a verdict). The baseline window itself needs
 * at least [MIN_BASELINE_POINTS] points: a one-point "median" is a single (possibly
 * misread) price, and it must never fire CONFIRMED_FAKE (audit #9 E6).
 */
object FakeDiscountDetector {

    const val MIN_HISTORY_DAYS = 7L
    const val MIN_POINTS = 3
    /** Minimum points inside the 30 -> 7 day baseline window (audit #9 E6). */
    const val MIN_BASELINE_POINTS = 2
    const val BASELINE_WINDOW_DAYS = 30L
    const val RECENT_WINDOW_DAYS = 7L
    const val RISE_FACTOR = 1.10
    const val BACK_TO_NORMAL_FACTOR = 1.02
    const val CONFIRMED_MAX_REAL_DISCOUNT = 2.0
    const val SUSPECTED_MAX_REAL_DISCOUNT = 10.0

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun detect(
        points: List<PricePoint>,
        current: Double,
        originalShown: Double? = null,
        now: Long = System.currentTimeMillis(),
    ): FakeDiscountResult {
        val sorted = points.sortedBy { it.recordedAt }
        if (sorted.size < MIN_POINTS) {
            return FakeDiscountResult(FakeDiscountVerdict.NOT_ENOUGH_DATA, null, null, null, false)
        }
        val spanMs = sorted.last().recordedAt - sorted.first().recordedAt
        if (spanMs < MIN_HISTORY_DAYS * DAY_MS) {
            return FakeDiscountResult(FakeDiscountVerdict.NOT_ENOUGH_DATA, null, null, null, false)
        }
        // E15: the baseline window ends *before* now-7d (until, not ..), so a point
        // recorded at exactly now-7d is counted in the recent window only, never both.
        // E6: a baseline of fewer than MIN_BASELINE_POINTS points is not a median —
        // one possibly-misread point must never fire CONFIRMED_FAKE.
        val baselinePoints = sorted.filter {
            it.recordedAt in (now - BASELINE_WINDOW_DAYS * DAY_MS) until (now - RECENT_WINDOW_DAYS * DAY_MS)
        }
        if (baselinePoints.size < MIN_BASELINE_POINTS) {
            return FakeDiscountResult(FakeDiscountVerdict.NOT_ENOUGH_DATA, null, null, null, false)
        }
        val baseline = median(baselinePoints.map { it.price })
        val recentPrices = sorted.filter { it.recordedAt >= now - RECENT_WINDOW_DAYS * DAY_MS }
            .map { it.price } + current
        val peak7 = recentPrices.maxOrNull() ?: current
        val realDiscount = (baseline - current) / baseline * 100.0
        val maxRecorded = sorted.maxOfOrNull { it.price }?.coerceAtLeast(current) ?: current
        val unverifiedOriginal = originalShown != null && originalShown > maxRecorded

        val patternPresent = peak7 >= baseline * RISE_FACTOR && current <= baseline * BACK_TO_NORMAL_FACTOR
        val verdict = when {
            patternPresent && realDiscount <= CONFIRMED_MAX_REAL_DISCOUNT -> FakeDiscountVerdict.CONFIRMED_FAKE
            (patternPresent && realDiscount <= SUSPECTED_MAX_REAL_DISCOUNT) || unverifiedOriginal ->
                FakeDiscountVerdict.SUSPECTED
            else -> FakeDiscountVerdict.NONE
        }
        return FakeDiscountResult(verdict, baseline, peak7, realDiscount, unverifiedOriginal)
    }

    internal fun median(values: List<Double>): Double {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
    }
}
