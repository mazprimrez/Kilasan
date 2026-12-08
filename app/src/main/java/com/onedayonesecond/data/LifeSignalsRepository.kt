package com.onedayonesecond.data

import com.onedayonesecond.journal.Geo
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.TickRules
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** A tracked topic on one day, as the Day chips and the Sheet show it. */
data class DayChip(val topic: TrackedTopic, val ticked: Boolean, val manual: Boolean)

/**
 * Ticks, phone days and emotion days: everything the life signals keep, on the phone
 * only. Ticks are resolved here from the one tracked list, so the Day chips, the Sheet
 * and the recaps never disagree.
 */
class LifeSignalsRepository(
    private val dao: LifeSignalsDao,
    private val topics: TopicRepository,
    private val journal: JournalRepository,
    val prefs: LifeSignalsPrefs,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** The tracked list on [date], in list order. */
    fun observeDay(date: LocalDate): Flow<List<DayChip>> = combine(
        topics.observeTracked(),
        dao.observeTicksBetween(date, date),
        journal.observeEntriesBetween(date, date),
        journal.observeTagsBetween(date, date),
        prefs.switches,
    ) { tracked, ticks, entries, tags, switches ->
        val dayTags = PatternsCalculator.validDayTags(entries, tags)
        val byTopic = ticks.associateBy { it.topicId }
        tracked.map { topic ->
            val tick = byTopic[topic.id]
            DayChip(
                topic = topic,
                ticked = TickRules.ticked(topic, tick, TickRules.wordsEvidence(topic, dayTags, switches.tickFromNotes)),
                manual = tick?.state == TickState.MANUAL_ON || tick?.state == TickState.MANUAL_OFF,
            )
        }
    }

    /** The days each tracked topic is ticked on between [start] and [end], as tags Recap can count. */
    fun observeTickedDays(start: LocalDate, end: LocalDate): Flow<Map<TrackedTopic, Set<LocalDate>>> = combine(
        topics.observeTracked(),
        dao.observeTicksBetween(start, end),
        journal.observeEntriesBetween(start, end),
        journal.observeTagsBetween(start, end),
        prefs.switches,
    ) { tracked, ticks, entries, tags, switches ->
        val dates = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()
        TickRules.tickedDays(tracked, ticks, PatternsCalculator.validDayTags(entries, tags), switches.tickFromNotes, dates)
    }

    /** A chip or switch tapped: the opposite of what shows, kept as a manual choice. */
    suspend fun toggle(date: LocalDate, topicId: Long, showing: Boolean) {
        dao.upsertTick(TickRules.toggled(dao.tick(date, topicId), date, topicId, showing, now()))
    }

    /** "Reset to automatic" in the Sheet, for every topic on [date]. */
    suspend fun resetDay(date: LocalDate) {
        dao.ticksBetween(date, date).forEach { tick ->
            val reset = TickRules.reset(tick)
            if (reset == null) dao.deleteTick(date, tick.topicId) else dao.upsertTick(reset.copy(updatedAt = now()))
        }
    }

    /**
     * Place evidence from one fix, taken when an entry was made today. Only the outcome is
     * kept (which topics the day was at); the coordinates are dropped right here.
     */
    suspend fun recordFix(date: LocalDate, lat: Double, lng: Double) {
        val home = prefs.home.first()
        val at = now()
        for (topic in topics.tracked()) {
            val hit = when {
                topic.builtIn == TrackedTopic.BUILT_IN_WENT_OUT ->
                    home != null && !Geo.inside(lat, lng, home.lat, home.lng, home.radiusM)
                topic.builtIn != null -> false
                topic.tickOnPlace && topic.hasPlace ->
                    Geo.inside(lat, lng, topic.placeLat!!, topic.placeLng!!, topic.placeRadiusM!!)
                else -> false
            }
            if (hit) dao.upsertTick(TickRules.withPlace(dao.tick(date, topic.id), date, topic.id, at))
        }
    }

    fun observePhoneDays(start: LocalDate, end: LocalDate): Flow<List<PhoneDay>> = dao.observePhoneDaysBetween(start, end)

    suspend fun phoneDays(start: LocalDate, end: LocalDate): List<PhoneDay> = dao.phoneDaysBetween(start, end)

    suspend fun savePhoneDays(days: List<PhoneDay>) = dao.upsertPhoneDays(days)

    fun observeEmotionDays(start: LocalDate, end: LocalDate): Flow<List<EmotionDay>> = dao.observeEmotionDaysBetween(start, end)

    /** The day labels for [dates], worked out again from their entries' estimates. A day without one has no row. */
    suspend fun setEmotionDays(labels: Map<LocalDate, Felt?>) {
        val (set, cleared) = labels.entries.partition { it.value != null }
        if (cleared.isNotEmpty()) dao.deleteEmotionDays(cleared.map { it.key })
        if (set.isNotEmpty()) dao.upsertEmotionDays(set.map { EmotionDay(it.key, it.value!!) })
    }

    /**
     * Delete life signals: phone days, emotion days, home, topic places and every automatic
     * tick. Topics, entries and manual ticks stay. No undo.
     */
    suspend fun deleteAll() {
        dao.deletePhoneDays()
        dao.deleteAllEmotionDays()
        dao.deleteAutoTicks()
        dao.clearEvidence()
        topics.clearPlaces()
        prefs.removeHome()
        journal.deleteFeltTags()
    }
}
