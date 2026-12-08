package com.onedayonesecond.journal

import com.onedayonesecond.data.Felt
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PhoneDay
import com.onedayonesecond.data.SignalSwitches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LifeSignalsRecapTest {

    private val start = LocalDate.of(2026, 11, 1)
    private val dates = (0L until 30L).map { start.plusDays(it) }

    private fun info(phase: CyclePhase, fertile: Boolean = false, ovulation: Boolean = false) =
        CycleDayInfo(phase = phase, cycleDay = 1, fertile = fertile, ovulation = ovulation, complete = true)

    @Test
    fun `cycle days fall into period, after period, fertile window and luteal`() {
        assertEquals(CyclePart.PERIOD, CyclePart.of(info(CyclePhase.PERIOD)))
        assertEquals(CyclePart.AFTER, CyclePart.of(info(CyclePhase.FOLLICULAR)))
        assertEquals(CyclePart.FERTILE, CyclePart.of(info(CyclePhase.FOLLICULAR, fertile = true)))
        assertEquals(CyclePart.LUTEAL, CyclePart.of(info(CyclePhase.LUTEAL)))
    }

    @Test
    fun `a part under three mood days is too few, and the heading names the part furthest from usual`() {
        val parts = dates.associateWith { d ->
            val i = dates.indexOf(d)
            when {
                i < 5 -> info(CyclePhase.PERIOD)
                i < 10 -> info(CyclePhase.FOLLICULAR)
                i < 16 -> info(CyclePhase.FOLLICULAR, fertile = true, ovulation = i == 14)
                else -> info(CyclePhase.LUTEAL)
            }
        }
        val moods = buildMap {
            (0 until 5).forEach { put(dates[it], Mood.BAD) }
            put(dates[5], Mood.NEUTRAL)
            put(dates[6], Mood.NEUTRAL)
            (10 until 16).forEach { put(dates[it], Mood.GREAT) }
            (16 until 30).forEach { put(dates[it], Mood.NEUTRAL) }
        }
        val cycle = LifeSignalsRecap.cycle(dates, parts, moods, moved = setOf(dates[0], dates[11]))!!
        val after = cycle.lines.single { it.part == CyclePart.AFTER }
        assertTrue(after.tooFew)
        assertEquals(1, cycle.lines.single { it.part == CyclePart.PERIOD }.movedDays)
        assertEquals(dates[14], cycle.ovulation)
        assertEquals(DateSpan(dates[10], dates[15]), cycle.fertile)
        // Usual is about 3.2; the fertile window (5.0) is further than the period (2.0).
        assertEquals("Mood was highest in the fertile window", cycle.heading)
    }

    @Test
    fun `mood links sort into watching, little link and too few, and switches leave signals out`() {
        val moods = dates.associateWith { if (dates.indexOf(it) % 2 == 0) Mood.GREAT else Mood.BAD }
        val even = dates.filterIndexed { i, _ -> i % 2 == 0 }.toSet()
        val ticked = mapOf("Gym" to even, "Rare" to setOf(dates[0], dates[2]))
        val phone = dates.map { PhoneDay(it, firstUnlockMin = if (it in even) 7 * 60 else 10 * 60, rainMm = 0f) }
        val felt = mapOf(dates[0] to Felt.CHEERFUL, dates[1] to Felt.CHEERFUL)
        val links = LifeSignalsRecap.moodLinks(dates, moods, ticked, phone, felt, SignalSwitches(), MoodSignals.MONTH_MIN_SIDE)!!
        assertEquals(listOf("Gym", "Late first unlock"), links.watching.map { it.split.name }.sorted())
        assertEquals(listOf("Rain", "Rare"), links.tooFew.map { it.split.name }.sorted()) // rain: never over 5 mm
        assertEquals(1, links.felt!!.matched)
        assertEquals(2, links.felt!!.comparable)

        val off = LifeSignalsRecap.moodLinks(
            dates, moods, emptyMap(), phone, felt,
            SignalSwitches(phoneUse = false, weather = false, estimateFelt = false), MoodSignals.MONTH_MIN_SIDE,
        )
        assertNull(off)
    }

    @Test
    fun `around you leaves out what is switched off`() {
        val phone = listOf(PhoneDay(start, firstUnlockMin = 425, screenMin = 210, rainMm = 3f))
        val day = LifeSignalsRecap.aroundYou(listOf(start), phone, mapOf(start to Felt.CALM), SignalSwitches(weather = false))[start]!!
        assertEquals(425, day.firstUnlockMin)
        assertNull(day.rainMm)
        assertEquals(Felt.CALM, day.felt)
        assertEquals("7:05", LifeSignalsRecap.clock(425))
        assertEquals("3.5", LifeSignalsRecap.hours(210))
    }
}
