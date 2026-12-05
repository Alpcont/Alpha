package com.alp.alpha.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.alp.alpha.AlphaApp
import com.alp.alpha.data.Dashboard
import com.alp.alpha.data.Device
import com.alp.alpha.domain.Fmt
import com.alp.alpha.ui.MainActivity
import com.alp.alpha.ui.theme.AlphaColors
import kotlin.math.min

/** What a widget shows. Plain data so the snapshot logic stays testable. */
data class WidgetData(
    val ready: Boolean,
    val alpha: Int = 0,
    val progress: Float = 0f,
    val streak: Int = 0,
    val topApp: String? = null,
    val topAppMin: Int = 0,
    val oppLine: String = "",
) {
    companion object {
        fun from(d: Dashboard?, onboarded: Boolean, label: (String) -> String): WidgetData {
            if (d == null || !onboarded) return WidgetData(ready = false)
            val top = d.movers.maxByOrNull { it.todayMin }
            return WidgetData(
                ready = true,
                alpha = d.alpha,
                progress = d.progress,
                streak = d.streak,
                topApp = top?.let { label(it.packageName) },
                topAppMin = top?.todayMin ?: 0,
                oppLine = d.oppLine,
            )
        }
    }
}

object Widgets {

    /** Redraws every Alpha widget. Called after each sync and whenever the app is opened. */
    suspend fun refresh(context: Context) {
        try {
            SmallWidget().updateAll(context)
            MediumWidget().updateAll(context)
        } catch (e: Exception) {
            Log.w("Alpha", "widget refresh failed", e)
        }
    }

    internal suspend fun load(context: Context): WidgetData = try {
        val repo = AlphaApp.from(context).repo
        val s = repo.settings.current()
        WidgetData.from(if (s.onboardingDone) repo.dashboardOnce() else null, s.onboardingDone) { Device.labelFor(context, it) }
    } catch (e: Exception) {
        Log.w("Alpha", "widget data failed", e)
        WidgetData(ready = false)
    }

    /** The budget ring drawn into a bitmap (widgets can't draw arcs themselves). */
    internal fun ring(context: Context, sizeDp: Int, progress: Float): Bitmap {
        val px = (sizeDp * context.resources.displayMetrics.density).toInt().coerceIn(48, 400)
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = px * 0.12f
        val rect = RectF(stroke / 2, stroke / 2, px - stroke / 2, px - stroke / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        paint.color = AlphaColors.TRACK_ARGB
        c.drawArc(rect, 0f, 360f, false, paint)
        paint.color = when {
            progress >= 1f -> AlphaColors.RED_ARGB
            progress >= 0.8f -> AlphaColors.AMBER_ARGB
            else -> AlphaColors.GREEN_ARGB
        }
        val sweep = 360f * min(progress.coerceAtLeast(0f), 1f)
        if (sweep > 0.5f) c.drawArc(rect, -90f, sweep, false, paint)
        return bmp
    }
}

private val bg = ColorProvider(AlphaColors.Bg)
private val text = ColorProvider(AlphaColors.Text)
private val dim = ColorProvider(AlphaColors.TextDim)

private fun alphaColor(alpha: Int) = ColorProvider(if (alpha >= 0) AlphaColors.Green else AlphaColors.Red)

private fun mono(size: Int, color: ColorProvider, bold: Boolean = false) =
    TextStyle(color = color, fontSize = size.sp, fontFamily = FontFamily.Monospace, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)

private val openApp get() = actionStartActivity<MainActivity>()

@Composable
private fun SetupHint() {
    Box(GlanceModifier.fillMaxSize().background(bg).cornerRadius(18.dp).clickable(openApp).padding(10.dp), contentAlignment = Alignment.Center) {
        Text("Open Alpha to set up", style = mono(12, dim))
    }
}

class SmallWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = Widgets.load(context)
        val ring = if (data.ready) Widgets.ring(context, 34, data.progress) else null
        provideContent {
            if (!data.ready || ring == null) {
                SetupHint()
            } else {
                Row(
                    GlanceModifier.fillMaxSize().background(bg).cornerRadius(18.dp).clickable(openApp).padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(ImageProvider(ring), contentDescription = "Budget used", modifier = GlanceModifier.size(34.dp))
                    Spacer(GlanceModifier.width(10.dp))
                    Column {
                        Text("ALPHA", style = mono(9, dim))
                        Text(Fmt.signed(data.alpha), style = mono(18, alphaColor(data.alpha), bold = true), maxLines = 1)
                    }
                }
            }
        }
    }
}

class MediumWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = Widgets.load(context)
        val ring = if (data.ready) Widgets.ring(context, 64, data.progress) else null
        provideContent {
            if (!data.ready || ring == null) {
                SetupHint()
            } else {
                Row(
                    GlanceModifier.fillMaxSize().background(bg).cornerRadius(22.dp).clickable(openApp).padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(ImageProvider(ring), contentDescription = "Budget used", modifier = GlanceModifier.size(64.dp))
                    Spacer(GlanceModifier.width(16.dp))
                    Column {
                        Text("ALPHA TODAY", style = mono(10, dim))
                        Text(Fmt.signed(data.alpha), style = mono(26, alphaColor(data.alpha), bold = true), maxLines = 1)
                        Spacer(GlanceModifier.height(4.dp))
                        Text(
                            "Streak ${data.streak}d" + (data.topApp?.let { " · $it ${Fmt.minutes(data.topAppMin)}" } ?: ""),
                            style = mono(11, text),
                            maxLines = 1,
                        )
                        if (data.oppLine.isNotBlank()) Text(data.oppLine, style = mono(10, dim), maxLines = 2)
                    }
                }
            }
        }
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallWidget()
}

class MediumWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediumWidget()
}
