package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.Recap
import java.security.MessageDigest
import java.time.LocalDate

/**
 * What a recap was written from, as a fingerprint: every entry of the period by id and
 * the moment its words last changed, and every day's mood. A recap whose stored
 * fingerprint differs from today's was written from an older version of the period.
 */
object RecapSource {

    /**
     * @param periods the period's period days (with their flow), when the cycle is on:
     * marking or unmarking one changes the fingerprint, so the letter offers "Write it
     * again". Without any, the fingerprint is what it was before the cycle existed.
     */
    fun hash(entries: Collection<Entry>, moods: Map<LocalDate, Mood?>, periods: Map<LocalDate, String> = emptyMap()): String {
        val text = buildString {
            entries.sortedBy { it.id }.forEach { append("e:").append(it.id).append(':').append(it.updatedAt).append('\n') }
            moods.filterValues { it != null }.toSortedMap().forEach { (date, mood) ->
                append("m:").append(date).append(':').append(mood!!.name).append('\n')
            }
            periods.toSortedMap().forEach { (date, flow) -> append("p:").append(date).append(':').append(flow).append('\n') }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    /**
     * How the period moved on since [recap] was written, or null when it has not (or
     * when [recap] is in layout 1, which kept no fingerprint; it says "old layout" instead).
     *
     * @property added entries added since, when that is what changed; 0 when entries were
     * only edited or deleted, or a mood changed.
     */
    data class Staleness(val added: Int)

    /** The fingerprint input for period days: each date and its flow. */
    fun periodsOf(flows: Map<LocalDate, com.onedayonesecond.data.PeriodFlow?>, start: LocalDate, end: LocalDate): Map<LocalDate, String> =
        flows.filterKeys { !it.isBefore(start) && !it.isAfter(end) }.mapValues { it.value?.name ?: "-" }

    fun staleness(
        recap: Recap,
        entries: Collection<Entry>,
        moods: Map<LocalDate, Mood?>,
        periods: Map<LocalDate, String> = emptyMap(),
    ): Staleness? {
        if (recap.schemaVersion < Recap.LAYOUT_V2 || recap.sourceHash.isEmpty()) return null
        if (hash(entries, moods, periods) == recap.sourceHash) return null
        return Staleness(added = (entries.size - recap.entryCount).coerceAtLeast(0))
    }

    /** "You've added 2 entries since this was written." or, when nothing was added, a plainer line. */
    fun describe(staleness: Staleness): String = when (staleness.added) {
        0 -> "Your entries or period days changed since this was written."
        1 -> "You've added 1 entry since this was written."
        else -> "You've added ${staleness.added} entries since this was written."
    }
}
