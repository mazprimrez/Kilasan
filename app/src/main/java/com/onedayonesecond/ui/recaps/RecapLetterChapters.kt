package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.Direction
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.Palette
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * The letter at the end of a recap: "A note for you", then "Something to try". An
 * older letter without suggestions shows its question instead, if it had one.
 */
@Composable
internal fun LetterSection(period: RecapPeriod, letter: RecapLetter, name: String) {
    if (letter.note.isNotEmpty()) {
        PatternSection(PatternsWords.Section("A note for you", "Letter · written from your own entries.")) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (name.isNotBlank()) BodyText("Dear ${name.trim()},")
                // The page writes the greeting itself; one the model added anyway is dropped.
                letter.note.replace(Regex("^\\s*Dear [^,\\n]{1,40},\\s*"), "")
                    .split(Regex("\\n\\s*\\n"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { BodyText(it) }
            }
        }
    }
    when {
        letter.tries.isNotEmpty() -> Column(Modifier.padding(top = 8.dp)) {
            Text(triesHeading(period), style = AppType.Heading, color = Palette.Ink, modifier = Modifier.semantics { heading() })
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                letter.tries.forEach { line ->
                    Row {
                        Box(
                            Modifier
                                .padding(top = 9.dp, end = 12.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Palette.Rose)
                                .clearAndSetSemantics { },
                        )
                        BodyText(line, Modifier.weight(1f))
                    }
                }
            }
        }
        letter.question.isNotEmpty() -> Column(Modifier.padding(top = 8.dp)) {
            Text("A question for next ${period.noun}", style = AppType.Heading, color = Palette.Ink, modifier = Modifier.semantics { heading() })
            BodyText(letter.question, Modifier.padding(top = 8.dp))
        }
    }
}

/** "Something to try", "Something to try in December", "Something to carry into 2027". */
internal fun triesHeading(period: RecapPeriod): String = when (period) {
    is RecapPeriod.Week -> "Something to try"
    is RecapPeriod.Month -> {
        val next = Month.from(period.end.plusDays(1)).getDisplayName(TextStyle.FULL, Locale.getDefault())
        "Something to try in $next"
    }
    is RecapPeriod.Year -> "Something to carry into ${period.year + 1}"
}

/**
 * The thin mood bar under a day's frame, in the mood scale: darker is a harder day.
 * A day without a mood gets an empty outline; a day still to come, nothing.
 */
@Composable
internal fun MoodBar(mood: Mood?, isFuture: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    val bar = modifier.fillMaxWidth().height(5.dp).clearAndSetSemantics { }
    when {
        isFuture -> Box(bar)
        mood != null -> Box(bar.clip(shape).background(Palette.mood(mood)))
        else -> Box(bar.border(1.dp, Palette.Hairline, shape))
    }
}

@Composable
internal fun DirectionIcon(direction: Direction, modifier: Modifier = Modifier) {
    Icon(
        when (direction) {
            Direction.UP -> LineIcons.ArrowUp
            Direction.DOWN -> LineIcons.ArrowDown
            Direction.SAME -> LineIcons.ArrowSame
        },
        contentDescription = when (direction) {
            Direction.UP -> "Up"
            Direction.DOWN -> "Down"
            Direction.SAME -> "The same"
        },
        tint = Palette.Rose,
        modifier = modifier.size(18.dp),
    )
}

