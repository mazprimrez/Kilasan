package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.BodySummary
import com.onedayonesecond.journal.BodyWords
import com.onedayonesecond.journal.ItemSummary
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.ui.body.ActivityIcon
import java.util.Locale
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
    /** Settings › Topics to track. */
    val topics: () -> Unit = {},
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

/** A mood average resting on 2 or more days with a mood, else null ("Too few days to show"). */
internal fun moodOn(days: Collection<LocalDate>, moods: Map<LocalDate, Mood>): MoodAverage? =
    MoodAverage.of(days.mapNotNull { moods[it] })?.takeIf { it.days >= PatternsCalculator.MIN_DAYS }

/**
 * "Your week": seven frames over seven columns, then Topics, People and Your body
 * (Moved, Active kcal, Cycle day), a dot or a value under each day. Under it the cycle
 * legend, the body sentences and the way to the cycle page. No row summaries here: the
 * week's summary already covers it.
 */
@UnstableApi
@Composable
internal fun WeekGrid(state: RecapUiState, p: Patterns, letter: RecapLetter?, links: RecapLinks) {
    val week = state.period as RecapPeriod.Week
    val dates = (0L..6L).map { week.start.plusDays(it) }
    val body = state.body?.summary
    val moved = body?.moved.orEmpty()
    val locale = Locale.getDefault()
    fun weekday(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    PatternSection(PatternsWords.glance(p)) {
        val groups = mutableListOf<Pair<String, List<GlanceRow>>>()
        if (p.topics.isNotEmpty()) groups += "Topics" to p.topics.map { dotRow(it.name, it.days.toSet(), dates) }
        if (p.people.isNotEmpty()) groups += "People" to p.people.map { dotRow(it.name, it.days.toSet(), dates) }
        if (body != null) groups += "Your body" to weekBodyRows(body, dates, ::weekday)
        GlanceTable(dates, groups) { date, modifier ->
            val clip = state.clips[date]
            val mood = state.moods[date]
            val isFuture = date.isAfter(state.today)
            val workout = moved[date]?.takeIf { state.workoutIcons }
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
        if (body != null) {
            if (body.cycle.values.any { it.fertile || it.ovulation }) CycleLegend()
            // The letter's lines may replace the counted ones, but the cycle sentence is always the
            // phone's own, so it names exactly the days the Cycle day cells show.
            val lines = letter?.bodyLines?.takeIf { it.isNotEmpty() }?.let { it + listOfNotNull(BodyWords.cycleLine(body.cycle)) }
                ?: BodyWords.weekLines(body)
            lines.forEach { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
            if (body.hasCycle || body.cycle.isNotEmpty()) LinkRow("See your cycle and mood", links.cycle, Modifier.padding(top = 4.dp))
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
}

/** The week grid's body rows: the Rose activity icons (two on one day stack), active kcal, and the cycle day. */
private fun weekBodyRows(body: BodySummary, dates: List<LocalDate>, weekday: (LocalDate) -> String): List<GlanceRow> {
    val rows = mutableListOf<GlanceRow>()
    val movedDays = dates.count { it in body.moved }
    rows += GlanceRow(
        "Moved",
        movedDays,
        "Moved: " + dates.joinToString(", ") { d ->
            "${weekday(d)} " + (body.moved[d]?.activities?.joinToString(" and ") { it.name.lowercase() } ?: "no")
        },
    ) { d ->
        val activities = body.moved[d]?.activities?.distinctBy { it.kind }.orEmpty()
        if (activities.isEmpty()) {
            EmptyDot()
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                activities.take(2).forEach { ActivityIcon(it.kind, size = 20.dp) }
            }
        }
    }
    if (body.kcal.isNotEmpty()) {
        rows += GlanceRow("Active kcal", null, "Active kcal: " + dates.joinToString(", ") { "${weekday(it)} ${body.kcal[it] ?: "none"}" }) { d ->
            body.kcal[d]?.let { Text(it.toString(), style = AppType.FrameNumber, color = Palette.Ink) } ?: EmptyDot()
        }
    }
    if (body.cycle.isNotEmpty()) {
        rows += GlanceRow(
            "Cycle day",
            null,
            "Cycle day: " + dates.joinToString(", ") { d ->
                val c = body.cycle[d]
                "${weekday(d)} " + when {
                    c == null -> "unknown"
                    c.ovulation -> "day ${c.cycleDay}, ovulation, estimated"
                    c.fertile -> "day ${c.cycleDay}, fertile window"
                    else -> "day ${c.cycleDay}, ${c.phase.name.lowercase()}"
                }
            },
        ) { d ->
            val c = body.cycle[d]
            if (c == null) {
                EmptyDot()
            } else {
                Box(
                    Modifier
                        .size(24.dp)
                        .then(
                            when {
                                c.ovulation -> Modifier.clip(CircleShape).background(Palette.BlushTint).border(2.dp, Palette.Rose, CircleShape)
                                c.fertile -> Modifier.clip(CircleShape).background(Palette.BlushTint).border(1.dp, Palette.FrameLine, CircleShape)
                                else -> Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(c.cycleDay.toString(), style = AppType.FrameNumber, color = if (c.periodDay != null) Palette.Rose else Palette.Ink)
                }
            }
        }
    }
    return rows
}

/** "◌ Fertile window  ◎ Ovulation, estimated" under the week grid. */
@Composable
private fun CycleLegend() {
    Row(
        Modifier.padding(top = 12.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Palette.BlushTint).border(1.dp, Palette.FrameLine, CircleShape))
            Text("Fertile window", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(Palette.BlushTint).border(2.dp, Palette.Rose, CircleShape))
            Text("Ovulation, estimated", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** The week's mood, then its good and harder days. */
@Composable
internal fun WeekMood(p: Patterns, letter: RecapLetter?) {
    val section = PatternsWords.weekMood(p) ?: return
    PatternSection(section) { MoodDriversBlock(letter?.moodDrivers, Modifier.padding(top = 0.dp)) }
}

/** A month's mood by weekday, then its good and harder days. */
@Composable
internal fun MonthMood(p: Patterns, letter: RecapLetter?) {
    val section = PatternsWords.moodByTime(p)
    PatternSection(section.copy(sentence = null)) {
        MoodTiles(p.moodByWeekday, { PatternsLabels.weekday(DayOfWeek.of(it), TextStyle.SHORT) }, perRow = 7, showWord = true)
        section.sentence?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        MoodDriversBlock(letter?.moodDrivers)
    }
}

/** A year's mood by month, the way into Year in pixels, then its good and harder days. */
@Composable
internal fun YearMood(p: Patterns, letter: RecapLetter?, links: RecapLinks) {
    val year = p.period as RecapPeriod.Year
    val mood = PatternsWords.moodByTime(p)
    PatternSection(mood.copy(sentence = null)) {
        MoodTiles(p.moodByMonth, { PatternsLabels.monthName(it, TextStyle.NARROW) }, perRow = 6, showWord = false, total = 12)
        mood.sentence?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        LinkRow("See every day in Year in pixels", { links.pixels(year.year) }, Modifier.padding(top = 4.dp))
        MoodDriversBlock(letter?.moodDrivers)
    }
}

/** Topic rows: days, mood, the change against the span before, and the summary from the letter. */
private fun topicRows(p: Patterns, letter: RecapLetter?, withDetail: Boolean): List<RecapRowData> {
    val than = PatternsLabels.short(p.period, p.previousSpan)
    return p.topics.map { t ->
        RecapRowData(
            key = "topic:${t.name}",
            name = t.name,
            days = t.count,
            average = moodOn(t.days, p.moods),
            sub = PatternsWords.versusSub(t.count, t.previousDays, than),
            spokenSub = PatternsWords.versusBefore(t.count, t.previousDays, than).replaceFirstChar { it.lowercase() },
            summary = letter?.summaryOf(ItemSummary.KIND_TOPIC, t.name),
            hasDetail = withDetail,
        )
    }
}

/**
 * A month's topics and their mood, one row each, most days first. A row opens to
 * what it was about, its weekdays and its days. A theme that came up often but isn't
 * tracked ends the section with a card offering to track it.
 */
@Composable
internal fun MonthTopics(
    state: RecapUiState,
    p: Patterns,
    letter: RecapLetter?,
    links: RecapLinks,
    onTrack: (TopicRules.Suggestion) -> Unit,
    onNotNow: (TopicRules.Suggestion) -> Unit,
) {
    val suggestion = state.suggestions.firstOrNull()
    if (p.topics.isEmpty() && suggestion == null) return
    val section = PatternsWords.topicsWithMood(p)
    PatternSection(section.copy(sentence = null)) {
        if (p.topics.isNotEmpty()) {
            RecapRowList(topicRows(p, letter, withDetail = true).asItems(), p.usualMood) { row ->
                val topic = p.topics.first { "topic:${it.name}" == row.key }
                WeekdayBars(topic.byWeekday, topic.name)
                PatternsWords.weekdays(topic.byWeekday)?.let {
                    Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp))
                }
                DayChipRow(topic.days, onOpenDay = links.day, modifier = Modifier.padding(top = 12.dp))
            }
            RecapListNote(p.usualMood, TOPIC_RULE)
            section.sentence?.let { Text(it, style = AppType.Meta, color = Palette.Ink, modifier = Modifier.padding(top = 12.dp)) }
        }
        suggestion?.let { SuggestionCard(it, onTrack = { onTrack(it) }, onNotNow = { onNotNow(it) }) }
    }
}

/** A year's topics, month by month (the heat grid stays as it is). */
@Composable
internal fun YearTopics(p: Patterns) {
    if (p.topics.isEmpty()) return
    val lastMonth = p.span.end.monthValue
    PatternSection(PatternsWords.topicsByMonth(p, decemberAhead = lastMonth < 12)) {
        MonthGrid(p.topics.map { it.name to it.byMonth }, lastMonth, gridMax(p))
    }
}

private fun gridMax(p: Patterns) = (p.topics.flatMap { it.byMonth } + p.people.flatMap { it.byMonth }).maxOrNull() ?: 0

/** A year's Mood and topics: the same rows, opening to what each topic was about. */
@Composable
internal fun YearMoodAndTopics(p: Patterns, letter: RecapLetter?) {
    if (p.topics.isEmpty()) return
    PatternSection(PatternsWords.moodAndTopics(p).copy(footnote = null)) {
        RecapRowList(topicRows(p, letter, withDetail = false).asItems(), p.usualMood)
        RecapListNote(p.usualMood, TOPIC_RULE)
    }
}

/**
 * People: one row each, with when they come up ("Sundays", "Every month"), the mood on
 * those days, and the days. A row opens to what you did or talked about, then the
 * month's days (a year: the twelve months).
 */
@Composable
internal fun People(state: RecapUiState, p: Patterns, letter: RecapLetter?, links: RecapLinks) {
    if (p.people.isEmpty()) return
    val section = PatternsWords.people(p)
    val year = p.period is RecapPeriod.Year
    val lastMonth = p.span.end.monthValue
    val rows = p.people.map { person ->
        RecapRowData(
            key = "person:${person.name}",
            name = person.name,
            days = person.count,
            average = moodOn(person.days, p.moods),
            sub = if (year) PatternsWords.monthsTheyComeUp(person.byMonth, lastMonth) else PatternsWords.whenTheyComeUp(person.days),
            summary = letter?.summaryOf(ItemSummary.KIND_PERSON, person.name),
            hasDetail = true,
        )
    }
    val month = generateSequence(p.period.start) { d -> d.plusDays(1).takeIf { !it.isAfter(p.period.end) } }.toList()
    PatternSection(section.copy(sentence = null)) {
        RecapRowList(rows.asItems(), p.usualMood) { row ->
            val person = p.people.first { "person:${it.name}" == row.key }
            if (year) {
                MonthGrid(listOf("" to person.byMonth), lastMonth, gridMax(p), nameWidth = 0.dp)
            } else {
                DayStrip(month, person.days.toSet(), p.writtenDays, state.today, person.name, ticks = true)
            }
        }
        RecapListNote(p.usualMood, PERSON_RULE)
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
