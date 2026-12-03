package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.ProcessingState
import com.onedayonesecond.data.Workout
import com.onedayonesecond.journal.BodyPatterns
import com.onedayonesecond.journal.CycleDayInfo
import com.onedayonesecond.journal.CyclePhase
import com.onedayonesecond.journal.DriverBullet
import com.onedayonesecond.journal.MoodDrivers
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.Moving
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.TagHash
import com.onedayonesecond.journal.TagSet
import org.junit.Rule
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

/** The finished Week, Month and Year pages from a small made-up diary (September to December 2026). */
class RecapPagesUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = LocalDate.of(2027, 1, 5)
    private val first = LocalDate.of(2026, 9, 1)
    private val last = LocalDate.of(2026, 12, 31)
    private val days = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()

    private val entries = mutableListOf<Entry>()
    private val tags = mutableListOf<EntryTag>()
    private val moods = mutableMapOf<LocalDate, Mood>()
    private val workouts = mutableMapOf<LocalDate, List<Workout>>()
    private val writing = mutableMapOf<LocalDate, List<String>>()

    init {
        days.forEachIndexed { i, date ->
            val topics = buildList {
                if (date.dayOfWeek <= DayOfWeek.FRIDAY && i % 2 == 0) add("Work")
                if (i % 3 == 0) add("Reading")
            }
            val people = if (date.dayOfWeek == DayOfWeek.SUNDAY) listOf("Mama") else emptyList()
            val text = "Day ${i + 1}."
            val entry = Entry(
                id = i + 1L, date = date, createdAt = date.atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
                type = EntryType.WRITTEN, text = text, processing = ProcessingState.DONE,
            )
            entries += entry
            tags += TagSet(topics, emptyList(), people).rows(entry.id, TagHash.of(text)!!, 0)
            moods[date] = Mood.entries[i % Mood.entries.size]
            when (date.dayOfWeek) {
                DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY ->
                    workouts[date] = listOf(Workout("w$i", date, "Strength training", 0, 45, "app"))
                DayOfWeek.SATURDAY -> writing[date] = listOf("Freediving")
                else -> Unit
            }
        }
    }

    private fun stateFor(period: RecapPeriod, cycle: Map<LocalDate, CycleDayInfo> = emptyMap()): RecapUiState {
        val input = PatternsCalculator.Input(entries, moods, emptyMap(), tags)
        val p = PatternsCalculator(ZoneOffset.UTC).calculate(period, today, input)!!
        val dates = generateSequence(p.span.start) { it.plusDays(1) }.takeWhile { !it.isAfter(p.span.end) }.toList()
        val moved = Moving.of(dates, workouts, writing)
        val body = BodyPatterns.of(dates, moods, moved, emptyMap(), cycle, healthConnectSince = first)
        return RecapUiState(period = period, moods = moods, today = today, patterns = p, body = RecapBody(body, null, 1))
    }

    private val letter = RecapLetter(
        moodDrivers = MoodDrivers(
            good = listOf(DriverBullet("You moved on 2 of them", DriverBullet.KIND_MOVED, "", 2)),
            goodDays = 3,
            harderDays = 1,
        ),
    )

    private fun show(state: RecapUiState) = rule.setContent {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            PeriodSections(state, state.patterns!!, letter, RecapLinks({}, {}, {}, {}, {}, {}))
        }
    }

    @Test
    fun theWeekHasItsBodyInTheGridAndNoSeparateSection() {
        val monday = LocalDate.of(2026, 11, 16)
        val cycle = (0L..6L).associate { d ->
            monday.plusDays(d) to if (d < 3) {
                CycleDayInfo(CyclePhase.FOLLICULAR, 13 + d.toInt(), fertile = true, ovulation = d == 2L)
            } else {
                CycleDayInfo(CyclePhase.LUTEAL, 13 + d.toInt())
            }
        }
        show(stateFor(RecapPeriod.Week(monday), cycle))
        rule.onNodeWithTag("glance:Moved", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("glance:Cycle day", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("glance:Mood", useUnmergedTree = true).assertCountEquals(0)
        rule.onAllNodesWithTag("howYouMoved").assertCountEquals(0)
        rule.onAllNodesWithTag("movedStrip").assertCountEquals(0)
        rule.onNodeWithText("See your cycle and mood").performScrollTo()
        rule.onNodeWithText("Monday to Wednesday were the end of your follicular phase", substring = true).assertExists()
        rule.onNodeWithTag("moodDrivers").performScrollTo()
        rule.onNodeWithText("Not enough harder days to compare yet.", useUnmergedTree = true).assertExists()
    }

    @Test
    fun theMonthMergesMoodAndTopicsAndListsHowYouMoved() {
        show(stateFor(RecapPeriod.Month(YearMonth.of(2026, 11))))
        rule.onAllNodesWithText("Mood and topics").assertCountEquals(0)
        rule.onNodeWithTag("row:topic:Work").performScrollTo()
        rule.onNodeWithTag("movedStrip").performScrollTo()
        rule.onNodeWithTag("howYouMoved").performScrollTo()
        rule.onNodeWithTag("row:aggregate:Days you moved").performScrollTo()
        rule.onNodeWithTag("row:aggregate:Other days").performScrollTo()
        rule.onNodeWithText("By activity").performScrollTo()
        rule.onNodeWithTag("row:activity:Strength training").performScrollTo()
        rule.onNodeWithTag("row:activity:Freediving").performScrollTo()
        rule.onNodeWithTag("row:person:Mama").performScrollTo()
        rule.onNodeWithText("Sundays", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("You moved on 13 of 30 days, most often strength training.").performScrollTo()
    }

    @Test
    fun theYearShowsMoodFacesPerMonthAndHowYouMoved() {
        show(stateFor(RecapPeriod.Year(2026)))
        rule.onNodeWithTag("movedPerMonth").performScrollTo()
        rule.onNode(hasTestTag("month:11") and hasContentDescription("Nov: moved on", substring = true)).performScrollTo()
        rule.onNode(hasTestTag("month:9") and hasContentDescription("mood", substring = true)).assertExists()
        rule.onNodeWithTag("howYouMoved").performScrollTo()
        rule.onNodeWithTag("row:activity:Strength training").performScrollTo()
        rule.onNodeWithTag("row:person:Mama").performScrollTo()
        rule.onNodeWithText("Since September", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("row:topic:Work").performScrollTo()
    }
}
