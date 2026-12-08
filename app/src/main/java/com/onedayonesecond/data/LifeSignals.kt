package com.onedayonesecond.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * How a tracked topic stands on a day. [AUTO] follows the evidence; a tap on a chip sets
 * [MANUAL_ON] or [MANUAL_OFF], which nothing automatic ever overwrites
 * (docs/KILASAN_LIFE_SIGNALS_PROMPT.md, Tracked topics and ticks).
 */
enum class TickState { AUTO, MANUAL_ON, MANUAL_OFF }

/**
 * A topic on a day, stored only when there is something to keep: a manual choice, or
 * place evidence (an entry made inside the topic's place, or outside home for Went out).
 * Words evidence is not stored: it is read from the entry's tags, so it follows the words.
 * A manual choice keeps [evidence], so "Reset to automatic" falls back to it.
 */
@Entity(tableName = "day_ticks", primaryKeys = ["date", "topicId"])
data class DayTick(
    val date: LocalDate,
    val topicId: Long,
    val state: TickState,
    /** [EVIDENCE_PLACE] or null. */
    val evidence: String?,
    val updatedAt: Long,
) {
    companion object {
        const val EVIDENCE_PLACE = "PLACE"
        const val EVIDENCE_WORDS = "WORDS"
    }
}

/**
 * One day's phone, weather and speech signals. Every value is null when it is not known:
 * a missing signal is never zero.
 */
@Entity(tableName = "phone_days")
data class PhoneDay(
    @PrimaryKey val date: LocalDate,
    /** Minutes after midnight of the first unlock after 04:00. */
    val firstUnlockMin: Int? = null,
    val pickups: Int? = null,
    val screenMin: Int? = null,
    val rainMm: Float? = null,
    val tempC: Float? = null,
    /** Speech pace: words per speaking minute, the day's voice notes together. */
    val wordsPerMin: Float? = null,
)

/** How the day's words and voice felt, estimated by the tagger. Shown apart from mood; never a mood. */
enum class Felt(val label: String) {
    CALM("Calm"),
    TIRED("Tired"),
    CHEERFUL("Cheerful"),
    ;

    companion object {
        fun parse(value: String?): Felt? = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}

@Entity(tableName = "emotion_days")
data class EmotionDay(
    @PrimaryKey val date: LocalDate,
    val label: Felt,
)

@Dao
interface LifeSignalsDao {

    // Ticks

    @Query("SELECT * FROM day_ticks WHERE date BETWEEN :start AND :end")
    fun observeTicksBetween(start: LocalDate, end: LocalDate): Flow<List<DayTick>>

    @Query("SELECT * FROM day_ticks WHERE date BETWEEN :start AND :end")
    suspend fun ticksBetween(start: LocalDate, end: LocalDate): List<DayTick>

    @Query("SELECT * FROM day_ticks WHERE date = :date AND topicId = :topicId")
    suspend fun tick(date: LocalDate, topicId: Long): DayTick?

    @Upsert
    suspend fun upsertTick(tick: DayTick)

    @Query("DELETE FROM day_ticks WHERE date = :date AND topicId = :topicId")
    suspend fun deleteTick(date: LocalDate, topicId: Long)

    /** Delete life signals: automatic ticks go; manual ones stay, without their place evidence. */
    @Query("DELETE FROM day_ticks WHERE state = 'AUTO'")
    suspend fun deleteAutoTicks()

    @Query("UPDATE day_ticks SET evidence = NULL")
    suspend fun clearEvidence()

    // Phone days

    @Query("SELECT * FROM phone_days WHERE date BETWEEN :start AND :end ORDER BY date")
    fun observePhoneDaysBetween(start: LocalDate, end: LocalDate): Flow<List<PhoneDay>>

    @Query("SELECT * FROM phone_days WHERE date BETWEEN :start AND :end ORDER BY date")
    suspend fun phoneDaysBetween(start: LocalDate, end: LocalDate): List<PhoneDay>

    @Upsert
    suspend fun upsertPhoneDays(days: List<PhoneDay>)

    @Query("DELETE FROM phone_days")
    suspend fun deletePhoneDays()

    // Emotion days

    @Query("SELECT * FROM emotion_days WHERE date BETWEEN :start AND :end ORDER BY date")
    fun observeEmotionDaysBetween(start: LocalDate, end: LocalDate): Flow<List<EmotionDay>>

    @Upsert
    suspend fun upsertEmotionDays(days: List<EmotionDay>)

    @Query("DELETE FROM emotion_days WHERE date IN (:dates)")
    suspend fun deleteEmotionDays(dates: List<LocalDate>)

    @Query("DELETE FROM emotion_days")
    suspend fun deleteAllEmotionDays()
}

/**
 * Version 10: the life signals. Tracked topics learn when to tick and where their place
 * is; ticks, phone days and emotion days are new tables. Nothing that exists changes.
 * Must match app/schemas/.../10.json.
 */
object LifeSignalsSchema {
    val MIGRATION_9_10_SQL = listOf(
        "ALTER TABLE `tracked_topics` ADD COLUMN `builtIn` TEXT",
        "ALTER TABLE `tracked_topics` ADD COLUMN `tickOnWords` INTEGER NOT NULL DEFAULT 1",
        "ALTER TABLE `tracked_topics` ADD COLUMN `tickOnPlace` INTEGER NOT NULL DEFAULT 1",
        "ALTER TABLE `tracked_topics` ADD COLUMN `placeLat` REAL",
        "ALTER TABLE `tracked_topics` ADD COLUMN `placeLng` REAL",
        "ALTER TABLE `tracked_topics` ADD COLUMN `placeRadiusM` INTEGER",
        "CREATE TABLE IF NOT EXISTS `day_ticks` (`date` INTEGER NOT NULL, `topicId` INTEGER NOT NULL, " +
            "`state` TEXT NOT NULL, `evidence` TEXT, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`date`, `topicId`))",
        "CREATE TABLE IF NOT EXISTS `phone_days` (`date` INTEGER NOT NULL, `firstUnlockMin` INTEGER, `pickups` INTEGER, " +
            "`screenMin` INTEGER, `rainMm` REAL, `tempC` REAL, `wordsPerMin` REAL, PRIMARY KEY(`date`))",
        "CREATE TABLE IF NOT EXISTS `emotion_days` (`date` INTEGER NOT NULL, `label` TEXT NOT NULL, PRIMARY KEY(`date`))",
        // Periods are logged in Kilasan only: days read from Health Connect go.
        "DELETE FROM `period_days` WHERE `source` = 'health_connect'",
    )
}
