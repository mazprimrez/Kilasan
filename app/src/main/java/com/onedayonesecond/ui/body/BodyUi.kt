package com.onedayonesecond.ui.body

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.onedayonesecond.journal.Activity
import com.onedayonesecond.journal.ActivityKind
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.MoodWords
import com.onedayonesecond.journal.MovedDay
import com.onedayonesecond.journal.WorkoutIcon
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MoodFace
import com.onedayonesecond.data.Mood
import com.onedayonesecond.ui.theme.Palette

fun WorkoutIcon.vector(): ImageVector = when (this) {
    WorkoutIcon.STRENGTH -> LineIcons.Strength
    WorkoutIcon.RUNNING -> LineIcons.Running
    WorkoutIcon.WALKING -> LineIcons.Walking
    WorkoutIcon.SWIMMING -> LineIcons.Swimming
    WorkoutIcon.CYCLING -> LineIcons.Cycling
    WorkoutIcon.YOGA -> LineIcons.Yoga
    WorkoutIcon.PULSE -> LineIcons.Pulse
}

fun ActivityKind.vector(): ImageVector = icon.vector()

/** What a screen reader hears for a day's movement: "Moved: swimming, 60 minutes". */
fun movedDescription(day: MovedDay): String = activityDescription(day.main)

fun activityDescription(a: Activity): String {
    val minutes = a.minutes?.let { ", $it minutes" }.orEmpty()
    return "Moved: ${a.name.lowercase()}$minutes"
}

/**
 * An activity's line icon in Rose: movement has one look, whatever its source. The
 * glyph is three quarters of [size] ([size] 24 dp holds an 18 dp icon).
 */
@Composable
fun ActivityIcon(kind: ActivityKind, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(kind.vector(), contentDescription = null, tint = Palette.Rose, modifier = Modifier.size(size * 0.75f))
    }
}

/** A day cell: solid Rose when the user moved, pale when not. */
@Composable
fun MovedSquare(moved: Boolean, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Box(
        modifier.size(size).drawBehind {
            drawRoundRect(if (moved) Palette.Rose else Palette.Hairline, cornerRadius = CornerRadius(2.dp.toPx()))
        },
    )
}

/** "■ Moved  ■ Didn't move". */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MovedLegend(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.FlowRow(
        modifier.padding(top = 12.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(true to "Moved", false to "Didn't move").forEach { (moved, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                MovedSquare(moved)
                Text(label, style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

/** One row of a [MoodTrack]. [average] null means too few days to show. */
data class TrackRow(
    val label: String,
    val days: Int,
    val average: MoodAverage?,
    /** Said before the day count, e.g. "days 6–15". */
    val detail: String? = null,
)

/**
 * The one mood chart: each row's average mood as a dot on a track, against the usual
 * mood (a thin rule). A filled Rose dot sits above the usual, a hollow Muted one below.
 * 112 dp of labels, 18 dp faces on the axis, a 2 dp track, a 1 dp rule, 14 dp dots.
 */
@Composable
fun MoodTrack(rows: List<TrackRow>, usual: MoodAverage, modifier: Modifier = Modifier) {
    val labelWidth = 112.dp
    val gap = 12.dp
    Column(modifier) {
        Row(Modifier.padding(bottom = 8.dp).clearAndSetSemantics { }) {
            Spacer(Modifier.width(labelWidth + gap))
            MoodAxisFaces(Modifier.weight(1f))
        }
        rows.forEach { row ->
            val sub = MoodWords.subLine(row.days, row.average, usual).let { line -> row.detail?.let { "$it · $line" } ?: line }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .drawBehind { drawLine(Palette.Hairline, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }
                    .clearAndSetSemantics {
                        contentDescription = buildString {
                            append(row.label).append(": ").append(sub)
                            row.average?.let { append(", average mood ").append(it.mood.label.lowercase()) }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(labelWidth).padding(top = 10.dp, bottom = 10.dp)) {
                    Text(row.label, style = AppType.Meta, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(sub, style = AppType.Small, color = Palette.Muted)
                }
                Spacer(Modifier.width(gap))
                MoodTrackCell(row.average, usual, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Row(Modifier.clearAndSetSemantics { }) {
            Spacer(Modifier.width(labelWidth + gap))
            UsualMarker(usual, Modifier.weight(1f))
        }
    }
}

/** The track's horizontal inset, so the faces and dots at either end aren't clipped. */
private val TrackInset = 9.dp

private fun trackFraction(score: Double) = ((score - 1) / 4).toFloat().coerceIn(0f, 1f)

/** The five muted faces that are a mood track's axis, rough on the left. */
@Composable
fun MoodAxisFaces(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.height(20.dp).clearAndSetSemantics { }) {
        val track = maxWidth - TrackInset * 2
        Mood.entries.forEach { mood ->
            MoodFace(
                mood,
                size = 18.dp,
                color = Palette.Muted,
                modifier = Modifier.offset(x = TrackInset + track * trackFraction(mood.score.toDouble()) - 9.dp),
            )
        }
    }
}

/**
 * One row's track: a rule at the usual mood and a line to a dot at [average], filled
 * Rose above the usual, hollow Muted below. Null [average]: "Too few days to show".
 */
@Composable
fun MoodTrackCell(average: MoodAverage?, usual: MoodAverage, modifier: Modifier = Modifier) {
    if (average == null) {
        Box(modifier, contentAlignment = Alignment.CenterStart) {
            Text("Too few days", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = TrackInset))
        }
        return
    }
    // A 24 dp BlushTint pill, a 1 dp rule at the usual mood, a 16 dp dot: filled Rose above, hollow Muted below.
    Canvas(modifier.heightIn(min = 24.dp)) {
        val left = TrackInset.toPx()
        val width = size.width - left * 2
        val mid = size.height / 2
        val pill = 24.dp.toPx()
        val usualX = left + width * trackFraction(usual.average)
        val dotX = left + width * trackFraction(average.average)
        val above = average.average > usual.average
        drawRoundRect(
            Palette.BlushTint,
            Offset(0f, mid - pill / 2),
            androidx.compose.ui.geometry.Size(size.width, pill),
            androidx.compose.ui.geometry.CornerRadius(pill / 2),
        )
        drawLine(Palette.FrameLine, Offset(usualX, mid - pill / 2), Offset(usualX, mid + pill / 2), 1.dp.toPx())
        if (above) {
            drawCircle(Palette.Rose, 8.dp.toPx(), Offset(dotX, mid))
        } else {
            drawCircle(Palette.Paper, 8.dp.toPx(), Offset(dotX, mid))
            drawCircle(Palette.Muted, 7.dp.toPx(), Offset(dotX, mid), style = Stroke(2.dp.toPx()))
        }
    }
}

/** The tick and "usual: neutral" under a mood track. */
@Composable
fun UsualMarker(usual: MoodAverage, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clearAndSetSemantics { }) {
        val track = maxWidth - TrackInset * 2
        val x = TrackInset + track * trackFraction(usual.average)
        Box(Modifier.offset(x = x - 0.5.dp).width(1.dp).height(10.dp).drawBehind { drawRect(Palette.Ink) })
        Text(
            "usual: ${usual.mood.label.lowercase()}",
            style = AppType.Small,
            color = Palette.Muted,
            modifier = Modifier.padding(top = 12.dp).offset(x = (x - 36.dp).coerceIn(0.dp, maxWidth - 88.dp)),
        )
    }
}
