package com.example.fishid.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.fishid.ui.theme.NilaBluePrimary
import com.example.fishid.ui.theme.NilaGreenSecondary

private val BAR_CORNER_RADIUS = CornerRadius(12f, 12f)
private val LINE_GRID_COLOR = Color(0xFFE2E8F0)

@Immutable
data class BarDatum(
    val label: String,
    val value: Double,
    val formattedValue: String,
    val color: Color = NilaBluePrimary
)

@Immutable
data class GroupedBarDatum(
    val label: String,
    val primaryLabel: String,
    val primaryValue: Double,
    val primaryFormatted: String,
    val primaryColor: Color = NilaGreenSecondary,
    val secondaryLabel: String,
    val secondaryValue: Double,
    val secondaryFormatted: String,
    val secondaryColor: Color = NilaBluePrimary,
    val summaryText: String
)

@Immutable
data class LineDatum(
    val label: String,
    val value: Double
)

@Composable
fun NilaBarChartCard(
    title: String,
    subtitle: String,
    items: List<BarDatum>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            val hasData = remember(items) { items.isNotEmpty() && items.any { it.value > 0.0 } }
            if (!hasData) {
                Text(
                    text = "Belum ada data untuk ditampilkan pada grafik.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxVal = remember(items) { (items.maxOfOrNull { it.value } ?: 1.0).coerceAtLeast(1.0) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items.forEach { datum ->
                        key(datum.label) {
                            val ratio = if (datum.value <= 0.0) 0f else (datum.value / maxVal).toFloat().coerceIn(0.03f, 1f)
                            val trackColor = remember(datum.color) { datum.color.copy(alpha = 0.12f) }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = datum.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = datum.formattedValue,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = datum.color
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                ) {
                                    drawRoundRect(
                                        color = trackColor,
                                        size = size,
                                        cornerRadius = BAR_CORNER_RADIUS
                                    )
                                    drawRoundRect(
                                        color = datum.color,
                                        size = Size(size.width * ratio, size.height),
                                        cornerRadius = BAR_CORNER_RADIUS
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NilaComparisonBarChartCard(
    title: String,
    subtitle: String,
    primaryLegend: String,
    secondaryLegend: String,
    items: List<GroupedBarDatum>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))

            val hasData = remember(items) {
                items.isNotEmpty() && items.any { it.primaryValue > 0.0 || it.secondaryValue > 0.0 }
            }
            if (!hasData) {
                Text(
                    text = "Belum ada data untuk ditampilkan pada grafik.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(NilaGreenSecondary))
                        Text(primaryLegend, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(NilaBluePrimary))
                        Text(secondaryLegend, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                val maxVal = remember(items) {
                    items.maxOf { maxOf(it.primaryValue, it.secondaryValue) }.coerceAtLeast(1.0)
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items.forEach { datum ->
                        key(datum.label) {
                            val pRatio = if (datum.primaryValue <= 0.0) 0f else (datum.primaryValue / maxVal).toFloat().coerceIn(0.03f, 1f)
                            val sRatio = if (datum.secondaryValue <= 0.0) 0f else (datum.secondaryValue / maxVal).toFloat().coerceIn(0.03f, 1f)
                            val primaryTrackColor = remember(datum.primaryColor) { datum.primaryColor.copy(alpha = 0.12f) }
                            val secondaryTrackColor = remember(datum.secondaryColor) { datum.secondaryColor.copy(alpha = 0.12f) }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = datum.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${datum.primaryLabel}: ${datum.primaryFormatted}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = datum.primaryColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${datum.secondaryLabel}: ${datum.secondaryFormatted}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = datum.secondaryColor,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                ) {
                                    drawRoundRect(
                                        color = primaryTrackColor,
                                        size = size,
                                        cornerRadius = BAR_CORNER_RADIUS
                                    )
                                    if (pRatio > 0f) {
                                        drawRoundRect(
                                            color = datum.primaryColor,
                                            size = Size(size.width * pRatio, size.height),
                                            cornerRadius = BAR_CORNER_RADIUS
                                        )
                                    }
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                ) {
                                    drawRoundRect(
                                        color = secondaryTrackColor,
                                        size = size,
                                        cornerRadius = BAR_CORNER_RADIUS
                                    )
                                    if (sRatio > 0f) {
                                        drawRoundRect(
                                            color = datum.secondaryColor,
                                            size = Size(size.width * sRatio, size.height),
                                            cornerRadius = BAR_CORNER_RADIUS
                                        )
                                    }
                                }
                                Text(
                                    text = datum.summaryText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NilaLineChartCard(
    title: String,
    subtitle: String,
    points: List<LineDatum>,
    unitSuffix: String = "g",
    lineColor: Color = NilaGreenSecondary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (points.isEmpty()) {
                Text(
                    text = "Belum ada data grafik untuk ditampilkan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val (minVal, maxVal, range) = remember(points) {
                    val minV = points.minOf { it.value }
                    val maxV = points.maxOf { it.value }
                    val r = (maxV - minV).takeIf { it > 0.0 } ?: 1.0
                    Triple(minV, maxV, r)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Min: ${formatNumber(minVal)} $unitSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Maks: ${formatNumber(maxVal)} $unitSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = lineColor
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))

                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .drawWithCache {
                            val padX = 18f
                            val padY = 18f
                            val chartW = (size.width - padX * 2).coerceAtLeast(1f)
                            val chartH = (size.height - padY * 2).coerceAtLeast(1f)

                            val coords = points.mapIndexed { idx, pt ->
                                val x = if (points.size == 1) {
                                    padX + chartW / 2f
                                } else {
                                    padX + (chartW * idx / (points.size - 1).toFloat())
                                }
                                val normY = ((pt.value - minVal) / range).toFloat()
                                val y = padY + chartH * (1f - normY)
                                Offset(x, y)
                            }

                            val fillPath = if (coords.size > 1) {
                                Path().apply {
                                    moveTo(coords.first().x, padY + chartH)
                                    coords.forEach { lineTo(it.x, it.y) }
                                    lineTo(coords.last().x, padY + chartH)
                                    close()
                                }
                            } else {
                                null
                            }

                            val linePath = if (coords.size > 1) {
                                Path().apply {
                                    moveTo(coords.first().x, coords.first().y)
                                    coords.drop(1).forEach { lineTo(it.x, it.y) }
                                }
                            } else {
                                null
                            }

                            val fillBrush = Brush.verticalGradient(
                                colors = listOf(lineColor.copy(alpha = 0.2f), Color.Transparent)
                            )
                            val lineStroke = Stroke(width = 6f, cap = StrokeCap.Round)

                            onDrawBehind {
                                for (i in 0..3) {
                                    val y = padY + (chartH / 3f) * i
                                    drawLine(
                                        color = LINE_GRID_COLOR,
                                        start = Offset(padX, y),
                                        end = Offset(size.width - padX, y),
                                        strokeWidth = 2f
                                    )
                                }
                                if (fillPath != null && linePath != null) {
                                    drawPath(path = fillPath, brush = fillBrush)
                                    drawPath(path = linePath, color = lineColor, style = lineStroke)
                                }
                                coords.forEach { pt ->
                                    drawCircle(color = Color.White, radius = 9f, center = pt)
                                    drawCircle(color = NilaBluePrimary, radius = 6f, center = pt)
                                }
                            }
                        }
                )

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = points.first().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (points.size > 2) {
                        Text(
                            text = "${points.size} titik data",
                            style = MaterialTheme.typography.labelSmall,
                            color = NilaBluePrimary
                        )
                    }
                    Text(
                        text = points.last().label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}
