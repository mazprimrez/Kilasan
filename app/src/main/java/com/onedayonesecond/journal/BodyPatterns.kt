package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import java.time.LocalDate
import kotlin.math.abs

/**
 * A group of days and the average mood on those of them with a mood. [average] is null
 * when fewer than [BodyPatterns.MIN_DAYS] of them have a mood: too few to say anything.
 */
data class MoodGroup(val label: String, val days: List<LocalDate>, val average: MoodAverage?) {
    val count: Int get() = days.size
}

/** How a group's average sits against the usual mood of the period. */
object MoodWords {

    /**
     * "about your usual" under 0.2 apart, "a little above/below your usual" under 0.6,
     * else "above/below your usual". Never the mood's name twice ("neutral, below your
     * usual neutral").
     */
    fun relative(average: Double, usual: Double): String {
        val delta = average - usual
        val side = if (delta > 0) "above" else "below"
        return when {
            abs(delta) < 0.2 -> "about your usual"
            abs(delta) < 0.6 -> "a little $side your usual"
            else -> "$side your usual"
        }
    }

    /** The sub-line under a mood track: "4 days · a little below your usual", or "1 day · too few days to show". */
    fun subLine(days: Int, average: MoodAverage?, usual: MoodAverage?): String {
        val count = if (days == 1) "1 day" else "$days days"
        return when {
            average == null || usual == null -> "$count · too few days to show"
            else -> "$count · ${relative(average.average, usual.average)}"
        }
    }
}


/**
 * An activity and the days it came up on in the period. [minutes] is its total time,
 * known only from Health Connect; null when no day of it says. Where it came from is
 * not kept here: movement has one look, whatever its source.
 */
data class ActivityCount(
    val name: String,
    val kind: ActivityKind,
    val dates: List<LocalDate>,
    val minutes: Int? = null,
) {
    val days: Int get() = dates.size
}

/** The rows of a cycle chart. [FERTILE] sits inside [FOLLICULAR], drawn indented. */
enum class PhaseRow(val label: String) {
    PERIOD("Period"),
    FOLLICULAR("Follicular"),
    FERTILE("Fertile window"),
    LUTEAL("Luteal"),
    ;

    fun holds(info: CycleDayInfo): Boolean = when (this) {
        PERIOD -> info.phase == CyclePhase.PERIOD
        FOLLICULAR -> info.phase == CyclePhase.FOLLICULAR
        FERTILE -> info.phase == CyclePhase.FOLLICULAR && info.fertile
        LUTEAL -> info.phase == CyclePhase.LUTEAL
    }
}

/**
 * One phase over a stretch of days: the days with a mood in it and their average, how
 * many of all its days the user moved, and the average active calories.
 */
data class PhaseStats(
    val row: PhaseRow,
    val moodDays: Int,
    val average: MoodAverage?,
    val days: Int,
    val movedDays: Int,
    val averageKcal: Int?,
)

/**
 * Everything the "Your body" section of a recap shows, counted on the phone. Empty
 * when the period has no movement, no active calories and no cycle.
 */
data class BodySummary(
    val dates: List<LocalDate>,
    val usual: MoodAverage?,
    val moved: Map<LocalDate, MovedDay>,
    /** From when Health Connect was connected; before, movement comes only from the writing. */
    val healthConnectSince: LocalDate?,
    val movedVsOther: List<MoodGroup>,
    val activities: List<ActivityCount>,
    val kcal: Map<LocalDate, Int>,
    /** Over 350, 150–350 and under 150 active kcal: the same cut-offs on every scale. */
    val kcalGroups: List<MoodGroup>,
    /** Every placed day of the period, estimates included: the week table's cycle row. */
    val cycle: Map<LocalDate, CycleDayInfo>,
    /** Empty without cycle data. Phases are counted on days with a mood; the fertile window is inside follicular. */
    val phases: List<PhaseStats>,
    /** How many complete cycles the phases rest on. */
    val completeCycles: Int,
    /** The days of the period with a mood. */
    val moodDates: Set<LocalDate> = emptySet(),
) {
    val movedDays: Int get() = moved.size
    val fromHealthConnect: Int get() = moved.values.count { it.fromHealthConnect }
    val onlyInWriting: Int get() = moved.values.count { !it.fromHealthConnect }
    val moodDays: Int get() = usual?.days ?: 0
    val hasCycle: Boolean get() = phases.any { it.moodDays > 0 || it.days > 0 }
    val isEmpty: Boolean get() = moved.isEmpty() && kcal.isEmpty() && !hasCycle
}

object BodyPatterns {

    const val MIN_DAYS = 2
    const val HIGH_KCAL = 350
    const val LOW_KCAL = 150

    fun of(
        dates: List<LocalDate>,
        moods: Map<LocalDate, Mood>,
        moved: Map<LocalDate, MovedDay>,
        kcal: Map<LocalDate, Int>,
        cycle: Map<LocalDate, CycleDayInfo>,
        healthConnectSince: LocalDate?,
        completeCycles: Int = 0,
    ): BodySummary {
        val inSpan = dates.toSet()
        val moods = moods.filterKeys { it in inSpan }
        val moved = moved.filterKeys { it in inSpan }
        val kcal = kcal.filterKeys { it in inSpan }
        val cycle = cycle.filterKeys { it in inSpan }
        // Phases count only days placed in a complete cycle, and logged period days.
        val countable = cycle.filterValues { it.countable }

        fun group(label: String, days: List<LocalDate>) =
            MoodGroup(label, days, MoodAverage.of(days.mapNotNull { moods[it] })?.takeIf { it.days >= MIN_DAYS })

        val movedVsOther = if (moved.isEmpty()) emptyList() else listOf(
            group("Days you moved", moods.keys.filter { it in moved }.sorted()),
            group("Other days", moods.keys.filter { it !in moved }.sorted()),
        )

        val kcalGroups = if (kcal.isEmpty()) emptyList() else listOf(
            group("Over $HIGH_KCAL kcal", kcal.filterValues { it > HIGH_KCAL }.keys.sorted()),
            group("$LOW_KCAL–$HIGH_KCAL kcal", kcal.filterValues { it in LOW_KCAL..HIGH_KCAL }.keys.sorted()),
            group("Under $LOW_KCAL kcal", kcal.filterValues { it < LOW_KCAL }.keys.sorted()),
        )

        return BodySummary(
            dates = dates,
            usual = MoodAverage.of(moods.values),
            moved = moved,
            healthConnectSince = healthConnectSince,
            movedVsOther = movedVsOther,
            activities = activities(moved.values),
            kcal = kcal,
            kcalGroups = kcalGroups,
            cycle = cycle,
            phases = if (countable.isEmpty()) emptyList() else phases(countable, moods, moved, kcal),
            completeCycles = completeCycles,
            moodDates = moods.keys,
        )
    }

    /**
     * Each activity and its days. Two names of one kind are one activity ("Gym" in the
     * writing and Health Connect's "Strength training"); "other" activities keep their
     * own names. Shown under the name used most, Health Connect's on a tie. A day counts
     * once per activity.
     */
    fun activities(days: Collection<MovedDay>): List<ActivityCount> =
        days.flatMap { day -> day.activities.distinctBy { key(it) }.map { day.date to it } }
            .groupBy { key(it.second) }
            .map { (_, uses) ->
                val known = uses.mapNotNull { it.second.minutes }
                val name = uses.groupBy { it.second.name }.entries
                    .sortedWith(
                        compareByDescending<Map.Entry<String, List<Pair<LocalDate, Activity>>>> { it.value.size }
                            .thenByDescending { e -> e.value.any { it.second.source == MoveSource.HEALTH_CONNECT } }
                            .thenBy { it.key },
                    ).first().key
                ActivityCount(
                    name = name,
                    kind = uses.first().second.kind,
                    dates = uses.map { it.first }.distinct().sorted(),
                    minutes = if (known.isEmpty()) null else known.sum(),
                )
            }
            .sortedWith(compareByDescending<ActivityCount> { it.days }.thenBy { it.name.lowercase() })

    private fun key(a: Activity): String = if (a.kind == ActivityKind.OTHER) "other:${a.name.lowercase()}" else a.kind.name

    /** Mood, movement and calories per phase, over the days in [cycle]. */
    fun phases(
        cycle: Map<LocalDate, CycleDayInfo>,
        moods: Map<LocalDate, Mood>,
        moved: Map<LocalDate, MovedDay>,
        kcal: Map<LocalDate, Int>,
    ): List<PhaseStats> = PhaseRow.entries.map { row ->
        val days = cycle.filterValues { row.holds(it) }.keys
        val withMood = days.mapNotNull { moods[it] }
        val withKcal = days.mapNotNull { kcal[it] }
        PhaseStats(
            row = row,
            moodDays = withMood.size,
            average = MoodAverage.of(withMood)?.takeIf { it.days >= MIN_DAYS },
            days = days.size,
            movedDays = days.count { it in moved },
            averageKcal = if (withKcal.isEmpty()) null else CycleCalculator.roundHalfUp(withKcal.average()),
        )
    }
}
