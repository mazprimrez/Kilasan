package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryTag
import com.onedayonesecond.data.TopicSuggestion
import java.time.LocalDate

/**
 * The rules behind tracked topics, pure Kotlin so they are unit-tested on a plain JVM:
 * which topics the list starts with, which themes become suggestions, and when
 * "Not now" lets one come back.
 */
object TopicRules {

    /** Used only when nothing was ever tagged: a phone with no history yet. */
    val DEFAULT_SEED = listOf("Work", "Reading", "Tired", "Film photography", "Travel", "Cooking")

    const val SEED_LOOKBACK_DAYS = 90L
    const val MAX_SEED = 8

    /** A theme needs this many distinct days in the period before it is suggested. */
    const val SUGGEST_MIN_DAYS = 3

    /** "Not now" hides a suggestion until it has come up on this many more days. */
    const val DISMISS_EXTRA_DAYS = 3

    const val MAX_SUGGESTIONS = 3

    /** Movement words that are never a topic or a suggestion: they belong to Your body. */
    private val MOVEMENT_WORDS = setOf(
        "gym", "run", "runs", "running", "jog", "jogging", "swim", "swimming", "walk", "walks", "walking",
        "workout", "workouts", "exercise", "exercising", "olahraga", "fitness", "training", "freediving",
        "diving", "yoga", "pilates", "cycling", "bike", "biking", "hiking", "lari", "renang", "berenang",
        "sepeda", "senam", "stretching", "sport", "sports",
    )

    /** True for a name about moving ("Gym", "Morning runs", "Freediving trips"). */
    fun isMovement(name: String): Boolean {
        if (Activities.isActivity(name)) return true
        return name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).any { it in MOVEMENT_WORDS || Activities.isActivity(it) }
    }

    /**
     * The list to start with: the topics already tagged on 2 or more days in the last
     * [SEED_LOOKBACK_DAYS] days, most days first, at most [MAX_SEED]. Habits that are not
     * about moving count, as they do in Recap. Falls back to [DEFAULT_SEED] with no history.
     */
    fun seed(tags: List<PatternsCalculator.Companion.DayTag>, today: LocalDate): List<String> {
        val since = today.minusDays(SEED_LOOKBACK_DAYS)
        val topical = tags.filter {
            (it.kind == EntryTag.KIND_TOPIC || it.kind == EntryTag.KIND_HABIT) && !isMovement(it.value)
        }
        if (topical.isEmpty()) return DEFAULT_SEED
        val recent = topical.filter { it.date > since && it.date <= today }
        return recent.groupBy { it.value.lowercase() }.values
            .map { group -> spelling(group.map { it.value }) to group.map { it.date }.distinct().size }
            .filter { it.second >= PatternsCalculator.MIN_DAYS }
            .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
            .take(MAX_SEED)
            .map { it.first }
    }

    /** A theme the tagger saw in one entry, on its day. */
    data class ThemeDay(val name: String, val date: LocalDate, val quote: String)

    /** A theme that came up often enough to suggest tracking it. */
    data class Suggestion(val name: String, val days: Int, val quote: String)

    /** The themes in [tags] whose entries still have the words they were tagged from. */
    fun themeDays(entries: List<Entry>, tags: List<EntryTag>): List<ThemeDay> {
        val byId = entries.associateBy { it.id }
        return tags.mapNotNull { tag ->
            if (tag.kind != EntryTag.KIND_THEME || tag.value.isBlank()) return@mapNotNull null
            val entry = byId[tag.entryId] ?: return@mapNotNull null
            if (!TagHash.matches(entry.text, tag.sourceHash)) return@mapNotNull null
            ThemeDay(tag.value.trim(), entry.date, tag.quote.orEmpty())
        }
    }

    /**
     * Up to [MAX_SUGGESTIONS] themes of the period to suggest: not tracked, not about
     * moving, on at least [SUGGEST_MIN_DAYS] distinct days (a theme counts once a day),
     * and not tracked or set aside with "Not now" for this period, unless it has since
     * come up on [DISMISS_EXTRA_DAYS] more days. Most days first, ties A–Z.
     *
     * @param themes the period's themes only.
     * @param decisions this period's rows.
     */
    fun suggestions(themes: List<ThemeDay>, tracked: Collection<String>, decisions: List<TopicSuggestion>): List<Suggestion> {
        val trackedKeys = tracked.map { it.trim().lowercase() }.toSet()
        val decided = decisions.associateBy { it.name.lowercase() }
        return themes.groupBy { it.name.lowercase() }
            .filterKeys { it !in trackedKeys }
            .values
            .mapNotNull { group ->
                val name = spelling(group.map { it.name })
                if (isMovement(name)) return@mapNotNull null
                val days = group.map { it.date }.distinct().size
                if (days < SUGGEST_MIN_DAYS) return@mapNotNull null
                val decision = decided[name.lowercase()]
                when (decision?.status) {
                    TopicSuggestion.STATUS_TRACKED -> return@mapNotNull null
                    TopicSuggestion.STATUS_DISMISSED ->
                        if (days < (decision.dismissedAtDays ?: days) + DISMISS_EXTRA_DAYS) return@mapNotNull null
                }
                val quote = group.sortedBy { it.date }.firstOrNull { it.quote.isNotBlank() }?.quote.orEmpty()
                Suggestion(name, days, quote)
            }
            .sortedWith(compareByDescending<Suggestion> { it.days }.thenBy { it.name.lowercase() })
            .take(MAX_SUGGESTIONS)
    }

    /** Days per topic name in [tags] (a topic counts once a day), keyed by lower-case name. */
    fun daysPerTopic(tags: List<PatternsCalculator.Companion.DayTag>): Map<String, Int> =
        tags.filter { it.kind == EntryTag.KIND_TOPIC || it.kind == EntryTag.KIND_HABIT }
            .groupBy { it.value.lowercase() }
            .mapValues { (_, group) -> group.map { it.date }.distinct().size }

    /** The spelling used most, ties A–Z. */
    private fun spelling(names: List<String>): String =
        names.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .first().key
}
