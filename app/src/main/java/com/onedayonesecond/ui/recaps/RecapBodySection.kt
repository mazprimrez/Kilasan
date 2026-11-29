package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import com.onedayonesecond.journal.ActivitySource
import com.onedayonesecond.journal.BodySummary
import com.onedayonesecond.journal.BodyWords
import com.onedayonesecond.journal.MoveSource
import com.onedayonesecond.journal.MoodGroup
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.PhaseRow
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.ui.body.ActivityIcon
import com.onedayonesecond.ui.body.Legend
import com.onedayonesecond.ui.body.MoodTrack
import com.onedayonesecond.ui.body.SourceLook
import com.onedayonesecond.ui.body.SourceSquare
import com.onedayonesecond.ui.body.TrackRow
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.MoodFace
import com.onedayonesecond.ui.theme.Palette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private val SOURCES = listOf(
    SourceLook.HEALTH_CONNECT to "From Health Connect",
    SourceLook.WRITING to "Only in your writing",
)

/**
 * "Your body": how you moved, active calories and the cycle, next to your mood. The
 * heading is the letter's finding when it has one; every number is the phone's.
 */
@Composable
internal fun YourBody(state: RecapUiState, letter: RecapLetter?, links: RecapLinks) {
    val body = state.body ?: return
    val s = body.summary
    val heading = letter?.bodyFinding?.takeIf { it.isNotBlank() } ?: BodyWords.heading(s)
    val section = PatternsWords.Section(heading, "Your body · how you moved, active calories and your cycle, next to your mood.")
    PatternSection(section) {
        if (state.period is RecapPeriod.Week) {
            WeekBodyTable(state, s)
            val lines = letter?.bodyLines?.takeIf { it.isNotEmpty() } ?: BodyWords.weekLines(s)
            lines.forEach { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        } else {
            Text(BodyWords.coverage(state.period, s, body.cycleFrom), style = AppType.Meta, color = Palette.Muted)
            LongerBody(state.period, s)
        }
        if (s.hasCycle) LinkRow("See your cycle and mood", links.cycle, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(text, style = AppType.Heading, color = Palette.Ink, modifier = Modifier.padding(top = 24.dp, bottom = 12.dp).semantics { heading() })
}

@Composable
private fun Sentence(text: String?) {
    text?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
}

@Composable
private fun LongerBody(period: RecapPeriod, s: BodySummary) {
    val usual = s.usual
    var usualSaid = false
    @Composable
    fun track(groups: List<MoodGroup>) {
        if (usual == null || groups.none { it.average != null }) return
        MoodTrack(groups.map { TrackRow(it.label, it.count, it.average) }, usual)
        if (!usualSaid) {
            Text(BodyWords.usualLine(usual), style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp))
            usualSaid = true
        }
    }

    if (s.movedDays > 0) {
        SubHeading(if (period is RecapPeriod.Year) "Days you moved, per month" else "Days you moved")
        if (period is RecapPeriod.Year) {
            val byMonth = (1..12).map { m ->
                val days = s.moved.values.filter { it.date.monthValue == m }
                days.count { it.fromHealthConnect } to days.count { !it.fromHealthConnect }
            }
            MovedPerMonth(byMonth, lastMonth = s.dates.lastOrNull()?.monthValue ?: 12)
            Legend(listOf(SourceLook.HEALTH_CONNECT to "Health Connect, plus your writing", SourceLook.WRITING to "Only your writing"))
            Sentence(BodyWords.busiestMonth(byMonth.map { it.first + it.second }))
        } else {
            MovedStrip(s)
            Legend(SOURCES.map { it.first to it.second.removePrefix("From ") } + (SourceLook.NONE to "Didn't move"))
            Sentence(BodyWords.moved(s))
        }
        Spacer(Modifier.height(16.dp))
        track(s.movedVsOther)

        if (s.activities.isNotEmpty() && period !is RecapPeriod.Year) {
            SubHeading("How you moved")
            ActivityBars(s)
            Sentence(BodyWords.bothCount(s))
        }
    }

    if (s.kcalGroups.isNotEmpty() && usual != null) {
        SubHeading("Active calories")
        track(s.kcalGroups)
        Sentence(BodyWords.kcal(s))
    }

    if (s.hasCycle && usual != null) {
        SubHeading("Your cycle")
        val rows = s.phases.map { phase ->
            val cycleDays = s.cycle.filter { phase.row.holds(it.value) && it.value.countable }.values.map { it.cycleDay }
            val detail = when {
                period is RecapPeriod.Year || cycleDays.isEmpty() -> null
                cycleDays.min() == cycleDays.max() -> "day ${cycleDays.min()}"
                else -> "days ${cycleDays.min()}–${cycleDays.max()}"
            }
            TrackRow(phase.row.label, phase.moodDays, phase.average, detail = detail)
        }
        MoodTrack(rows, usual)
        Sentence(BodyWords.cycle(s))
        Text(BodyWords.CYCLE_FOOTNOTE, style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Every day of the month as a cell: filled Rose from Health Connect, dashed from the writing, empty without. */
@Composable
private fun MovedStrip(s: BodySummary) {
    val dates = s.dates
    val description = "Days you moved: " + dates.filter { it in s.moved }.joinToString(", ") { day ->
        "${day.dayOfMonth}${if (s.moved[day]!!.fromHealthConnect) "" else " (only in your writing)"}"
    }
    Column(Modifier.clearAndSetSemantics { contentDescription = description }) {
        Row(Modifier.fillMaxWidth().height(20.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dates.forEach { date ->
                val look = when {
                    date !in s.moved -> SourceLook.NONE
                    s.moved[date]!!.fromHealthConnect -> SourceLook.HEALTH_CONNECT
                    else -> SourceLook.WRITING
                }
                SourceSquare(look, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            val marks = listOf(dates.first(), dates[dates.size / 2], dates.last()).distinct()
            marks.forEachIndexed { i, d ->
                Text(
                    "%02d".format(d.dayOfMonth),
                    style = AppType.FrameNumber,
                    color = Palette.Muted,
                    textAlign = when (i) {
                        0 -> TextAlign.Start
                        marks.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Twelve columns: days moved each month, Health Connect's part in Rose, the writing's dashed on top. */
@Composable
private fun MovedPerMonth(byMonth: List<Pair<Int, Int>>, lastMonth: Int) {
    val max = byMonth.maxOf { it.first + it.second }.coerceAtLeast(1)
    val locale = Locale.getDefault()
    Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        byMonth.forEachIndexed { i, (hc, writing) ->
            val month = java.time.Month.of(i + 1)
            val name = month.getDisplayName(TextStyle.SHORT, locale)
            val total = hc + writing
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clearAndSetSemantics {
                        contentDescription = if (i + 1 > lastMonth) "${month.getDisplayName(TextStyle.FULL, locale)}, not yet" else
                            "${month.getDisplayName(TextStyle.FULL, locale)}: ${PatternsWords.days(total)}" +
                            if (writing > 0) ", $writing only in your writing" else ""
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                if (i + 1 <= lastMonth) Text(total.toString(), style = AppType.FrameNumber, color = Palette.Ink)
                val height = 84.dp
                Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                    if (writing > 0) {
                        Box(
                            Modifier.fillMaxWidth().height(height * writing / max).drawBehind {
                                drawRoundRect(
                                    Palette.Muted,
                                    topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                                    size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                                    cornerRadius = CornerRadius(2.dp.toPx()),
                                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))),
                                )
                            },
                        )
                    }
                    if (hc > 0) Box(Modifier.fillMaxWidth().height(height * hc / max).clip(RoundedCornerShape(2.dp)).background(Palette.Rose))
                    if (total == 0) Box(Modifier.fillMaxWidth().height(2.dp).background(Palette.Hairline))
                }
                Text(name.take(3), style = AppType.LabelSmall, color = Palette.Muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** "How you moved": each activity with its icon, a bar of days, and its source's look. */
@Composable
private fun ActivityBars(s: BodySummary) {
    val top = s.activities.maxOf { it.days }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        s.activities.forEach { a ->
            val source = if (a.source == ActivitySource.WRITING) MoveSource.WRITING else MoveSource.HEALTH_CONNECT
            val sourceWords = when (a.source) {
                ActivitySource.HEALTH_CONNECT -> "Health Connect"
                ActivitySource.WRITING -> "only in your writing"
                ActivitySource.BOTH -> "Health Connect and your writing"
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 32.dp).clearAndSetSemantics {
                    contentDescription = "${a.name}, ${PatternsWords.days(a.days)}, $sourceWords"
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ActivityIcon(a.kind, source, size = 20.dp)
                Text(a.name, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.width(104.dp).padding(start = 8.dp))
                Box(Modifier.weight(1f).height(8.dp)) {
                    val fraction = a.days.toFloat() / top
                    if (source == MoveSource.WRITING) {
                        Box(
                            Modifier.fillMaxWidth(fraction).fillMaxHeight().drawBehind {
                                drawRoundRect(
                                    Palette.Muted,
                                    cornerRadius = CornerRadius(4.dp.toPx()),
                                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))),
                                )
                            },
                        )
                    } else {
                        Box(Modifier.fillMaxWidth().fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Palette.Hairline))
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Palette.Rose))
                    }
                }
                Text(a.days.toString(), style = AppType.Value, color = Palette.Ink, modifier = Modifier.padding(start = 10.dp))
            }
        }
    }
}

/** The week in a table: mood, how you moved, active kcal and cycle day, under the days. */
@Composable
private fun WeekBodyTable(state: RecapUiState, s: BodySummary) {
    val week = state.period as RecapPeriod.Week
    val dates = (0L..6L).map { week.start.plusDays(it) }
    val labelWidth = 88.dp
    val locale = Locale.getDefault()
    fun weekday(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)

    @Composable
    fun TableRow(label: String, description: String, cell: @Composable (LocalDate) -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .drawBehind { drawLine(Palette.Hairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                .clearAndSetSemantics { contentDescription = "$label: $description" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = AppType.Meta, color = Palette.Muted, modifier = Modifier.width(labelWidth))
            dates.forEach { d -> Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) { cell(d) } }
        }
    }

    Column {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clearAndSetSemantics { }) {
            Spacer(Modifier.width(labelWidth))
            dates.forEach { d ->
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                    style = AppType.LabelSmall,
                    color = Palette.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val dash = @Composable { Text("–", style = AppType.Meta, color = Palette.Muted) }
        TableRow("Mood", dates.joinToString(", ") { "${weekday(it)} ${state.moods[it]?.label?.lowercase() ?: "no mood"}" }) { d ->
            state.moods[d]?.let { MoodFace(it, size = 18.dp) } ?: dash()
        }
        TableRow(
            "Moved",
            dates.joinToString(", ") { d ->
                val m = s.moved[d]?.main
                "${weekday(d)} " + (m?.let { "${it.name.lowercase()}${if (it.source == MoveSource.WRITING) ", only in your writing" else ""}" } ?: "no")
            },
        ) { d ->
            s.moved[d]?.main?.let { ActivityIcon(it.kind, it.source, size = 20.dp) } ?: dash()
        }
        if (s.kcal.isNotEmpty()) {
            TableRow("Active kcal", dates.joinToString(", ") { "${weekday(it)} ${s.kcal[it] ?: "none"}" }) { d ->
                s.kcal[d]?.let { Text(it.toString(), style = AppType.FrameNumber, color = Palette.Ink) } ?: dash()
            }
        }
        if (s.cycle.isNotEmpty()) {
            TableRow(
                "Cycle day",
                dates.joinToString(", ") { d ->
                    val c = s.cycle[d]
                    "${weekday(d)} " + when {
                        c == null -> "unknown"
                        c.ovulation -> "day ${c.cycleDay}, ovulation, estimated"
                        c.fertile -> "day ${c.cycleDay}, fertile window"
                        else -> "day ${c.cycleDay}, ${c.phase.name.lowercase()}"
                    }
                },
            ) { d ->
                val c = s.cycle[d]
                if (c == null) dash() else Box(
                    Modifier
                        .size(26.dp)
                        .then(if (c.fertile || c.ovulation) Modifier.clip(CircleShape).background(Palette.BlushTint) else Modifier)
                        .then(if (c.ovulation) Modifier.border(1.5.dp, Palette.Rose, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        c.cycleDay.toString(),
                        style = AppType.FrameNumber,
                        color = if (c.periodDay != null) Palette.Rose else Palette.Ink,
                    )
                }
            }
        }
        Legend(SOURCES)
        if (s.cycle.values.any { it.fertile || it.ovulation }) {
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Palette.BlushTint).border(0.5.dp, Palette.FrameLine, CircleShape))
                    Text("Fertile window", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).border(1.5.dp, Palette.Rose, CircleShape))
                    Text("Ovulation, estimated", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

