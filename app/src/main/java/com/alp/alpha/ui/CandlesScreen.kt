package com.alp.alpha.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.History
import com.alp.alpha.domain.CandleTrend
import com.alp.alpha.domain.Candles
import com.alp.alpha.domain.Fmt
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class CandleMode(val label: String, val defaultVisible: Int) {
    DAILY("Daily", 30),
    WEEKLY("Weekly", 16),
    MONTHLY("Monthly", 12),
}

/** One drawable item: a candle (weekly/monthly) or a bar with its 7-day MA (daily). */
data class ChartItem(
    val startDay: Long,
    val endDay: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val ma: Double? = null,
    val isBar: Boolean = false,
) {
    val trend: CandleTrend
        get() = when {
            close < open -> CandleTrend.FALLING
            close > open -> CandleTrend.RISING
            else -> CandleTrend.FLAT
        }
}

fun chartItems(h: History, mode: CandleMode): List<ChartItem> {
    val first = h.firstDataDay ?: return emptyList()
    val daily = h.spentByDay()
    return when (mode) {
        CandleMode.DAILY -> Candles.daily(daily, first, h.today).map { ChartItem(it.epochDay, it.epochDay, it.value, it.value, 0.0, it.value, it.ma7, isBar = true) }
        CandleMode.WEEKLY -> Candles.weekly(daily, first, h.today).map { ChartItem(it.startDay, it.endDay, it.open, it.high, it.low, it.close) }
        CandleMode.MONTHLY -> Candles.monthly(daily, first, h.today).map { ChartItem(it.startDay, it.endDay, it.open, it.high, it.low, it.close) }
    }
}

@Composable
fun CandlesRoute(vm: AppViewModel, twoPane: Boolean) {
    val history by vm.history.collectAsStateWithLifecycle()
    val h = history ?: return Loading()
    var mode by rememberSaveable { mutableStateOf(CandleMode.WEEKLY) }
    CandlesScreen(h, mode, { mode = it }, twoPane)
}

@Composable
fun CandlesScreen(h: History, mode: CandleMode, onMode: (CandleMode) -> Unit, twoPane: Boolean) {
    val items = remember(h, mode) { chartItems(h, mode) }
    val budget = h.currentBudget
    if (twoPane) {
        Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CandlesHeader(mode, onMode)
                Panel(Modifier.fillMaxWidth().weight(1f), padding = 10.dp) {
                    CandleChart(items, budget, mode, Modifier.fillMaxSize())
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CandleStats(items, mode, budget)
                CandleLegend(mode)
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CandlesHeader(mode, onMode)
            Panel(Modifier.fillMaxWidth(), padding = 10.dp) {
                CandleChart(items, budget, mode, Modifier.fillMaxWidth().height(340.dp))
            }
            CandleStats(items, mode, budget)
            CandleLegend(mode)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CandlesHeader(mode: CandleMode, onMode: (CandleMode) -> Unit) {
    Column {
        Text("Candles", style = MaterialTheme.typography.headlineSmall, color = AlphaColors.Text)
        Text("Daily consumption, charted like a ticker", style = Figures.small, color = AlphaColors.TextDim)
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.clip(RoundedCornerShape(12.dp)).background(AlphaColors.Surface).border(1.dp, AlphaColors.Outline, RoundedCornerShape(12.dp)).padding(3.dp),
        ) {
            CandleMode.entries.forEach { m ->
                val selected = m == mode
                Text(
                    m.label.uppercase(),
                    style = Figures.label,
                    color = if (selected) AlphaColors.Bg else AlphaColors.TextDim,
                    modifier = Modifier.clip(RoundedCornerShape(9.dp))
                        .background(if (selected) AlphaColors.Green else Color.Transparent)
                        .clickable { onMode(m) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private fun niceStep(raw: Double): Double {
    val steps = listOf(5.0, 10.0, 15.0, 30.0, 60.0, 90.0, 120.0, 180.0, 240.0, 360.0, 480.0, 720.0, 1440.0)
    return steps.firstOrNull { it >= raw } ?: (ceil(raw / 1440.0) * 1440.0)
}

private fun dateLabel(item: ChartItem, mode: CandleMode): String = when (mode) {
    CandleMode.MONTHLY -> Fmt.month(item.startDay).let { it.take(3) + " " + it.takeLast(2) }
    else -> Fmt.shortDay(item.startDay)
}

/**
 * TradingView-style chart drawn on a Canvas. Pinch to zoom, drag to pan, tap or long-press for
 * the crosshair (drag moves it while it's shown; tap again hides it).
 */
@Composable
fun CandleChart(items: List<ChartItem>, budget: Int, mode: CandleMode, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val n = items.size
    if (n == 0) {
        Box(modifier.height(200.dp), contentAlignment = Alignment.Center) {
            Text("No history yet — candles appear after your first synced day.", style = Figures.small, color = AlphaColors.TextDim)
        }
        return
    }
    val minVisible = minOf(5, n).toFloat()
    val maxVisible = maxOf(n, 5).toFloat()
    var visible by remember(mode, n) { mutableFloatStateOf(mode.defaultVisible.toFloat().coerceIn(minVisible, maxVisible)) }
    var endIndex by remember(mode, n) { mutableFloatStateOf(n - 1f) }
    var crosshair by remember(mode, n) { mutableStateOf<Float?>(null) }
    val axisStyle = Figures.tiny.copy(color = AlphaColors.TextFaint)
    val tipStyle = Figures.tiny.copy(color = AlphaColors.Text)

    fun clampEnd(e: Float, vis: Float): Float {
        val lo = minOf(vis - 1f, n - 1f)
        return e.coerceIn(lo, n - 1f)
    }

    Canvas(
        modifier
            .testTag("candle_chart")
            .pointerInput(mode, n) {
                detectTapGestures(
                    onTap = { pos -> crosshair = if (crosshair == null) pos.x else null },
                    onLongPress = { pos -> crosshair = pos.x },
                )
            }
            .pointerInput(mode, n) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val chartW = size.width - 48.dp.toPx()
                    val ch = crosshair
                    if (zoom != 1f) {
                        val oldSlot = chartW / visible
                        val start = endIndex - visible + 1f
                        val anchor = start + centroid.x / oldSlot
                        val newVisible = (visible / zoom).coerceIn(minVisible, maxVisible)
                        val newSlot = chartW / newVisible
                        val newStart = anchor - centroid.x / newSlot
                        visible = newVisible
                        endIndex = clampEnd(newStart + newVisible - 1f, newVisible)
                    } else if (ch != null) {
                        crosshair = (ch + pan.x).coerceIn(0f, chartW)
                    } else {
                        val slot = chartW / visible
                        endIndex = clampEnd(endIndex - pan.x / slot, visible)
                    }
                }
            },
    ) {
        val axisW = 48.dp.toPx()
        val chartW = size.width - axisW
        val top = 10.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        val chartH = bottom - top
        val slot = chartW / visible
        val start = endIndex - visible + 1f
        val iFrom = floor(start).toInt().coerceAtLeast(0)
        val iTo = ceil(endIndex).toInt().coerceAtMost(n - 1)
        val shown = if (iFrom <= iTo) items.subList(iFrom, iTo + 1) else emptyList()
        val rawMax = maxOf(shown.maxOfOrNull { maxOf(it.high, it.ma ?: 0.0) } ?: 0.0, budget.toDouble(), 10.0) * 1.12
        val step = niceStep(rawMax / 4.0)
        val yMax = ceil(rawMax / step) * step
        fun y(v: Double) = (bottom - (v / yMax) * chartH).toFloat()
        fun cx(i: Int) = (i - start + 0.5f) * slot

        // grid + axis labels
        var g = 0.0
        while (g <= yMax + 0.1) {
            val yy = y(g)
            drawLine(AlphaColors.Grid, Offset(0f, yy), Offset(chartW, yy), 1.dp.toPx())
            drawText(measurer, Fmt.minutes(g.roundToInt()), Offset(chartW + 6.dp.toPx(), yy - 7.dp.toPx()), style = axisStyle)
            g += step
        }

        clipRect(0f, 0f, chartW, size.height) {
            // budget line
            val by = y(budget.toDouble())
            drawLine(
                AlphaColors.Amber.copy(alpha = 0.8f),
                Offset(0f, by),
                Offset(chartW, by),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
            )
            val bodyW = (slot * 0.62f).coerceAtLeast(2f)
            for (i in iFrom..iTo) {
                val item = items[i]
                val x = cx(i)
                if (item.isBar) {
                    val color = if (item.close <= budget) AlphaColors.Green else AlphaColors.Red
                    val h = (bottom - y(item.close)).coerceAtLeast(1.dp.toPx())
                    drawRoundRect(color.copy(alpha = 0.85f), Offset(x - bodyW / 2f, bottom - h), Size(bodyW, h), CornerRadius(2.dp.toPx()))
                } else {
                    val color = when (item.trend) {
                        CandleTrend.FALLING -> AlphaColors.Green
                        CandleTrend.RISING -> AlphaColors.Red
                        CandleTrend.FLAT -> AlphaColors.TextDim
                    }
                    drawLine(color, Offset(x, y(item.high)), Offset(x, y(item.low)), 1.5.dp.toPx())
                    val yTop = y(maxOf(item.open, item.close))
                    val yBot = y(minOf(item.open, item.close))
                    val bh = (yBot - yTop).coerceAtLeast(1.5.dp.toPx())
                    drawRect(color, Offset(x - bodyW / 2f, yTop), Size(bodyW, bh))
                }
            }
            // 7-day moving average (daily view)
            if (mode == CandleMode.DAILY) {
                val path = Path()
                var started = false
                for (i in iFrom..iTo) {
                    val ma = items[i].ma ?: continue
                    if (!started) {
                        path.moveTo(cx(i), y(ma))
                        started = true
                    } else {
                        path.lineTo(cx(i), y(ma))
                    }
                }
                if (started) drawPath(path, AlphaColors.Indigo, style = Stroke(2.dp.toPx()))
            }
        }
        // budget tag on the axis
        val by = y(budget.toDouble())
        val tag = measurer.measure("BUDGET", Figures.tiny.copy(color = AlphaColors.Bg))
        drawRoundRect(AlphaColors.Amber, Offset(chartW + 2.dp.toPx(), by - tag.size.height / 2f - 2.dp.toPx()), Size(axisW - 2.dp.toPx(), tag.size.height + 4.dp.toPx()), CornerRadius(3.dp.toPx()))
        drawText(tag, topLeft = Offset(chartW + 5.dp.toPx(), by - tag.size.height / 2f))

        // date labels
        val labelEvery = maxOf(1, ceil(64.dp.toPx() / slot).toInt())
        for (i in iFrom..iTo) {
            if ((n - 1 - i) % labelEvery != 0) continue
            val text = dateLabel(items[i], mode)
            val lay = measurer.measure(text, axisStyle)
            val x = (cx(i) - lay.size.width / 2f).coerceIn(0f, chartW - lay.size.width)
            drawText(lay, topLeft = Offset(x, bottom + 5.dp.toPx()))
        }

        // crosshair + tooltip
        val ch = crosshair
        if (ch != null) {
            val idx = (start + ch / slot - 0.5f).roundToInt().coerceIn(iFrom, iTo)
            val item = items[idx]
            val x = cx(idx)
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            drawLine(AlphaColors.TextDim, Offset(x, top), Offset(x, bottom), 1.dp.toPx(), pathEffect = dash)
            drawLine(AlphaColors.TextDim, Offset(0f, y(item.close)), Offset(chartW, y(item.close)), 1.dp.toPx(), pathEffect = dash)
            val range = if (item.startDay == item.endDay) Fmt.day(item.startDay) else "${Fmt.shortDay(item.startDay)} – ${Fmt.shortDay(item.endDay)}"
            val lines = if (item.isBar) {
                listOfNotNull(
                    range,
                    "Spent ${Fmt.minutes(item.close.roundToInt())}",
                    item.ma?.let { "MA7   ${Fmt.minutes(it.roundToInt())}" },
                    "Alpha ${Fmt.signed(budget - item.close.roundToInt())}",
                )
            } else {
                listOf(
                    range,
                    "O ${Fmt.minutes(item.open.roundToInt())}  H ${Fmt.minutes(item.high.roundToInt())}",
                    "L ${Fmt.minutes(item.low.roundToInt())}  C ${Fmt.minutes(item.close.roundToInt())}",
                )
            }
            val lay = measurer.measure(lines.joinToString("\n"), tipStyle)
            val pad = 8.dp.toPx()
            val boxW = lay.size.width + pad * 2
            val boxH = lay.size.height + pad * 2
            val bx = if (x + 12.dp.toPx() + boxW < chartW) x + 12.dp.toPx() else (x - 12.dp.toPx() - boxW).coerceAtLeast(0f)
            drawRoundRect(AlphaColors.SurfaceHigh, Offset(bx, top), Size(boxW, boxH), CornerRadius(8.dp.toPx()))
            drawRoundRect(AlphaColors.Outline, Offset(bx, top), Size(boxW, boxH), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
            drawText(lay, topLeft = Offset(bx + pad, top + pad))
        }
    }
}

@Composable
private fun CandleStats(items: List<ChartItem>, mode: CandleMode, budget: Int) {
    val last = items.lastOrNull() ?: return
    Panel(Modifier.fillMaxWidth()) {
        if (mode == CandleMode.DAILY) {
            SectionLabel("Today")
            KeyValue("Spent", Fmt.minutes(last.close.roundToInt()))
            KeyValue("7-day moving average", last.ma?.let { Fmt.minutes(it.roundToInt()) } ?: "needs 7 days")
            KeyValue("Budget", Fmt.minutes(budget), AlphaColors.Amber)
        } else {
            val prev = items.getOrNull(items.size - 2)
            SectionLabel(if (mode == CandleMode.WEEKLY) "This week" else "This month")
            KeyValue("Open", Fmt.minutes(last.open.roundToInt()))
            KeyValue("High", Fmt.minutes(last.high.roundToInt()))
            KeyValue("Low", Fmt.minutes(last.low.roundToInt()))
            KeyValue(
                "Close",
                Fmt.minutes(last.close.roundToInt()),
                when (last.trend) {
                    CandleTrend.FALLING -> AlphaColors.Green
                    CandleTrend.RISING -> AlphaColors.Red
                    CandleTrend.FLAT -> AlphaColors.Text
                },
            )
            if (prev != null && prev.close > 0) {
                val change = (last.close - prev.close) / prev.close * 100.0
                KeyValue("Close vs previous", Fmt.pct(change), if (change <= 0) AlphaColors.Green else AlphaColors.Red)
            }
        }
    }
}

@Composable
private fun CandleLegend(mode: CandleMode) {
    Panel(Modifier.fillMaxWidth()) {
        SectionLabel("How to read it")
        Spacer(Modifier.height(8.dp))
        if (mode == CandleMode.DAILY) {
            LegendRow(AlphaColors.Green, "Bar at or under budget")
            LegendRow(AlphaColors.Red, "Bar over budget")
            LegendRow(AlphaColors.Indigo, "7-day moving average")
        } else {
            LegendRow(AlphaColors.Green, "Green: screen time FELL over the period (close < open) — you're short your screen time")
            LegendRow(AlphaColors.Red, "Red: screen time ROSE (close > open)")
            Text(
                "Open = first day, close = last day, wicks = highest and lowest day.",
                style = MaterialTheme.typography.bodySmall,
                color = AlphaColors.TextDim,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        LegendRow(AlphaColors.Amber, "Dashed line: today's budget")
        Text("Pinch to zoom · drag to pan · tap for crosshair", style = Figures.tiny, color = AlphaColors.TextFaint, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun LegendRow(color: Color, text: String) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 5.dp).size(width = 10.dp, height = 10.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AlphaColors.Text)
    }
}
