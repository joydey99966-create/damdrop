package com.damdrop.app.data

import kotlin.math.roundToInt

/** One reasoning line, each tied to a real number from the history. */
enum class DealReason {
    AT_30_DAY_LOW, BELOW_AVERAGE, FALLING, NEAR_90_DAY_LOW,
    AT_30_DAY_HIGH, ABOVE_AVERAGE, RISING, FLAT_TREND, NOT_ENOUGH_DATA,
}

data class DealScoreResult(
    val score: Int,
    val band: DealScoreCalculator.Band,
    val reasons: List<DealReason>,
    /**
     * True when the 90-day low was computed from all available history because
     * fewer than 90 days exist yet (spec §2.2: the UI must say so). Audit #9 E17.
     */
    val low90FromFullHistory: Boolean = false,
)

/**
 * Pure deal score (0-100) from the product's own price history. Arithmetic only.
 *
 * 40 pts position in the 30-day range (flat range -> 20), 25 pts below the 30-day average
 * (clamp(belowAvg * 2, 0, 1) * 25), 20 pts 7-day trend (falling 20 / flat 10 / rising 0,
 * flat = within +/-2%), 15 pts near the 90-day low (within 5% -> 15, within 10% -> 8).
 * Fake-discount caps: CONFIRMED_FAKE -> 30, SUSPECTED -> 55.
 * Fewer than 7 days of history or fewer than 3 points -> NO_DATA, score -1 (never guess).
 */
object DealScoreCalculator {

    /** Deal-score verdict bands: 80+ BEST, 60+ GOOD, 40+ WAIT, 0-39 DON'T BUY, NO_DATA when too short. */
    enum class Band { BEST, GOOD, WAIT, DONT_BUY, NO_DATA }

    const val MIN_HISTORY_DAYS = 7L
    const val MIN_POINTS = 3
    const val RANGE_POINTS = 40.0
    const val FLAT_RANGE_POINTS = 20.0
    const val BELOW_AVG_POINTS = 25.0
    const val TREND_POINTS = 20.0
    const val FLAT_TREND_POINTS = 10.0
    const val NEAR_LOW_POINTS = 15.0
    const val NEAR_LOW_10_POINTS = 8.0
    const val FLAT_TREND_PERCENT = 2.0
    const val NEAR_LOW_5_PERCENT = 1.05
    const val NEAR_LOW_10_PERCENT = 1.10
    const val CONFIRMED_FAKE_CAP = 30
    const val SUSPECTED_CAP = 55
    /** Trend reference must be this old (audit #9 E7): a point newer than 4 days */
    const val TREND_REF_MIN_AGE_DAYS = 4L
    /** ... and no older than 10 days, or it is not a 7-day trend at all. */
    const val TREND_REF_MAX_AGE_DAYS = 10L

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun calculate(
        points: List<PricePoint>,
        current: Double,
        fakeVerdict: FakeDiscountVerdict = FakeDiscountVerdict.NONE,
        now: Long = System.currentTimeMillis(),
    ): DealScoreResult {
        val sorted = points.sortedBy { it.recordedAt }
        if (sorted.size < MIN_POINTS ||
            sorted.last().recordedAt - sorted.first().recordedAt < MIN_HISTORY_DAYS * DAY_MS
        ) {
            return DealScoreResult(-1, Band.NO_DATA, listOf(DealReason.NOT_ENOUGH_DATA))
        }

        // E8: no check in the last 30 days means there is no 30-day range at all.
        // Stale all-time data must never be presented as a 30-day score (the spec
        // sanctions a full-history fallback only for low90, never for low30/high30).
        val last30 = sorted.filter { it.recordedAt >= now - 30L * DAY_MS }
        if (last30.isEmpty()) {
            return DealScoreResult(-1, Band.NO_DATA, listOf(DealReason.NOT_ENOUGH_DATA))
        }
        val low30 = last30.minOf { it.price }
        val high30 = last30.maxOf { it.price }
        val avg30 = last30.map { it.price }.average()
        // E17: the low90 fallback (all available history) is flagged so the UI
        // can say so, as the spec requires.
        val last90 = sorted.filter { it.recordedAt >= now - 90L * DAY_MS }
        val low90FromFullHistory = last90.isEmpty() || sorted.first().recordedAt > now - 90L * DAY_MS
        val low90 = (if (low90FromFullHistory) sorted else last90).minOf { it.price }

        val reasons = mutableListOf<DealReason>()

        val rangePoints = if (high30 == low30) {
            FLAT_RANGE_POINTS
        } else {
            (RANGE_POINTS * (high30 - current) / (high30 - low30)).coerceIn(0.0, RANGE_POINTS)
        }
        // E16: a flat range (low30 == high30 == current) is the 30-day low, not
        // the low AND the high at once — one reason only.
        if (current <= low30) reasons += DealReason.AT_30_DAY_LOW
        else if (current >= high30) reasons += DealReason.AT_30_DAY_HIGH

        val belowAvgPoints = if (avg30 > 0) {
            ((avg30 - current) / avg30 * 2.0).coerceIn(0.0, 1.0) * BELOW_AVG_POINTS
        } else 0.0
        if (current < avg30) reasons += DealReason.BELOW_AVERAGE
        if (current > avg30) reasons += DealReason.ABOVE_AVERAGE

        // E7: trend reference = the point nearest to 7 days ago, and only when
        // it is 4–10 days old. A sparse history (paused 3 weeks, then resumed)
        // has no 7-day reference, so the trend is FLAT — never a 3-week-old
        // move reported as "last 7 days". This also deletes the old dead-code
        // fallback chain (audit #9 E25): the reference is either in-window or null.
        val weekAgo = now - 7L * DAY_MS
        val referencePoint = sorted.minByOrNull { kotlin.math.abs(it.recordedAt - weekAgo) }
        val referenceAge = referencePoint?.let { now - it.recordedAt }
        val reference = if (referencePoint != null && referenceAge != null &&
            referenceAge in TREND_REF_MIN_AGE_DAYS * DAY_MS..TREND_REF_MAX_AGE_DAYS * DAY_MS
        ) {
            referencePoint.price
        } else {
            null
        }
        val trendPoints = if (reference == null) {
            reasons += DealReason.FLAT_TREND
            FLAT_TREND_POINTS
        } else {
            val trendPercent = if (reference != 0.0) (current - reference) / reference * 100.0 else 0.0
            when {
                trendPercent < -FLAT_TREND_PERCENT -> { reasons += DealReason.FALLING; TREND_POINTS }
                trendPercent > FLAT_TREND_PERCENT -> { reasons += DealReason.RISING; 0.0 }
                else -> { reasons += DealReason.FLAT_TREND; FLAT_TREND_POINTS }
            }
        }

        val nearLowPoints = when {
            current <= low90 * NEAR_LOW_5_PERCENT -> { reasons += DealReason.NEAR_90_DAY_LOW; NEAR_LOW_POINTS }
            current <= low90 * NEAR_LOW_10_PERCENT -> { reasons += DealReason.NEAR_90_DAY_LOW; NEAR_LOW_10_POINTS }
            else -> 0.0
        }

        var total = (rangePoints + belowAvgPoints + trendPoints + nearLowPoints).roundToInt()
        if (fakeVerdict == FakeDiscountVerdict.CONFIRMED_FAKE) total = minOf(total, CONFIRMED_FAKE_CAP)
        if (fakeVerdict == FakeDiscountVerdict.SUSPECTED) total = minOf(total, SUSPECTED_CAP)

        val band = when {
            total >= 80 -> Band.BEST
            total >= 60 -> Band.GOOD
            total >= 40 -> Band.WAIT
            else -> Band.DONT_BUY
        }
        return DealScoreResult(total, band, reasons, low90FromFullHistory)
    }
}
