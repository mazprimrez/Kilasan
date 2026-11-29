package com.onedayonesecond.journal

import com.onedayonesecond.data.PeriodDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.data.PeriodSource
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor

/**
 * The phases a day can be in. They do not overlap: a day is in its period, in the
 * follicular phase (the end of the period through estimated ovulation) or in the luteal
 * phase. The fertile window and ovulation are flags inside the follicular phase.
 */
enum class CyclePhase { PERIOD, FOLLICULAR, LUTEAL }

/**
 * Where a day sits in its cycle. Everything past the logged period days is an estimate.
 *
 * @property periodDay the day of the period (1 = the first), on period days.
 * @property expected a period day that was not logged, expected while the period is still going.
 * @property lateBy days past the expected cycle length, in a cycle whose next period has not come.
 */
data class CycleDayInfo(
    val phase: CyclePhase,
    val cycleDay: Int,
    val periodDay: Int? = null,
    val fertile: Boolean = false,
    val ovulation: Boolean = false,
    val expected: Boolean = false,
    val lateBy: Int? = null,
    /** Whether the next period has started, so the phases are placed in a complete cycle. */
    val complete: Boolean = false,
) {
    /**
     * Whether the day is counted in phase statistics: days in a complete cycle, and
     * logged period days. Days of a cycle still going are estimates on an estimate.
     */
    val countable: Boolean get() = complete || (phase == CyclePhase.PERIOD && !expected)

    /** The most specific name of the phase: what the letter is told. */
    val detail: String
        get() = when {
            phase == CyclePhase.PERIOD -> "PERIOD"
            ovulation -> "OVULATION"
            fertile -> "FERTILE"
            else -> phase.name
        }
}

/** A run of period days. One day without a mark inside it still belongs to it. */
data class Period(val start: LocalDate, val end: LocalDate) {
    val days: Int get() = (ChronoUnit.DAYS.between(start, end) + 1).toInt()
}

/**
 * A complete cycle: from one period's start to the day before the next one's.
 * [usual] is false for one under 21 or over 45 days, which is still listed but left out
 * of the average.
 */
data class Cycle(val start: LocalDate, val length: Int) {
    val end: LocalDate get() = start.plusDays(length - 1L)
    val usual: Boolean get() = length in CycleCalculator.MIN_USUAL..CycleCalculator.MAX_USUAL
}

/** What the logged periods add up to. */
data class CycleSummary(
    val periods: List<Period>,
    /** Complete cycles, oldest first: only those whose next period has started. */
    val cycles: List<Cycle>,
    /** The mean of the last up to 6 usual complete cycles, or 28 with fewer than 2. */
    val averageLength: Int,
    /** True when [averageLength] is the default 28, not counted from the user's cycles. */
    val averageIsEstimate: Boolean,
    val usualPeriodLength: Int,
    val flows: Map<LocalDate, PeriodFlow?>,
) {
    val lastStart: LocalDate? get() = periods.lastOrNull()?.start

    /** The next period's estimated start: the last start plus the average length. */
    val nextStart: LocalDate? get() = lastStart?.plusDays(averageLength.toLong())

    /** The estimate's window, a day either side. */
    val nextWindow: ClosedRange<LocalDate>? get() = nextStart?.let { it.minusDays(1)..it.plusDays(1) }

    val isEmpty: Boolean get() = periods.isEmpty()

    companion object {
        val EMPTY = CycleSummary(emptyList(), emptyList(), CycleCalculator.DEFAULT_LENGTH, true, CycleCalculator.DEFAULT_PERIOD_DAYS, emptyMap())
    }
}

/** The cycle days of each phase in a cycle of the average length, for labels like "days 6–15". */
data class PhaseDays(
    val period: IntRange,
    val follicular: IntRange,
    val fertile: IntRange,
    val lutealFrom: Int,
    val ovulation: Int,
)

/**
 * Everything the screens and the letter say about the cycle is counted here, from the
 * period days alone; the model never computes a number. Pure Kotlin, no Android.
 */
object CycleCalculator {

    const val DEFAULT_LENGTH = 28
    const val MIN_USUAL = 21
    const val MAX_USUAL = 45
    const val AVERAGE_OF = 6
    const val DEFAULT_PERIOD_DAYS = 5
    const val LUTEAL_DAYS = 14
    const val FERTILE_DAYS_BEFORE = 5

    /** A cycle day past this is not placed: a period was probably not logged. */
    const val MAX_REACH = 60

    /** A day marked by hand is ignored when Health Connect has a period day this close to it. */
    const val HAND_MARK_DISTANCE = 7L

    /**
     * The period days that count: every day from Health Connect, and days marked in
     * Kilasan only where Health Connect has no period within a week of them, so a cycle
     * Health Connect knows about is never changed by a hand mark.
     */
    fun effective(days: Collection<PeriodDay>): Map<LocalDate, PeriodFlow?> {
        val hcDates = days.filter { it.source == PeriodSource.HEALTH_CONNECT }.map { it.date }
        return days.filter { day ->
            day.source == PeriodSource.HEALTH_CONNECT ||
                hcDates.none { abs(ChronoUnit.DAYS.between(it, day.date)) <= HAND_MARK_DISTANCE }
        }.associate { it.date to it.flow }
    }

    /** Whether Health Connect has a period day close enough to [date] that a hand mark there would not count. */
    fun healthConnectCovers(date: LocalDate, days: Collection<PeriodDay>): Boolean =
        days.any { it.source == PeriodSource.HEALTH_CONNECT && abs(ChronoUnit.DAYS.between(it.date, date)) <= HAND_MARK_DISTANCE }

    /** Runs of period days, oldest first; a gap of one day stays inside the period. */
    fun periods(dates: Collection<LocalDate>): List<Period> {
        val sorted = dates.distinct().sorted()
        if (sorted.isEmpty()) return emptyList()
        val periods = mutableListOf<Period>()
        var start = sorted.first()
        var end = start
        for (date in sorted.drop(1)) {
            if (ChronoUnit.DAYS.between(end, date) <= 2) {
                end = date
            } else {
                periods += Period(start, end)
                start = date
                end = date
            }
        }
        periods += Period(start, end)
        return periods
    }

    /** Complete cycles: each period's start to the next one's. */
    fun cycles(periods: List<Period>): List<Cycle> =
        periods.zipWithNext { a, b -> Cycle(a.start, ChronoUnit.DAYS.between(a.start, b.start).toInt()) }

    /** The mean of the last up to [AVERAGE_OF] usual cycles, rounded half up; null with fewer than 2. */
    fun averageLength(cycles: List<Cycle>): Int? {
        val usual = cycles.filter { it.usual }.takeLast(AVERAGE_OF)
        if (usual.size < 2) return null
        return roundHalfUp(usual.sumOf { it.length }.toDouble() / usual.size)
    }

    /** The mean length of the last up to 6 finished periods, rounded half up; 5 without any. */
    fun usualPeriodLength(periods: List<Period>, today: LocalDate): Int {
        val finished = periods.filter { ChronoUnit.DAYS.between(it.end, today) > 1 }.takeLast(AVERAGE_OF)
        if (finished.isEmpty()) return DEFAULT_PERIOD_DAYS
        return roundHalfUp(finished.sumOf { it.days }.toDouble() / finished.size).coerceIn(2, 10)
    }

    fun summary(days: Collection<PeriodDay>, today: LocalDate): CycleSummary {
        val flows = effective(days)
        val periods = periods(flows.keys)
        val cycles = cycles(periods)
        val average = averageLength(cycles)
        return CycleSummary(
            periods = periods,
            cycles = cycles,
            averageLength = average ?: DEFAULT_LENGTH,
            averageIsEstimate = average == null,
            usualPeriodLength = usualPeriodLength(periods, today),
            flows = flows,
        )
    }

    /**
     * Where [date] sits in its cycle, or null before the first logged period or when the
     * cycle is too long to place (a period was probably missed).
     */
    fun infoFor(date: LocalDate, summary: CycleSummary, today: LocalDate): CycleDayInfo? {
        val periods = summary.periods
        val index = periods.indexOfLast { !it.start.isAfter(date) }
        if (index < 0) return null
        val period = periods[index]
        val next = periods.getOrNull(index + 1)
        val cycleDay = (ChronoUnit.DAYS.between(period.start, date) + 1).toInt()
        val length = next?.let { ChronoUnit.DAYS.between(period.start, it.start).toInt() } ?: summary.averageLength

        // The latest period, still going: its usual length counts as period days.
        val ongoing = next == null &&
            ChronoUnit.DAYS.between(period.end, today) <= 1 &&
            ChronoUnit.DAYS.between(period.start, today) < summary.usualPeriodLength
        val periodEnd = if (ongoing) maxOf(period.end, period.start.plusDays(summary.usualPeriodLength - 1L)) else period.end
        if (!date.isAfter(periodEnd)) {
            return CycleDayInfo(
                CyclePhase.PERIOD, cycleDay, periodDay = cycleDay, expected = date.isAfter(period.end), complete = next != null,
            )
        }
        if (cycleDay > MAX_REACH || length > MAX_REACH) return null

        val ovulationDay = length - LUTEAL_DAYS
        if (cycleDay <= ovulationDay) {
            return CycleDayInfo(
                CyclePhase.FOLLICULAR,
                cycleDay,
                fertile = cycleDay >= ovulationDay - FERTILE_DAYS_BEFORE,
                ovulation = cycleDay == ovulationDay,
                complete = next != null,
            )
        }
        // Late counts from the estimated start (cycle day length + 1): on that day it is not late yet.
        val late = if (next == null && cycleDay > length + 1) cycleDay - length - 1 else null
        return CycleDayInfo(CyclePhase.LUTEAL, cycleDay, lateBy = late, complete = next != null)
    }

    /** [infoFor] for each of [dates] that can be placed. */
    fun infoFor(dates: Iterable<LocalDate>, summary: CycleSummary, today: LocalDate): Map<LocalDate, CycleDayInfo> =
        if (summary.isEmpty) emptyMap() else dates.mapNotNull { d -> infoFor(d, summary, today)?.let { d to it } }.toMap()

    /** The cycle days each phase covers in a cycle of the average length. */
    fun phaseDays(summary: CycleSummary): PhaseDays {
        val ovulation = summary.averageLength - LUTEAL_DAYS
        return PhaseDays(
            period = 1..summary.usualPeriodLength,
            follicular = (summary.usualPeriodLength + 1)..ovulation,
            fertile = (ovulation - FERTILE_DAYS_BEFORE)..ovulation,
            lutealFrom = ovulation + 1,
            ovulation = ovulation,
        )
    }

    fun roundHalfUp(value: Double): Int = floor(value + 0.5).toInt()
}
