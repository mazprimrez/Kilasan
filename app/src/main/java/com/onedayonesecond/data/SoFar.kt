package com.onedayonesecond.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * "November so far, in short": the summary of a period still going, written from its
 * entries up to [through]. Replaced as the period goes on; never shown once its recap
 * has arrived.
 */
@Entity(tableName = "so_far_summaries")
data class SoFarSummary(
    /** The period's key, as `RecapPeriod.key`. */
    @PrimaryKey val key: String,
    val text: String,
    val through: LocalDate,
    /** The fingerprint of the entries and moods it was written from (`RecapSource.hash`). */
    val sourceHash: String,
    val writtenAt: Long,
)

@Dao
interface SoFarDao {

    @Query("SELECT * FROM so_far_summaries WHERE `key` = :key")
    fun observe(key: String): Flow<SoFarSummary?>

    @Query("SELECT * FROM so_far_summaries WHERE `key` = :key")
    suspend fun get(key: String): SoFarSummary?

    @Upsert
    suspend fun upsert(summary: SoFarSummary)
}
