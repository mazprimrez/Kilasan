package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.onedayonesecond.journal.MoveSource
import com.onedayonesecond.journal.Patterns
import com.onedayonesecond.journal.PatternsLabels
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.RecapLabels
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.SinceLast
import com.onedayonesecond.ui.body.movedDescription
import com.onedayonesecond.ui.body.vector
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.common.ClipStill
import com.onedayonesecond.ui.theme.ContactFrame
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.SmallText
import com.onedayonesecond.ui.theme.TextAction
import com.onedayonesecond.ui.theme.TonalButton
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import androidx.compose.foundation.layout.offset

/** Where the recap's links go. */
internal class RecapLinks(
    val period: (RecapPeriod) -> Unit,
    val day: (LocalDate) -> Unit,
    val settings: () -> Unit,
    val pixels: (Int) -> Unit,
    val cycle: () -> Unit,
    val play: () -> Unit,
)

/** Says when older entries are still being tagged, so a count that grows later is not a surprise. */
@Composable
internal fun TaggingNote(state: RecapUiState) {
    val progress = state.tagging ?: return
    if (progress.done) return
    SmallText(
        "Still tagging your entries: ${progress.tagged} of ${progress.total} done. Counts may grow.",
        Modifier.padding(top = 10.dp),
    )
}

/** A period still going, with too little yet: the week's small frames, why, and the recap before. */
@UnstableApi
@Composable
internal fun RecapEmpty(state: RecapUiState, p: Patterns?, links: RecapLinks) {
    val period = state.period
    val week = RecapPeriod.weekOf(minOf(state.today, period.end))
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0L..6L).forEach { offset ->
            val date = week.start.plusDays(offset)
            val clip = state.clips[date]
            val isFuture = date.isAfter(state.today)
            ContactFrame(
                kind = frameKind(clip, isFuture),
                label = RecapLabels.fullDate(date),
                stateLabel = frameState(clip, state.moods[date], isFuture),
                today = date == state.today,
                frameHeight = 38.dp,
                small = true,
                onClick = { links.day(date) },
                modifier = Modifier.width(28.dp),
            ) {
                ClipStill(clip, Modifier.fillMaxSize())
            }
        }
    }
    Text(
        PatternsWords.emptyHeading(period),
        style = AppType.Headline,
        color = Palette.Ink,
        modifier = Modifier.padding(top = 24.dp).semantics { heading() },
    )
    if (p != null) BodyText(PatternsWords.empty(p), Modifier.padding(top = 8.dp), color = Palette.Muted)
    TaggingNote(state)
    val previous = period.previous()
    TonalButton(
        "See ${PatternsLabels.possessive(previous, state.today)} recap",
        { links.period(previous) },
        Modifier.padding(top = 24.dp),
    )
}

/** A period still going: "… so far, in short", what it is counted from, and when the recap arrives. */
@Composable
internal fun RecapInProgress(state: RecapUiState, p: Patterns) {
    PatternSection(
        PatternsWords.Section(PatternsLabels.inShort(state.period, p.span), "Summary · what happened, in order."),
        first = true,
    ) {
        if (state.soFar != null) BodyText(state.soFar) else BodyText(PatternsWords.SO_FAR_PENDING, color = Palette.Muted)
    }
    MetaText2(PatternsWords.counted(p))
    TaggingNote(state)
    Text(
        PatternsWords.arrives(state.period),
        style = AppType.TitleLarge,
        color = Palette.Ink,
        modifier = Modifier.padding(top = 32.dp).semantics { heading() },
    )
    BodyText(PatternsWords.arrivesLine(state.period), Modifier.padding(top = 8.dp), color = Palette.Muted)
}

@Composable
private fun MetaText2(text: String) {
    Text(text, style = AppType.Meta, color = Palette.Muted, modifier = Modifier.padding(top = 4.dp))
}

/** The week's mood: seven frames with their mood, workout, topic and people dots, and its seconds to play. */
@UnstableApi
@Composable
internal fun WeekMood(state: RecapUiState, p: Patterns, links: RecapLinks) {
    val week = state.period as RecapPeriod.Week
    val dates = (0L..6L).map { week.start.plusDays(it) }
    val moved = state.body?.summary?.moved.orEmpty()
    PatternSection(PatternsWords.glance(p)) {
        val groups = listOf(
            "Topics" to p.topics.map { it.name to it.days.toSet() },
            "People" to p.people.map { it.name to it.days.toSet() },
        ).filter { it.second.isNotEmpty() }
        GlanceTable(dates, groups) { date, modifier ->
            val clip = state.clips[date]
            val mood = state.moods[date]
            val isFuture = date.isAfter(state.today)
            // The workout icon is Health Connect's longest session; days only in the writing show in Your body.
            val workout = moved[date]?.takeIf { state.workoutIcons && it.main.source == MoveSource.HEALTH_CONNECT }
            ContactFrame(
                kind = frameKind(clip, isFuture),
                label = RecapLabels.fullDate(date),
                stateLabel = listOfNotNull(frameState(clip, mood, isFuture), workout?.let(::movedDescription)).joinToString(", "),
                number = "%02d".format(date.dayOfMonth),
                today = date == state.today,
                mood = mood,
                workout = workout?.main?.kind?.vector(),
                frameHeight = 52.dp,
                small = true,
                onClick = { links.day(date) },
                modifier = modifier,
            ) {
                ClipStill(clip, Modifier.fillMaxSize())
            }
        }
        val clips = state.clips.size
        if (clips > 0) {
            TextAction(
                "Play this week, $clips second${if (clips == 1) "" else "s"}",
                links.play,
                Modifier.padding(top = 8.dp).offset(x = (-12).dp),
                icon = LineIcons.PlayFilled,
            )
        }
    }
    PatternsWords.weekMood(p)?.let { PatternSection(it) }
}

/** A month's mood by weekday. */
@Composable
internal fun MonthMood(p: Patterns) {
    PatternSection(PatternsWords.moodByTime(p)) {
        MoodTiles(p.moodByWeekday, { PatternsLabels.weekday(DayOfWeek.of(it), TextStyle.SHORT) }, perRow = 7, showWord = true)
    }
}

/** A year's mood by month, with the way into Year in pixels. */
@Composable
internal fun YearMood(p: Patterns, links: RecapLinks) {
    val year = p.period as RecapPeriod.Year
    val mood = PatternsWords.moodByTime(p)
    PatternSection(mood.copy(sentence = null)) {
        MoodTiles(p.moodByMonth, { PatternsLabels.monthName(it, TextStyle.NARROW) }, perRow = 6, showWord = false, total = 12)
        mood.sentence?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        LinkRow("See every day in Year in pixels", { links.pixels(year.year) }, Modifier.padding(top = 4.dp))
    }
}

/** A month's topics, each opening to its weekdays and days. */
@Composable
internal fun MonthTopics(p: Patterns, links: RecapLinks) {
    if (p.topics.isEmpty()) return
    val than = PatternsLabels.short(p.period, p.previousSpan)
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    PatternSection(PatternsWords.topics(p).copy(sentence = null)) {
        val top = p.topics.first().count
        TopicRows(
            rows = p.topics.map { t ->
                Bar(
                    t.name, t.count, t.count == top,
                    note = PatternsWords.versusBefore(t.count, t.previousDays, than),
                    description = "${t.name}, ${PatternsWords.days(t.count)}, ${PatternsWords.days(t.previousDays)} in $than",
                )
            },
            previous = p.topics.map { it.previousDays },
            open = open,
            onToggle = { label -> open = if (open == label) null else label },
        ) { bar ->
            val topic = p.topics.first { it.name == bar.label }
            WeekdayBars(topic.byWeekday, topic.name, Modifier.padding(top = 4.dp))
            PatternsWords.weekdays(topic.byWeekday)?.let {
                Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp))
            }
            DayChipRow(topic.days, onOpenDay = links.day, modifier = Modifier.padding(top = 12.dp))
        }
    }
}

/** A year's topics, month by month. */
@Composable
internal fun YearTopics(p: Patterns) {
    if (p.topics.isEmpty()) return
    val lastMonth = p.span.end.monthValue
    PatternSection(PatternsWords.topicsByMonth(p, decemberAhead = lastMonth < 12)) {
        MonthGrid(p.topics.map { it.name to it.byMonth }, lastMonth, gridMax(p))
    }
}

private fun gridMax(p: Patterns) = (p.topics.flatMap { it.byMonth } + p.people.flatMap { it.byMonth }).maxOrNull() ?: 0

@Composable
internal fun MoodAndTopics(p: Patterns) {
    val usual = p.usualMood ?: return
    if (p.moodAndTopics.isEmpty()) return
    PatternSection(PatternsWords.moodAndTopics(p)) {
        MoodTracks(p.moodAndTopics, usual)
    }
}

/** People: a strip of the month's days per person, or a grid of months for a year. */
@Composable
internal fun People(state: RecapUiState, p: Patterns, links: RecapLinks) {
    if (p.people.isEmpty()) return
    val section = PatternsWords.people(p)
    if (p.period is RecapPeriod.Year) {
        PatternSection(section.copy(sentence = null)) {
            MonthGrid(p.people.map { it.name to it.byMonth }, p.span.end.monthValue, gridMax(p))
            LinkRow("Turn off in Settings", links.settings, Modifier.padding(top = 8.dp), chevron = false)
        }
        return
    }
    val month = generateSequence(p.period.start) { d -> d.plusDays(1).takeIf { !it.isAfter(p.period.end) } }.toList()
    PatternSection(section.copy(sentence = null)) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            p.people.forEach { person ->
                StripRow(person.name, person.count) {
                    DayStrip(month, person.days.toSet(), p.writtenDays, state.today, person.name, ticks = true)
                }
            }
        }
        section.sentence?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        LinkRow("Turn off in Settings", links.settings, Modifier.padding(top = 4.dp), chevron = false)
    }
}

@Composable
internal fun WhenYouWrite(p: Patterns) {
    PatternSection(PatternsWords.whenYouWrite(p)) {
        if (p.dayPartHalves.size == 2) DayPartPairs(p.dayPartHalves) else DayPartBars(p.dayParts)
    }
}

@Composable
internal fun PlacesAndWords(p: Patterns) {
    if (p.places.isNotEmpty()) {
        PatternSection(PatternsWords.places(p).copy(footnote = "A day can have more than one place.")) { PlaceRows(p.places) }
    }
    if (p.words.isNotEmpty()) PatternSection(PatternsWords.words(p)) { WordChips(p.words) }
}

/** Since last week: topics and days moved, against the week before. The phone's counts only. */
@Composable
internal fun SinceLastWeek(state: RecapUiState, p: Patterns) {
    val moved = state.body?.let { body ->
        body.previousMovedDays?.let { before ->
            val now = body.summary.movedDays
            val days = PatternsWords.days(now)
            when {
                now > before -> SinceLast.Line(com.onedayonesecond.journal.Direction.UP, "Days you moved went up from $before to $now.")
                now < before -> SinceLast.Line(com.onedayonesecond.journal.Direction.DOWN, "Days you moved went down from $before to $now.")
                else -> SinceLast.Line(com.onedayonesecond.journal.Direction.SAME, "Days you moved stayed at $days.")
            }
        }
    }
    val lines = listOfNotNull(moved) + PatternsWords.sinceLastLines(p).take(if (moved != null) 3 else 4)
    if (lines.isEmpty()) return
    val section = PatternsWords.sinceLast(p, movedUp = moved?.direction == com.onedayonesecond.journal.Direction.UP)
    PatternSection(section) { SinceLastRows(lines) }
}

/** The page's one footer. */
@Composable
internal fun RecapFooter(period: RecapPeriod) {
    SmallText(PatternsWords.footer(period), Modifier.padding(top = 24.dp))
}
