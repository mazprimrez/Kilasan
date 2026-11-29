package com.onedayonesecond.ui.cycle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.BodyWords
import com.onedayonesecond.journal.CycleAnalysis
import com.onedayonesecond.journal.CycleRow
import com.onedayonesecond.journal.CycleWords
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.PhaseRow
import com.onedayonesecond.ui.body.MoodTrack
import com.onedayonesecond.ui.body.TrackRow
import com.onedayonesecond.ui.recaps.LinkRow
import com.onedayonesecond.ui.recaps.PatternSection
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MetaText
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.SmallText
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * "Your cycle and mood": how each phase felt across the complete cycles. Analysis only;
 * the cycle itself is the cycle app's (or the days marked in Kilasan).
 */
@UnstableApi
@Composable
fun CycleScreen(
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    viewModel: CycleViewModel = viewModel(factory = CycleViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var logging by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackBar(onBack, backLabel = "Back", title = "Your cycle and mood")
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenPadding, top = 8.dp, end = ScreenPadding, bottom = 48.dp),
        ) {
            val a = state.analysis
            when {
                state.loading -> Unit
                !state.enabled -> CycleOff(viewModel::turnOn)
                a == null || !a.hasData -> NoCycle { logging = true }
                else -> Analysis(state, a, onLog = { logging = true })
            }
        }
    }
    if (logging) {
        LogPeriodSheet(
            date = state.today,
            today = state.today,
            periodDays = state.periodDays,
            onSave = viewModel::save,
            onDismiss = { logging = false },
        )
    }
}

/** The cycle is switched off: what this page is, and one way to turn it on here. */
@Composable
private fun CycleOff(onTurnOn: () -> Unit) {
    Text("See how your cycle and mood line up", style = AppType.Headline, color = Palette.Ink, modifier = Modifier.semantics { heading() })
    BodyText(
        "Kilasan doesn't track your cycle; it looks at how your days felt across it. Periods come from your cycle app through Health Connect, or from days you mark with the drop next to the mood.",
        Modifier.padding(top = 8.dp),
        color = Palette.Muted,
    )
    SmallText(CycleWords.DISCLAIMER, Modifier.padding(top = 12.dp))
    RoseButton("Turn on", onTurnOn, Modifier.padding(top = 20.dp))
    SmallText("Same as Settings → Health → Cycle in your recap. Turn it off there any time.", Modifier.padding(top = 12.dp))
}

@Composable
private fun NoCycle(onLog: () -> Unit) {
    Text("No periods yet", style = AppType.Headline, color = Palette.Ink, modifier = Modifier.semantics { heading() })
    BodyText(
        "Periods come from your cycle app through Health Connect. No cycle app? Mark period days with the drop next to the mood on any day.",
        Modifier.padding(top = 8.dp),
        color = Palette.Muted,
    )
    LinkRow("Log a period", onLog, Modifier.padding(top = 8.dp))
}

@Composable
private fun Analysis(state: CycleUiState, a: CycleAnalysis, onLog: () -> Unit) {
    // Today, and where the numbers come from.
    a.todayInfo?.let { info ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (info.periodDay != null && !info.expected) LineIcons.DropFilled else LineIcons.Drop,
                contentDescription = null,
                tint = Palette.Rose,
                modifier = Modifier.size(20.dp),
            )
            Text(CycleWords.today(info), style = AppType.Heading, color = Palette.Ink, modifier = Modifier.padding(start = 8.dp))
        }
    }
    CycleWords.late(a.todayInfo)?.let { BodyText(it, Modifier.padding(top = 4.dp)) }
    CycleWords.next(a.summary, a.today)?.let { MetaText(it, Modifier.padding(top = 4.dp)) }
    BodyText(CycleWords.source(state.fromHealthConnect), Modifier.padding(top = 12.dp), color = Palette.Muted)
    MetaText(CycleWords.coverage(a), Modifier.padding(top = 8.dp))

    val usual = a.usual
    // Mood per phase.
    if (usual != null && a.phases.isNotEmpty()) {
        val section = PatternsWords.Section(
            CycleWords.moodHeading(a),
            "Mood · your average mood in each phase, across ${if (a.completeCycles == 1) "1 cycle" else "${a.completeCycles} cycles"}.",
            sentence = CycleWords.moodSentence(a),
        )
        PatternSection(section, first = false) {
            MoodTrack(
                a.phases.map { TrackRow(it.row.label, it.moodDays, it.average, detail = CycleWords.range(it.row, a.phaseDays)) },
                usual,
            )
            SmallText(BodyWords.usualLine(usual), Modifier.padding(top = 8.dp))
        }

        // Moving per phase.
        if (a.phases.any { it.movedDays > 0 || it.averageKcal != null }) {
            PatternSection(
                PatternsWords.Section(
                    CycleWords.movingHeading(a),
                    "Moving · days you moved and average active calories, per phase.",
                    sentence = CycleWords.movingSentence(a),
                ),
            ) { MovingTable(a) }
        }
    }

    // Cycles in pixels.
    if (a.rows.isNotEmpty()) {
        PatternSection(PatternsWords.Section(CycleWords.pixelsHeading(a), CycleWords.pixelsLabel(a.phaseDays))) {
            CyclePixels(a.rows)
            PixelLegend(a)
        }
    }

    // Topics per phase.
    if (a.topics.values.any { it.isNotEmpty() }) {
        PatternSection(PatternsWords.Section(CycleWords.topicsHeading(a), "Topics · what you wrote about most in each phase, in days.")) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PhaseRow.entries.forEach { row ->
                    val topics = a.topics[row].orEmpty()
                    if (topics.isEmpty()) return@forEach
                    Column(Modifier.semantics(mergeDescendants = true) { }) {
                        Text(row.label, style = AppType.Label, color = Palette.Rose)
                        Text(
                            topics.joinToString("  ·  ") { "${it.name} ${it.days}" },
                            style = AppType.Meta,
                            color = Palette.Ink,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
    }

    // How it's estimated.
    PatternSection(PatternsWords.Section("How it's estimated", "Estimates · from your periods, not a tracker.")) {
        BodyText(CycleWords.estimate(a.phaseDays))
        CycleWords.unusual(a.summary)?.let { BodyText(it, Modifier.padding(top = 8.dp)) }
        BodyText(CycleWords.NOT_A_TRACKER, Modifier.padding(top = 8.dp))
        MetaText("No cycle app? Mark period days with the drop next to the mood on any day.", Modifier.padding(top = 12.dp))
        LinkRow("Log a period", onLog)
    }
    SmallText(CycleWords.FOOTER, Modifier.padding(top = 16.dp))
}

/** Moved days out of all days, and average active kcal, per phase. */
@Composable
private fun MovingTable(a: CycleAnalysis) {
    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics { }) {
            Spacer(Modifier.width(132.dp))
            Text("Moved", style = AppType.LabelSmall, color = Palette.Muted, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            Text("Active kcal", style = AppType.LabelSmall, color = Palette.Muted, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
        a.phases.forEach { p ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clearAndSetSemantics {
                        contentDescription = "${p.row.label}: moved on ${p.movedDays} of ${PatternsWords.days(p.days)}" +
                            (p.averageKcal?.let { ", $it active kcal on average" } ?: "")
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    p.row.label,
                    style = AppType.Meta,
                    color = Palette.Ink,
                    modifier = Modifier.width(132.dp),
                )
                Text("${p.movedDays}/${p.days}", style = AppType.Value, color = Palette.Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                Text(p.averageKcal?.toString() ?: "–", style = AppType.Value, color = Palette.Ink, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
            }
        }
    }
}

/** One row per complete cycle, one cell per day in its mood colour; period and fertile days underlined, ovulation outlined. */
@Composable
private fun CyclePixels(rows: List<CycleRow>) {
    val longest = rows.maxOf { it.cells.size }
    val locale = Locale.getDefault()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            val start = row.cycle.start
            val moods = row.cells.count { it.mood != null }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clearAndSetSemantics {
                    contentDescription = "Cycle from ${start.dayOfMonth} ${start.month.getDisplayName(TextStyle.FULL, locale)}, " +
                        "${row.cycle.length} days, $moods with a mood"
                },
            ) {
                Text(
                    "${start.dayOfMonth} ${start.month.getDisplayName(TextStyle.SHORT, locale)}",
                    style = AppType.FrameNumber,
                    color = Palette.Muted,
                    modifier = Modifier.width(48.dp),
                )
                Canvas(Modifier.weight(1f).height(22.dp)) {
                    val gap = 1.5.dp.toPx()
                    val w = (size.width - gap * (longest - 1)) / longest
                    val h = 14.dp.toPx()
                    val r = CornerRadius(1.5.dp.toPx())
                    row.cells.forEachIndexed { i, cell ->
                        val x = i * (w + gap)
                        val mood = cell.mood
                        if (mood != null) {
                            drawRoundRect(Palette.mood(mood), Offset(x, 0f), Size(w, h), r)
                        } else {
                            drawRoundRect(
                                Palette.PixelEmpty, Offset(x + 0.5f, 0.5f), Size(w - 1f, h - 1f), r,
                                style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f))),
                            )
                        }
                        val info = cell.info
                        if (info?.ovulation == true) {
                            drawRoundRect(Palette.Ink, Offset(x - 1f, -1f), Size(w + 2f, h + 2f), r, style = Stroke(1.5.dp.toPx()))
                        }
                        val band = when {
                            info == null -> null
                            info.phase == com.onedayonesecond.journal.CyclePhase.PERIOD -> Palette.Rose
                            info.fertile -> Palette.BlushDeep
                            else -> null
                        }
                        if (band != null) drawRect(band, Offset(x, h + 3.dp.toPx()), Size(w, 3.dp.toPx()))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PixelLegend(a: CycleAnalysis) {
    FlowRow(
        Modifier.padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LegendBand(Palette.Rose, "Period")
        LegendBand(Palette.BlushDeep, "Fertile window")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).border(1.5.dp, Palette.Ink, RoundedCornerShape(2.dp)))
            Text("Ovulation, estimated", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
        }
    }
    FlowRow(
        Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (Mood.entries.reversed() + listOf(null)).forEach { mood ->
            val n = a.moodCounts[mood] ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .then(
                            if (mood != null) Modifier.border(5.dp, Palette.mood(mood), RoundedCornerShape(2.dp))
                            else Modifier.border(1.dp, Palette.PixelEmpty, RoundedCornerShape(2.dp)),
                        ),
                )
                Text("${mood?.label ?: "No mood"} $n", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun LegendBand(color: androidx.compose.ui.graphics.Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(12.dp).height(3.dp).border(1.5.dp, color))
        Text(label, style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
    }
}
