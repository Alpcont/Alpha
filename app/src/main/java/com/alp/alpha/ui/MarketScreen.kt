package com.alp.alpha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.Dashboard
import com.alp.alpha.data.Device
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.OpportunityCost
import com.alp.alpha.domain.TimeCapital
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MarketRoute(vm: AppViewModel, twoPane: Boolean) {
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val perms by vm.permissions.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showCapital by rememberSaveable { mutableStateOf(false) }
    val d = dashboard ?: return Loading()
    Box(Modifier.fillMaxSize()) {
        MarketScreen(
            d = d,
            usageAccess = perms.usage,
            twoPane = twoPane,
            onFixUsage = { Device.launch(context, Device.usageAccessIntent(context), Device.usageAccessFallbackIntent()) },
            onOpenCapital = { showCapital = true },
        )
        val milestone = TimeCapital.newMilestone(d.capitalBalance, d.lastMilestone)
        if (milestone != null) {
            Celebration(
                title = "${TimeCapital.milestoneLabel(milestone)} of Time Capital",
                subtitle = "Small deposits, compounded.",
                onDone = { vm.ackMilestone(milestone) },
            )
        }
    }
    if (showCapital) TimeCapitalSheet(d, onDismiss = { showCapital = false })
}

@Composable
fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("LOADING MARKET DATA…", style = Figures.label, color = AlphaColors.TextFaint)
    }
}

@Composable
fun MarketScreen(d: Dashboard, usageAccess: Boolean, twoPane: Boolean, onFixUsage: () -> Unit, onOpenCapital: () -> Unit) {
    val now = Instant.ofEpochMilli(d.now).atZone(ZoneId.systemDefault())
    if (twoPane) {
        Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MarketHeader(d, now.hour * 60 + now.minute)
                if (!usageAccess) UsageBanner(onFixUsage)
                HeroPanel(d)
                Tickers(d, onOpenCapital)
                OppCostPanel(d)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                MoversPanel(d)
                HourlyPanel(d, now.hour)
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MarketHeader(d, now.hour * 60 + now.minute)
            if (!usageAccess) UsageBanner(onFixUsage)
            HeroPanel(d)
            Tickers(d, onOpenCapital)
            OppCostPanel(d)
            MoversPanel(d)
            HourlyPanel(d, now.hour)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun MarketHeader(d: Dashboard, minuteOfDay: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Alpha", style = MaterialTheme.typography.headlineSmall, color = AlphaColors.Text)
            Text("${Fmt.day(d.today)} · ${Fmt.hm(minuteOfDay)}", style = Figures.small, color = AlphaColors.TextDim)
        }
        StatusChip(d.isAfterHours)
    }
}

@Composable
private fun UsageBanner(onFix: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AlphaColors.Red.copy(alpha = 0.08f))
            .border(1.dp, AlphaColors.Red.copy(alpha = 0.4f), RoundedCornerShape(14.dp)).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Usage access is off — Alpha can't see your apps.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.Text, modifier = Modifier.weight(1f))
        TextButton(onClick = onFix) { Text("FIX", style = Figures.label, color = AlphaColors.Red) }
    }
}

@Composable
private fun HeroPanel(d: Dashboard) {
    Panel(Modifier.fillMaxWidth().testTag("hero"), padding = 20.dp) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            ProgressRing(d.progress, Modifier.size(212.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SectionLabel("Spent today")
                    Spacer(Modifier.height(2.dp))
                    CountUpText(d.spentMin, { Fmt.minutes(it) }, Figures.hero, AlphaColors.Text)
                    Text("of ${Fmt.minutes(d.budget)} budget", style = Figures.small, color = AlphaColors.TextDim)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Alpha today")
                CountUpText(d.alpha, { Fmt.signed(it) }, Figures.large, if (d.alpha >= 0) AlphaColors.Green else AlphaColors.Red, Modifier.testTag("alpha"))
            }
            Column(horizontalAlignment = Alignment.End) {
                SectionLabel("After-hours", color = AlphaColors.Indigo)
                Text(Fmt.minutes(d.afterHoursMin), style = Figures.large, color = if (d.afterHoursMin > 0) AlphaColors.Indigo else AlphaColors.TextDim)
            }
        }
    }
}

@Composable
private fun Tickers(d: Dashboard, onOpenCapital: () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TickerItem("Time capital ›", Fmt.minutes(d.capitalBalance.roundToInt()), color = AlphaColors.Green, onClick = onOpenCapital)
        TickerItem("Streak", "${d.streak}d", color = if (d.streak > 0) AlphaColors.Text else AlphaColors.TextDim)
        TickerItem("Week alpha", Fmt.signed(d.weekToDateAlpha), color = if (d.weekToDateAlpha >= 0) AlphaColors.Green else AlphaColors.Red)
        TickerItem("Invested", Fmt.minutes(d.investedMin), color = AlphaColors.Green)
        TickerItem("Opens avoided", "${d.avoidedToday}", color = if (d.avoidedToday > 0) AlphaColors.Green else AlphaColors.TextDim)
    }
}

@Composable
private fun OppCostPanel(d: Dashboard) {
    Panel(Modifier.fillMaxWidth()) {
        SectionLabel("Opportunity cost")
        Spacer(Modifier.height(4.dp))
        Text(
            if (d.spentMin == 0) "Nothing spent yet — every minute is still yours." else "${Fmt.minutes(d.spentMin)} of spending today could have been",
            style = MaterialTheme.typography.bodyMedium,
            color = AlphaColors.TextDim,
        )
        Spacer(Modifier.height(10.dp))
        d.oppUnits.filter { it.minutes > 0 }.take(6).chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                pair.forEach { unit ->
                    Column(Modifier.weight(1f)) {
                        Text(OpportunityCost.format(OpportunityCost.value(d.spentMin, unit)), style = Figures.large, color = AlphaColors.Amber)
                        Text(unit.name, style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MoversPanel(d: Dashboard) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            SectionLabel("Top movers · spending", Modifier.weight(1f))
            SectionLabel("vs 7d avg", color = AlphaColors.TextFaint)
        }
        Spacer(Modifier.height(8.dp))
        if (d.movers.isEmpty()) {
            Text("No spending yet today. Quiet market.", style = MaterialTheme.typography.bodyMedium, color = AlphaColors.TextDim, modifier = Modifier.padding(vertical = 6.dp))
        }
        d.movers.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(m.packageName, m.label, 30.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.label, style = MaterialTheme.typography.bodyLarge, color = AlphaColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("avg ${Fmt.minutes(m.avgMin)}", style = Figures.tiny, color = AlphaColors.TextFaint)
                }
                Text(Fmt.minutes(m.todayMin), style = Figures.medium, color = AlphaColors.Text)
                Spacer(Modifier.width(12.dp))
                ChangeBadge(m.changePct, Modifier.width(76.dp))
            }
        }
    }
}

@Composable
private fun HourlyPanel(d: Dashboard, currentHour: Int) {
    Panel(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Today by hour", Modifier.weight(1f))
            Legend(AlphaColors.Spending, "spend")
            Spacer(Modifier.width(10.dp))
            Legend(AlphaColors.Investing, "invest")
            Spacer(Modifier.width(10.dp))
            Legend(AlphaColors.Indigo.copy(alpha = 0.5f), d.afterHoursWindow.label)
        }
        Spacer(Modifier.height(12.dp))
        HourlyChart(d.hourly, currentHour)
    }
}

@Composable
fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        Text(text, style = Figures.tiny, color = AlphaColors.TextDim)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeCapitalSheet(d: Dashboard, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AlphaColors.Surface,
    ) {
        TimeCapitalContent(d, Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp))
    }
}

@Composable
fun TimeCapitalContent(d: Dashboard, modifier: Modifier = Modifier) {
    val balance = d.capitalBalance
    Column(modifier.verticalScroll(rememberScrollState())) {
        SectionLabel("Time capital")
        CountUpText(balance.roundToInt(), { Fmt.minutes(it) }, Figures.hero, AlphaColors.Green)
        Text("A motivational metric — not real time in the bank.", style = MaterialTheme.typography.bodySmall, color = AlphaColors.TextDim)
        Spacer(Modifier.height(16.dp))
        if (d.capital.size >= 2) {
            LineChart(d.capital.map { it.balance })
        } else {
            Text("Your first deposit lands when today's market closes at midnight.", style = MaterialTheme.typography.bodyMedium, color = AlphaColors.TextDim)
        }
        Spacer(Modifier.height(12.dp))
        KeyValue("Rate", String.format(Locale.US, "%.1f%% / day", d.capitalRatePct))
        d.capital.lastOrNull()?.let { KeyValue("Last close", Fmt.signed(it.alpha), if (it.alpha >= 0) AlphaColors.Green else AlphaColors.Red) }
        KeyValue("Pending today", Fmt.signed(d.alpha), if (d.alpha >= 0) AlphaColors.Green else AlphaColors.Red)
        Spacer(Modifier.height(14.dp))
        SectionLabel("Milestones")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeCapital.MILESTONES.forEach { m ->
                val reached = balance >= m
                val next = m == TimeCapital.nextMilestone(balance)
                val color = when {
                    reached -> AlphaColors.Green
                    next -> AlphaColors.Amber
                    else -> AlphaColors.TextFaint
                }
                Text(
                    TimeCapital.milestoneLabel(m),
                    style = Figures.small,
                    color = if (reached) AlphaColors.Bg else color,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (reached) AlphaColors.Green else Color.Transparent)
                        .border(1.dp, color, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "When a day closes with positive alpha, those minutes are deposited; a day over budget withdraws them " +
                "(never below zero). The balance compounds at ${String.format(Locale.US, "%.1f", d.capitalRatePct)}% a day — " +
                "1% better every day → ~${String.format(Locale.US, "%.1f", TimeCapital.yearMultiple(1.0))}× in a year.",
            style = MaterialTheme.typography.bodyMedium,
            color = AlphaColors.TextDim,
        )
    }
}
