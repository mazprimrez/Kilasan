package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.ProcessingState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TagRequestTest {

    private val date = LocalDate.of(2026, 11, 16)

    private fun entry(id: Long, text: String?, processing: ProcessingState = ProcessingState.DONE) =
        Entry(id = id, date = date, createdAt = id, type = EntryType.WRITTEN, text = text, processing = processing)

    @Test
    fun `the request carries each entry's id, date and words, and the vocabulary by kind`() {
        val request = TagRequest.build(
            listOf(entry(7, "  Abis gym.  "), entry(8, "x".repeat(5000))),
            mapOf(EntryTag.KIND_TOPIC to listOf("Work"), EntryTag.KIND_PERSON to listOf("Mama", "Raka")),
        )

        val first = request.getJSONArray("entries").getJSONObject(0)
        assertEquals(7L, first.getLong("id"))
        assertEquals("2026-11-16", first.getString("date"))
        assertEquals("Abis gym.", first.getString("text"))
        assertEquals(TagRequest.MAX_TEXT, request.getJSONArray("entries").getJSONObject(1).getString("text").length)
        val vocabulary = request.getJSONObject("vocabulary")
        assertEquals("Work", vocabulary.getJSONArray("topics").getString(0))
        assertEquals(0, vocabulary.getJSONArray("habits").length())
        assertEquals(2, vocabulary.getJSONArray("people").length())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `no more than twenty entries go in one request`() {
        TagRequest.build((1L..21L).map { entry(it, "a") }, emptyMap())
    }

    @Test
    fun `the answer is read for the entries that were sent only, tidied, at most three topics`() {
        val reply = JSONObject(
            """
            {"tags": [
              {"entryId": 7, "topics": ["work", "Work", " launch ", "Health", "Money"], "habits": ["gym."], "people": ["Raka", ""]},
              {"entryId": 99, "topics": ["Nope"], "habits": [], "people": []},
              {"entryId": 7, "topics": ["Again"], "habits": [], "people": []},
              {"topics": ["No id"]}
            ]}
            """,
        )

        val tags = TagRequest.parse(reply, setOf(7L, 8L))

        assertEquals(setOf(7L), tags.keys) // 8 was left out by the answer: asked again later
        assertEquals(TagSet(listOf("Work", "Launch", "Health"), listOf("Gym"), listOf("Raka")), tags[7])
    }

    @Test
    fun `an entry about nothing in particular is stored as one none row`() {
        val rows = TagSet().rows(5, "hash", 10)
        assertEquals(1, rows.size)
        assertEquals(EntryTag.KIND_NONE, rows.single().kind)
        assertEquals(TagSet(), TagSet.of(rows))

        val some = TagSet(listOf("Work"), listOf("Gym"), listOf("Raka")).rows(5, "hash", 10)
        assertEquals(listOf(EntryTag.KIND_TOPIC, EntryTag.KIND_HABIT, EntryTag.KIND_PERSON), some.map { it.kind })
        assertTrue(some.all { it.sourceHash == "hash" && it.entryId == 5L })
    }

    @Test
    fun `an entry needs tags until it has tags for its words as they are`() {
        val hash = TagHash.of("Abis gym.")!!
        assertTrue(TagHash.needsTags(entry(1, "Abis gym."), null))
        assertFalse(TagHash.needsTags(entry(1, "Abis gym."), hash))
        // Spacing alone does not change the words.
        assertFalse(TagHash.needsTags(entry(1, " Abis   gym. "), hash))
        assertTrue(TagHash.needsTags(entry(1, "Ga jadi gym."), hash))
        // No words, or still being typed out: nothing to tag yet.
        assertFalse(TagHash.needsTags(entry(1, "  "), null))
        assertFalse(TagHash.needsTags(entry(1, "Typed so far", ProcessingState.PENDING), null))
        assertNull(TagHash.of(null))
    }

    @Test
    fun `tags from older rules are made again but keep counting until then`() {
        // Version 1 hashed the words alone (SHA-256, first 16 bytes in hex).
        val words = "Hari ini aku berenang."
        val v1 = java.security.MessageDigest.getInstance("SHA-256").digest(words.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }
        assertTrue("tagged again under the new rules", TagHash.needsTags(entry(1, words), v1))
        assertTrue("old tags still count meanwhile", TagHash.matches(words, v1))
        assertTrue(TagHash.matches(words, TagHash.of(words)))
        assertFalse(TagHash.needsTags(entry(1, words), TagHash.of(words)))
        // Changed words: neither version counts.
        assertFalse(TagHash.matches("Ga jadi berenang.", v1))
        assertFalse(TagHash.matches(words, null))
    }

    private val tracked = listOf(
        com.onedayonesecond.data.TrackedTopic(id = 1, name = "Work", createdAt = 0),
        com.onedayonesecond.data.TrackedTopic(id = 2, name = "Film photography", description = "Shooting and developing film", createdAt = 0),
    )

    @Test
    fun `with a tracked list the request sends it and no free topic vocabulary`() {
        val request = TagRequest.build(listOf(entry(7, "x")), mapOf(EntryTag.KIND_TOPIC to listOf("Kerjaan")), tracked)
        val topics = request.getJSONArray("topics")
        assertEquals("Work", topics.getJSONObject(0).getString("name"))
        assertEquals("Shooting and developing film", topics.getJSONObject(1).getString("description"))
        assertFalse(request.getJSONObject("vocabulary").has("topics"))
    }

    @Test
    fun `the tagger never stores a topic outside the tracked list`() {
        val reply = JSONObject(
            """{"tags":[{"entryId":7,"topics":["work","Kerjaan","Side projects","Film Photography"],"habits":[],"people":[],
            "themes":[{"name":"Side projects","quote":"fixing the app"},{"name":"Morning runs","quote":"ran"},{"name":"Work","quote":"w"}]}]}""",
        )
        val set = TagRequest.parse(reply, setOf(7L), tracked).getValue(7L)
        assertEquals(listOf("Work", "Film photography"), set.topics)
        assertEquals(listOf(TagSet.Theme("Side projects", "fixing the app")), set.themes)
    }

    @Test
    fun `felt is read when it is one of the three, and left out otherwise`() {
        val reply = JSONObject(
            """{"tags":[{"entryId":7,"topics":[],"habits":[],"people":[],"felt":"tired"},
            {"entryId":8,"topics":[],"habits":[],"people":[],"felt":null},
            {"entryId":9,"topics":[],"habits":[],"people":[],"felt":"angry"}]}""",
        )
        val sets = TagRequest.parse(reply, setOf(7L, 8L, 9L), tracked)
        assertEquals(com.onedayonesecond.data.Felt.TIRED, sets.getValue(7L).felt)
        assertEquals(null, sets.getValue(8L).felt)
        assertEquals(null, sets.getValue(9L).felt)
    }
}
