package com.agrinex.soil.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agrinex.soil.core.protocol.ChannelValidity
import com.agrinex.soil.util.formatCount
import kotlin.math.max
import kotlin.math.min

data class SpectrumPoint(
    val wavelengthNm: Int,
    val value: Double?,
    val validity: ChannelValidity,
)

/**
 * Draws the 18 measured bands as discrete stems positioned by wavelength.
 * Nothing is interpolated: a null band is a visible gap, not a line through an
 * invented point. Raw counts and reflectance use the same geometry.
 */
@Composable
fun SpectrumChart(
    points: List<SpectrumPoint>,
    emptyText: String,
    modifier: Modifier = Modifier,
    valueFormatter: (Double) -> String = { formatCount(it) },
    chartHeight: Int = 240,
) {
    val finite = points.mapNotNull { it.value }.filter { it.isFinite() }
    if (finite.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(chartHeight.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val axisColor = colors.outlineVariant
    val gridColor = colors.outlineVariant.copy(alpha = 0.45f)
    val labelColor = colors.onSurfaceVariant
    val labelPx = with(density) { 10.sp.toPx() }
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = labelPx
        }
    }

    val minimum = min(0.0, finite.min())
    val maximumRaw = max(finite.max(), minimum + 1e-9)
    val headroom = (maximumRaw - minimum) * 0.08
    val maximum = maximumRaw + headroom

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight.dp),
    ) {
        labelPaint.textSize = labelPx
        labelPaint.color = labelColor.toArgb()

        val left = with(density) { 58.dp.toPx() }
        val right = size.width - with(density) { 12.dp.toPx() }
        val top = with(density) { 12.dp.toPx() }
        val bottom = size.height - with(density) { 30.dp.toPx() }
        val chartWidth = (right - left).coerceAtLeast(1f)
        val chartHeightPx = (bottom - top).coerceAtLeast(1f)
        val span = (maximum - minimum).coerceAtLeast(1e-12)

        fun xFor(wavelength: Int): Float =
            left + chartWidth * ((wavelength - 410f) / (940f - 410f))

        fun yFor(value: Double): Float =
            bottom - chartHeightPx * ((value - minimum) / span).toFloat()

        // Horizontal grid and y-axis labels.
        val tickCount = 4
        for (tick in 0..tickCount) {
            val value = minimum + (span * tick / tickCount)
            val y = yFor(value)
            drawLine(
                color = gridColor,
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1f,
            )
            labelPaint.textAlign = Paint.Align.RIGHT
            drawContext.canvas.nativeCanvas.drawText(
                valueFormatter(value),
                left - with(density) { 6.dp.toPx() },
                y + labelPx * 0.35f,
                labelPaint,
            )
        }

        drawLine(
            color = axisColor,
            start = Offset(left, bottom),
            end = Offset(right, bottom),
            strokeWidth = 2f,
        )
        drawLine(
            color = axisColor,
            start = Offset(left, top),
            end = Offset(left, bottom),
            strokeWidth = 2f,
        )

        labelPaint.textAlign = Paint.Align.CENTER
        listOf(410, 535, 680, 810, 940).forEach { wavelength ->
            drawContext.canvas.nativeCanvas.drawText(
                wavelength.toString(),
                xFor(wavelength),
                bottom + with(density) { 14.dp.toPx() },
                labelPaint,
            )
        }

        val barWidth = with(density) { 5.dp.toPx() }
        val dotRadius = with(density) { 3.4.dp.toPx() }
        val gapRadius = with(density) { 3.dp.toPx() }
        val noneColor = colors.outline

        points.forEach { point ->
            val x = xFor(point.wavelengthNm)
            val value = point.value
            if (value == null || !value.isFinite()) {
                drawLine(
                    color = noneColor,
                    start = Offset(x - gapRadius, bottom - gapRadius),
                    end = Offset(x + gapRadius, bottom - gapRadius * 0.2f),
                    strokeWidth = 2f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = noneColor,
                    start = Offset(x - gapRadius, bottom - gapRadius * 0.2f),
                    end = Offset(x + gapRadius, bottom - gapRadius),
                    strokeWidth = 2f,
                    cap = StrokeCap.Round,
                )
                return@forEach
            }
            val color = channelColor(point.validity, colors.primary, colors.tertiary, colors.error, noneColor)
            val y = yFor(value)
            drawLine(
                color = color.copy(alpha = 0.55f),
                start = Offset(x, y),
                end = Offset(x, bottom),
                strokeWidth = barWidth,
                cap = StrokeCap.Round,
            )
            drawCircle(color = color, radius = dotRadius, center = Offset(x, y))
        }
    }
}

private fun channelColor(
    validity: ChannelValidity,
    valid: Color,
    warn: Color,
    bad: Color,
    neutral: Color,
): Color = when (validity) {
    ChannelValidity.VALID -> valid
    ChannelValidity.LOW_SIGNAL -> warn
    ChannelValidity.SATURATED,
    ChannelValidity.OUT_OF_RANGE,
    ChannelValidity.REFERENCE_INVALID,
    -> bad

    ChannelValidity.INVALID -> neutral
}
