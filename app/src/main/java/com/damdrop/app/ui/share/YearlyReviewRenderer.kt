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
 * Feature 16: shareable yearly-savings review (1080x1080 PNG).
 *
 * Framework APIs only (Canvas + StaticLayout), the same pattern as
 * [DealCardRenderer] — no new library, no Compose capture. Light theme
 * ALWAYS, even when the app is dark. Contains only the user's own
 * aggregate savings and public product info. No Play Store link (the app
 * is not published — never show a dead link).
 */
data class YearlyReviewDeal(
    val name: String,
    val shop: String,
    val currency: String,
    val dropPercent: Double,
    val saved: Double,
)

data class YearlyReviewData(
    /** One total per currency, never converted or mixed. */
    val totals: List<Pair<String, Double>>,
    val productCount: Int,
    val deals: List<YearlyReviewDeal>,
    val bangla: Boolean,
)

/** Pure formatting, also used by StatsViewModel for the share text. */
object YearlyReviewSpec {
    fun money(amount: Double, currency: String, bangla: Boolean): String {
        val value = abs(amount)
        val text = if (value == floor(value)) {
            "%,d".format(Locale.US, value.toLong())
        } else {
            "%,.2f".format(Locale.US, value)
        }
        val out = "$currency$text"
        return if (bangla) out.toBengaliDigits() else out
    }

    fun percent(value: Double, bangla: Boolean): String {
        val out = "${"%.0f".format(Locale.US, value)}%"
        return if (bangla) out.toBengaliDigits() else out
    }

}

private fun String.toBengaliDigits(): String {
    val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
}

object YearlyReviewRenderer {
    const val SIZE = 1080

    private val Cream = Color.parseColor("#FFF3D9")
    private val Purple = Color.parseColor("#3D008B")
    private val Coral = Color.parseColor("#FF6B4A")
    private val DropGreen = Color.parseColor("#16A34A")
    private val Grey = Color.parseColor("#646F7E")
    private val White = Color.WHITE

    fun render(data: YearlyReviewData): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cream }
        canvas.drawRoundRect(RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()), 32f, 32f, bg)

        drawHeader(canvas, data.bangla)
        var y = drawTotals(canvas, data)
        y = drawDeals(canvas, data, y)
        drawFooter(canvas, data.bangla)

        return bitmap
    }

    private fun drawHeader(canvas: Canvas, bangla: Boolean) {
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Purple }
        canvas.drawRoundRect(RectF(0f, 0f, SIZE.toFloat(), 170f), 32f, 32f, band)
        canvas.drawRect(0f, 138f, SIZE.toFloat(), 170f, band)
        drawWalletGlyph(canvas, 48f, 45f, 92f, 72f)
        val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = White
            textSize = 64f
            isFakeBoldText = true
        }
        canvas.drawText("DamDrop", 170f, 118f, title)
        val tag = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = White; textSize = 36f }
        val tagline = if (bangla) "দাম কমলে জানাবে" else "Price drop alerts"
        canvas.drawText(tagline, SIZE - 48f - tag.measureText(tagline), 112f, tag)
    }

    private fun drawTotals(canvas: Canvas, data: YearlyReviewData): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 62f
            isFakeBoldText = true
        }
        var y = 260f
        data.totals.take(3).forEach { (currency, amount) ->
            val base = if (data.bangla) "এই বছর আমি বাঁচালাম " else "This year I saved "
            var text = base + YearlyReviewSpec.money(amount, currency, data.bangla)
            while (paint.measureText(text) > SIZE - 112f && paint.textSize > 40f) {
                paint.textSize -= 4f
            }
            canvas.drawText(text, 56f, y, paint)
            y += 88f
        }
        val sub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Grey; textSize = 38f }
        val count = data.productCount.toString().let {
            if (data.bangla) it.toBengaliDigits() else it
        }
        val from = if (data.bangla) "${count}টা পণ্য থেকে" else "from $count products"
        canvas.drawText(from, 56f, y + 8f, sub)
        return y + 70f
    }

    private fun drawDeals(canvas: Canvas, data: YearlyReviewData, startY: Float): Float {
        if (data.deals.isEmpty()) return startY
        val header = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 42f
            isFakeBoldText = true
        }
        val label = if (data.bangla) "এই বছরের সেরা ডিল" else "Top deals this year"
        var y = startY + 20f
        canvas.drawText(label, 56f, y, header)
        y += 48f

        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 36f
            isFakeBoldText = true
        }
        val detailPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DropGreen
            textSize = 32f
            isFakeBoldText = true
        }
        data.deals.take(3).forEach { deal ->
            val nameLayout = StaticLayout.Builder
                .obtain(deal.name, 0, deal.name.length, namePaint, SIZE - 112)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(1)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
            canvas.save()
            canvas.translate(56f, y)
            nameLayout.draw(canvas)
            canvas.restore()
            y += 46f
            val pct = YearlyReviewSpec.percent(deal.dropPercent, data.bangla)
            val saved = YearlyReviewSpec.money(deal.saved, deal.currency, data.bangla)
            val detail = "−${pct} • $saved " +
                if (data.bangla) "কমেছে" else "less"
            canvas.drawText(detail, 56f, y, detailPaint)
            y += 78f
        }
        return y
    }

    private fun drawFooter(canvas: Canvas, bangla: Boolean) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 36f
            isFakeBoldText = true
        }
        val label = if (bangla) "DamDrop দিয়ে ট্র্যাক করা" else "Tracked with DamDrop"
        canvas.drawText(label, 56f, 1024f, paint)
    }

    /** Same wallet glyph as the deal card (no image library). */
    private fun drawWalletGlyph(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = White }
        canvas.drawRoundRect(RectF(x, y, x + w, y + h), 12f, 12f, paint)
        val flap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Coral }
        canvas.drawRoundRect(
            RectF(x + w * 0.55f, y + h * 0.32f, x + w * 0.92f, y + h * 0.68f), 8f, 8f, flap
        )
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = White }
        canvas.drawCircle(x + w * 0.74f, y + h * 0.5f, h * 0.09f, dot)
    }
}
