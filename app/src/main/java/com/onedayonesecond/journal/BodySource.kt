package com.onedayonesecond.journal

import com.onedayonesecond.data.BodyRepository
import com.onedayonesecond.data.HealthDay
import com.onedayonesecond.data.JournalPrefs
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PeriodDay
import com.onedayonesecond.data.Workout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** The Settings switches for the body side. */
data class BodySwitches(
    val workoutIcon: Boolean = false,
    val healthLine: Boolean = false,
    val cycleEnabled: Boolean = false,
    val cycleInLetters: Boolean = false,
)

/**
 * What the body side knows about a stretch of days: workouts, active calories and steps
 * from Health Connect, and the cycle (all period days, so a cycle reaching back before
 * the stretch is placed right). The cycle is empty while it is switched off.
 */
data class BodyData(
    val workouts: Map<LocalDate, List<Workout>>,
    val health: Map<LocalDate, HealthDay>,
    val periodDays: List<PeriodDay>,
    val cycle: CycleSummary,
    val healthConnectSince: LocalDate?,
    val switches: BodySwitches,
) {
    val kcal: Map<LocalDate, Int> get() = health.mapNotNull { (d, h) -> h.activeKcal?.let { d to it } }.toMap()

    fun cycleInfo(dates: Iterable<LocalDate>, today: LocalDate): Map<LocalDate, CycleDayInfo> =
        if (!switches.cycleEnabled) emptyMap() else CycleCalculator.infoFor(dates, cycle, today)

    fun moved(dates: Iterable<LocalDate>, writing: Map<LocalDate, List<String>>): Map<LocalDate, MovedDay> =
        Moving.of(dates, workouts, writing)

    /** The numbers of "Your body" for [dates]. */
    fun summary(
        dates: List<LocalDate>,
        moods: Map<LocalDate, Mood>,
        writing: Map<LocalDate, List<String>>,
        today: LocalDate,
    ): BodySummary {
        val cycleInfo = cycleInfo(dates, today)
        return BodyPatterns.of(
            dates = dates,
            moods = moods,
            moved = moved(dates, writing),
            kcal = kcal,
            cycle = cycleInfo,
            healthConnectSince = healthConnectSince,
            completeCycles = if (cycleInfo.isEmpty()) 0 else cycle.cycles.count { c -> dates.any { it in c.start..c.end } },
        )
    }

    companion object {
        val NONE = BodyData(emptyMap(), emptyMap(), emptyList(), CycleSummary.EMPTY, null, BodySwitches())
    }
}

class BodySource(
    private val body: BodyRepository,
    private val prefs: JournalPrefs,
) {

    fun observeSwitches(): Flow<BodySwitches> = combine(
        prefs.workoutIcon,
        prefs.healthLine,
        prefs.cycleEnabled,
        prefs.cycleInLetters,
    ) { icon, line, cycle, letters -> BodySwitches(icon, line, cycle, letters) }

    fun observe(start: LocalDate, end: LocalDate, today: LocalDate): Flow<BodyData> = combine(
        body.observeWorkoutsBetween(start, end),
        body.observeHealthBetween(start, end),
        body.observeAllPeriodDays(),
        prefs.healthConnectSince,
        observeSwitches(),
    ) { workouts, health, periods, since, switches ->
        BodyData(
            workouts = workouts.groupBy { it.date },
            health = health.associateBy { it.date },
            periodDays = periods,
            cycle = if (switches.cycleEnabled) CycleCalculator.summary(periods, today) else CycleSummary.EMPTY,
            healthConnectSince = since,
            switches = switches,
        )
    }

    suspend fun load(start: LocalDate, end: LocalDate, today: LocalDate): BodyData = observe(start, end, today).first()
}
