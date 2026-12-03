package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.onedayonesecond.journal.ActivityKind
import com.onedayonesecond.journal.DriverBullet
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.MoodDrivers
import com.onedayonesecond.journal.MoodWords
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.ui.body.ActivityIcon
import com.onedayonesecond.ui.body.MoodAxisFaces
import com.onedayonesecond.ui.body.MoodTrackCell
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.TextAction

/** The label column of topics and people; activities need a little more for their time. */
internal val RowLabelWidth = 132.dp
internal val ActivityLabelWidth = 148.dp
private val CountWidth = 36.dp
private val ColumnGap = 12.dp

private val CountStyle = AppType.Value.copy(fontSize = 16.sp, lineHeight = 24.sp)
private val SummaryStyle = AppType.Meta.copy(fontSize = 13.sp, lineHeight = 18.sp)
private val HeaderStyle = AppType.LabelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)

/**
 * One row of a topic, activity or person list. [days] is the number of days it came
 * up on (it counts once a day). [average] is the mood on those days; null when fewer
 * than 2 had a mood. [summary] and [hasDetail] make it open; [aggregate] rows (Days you
 * moved, Other days) never do.
 */
internal data class RecapRowData(
    val key: String,
    val name: String,
    val days: Int,
    val average: MoodAverage?,
    val sub: String? = null,
    /** Read after the day count: "3 more than 1–16 October". */
    val spokenSub: String? = sub,
    val summary: String? = null,
    val hasDetail: Boolean = false,
    val icon: ActivityKind? = null,
    val aggregate: Boolean = false,
) {
    val expandable: Boolean get() = !aggregate && (summary != null || hasDetail)
}

/** A list's item: a row, or a small group label ("By activity"). */
internal sealed interface RecapListItem {
    data class Item(val row: RecapRowData) : RecapListItem
    data class Group(val label: String) : RecapListItem
}

internal fun List<RecapRowData>.asItems(): List<RecapListItem> = map { RecapListItem.Item(it) }

/** What a screen reader hears for a whole row: "Work: 7 days, 3 more than 1–16 October, average mood below your usual". */
internal fun RecapRowData.spoken(usual: MoodAverage?): String = buildString {
    append(name).append(": ").append(PatternsWords.days(days))
    spokenSub?.takeIf { it.isNotBlank() }?.let { append(", ").append(it) }
    append(", ")
    if (average == null || usual == null) {
        append("too few days with a mood to show")
    } else {
        append("average mood ").append(MoodWords.relative(average.average, usual.average))
    }
}

/**
 * The one list of topics, activities and people: name and sub-line, the mood track,
 * and the days. Every row with a summary or detail opens on tap, collapsed at first;
 * rows open independently and stay open while the recap is open.
 */
@Composable
internal fun RecapRowList(
    items: List<RecapListItem>,
    usual: MoodAverage?,
    modifier: Modifier = Modifier,
    labelWidth: Dp = RowLabelWidth,
    detail: @Composable (RecapRowData) -> Unit = {},
) {
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.Bottom) {
            Spacer(Modifier.width(labelWidth + ColumnGap))
            if (usual != null) MoodAxisFaces(Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            Text("Days", style = HeaderStyle, color = Palette.Muted, textAlign = TextAlign.End, modifier = Modifier.width(CountWidth))
        }
        items.forEach { item ->
            when (item) {
                is RecapListItem.Group -> Text(
                    item.label,
                    style = AppType.Label,
                    color = Palette.Muted,
                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
                )
                is RecapListItem.Item -> {
                    val row = item.row
                    val expanded = row.key in open
                    RecapRow(row, usual, expanded, labelWidth) {
                        open = if (expanded) open - row.key else open + row.key
                    }
                    if (expanded) {
                        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("open:${row.key}")) {
                            row.summary?.let {
                                Text(
                                    it,
                                    style = SummaryStyle,
                                    color = Palette.Muted,
                                    modifier = Modifier.padding(top = 4.dp).testTag("summary:${row.key}"),
                                )
                            }
                            if (row.hasDetail) Column(Modifier.padding(top = 12.dp).testTag("detail:${row.key}")) { detail(row) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapRow(row: RecapRowData, usual: MoodAverage?, expanded: Boolean, labelWidth: Dp, onToggle: () -> Unit) {
    val spoken = row.spoken(usual)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .heightIn(min = 48.dp)
            .drawBehind { drawLine(Palette.Hairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
            .then(if (row.expandable) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier)
            .testTag("row:${row.key}")
            .clearAndSetSemantics {
                contentDescription = spoken
                if (row.expandable) {
                    role = Role.Button
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(labelWidth).padding(vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                row.icon?.let { ActivityIcon(it, size = 24.dp, modifier = Modifier.padding(end = 6.dp)) }
                Text(row.name, style = AppType.Meta, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (row.sub != null || row.expandable) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("subline:${row.key}")) {
                    row.sub?.let {
                        Text(
                            it,
                            style = AppType.Small,
                            color = Palette.Muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (row.expandable) {
                        Icon(
                            if (expanded) LineIcons.ChevronUp else LineIcons.ChevronDown,
                            contentDescription = null,
                            tint = Palette.Muted,
                            modifier = Modifier.padding(start = 2.dp).size(16.dp).testTag("chevron:${row.key}"),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(ColumnGap))
        if (usual != null) {
            MoodTrackCell(row.average, usual, Modifier.weight(1f).fillMaxHeight())
        } else {
            Spacer(Modifier.weight(1f))
        }
        Text(
            row.days.toString(),
            style = CountStyle,
            color = Palette.Ink,
            textAlign = TextAlign.End,
            modifier = Modifier.width(CountWidth),
        )
    }
}

/**
 * The note under every list: what the line, the dots and the number mean, and the
 * list's own rule ("A topic counts once a day, however many entries mention it.").
 */
@Composable
internal fun RecapListNote(usual: MoodAverage?, rule: String, modifier: Modifier = Modifier) {
    val line = usual?.let {
        "The line is your usual mood, the average of all ${PatternsWords.days(it.days)} with a mood " +
            "(${it.mood.label.lowercase()}). Filled dot: above it; hollow: below. The number is days. "
    } ?: "The number is days. "
    Text(line + rule, style = AppType.Small, color = Palette.Muted, modifier = modifier.padding(top = 8.dp))
}

internal const val TOPIC_RULE = "A topic counts once a day, however many entries mention it."
internal const val PERSON_RULE = "A name counts once a day."
internal const val ACTIVITY_RULE = "Mood shows once a row has 2 or more days with a mood."

/**
 * "What your good days had" and "What your harder days had", at the end of the Mood
 * section. A side with fewer than 2 days says so instead of inventing bullets.
 */
@Composable
internal fun MoodDriversBlock(drivers: MoodDrivers?, modifier: Modifier = Modifier) {
    drivers ?: return
    Column(modifier.padding(top = 16.dp).testTag("moodDrivers")) {
        DriverSide("What your good days had", drivers.goodDays, drivers.good, filled = true, emptyLine = "Not enough good days to compare yet.")
        DriverSide(
            "What your harder days had",
            drivers.harderDays,
            drivers.harder,
            filled = false,
            emptyLine = "Not enough harder days to compare yet.",
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            "From what you wrote on those days, and Health Connect.",
            style = AppType.Small,
            color = Palette.Muted,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun DriverSide(
    title: String,
    days: Int,
    bullets: List<DriverBullet>,
    filled: Boolean,
    emptyLine: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            if (days > 0) "$title · ${PatternsWords.days(days)}" else title,
            style = AppType.Label,
            color = Palette.Ink,
            modifier = Modifier.semantics { heading() },
        )
        if (days < 2 || bullets.isEmpty()) {
            Text(emptyLine, style = AppType.Meta, color = Palette.Muted, modifier = Modifier.padding(top = 6.dp))
            return
        }
        Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            bullets.forEach { b ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).then(dot(filled)))
                    Text(
                        b.text.replaceFirstChar { it.uppercaseChar() }.let { if (it.endsWith(".")) it else "$it." },
                        style = AppType.Meta,
                        color = Palette.Ink,
                        modifier = Modifier.padding(start = 10.dp),
                    )
                }
            }
        }
    }
}

private fun dot(filled: Boolean): Modifier =
    if (filled) {
        Modifier.background(Palette.Rose)
    } else {
        Modifier.drawBehind { drawCircle(Palette.Muted, size.minDimension / 2 - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx())) }
    }

/** "Side projects came up on 5 days but isn't a topic yet. Track it from now on?" */
@Composable
internal fun SuggestionCard(
    suggestion: TopicRules.Suggestion,
    onTrack: () -> Unit,
    onNotNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.BlushTint)
            .padding(16.dp),
    ) {
        Text(
            buildAnnotatedString {
                pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                append(suggestion.name)
                pop()
                append(" came up on ${PatternsWords.days(suggestion.days)} but isn't a topic yet. Track it from now on?")
            },
            style = AppType.Meta,
            color = Palette.Ink,
        )
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            RoseButton("Track it", onTrack)
            TextAction("Not now", onNotNow, Modifier.padding(start = 8.dp))
        }
    }
}
