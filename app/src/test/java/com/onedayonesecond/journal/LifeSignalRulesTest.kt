package com.onedayonesecond.journal

import com.onedayonesecond.data.DayTick
import com.onedayonesecond.data.Felt
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PhoneDay
import com.onedayonesecond.data.TickState
import com.onedayonesecond.data.TrackedTopic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LifeSignalRulesTest {

    private val day = LocalDate.of(2026, 11, 14)
    private val reading = TrackedTopic(id = 1, name = "Reading", createdAt = 0)
    private val wentOut = TrackedTopic(id = 2, name = "Went out", createdAt = 0, builtIn = TrackedTopic.BUILT_IN_WENT_OUT)
    private val sawPeople = TrackedTopic(id = 3, name = "Saw people", createdAt = 0, builtIn = TrackedTopic.BUILT_IN_SAW_PEOPLE)

    private fun tick(state: TickState, evidence: String? = null) = DayTick(day, 1, state, evidence, 0)

    // Tick resolution

    @Test
    fun aNewTopicTicksOnWordsAndOnPlace() {
        val fresh = TrackedTopic(name = "Gardening", createdAt = 0)
        assertTrue(fresh.tickOnWords)
        assertTrue(fresh.tickOnPlace)
    }

    @Test
    fun autoNeedsEvidenceTheTopicAccepts() {
        assertFalse(TickRules.ticked(reading, null, wordsEvidence = false))
        assertTrue(TickRules.ticked(reading, null, wordsEvidence = true))
        assertTrue(TickRules.ticked(reading, tick(TickState.AUTO, DayTick.EVIDENCE_PLACE), wordsEvidence = false))
        assertFalse(TickRules.ticked(reading.copy(tickOnWords = false), null, wordsEvidence = true))
        assertFalse(TickRules.ticked(reading.copy(tickOnPlace = false), tick(TickState.AUTO, DayTick.EVIDENCE_PLACE), false))
    }

    @Test
    fun manualOffStaysOffWhateverTheTaggerFinds() {
        val off = tick(TickState.MANUAL_OFF, DayTick.EVIDENCE_PLACE)
        assertFalse(TickRules.ticked(reading, off, wordsEvidence = true))
        // Place evidence arriving later keeps the manual state.
        val again = TickRules.withPlace(off, day, 1, now = 5)
        assertEquals(TickState.MANUAL_OFF, again.state)
        assertFalse(TickRules.ticked(reading, again, wordsEvidence = true))
    }

    @Test
    fun manualOnWinsWithoutEvidence() {
        assertTrue(TickRules.ticked(reading, tick(TickState.MANUAL_ON), wordsEvidence = false))
    }

    @Test
    fun tappingFlipsWhatShowsAndResetFallsBackToEvidence() {
        val off = TickRules.toggled(tick(TickState.AUTO, DayTick.EVIDENCE_PLACE), day, 1, showing = true, now = 1)
        assertEquals(TickState.MANUAL_OFF, off.state)
        assertEquals(DayTick.EVIDENCE_PLACE, off.evidence)
        assertEquals(TickState.AUTO, TickRules.reset(off)?.state)
        assertNull(TickRules.reset(tick(TickState.MANUAL_ON)))
    }

    @Test
    fun builtInsUseTheirOwnEvidence() {
        val place = tick(TickState.AUTO, DayTick.EVIDENCE_PLACE)
        assertTrue(TickRules.ticked(wentOut, place, wordsEvidence = false))
        assertFalse(TickRules.ticked(wentOut, null, wordsEvidence = true))
        assertTrue(TickRules.ticked(sawPeople, null, wordsEvidence = true))
        assertFalse(TickRules.ticked(sawPeople, place, wordsEvidence = false))
    }

    // Places

    @Test
    fun aFixInsideTheRadiusIsAtThePlace() {
        // About 150 m north of the point.
        assertTrue(Geo.inside(-6.2600 + 0.00135, 106.8100, -6.2600, 106.8100, 200))
        assertFalse(Geo.inside(-6.2600 + 0.00135, 106.8100, -6.2600, 106.8100, 100))
        assertEquals(-6.26, Geo.rounded(-6.2649), 0.0)
    }

    // Matching pairs

    @Test
    fun feltMatchesTheMoodsItPairsWith() {
        assertTrue(FeltRules.matches(Felt.CHEERFUL, Mood.GREAT))
        assertFalse(FeltRules.matches(Felt.CHEERFUL, Mood.NEUTRAL))
        assertTrue(FeltRules.matches(Felt.CALM, Mood.NEUTRAL))
        assertTrue(FeltRules.matches(Felt.CALM, Mood.GOOD))
        assertFalse(FeltRules.matches(Felt.CALM, Mood.GREAT))
        assertTrue(FeltRules.matches(Felt.TIRED, Mood.ROUGH))
        assertTrue(FeltRules.matches(Felt.TIRED, Mood.NEUTRAL))
        assertFalse(FeltRules.matches(Felt.TIRED, Mood.GOOD))
    }

    @Test
    fun theDayLabelIsTheMostCommonAndTiesGoToTheLatest() {
        assertEquals(Felt.CALM, FeltRules.dayLabel(listOf(Felt.CALM, Felt.TIRED, Felt.CALM)))
        assertEquals(Felt.TIRED, FeltRules.dayLabel(listOf(Felt.CALM, Felt.TIRED)))
        assertNull(FeltRules.dayLabel(emptyList()))
    }

    @Test
    fun feltCountsMatchOnlyDaysWithBoth() {
        val d1 = day
        val d2 = day.plusDays(1)
        val d3 = day.plusDays(2)
        val counts = MoodSignals.feltCounts(
            mapOf(d1 to Felt.CALM, d2 to Felt.TIRED, d3 to Felt.CHEERFUL),
            mapOf(d1 to Mood.GOOD, d2 to Mood.GREAT),
        )!!
        assertEquals(1, counts.counts[Felt.CALM])
        assertEquals(1, counts.matched)
        assertEquals(2, counts.comparable)
    }

    // Thresholds and the 0.25 rule

    private fun days(n: Int, from: LocalDate) = (0 until n).map { from.plusDays(it.toLong()) }.toSet()

    @Test
    fun aMonthSideNeedsFiveDaysAndAYearSideTen() {
        val with = days(5, day)
        val without = days(5, day.plusDays(10))
        val moods = with.associateWith { Mood.GREAT } + without.associateWith { Mood.BAD }
        val split = MoodSignals.Split("Rain", "Over 5 mm", "Dry", with, without)
        assertTrue(MoodSignals.judge(split, moods, MoodSignals.MONTH_MIN_SIDE) is MoodSignals.Result.Watching)
        val year = MoodSignals.judge(split, moods, MoodSignals.YEAR_MIN_SIDE)
        assertTrue(year is MoodSignals.Result.TooFew)
        assertEquals(5, (year as MoodSignals.Result.TooFew).days)

        val four = MoodSignals.judge(split.copy(with = days(4, day)), moods, MoodSignals.MONTH_MIN_SIDE)
        assertEquals(4, (four as MoodSignals.Result.TooFew).days)
    }

    @Test
    fun aGapOfAQuarterPointIsWorthWatchingAndLessIsLittleLink() {
        val with = days(4, day)
        val without = days(4, day.plusDays(10))
        // With: 3,3,3,4 = 3.25; without: 3,3,3,3 = 3.0. Gap 0.25.
        val moods = with.zip(listOf(Mood.NEUTRAL, Mood.NEUTRAL, Mood.NEUTRAL, Mood.GOOD)).toMap() +
            without.associateWith { Mood.NEUTRAL }
        val split = MoodSignals.Split("Work", "With", "Without", with, without)
        assertTrue(MoodSignals.judge(split, moods, 4) is MoodSignals.Result.Watching)
        // With: 3,3,3,3,4 = 3.2; gap 0.2.
        val five = days(5, day)
        val moods2 = five.zip(listOf(Mood.NEUTRAL, Mood.NEUTRAL, Mood.NEUTRAL, Mood.NEUTRAL, Mood.GOOD)).toMap() +
            without.associateWith { Mood.NEUTRAL }
        assertTrue(MoodSignals.judge(split.copy(with = five), moods2, 4) is MoodSignals.Result.LittleLink)
    }

    @Test
    fun unlockAndRainSplitsLeaveTheMiddleOut() {
        val phone = listOf(
            PhoneDay(day, firstUnlockMin = 9 * 60 + 5, rainMm = 12f),
            PhoneDay(day.plusDays(1), firstUnlockMin = 8 * 60, rainMm = 2f),
            PhoneDay(day.plusDays(2), firstUnlockMin = 7 * 60, rainMm = 0f),
            PhoneDay(day.plusDays(3)),
        )
        val unlock = MoodSignals.unlockSplit(phone)
        assertEquals(setOf(day), unlock.with)
        assertEquals(setOf(day.plusDays(2)), unlock.without)
        val rain = MoodSignals.rainSplit(phone)
        assertEquals(setOf(day), rain.with)
        assertEquals(setOf(day.plusDays(2)), rain.without)
    }

    @Test
    fun positionIsAverageMinusOneOverFour() {
        assertEquals(0f, MoodSignals.position(1.0), 0f)
        assertEquals(0.5f, MoodSignals.position(3.0), 0f)
        assertEquals(1f, MoodSignals.position(5.0), 0f)
    }

    @Test
    fun speechPaceIsWordsOverMinutesAndShortNotesAreLeftOut() {
        assertEquals(120f, SpeechPace.wordsPerMinute(listOf(List(60) { "kata" }.joinToString(" ") to 30_000L))!!, 0.01f)
        assertNull(SpeechPace.wordsPerMinute(listOf("halo" to 2_000L)))
    }
}
