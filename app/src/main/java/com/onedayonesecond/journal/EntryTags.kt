package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import java.security.MessageDigest

/** What one entry is about, as the AI service tagged it. */
data class TagSet(
    val topics: List<String> = emptyList(),
    val habits: List<String> = emptyList(),
    val people: List<String> = emptyList(),
    /** What the entry is about that no tracked topic covers, with a short quote from it. */
    val themes: List<Theme> = emptyList(),
    /** How the words felt, estimated with the tags; null when the model did not say. */
    val felt: com.onedayonesecond.data.Felt? = null,
) {
    data class Theme(val name: String, val quote: String)

    val isEmpty: Boolean get() = topics.isEmpty() && habits.isEmpty() && people.isEmpty() && themes.isEmpty()

    /**
     * The rows to store for [entryId]. An entry about nothing in particular gets one
     * [EntryTag.KIND_NONE] row, so it is not sent again until its words change.
     */
    fun rows(entryId: Long, sourceHash: String, taggedAt: Long): List<EntryTag> {
        fun of(kind: String, values: List<String>) =
            values.map { EntryTag(entryId = entryId, kind = kind, value = it, taggedAt = taggedAt, sourceHash = sourceHash) }
        val themeRows = themes.map {
            EntryTag(entryId = entryId, kind = EntryTag.KIND_THEME, value = it.name, taggedAt = taggedAt, sourceHash = sourceHash, quote = it.quote)
        }
        val rows = of(EntryTag.KIND_TOPIC, topics) + of(EntryTag.KIND_HABIT, habits) + of(EntryTag.KIND_PERSON, people) + themeRows +
            of(EntryTag.KIND_FELT, listOfNotNull(felt?.label))
        return rows.ifEmpty { of(EntryTag.KIND_NONE, listOf("")) }
    }

    companion object {
        /** The tags in [rows] (all of one entry) as a set; the "none" marker reads as an empty set. */
        fun of(rows: Collection<EntryTag>): TagSet = TagSet(
            topics = rows.filter { it.kind == EntryTag.KIND_TOPIC }.map { it.value },
            habits = rows.filter { it.kind == EntryTag.KIND_HABIT }.map { it.value },
            people = rows.filter { it.kind == EntryTag.KIND_PERSON }.map { it.value },
            themes = rows.filter { it.kind == EntryTag.KIND_THEME }.map { Theme(it.value, it.quote.orEmpty()) },
            felt = rows.firstOrNull { it.kind == EntryTag.KIND_FELT }?.let { com.onedayonesecond.data.Felt.parse(it.value) },
        )
    }
}

/** Fingerprints an entry's words, so tags know which version of them they describe. */
object TagHash {

    /**
     * The tagging rules' version. Raise it when the backend's tag prompt changes in a way
     * old tags miss (version 2: moving is named as an activity, "berenang" → "Swimming"),
     * so every entry is tagged again (version 3: each entry also gets how it felt, Calm, Tired or Cheerful). Old tags keep counting until their entry's new ones
     * arrive ([matches]).
     */
    const val VERSION = 3

    /** Null for an entry without words: there is nothing to tag. */
    fun of(text: String?): String? = hash(text, "v$VERSION\n")

    /**
     * A fingerprint that still [matches] [text] but that [needsTags] treats as out of
     * date: the entry's tags keep counting until new ones replace them. Used to tag a
     * period again after the tracked topics change.
     */
    fun stale(text: String?): String? = v1(text)

    /** The hash version 1 used: the words alone. */
    private fun v1(text: String?): String? = hash(text, "")

    /** Whether tags made with [sourceHash] still belong to [text]: its words unchanged, in this or the first version. */
    fun matches(text: String?, sourceHash: String?): Boolean =
        sourceHash != null && (sourceHash == of(text) || sourceHash == v1(text))

    private fun hash(text: String?, prefix: String): String? {
        val words = text?.trim()?.replace(Regex("\\s+"), " ")?.ifEmpty { null } ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest((prefix + words).toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    /**
     * True when [entry] has words that were never tagged, were tagged before they last
     * changed, or were tagged under older rules. Entries still waiting to be typed out
     * are left until they are done.
     */
    fun needsTags(entry: Entry, taggedHash: String?): Boolean {
        if (entry.processing != com.onedayonesecond.data.ProcessingState.DONE) return false
        val hash = of(entry.text) ?: return false
        return hash != taggedHash
    }
}
