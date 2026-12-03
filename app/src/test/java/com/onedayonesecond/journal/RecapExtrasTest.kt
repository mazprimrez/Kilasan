package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecapExtrasTest {

    private fun d(day: Int) = LocalDate.of(2026, 11, day)

    // Good days 1–6, harder days 10–13.
    private val moods = (1..6).associate { d(it) to Mood.GOOD } + (10..13).associate { d(it) to Mood.BAD } + (d(20) to Mood.NEUTRAL)
    private val facts = mapOf(
        d(1) to DayFacts(topics = setOf("reading"), moved = true, activities = setOf("strength training")),
        d(2) to DayFacts(topics = setOf("reading"), moved = true, people = setOf("mama")),
        d(3) to DayFacts(topics = setOf("reading"), moved = true),
        d(4) to DayFacts(moved = true),
        d(5) to DayFacts(people = setOf("mama")),
        d(10) to DayFacts(topics = setOf("work", "tired")),
        d(11) to DayFacts(topics = setOf("work")),
        d(12) to DayFacts(topics = setOf("tired")),
    )

    private fun bullet(kind: String, name: String, count: Int, text: String = "came with $name on $count of them") =
        DriverBullet(text, kind, name, count)

    @Test
    fun `a bullet must hold on at least half of the side's days, counted on the phone`() {
        val raw = MoodDrivers(
            good = listOf(
                bullet(DriverBullet.KIND_MOVED, "", 4, "you went to the gym or ran on 4 of them"),
                bullet(DriverBullet.KIND_TOPIC, "Reading", 3),
                bullet(DriverBullet.KIND_PERSON, "Mama", 2), // 2 of 6: under half
            ),
            harder = listOf(bullet(DriverBullet.KIND_TOPIC, "Work", 2), bullet(DriverBullet.KIND_TOPIC, "Tired", 2)),
        )
        val checked = RecapExtrasRules.check(raw, moods, facts)
        assertEquals(listOf(DriverBullet.KIND_MOVED, DriverBullet.KIND_TOPIC), checked.good.map { it.kind })
        assertEquals(6, checked.goodDays)
        assertEquals(4, checked.harderDays)
        assertEquals(2, checked.harder.size)
    }

    @Test
    fun `a bullet whose number is wrong is dropped`() {
        val wrong = MoodDrivers(good = listOf(bullet(DriverBullet.KIND_TOPIC, "Reading", 5)))
        assertTrue(RecapExtrasRules.check(wrong, moods, facts).good.isEmpty())
        val wrongText = MoodDrivers(good = listOf(bullet(DriverBullet.KIND_TOPIC, "Reading", 3, "reading on 5 of them")))
        assertTrue(RecapExtrasRules.check(wrongText, moods, facts).good.isEmpty())
    }

    @Test
    fun `causal wording is never kept`() {
        listOf("because", "caused", "made you", "lifted", "boosted").forEach { word ->
            val raw = MoodDrivers(good = listOf(bullet(DriverBullet.KIND_TOPIC, "Reading", 3, "reading $word your mood on 3 of them")))
            assertTrue(word, RecapExtrasRules.check(raw, moods, facts).good.isEmpty())
        }
        assertTrue(RecapExtrasRules.isCausal("Moving lifted the week"))
        assertTrue(!RecapExtrasRules.isCausal("Moving came with your best days"))
    }

    @Test
    fun `a side with fewer than 2 days has no bullets`() {
        val few = mapOf(d(1) to Mood.GREAT, d(10) to Mood.ROUGH, d(11) to Mood.BAD)
        val raw = MoodDrivers(good = listOf(bullet(DriverBullet.KIND_MOVED, "", 1)), harder = listOf(bullet(DriverBullet.KIND_TOPIC, "Work", 2)))
        val checked = RecapExtrasRules.check(raw, few, facts)
        assertTrue(checked.good.isEmpty())
        assertEquals(1, checked.goodDays)
        assertEquals(1, checked.harder.size)
    }

    @Test
    fun `the threshold is half the days and never under 2`() {
        assertEquals(2, RecapExtrasRules.threshold(2))
        assertEquals(2, RecapExtrasRules.threshold(3))
        assertEquals(4, RecapExtrasRules.threshold(7))
    }

    @Test
    fun `summaries are kept only for rows the recap shows`() {
        val rows = RecapRowDays(topics = listOf("Work" to listOf(d(1), d(2))), people = listOf("Mama" to listOf(d(2), d(5))))
        val items = listOf(
            ItemSummary(ItemSummary.KIND_TOPIC, "Work", "Deadlines and long meetings."),
            ItemSummary(ItemSummary.KIND_TOPIC, "Kerjaan", "Not a row."),
            ItemSummary(ItemSummary.KIND_PERSON, "Work", "Wrong kind."),
            ItemSummary(ItemSummary.KIND_PERSON, "Mama", "x".repeat(201)),
        )
        assertEquals(listOf("Work"), RecapExtrasRules.checkSummaries(items, rows).map { it.name })
    }

    @Test
    fun `summaries and drivers survive the letter's round trip`() {
        val letter = RecapLetter(
            itemSummaries = listOf(ItemSummary(ItemSummary.KIND_TOPIC, "Work", "Deadlines.")),
            moodDrivers = MoodDrivers(good = listOf(bullet(DriverBullet.KIND_MOVED, "", 4)), goodDays = 6, harderDays = 1),
        )
        val back = RecapLetter.decode(letter.encode())
        assertEquals(letter.itemSummaries, back.itemSummaries)
        assertEquals(letter.moodDrivers, back.moodDrivers)
        assertEquals("Deadlines.", back.summaryOf(ItemSummary.KIND_TOPIC, "work"))
        assertEquals(null, RecapLetter.decode(RecapLetter().encode()).moodDrivers)
    }
}
