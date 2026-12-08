package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.onedayonesecond.data.Felt
import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.CyclePart
import com.onedayonesecond.journal.CyclePhase
import com.onedayonesecond.journal.CycleRecap
import com.onedayonesecond.journal.CycleRow
import com.onedayonesecond.journal.LifeSignalsRecap
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.MoodLinks
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.ui.body.MoodTrackCell
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MoodFace
import com.onedayonesecond.ui.theme.Palette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The safety line under every cycle chart. */
private const val CYCLE_SAFETY = "Estimated from your periods. Not for planning or avoiding pregnancy."

private fun CyclePart.bar(): Color = when (this) {
    CyclePart.PERIOD -> Palette.Rose
    CyclePart.AFTER -> Palette.FrameLine
    CyclePart.FERTILE -> Palette.BlushDeep
    CyclePart.LUTEAL -> Palette.Blush
}

/** The strip's label: short, so neighbouring parts never run together. */
private fun CyclePart.short(): String = when (this) {
    CyclePart.PERIOD -> "Period"
    CyclePart.AFTER -> "After"
    CyclePart.FERTILE -> "Fertile"
    CyclePart.LUTEAL -> "Luteal"
}

/** The face standing for a felt label in Around you: drawn Muted, so it is never read as the mood. */
private fun Felt.face(): Mood = when (this) {
    Felt.CHEERFUL -> Mood.GREAT
    Felt.CALM -> Mood.GOOD
    Felt.TIRED -> Mood.BAD
}

private fun d(n: Int) = "$n d"

@Composable
private fun Mono(text: String) {
    Text(text, style = AppType.FrameNumber, color = Palette.Ink, maxLines = 1)
}

// Week: Around you

/** The week grid's Around you rows: first unlock, screen hours, rain and how the words felt. Rows with nothing go. */
internal fun aroundYouRows(signals: RecapSignals, dates: List<LocalDate>, weekday: (LocalDate) -> String): List<GlanceRow> {
    val days = signals.aroundYou
    if (days.isEmpty()) return emptyList()
    val rows = mutableListOf<GlanceRow>()
    if (days.values.any { it.firstUnlockMin != null }) {
        rows += GlanceRow(
            "First unlock",
            null,
            "First unlock: " + dates.joinToString(", ") { "${weekday(it)} " + (days[it]?.firstUnlockMin?.let(LifeSignalsRecap::clock) ?: "unknown") },
        ) { date -> days[date]?.firstUnlockMin?.let { Mono(LifeSignalsRecap.clock(it)) } ?: EmptyDot() }
    }
    if (days.values.any { it.screenMin != null }) {
        rows += GlanceRow(
            "Screen h",
            null,
            "Screen hours: " + dates.joinToString(", ") { "${weekday(it)} " + (days[it]?.screenMin?.let(LifeSignalsRecap::hours) ?: "unknown") },
        ) { date -> days[date]?.screenMin?.let { Mono(LifeSignalsRecap.hours(it)) } ?: EmptyDot() }
    }
    if (days.values.any { it.rainMm != null }) {
        rows += GlanceRow(
            "Rain mm",
            null,
            "Rain in millimetres: " + dates.joinToString(", ") { "${weekday(it)} " + (days[it]?.rainMm?.let { r -> "%.0f".format(r) } ?: "unknown") },
        ) { date ->
            val rain = days[date]?.rainMm
            if (rain == null || rain < 0.5f) EmptyDot() else Mono("%.0f".format(rain))
        }
    }
    if (days.values.any { it.felt != null }) {
        rows += GlanceRow(
            "Words felt",
            null,
            "Words felt: " + dates.joinToString(", ") { "${weekday(it)} " + (days[it]?.felt?.label?.lowercase() ?: "unknown") },
        ) { date -> days[date]?.felt?.let { MoodFace(it.face(), size = 18.dp, color = Palette.Muted) } ?: EmptyDot() }
    }
    return rows
}

// The track

/** One row of a signal track: a label (and a line under it), the mood on its days, and how many days. */
internal data class SignalRow(val label: String, val days: Int, val average: MoodAverage?, val sub: String? = null)

/**
 * The mood track as the signal sections use it: a label column, the track (pill, usual
 * rule, dot), and the day count in mono on the right.
 */
@Composable
internal fun SignalTrack(rows: List<SignalRow>, usual: MoodAverage, modifier: Modifier = Modifier, labelWidth: Dp = 112.dp) {
    Column(modifier) {
        rows.forEach { row ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .heightIn(min = 44.dp)
                    .clearAndSetSemantics {
                        contentDescription = buildString {
                            append(row.label)
                            row.sub?.let { append(", ").append(it) }
                            append(": ").append(PatternsWords.days(row.days))
                            append(row.average?.let { ", average mood ${it.mood.label.lowercase()}" } ?: ", too few days")
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(labelWidth).padding(vertical = 6.dp)) {
                    Text(row.label, style = AppType.Meta, color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    row.sub?.let { Text(it, style = AppType.Small, color = Palette.Muted) }
                }
                MoodTrackCell(row.average, usual, Modifier.weight(1f).fillMaxHeight().padding(horizontal = 8.dp))
                Text(d(row.days), style = AppType.Timecode, color = Palette.Muted, textAlign = TextAlign.End, modifier = Modifier.width(44.dp))
            }
        }
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(text, style = AppType.Heading, color = Palette.Ink, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() })
}

// Your cycle

/** Month: the strip, a row per part and the fertile window. Year: a row per part and Cycles in pixels. */
@Composable
internal fun YourCycle(state: RecapUiState) {
    val cycle = state.signals.cycle ?: return
    val year = state.period is RecapPeriod.Year
    PatternSection(PatternsWords.Section(cycle.heading, "Your cycle")) {
        if (!year) CycleStrip(cycle, Modifier.padding(top = 16.dp))
        cycle.usual?.let { usual ->
            SignalTrack(
                cycle.lines.map { line ->
                    SignalRow(line.part.label, line.days, line.average.takeIf { !line.tooFew }, sub = "moved ${line.movedDays} of ${d(line.days)}")
                },
                usual,
                Modifier.padding(top = 16.dp).testTag("cycleParts"),
            )
        }
        if (!year) fertileLine(cycle)?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        if (year && state.signals.cycleRows.isNotEmpty()) {
            SubHeading("Cycles in pixels")
            CyclePixels(state.signals.cycleRows)
            PixelLegend()
        }
        Text(CYCLE_SAFETY, style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(top = 12.dp))
    }
}

/** "Fertile window 12–17 Nov, ovulation around 15 Nov". */
private fun fertileLine(cycle: CycleRecap): String? {
    val span = cycle.fertile ?: return null
    val locale = Locale.getDefault()
    fun day(d: LocalDate) = "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, locale)}"
    val window = if (span.start.month == span.end.month) "${span.start.dayOfMonth}–${day(span.end)}" else "${day(span.start)}–${day(span.end)}"
    return "Fertile window $window" + (cycle.ovulation?.let { ", ovulation around ${day(it)}" } ?: "")
}

/** The month as mood cells, with the part of the cycle as a 4 dp bar and label above; ovulation outlined. */
@Composable
private fun CycleStrip(cycle: CycleRecap, modifier: Modifier = Modifier) {
    val cells = cycle.cells
    val runs = mutableListOf<Pair<CyclePart?, Int>>()
    cells.forEach { c ->
        if (runs.isNotEmpty() && runs.last().first == c.part) runs[runs.lastIndex] = c.part to runs.last().second + 1 else runs += c.part to 1
    }
    Column(modifier.testTag("cycleStrip").clearAndSetSemantics { contentDescription = "Your cycle this month, day by day" }) {
        Row(Modifier.fillMaxWidth()) {
            runs.forEach { (part, n) ->
                Text(
                    if (part != null && n >= 4) part.short() else "",
                    style = AppType.LabelSmall,
                    color = Palette.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.weight(n.toFloat()),
                )
            }
        }
        Canvas(Modifier.fillMaxWidth().height(32.dp).padding(top = 4.dp)) {
            val gap = 2.dp.toPx()
            val w = (size.width - gap * (cells.size - 1)) / cells.size
            val bar = 4.dp.toPx()
            val top = bar + 4.dp.toPx()
            val h = size.height - top
            val r = CornerRadius(2.dp.toPx())
            cells.forEachIndexed { i, cell ->
                val x = i * (w + gap)
                cell.part?.let { drawRect(it.bar(), Offset(x, 0f), Size(w + if (i < cells.lastIndex) gap else 0f, bar)) }
                val mood = cell.mood
                if (mood != null) {
                    drawRoundRect(Palette.mood(mood), Offset(x, top), Size(w, h), r)
                } else {
                    drawRoundRect(
                        Palette.PixelEmpty, Offset(x + 0.5f, top + 0.5f), Size(w - 1f, h - 1f), r,
                        style = Stroke(1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 2f))),
                    )
                }
                if (cell.ovulation) drawRoundRect(Palette.Ink, Offset(x, top), Size(w, h), r, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

/** Each complete cycle as a row of mood cells, period and fertile window as bands; ovulation outlined. */
@Composable
private fun CyclePixels(rows: List<CycleRow>) {
    val longest = rows.maxOf { it.cells.size }
    val locale = Locale.getDefault()
    Column(Modifier.testTag("cyclePixels"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            drawRoundRect(Palette.Ink, Offset(x - 1f, -1f), Size(w + 2f, h + 2f), r, style = Stroke(2.dp.toPx()))
                        }
                        val band = when {
                            info == null -> null
                            info.phase == CyclePhase.PERIOD -> Palette.Rose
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
private fun PixelLegend() {
    FlowRow(
        Modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(Palette.Rose to "Period", Palette.BlushDeep to "Fertile window").forEach { (color, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(12.dp).height(3.dp).border(1.5.dp, color))
                Text(label, style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).border(2.dp, Palette.Ink, RoundedCornerShape(2.dp)))
            Text("Ovulation, estimated", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

// What goes with your mood

/** The five groups in order; a group with nothing in it is not shown. */
@Composable
internal fun WhatGoesWithYourMood(state: RecapUiState) {
    val links = state.signals.links ?: return
    val usual = links.usual ?: return
    PatternSection(PatternsWords.Section(linksHeading(links), "What goes with your mood")) {
        if (links.watching.isNotEmpty()) {
            SubHeading("Worth watching")
            links.watching.forEach { w ->
                Text(w.split.name, style = AppType.Label, color = Palette.Ink, modifier = Modifier.padding(top = 8.dp))
                SignalTrack(
                    listOf(SignalRow(w.split.withLabel, w.with.days, w.with), SignalRow(w.split.withoutLabel, w.without.days, w.without)),
                    usual,
                    Modifier.testTag("watching:${w.split.name}"),
                )
            }
        }
        links.nextDay?.let { next ->
            SubHeading("The next day")
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).testTag("nextDay").clearAndSetSemantics {
                    contentDescription = "The day after ${next.name}: mood ${next.next.mood.label.lowercase()}, usual ${next.usual.mood.label.lowercase()}"
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("After ${next.name.lowercase()}", style = AppType.Meta, color = Palette.Ink, modifier = Modifier.weight(1f))
                MoodFace(next.usual.mood, size = 24.dp, color = Palette.Muted)
                Icon(LineIcons.ChevronRight, null, tint = Palette.Muted, modifier = Modifier.padding(horizontal = 8.dp).size(18.dp))
                MoodFace(next.next.mood, size = 24.dp, color = Palette.Rose)
            }
        }
        if (links.little.isNotEmpty()) {
            SubHeading("Little or no link")
            links.little.forEach { NameCount(it.split.name, d(it.days)) }
        }
        if (links.tooFew.isNotEmpty()) {
            SubHeading("Too few days")
            links.tooFew.forEach { NameCount(it.split.name, "${it.days} of ${d(it.needed)}") }
        }
        links.felt?.let { felt ->
            SubHeading("Words and voice")
            Felt.entries.forEach { NameCount(it.label, d(felt.counts[it] ?: 0)) }
            if (felt.comparable > 0) {
                Text("Matched your mood ${felt.matched} of ${d(felt.comparable)}", style = AppType.Meta, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** The finding as the heading: the strongest Worth watching item, or that nothing stood out. */
private fun linksHeading(links: MoodLinks): String {
    val top = links.watching.firstOrNull() ?: return "Nothing stood out"
    val higher = top.with.average > top.without.average
    return "${top.split.name}: mood ${if (higher) "higher" else "lower"}"
}

@Composable
private fun NameCount(name: String, count: String) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.weight(1f))
        Text(count, style = AppType.Timecode, color = Palette.Muted)
    }
}
