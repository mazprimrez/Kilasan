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
import androidx.compose.ui.graphics.PathEffect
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
import com.onedayonesecond.journal.MoveSource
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

/** What a screen reader hears for a day's movement: "Moved: swimming, 60 minutes, from Health Connect". */
fun movedDescription(day: MovedDay): String = activityDescription(day.main)

fun activityDescription(a: Activity): String {
    val minutes = a.minutes?.let { ", $it minutes" }.orEmpty()
    val source = if (a.source == MoveSource.HEALTH_CONNECT) "from Health Connect" else "from your writing"
    return "Moved: ${a.name.lowercase()}$minutes, $source"
}

/**
 * An activity's icon in its source's look: Rose for Health Connect, Muted Plum inside a
 * dashed ring for one known only from the writing.
 */
@Composable
fun ActivityIcon(kind: ActivityKind, source: MoveSource, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    val fromWriting = source == MoveSource.WRITING
    Box(
        modifier
            .size(size)
            .then(
                if (fromWriting) {
                    Modifier.drawBehind {
                        drawCircle(
                            Palette.Muted,
                            radius = this.size.minDimension / 2 - 0.5.dp.toPx(),
                            style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))),
                        )
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            kind.vector(),
            contentDescription = null,
            tint = if (fromWriting) Palette.Muted else Palette.Rose,
            modifier = Modifier.size(if (fromWriting) size * 0.62f else size),
        )
    }
}

/** A small square in a source's look: filled Rose, dashed Muted Plum, or an empty hairline. */
enum class SourceLook { HEALTH_CONNECT, WRITING, NONE }

@Composable
fun SourceSquare(look: SourceLook, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Box(
        modifier.size(size).drawBehind {
            val r = CornerRadius(2.dp.toPx())
            when (look) {
                SourceLook.HEALTH_CONNECT -> drawRoundRect(Palette.Rose, cornerRadius = r)
                SourceLook.WRITING -> drawRoundRect(
                    Palette.Muted,
                    topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(this.size.width - 1.dp.toPx(), this.size.height - 1.dp.toPx()),
                    cornerRadius = r,
                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx()))),
                )
                SourceLook.NONE -> drawRoundRect(Palette.Hairline, cornerRadius = r)
            }
        },
    )
}

/** "■ From Health Connect  ⬚ Only in your writing", and whatever else a chart needs. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Legend(items: List<Pair<SourceLook, String>>, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.FlowRow(
        modifier.padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { (look, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceSquare(look)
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
    val inset = 9.dp
    fun fraction(score: Double) = ((score - 1) / 4).toFloat().coerceIn(0f, 1f)
    Column(modifier) {
        Row(Modifier.padding(bottom = 8.dp).clearAndSetSemantics { }) {
            Spacer(Modifier.width(labelWidth + gap))
            BoxWithConstraints(Modifier.weight(1f).height(20.dp)) {
                val track = maxWidth - inset * 2
                Mood.entries.forEach { mood ->
                    MoodFace(
                        mood,
                        size = 18.dp,
                        color = Palette.Muted,
                        modifier = Modifier.offset(x = inset + track * fraction(mood.score.toDouble()) - 9.dp),
                    )
                }
            }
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
                if (row.average == null) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        Text("Too few days to show", style = AppType.Small, color = Palette.Muted, modifier = Modifier.padding(start = inset))
                    }
                } else {
                    val average = row.average
                    Canvas(Modifier.weight(1f).fillMaxHeight()) {
                        val left = inset.toPx()
                        val width = size.width - left * 2
                        val mid = size.height / 2
                        val usualX = left + width * fraction(usual.average)
                        val dotX = left + width * fraction(average.average)
                        val above = average.average > usual.average
                        drawLine(Palette.Hairline, Offset(left, mid), Offset(left + width, mid), 2.dp.toPx())
                        drawLine(Palette.Ink, Offset(usualX, 0f), Offset(usualX, size.height), 1.dp.toPx())
                        drawLine(if (above) Palette.Rose else Palette.Muted, Offset(usualX, mid), Offset(dotX, mid), 2.dp.toPx())
                        if (above) {
                            drawCircle(Palette.Rose, 7.dp.toPx(), Offset(dotX, mid))
                        } else {
                            drawCircle(Palette.Paper, 7.dp.toPx(), Offset(dotX, mid))
                            drawCircle(Palette.Muted, 6.25.dp.toPx(), Offset(dotX, mid), style = Stroke(1.5.dp.toPx()))
                        }
                    }
                }
            }
        }
        Row(Modifier.clearAndSetSemantics { }) {
            Spacer(Modifier.width(labelWidth + gap))
            BoxWithConstraints(Modifier.weight(1f)) {
                val track = maxWidth - inset * 2
                val x = inset + track * fraction(usual.average)
                Box(Modifier.offset(x = x - 0.5.dp).width(1.dp).height(10.dp).drawBehind { drawRect(Palette.Ink) })
                Text(
                    "usual: ${usual.mood.label.lowercase()}",
                    style = AppType.Small,
                    color = Palette.Muted,
                    modifier = Modifier.padding(top = 12.dp).offset(x = (x - 36.dp).coerceIn(0.dp, maxWidth - 88.dp)),
                )
            }
        }
    }
}
