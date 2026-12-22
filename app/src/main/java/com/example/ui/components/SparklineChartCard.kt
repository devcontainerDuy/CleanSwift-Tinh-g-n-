package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.TinhGonTheme
import kotlin.math.max
import kotlin.math.min

data class ChartBadge(
    val text: String,
    val color: Color,
    val containerColor: Color,
    val showWarningIcon: Boolean = false
)

/**
 * Zero-library, ultra-lightweight line chart drawn directly with Compose Canvas.
 * Reuses pre-allocated Path objects to prevent GC churn on 1GB RAM devices.
 */
@Composable
fun SparklineChartCard(
    icon: ImageVector,
    title: String,
    values: List<Float>,
    unitSuffix: String,
    accentColor: Color,
    accentContainer: Color,
    warningThreshold: Float? = null,
    warningLabel: String = "",
    minAxisFloor: Float,
    maxAxisCeil: Float,
    formatValue: (Float) -> String,
    emptyHint: String? = null,
    customBadge: ChartBadge? = null,
    extraControls: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = TinhGonTheme.semantic
    val chartCd = stringResource(R.string.monitor_chart_cd)

    val currentVal = values.lastOrNull()
    val minVal = remember(values) { values.minOrNull() }
    val maxVal = remember(values) { values.maxOrNull() }
    val hasSpike = remember(values, warningThreshold) {
        warningThreshold != null && values.any { it >= warningThreshold }
    }

    val yBounds = remember(values, minAxisFloor, maxAxisCeil, minVal, maxVal) {
        val lo = min(minAxisFloor, (minVal ?: minAxisFloor) - if (minVal != null && minVal < 0f) 40f else 2f)
        val hi = max(maxAxisCeil, (maxVal ?: maxAxisCeil) + if (maxVal != null && maxVal > 100f) 40f else 2f)
        lo to max(hi, lo + 2f)
    }

    // Reused Path instances across recompositions/frames (zero per-frame Path allocations)
    val linePath = remember { Path() }
    val fillPath = remember { Path() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.cardBorder),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Card Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accentContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Text(
                    text = if (currentVal != null) "${formatValue(currentVal)}$unitSuffix" else "--",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (currentVal != null && warningThreshold != null && currentVal >= warningThreshold) {
                        semantic.heavy
                    } else {
                        accentColor
                    }
                )
            }

            if (extraControls != null) {
                Spacer(modifier = Modifier.height(10.dp))
                extraControls()
            }

            val badgeToShow = customBadge ?: if (hasSpike && warningLabel.isNotBlank()) {
                ChartBadge(
                    text = warningLabel,
                    color = semantic.heavy,
                    containerColor = semantic.heavyContainer,
                    showWarningIcon = true
                )
            } else {
                null
            }

            if (badgeToShow != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(50.dp),
                    color = badgeToShow.containerColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (badgeToShow.showWarningIcon) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = badgeToShow.color,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        Text(
                            text = badgeToShow.text,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeToShow.color,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Lightweight Canvas chart
            val trackColor = semantic.trackBackground
            val warnColor = semantic.heavy
            val surfaceColor = MaterialTheme.colorScheme.surface

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .semantics { contentDescription = "$chartCd: $title" }
            ) {
                val w = size.width
                val h = size.height
                val padTop = 8.dp.toPx()
                val padBottom = 8.dp.toPx()
                val plotH = (h - padTop - padBottom).coerceAtLeast(1f)
                val (yMin, yMax) = yBounds
                val span = (yMax - yMin).coerceAtLeast(0.5f)

                fun yFor(value: Float): Float {
                    val norm = ((value - yMin) / span).coerceIn(0f, 1f)
                    return padTop + plotH * (1f - norm)
                }

                // Subtle horizontal baseline grid (top, middle, bottom)
                for (i in 0..2) {
                    val y = padTop + plotH * (i / 2f)
                    drawLine(
                        color = trackColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Zero reference line when chart crosses negative and positive values
                if (yMin < 0f && yMax > 0f) {
                    val zeroY = yFor(0f)
                    drawLine(
                        color = accentColor.copy(alpha = 0.25f),
                        start = Offset(0f, zeroY),
                        end = Offset(w, zeroY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }

                // Warning threshold dashed line when inside visible range
                if (warningThreshold != null && warningThreshold in yMin..yMax) {
                    val warnY = yFor(warningThreshold)
                    drawLine(
                        color = warnColor.copy(alpha = 0.55f),
                        start = Offset(0f, warnY),
                        end = Offset(w, warnY),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }

                if (values.isEmpty()) return@Canvas

                if (values.size == 1) {
                    val y = yFor(values[0])
                    drawLine(
                        color = accentColor.copy(alpha = 0.4f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = dashEffect
                    )
                    val dotColor = if (warningThreshold != null && values[0] >= warningThreshold) {
                        warnColor
                    } else {
                        accentColor
                    }
                    drawCircle(color = dotColor, radius = 4.5.dp.toPx(), center = Offset(w, y))
                    return@Canvas
                }

                val stepX = w / (values.size - 1).toFloat()
                linePath.reset()
                fillPath.reset()

                values.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = yFor(v)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, h - padBottom)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, h - padBottom)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            accentColor.copy(alpha = 0.0f)
                        ),
                        startY = padTop,
                        endY = h - padBottom
                    )
                )

                drawPath(
                    path = linePath,
                    color = accentColor,
                    style = Stroke(
                        width = 2.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Highlight spike dots
                if (warningThreshold != null) {
                    values.forEachIndexed { idx, v ->
                        if (v >= warningThreshold && idx < values.lastIndex) {
                            drawCircle(
                                color = warnColor,
                                radius = 3.2.dp.toPx(),
                                center = Offset(idx * stepX, yFor(v))
                            )
                        }
                    }
                }

                // Latest value indicator dot
                val lastV = values.last()
                val lastOffset = Offset(w, yFor(lastV))
                val dotColor = if (warningThreshold != null && lastV >= warningThreshold) warnColor else accentColor
                drawCircle(color = surfaceColor, radius = 5.5.dp.toPx(), center = lastOffset)
                drawCircle(color = dotColor, radius = 3.8.dp.toPx(), center = lastOffset)
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (values.isEmpty() && !emptyHint.isNullOrBlank()) {
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (values.size < 2) {
                Text(
                    text = stringResource(R.string.monitor_chart_waiting),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ChartFooterStat(
                        label = stringResource(R.string.monitor_stat_min),
                        value = if (minVal != null) "${formatValue(minVal)}$unitSuffix" else "--"
                    )
                    ChartFooterStat(
                        label = stringResource(R.string.monitor_stat_max),
                        value = if (maxVal != null) "${formatValue(maxVal)}$unitSuffix" else "--"
                    )
                    ChartFooterStat(
                        label = stringResource(R.string.monitor_stat_now),
                        value = if (currentVal != null) "${formatValue(currentVal)}$unitSuffix" else "--",
                        highlight = true
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartFooterStat(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = JetBrainsMono,
                fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (highlight) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}
