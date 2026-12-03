package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.ProcessingState
import com.onedayonesecond.data.TopicSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TopicRulesTest {

    private fun d(day: Int) = LocalDate.of(2026, 11, day)
    private fun theme(name: String, day: Int, quote: String = "q$day") = TopicRules.ThemeDay(name, d(day), quote)
    private fun dayTag(kind: String, value: String, day: Int) = PatternsCalculator.Companion.DayTag(d(day), kind, value)

    @Test
    fun `the list starts from the topics already tagged on 2 or more days, movement left out`() {
        val tags = listOf(
            dayTag(EntryTag.KIND_TOPIC, "Work", 1), dayTag(EntryTag.KIND_TOPIC, "Work", 2), dayTag(EntryTag.KIND_TOPIC, "work", 3),
            dayTag(EntryTag.KIND_HABIT, "Reading", 1), dayTag(EntryTag.KIND_HABIT, "Reading", 4),
            dayTag(EntryTag.KIND_HABIT, "Gym", 1), dayTag(EntryTag.KIND_HABIT, "Gym", 2),
            dayTag(EntryTag.KIND_TOPIC, "Travel", 5),
        )
        assertEquals(listOf("Work", "Reading"), TopicRules.seed(tags, d(30)))
    }

    @Test
    fun `with nothing tagged yet the list starts from the defaults`() {
        assertEquals(TopicRules.DEFAULT_SEED, TopicRules.seed(emptyList(), d(30)))
    }

    @Test
    fun `a theme is suggested once it came up on 3 distinct days`() {
        val two = listOf(theme("Side projects", 1), theme("Side projects", 1), theme("Side projects", 2))
        assertTrue(TopicRules.suggestions(two, emptyList(), emptyList()).isEmpty())
        val three = two + theme("Side projects", 5)
        val s = TopicRules.suggestions(three, emptyList(), emptyList()).single()
        assertEquals("Side projects", s.name)
        assertEquals(3, s.days)
        assertEquals("q1", s.quote)
    }

    @Test
    fun `movement and tracked names are never suggested`() {
        val themes = (1..4).flatMap { listOf(theme("Morning runs", it), theme("Freediving trips", it), theme("work", it)) }
        assertTrue(TopicRules.suggestions(themes, listOf("Work"), emptyList()).isEmpty())
        assertTrue(TopicRules.isMovement("Gym"))
        assertTrue(TopicRules.isMovement("Olahraga pagi"))
        assertFalse(TopicRules.isMovement("Side projects"))
    }

    @Test
    fun `not now hides a suggestion until it came up on 3 more days`() {
        val dismissed = TopicSuggestion("Learning", 4, "q", "month-2026-11", TopicSuggestion.STATUS_DISMISSED, dismissedAtDays = 4)
        fun on(days: Int) = (1..days).map { theme("Learning", it) }
        assertTrue(TopicRules.suggestions(on(6), emptyList(), listOf(dismissed)).isEmpty())
        assertEquals(7, TopicRules.suggestions(on(7), emptyList(), listOf(dismissed)).single().days)
        val tracked = dismissed.copy(status = TopicSuggestion.STATUS_TRACKED)
        assertTrue(TopicRules.suggestions(on(9), emptyList(), listOf(tracked)).isEmpty())
    }

    @Test
    fun `at most three suggestions, most days first`() {
        val themes = listOf("A" to 3, "B" to 6, "C" to 4, "D" to 5).flatMap { (n, days) -> (1..days).map { theme(n, it) } }
        assertEquals(listOf("B", "D", "C"), TopicRules.suggestions(themes, emptyList(), emptyList()).map { it.name })
    }

    @Test
    fun `themes of edited entries no longer count`() {
        val entry = Entry(id = 1, date = d(3), createdAt = 0, type = EntryType.WRITTEN, text = "now different", processing = ProcessingState.DONE)
        val old = EntryTag(entryId = 1, kind = EntryTag.KIND_THEME, value = "Side projects", taggedAt = 0, sourceHash = TagHash.of("before")!!, quote = "x")
        assertTrue(TopicRules.themeDays(listOf(entry), listOf(old)).isEmpty())
        val fresh = old.copy(sourceHash = TagHash.of("now different")!!)
        assertEquals(listOf(TopicRules.ThemeDay("Side projects", d(3), "x")), TopicRules.themeDays(listOf(entry), listOf(fresh)))
    }

    @Test
    fun `a stale hash keeps tags counting but asks for new ones`() {
        val stale = TagHash.stale("Some words")!!
        assertTrue(TagHash.matches("Some words", stale))
        val entry = Entry(id = 1, date = d(3), createdAt = 0, type = EntryType.WRITTEN, text = "Some words", processing = ProcessingState.DONE)
        assertTrue(TagHash.needsTags(entry, stale))
    }
}
