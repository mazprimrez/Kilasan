package com.onedayonesecond.data

import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.TopicRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * The topics Recap sorts entries into, and what was decided on the suggestions. The
 * list is seeded once from the topics already tagged ([TopicRules.seed]). Adding a
 * topic has the current period tagged again; older recaps stay as they were tagged.
 */
class TopicRepository(
    private val dao: TopicDao,
    private val journal: JournalRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val seeding = Mutex()

    sealed interface AddResult {
        data class Added(val name: String, val id: Long = 0) : AddResult
        data class AlreadyTracked(val name: String) : AddResult
        data object Movement : AddResult
        data object Blank : AddResult
    }

    /** The topics being tracked, oldest first. */
    fun observeTracked(): Flow<List<TrackedTopic>> = dao.observeAll().map { all -> all.filterNot { it.archived } }

    fun observeDecisions(): Flow<List<TopicSuggestion>> = dao.observeDecisions()

    suspend fun tracked(): List<TrackedTopic> {
        ensureSeeded(LocalDate.now())
        return dao.all().filterNot { it.archived }
    }

    /** The topics the tagger may name: the tracked list without the automatic Went out and Saw people. */
    suspend fun forTagger(): List<TrackedTopic> = tracked().filter { it.builtIn == null }

    suspend fun decisions(periodKey: String): List<TopicSuggestion> = dao.decisions(periodKey)

    /** Fills the list the first time, from the topics already tagged. */
    suspend fun ensureSeeded(today: LocalDate) = seeding.withLock {
        if (dao.count() > 0) {
            ensureBuiltIns()
            return@withLock
        }
        val tags = PatternsCalculator.validDayTags(journal.allEntries(), journal.allTags())
        val at = now()
        dao.insertAll(TopicRules.seed(tags, today).mapIndexed { i, name -> TrackedTopic(name = name, createdAt = at + i) })
        ensureBuiltIns()
        // The period under way is tagged again with the list; finished ones keep their tags.
        retagCurrent(today)
    }

    /**
     * Starts tracking [raw]. A topic tracked before comes back; movement words are
     * refused (they show under Your body). On success the current week and month are
     * tagged again in the background by the caller's tag run.
     */
    suspend fun add(
        raw: String,
        today: LocalDate,
        tickOnWords: Boolean = true,
        tickOnPlace: Boolean = true,
        place: Home? = null,
    ): AddResult {
        val name = raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME)
        if (name.isEmpty()) return AddResult.Blank
        if (TopicRules.isMovement(name)) return AddResult.Movement
        ensureSeeded(today)
        val existing = dao.all().firstOrNull { it.name.equals(name, ignoreCase = true) }
        val id = when {
            existing == null -> dao.insert(
                TrackedTopic(
                    name = name,
                    createdAt = now(),
                    tickOnWords = tickOnWords,
                    tickOnPlace = tickOnPlace,
                    placeLat = place?.lat,
                    placeLng = place?.lng,
                    placeRadiusM = place?.radiusM,
                ),
            )
            existing.archived -> existing.id.also {
                dao.setArchived(it, false)
                dao.setTickOptions(it, tickOnWords, tickOnPlace)
                if (place != null) dao.setPlace(it, place.lat, place.lng, place.radiusM)
            }
            else -> return AddResult.AlreadyTracked(existing.name)
        }
        retagCurrent(today)
        return AddResult.Added(existing?.name ?: name, id)
    }

    suspend fun setTickOptions(id: Long, words: Boolean, place: Boolean) = dao.setTickOptions(id, words, place)

    suspend fun setPlace(id: Long, place: Home?) = dao.setPlace(id, place?.lat, place?.lng, place?.radiusM)

    suspend fun clearPlaces() = dao.clearPlaces()

    /** Went out and Saw people are on every list, once. Stopping one archives it like any topic. */
    private suspend fun ensureBuiltIns() {
        val all = dao.all()
        val at = now()
        BUILT_INS.forEachIndexed { i, (key, name) ->
            if (all.none { it.builtIn == key }) dao.insert(TrackedTopic(name = name, createdAt = at + i, builtIn = key))
        }
    }

    /** Stops tracking: entries and their old tags stay; the topic only leaves new tagging. */
    suspend fun stopTracking(id: Long) = dao.setArchived(id, true)

    /** Undo for [stopTracking]. */
    suspend fun resumeTracking(id: Long) = dao.setArchived(id, false)

    /** "Track it" on a suggestion: tracks it and remembers the decision for the period. */
    suspend fun trackSuggestion(s: TopicRules.Suggestion, periodKey: String, today: LocalDate): AddResult {
        val result = add(s.name, today)
        dao.upsertDecision(TopicSuggestion(s.name, s.days, s.quote, periodKey, TopicSuggestion.STATUS_TRACKED))
        return result
    }

    /** "Not now": hidden until it has come up on [TopicRules.DISMISS_EXTRA_DAYS] more days. */
    suspend fun dismissSuggestion(s: TopicRules.Suggestion, periodKey: String) =
        dao.upsertDecision(
            TopicSuggestion(s.name, s.days, s.quote, periodKey, TopicSuggestion.STATUS_DISMISSED, dismissedAtDays = s.days),
        )

    /** The suggestions for [period] (its whole span), from the themes in its tags. */
    suspend fun suggestionsFor(period: RecapPeriod): List<TopicRules.Suggestion> {
        val entries = journal.entriesBetween(period.start, period.end)
        val tags = journal.tagsBetween(period.start, period.end)
        return TopicRules.suggestions(
            TopicRules.themeDays(entries, tags),
            tracked().map { it.name },
            dao.decisions(period.key),
        )
    }

    /** The current week and month are tagged again with the new list; older ones stay as written. */
    private suspend fun retagCurrent(today: LocalDate) {
        val start = minOf(RecapPeriod.weekOf(today).start, RecapPeriod.monthOf(today).start)
        journal.markForRetag(start, today)
    }

    private companion object {
        const val MAX_NAME = 40
        val BUILT_INS = listOf(
            TrackedTopic.BUILT_IN_WENT_OUT to "Went out",
            TrackedTopic.BUILT_IN_SAW_PEOPLE to "Saw people",
        )
    }
}
