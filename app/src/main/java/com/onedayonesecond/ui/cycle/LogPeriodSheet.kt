package com.onedayonesecond.ui.cycle

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.onedayonesecond.data.PeriodDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.data.PeriodSource
import com.onedayonesecond.journal.CycleCalculator
import com.onedayonesecond.journal.CycleWords
import com.onedayonesecond.ui.theme.AppSheet
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.Chip
import com.onedayonesecond.ui.theme.MetaText
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.QuietButton
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.SmallText
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Log period": is [date] a period day, its flow, and the two weeks up to it to tap.
 * Days Health Connect has are shown but can't be changed here; the cycle app owns them.
 */
@Composable
fun LogPeriodSheet(
    date: LocalDate,
    today: LocalDate,
    periodDays: List<PeriodDay>,
    onSave: (mark: Map<LocalDate, PeriodFlow?>, remove: Set<LocalDate>) -> Unit,
    onDismiss: () -> Unit,
) {
    val existing = remember(periodDays) { periodDays.associateBy { it.date } }
    val locked = remember(periodDays) { periodDays.filter { !it.markedHere }.map { it.date }.toSet() }
    var selected by remember { mutableStateOf(periodDays.map { it.date }.toSet()) }
    var flow by remember { mutableStateOf(existing[date]?.flow) }
    val days = (13L downTo 0L).map { date.minusDays(it) }
    val locale = Locale.getDefault()

    val draft = remember(selected, flow) {
        val base = periodDays.filter { it.date in selected || !it.markedHere }.associateBy { it.date }.toMutableMap()
        selected.filter { it !in base }.forEach { base[it] = PeriodDay(it, null, null, PeriodSource.KILASAN, 0) }
        base.values.toList()
    }
    val summary = CycleCalculator.summary(draft, today)
    val info = CycleCalculator.infoFor(date, summary, today)
    val title = "${date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)}, ${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, locale)}" +
        (info?.let { " · cycle day ${it.cycleDay}" } ?: "")
    val onDay = date in selected
    val dayLocked = date in locked

    AppSheet(onDismiss = onDismiss, title = "Period", meta = title) {
        Column(Modifier.padding(horizontal = ScreenPadding)) {
            Text(
                if (date == today) "On your period today?" else "On your period this day?",
                style = AppType.Heading,
                color = Palette.Ink,
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Yes", onDay, { selected = selected + date }, enabled = !dayLocked)
                Chip("No, it ended", !onDay, { selected = selected - date }, enabled = !dayLocked)
            }
            if (dayLocked) SmallText("From Health Connect. Change it in your cycle app.", Modifier.padding(top = 6.dp))

            Text("Flow (optional)", style = AppType.Heading, color = Palette.Ink, modifier = Modifier.padding(top = 20.dp))
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PeriodFlow.entries.forEach { f ->
                    Chip(
                        f.label.replaceFirstChar { it.uppercase() },
                        flow == f && onDay,
                        { flow = if (flow == f) null else f; selected = selected + date },
                        enabled = !dayLocked,
                    )
                }
            }

            Text("Period days", style = AppType.Heading, color = Palette.Ink, modifier = Modifier.padding(top = 20.dp))
            MetaText("Tap a day to add or remove it", Modifier.padding(top = 2.dp))
            days.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    week.forEach { d ->
                        val on = d in selected
                        val fixed = d in locked || d.isAfter(today)
                        val name = "${d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, locale)}"
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                .clickable(enabled = !fixed, role = Role.Checkbox) { selected = if (on) selected - d else selected + d }
                                .padding(vertical = 4.dp)
                                .clearAndSetSemantics {
                                    contentDescription = name
                                    stateDescription = when {
                                        on && d in locked -> "Period day, from Health Connect"
                                        on -> "Period day"
                                        else -> "Not a period day"
                                    }
                                    this.selected = on
                                    role = Role.Checkbox
                                    if (fixed) disabled()
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), style = AppType.LabelSmall, color = Palette.Muted)
                            Box(
                                Modifier
                                    .padding(top = 4.dp)
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .background(if (on) Palette.Rose else Palette.Paper)
                                    .border(1.dp, if (on) Palette.Rose else Palette.FrameLine, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    d.dayOfMonth.toString(),
                                    style = AppType.FrameNumber,
                                    color = when {
                                        on -> Palette.Paper
                                        d.isAfter(today) -> Palette.FrameLine
                                        else -> Palette.Ink
                                    },
                                )
                            }
                        }
                    }
                }
            }

            Text(CycleWords.logSummary(summary, date), style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 16.dp))
            SmallText(CycleWords.DISCLAIMER, Modifier.padding(top = 6.dp))

            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                QuietButton("Cancel", onDismiss)
                RoseButton("Save", {
                    val before = periodDays.filter { it.markedHere }.map { it.date }.toSet()
                    val add = (selected - locked).associateWith { d ->
                        if (d == date) flow else existing[d]?.flow
                    }.filter { (d, f) -> d !in before || existing[d]?.flow != f }
                    val remove = before - selected
                    onSave(add, remove)
                    onDismiss()
                })
            }
        }
    }
}

