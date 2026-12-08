package com.damdrop.app.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Shareable deal card (feature 02): renders a 1080×1080 square PNG.
 *
 * Framework APIs only (android.graphics Canvas + StaticLayout) — NO new
 * library, no Compose capture, no screenshot library. The card ALWAYS
 * uses the light theme, even if the app is in dark mode.
 *
 * Layout (1080×1080), top to bottom:
 * - Purple header band: wallet mark + "DamDrop" (white bold) left,
 *   tagline right.
 * - Product row: wallet placeholder thumb (no Coil in this app — never
 *   a blank box), product name purple bold (max 2 lines), shop in grey.
 * - Price block (hero): current price BIG in purple, old price
 *   struck-through in teal, green drop badge with REAL numbers. No drop
 *   -> "30-day low" only when true, otherwise just the price, no badge,
 *   no fake claim.
 * - Mini chart: last 30 days as a teal line, red dot = highest, green
 *   dot = lowest. Fewer than 2 points -> no chart; only the current
 *   price exists -> "Tracking started" line instead.
 * - Footer: "Tracked with DamDrop" in purple. The Play Store link is
 *   OMITTED (the app is not published yet — never show a dead link).
 *
 * The card contains ONLY public product info (name, shop, prices,
 * chart). No personal data, no other tracked products.
 */
data class DealCardPoint(
    val timeMillis: Long,
    val price: Double,
)

data class DealCardData(
    val productName: String,
    val shop: String,
    val currency: String,
    val currentPrice: Double,
    /** Struck-through / original price, null when unknown. */
    val oldPrice: Double?,
    /** Drop percent vs old price, null when there is no drop. */
    val dropPercent: Double?,
    /** Amount saved vs old price, null when there is no drop. */
    val savedAmount: Double?,
    /** Last 30 days of price history (oldest first). */
    val points: List<DealCardPoint>,
    /** True only when the current price is the 30-day low. */
    val isLowest30: Boolean,
    /** True renders Bangla text + Bengali digits, false renders English. */
    val bangla: Boolean,
)

object DealCardRenderer {
    const val SIZE = 1080

    private val Cream = Color.parseColor("#FFF3D9")
    private val Purple = Color.parseColor("#3D008B")
    private val Coral = Color.parseColor("#FF6B4A")
    private val Teal = Color.parseColor("#06A59D")
    private val DropGreen = Color.parseColor("#16A34A")
    private val RiseRed = Color.parseColor("#C62828")
    private val Grey = Color.parseColor("#646F7E")
    private val White = Color.WHITE

    fun render(data: DealCardData): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Background: cream, rounded corners.
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cream }
        canvas.drawRoundRect(RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()), 32f, 32f, bgPaint)

        drawHeader(canvas, data.bangla)
        drawProductRow(canvas, data)
        drawPriceBlock(canvas, data)
        drawChart(canvas, data)
        drawFooter(canvas, data.bangla)

        return bitmap
    }

    private fun drawHeader(canvas: Canvas, bangla: Boolean) {
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Purple }
        canvas.drawRoundRect(RectF(0f, 0f, SIZE.toFloat(), 170f), 32f, 32f, band)
        // Square off the bottom of the band.
        canvas.drawRect(0f, 138f, SIZE.toFloat(), 170f, band)
        drawWalletGlyph(canvas, 48f, 45f, 92f, 72f, White)
        val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = White
            textSize = 64f
            isFakeBoldText = true
        }
        canvas.drawText("DamDrop", 170f, 118f, title)
        val tag = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = White
            textSize = 36f
        }
        val tagline = if (bangla) "দাম কমলে জানাবে" else "Price drop alerts"
        val tagWidth = tag.measureText(tagline)
        canvas.drawText(tagline, SIZE - 48f - tagWidth, 112f, tag)
    }

    private fun drawProductRow(canvas: Canvas, data: DealCardData) {
        // Placeholder thumbnail: teal rounded box with a white wallet mark.
        val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Teal }
        canvas.drawRoundRect(RectF(48f, 220f, 198f, 370f), 24f, 24f, thumb)
        drawWalletGlyph(canvas, 78f, 262f, 90f, 66f, White)

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 52f
            isFakeBoldText = true
        }
        val nameLayout = StaticLayout.Builder
            .obtain(data.productName, 0, data.productName.length, namePaint, 800)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(230f, 220f)
        nameLayout.draw(canvas)
        canvas.restore()

        val shopPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Grey
            textSize = 38f
        }
        val nameHeight = minOf(nameLayout.height, 130)
        canvas.drawText(data.shop, 230f, 220f + nameHeight + 52f, shopPaint)
    }

    private fun drawPriceBlock(canvas: Canvas, data: DealCardData) {
        val currentText = formatMoney(data.currentPrice, data.currency, data.bangla)
        val currentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 118f
            isFakeBoldText = true
        }
        canvas.drawText(currentText, 48f, 560f, currentPaint)

        val old = data.oldPrice
        if (old != null && old > data.currentPrice) {
            val oldText = formatMoney(old, data.currency, data.bangla)
            val oldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Teal
                textSize = 54f
                isStrikeThruText = true
            }
            val currentWidth = currentPaint.measureText(currentText)
            // Audit #2, N11: the old price was drawn at
            // 48 + currentWidth + 28 with no width check — a very large
            // current price pushed it past the 1080px edge. Shrink it
            // until it fits inside the right margin; if it still does
            // not fit at the smallest size, leave it out entirely.
            var oldSize = 54f
            var oldWidth = oldPaint.measureText(oldText)
            while (48f + currentWidth + 28f + oldWidth > SIZE - 48f && oldSize > 28f) {
                oldSize -= 4f
                oldPaint.textSize = oldSize
                oldWidth = oldPaint.measureText(oldText)
            }
            if (48f + currentWidth + 28f + oldWidth <= SIZE - 48f) {
                canvas.drawText(oldText, 48f + currentWidth + 28f, 548f, oldPaint)
            }
        }

        // Badge line under the prices.
        val badgeText: String? = when {
            data.dropPercent != null && data.savedAmount != null -> {
                val pct = formatPercent(data.dropPercent, data.bangla)
                val saved = formatMoney(data.savedAmount, data.currency, data.bangla)
                if (data.bangla) "↓ -$pct • $saved কমেছে" else "↓ -$pct • $saved less"
            }
            data.isLowest30 -> if (data.bangla) "৩০ দিনের সর্বনিম্ন" else "30-day low"
            else -> null
        }
        if (badgeText != null) {
            val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = DropGreen
                textSize = 46f
                isFakeBoldText = true
            }
            canvas.drawText(badgeText, 48f, 640f, badgePaint)
        }
    }

    private fun drawChart(canvas: Canvas, data: DealCardData) {
        val top = 700f
        val bottom = 950f
        val left = 48f
        val right = SIZE - 48f
        val points = data.points
        if (points.size < 2) {
            val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Grey
                textSize = 38f
            }
            val label = if (data.bangla) "ট্র্যাক শুরু হয়েছে" else "Tracking started"
            canvas.drawText(label, left, top + 60f, text)
            return
        }
        val prices = points.map { it.price }
        val min = prices.min()
        val max = prices.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val xStep = (right - left) / (points.size - 1)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Teal
            strokeWidth = 6f
            style = Paint.Style.STROKE
        }
        val path = android.graphics.Path()
        points.forEachIndexed { index, point ->
            val x = left + index * xStep
            val y = bottom - ((point.price - min) / span * (bottom - top)).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
        // Red dot = highest, green dot = lowest.
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        points.forEachIndexed { index, point ->
            val x = left + index * xStep
            val y = bottom - ((point.price - min) / span * (bottom - top)).toFloat()
            when (point.price) {
                max -> {
                    dotPaint.color = RiseRed
                    canvas.drawCircle(x, y, 12f, dotPaint)
                }
                min -> {
                    dotPaint.color = DropGreen
                    canvas.drawCircle(x, y, 12f, dotPaint)
                }
            }
        }
    }

    private fun drawFooter(canvas: Canvas, bangla: Boolean) {
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 36f
            isFakeBoldText = true
        }
        val label = if (bangla) "DamDrop দিয়ে ট্র্যাক করা" else "Tracked with DamDrop"
        canvas.drawText(label, 48f, 1032f, text)
    }

    /** Simple wallet glyph: rounded body + flap + clasp dot. */
    private fun drawWalletGlyph(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 12f, 12f, paint)
        val flapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Coral
        }
        canvas.drawRoundRect(RectF(x + w * 0.55f, y + h * 0.32f, x + w * 0.92f, y + h * 0.68f), 8f, 8f, flapPaint)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Color.WHITE }
        canvas.drawCircle(x + w * 0.74f, y + h * 0.5f, h * 0.09f, dotPaint)
    }

    private fun formatMoney(amount: Double, currency: String, bangla: Boolean): String {
        val value = abs(amount)
        val text = if (value == floor(value)) {
            "%,d".format(Locale.US, value.toLong())
        } else {
            "%,.2f".format(Locale.US, value)
        }
        val out = "$currency$text"
        return if (bangla) out.toBengaliDigits() else out
    }

    private fun formatPercent(value: Double, bangla: Boolean): String {
        val out = "${"%.0f".format(Locale.US, value)}%"
        return if (bangla) out.toBengaliDigits() else out
    }

    private fun String.toBengaliDigits(): String {
        val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
    }
}
