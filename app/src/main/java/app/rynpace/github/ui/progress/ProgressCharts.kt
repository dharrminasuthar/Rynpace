package app.rynpace.github.ui.progress

import androidx.compose.foundation.layout.heightIn

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.compositeOver
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.res.stringResource
import app.rynpace.github.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** The same role labels both the series and its numeric value. */
internal fun ColorScheme.chartInk(candidate: Color, background: Color = surface): Color {
    val paper = background.compositeOver(surface)
    return if (ColorUtils.calculateContrast(candidate.compositeOver(paper).toArgb(), paper.toArgb()) >= 4.5) {
        candidate
    } else onSurface
}


internal enum class ChartGeometryMode {
    LINE,
    BAR
}

/**
 * Shared coordinate model used by chart Canvas marks, X-axis date labels, Y-axis scale ticks,
 * and tap hit-testing so labels align directly beneath their marks—including single-point charts.
 */
internal data class ChartCoordinateModel(
    val pointCount: Int,
    val mode: ChartGeometryMode,
    val minValue: Float,
    val maxValue: Float
) {
    val range: Float = (maxValue - minValue).coerceAtLeast(1f)

    fun normalizedX(index: Int): Float {
        if (pointCount <= 1) return 0.5f
        val clamped = index.coerceIn(0, pointCount - 1)
        return when (mode) {
            ChartGeometryMode.LINE -> clamped.toFloat() / (pointCount - 1).toFloat()
            ChartGeometryMode.BAR -> (clamped + 0.5f) / pointCount.toFloat()
        }
    }

    fun xPx(index: Int, plotLeftPx: Float, plotWidthPx: Float): Float =
        plotLeftPx + plotWidthPx * normalizedX(index)

    fun yPx(value: Float, plotTopPx: Float, plotHeightPx: Float): Float {
        val normY = ((value - minValue) / range).coerceIn(0f, 1f)
        return plotTopPx + plotHeightPx * (1f - normY)
    }

    fun nearestIndexForX(xPx: Float, plotLeftPx: Float, plotWidthPx: Float): Int {
        if (pointCount <= 1 || plotWidthPx <= 0f) return 0
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in 0 until pointCount) {
            val dist = abs(xPx - xPx(i, plotLeftPx, plotWidthPx))
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun visibleLabelIndices(maxLabels: Int = 5): List<Int> {
        if (pointCount <= 0) return emptyList()
        if (pointCount <= maxLabels) return (0 until pointCount).toList()
        val safeMax = maxLabels.coerceAtLeast(2)
        val step = (pointCount - 1).toFloat() / (safeMax - 1).toFloat()
        return (0 until safeMax).map { k ->
            (k * step).roundToInt().coerceIn(0, pointCount - 1)
        }.distinct()
    }

    fun yAxisTicks(): List<Float> = listOf(
        maxValue,
        minValue + range * 0.5f,
        minValue
    )
}

internal fun niceAxisStep(rawStep: Float): Float {
    val safe = rawStep.coerceAtLeast(1f)
    val exponent = floor(log10(safe.toDouble()))
    val magnitude = 10.0.pow(exponent)
    val normalized = safe / magnitude
    val factor = if (magnitude < 10.0) {
        when {
            normalized <= 1.0 -> 1.0
            normalized <= 2.0 -> 2.0
            normalized <= 5.0 -> 5.0
            else -> 10.0
        }
    } else {
        when {
            normalized <= 1.0 -> 1.0
            normalized <= 1.5 -> 1.5
            normalized <= 2.0 -> 2.0
            normalized <= 2.5 -> 2.5
            normalized <= 3.0 -> 3.0
            normalized <= 4.0 -> 4.0
            normalized <= 5.0 -> 5.0
            normalized <= 6.0 -> 6.0
            normalized <= 8.0 -> 8.0
            else -> 10.0
        }
    }
    return (factor * magnitude).toFloat()
}

internal fun niceChartCeiling(rawMax: Float): Float {
    val safeMax = rawMax.coerceAtLeast(2f)
    val halfStep = niceAxisStep(safeMax / 2f)
    return halfStep * 2f
}

internal fun niceChartBounds(rawMin: Float, rawMax: Float): Pair<Float, Float> {
    val safeMin = rawMin.coerceAtLeast(0f)
    val safeMax = rawMax.coerceAtLeast(safeMin + 2f)
    val halfStep = niceAxisStep((safeMax - safeMin) / 2f)
    val minTick = (floor((safeMin / halfStep).toDouble()) * halfStep).toFloat().coerceAtLeast(0f)
    var maxTick = (ceil((safeMax / halfStep).toDouble()) * halfStep).toFloat()
        .coerceAtLeast(minTick + halfStep * 2f)
    val stepCount = ((maxTick - minTick) / halfStep).roundToInt()
    if (stepCount % 2 != 0) {
        maxTick += halfStep
    }
    return minTick to maxTick
}

// Summary and point controls carry these values. Do not expose the same text
// again as separate visual axis labels and marks to accessibility services.
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun Modifier.chartDecoration(): Modifier = semantics { invisibleToUser() }

// Two sessions can have the same display date and even the same value. Keep
// identity tied to the stored record, and expose an ordinal for repeated dates.
private fun pointKeys(points: List<ChartPoint>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return points.map { point ->
        val position = (occurrences[point.recordKey] ?: 0) + 1
        occurrences[point.recordKey] = position
        "$position:${point.recordKey}"
    }
}

@Composable
private fun inspectionLabel(points: List<ChartPoint>, index: Int): String {
    val day = points[index].label
    val total = points.count { it.label == day }
    if (total == 1) return day
    val position = (0..index).count { points[it].label == day }
    return stringResource(R.string.chart_reading_on_date, day, position, total)
}

@Composable
private fun chartSummary(series: String, points: List<ChartPoint>, peak: String, latest: String, selected: String): String {
    val samples = points.filter { it.recorded }
    val trend = stringResource(when {
        samples.size < 2 -> R.string.chart_few
        samples.last().value > samples.first().value -> R.string.chart_rising
        samples.last().value < samples.first().value -> R.string.chart_falling
        else -> R.string.chart_flat
    })
    val period = stringResource(R.string.chart_period, points.first().label, points.last().label)
    return stringResource(R.string.chart_summary, series, period, trend, peak, latest, selected)
}

/** Missing days keep their position on the time axis but break the line. */
internal fun recordedRuns(points: List<ChartPoint>): List<IntRange> = buildList {
    var first = -1
    points.forEachIndexed { index, point ->
        if (point.recorded) {
            if (first < 0) first = index
        } else if (first >= 0) {
            add(first until index)
            first = -1
        }
    }
    if (first >= 0) add(first..points.lastIndex)
}

@Composable
fun StrengthLineChart(
    points: List<ChartPoint>,
    lineColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
    valueFormatter: (Float) -> String = { String.format(Locale.US, "%.1f", it) },
    seriesDescription: String = stringResource(R.string.chart_progress),
    peakTestTag: String = "strength_chart_peak_label",
    latestTestTag: String = "strength_chart_latest_label",
    targetLineValue: Float? = null,
    overlay: List<Float?> = emptyList(),
    onInspect: ((Int) -> Unit)? = null
) {
    if (points.isEmpty()) {
        Text(stringResource(R.string.chart_empty, seriesDescription), modifier = modifier)
        return
    }
    val runs = remember(points) { recordedRuns(points) }
    val recorded = points.filter { it.recorded }
    val maxPoint = recorded.maxOfOrNull { it.value }
    val minPoint = recorded.minOfOrNull { it.value }
    val hi = maxOf(maxPoint ?: 0f, targetLineValue ?: (maxPoint ?: 0f))
    val lo = minOf(minPoint ?: 0f, targetLineValue ?: (minPoint ?: 0f))
    val span = (hi - lo).coerceAtLeast(1.0f)
    val pad = maxOf(span * 0.25f, 0.8f)
    val rawMaxVal = (hi + pad).coerceAtLeast(2f)
    val rawMinVal = (lo - pad).coerceAtLeast(0f)
    val (minVal, maxVal) = remember(rawMinVal, rawMaxVal) { niceChartBounds(rawMinVal, rawMaxVal) }
    val coordModel = remember(points.size, minVal, maxVal) {
        ChartCoordinateModel(
            pointCount = points.size,
            mode = ChartGeometryMode.LINE,
            minValue = minVal,
            maxValue = maxVal.coerceAtLeast(minVal + 2f)
        )
    }

    val keys = remember(points) { pointKeys(points) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val safeSelectedIdx = keys.indexOf(selectedKey)
        .takeIf { it >= 0 } ?: points.lastIndex
    val paper = MaterialTheme.colorScheme.surface
    val comparisonInk = MaterialTheme.colorScheme.chartInk(MaterialTheme.colorScheme.tertiary)
    androidx.compose.runtime.LaunchedEffect(safeSelectedIdx, keys) { onInspect?.invoke(safeSelectedIdx) }
    val selectedPoint = points[safeSelectedIdx]
    val selectedDate = inspectionLabel(points, safeSelectedIdx)
    val missing = stringResource(R.string.chart_no_record)
    val peakText = stringResource(R.string.chart_peak, maxPoint?.let(valueFormatter) ?: missing)
    val latestLabel = if (points.last().recorded) valueFormatter(points.last().value) else missing
    val latestText = stringResource(R.string.chart_latest, latestLabel)
    val selectedLabel = if (selectedPoint.recorded) valueFormatter(selectedPoint.value) else missing
    val selectedText = stringResource(R.string.chart_selection, selectedDate, selectedLabel)
    val tagPrefix = peakTestTag.removeSuffix("_peak_label")
    val yAxisWidth = if (onInspect != null) 76.dp else 58.dp
    val summary = chartSummary(seriesDescription, points, peakText, latestText, selectedText)
    val plotPadX = 14.dp
    val density = LocalDensity.current
    val plotPadXPx = with(density) { plotPadX.toPx() }
    val ticks = remember(coordModel) { coordModel.yAxisTicks() }
    val visibleLabelIndices = remember(coordModel, density.fontScale) {
        coordModel.visibleLabelIndices(maxLabels = if (density.fontScale > 1.25f) 3 else 5)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) {
                contentDescription = summary
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = peakText,
                style = MaterialTheme.typography.labelSmall,
                color = lineColor,
                modifier = Modifier.testTag(peakTestTag).chartDecoration()
            )
            Text(
                text = latestText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(latestTestTag).chartDecoration()
            )
        }

        SelectedPointBanner(
            label = selectedDate,
            formattedValue = selectedLabel,
            accentColor = lineColor,
            testTag = "${tagPrefix}_selected_readout"
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            YAxisTickColumn(
                ticks = ticks,
                valueFormatter = valueFormatter,
                width = yAxisWidth,
                tagPrefix = tagPrefix
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(points, coordModel) {
                        detectTapGestures { offset ->
                            val chartW = (size.width - plotPadXPx * 2f).coerceAtLeast(1f)
                            val index = coordModel.nearestIndexForX(offset.x, plotPadXPx, chartW)
                            selectedKey = keys[index]
                        }
                    }
                    .drawWithCache {
                        val padX = plotPadX.toPx()
                        val padTop = 14.dp.toPx()
                        val padBottom = 14.dp.toPx()
                        val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                        val gridStrokePx = 1.dp.toPx()
                        val targetStrokePx = 2.dp.toPx()
                        val targetDash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))
                        val guideDash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        val lineStroke = Stroke(
                            width = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val areaBrush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.22f), lineColor.copy(alpha = 0.0f)),
                            startY = padTop,
                            endY = padTop + chartH
                        )
                        val coords = points.mapIndexed { idx, pt ->
                            Offset(
                                x = coordModel.xPx(idx, padX, chartW),
                                y = if (pt.recorded) coordModel.yPx(pt.value, padTop, chartH) else padTop
                            )
                        }
                        val cachedRuns = runs.mapNotNull { run ->
                            if (run.first == run.last) return@mapNotNull null
                            val segment = coords.subList(run.first, run.last + 1)
                            val areaPath = Path().apply {
                                moveTo(segment.first().x, padTop + chartH)
                                segment.forEach { lineTo(it.x, it.y) }
                                lineTo(segment.last().x, padTop + chartH)
                                close()
                            }
                            val strokePath = Path().apply {
                                moveTo(segment.first().x, segment.first().y)
                                for (i in 1..segment.lastIndex) lineTo(segment[i].x, segment[i].y)
                            }
                            areaPath to strokePath
                        }
                        val selectedHaloR = 11.dp.toPx()
                        val selectedOuterR = 7.dp.toPx()
                        val normalOuterR = minOf(5.5.dp.toPx(), chartW / points.size * 0.45f)
                        val selectedInnerR = 4.5.dp.toPx()
                        val normalInnerR = minOf(3.5.dp.toPx(), chartW / points.size * 0.35f)
                        val guideStrokePx = 1.5.dp.toPx()

                        onDrawBehind {
                            for (i in 0..2) {
                                val y = padTop + chartH * (i / 2f)
                                drawLine(
                                    color = gridColor,
                                    start = Offset(padX, y),
                                    end = Offset(size.width - padX, y),
                                    strokeWidth = gridStrokePx
                                )
                            }

                            if (targetLineValue != null) {
                                val y = coordModel.yPx(targetLineValue, padTop, chartH)
                                drawLine(
                                    lineColor,
                                    Offset(padX, y),
                                    Offset(size.width - padX, y),
                                    targetStrokePx,
                                    pathEffect = targetDash
                                )
                            }

                            cachedRuns.forEach { (areaPath, strokePath) ->
                                drawPath(path = areaPath, brush = areaBrush)
                                drawPath(path = strokePath, color = lineColor, style = lineStroke)
                            }

                            drawComparison(overlay, coordModel, comparisonInk, padX, padTop, chartW, chartH)
                            val activeCoord = coords[safeSelectedIdx]
                            drawLine(
                                color = lineColor.copy(alpha = 0.45f),
                                start = Offset(activeCoord.x, padTop),
                                end = Offset(activeCoord.x, padTop + chartH),
                                strokeWidth = guideStrokePx,
                                pathEffect = guideDash
                            )

                            coords.forEachIndexed { idx, c ->
                                if (!points[idx].recorded) return@forEachIndexed
                                val isSelected = idx == safeSelectedIdx
                                if (isSelected) {
                                    drawCircle(color = lineColor.copy(alpha = 0.24f), radius = selectedHaloR, center = c)
                                }
                                drawCircle(color = paper, radius = if (isSelected) selectedOuterR else normalOuterR, center = c)
                                drawCircle(color = lineColor, radius = if (isSelected) selectedInnerR else normalInnerR, center = c)
                            }
                        }
                    }
                    .testTag("${tagPrefix}_canvas")
            )
        }

        // X-Axis labels aligned directly under marks using the shared ChartCoordinateModel
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Spacer(Modifier.width(yAxisWidth))
            AlignedXAxisLabels(
                points = points,
                visibleIndices = visibleLabelIndices,
                coordModel = coordModel,
                plotPadX = plotPadX,
                selectedIndex = safeSelectedIdx,
                accentColor = lineColor,
                modifier = Modifier.weight(1f)
            )
        }

        // Accessible point selector strip sharing the exact same formatted values
        PointInspectionStrip(
            points = points,
            keys = keys,
            selectedIndex = safeSelectedIdx,
            valueFormatter = valueFormatter,
            tagPrefix = tagPrefix,
            onSelectIndex = { selectedKey = keys[it] }
        )
    }
}

@Composable
fun MetricBarChart(
    points: List<ChartPoint>,
    barColor: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
    targetLineValue: Float? = null,
    targetLineColor: Color = barColor,
    valueFormatter: ((Float) -> String)? = null,
    seriesDescription: String = stringResource(R.string.chart_bar),
    peakTestTag: String = "bar_chart_peak_label",
    latestTestTag: String = "bar_chart_latest_label",
    overlay: List<Float?> = emptyList(),
    onInspect: ((Int) -> Unit)? = null
) {
    if (points.isEmpty()) {
        Text(stringResource(R.string.chart_empty, seriesDescription), modifier = modifier)
        return
    }
    val formatter: (Float) -> String = valueFormatter ?: { String.format(Locale.US, "%.0f", it) }
    val peak = points.filter { it.recorded }.maxOfOrNull { it.value }
    val maxData = peak ?: 0f
    val missing = stringResource(R.string.chart_no_record)
    val latestLabel = if (points.last().recorded) formatter(points.last().value) else missing
    val peakLabel = peak?.let(formatter) ?: missing
    val peakText = stringResource(R.string.chart_peak, peakLabel)
    val latestText = stringResource(R.string.chart_latest, latestLabel)
    val ceiling = remember(maxData, targetLineValue) {
        niceChartCeiling(maxOf(maxData, targetLineValue ?: 0f, 10f) * 1.1f)
    }
    val coordModel = remember(points.size, ceiling) {
        ChartCoordinateModel(
            pointCount = points.size,
            mode = ChartGeometryMode.BAR,
            minValue = 0f,
            maxValue = ceiling
        )
    }

    val keys = remember(points) { pointKeys(points) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val safeSelectedIdx = keys.indexOf(selectedKey)
        .takeIf { it >= 0 } ?: points.lastIndex
    val paper = MaterialTheme.colorScheme.surface
    val comparisonInk = MaterialTheme.colorScheme.chartInk(MaterialTheme.colorScheme.tertiary)
    androidx.compose.runtime.LaunchedEffect(safeSelectedIdx, keys) { onInspect?.invoke(safeSelectedIdx) }
    val selectedPoint = points[safeSelectedIdx]
    val selectedDate = inspectionLabel(points, safeSelectedIdx)
    val tagPrefix = peakTestTag.removeSuffix("_peak_label")
    val yAxisWidth = if (onInspect != null) 76.dp else 58.dp
    val selectedLabel = if (selectedPoint.recorded) formatter(selectedPoint.value) else missing
    val summary = chartSummary(seriesDescription, points, peakText, latestText,
        stringResource(R.string.chart_selection, selectedDate, selectedLabel))
    val plotPadX = 8.dp
    val density = LocalDensity.current
    val plotPadXPx = with(density) { plotPadX.toPx() }
    val ticks = remember(coordModel) { coordModel.yAxisTicks() }
    val visibleLabelIndices = remember(coordModel, density.fontScale) {
        coordModel.visibleLabelIndices(maxLabels = if (density.fontScale > 1.25f) 3 else 5)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) {
                contentDescription = summary
            }
    ) {
        if (valueFormatter != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = peakText,
                    style = MaterialTheme.typography.labelSmall,
                    color = barColor,
                    modifier = Modifier.testTag(peakTestTag).chartDecoration()
                )
                Text(
                    text = latestText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag(latestTestTag).chartDecoration()
                )
            }
        }

        SelectedPointBanner(
            label = selectedDate,
            formattedValue = selectedLabel,
            accentColor = barColor,
            testTag = "${tagPrefix}_selected_readout"
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(164.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            YAxisTickColumn(
                ticks = ticks,
                valueFormatter = formatter,
                width = yAxisWidth,
                tagPrefix = tagPrefix
            )

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(points, coordModel) {
                        detectTapGestures { offset ->
                            val chartW = (size.width - plotPadXPx * 2f).coerceAtLeast(1f)
                            val index = coordModel.nearestIndexForX(offset.x, plotPadXPx, chartW)
                            selectedKey = keys[index]
                        }
                    }
                    .testTag("${tagPrefix}_canvas")
            ) {
                val padX = plotPadX.toPx()
                val padTop = 12.dp.toPx()
                val padBottom = 10.dp.toPx()
                val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                for (i in 0..2) {
                    val y = padTop + chartH * (i / 2f)
                    drawLine(
                        color = gridColor,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val slotW = chartW / points.size.coerceAtLeast(1)
                val barW = (slotW * 0.64f).coerceIn(0.6f, 32.dp.toPx())

                points.forEachIndexed { idx, pt ->
                    if (!pt.recorded) return@forEachIndexed
                    val ratio = (pt.value / ceiling).coerceIn(0f, 1f)
                    val barH = (chartH * ratio).coerceAtLeast(if (pt.value > 0f) 4.dp.toPx() else 0f)
                    val centerX = coordModel.xPx(idx, padX, chartW)
                    val left = centerX - barW / 2f
                    val top = padTop + chartH - barH
                    val isSelected = idx == safeSelectedIdx

                    val fill = when {
                        isSelected && pt.value > 0f -> barColor
                        pt.value > 0f -> barColor.copy(alpha = 0.88f)
                        isSelected -> gridColor
                        else -> gridColor.copy(alpha = 0.45f)
                    }

                    drawRoundRect(
                        color = fill,
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                    )
                    if (pt.value == 0f) drawCircle(barColor, 3.dp.toPx(), Offset(centerX, top))
                    if (isSelected && barH > 0f && barW > 3.dp.toPx()) {
                        drawRoundRect(
                            color = paper,
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                drawComparison(overlay, coordModel, comparisonInk, padX, padTop, chartW, chartH)
                if (targetLineValue != null && targetLineValue > 0f) {
                    val y = coordModel.yPx(targetLineValue, padTop, chartH)
                    // Separate the dashed target from bars even when both roles are close in hue.
                    drawLine(
                        color = paper,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 4.dp.toPx()
                    )
                    drawLine(
                        color = targetLineColor,
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                    )
                }
            }
        }

        // X-Axis labels aligned directly beneath each bar center
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Spacer(Modifier.width(yAxisWidth))
            AlignedXAxisLabels(
                points = points,
                visibleIndices = visibleLabelIndices,
                coordModel = coordModel,
                plotPadX = plotPadX,
                selectedIndex = safeSelectedIdx,
                accentColor = barColor,
                modifier = Modifier.weight(1f)
            )
        }

        PointInspectionStrip(
            points = points,
            keys = keys,
            selectedIndex = safeSelectedIdx,
            valueFormatter = formatter,
            tagPrefix = tagPrefix,
            onSelectIndex = { selectedKey = keys[it] }
        )
    }
}

@Composable
private fun YAxisTickColumn(
    ticks: List<Float>,
    valueFormatter: (Float) -> String,
    width: Dp,
    tagPrefix: String
) {
    Column(
        modifier = Modifier
            .width(width)
            .fillMaxHeight()
            .padding(top = 6.dp, bottom = 6.dp, end = 6.dp)
            .testTag("${tagPrefix}_y_axis"),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.End
    ) {
        ticks.forEachIndexed { idx, tickVal ->
            Text(
                text = valueFormatter(tickVal),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag("${tagPrefix}_y_tick_$idx").chartDecoration()
            )
        }
    }
}

@Composable
private fun AlignedXAxisLabels(
    points: List<ChartPoint>,
    visibleIndices: List<Int>,
    coordModel: ChartCoordinateModel,
    plotPadX: Dp,
    selectedIndex: Int,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val padXPx = with(density) { plotPadX.toPx() }
    val minGapPx = with(density) { 6.dp.roundToPx() }
    Layout(
        modifier = modifier.chartDecoration(),
        content = {
            visibleIndices.forEach { idx ->
                val isSelected = idx == selectedIndex
                Text(
                    text = points[idx].label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { measurables, constraints ->
        val maxLabelWidth = (constraints.maxWidth / visibleIndices.size.coerceAtLeast(1)).coerceAtLeast(32)
        val placeables = measurables.map {
            it.measure(constraints.copy(minWidth = 0, maxWidth = maxLabelWidth))
        }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val plotW = (constraints.maxWidth - padXPx * 2f).coerceAtLeast(1f)
        layout(constraints.maxWidth, height) {
            var lastPlacedRight = Int.MIN_VALUE
            placeables.forEachIndexed { i, placeable ->
                val dataIdx = visibleIndices[i]
                val centerX = coordModel.xPx(dataIdx, padXPx, plotW)
                val clampedX = (centerX - placeable.width / 2f)
                    .roundToInt()
                    .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                if (lastPlacedRight != Int.MIN_VALUE && clampedX < lastPlacedRight + minGapPx) {
                    return@forEachIndexed
                }
                // Canvas marks and touch coordinates use physical X in either layout direction.
                placeable.place(clampedX, 0)
                lastPlacedRight = clampedX + placeable.width
            }
        }
    }
}

@Composable
private fun SelectedPointBanner(
    label: String,
    formattedValue: String,
    accentColor: Color,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accentColor),
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .testTag(testTag).chartDecoration()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.chart_selected, label),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formattedValue,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accentColor
            )
        }
    }
}

@Composable
private fun PointInspectionStrip(
    points: List<ChartPoint>,
    keys: List<String>,
    selectedIndex: Int,
    valueFormatter: (Float) -> String,
    tagPrefix: String,
    onSelectIndex: (Int) -> Unit
) {
    Spacer(Modifier.height(6.dp))
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tagPrefix}_point_strip")
    ) {
        itemsIndexed(points, key = { idx, _ -> keys[idx] }) { idx, pt ->
            val date = inspectionLabel(points, idx)
            val formatted = if (pt.recorded) valueFormatter(pt.value) else stringResource(R.string.chart_no_record)
            val description = stringResource(R.string.chart_point_description, date, formatted)
            FilterChip(
                selected = idx == selectedIndex,
                onClick = { onSelectIndex(idx) },
                label = {
                    Text(
                        text = "$date · $formatted",
                        modifier = Modifier.clearAndSetSemantics { },
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = description
                    }
                    .testTag("${tagPrefix}_point_chip_$idx")
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawComparison(
    values: List<Float?>, axis: ChartCoordinateModel, color: Color,
    left: Float, top: Float, width: Float, height: Float
) {
    if (values.isEmpty()) return
    val known = values.filterNotNull()
    val low = known.minOrNull() ?: return
    val high = known.maxOrNull() ?: return
    var previous: Offset? = null
    values.forEachIndexed { index, value ->
        if (value == null) previous = null else {
            val fraction = if (low == high) 0.5f else (value - low) / (high - low)
            val xy = Offset(axis.xPx(index, left, width), top + height * (0.9f - 0.8f * fraction))
            previous?.let { drawLine(color, it, xy, 2.dp.toPx()) }
            drawCircle(color, 2.dp.toPx(), xy)
            previous = xy
        }
    }
}
