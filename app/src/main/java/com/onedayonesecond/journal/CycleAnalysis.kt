package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PeriodDay
import java.time.LocalDate

/** One day of a cycle in "Cycles in pixels". */
data class CycleCell(val date: LocalDate, val mood: Mood?, val info: CycleDayInfo?)

/** One complete cycle, one cell per day. */
data class CycleRow(val cycle: Cycle, val cells: List<CycleCell>)

/** A topic and the days it came up on in one phase. */
data class PhaseTopic(val name: String, val days: Int)

/**
 * "Your cycle and mood": how each phase felt across the complete cycles, counted on the
 * phone. An analysis of the user's days, not a tracker.
 */
data class CycleAnalysis(
    val summary: CycleSummary,
    val today: LocalDate,
    val todayInfo: CycleDayInfo?,
    val rows: List<CycleRow>,
    /** The days the numbers rest on: the complete cycles, oldest first. */
    val coverage: DateSpan?,
    val usual: MoodAverage?,
    val phases: List<PhaseStats>,
    val moodCounts: Map<Mood?, Int>,
    val topics: Map<PhaseRow, List<PhaseTopic>>,
    val phaseDays: PhaseDays,
) {
    val completeCycles: Int get() = rows.size
    val moodDays: Int get() = usual?.days ?: 0
    val hasData: Boolean get() = !summary.isEmpty
}

object CycleAnalyzer {

    const val MAX_TOPICS = 3

    fun analyze(
        periodDays: List<PeriodDay>,
        today: LocalDate,
        moods: Map<LocalDate, Mood>,
        moved: Map<LocalDate, MovedDay>,
        kcal: Map<LocalDate, Int>,
        topicsByDay: Map<LocalDate, List<String>>,
    ): CycleAnalysis {
        val summary = CycleCalculator.summary(periodDays, today)
        val rows = summary.cycles.map { cycle ->
            val dates = (0 until cycle.length).map { cycle.start.plusDays(it.toLong()) }
            val info = CycleCalculator.infoFor(dates, summary, today)
            CycleRow(cycle, dates.map { CycleCell(it, moods[it], info[it]) })
        }
        val covered = rows.flatMap { row -> row.cells.mapNotNull { cell -> cell.info?.let { cell.date to it } } }.toMap()
        val coveredMoods = moods.filterKeys { it in covered }
        val topics = PhaseRow.entries.associateWith { row ->
            val dates = covered.filterValues { row.holds(it) }.keys
            dates.flatMap { date -> topicsByDay[date].orEmpty().map { it.lowercase() to (date to it) } }
                .groupBy({ it.first }, { it.second })
                .map { (_, uses) ->
                    PhaseTopic(uses.groupingBy { it.second }.eachCount().maxBy { it.value }.key, uses.map { it.first }.distinct().size)
                }
                .filter { it.days >= BodyPatterns.MIN_DAYS }
                .sortedWith(compareByDescending<PhaseTopic> { it.days }.thenBy { it.name.lowercase() })
                .take(MAX_TOPICS)
        }
        return CycleAnalysis(
            summary = summary,
            today = today,
            todayInfo = if (summary.isEmpty) null else CycleCalculator.infoFor(today, summary, today),
            rows = rows,
            coverage = rows.takeIf { it.isNotEmpty() }?.let { DateSpan(it.first().cycle.start, it.last().cycle.end) },
            usual = MoodAverage.of(coveredMoods.values),
            phases = if (covered.isEmpty()) emptyList() else BodyPatterns.phases(covered, moods, moved, kcal),
            moodCounts = covered.keys.groupingBy { moods[it] }.eachCount(),
            topics = topics,
            phaseDays = CycleCalculator.phaseDays(summary),
        )
    }
}
