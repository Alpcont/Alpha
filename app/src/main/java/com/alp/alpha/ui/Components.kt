package com.alp.alpha.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alp.alpha.data.AppIcons
import com.alp.alpha.data.HourBar
import com.alp.alpha.domain.Fmt
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures
import com.alp.alpha.ui.theme.budgetColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val PanelShape = RoundedCornerShape(18.dp)

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .clip(PanelShape)
            .background(AlphaColors.Surface)
            .border(1.dp, AlphaColors.Outline, PanelShape)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = AlphaColors.TextDim) {
    Text(text.uppercase(), style = Figures.label, color = color, modifier = modifier)
}

/** Value that ticks up from 0 the first time it's shown, then animates between updates. */
@Composable
fun rememberCountUp(target: Int, durationMs: Int = 900): Int {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(target.toFloat(), tween(durationMs, easing = FastOutSlowInEasing)) }
    return anim.value.roundToInt()
}

@Composable
fun CountUpText(value: Int, format: (Int) -> String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val shown = rememberCountUp(value)
    Text(format(shown), style = style, color = color, modifier = modifier, maxLines = 1)
}

/** Today's consumption vs budget. Fills on first show; goes amber at 80 % and red (with an overflow lap) past 100 %. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    stroke: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(progress) { anim.animateTo(progress.coerceIn(0f, 2f), tween(1100, easing = FastOutSlowInEasing)) }
    val color = budgetColor(progress)
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = stroke.toPx()
            val d = size.minDimension - sw
            val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
            val arcSize = Size(d, d)
            drawArc(AlphaColors.Outline, 0f, 360f, false, topLeft, arcSize, style = Stroke(sw))
            // 50 % and 80 % margin-call ticks
            for (p in listOf(0.5f, 0.8f)) {
                val a = Math.toRadians((-90.0 + 360.0 * p))
                val r = d / 2f
                val c = Offset(size.width / 2f, size.height / 2f)
                val inner = r - sw * 0.9f
                val outer = r + sw * 0.9f
                drawLine(
                    AlphaColors.TextFaint,
                    Offset(c.x + (inner * cos(a)).toFloat(), c.y + (inner * sin(a)).toFloat()),
                    Offset(c.x + (outer * cos(a)).toFloat(), c.y + (outer * sin(a)).toFloat()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
            val v = anim.value
            if (v > 0f) drawArc(color, -90f, 360f * v.coerceAtMost(1f), false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
            if (v > 1f) {
                drawArc(AlphaColors.RedDeep, -90f, 360f * (v - 1f), false, topLeft, arcSize, style = Stroke(sw * 0.55f, cap = StrokeCap.Round))
            }
        }
        content()
    }
}

@Composable
fun StatusChip(afterHours: Boolean, modifier: Modifier = Modifier) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val a by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val color = if (afterHours) AlphaColors.Indigo else AlphaColors.Green
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color.copy(alpha = a)))
        Spacer(Modifier.width(7.dp))
        Text(if (afterHours) "AFTER-HOURS" else "MARKET OPEN", style = Figures.label, color = color)
    }
}

/** ▲/▼ change vs average. For spending, up is bad (red) and down is good (green). */
@Composable
fun ChangeBadge(pct: Double?, modifier: Modifier = Modifier) {
    val (text, color) = when {
        pct == null -> "NEW" to AlphaColors.Indigo
        pct >= 0.5 -> "▲ ${Fmt.pct(pct)}" to AlphaColors.Red
        pct <= -0.5 -> "▼ ${Fmt.pct(pct)}" to AlphaColors.Green
        else -> "— 0%" to AlphaColors.TextDim
    }
    Text(text, style = Figures.small, color = color, modifier = modifier, maxLines = 1)
}

@Composable
fun TickerItem(label: String, value: String, modifier: Modifier = Modifier, color: Color = AlphaColors.Text, onClick: (() -> Unit)? = null) {
    Column(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AlphaColors.SurfaceHigh)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(label.uppercase(), style = Figures.label, color = AlphaColors.TextDim, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(value, style = Figures.medium, color = color, maxLines = 1)
    }
}

@Composable
fun AppIcon(packageName: String, label: String, size: Dp = 30.dp) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { size.roundToPx() }
    var bitmap by remember(packageName) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(packageName, px) {
        bitmap = withContext(Dispatchers.IO) { AppIcons.load(context, packageName, px) }
    }
    val shape = RoundedCornerShape(size * 0.28f)
    val b = bitmap
    if (b != null) {
        Image(b, contentDescription = null, modifier = Modifier.size(size).clip(shape))
    } else {
        Box(Modifier.size(size).clip(shape).background(AlphaColors.SurfaceHigh), contentAlignment = Alignment.Center) {
            Text(label.take(1).uppercase(), style = Figures.small, color = AlphaColors.TextDim)
        }
    }
}

/** Today's hourly bars: spending (red) stacked under investing (green), after-hours shaded. */
@Composable
fun HourlyChart(bars: List<HourBar>, currentHour: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = Figures.tiny.copy(color = AlphaColors.TextFaint)
    Canvas(modifier.fillMaxWidth().height(140.dp)) {
        val labelH = 18.dp.toPx()
        val chartH = size.height - labelH
        val maxV = maxOf(bars.maxOfOrNull { it.spendingMin + it.investingMin } ?: 0f, 15f)
        val slot = size.width / 24f
        val barW = slot * 0.6f
        bars.forEach { b ->
            val x = slot * b.hour
            if (b.afterHours) drawRect(AlphaColors.Shade, Offset(x, 0f), Size(slot, chartH))
        }
        drawLine(AlphaColors.Outline, Offset(0f, chartH), Offset(size.width, chartH), 1.dp.toPx())
        bars.forEach { b ->
            val x = slot * b.hour + (slot - barW) / 2f
            val spendH = chartH * (b.spendingMin / maxV)
            val investH = chartH * (b.investingMin / maxV)
            if (spendH > 0.5f) {
                drawRoundRect(AlphaColors.Spending, Offset(x, chartH - spendH), Size(barW, spendH), CornerRadius(2.dp.toPx()))
            }
            if (investH > 0.5f) {
                drawRoundRect(AlphaColors.Investing, Offset(x, chartH - spendH - investH), Size(barW, investH), CornerRadius(2.dp.toPx()))
            }
            if (b.hour == currentHour) {
                drawCircle(AlphaColors.Text, 2.dp.toPx(), Offset(slot * b.hour + slot / 2f, chartH + 4.dp.toPx()))
            }
        }
        for (h in listOf(0, 6, 12, 18)) {
            val text = Fmt.hm(h * 60).take(2)
            drawText(measurer, text, Offset(slot * h + 1.dp.toPx(), chartH + 6.dp.toPx()), style = labelStyle)
        }
    }
}

/** Minimal line chart with a soft fill, used for Time Capital. */
@Composable
fun LineChart(values: List<Double>, modifier: Modifier = Modifier, color: Color = AlphaColors.Green) {
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        if (values.size < 2) {
            drawLine(AlphaColors.Outline, Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1.dp.toPx())
            return@Canvas
        }
        val max = maxOf(values.max(), 1.0)
        val stepX = size.width / (values.size - 1)
        val pts = values.mapIndexed { i, v -> Offset(i * stepX, (size.height - 4.dp.toPx()) * (1f - (v / max).toFloat()) + 2.dp.toPx()) }
        val line = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 3.5.dp.toPx(), pts.last())
    }
}

/** Tasteful milestone celebration: expanding rings and a few rising sparks, then fades out. */
@Composable
fun Celebration(title: String, subtitle: String, onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(2600, easing = LinearEasing))
        delay(300)
        onDone()
    }
    val p = t.value
    val fade = if (p < 0.8f) 1f else (1f - (p - 0.8f) / 0.2f)
    Box(
        Modifier.fillMaxSize().background(AlphaColors.Bg.copy(alpha = 0.82f * fade)).clickable(onClick = onDone),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            for (i in 0 until 3) {
                val q = ((p - i * 0.12f) / 0.7f).coerceIn(0f, 1f)
                if (q > 0f) {
                    drawCircle(
                        AlphaColors.Green.copy(alpha = (1f - q) * 0.6f * fade),
                        radius = 40.dp.toPx() + q * size.minDimension * 0.45f,
                        center = c,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            for (i in 0 until 14) {
                val angle = i * (360f / 14f) + 8f
                val rad = Math.toRadians(angle.toDouble())
                val dist = 60.dp.toPx() + p * size.minDimension * 0.32f
                val pos = Offset(c.x + (dist * cos(rad)).toFloat(), c.y + (dist * sin(rad)).toFloat() - p * 40.dp.toPx())
                drawCircle(if (i % 3 == 0) AlphaColors.Amber else AlphaColors.Green, 2.5.dp.toPx() * (1f - p * 0.6f), pos, alpha = fade)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("MILESTONE", style = Figures.label, color = AlphaColors.Green.copy(alpha = fade))
            Spacer(Modifier.height(8.dp))
            Text(title, style = Figures.large, color = AlphaColors.Text.copy(alpha = fade), textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = Figures.small, color = AlphaColors.TextDim.copy(alpha = fade), textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun KeyValue(label: String, value: String, valueColor: Color = AlphaColors.Text, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Figures.small, color = AlphaColors.TextDim, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(12.dp))
        Text(value, style = Figures.small, color = valueColor, maxLines = 1)
    }
}
