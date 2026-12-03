package com.onedayonesecond.ui.recaps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.onedayonesecond.journal.ActivityKind
import com.onedayonesecond.journal.MoodAverage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class RecapRowUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val usual = MoodAverage(3.0, 20)

    private val work = RecapRowData(
        "topic:Work", "Work", 7, MoodAverage(2.4, 5),
        sub = "↑ +3 vs 1–16 Oct", spokenSub = "3 more than 1–16 October",
        summary = "Deadlines and a long review week.", hasDetail = true,
    )
    private val yoga = RecapRowData("activity:Yoga", "Yoga", 1, null, sub = "20 min", icon = ActivityKind.YOGA)
    private val moved = RecapRowData("aggregate:Days you moved", "Days you moved", 9, MoodAverage(3.6, 7), sub = "7 with a mood", aggregate = true)
    private val strength = RecapRowData(
        "activity:Strength training", "Strength training", 6, MoodAverage(3.4, 5), sub = "4 h 5 min", icon = ActivityKind.STRENGTH,
    )

    private fun show(fontScale: Float = 1f) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RecapRowList(listOf(work, yoga).asItems(), usual) { row -> androidx.compose.material3.Text("Weekdays of ${row.name}") }
                RecapRowList(
                    listOf(RecapListItem.Item(moved), RecapListItem.Group("By activity"), RecapListItem.Item(strength)),
                    usual,
                    labelWidth = ActivityLabelWidth,
                )
            }
        }
    }

    @Test
    fun aRowIsReadAsOneSentenceWithItsState() {
        show()
        rule.onNodeWithTag("row:topic:Work").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Work: 7 days, 3 more than 1–16 October, average mood below your usual"),
            ),
        ).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
    }

    @Test
    fun fewerThanTwoMoodDaysSaysTooFew() {
        show()
        rule.onNodeWithText("Too few days to show", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("row:activity:Yoga").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Yoga: 1 day, 20 min, too few days with a mood to show"),
            ),
        )
    }

    @Test
    fun aRowStartsCollapsedOpensToSummaryThenDetailAndCloses() {
        show()
        rule.onAllNodesWithTag("open:topic:Work").assertCountEquals(0)
        rule.onNodeWithTag("row:topic:Work").performClick()
        rule.onNodeWithTag("summary:topic:Work", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("detail:topic:Work", useUnmergedTree = true).assertIsDisplayed()
        val summaryTop = rule.onNodeWithTag("summary:topic:Work", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        val detailTop = rule.onNodeWithTag("detail:topic:Work", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top
        assert(summaryTop < detailTop) { "the summary comes before the detail" }
        rule.onNodeWithTag("row:topic:Work").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        rule.onNodeWithTag("row:topic:Work").performClick()
        rule.onAllNodesWithTag("open:topic:Work").assertCountEquals(0)
    }

    @Test
    fun aggregateRowsAndRowsWithNothingToShowDoNotOpen() {
        show()
        rule.onNodeWithTag("row:aggregate:Days you moved").assertHasNoClickAction()
        rule.onAllNodesWithTag("chevron:aggregate:Days you moved", useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithTag("row:activity:Yoga").assertHasNoClickAction()
        rule.onAllNodesWithTag("chevron:activity:Yoga", useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText("By activity").assertExists()
        rule.onAllNodesWithText("Days").assertCountEquals(0) // the header is not read out on its own
    }

    @Test
    fun namesAndSubLinesStayOnOneLineAtNormalText() = oneLine(1f)

    @Test
    fun namesAndSubLinesStayOnOneLineAtLargeText() = oneLine(1.3f)

    private fun oneLine(scale: Float) {
        show(scale)
        listOf("Work", "↑ +3 vs 1–16 Oct", "Days you moved", "7 with a mood", "Strength training", "4 h 5 min").forEach { text ->
            val layout = layoutOf(text)
            assertEquals("$text at $scale", 1, layout.lineCount)
        }
        // Short names fit whole even at large text.
        listOf("Work", "Yoga", "Days you moved").forEach { assertFalse("$it ellipsized at $scale", layoutOf(it).isLineEllipsized(0)) }
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val node = rule.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        return results.single()
    }
}
