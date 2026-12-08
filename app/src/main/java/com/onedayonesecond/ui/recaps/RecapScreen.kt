package com.onedayonesecond.ui.recaps

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import com.onedayonesecond.ui.theme.ContactFrame
import com.onedayonesecond.ui.theme.FrameKind
import com.onedayonesecond.ui.theme.MoodFace
import com.onedayonesecond.ui.theme.ProgressLine
import com.onedayonesecond.ui.theme.SmallText
import com.onedayonesecond.ui.theme.TextAction
import com.onedayonesecond.ui.theme.TintCard
import java.time.DayOfWeek
import java.time.YearMonth
import androidx.compose.ui.graphics.PathEffect
import com.onedayonesecond.ui.theme.StateCard
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import com.onedayonesecond.journal.RecapSource
import com.onedayonesecond.ui.theme.AppDialog
import com.onedayonesecond.ui.theme.BusyLine
import com.onedayonesecond.ui.theme.InlineAlert
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.onedayonesecond.data.ClipEntity
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.RecapFailure
import com.onedayonesecond.data.RecapFailureReason
import com.onedayonesecond.journal.Direction
import com.onedayonesecond.journal.PixelKind
import com.onedayonesecond.journal.Pixels
import com.onedayonesecond.journal.RecapContent
import com.onedayonesecond.journal.Patterns
import com.onedayonesecond.journal.PatternsLabels
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.journal.RecapLabels
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.journal.RecapRules
import com.onedayonesecond.ui.common.CLIP_ASPECT
import com.onedayonesecond.ui.common.ClipStill
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.theme.Hairline
import com.onedayonesecond.ui.theme.HeadingText
import com.onedayonesecond.ui.theme.IconAction
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MetaText
import com.onedayonesecond.ui.theme.Corners
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.TitleText
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * One Recap screen for the week, the month and the year: the letter and everything the
 * phone counts, in one fixed order. A period still going shows only its summary so far
 * and when its recap arrives; one with too little yet says so.
 */
@UnstableApi
@Composable
fun RecapScreen(
    onBack: () -> Unit,
    onOpenRecap: (RecapPeriod) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenPixels: (Int) -> Unit,
    onWrite: (LocalDate) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTopics: () -> Unit = {},
    viewModel: RecapViewModel = viewModel(factory = RecapViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val period = state.period
    val today = state.today
    var playing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmingRewrite by remember { mutableStateOf(false) }
    val clips = remember(state.clips) { state.clips.values.sortedBy { it.date } }
    val cycleMonth = RecapPeriod.monthOf(state.period.start).let { if (it.end.isBefore(state.today)) it else it.previous() }
    val links = RecapLinks(onOpenRecap, onOpenDay, onOpenSettings, onOpenPixels, { onOpenRecap(cycleMonth) }, play = { playing = true }, topics = onOpenTopics)

    Column(Modifier.fillMaxSize()) {
        BackBar(onBack, backLabel = "Back to recaps", title = "Recap") {
            if (state.canRewrite) {
                Box {
                    IconAction(LineIcons.More, "More options", { menuOpen = true }, enabled = !state.rewriting)
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = Palette.Paper,
                    ) {
                        DropdownMenuItem(
                            text = { Text("Write this recap again", style = AppType.Body, color = Palette.Ink) },
                            onClick = {
                                menuOpen = false
                                confirmingRewrite = true
                            },
                        )
                    }
                }
            }
        }
        PeriodTabs(period, today, onOpenRecap)

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenPadding, top = 4.dp, end = ScreenPadding, bottom = 40.dp),
        ) {
            Navigator(state, onOpenRecap)
            val patterns = state.patterns
            when {
                patterns == null -> BodyText("This ${period.noun} hasn't begun yet.", Modifier.padding(top = 16.dp))
                state.inProgress && !patterns.hasEnough -> RecapEmpty(state, patterns, links)
                state.inProgress -> {
                    RecapInProgress(state, patterns)
                    RecapFooter(period)
                }
                else -> Finished(state, patterns, links, viewModel, onWrite, onBack) { confirmingRewrite = true }
            }
        }
    }

    if (playing) PlayDialog(clips, onDismiss = { playing = false })

    if (confirmingRewrite) {
        RewriteDialog(
            period = period,
            onConfirm = {
                confirmingRewrite = false
                viewModel.dismissRewriteFailure()
                viewModel.rewrite()
            },
            onDismiss = { confirmingRewrite = false },
        )
    }
}

/** The period, with arrows to the one before and the one after (once it has begun). */
@Composable
private fun Navigator(state: RecapUiState, onOpen: (RecapPeriod) -> Unit) {
    val period = state.period
    val span = state.patterns?.span
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconAction(LineIcons.ChevronLeft, "Previous ${period.noun}", { onOpen(period.previous()) }, Modifier.offset(x = (-12).dp))
        Text(
            when {
                span == null -> RecapLabels.long(period)
                state.inProgress -> "${PatternsLabels.range(period, span)}, so far"
                else -> PatternsLabels.range(period, span)
            },
            style = AppType.TitleSmall,
            color = Palette.Ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        val ahead = period.next().start.isAfter(state.today)
        IconAction(
            LineIcons.ChevronRight,
            if (ahead) "Next ${period.noun}, not begun yet" else "Next ${period.noun}",
            { onOpen(period.next()) },
            Modifier.offset(x = 12.dp),
            enabled = !ahead,
        )
    }
}

/** A finished period, in the fixed order of the Recap boards. */
@UnstableApi
@Composable
private fun Finished(
    state: RecapUiState,
    p: Patterns,
    links: RecapLinks,
    viewModel: RecapViewModel,
    onWrite: (LocalDate) -> Unit,
    onBack: () -> Unit,
    onRewrite: () -> Unit,
) {
    val period = state.period
    val status = state.status
    val ready = status as? RecapStatus.Ready
    val letter = ready?.letter

    // While a new version is written the old one stays; a slim line says so.
    if (state.rewriting) {
        Column(Modifier.padding(top = 4.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            MetaText("Writing a new version…")
            BusyLine(Modifier.padding(top = 6.dp))
        }
    }
    state.rewriteFailure?.let { reason ->
        InlineAlert(
            "Couldn't write a new version",
            Modifier.padding(top = 4.dp, bottom = 8.dp),
            body = reason,
            icon = LineIcons.Offline,
            actionLabel = "Try again",
            onAction = viewModel::rewrite,
        )
    }

    // 1. Title, what it is counted from, and the quote.
    TitleText(
        ready?.recap?.title ?: when (period) {
            is RecapPeriod.Week -> "That week"
            is RecapPeriod.Month -> period.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
            is RecapPeriod.Year -> period.year.toString()
        },
        Modifier.padding(top = 8.dp),
    )
    if (ready != null) {
        val staleness = state.staleness
        val outOfDate = when {
            ready.letter == null -> "Written in the old layout."
            staleness != null -> RecapSource.describe(staleness)
            else -> null
        }
        if (outOfDate != null && !state.rewriting) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                MetaText(outOfDate, Modifier.weight(1f, fill = false))
                if (state.canRewrite) TextAction("Write it again", onRewrite)
            }
        }
    }
    MetaText(PatternsWords.counted(p), Modifier.padding(top = 12.dp))
    TaggingNote(state)
    if (ready != null && ready.recap.quote.isNotEmpty()) {
        TintCard(Modifier.padding(top = 22.dp)) {
            Text("“${ready.recap.quote}”", style = AppType.Quote, color = Palette.Ink)
            LinkRow(
                RecapLabels.quoteSource(period, ready.recap.quoteDate, letter?.quoteDays.orEmpty()),
                { links.day(ready.recap.quoteDate) },
                Modifier.padding(top = 4.dp),
                style = AppType.Tab,
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    // 2. "… in short", from the letter.
    if (letter != null && letter.summary.isNotBlank()) {
        PatternSection(
            PatternsWords.Section(PatternsLabels.inShort(period, p.span), ""),
            first = true,
        ) { BodyText(letter.summary) }
    }

    // 3–7. Mood, topics with their mood, your body, then people, when, places and words.
    PeriodSections(
        state, p, letter, links,
        onTrack = { s -> viewModel.trackSuggestion(s); links.topics() },
        onNotNow = viewModel::dismissSuggestion,
    )

    // 9. The letter, or why there is none.
    Column(Modifier.fillMaxWidth().hairlineAbove().padding(top = 8.dp)) {
        when (status) {
            is RecapStatus.Ready -> when {
                status.letter != null -> LetterSection(period, status.letter, state.name)
                status.content != null -> Chapters(period, status.content, state.name)
            }
            RecapStatus.Loading -> Unit
            RecapStatus.Writing -> WritingPlaceholder(period)
            is RecapStatus.NotEnough -> NotEnough(period, status.daysWritten, state.today) { onWrite(state.today) }
            is RecapStatus.NotDue -> NotDue(period, status)
            is RecapStatus.Missing -> Missing(period, status.failure, viewModel::writeNow, onBack)
            RecapStatus.NotSetUp -> StateCard("Letters can't be written yet") {
                BodyText("The AI service isn't set up in this build of the app. Your entries are safe.")
            }
        }
    }

    // 10. One footer.
    RecapFooter(period)
}

/** A finished period's sections, between the summary and the letter. Its own function so tests can render it. */
@Composable
internal fun PeriodSections(
    state: RecapUiState,
    p: Patterns,
    letter: RecapLetter?,
    links: RecapLinks,
    onTrack: (TopicRules.Suggestion) -> Unit = {},
    onNotNow: (TopicRules.Suggestion) -> Unit = {},
) {
    when (state.period) {
        is RecapPeriod.Week -> {
            WeekGrid(state, p, letter, links)
            WeekMood(p, letter)
            WhenYouWrite(p)
            // 8. Since last week.
            SinceLastWeek(state, p)
        }
        is RecapPeriod.Month -> {
            MonthMood(p, letter)
            MonthTopics(state, p, letter, links, onTrack, onNotNow)
            YourBody(state, letter, links)
            YourCycle(state)
            People(state, p, letter, links)
            WhenYouWrite(p)
            PlacesAndWords(p)
            WhatGoesWithYourMood(state)
        }
        is RecapPeriod.Year -> {
            YearMood(p, letter, links)
            YearTopics(p)
            YearMoodAndTopics(p, letter)
            YourBody(state, letter, links)
            YourCycle(state)
            People(state, p, letter, links)
            WhenYouWrite(p)
            PlacesAndWords(p)
            WhatGoesWithYourMood(state)
        }
    }
}

/** "Write this recap again": says what will be replaced. Cancel has the focus, so nothing is replaced by accident. */
@Composable
private fun RewriteDialog(period: RecapPeriod, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }
    AppDialog(
        onDismiss = onDismiss,
        title = "Write this recap again?",
        buttons = {
            TextAction("Cancel", onDismiss, Modifier.focusRequester(cancelFocus), color = Palette.Ink)
            RoseButton("Write it again", onConfirm)
        },
    ) {
        BodyText(
            "This replaces the current letter for ${RecapLabels.long(period)} with a new one written from your " +
                "entries as they are now.",
        )
    }
}

// The picture

/** Week, Month, Year: the same page at three lengths. Choosing one opens the period that holds this one. */
@Composable
internal fun PeriodTabs(period: RecapPeriod, today: LocalDate, onOpen: (RecapPeriod) -> Unit) {
    val tabs = listOf(
        Triple("Week", period is RecapPeriod.Week) { onOpen(period.asWeek(today)) },
        Triple("Month", period is RecapPeriod.Month) { onOpen(period.asMonth(today)) },
        Triple("Year", period is RecapPeriod.Year) { onOpen(period.asYear()) },
    )
    Column {
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            tabs.forEach { (label, on, open) ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .selectable(selected = on, role = Role.Tab, onClick = { if (!on) open() }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = AppType.Label, color = if (on) Palette.Ink else Palette.Muted)
                    if (on) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Palette.Rose))
                }
            }
        }
        Hairline()
    }
}

/** The week this period is, or the latest week of it that has begun. */
internal fun RecapPeriod.asWeek(today: LocalDate): RecapPeriod.Week = when (this) {
    is RecapPeriod.Week -> this
    is RecapPeriod.Month -> RecapPeriod.weeksOf(month).let { weeks ->
        weeks.lastOrNull { !it.start.isAfter(today) } ?: weeks.first()
    }
    is RecapPeriod.Year ->
        if (year == today.year) RecapPeriod.weekOf(today) else RecapPeriod.weeksOf(YearMonth.of(year, 12)).last()
}

internal fun RecapPeriod.asMonth(today: LocalDate): RecapPeriod.Month = when (this) {
    is RecapPeriod.Week -> RecapPeriod.Month(month)
    is RecapPeriod.Month -> this
    is RecapPeriod.Year -> RecapPeriod.Month(if (year == today.year) YearMonth.from(today) else YearMonth.of(year, 12))
}

internal fun RecapPeriod.asYear(): RecapPeriod.Year = when (this) {
    is RecapPeriod.Week -> RecapPeriod.Year(month.year)
    is RecapPeriod.Month -> RecapPeriod.Year(month.year)
    is RecapPeriod.Year -> this
}

internal fun frameKind(clip: ClipEntity?, isFuture: Boolean) = when {
    clip != null -> FrameKind.Kept
    isFuture -> FrameKind.Future
    else -> FrameKind.Missed
}

internal fun frameState(clip: ClipEntity?, mood: Mood?, isFuture: Boolean) = when {
    isFuture -> "Not yet"
    else -> listOf(
        if (clip != null) "Second kept" else "No second",
        if (mood != null) "mood ${mood.label.lowercase()}" else "no mood",
    ).joinToString(", ")
}

/**
 * Draws the year's grid to fill the canvas: months across, days down, [gap] between
 * squares. A day with a mood is filled with its colour; a day without one is a dashed
 * outline; days still to come are left as paper. Used by the pixels page.
 */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPixels(
    year: Int,
    moods: Map<LocalDate, Mood>,
    today: LocalDate,
    gap: Float,
    corner: Float,
) {
    val w = (size.width - gap * (Pixels.MONTHS - 1)) / Pixels.MONTHS
    val h = (size.height - gap * (Pixels.DAYS - 1)) / Pixels.DAYS
    val radius = CornerRadius(corner)
    val line = 1.dp.toPx()
    val dashes = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())))
    for (month in 1..Pixels.MONTHS) {
        for (day in 1..Pixels.DAYS) {
            val pixel = Pixels.at(year, month, day, moods, today)
            val topLeft = Offset((month - 1) * (w + gap), (day - 1) * (h + gap))
            when (pixel.kind) {
                PixelKind.MOOD -> drawRoundRect(Palette.mood(pixel.mood!!), topLeft, Size(w, h), radius)
                PixelKind.EMPTY -> drawRoundRect(
                    Palette.PixelEmpty,
                    Offset(topLeft.x + line / 2, topLeft.y + line / 2),
                    Size(w - line, h - line),
                    radius,
                    style = dashes,
                )
                PixelKind.FUTURE, PixelKind.ABSENT -> Unit
            }
        }
    }
}

// The chapters

/** A part of the letter: a hairline, a heading, then what it says. */
@Composable
internal fun Chapter(title: String, content: @Composable () -> Unit) {
    Column {
        Hairline()
        HeadingText(title, Modifier.padding(top = 20.dp, bottom = 14.dp))
        content()
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Chapters(period: RecapPeriod, content: RecapContent, name: String) {
    val locale = Locale.getDefault()

    if (content.whatHappened.isNotEmpty()) {
        Chapter("What happened") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content.whatHappened.forEach { line ->
                    Row {
                        // Within a week the weekday places a line; over longer stretches the date does.
                        Text(
                            if (period is RecapPeriod.Week) {
                                line.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                            } else {
                                RecapLabels.compactDay(line.date)
                            },
                            style = AppType.Body,
                            color = Palette.Muted,
                            modifier = Modifier.width(if (period is RecapPeriod.Week) 56.dp else 72.dp),
                        )
                        BodyText(line.text, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (content.note.isNotEmpty()) {
        Chapter("A note for you") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (name.isNotBlank()) BodyText("Dear ${name.trim()},")
                // The page writes the greeting itself; one the model added anyway is dropped.
                BodyText(content.note.replace(Regex("^\\s*Dear [^,\\n]{1,40},\\s*"), ""))
            }
        }
    }

    if (content.changes.isNotEmpty()) {
        Chapter("Since last ${period.noun}") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content.changes.forEach { change ->
                    Row {
                        Icon(
                            when (change.direction) {
                                Direction.UP -> LineIcons.ArrowUp
                                Direction.DOWN -> LineIcons.ArrowDown
                                Direction.SAME -> LineIcons.ArrowSame
                            },
                            contentDescription = when (change.direction) {
                                Direction.UP -> "Up:"
                                Direction.DOWN -> "Down:"
                                Direction.SAME -> "About the same:"
                            },
                            tint = Palette.Rose,
                            modifier = Modifier.padding(top = 3.dp, end = 12.dp).size(18.dp),
                        )
                        BodyText(change.text, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (content.tries.isNotEmpty()) {
        // Suggestions, not chores: plain bullets, nothing to tick off.
        Chapter("Something to try") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content.tries.forEach { suggestion ->
                    Row {
                        Box(
                            Modifier
                                .padding(top = 9.dp, end = 12.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Palette.Rose)
                                .clearAndSetSemantics { },
                        )
                        BodyText(suggestion, Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (content.places.isNotEmpty()) {
        Chapter("Where you were") {
            val most = content.places.maxOf { it.days }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content.places.forEach { place ->
                    Column(Modifier.semantics(mergeDescendants = true) { }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BodyText(place.name, Modifier.weight(1f))
                            Text(
                                "${place.days} day${if (place.days == 1) "" else "s"}",
                                style = AppType.Timecode,
                                color = Palette.Muted,
                            )
                        }
                        ProgressLine(place.days.toFloat() / most, Modifier.padding(top = 6.dp).clearAndSetSemantics { })
                    }
                }
            }
        }
    }
}

// The states

/** Tinted lines where the letter will be, so the page does not jump when it arrives. */
@Composable
private fun WritingPlaceholder(period: RecapPeriod) {
    StateCard("Writing your letter for ${RecapLabels.long(period)}…") {
        Column(Modifier.clearAndSetSemantics { }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(0.92f, 1f, 0.84f, 0.6f).forEach { width ->
                Box(Modifier.fillMaxWidth(width).height(12.dp).clip(RoundedCornerShape(6.dp)).background(Palette.Blush.copy(alpha = 0.5f)))
            }
        }
        MetaText("Takes about a minute.")
    }
}

@Composable
private fun NotEnough(period: RecapPeriod, daysWritten: Int, today: LocalDate, onWrite: () -> Unit) {
    val days = "$daysWritten day${if (daysWritten == 1) "" else "s"}"
    val min = RecapRules.MIN_DAYS_WITH_ENTRIES
    if (today in period.start..period.end) {
        StateCard("Your letter needs a few more days") {
            BodyText("Written on $days so far. Write on $min for a letter ${period.arrival()}.")
            RoseButton("Write about today", onWrite, icon = LineIcons.Write)
        }
    } else {
        StateCard("No letter for that ${period.noun}") {
            BodyText("Written on $days. A letter needs $min.")
        }
    }
}

/** "on Monday" for a week; the date a longer period's letter is due otherwise. */
private fun RecapPeriod.arrival(): String = when (this) {
    is RecapPeriod.Week -> "on Monday"
    else -> "on ${RecapLabels.dayAndMonth(RecapRules.arrives(this))}"
}

@Composable
private fun NotDue(period: RecapPeriod, status: RecapStatus.NotDue) {
    val whenText = when (period) {
        is RecapPeriod.Week -> "on Monday"
        else -> "on ${RecapLabels.dayAndMonth(status.arrives)}"
    }
    val days = "${status.daysWritten} day${if (status.daysWritten == 1) "" else "s"}"
    StateCard("This ${period.noun}'s letter arrives $whenText") {
        BodyText("You've written on $days so far.")
    }
}

@Composable
private fun Missing(period: RecapPeriod, failure: RecapFailure?, onWriteNow: () -> Unit, onBack: () -> Unit) {
    val text = when (failure?.reason) {
        RecapFailureReason.OFFLINE -> "Your phone was offline ${failure.at.asMoment()}. Your entries are safe."
        RecapFailureReason.FAILED, RecapFailureReason.NOT_SET_UP ->
            "The letter couldn't be written ${failure.at.asMoment()}. Your entries are safe."
        null -> "This letter hasn't been written yet. Your entries are safe."
    }
    StateCard("This ${period.noun}'s letter wasn't written") {
        BodyText(text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoseButton("Write the letter now", onWriteNow)
            TextAction("Back to recaps", onBack, color = Palette.Ink)
        }
    }
}

/** "on Monday morning", "this morning": when something was last tried, in plain words. */
private fun Long.asMoment(): String {
    val at = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val part = when (at.hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..20 -> "evening"
        else -> "night"
    }
    val today = LocalDateTime.now().toLocalDate()
    return when {
        at.toLocalDate() == today && part == "night" -> "tonight"
        at.toLocalDate() == today -> "this $part"
        at.toLocalDate().isAfter(today.minusDays(7)) ->
            "on ${at.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault()))} $part"
        else -> "on ${RecapLabels.dayAndMonth(at.toLocalDate())}"
    }
}

/** Plays the period's seconds one after another, then closes. */
@UnstableApi
@Composable
private fun PlayDialog(clips: List<ClipEntity>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItems(clips.map { MediaItem.fromUri(Uri.fromFile(it.file)) })
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onDismiss()
            }

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                index = player.currentMediaItemIndex
            }
        }
        player.addListener(listener)
        onDispose { player.release() }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Palette.Paper).systemBarsPadding()) {
            Column(Modifier.fillMaxSize().padding(top = 64.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .weight(1f)
                        .aspectRatio(CLIP_ASPECT, matchHeightConstraintsFirst = true)
                        .clip(Corners.Preview)
                        .background(Palette.Blush),
                ) {
                    AndroidView(
                        factory = { TextureView(it) },
                        update = { player.setVideoTextureView(it) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                clips.getOrNull(index)?.let { clip ->
                    MetaText(
                        RecapLabels.weekdayAndDay(clip.date) + if (clip.caption.isEmpty()) "" else ". ${clip.caption}",
                        Modifier.padding(horizontal = ScreenPadding).padding(top = 12.dp),
                        maxLines = 2,
                    )
                }
            }
            IconAction(LineIcons.Close, "Stop playing", onDismiss, Modifier.padding(horizontal = 4.dp, vertical = 8.dp))
        }
    }
}
