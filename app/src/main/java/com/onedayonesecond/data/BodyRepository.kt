package com.onedayonesecond.data

import com.onedayonesecond.health.HcPeriodDay
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** What a change to period days replaced, so it can be undone. */
data class PeriodEdit(val before: Map<LocalDate, PeriodDay?>) {
    val dates: Set<LocalDate> get() = before.keys
}

/**
 * The body side of the journal: period days (from Health Connect, or marked in Kilasan
 * as a fallback), and the workouts, active calories and steps read from Health Connect.
 * Health Connect is the source; only what Kilasan marked itself can be changed here.
 */
class BodyRepository(
    private val dao: BodyDao,
    /** Runs [block] in one database transaction, so a sync is never half-applied. */
    private val transaction: suspend (suspend () -> Unit) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {

    // Period days

    fun observeAllPeriodDays(): Flow<List<PeriodDay>> = dao.observeAllPeriodDays()

    suspend fun allPeriodDays(): List<PeriodDay> = dao.allPeriodDays()

    suspend fun periodDaysBetween(start: LocalDate, end: LocalDate): List<PeriodDay> = dao.periodDaysBetween(start, end)

    /**
     * Marks or unmarks days in Kilasan: a date mapped to a flow (or null for "no flow
     * given") is marked, a date in [remove] is unmarked. A day Health Connect holds is
     * never changed here.
     */
    suspend fun editPeriodDays(mark: Map<LocalDate, PeriodFlow?>, remove: Set<LocalDate> = emptySet()): PeriodEdit {
        val dates = mark.keys + remove
        val before = HashMap<LocalDate, PeriodDay?>()
        transaction {
            for (date in dates) {
                val current = dao.periodDay(date)
                if (current != null && !current.markedHere) continue
                before[date] = current
                if (date in mark) {
                    dao.upsertPeriodDays(listOf(PeriodDay(date, mark.getValue(date), current?.hcRecordId, PeriodSource.KILASAN, now())))
                } else if (current != null) {
                    dao.deletePeriodDay(date)
                }
            }
        }
        return PeriodEdit(before)
    }

    /** Takes back an [editPeriodDays]: each day goes back to what it held. */
    suspend fun undo(edit: PeriodEdit) = transaction {
        for ((date, day) in edit.before) {
            if (day == null) dao.deletePeriodDay(date) else dao.upsertPeriodDays(listOf(day))
        }
    }

    /** "Delete period days marked in Kilasan". Days from Health Connect stay. */
    suspend fun deleteMarkedHere(): List<LocalDate> {
        val dates = dao.allPeriodDays().filter { it.markedHere }.map { it.date }
        dao.deleteKilasanPeriodDays()
        return dates
    }

    /** Remembers the Health Connect record written for each hand-marked day. */
    suspend fun setRecordIds(ids: Map<LocalDate, String?>) = transaction {
        ids.forEach { (date, id) -> dao.setRecordId(date, id) }
    }

    // Health Connect

    fun observeHealthBetween(start: LocalDate, end: LocalDate): Flow<List<HealthDay>> = dao.observeHealthBetween(start, end)

    suspend fun healthBetween(start: LocalDate, end: LocalDate): List<HealthDay> = dao.healthBetween(start, end)

    fun observeWorkoutsBetween(start: LocalDate, end: LocalDate): Flow<List<Workout>> = dao.observeWorkoutsBetween(start, end)

    suspend fun workoutsBetween(start: LocalDate, end: LocalDate): List<Workout> = dao.workoutsBetween(start, end)

    /**
     * Puts what Health Connect says about [from]..[to] in place of what it said before.
     * [periods] is null when period data was not read (not allowed, or the cycle off);
     * then the period days are left alone. A day Health Connect now holds replaces a
     * day marked in Kilasan on the same date.
     *
     * @return the hand-marked days that Health Connect's replaced, whose own records
     * should now be taken out of Health Connect.
     */
    suspend fun replaceFromHealthConnect(
        from: LocalDate,
        to: LocalDate,
        health: List<HealthDay>,
        workouts: List<Workout>,
        periods: Map<LocalDate, HcPeriodDay>?,
    ): List<LocalDate> {
        val replaced = mutableListOf<LocalDate>()
        transaction {
            dao.deleteHealthBetween(from, to)
            dao.upsertHealth(health.filter { !it.date.isBefore(from) && !it.date.isAfter(to) })
            dao.deleteWorkoutsBetween(from, to)
            dao.upsertWorkouts(workouts.filter { !it.date.isBefore(from) && !it.date.isAfter(to) })
            if (periods != null) {
                dao.deleteHealthConnectPeriodDays(from, to)
                val inRange = periods.filterKeys { !it.isBefore(from) && !it.isAfter(to) }
                val marked = dao.periodDaysBetween(from, to).filter { it.markedHere }.map { it.date }.toSet()
                replaced += inRange.keys.filter { it in marked }
                dao.upsertPeriodDays(
                    inRange.map { (date, day) -> PeriodDay(date, day.flow, day.recordId, PeriodSource.HEALTH_CONNECT, now()) },
                )
            }
        }
        return replaced
    }

    /** Used by restore: a period day from the backup, only if the phone has none for that date. True when it was put. */
    suspend fun putRestored(day: PeriodDay): Boolean {
        if (dao.periodDay(day.date) != null) return false
        dao.upsertPeriodDays(listOf(day))
        return true
    }
}
