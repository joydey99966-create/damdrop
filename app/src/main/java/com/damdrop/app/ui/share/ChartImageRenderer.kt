package com.damdrop.app.ui.share

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextUtils
import android.text.TextPaint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

/**
 * Feature 15: shareable 90-day price chart (1080x1080 PNG).
 *
 * Framework APIs only (Canvas + StaticLayout), exactly like [DealCardRenderer]
 * — no new library, no Vico capture, no screenshot library. The image ALWAYS
 * uses the light theme, even when the app is in dark mode.
 *
 * The image contains ONLY public product info: name, shop, own-currency
 * price, the real date range and the real points. No drop badge, no fake
 * claim, no invented price, no Play Store link (app not published).
 */
data class ChartImagePoint(
    val timeMillis: Long,
    val price: Double,
)

data class ChartImageData(
    val productName: String,
    val shop: String,
    val currency: String,
    val currentPrice: Double,
    /** Last 90 days of real points, oldest first. */
    val points: List<ChartImagePoint>,
    val bangla: Boolean,
)

/** Pure selection/formatting logic — unit-testable without android.graphics. */
object ChartImageSpec {
    const val WINDOW_DAYS = 90L
    const val DAY_MS = 86_400_000L

    /** Only the last 90 real days; never stretch or invent a point. */
    fun selectPoints(points: List<ChartImagePoint>, now: Long): List<ChartImagePoint> =
        points.filter { it.timeMillis >= now - WINDOW_DAYS * DAY_MS }
            .sortedBy { it.timeMillis }

    /** No chart with fewer than two points. */
    fun canRender(points: List<ChartImagePoint>, now: Long): Boolean =
        selectPoints(points, now).size >= 2

    /** The ACTUAL first/last dates of the points used, in either language. */
    fun dateRange(points: List<ChartImagePoint>, bangla: Boolean): String {
        if (points.isEmpty()) return ""
        val locale = if (bangla) Locale.forLanguageTag("bn") else Locale.US
        val format = SimpleDateFormat("d MMM yyyy", locale)
        val range = "${format.format(Date(points.first().timeMillis))} – " +
            format.format(Date(points.last().timeMillis))
        return if (bangla) range.toBengaliDigits() else range
    }

    /** Never converts currency; Bengali digits in Bangla mode. */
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

    fun String.toBengaliDigits(): String {
        val bn = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
        return map { if (it in '0'..'9') bn[it - '0'] else it }.joinToString("")
    }
}

object ChartImageRenderer {
    const val SIZE = 1080

    private val Cream = Color.parseColor("#FFF3D9")
    private val Purple = Color.parseColor("#3D008B")
    private val Teal = Color.parseColor("#06A59D")
    private val DropGreen = Color.parseColor("#16A34A")
    private val RiseRed = Color.parseColor("#C62828")
    private val Grey = Color.parseColor("#646F7E")

    fun render(data: ChartImageData, now: Long = System.currentTimeMillis()): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Cream }
        canvas.drawRoundRect(RectF(0f, 0f, SIZE.toFloat(), SIZE.toFloat()), 32f, 32f, bg)

        drawIdentity(canvas, data)
        drawPrice(canvas, data)
        drawRange(canvas, data)
        drawChart(canvas, data, now)
        drawFooter(canvas, data.bangla)

        return bitmap
    }

    private fun drawIdentity(canvas: Canvas, data: ChartImageData) {
        val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 56f
            isFakeBoldText = true
        }
        val nameLayout = StaticLayout.Builder
            .obtain(data.productName, 0, data.productName.length, namePaint, SIZE - 112)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(56f, 72f)
        nameLayout.draw(canvas)
        canvas.restore()

        val shopPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Grey
            textSize = 36f
        }
        canvas.drawText(data.shop, 56f, 72f + minOf(nameLayout.height, 140) + 44f, shopPaint)
    }

    private fun drawPrice(canvas: Canvas, data: ChartImageData) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 104f
            isFakeBoldText = true
        }
        var text = ChartImageSpec.money(data.currentPrice, data.currency, data.bangla)
        while (paint.measureText(text) > SIZE - 112f && paint.textSize > 56f) {
            paint.textSize -= 6f
        }
        canvas.drawText(text, 56f, 430f, paint)
    }

    private fun drawRange(canvas: Canvas, data: ChartImageData) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Grey
            textSize = 34f
        }
        canvas.drawText(ChartImageSpec.dateRange(data.points, data.bangla), 56f, 490f, paint)
    }

    private fun drawChart(canvas: Canvas, data: ChartImageData, now: Long) {
        val top = 550f
        val bottom = 890f
        val left = 56f
        val right = SIZE - 56f
        val points = ChartImageSpec.selectPoints(data.points, now)
        if (points.size < 2) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Grey
                textSize = 36f
            }
            val label = if (data.bangla) "ট্র্যাক শুরু হয়েছে" else "Tracking started"
            canvas.drawText(label, left, top + 60f, paint)
            return
        }

        val prices = points.map { it.price }
        val min = prices.min()
        val max = prices.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val xStep = (right - left) / (points.size - 1)
        val yOf: (Double) -> Float = { price ->
            bottom - ((price - min) / span * (bottom - top)).toFloat()
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Teal
            strokeWidth = 7f
            style = Paint.Style.STROKE
        }
        val path = Path()
        points.forEachIndexed { index, point ->
            val x = left + index * xStep
            val y = yOf(point.price)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)

        // Red dot = highest, green dot = lowest (same as the deal-card mini chart).
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        points.forEachIndexed { index, point ->
            val x = left + index * xStep
            val y = yOf(point.price)
            when (point.price) {
                max -> {
                    dotPaint.color = RiseRed
                    canvas.drawCircle(x, y, 13f, dotPaint)
                }
                min -> {
                    dotPaint.color = DropGreen
                    canvas.drawCircle(x, y, 13f, dotPaint)
                }
            }
        }
    }

    private fun drawFooter(canvas: Canvas, bangla: Boolean) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Purple
            textSize = 36f
            isFakeBoldText = true
        }
        val label = if (bangla) "DamDrop দিয়ে ট্র্যাক করা" else "Tracked with DamDrop"
        canvas.drawText(label, 56f, 1024f, paint)
        // Play Store link deliberately omitted: the app is not published yet.
    }
}
