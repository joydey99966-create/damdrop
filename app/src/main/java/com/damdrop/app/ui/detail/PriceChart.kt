package com.damdrop.app.ui.detail

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.damdrop.app.data.PricePoint
import com.damdrop.app.data.PriceStats
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.lineSeries
import com.patrykandpatrick.vico.compose.cartesian.decoration.HorizontalLine
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.Position
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DAY_MS = 86_400_000L
private val LowGreen = Color(0xFF2E7D32)
private val HighRed = Color(0xFFC62828)

/**
 * Vico line chart (v3): zoomable + scrollable, Material 3 theme-aware, teal line.
 * Distinct green/red dots mark lowest/highest points; current price is a teal reference line.
 * Currency is never converted — labels use the detected symbol.
 */
@Composable
fun PriceChart(
    points: List<PricePoint>,
    currency: String,
    currentPrice: Double?,
    stats: PriceStats,
    lowLabel: String,
    highLabel: String,
    currentLabel: String,
    modifier: Modifier = Modifier,
) {
    val producer = remember { CartesianChartModelProducer() }
    val xs = remember(points) { points.map { (it.recordedAt / DAY_MS).toFloat() } }
    val ys = remember(points) { points.map { it.price.toFloat() } }
    val low = stats.lowest
    val high = stats.highest

    LaunchedEffect(points) {
        producer.runTransaction {
            lineSeries {
                if (xs.isNotEmpty()) series(x = xs, y = ys)
                // single-point series draw a dot only (no fake trend line)
                low?.let { series(x = listOf((it.at / DAY_MS).toFloat()), y = listOf(it.price.toFloat())) }
                high?.let { series(x = listOf((it.at / DAY_MS).toFloat()), y = listOf(it.price.toFloat())) }
            }
        }
    }

    val tealLine = LineCartesianLayer.Line(
        fill = LineCartesianLayer.LineFill.single(Fill(MaterialTheme.colorScheme.tertiary)),
        pointProvider = LineCartesianLayer.PointProvider.single(
            LineCartesianLayer.Point(rememberShapeComponent(Fill(MaterialTheme.colorScheme.tertiary), CircleShape)),
        ),
    )
    val lowLine = markerLine(LowGreen)
    val highLine = markerLine(HighRed)

    val xFormatter = remember {
        val fmt = SimpleDateFormat("d MMM", Locale.getDefault())
        CartesianValueFormatter { _, value, _ -> fmt.format(Date((value * DAY_MS).toLong())) }
    }
    val yFormatter = remember(currency) {
        CartesianValueFormatter { _, value, _ -> "$currency${formatCompact(value)}" }
    }

    val lowDeco = low?.let { referenceLine(LowGreen, it.price, lowLabel) }
    val highDeco = high?.let { referenceLine(HighRed, it.price, highLabel) }
    val currentDeco = currentPrice?.let { referenceLine(MaterialTheme.colorScheme.tertiary, it, currentLabel) }

    val decorations = listOfNotNull(lowDeco, highDeco, currentDeco)

    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberLineCartesianLayer(LineCartesianLayer.LineProvider.series(listOf(tealLine, lowLine, highLine))),
            startAxis = VerticalAxis.rememberStart(valueFormatter = yFormatter),
            bottomAxis = HorizontalAxis.rememberBottom(valueFormatter = xFormatter),
            decorations = decorations,
        ),
        modelProducer = producer,
        modifier = modifier,
        zoomState = rememberVicoZoomState(initialZoom = Zoom.Content),
        scrollState = rememberVicoScrollState(),
    )
}

@Composable
private fun markerLine(color: Color) = LineCartesianLayer.Line(
    fill = LineCartesianLayer.LineFill.single(Fill(Color.Transparent)),
    pointProvider = LineCartesianLayer.PointProvider.single(
        LineCartesianLayer.Point(rememberShapeComponent(Fill(color), CircleShape)),
    ),
)

@Composable
private fun referenceLine(color: Color, y: Double, label: String) = HorizontalLine(
    y = { y },
    line = rememberLineComponent(fill = Fill(color), thickness = 1.dp),
    labelComponent = rememberTextComponent(
        TextStyle(color = color),
        background = rememberShapeComponent(Fill(MaterialTheme.colorScheme.surface), RoundedCornerShape(4.dp)),
        padding = Insets(start = 6.dp, top = 2.dp, end = 6.dp, bottom = 2.dp),
    ),
    label = { label },
    verticalLabelPosition = Position.Vertical.Bottom,
)

private fun formatCompact(v: Double): String {
    val r = Math.round(v * 100.0) / 100.0
    return if (r == Math.floor(r) && !r.isInfinite()) r.toLong().toString() else r.toString()
}


