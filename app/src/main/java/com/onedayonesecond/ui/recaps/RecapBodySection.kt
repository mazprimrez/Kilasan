package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.ActivityCount
import com.onedayonesecond.journal.BodySummary
import com.onedayonesecond.journal.BodyWords
import com.onedayonesecond.journal.ItemSummary
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.MoodGroup
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.ui.body.MoodTrack
import com.onedayonesecond.ui.body.MovedLegend
import com.onedayonesecond.ui.body.MovedSquare
import com.onedayonesecond.ui.body.TrackRow
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.MoodFace
import com.onedayonesecond.ui.theme.Palette
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** The year's per-month bars: one tint for every month, the busiest in Rose. */
private val MonthBar = Color(0xFFE58AAB)

/**
 * "Your body" for a month or a year: how you moved, active calories and the cycle, next
 * to your mood. Movement has one look, whatever its source. The week shows its body in
 * the day grid instead. The heading is the letter's finding when it has one; every
 * number is the phone's.
 */
@Composable
internal fun YourBody(state: RecapUiState, letter: RecapLetter?, links: RecapLinks) {
    if (state.period is RecapPeriod.Week) return
    val body = state.body ?: return
    val s = body.summary
    val heading = letter?.bodyFinding?.takeIf { it.isNotBlank() } ?: BodyWords.heading(s)
    val section = PatternsWords.Section(heading, "Your body · how you moved, active calories and your cycle, next to your mood.")
    PatternSection(section) {
        Text(BodyWords.coverage(state.period, s, body.cycleFrom), style = AppType.Meta, color = Palette.Muted)
        LongerBody(state.period, s, state.moods, letter)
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

/** "4 h 5 min", "52 min", "8 h". */
internal fun duration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m min"
        m == 0 -> "$h h"
        else -> "$h h $m min"
    }
}

/** One row per activity: Rose icon, total time, mood on its days, days, and the letter's summary. */
internal fun activityRows(activities: List<ActivityCount>, moods: Map<LocalDate, Mood>, letter: RecapLetter?): List<RecapRowData> =
    activities.map { a ->
        RecapRowData(
            key = "activity:${a.name}",
            name = a.name,
            days = a.days,
            average = moodOn(a.dates, moods),
            sub = a.minutes?.let(::duration),
            spokenSub = a.minutes?.let { "${duration(it)} in all" },
            summary = letter?.summaryOf(ItemSummary.KIND_ACTIVITY, a.name),
            icon = a.kind,
        )
    }

@Composable
private fun LongerBody(period: RecapPeriod, s: BodySummary, moods: Map<LocalDate, Mood>, letter: RecapLetter?) {
    val usual = s.usual
    val year = period is RecapPeriod.Year

    if (s.movedDays > 0) {
        if (year) {
            SubHeading("Days you moved, per month")
            val lastMonth = s.dates.lastOrNull()?.monthValue ?: 12
            val byMonth = (1..12).map { m -> s.moved.keys.count { it.monthValue == m } }
            MovedPerMonth(byMonth, lastMonth, s, moods)
            Sentence(BodyWords.busiestMonth(byMonth))
            Spacer(Modifier.height(16.dp))
            if (usual != null && s.movedVsOther.any { it.average != null }) {
                MoodTrack(s.movedVsOther.map { TrackRow(it.label, it.count, it.average) }, usual)
                Text(BodyWords.usualLine(usual), style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(top = 8.dp))
            }
            if (s.activities.isNotEmpty()) {
                SubHeading("How you moved")
                Text(
                    "Days of each activity and your mood on them.",
                    style = AppType.Meta,
                    color = Palette.Muted,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                RecapRowList(
                    activityRows(s.activities, moods, letter).asItems(),
                    usual,
                    Modifier.testTag("howYouMoved"),
                    labelWidth = ActivityLabelWidth,
                )
                RecapListNote(usual, ACTIVITY_RULE)
            }
        } else {
            SubHeading("Days you moved")
            MovedStrip(s)
            MovedLegend()
            Sentence(BodyWords.moved(s))
            SubHeading("How you moved")
            Text(
                "Days of each activity and your mood on them.",
                style = AppType.Meta,
                color = Palette.Muted,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            val moved = s.movedVsOther.getOrNull(0)
            val other = s.movedVsOther.getOrNull(1)
            val items = buildList {
                add(RecapListItem.Item(aggregateRow("Days you moved", s.movedDays, moved)))
                add(RecapListItem.Item(aggregateRow("Other days", s.dates.size - s.movedDays, other)))
                if (s.activities.isNotEmpty()) {
                    add(RecapListItem.Group("By activity"))
                    addAll(activityRows(s.activities, moods, letter).asItems())
                }
            }
            RecapRowList(items, usual, Modifier.testTag("howYouMoved"), labelWidth = ActivityLabelWidth)
            RecapListNote(usual, ACTIVITY_RULE)
            Sentence(BodyWords.bothCount(s))
        }
    }

    if (s.kcalGroups.isNotEmpty() && usual != null) {
        SubHeading("Active calories")
        MoodTrack(s.kcalGroups.map { TrackRow(it.label, it.count, it.average) }, usual)
        Sentence(BodyWords.kcal(s))
    }

    if (s.hasCycle && usual != null) {
        SubHeading("Your cycle")
        val rows = s.phases.map { phase ->
            val cycleDays = s.cycle.filter { phase.row.holds(it.value) && it.value.countable }.values.map { it.cycleDay }
            val detail = when {
                year || cycleDays.isEmpty() -> null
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

/** "Days you moved" / "Other days": every day of the group counts; the mood rests on the ones with a mood. No summary. */
private fun aggregateRow(label: String, days: Int, group: MoodGroup?) = RecapRowData(
    key = "aggregate:$label",
    name = label,
    days = days,
    average = group?.average,
    sub = "${group?.count ?: 0} with a mood",
    aggregate = true,
)

/** Every day of the month as a cell: solid Rose when you moved, pale when not. */
@Composable
private fun MovedStrip(s: BodySummary) {
    val dates = s.dates
    val description = "Days you moved: " + dates.filter { it in s.moved }.joinToString(", ") { day ->
        "${day.dayOfMonth}: " + s.moved.getValue(day).activities.joinToString(" and ") { it.name.lowercase() }
    }
    Column(Modifier.testTag("movedStrip").clearAndSetSemantics { contentDescription = description }) {
        Row(Modifier.fillMaxWidth().height(20.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dates.forEach { date -> MovedSquare(date in s.moved, Modifier.weight(1f).fillMaxHeight()) }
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

/**
 * One row per month so far: the name, a bar of days moved (one tint; the busiest month
 * in Rose), the days, and that month's average mood face.
 */
@Composable
private fun MovedPerMonth(byMonth: List<Int>, lastMonth: Int, s: BodySummary, moods: Map<LocalDate, Mood>) {
    val max = byMonth.maxOrNull()?.coerceAtLeast(1) ?: 1
    val locale = Locale.getDefault()
    val inSpan = s.dates.toSet()
    Column(Modifier.testTag("movedPerMonth")) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics { }) {
            Spacer(Modifier.weight(1f))
            Text("Days", style = AppType.LabelSmall, color = Palette.Muted, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
            Text("Mood", style = AppType.LabelSmall, color = Palette.Muted, textAlign = TextAlign.Center, modifier = Modifier.width(40.dp))
        }
        (1..lastMonth).forEach { m ->
            val short = java.time.Month.of(m).getDisplayName(TextStyle.SHORT, locale)
            val days = byMonth[m - 1]
            val mood = MoodAverage.of(moods.filterKeys { it.monthValue == m && it in inSpan }.values)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp)
                    .testTag("month:$m")
                    .clearAndSetSemantics {
                        contentDescription = "$short: moved on ${PatternsWords.days(days)}" +
                            (mood?.let { ", mood ${it.mood.label.lowercase()}" } ?: ", no mood")
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(short.take(3), style = AppType.Meta, color = Palette.Ink, modifier = Modifier.width(40.dp))
                Box(Modifier.weight(1f).height(10.dp)) {
                    if (days > 0) {
                        Box(
                            Modifier
                                .fillMaxWidth(days.toFloat() / max)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (days == max) Palette.Rose else MonthBar),
                        )
                    } else {
                        Box(Modifier.width(2.dp).fillMaxHeight().background(Palette.Hairline))
                    }
                }
                Text(days.toString(), style = AppType.Value, color = Palette.Ink, textAlign = TextAlign.End, modifier = Modifier.width(36.dp))
                Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                    mood?.let { MoodFace(it.mood, size = 24.dp, color = Palette.Rose) }
                }
            }
        }
    }
}
