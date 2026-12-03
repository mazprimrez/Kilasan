package com.onedayonesecond.ui.recaps

import com.onedayonesecond.data.Mood
import com.onedayonesecond.journal.Activity
import com.onedayonesecond.journal.ActivityKind
import com.onedayonesecond.journal.MoodAverage
import com.onedayonesecond.journal.MoveSource
import com.onedayonesecond.journal.PatternsWords
import com.onedayonesecond.ui.body.activityDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecapRowTextTest {

    private val usual = MoodAverage(3.0, 14)

    @Test
    fun `a row is read as one sentence`() {
        val row = RecapRowData("topic:Work", "Work", 7, MoodAverage(2.4, 5), sub = "↑ +3 vs 1–16 Oct", spokenSub = "3 more than 1–16 October")
        assertEquals("Work: 7 days, 3 more than 1–16 October, average mood below your usual", row.spoken(usual))
    }

    @Test
    fun `a row with fewer than 2 mood days says so`() {
        val row = RecapRowData("activity:Yoga", "Yoga", 1, null, sub = "20 min")
        assertEquals("Yoga: 1 day, 20 min, too few days with a mood to show", row.spoken(usual))
    }

    @Test
    fun `aggregate rows never open, rows with a summary or detail do`() {
        assertFalse(RecapRowData("a", "Days you moved", 9, null, summary = "x", aggregate = true).expandable)
        assertTrue(RecapRowData("t", "Work", 2, null, summary = "x").expandable)
        assertTrue(RecapRowData("p", "Mama", 2, null, hasDetail = true).expandable)
        assertFalse(RecapRowData("a", "Yoga", 2, null).expandable)
    }

    @Test
    fun `a day from the writing and one from Health Connect are read the same way`() {
        val written = Activity("Freediving", ActivityKind.SWIMMING, null, MoveSource.WRITING)
        val hc = Activity("Freediving", ActivityKind.SWIMMING, null, MoveSource.HEALTH_CONNECT)
        assertEquals(activityDescription(hc), activityDescription(written))
        assertFalse(activityDescription(written).contains("writing"))
    }

    @Test
    fun `sub-lines say the change and when people come up`() {
        assertEquals("↑ +3 vs 1–16 Oct", PatternsWords.versusSub(7, 4, "1–16 Oct"))
        assertEquals("↓ −1 vs 1–16 Oct", PatternsWords.versusSub(3, 4, "1–16 Oct"))
        val sundays = listOf(1, 8, 15).map { LocalDate.of(2026, 11, it) }
        assertEquals("Sundays", PatternsWords.whenTheyComeUp(sundays))
        assertEquals("Weekdays", PatternsWords.whenTheyComeUp(listOf(2, 4, 10).map { LocalDate.of(2026, 11, it) }))
        assertEquals("Every month", PatternsWords.monthsTheyComeUp((1..12).map { 1 }, 11))
        assertEquals("Since September", PatternsWords.monthsTheyComeUp(List(8) { 0 } + listOf(2, 3, 4, 0), 11))
        assertEquals("4 h 5 min", duration(245))
        assertEquals("52 min", duration(52))
    }

    @Test
    fun `mood averages need two days`() {
        val moods = mapOf(LocalDate.of(2026, 11, 1) to Mood.GOOD)
        assertEquals(null, moodOn(moods.keys, moods))
    }
}
