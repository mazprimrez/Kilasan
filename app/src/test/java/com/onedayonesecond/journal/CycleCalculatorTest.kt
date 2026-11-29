package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PeriodDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.data.PeriodSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleCalculatorTest {

    private fun d(month: Int, day: Int) = LocalDate.of(2026, month, day)
    private fun days(start: LocalDate, count: Int, source: String = PeriodSource.HEALTH_CONNECT) =
        (0 until count).map { PeriodDay(start.plusDays(it.toLong()), PeriodFlow.MEDIUM, "r", source, 0) }

    /** The seeded journal: periods start 3 Aug, 1 Sep, 30 Sep, 28 Oct and 26 Nov 2026, 5 days each. */
    private val seeded = listOf(d(8, 3), d(9, 1), d(9, 30), d(10, 28), d(11, 26)).flatMap { days(it, 5) }
    private val today = d(11, 29)

    @Test
    fun `periods are runs of days, and a one-day gap stays inside`() {
        val dates = listOf(d(11, 1), d(11, 2), d(11, 4), d(11, 10))
        assertEquals(listOf(Period(d(11, 1), d(11, 4)), Period(d(11, 10), d(11, 10))), CycleCalculator.periods(dates))
    }

    @Test
    fun `the seeded cycles average 29 days`() {
        val summary = CycleCalculator.summary(seeded, today)
        assertEquals(5, summary.periods.size)
        assertEquals(listOf(29, 29, 28, 29), summary.cycles.map { it.length })
        assertEquals(29, summary.averageLength) // 28.75 rounds half up
        assertFalse(summary.averageIsEstimate)
        assertEquals(5, summary.usualPeriodLength)
        assertEquals(d(12, 25), summary.nextStart)
    }

    @Test
    fun `with fewer than two cycles the length is the default estimate`() {
        val summary = CycleCalculator.summary(days(d(11, 1), 4), today)
        assertEquals(28, summary.averageLength)
        assertTrue(summary.averageIsEstimate)
    }

    @Test
    fun `an unusual cycle is listed but not averaged`() {
        val starts = listOf(d(5, 1), d(5, 29), d(6, 26), d(8, 30))
        val summary = CycleCalculator.summary(starts.flatMap { days(it, 4) }, today)
        assertEquals(listOf(28, 28, 65), summary.cycles.map { it.length })
        assertFalse(summary.cycles.last().usual)
        assertEquals(28, summary.averageLength)
    }

    @Test
    fun `a day is placed in its phase`() {
        val summary = CycleCalculator.summary(seeded, today)
        // 28 Oct to 25 Nov is a complete 29-day cycle: ovulation on day 15.
        val period = CycleCalculator.infoFor(d(10, 29), summary, today)!!
        assertEquals(CyclePhase.PERIOD, period.phase)
        assertEquals(2, period.periodDay)
        assertTrue(period.complete)
        val fertile = CycleCalculator.infoFor(d(11, 8), summary, today)!!
        assertEquals(CyclePhase.FOLLICULAR, fertile.phase)
        assertEquals(12, fertile.cycleDay)
        assertTrue(fertile.fertile)
        assertTrue(CycleCalculator.infoFor(d(11, 11), summary, today)!!.ovulation)
        assertEquals(CyclePhase.LUTEAL, CycleCalculator.infoFor(d(11, 20), summary, today)!!.phase)
        assertNull("before the first period nothing is placed", CycleCalculator.infoFor(d(7, 20), summary, today))
    }

    @Test
    fun `a period still going counts its usual length, the rest as expected`() {
        val ongoing = listOf(d(10, 1), d(10, 29)).flatMap { days(it, 5) } + days(d(11, 27), 2)
        val summary = CycleCalculator.summary(ongoing, d(11, 28))
        val tomorrow = CycleCalculator.infoFor(d(11, 30), summary, d(11, 28))!!
        assertEquals(CyclePhase.PERIOD, tomorrow.phase)
        assertTrue(tomorrow.expected)
        assertFalse(tomorrow.countable)
        assertTrue(CycleCalculator.infoFor(d(11, 27), summary, d(11, 28))!!.countable)
    }

    @Test
    fun `a late period is said, and a cycle too long to place is not`() {
        val summary = CycleCalculator.summary(listOf(d(9, 1), d(9, 29)).flatMap { days(it, 4) }, today)
        // Average 28: due 27 Oct.
        val late = CycleCalculator.infoFor(d(10, 30), summary, d(10, 30))!!
        assertEquals(3, late.lateBy)
        assertEquals("Cycle day 32 · your period is late by 3 days", CycleWords.dayLine(late, isToday = true))
        assertNull(CycleCalculator.infoFor(d(12, 15), summary, d(12, 15)))
    }

    @Test
    fun `a hand mark near a Health Connect period is ignored, and one far away counts`() {
        val hc = days(d(11, 1), 4)
        val near = days(d(11, 7), 1, PeriodSource.KILASAN)
        val far = days(d(11, 20), 1, PeriodSource.KILASAN)
        val flows = CycleCalculator.effective(hc + near + far)
        assertTrue(d(11, 7) !in flows)
        assertTrue(d(11, 20) in flows)
        assertTrue(CycleCalculator.healthConnectCovers(d(11, 8), hc))
        assertFalse(CycleCalculator.healthConnectCovers(d(11, 20), hc))
    }

    @Test
    fun `phase days follow the average length`() {
        val p = CycleCalculator.phaseDays(CycleCalculator.summary(seeded, today))
        assertEquals(1..5, p.period)
        assertEquals(15, p.ovulation)
        assertEquals(10..15, p.fertile)
        assertEquals(16, p.lutealFrom)
    }

    @Test
    fun `the cycle analysis rests on complete cycles and its phases add up to their mood days`() {
        val moods = generateSequence(d(8, 1)) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }
            .filter { it.dayOfMonth % 3 != 0 }
            .associateWith { if (it.dayOfMonth % 2 == 0) Mood.GOOD else Mood.NEUTRAL }
        val a = CycleAnalyzer.analyze(seeded, today, moods, emptyMap(), emptyMap(), emptyMap())
        assertEquals(4, a.completeCycles)
        assertEquals(DateSpan(d(8, 3), d(11, 25)), a.coverage)
        val counted = a.phases.filter { it.row != PhaseRow.FERTILE }.sumOf { it.moodDays }
        assertEquals(a.moodDays, counted)
        assertEquals(CyclePhase.PERIOD, a.todayInfo!!.phase)
        assertEquals(4, a.todayInfo!!.cycleDay)
    }
}
