package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import com.onedayonesecond.data.TrackedTopic
import org.json.JSONArray
import org.json.JSONObject

/**
 * What is sent to the backend's `/tag` and how its answer is read. Pure JSON in and
 * out, so both directions can be unit-tested on a plain JVM. The shape is documented
 * in docs/JOURNAL_BACKEND.md.
 */
object TagRequest {

    /** The backend takes at most this many entries per request. */
    const val MAX_ENTRIES = 20
    const val MAX_TEXT = 4000
    const val MAX_VOCABULARY = 300
    const val MAX_TOPICS = 3
    private const val MAX_NAME = 40

    const val MAX_THEMES = 2
    private const val MAX_QUOTE = 80

    /**
     * @param entries up to [MAX_ENTRIES] entries with words.
     * @param tracked the topics the tagger may use, and nothing else. Empty sends the
     * older request (free topics from the vocabulary).
     * @param vocabulary the names used so far, keyed by [EntryTag.KIND_TOPIC],
     * [EntryTag.KIND_HABIT], [EntryTag.KIND_PERSON] and [EntryTag.KIND_THEME], most used first.
     */
    fun build(
        entries: List<Entry>,
        vocabulary: Map<String, List<String>>,
        tracked: List<TrackedTopic> = emptyList(),
    ): JSONObject {
        require(entries.size <= MAX_ENTRIES) { "At most $MAX_ENTRIES entries per request" }
        fun names(kind: String) = JSONArray(vocabulary[kind].orEmpty().take(MAX_VOCABULARY))
        val words = JSONObject()
            .put("habits", names(EntryTag.KIND_HABIT))
            .put("people", names(EntryTag.KIND_PERSON))
        if (tracked.isEmpty()) words.put("topics", names(EntryTag.KIND_TOPIC)) else words.put("themes", names(EntryTag.KIND_THEME))
        val request = JSONObject()
            .put(
                "entries",
                JSONArray(
                    entries.map { entry ->
                        JSONObject()
                            .put("id", entry.id)
                            .put("date", entry.date.toString())
                            .put("text", entry.text.orEmpty().trim().take(MAX_TEXT))
                    },
                ),
            )
            .put("vocabulary", words)
        if (tracked.isNotEmpty()) {
            request.put(
                "topics",
                JSONArray(tracked.map { JSONObject().put("name", it.name).put("description", it.description ?: JSONObject.NULL) }),
            )
        }
        return request
    }

    /**
     * The tags per entry id, for the ids in [sent] only. An entry the answer leaves out
     * is not in the map, so it is asked for again later rather than stored as untagged.
     * The backend already tidies the names; they are tidied again here, because the
     * phone stores them.
     */
    fun parse(reply: JSONObject, sent: Set<Long>, tracked: List<TrackedTopic> = emptyList()): Map<Long, TagSet> {
        val items = reply.optJSONArray("tags") ?: return emptyMap()
        // With a tracked list, a topic is one of its names exactly (spelled as the list does), or nothing.
        val trackedByKey = tracked.associateBy({ it.name.lowercase() }, { it.name })
        val out = LinkedHashMap<Long, TagSet>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (!item.has("entryId")) continue
            val id = item.optLong("entryId", -1)
            if (id !in sent || id in out) continue
            val topics = item.names("topics").let { names ->
                if (tracked.isEmpty()) names else names.mapNotNull { trackedByKey[it.lowercase()] }.distinct()
            }.take(MAX_TOPICS)
            out[id] = TagSet(
                topics = topics,
                habits = item.names("habits"),
                people = item.names("people"),
                themes = if (tracked.isEmpty()) emptyList() else item.themes(trackedByKey.keys),
                felt = com.onedayonesecond.data.Felt.parse(item.optString("felt").takeIf { item.has("felt") && !item.isNull("felt") }),
            )
        }
        return out
    }

    /** "  train   rides " → "Train rides". Empty for a name with no letters or digits. */
    fun tidy(name: String): String {
        val squashed = name.trim().replace(Regex("\\s+"), " ").trim('.', ',', ';', ':', '!', '?', '"', '\'', '#')
        if (squashed.none { it.isLetterOrDigit() }) return ""
        return (squashed.first().uppercaseChar() + squashed.drop(1)).take(MAX_NAME).trimEnd()
    }

    /** Themes that are not a tracked topic and not about moving, each with a short quote. */
    private fun JSONObject.themes(trackedKeys: Set<String>): List<TagSet.Theme> {
        val array = optJSONArray("themes") ?: return emptyList()
        val seen = HashSet<String>()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val name = tidy(o.optString("name"))
            val quote = o.optString("quote").trim().replace(Regex("\\s+"), " ")
            if (name.isEmpty() || quote.isEmpty() || quote.length > MAX_QUOTE) return@mapNotNull null
            if (name.lowercase() in trackedKeys || TopicRules.isMovement(name) || !seen.add(name.lowercase())) return@mapNotNull null
            TagSet.Theme(name, quote)
        }.take(MAX_THEMES)
    }

    private fun JSONObject.names(key: String): List<String> {
        val array = optJSONArray(key) ?: return emptyList()
        val seen = HashSet<String>()
        return (0 until array.length())
            .map { tidy(array.optString(it)) }
            .filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }
}
