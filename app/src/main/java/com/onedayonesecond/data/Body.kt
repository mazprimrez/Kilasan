package com.onedayonesecond.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** How heavy a period day was, when it was said. A day without a flow is still a period day. */
enum class PeriodFlow {
    LIGHT,
    MEDIUM,
    HEAVY,
    ;

    val label: String get() = name.lowercase()
}

/**
 * Where a period day came from. Health Connect (the user's cycle app) is the source;
 * days marked in Kilasan are a fallback, written back to Health Connect so other apps
 * see them too.
 */
object PeriodSource {
    const val HEALTH_CONNECT = "health_connect"
    const val KILASAN = "kilasan"
}

/** One period day. Only period days have a row. */
@Entity(tableName = "period_days")
data class PeriodDay(
    @PrimaryKey val date: LocalDate,
    val flow: PeriodFlow?,
    /**
     * The Health Connect record behind the day: another app's record for a day read
     * from Health Connect, or the record Kilasan wrote for a day marked here (null until
     * it is written).
     */
    val hcRecordId: String?,
    /** [PeriodSource.HEALTH_CONNECT] or [PeriodSource.KILASAN]. */
    val source: String,
    val updatedAt: Long,
) {
    val markedHere: Boolean get() = source == PeriodSource.KILASAN
}

/**
 * A day's active calories and steps, summed by Health Connect without counting any app
 * twice. Only the totals are kept. Null when Health Connect had nothing for the day.
 */
@Entity(tableName = "health_days")
data class HealthDay(
    @PrimaryKey val date: LocalDate,
    val activeKcal: Int?,
    val steps: Int?,
    /** When this was read from Health Connect. */
    val readAt: Long,
)

/** One exercise session from Health Connect, on the day it started (phone's time zone). */
@Entity(tableName = "workouts", indices = [Index("date")])
data class Workout(
    @PrimaryKey val hcId: String,
    val date: LocalDate,
    /** Kilasan's name for the exercise type, e.g. "Strength training" (see ExerciseKinds). */
    val type: String,
    val startTime: Long,
    val minutes: Int,
    /** The package of the app that wrote it, e.g. "com.huawei.health". */
    val source: String,
)

@Dao
interface BodyDao {

    // Period days

    @Query("SELECT * FROM period_days ORDER BY date ASC")
    fun observeAllPeriodDays(): Flow<List<PeriodDay>>

    @Query("SELECT * FROM period_days ORDER BY date ASC")
    suspend fun allPeriodDays(): List<PeriodDay>

    @Query("SELECT * FROM period_days WHERE date BETWEEN :start AND :end ORDER BY date ASC")
    suspend fun periodDaysBetween(start: LocalDate, end: LocalDate): List<PeriodDay>

    @Query("SELECT * FROM period_days WHERE date = :date")
    suspend fun periodDay(date: LocalDate): PeriodDay?

    @Upsert
    suspend fun upsertPeriodDays(days: List<PeriodDay>)

    @Query("DELETE FROM period_days WHERE date = :date")
    suspend fun deletePeriodDay(date: LocalDate): Int

    @Query("DELETE FROM period_days WHERE source = 'health_connect' AND date BETWEEN :start AND :end")
    suspend fun deleteHealthConnectPeriodDays(start: LocalDate, end: LocalDate): Int

    @Query("DELETE FROM period_days WHERE source = 'kilasan'")
    suspend fun deleteKilasanPeriodDays(): Int

    @Query("UPDATE period_days SET hcRecordId = :id WHERE date = :date AND source = 'kilasan'")
    suspend fun setRecordId(date: LocalDate, id: String?): Int

    // Health days

    @Query("SELECT * FROM health_days WHERE date BETWEEN :start AND :end ORDER BY date ASC")
    fun observeHealthBetween(start: LocalDate, end: LocalDate): Flow<List<HealthDay>>

    @Query("SELECT * FROM health_days WHERE date BETWEEN :start AND :end ORDER BY date ASC")
    suspend fun healthBetween(start: LocalDate, end: LocalDate): List<HealthDay>

    @Upsert
    suspend fun upsertHealth(days: List<HealthDay>)

    @Query("DELETE FROM health_days WHERE date BETWEEN :start AND :end")
    suspend fun deleteHealthBetween(start: LocalDate, end: LocalDate): Int

    // Workouts

    @Query("SELECT * FROM workouts WHERE date BETWEEN :start AND :end ORDER BY startTime ASC")
    fun observeWorkoutsBetween(start: LocalDate, end: LocalDate): Flow<List<Workout>>

    @Query("SELECT * FROM workouts WHERE date BETWEEN :start AND :end ORDER BY startTime ASC")
    suspend fun workoutsBetween(start: LocalDate, end: LocalDate): List<Workout>

    @Upsert
    suspend fun upsertWorkouts(workouts: List<Workout>)

    @Query("DELETE FROM workouts WHERE date BETWEEN :start AND :end")
    suspend fun deleteWorkoutsBetween(start: LocalDate, end: LocalDate): Int
}
