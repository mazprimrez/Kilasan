package com.onedayonesecond.journal

import com.onedayonesecond.ai.JournalAi
import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.JournalRepository
import com.onedayonesecond.data.TopicRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest

/**
 * Has entries tagged with their topics, habits and people, a batch at a time, oldest
 * first. An entry is tagged again when its words change; its old tags stop counting
 * as soon as they do (see [PatternsCalculator]).
 */
class EntryTagger(
    private val journal: JournalRepository,
    private val ai: JournalAi,
    private val topics: TopicRepository,
    /** Where the day's felt estimate goes. Null in tests that only tag. */
    private val signals: com.onedayonesecond.data.LifeSignalsRepository? = null,
) {

    /** How many entries with words there are, and how many have tags for their words as they are. */
    data class Progress(val total: Int, val tagged: Int) {
        val left: Int get() = total - tagged
        val done: Boolean get() = tagged >= total
    }

    val isConfigured: Boolean get() = ai.isConfigured

    @OptIn(ExperimentalCoroutinesApi::class)
    fun progress(): Flow<Progress> =
        combine(journal.observeEntriesVersion(), journal.observeTaggedHashes()) { _, hashes -> hashes }
            .mapLatest { hashes ->
                val tagged = hashes.associate { it.entryId to it.sourceHash }
                val withWords = journal.allEntries().filter { TagHash.of(it.text) != null }
                Progress(
                    total = withWords.size,
                    tagged = withWords.count { !TagHash.needsTags(it, tagged[it.id]) },
                )
            }

    /** Entries whose words have no tags yet, or tags for older words, oldest first. */
    suspend fun pending(): List<Entry> {
        val tagged = journal.taggedHashes()
        return journal.allEntries().filter { TagHash.needsTags(it, tagged[it.id]) }
    }

    /**
     * Tags the next batch. Throws what [JournalAi.tag] throws.
     *
     * @return how many entries were tagged: 0 when nothing was waiting, or when the
     * answer left every entry out.
     */
    suspend fun tagNextBatch(): Int {
        val batch = pending().take(TagRequest.MAX_ENTRIES)
        if (batch.isEmpty()) return 0
        val hashes = batch.associate { it.id to TagHash.of(it.text)!! }
        val tracked = topics.forTagger()
        val reply = ai.tag(TagRequest.build(batch, journal.vocabulary(), tracked))
        val tags = TagRequest.parse(reply, hashes.keys, tracked)
        var stored = 0
        val estimateFelt = signals?.prefs?.current()?.estimateFelt ?: false
        val dates = HashSet<java.time.LocalDate>()
        for ((id, set) in tags) {
            // The words may have changed while the request was out; those tags would describe old words.
            val now = journal.entry(id) ?: continue
            if (TagHash.of(now.text) != hashes[id]) continue
            // A theme's quote must be the entry's own words.
            val words = squash(now.text.orEmpty())
            val checked = set.copy(
                themes = set.themes.filter { squash(it.quote) in words },
                // "Estimate how it felt" off: nothing is collected.
                felt = set.felt.takeIf { estimateFelt },
            )
            journal.setTags(id, checked, hashes.getValue(id))
            dates += now.date
            stored++
        }
        if (estimateFelt) refreshEmotionDays(dates)
        return stored
    }

    /** Each day's label from its entries' estimates, worked out again for [dates]. */
    private suspend fun refreshEmotionDays(dates: Set<java.time.LocalDate>) {
        val signals = signals ?: return
        if (dates.isEmpty()) return
        val felt = journal.feltBetween(dates.min(), dates.max())
        signals.setEmotionDays(dates.associateWith { FeltRules.dayLabel(felt[it].orEmpty()) })
    }

    private fun squash(text: String) = text.lowercase().replace(Regex("\\s+"), " ").trim()
}
