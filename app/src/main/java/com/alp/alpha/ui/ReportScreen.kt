package com.alp.alpha.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alp.alpha.data.ReportItem
import com.alp.alpha.domain.Fmt
import com.alp.alpha.domain.PolicyAction
import com.alp.alpha.domain.WeeklyReport
import com.alp.alpha.ui.theme.AlphaColors
import com.alp.alpha.ui.theme.Figures

@Composable
fun ReportRoute(vm: AppViewModel, twoPane: Boolean) {
    val reports by vm.reports.collectAsStateWithLifecycle()
    val items = reports ?: return Loading()
    ReportScreen(items, twoPane) { r, accept -> vm.decide(r, accept) }
}

@Composable
fun ReportScreen(items: List<ReportItem>, twoPane: Boolean, onDecide: (WeeklyReport, Boolean) -> Unit) {
    var selectedWeek by rememberSaveable { mutableStateOf<Long?>(null) }
    if (items.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            SectionLabel("Monetary Policy Report")
            Spacer(Modifier.height(10.dp))
            Text("Your first report is published on Sunday at 20:00.", style = MaterialTheme.typography.bodyLarge, color = AlphaColors.TextDim)
        }
        return
    }
    val current = items.firstOrNull { it.report.weekStart == selectedWeek } ?: items.first()
    if (twoPane) {
        Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReportHeader()
                SectionLabel("Archive")
                items.forEach { ArchiveRow(it, it.report.weekStart == current.report.weekStart) { selectedWeek = it.report.weekStart } }
            }
            Column(Modifier.weight(1.4f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ReportDetail(current, onDecide)
            }
        }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ReportHeader()
            ReportDetail(current, onDecide)
            if (items.size > 1) {
                SectionLabel("Archive", Modifier.padding(top = 6.dp))
                items.forEach { ArchiveRow(it, it.report.weekStart == current.report.weekStart) { selectedWeek = it.report.weekStart } }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ReportHeader() {
    Column {
        Text("Report", style = MaterialTheme.typography.headlineSmall, color = AlphaColors.Text)
        Text("Monetary Policy Report · every Sunday 20:00", style = Figures.small, color = AlphaColors.TextDim)
    }
}

@Composable
private fun ArchiveRow(item: ReportItem, selected: Boolean, onClick: () -> Unit) {
    val r = item.report
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) AlphaColors.SurfaceHigh else AlphaColors.Surface)
            .border(1.dp, if (selected) AlphaColors.Green.copy(alpha = 0.5f) else AlphaColors.Outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(Fmt.weekRange(r.weekStart), style = Figures.small, color = AlphaColors.Text)
            Text("${r.daysUnder}/7 under budget · ${decisionLabel(item)}", style = Figures.tiny, color = AlphaColors.TextDim)
        }
        Text(Fmt.minutes(r.totalMin), style = Figures.medium, color = AlphaColors.Text)
        Spacer(Modifier.width(10.dp))
        ChangeBadge(r.changePct, Modifier.width(72.dp))
    }
}

private fun decisionLabel(item: ReportItem): String = when {
    item.decision?.decision == "ACCEPTED" -> "accepted"
    item.decision?.decision == "HELD" -> "held"
    !item.report.isComplete -> "partial week"
    item.report.proposal.action == PolicyAction.HOLD -> "hold"
    item.actionable -> "awaiting decision"
    else -> item.report.proposal.action.name.lowercase()
}

@Composable
fun ReportDetail(item: ReportItem, onDecide: (WeeklyReport, Boolean) -> Unit) {
    val r = item.report
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Statement", Modifier.weight(1f))
            if (!r.isComplete) SectionLabel("Partial · ${r.dataDays}/7 days", color = AlphaColors.Amber)
        }
        Text("Week of ${Fmt.weekRange(r.weekStart)}", style = MaterialTheme.typography.titleMedium, color = AlphaColors.Text, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(AlphaColors.Green))
            Spacer(Modifier.width(12.dp))
            Text(
                "“${r.statement}”",
                style = MaterialTheme.typography.bodyLarge.copy(fontStyle = FontStyle.Italic),
                color = AlphaColors.Text,
            )
        }
    }

    Panel(Modifier.fillMaxWidth()) {
        SectionLabel("Key figures")
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Total consumption", style = Figures.small, color = AlphaColors.TextDim, modifier = Modifier.weight(1f))
            Text(Fmt.minutes(r.totalMin), style = Figures.small, color = AlphaColors.Text)
            Spacer(Modifier.width(10.dp))
            ChangeBadge(r.changePct)
        }
        KeyValue("Days under budget", "${r.daysUnder} / 7", if (r.daysUnder >= 6) AlphaColors.Green else if (r.daysUnder <= 3) AlphaColors.Red else AlphaColors.Text)
        DayDots(r)
        r.best?.let { KeyValue("Best day", "${Fmt.day(it.epochDay).take(3)} · ${Fmt.minutes(it.spentMin)}", AlphaColors.Green) }
        r.worst?.let { KeyValue("Worst day", "${Fmt.day(it.epochDay).take(3)} · ${Fmt.minutes(it.spentMin)}", AlphaColors.Red) }
        KeyValue("After-hours", Fmt.minutes(r.afterHoursMin), AlphaColors.Indigo)
        KeyValue("Invested", Fmt.minutes(r.investedMin), AlphaColors.Green)
        KeyValue("Opens · intentional / avoided", "${r.intentionalOpens} / ${r.avoidedOpens}")
    }

    Panel(Modifier.fillMaxWidth()) {
        SectionLabel("Top spending apps")
        Spacer(Modifier.height(6.dp))
        if (r.topApps.isEmpty()) Text("No spending recorded.", style = MaterialTheme.typography.bodyMedium, color = AlphaColors.TextDim)
        r.topApps.forEachIndexed { i, a ->
            val label = item.labels[a.packageName] ?: a.packageName
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = Figures.small, color = AlphaColors.TextFaint, modifier = Modifier.width(18.dp))
                AppIcon(a.packageName, label, 26.dp)
                Spacer(Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, color = AlphaColors.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Fmt.minutes(a.minutes), style = Figures.small, color = AlphaColors.Text)
            }
        }
    }

    PolicyPanel(item, onDecide)
}

@Composable
private fun DayDots(r: WeeklyReport) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val names = listOf("M", "T", "W", "T", "F", "S", "S")
        r.days.forEachIndexed { i, d ->
            val color = when {
                !d.hasData -> AlphaColors.Outline
                d.underBudget -> AlphaColors.Green
                else -> AlphaColors.Red
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                Text(names[i], style = Figures.tiny, color = AlphaColors.TextFaint, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
private fun PolicyPanel(item: ReportItem, onDecide: (WeeklyReport, Boolean) -> Unit) {
    val r = item.report
    val p = r.proposal
    Panel(Modifier.fillMaxWidth()) {
        SectionLabel("Policy decision")
        Spacer(Modifier.height(6.dp))
        val headline = when {
            !r.isComplete -> "Hold — needs a full week of data"
            p.action == PolicyAction.TIGHTEN -> "Tighten: ${Fmt.minutes(p.currentBudget)} → ${Fmt.minutes(p.proposedBudget)}"
            p.action == PolicyAction.LOOSEN -> "Loosen: ${Fmt.minutes(p.currentBudget)} → ${Fmt.minutes(p.proposedBudget)}"
            else -> "Hold at ${Fmt.minutes(p.currentBudget)}"
        }
        val color = when {
            !r.isComplete || p.action == PolicyAction.HOLD -> AlphaColors.Text
            p.action == PolicyAction.TIGHTEN -> AlphaColors.Green
            else -> AlphaColors.Amber
        }
        Text(headline, style = Figures.medium, color = color)
        Text(
            "Rule: ≥6 of 7 days under budget → tighten 5 min · ≤3 → loosen 5 min · otherwise hold.",
            style = MaterialTheme.typography.bodySmall,
            color = AlphaColors.TextDim,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(12.dp))
        val d = item.decision
        when {
            item.actionable -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { onDecide(r, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = AlphaColors.Green, contentColor = AlphaColors.Bg),
                ) { Text("Accept") }
                OutlinedButton(onClick = { onDecide(r, false) }) { Text("Hold", color = AlphaColors.Text) }
            }
            d != null -> Text(
                if (d.decision == "ACCEPTED") "Accepted — budget ${Fmt.minutes(d.fromBudget)} → ${Fmt.minutes(d.toBudget)}." else "Held at ${Fmt.minutes(d.fromBudget)}.",
                style = Figures.small,
                color = if (d.decision == "ACCEPTED") AlphaColors.Green else AlphaColors.TextDim,
            )
            else -> Text("No decision needed.", style = Figures.small, color = AlphaColors.TextDim)
        }
    }
}
