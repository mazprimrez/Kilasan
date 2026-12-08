package com.onedayonesecond.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * A topic Recap sorts entries into. The tagger may only use these names, so the same
 * thing always lands in the same row. Stopping tracking archives the row: entries and
 * their old tags stay; the topic just leaves Recap's new tagging.
 */
@Entity(tableName = "tracked_topics")
data class TrackedTopic(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Optional words that tell the tagger what belongs here ("Writing about being tired"). */
    val description: String? = null,
    val createdAt: Long,
    val archived: Boolean = false,
    /**
     * Which automatic topic this is: [BUILT_IN_WENT_OUT] or [BUILT_IN_SAW_PEOPLE]. Null for
     * a topic the user named. Built-ins are never sent to the tagger as topics.
     */
    val builtIn: String? = null,
    /** "I write or say it": the tagger may tick it. */
    @ColumnInfo(defaultValue = "1") val tickOnWords: Boolean = true,
    /** "I am at that place": an entry made inside its place ticks it. */
    @ColumnInfo(defaultValue = "1") val tickOnPlace: Boolean = true,
    val placeLat: Double? = null,
    val placeLng: Double? = null,
    val placeRadiusM: Int? = null,
) {
    val hasPlace: Boolean get() = placeLat != null && placeLng != null && placeRadiusM != null

    companion object {
        const val BUILT_IN_WENT_OUT = "went_out"
        const val BUILT_IN_SAW_PEOPLE = "saw_people"
    }
}

/**
 * A decision on a suggested topic for one period ([periodKey], "month-2026-11").
 * Suggestions themselves are worked out from the themes in that period's tags
 * ([com.onedayonesecond.journal.TopicSuggestions]); a row stores what was decided and
 * what the suggestion said then. "Not now" ([STATUS_DISMISSED]) hides it until it has
 * come up on [dismissedAtDays] + 3 days.
 */
@Entity(tableName = "topic_suggestions", primaryKeys = ["name", "periodKey"])
data class TopicSuggestion(
    val name: String,
    val days: Int,
    val quote: String,
    val periodKey: String,
    val status: String,
    val dismissedAtDays: Int? = null,
) {
    companion object {
        const val STATUS_PENDING = "pending"
        const val STATUS_TRACKED = "tracked"
        const val STATUS_DISMISSED = "dismissed"
    }
}

@Dao
interface TopicDao {

    @Query("SELECT * FROM tracked_topics ORDER BY createdAt, id")
    fun observeAll(): Flow<List<TrackedTopic>>

    @Query("SELECT * FROM tracked_topics ORDER BY createdAt, id")
    suspend fun all(): List<TrackedTopic>

    @Query("SELECT COUNT(*) FROM tracked_topics")
    suspend fun count(): Int

    @Insert
    suspend fun insert(topic: TrackedTopic): Long

    @Insert
    suspend fun insertAll(topics: List<TrackedTopic>)

    @Query("UPDATE tracked_topics SET archived = :archived WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean)

    @Query("UPDATE tracked_topics SET tickOnWords = :words, tickOnPlace = :place WHERE id = :id")
    suspend fun setTickOptions(id: Long, words: Boolean, place: Boolean)

    @Query("UPDATE tracked_topics SET placeLat = :lat, placeLng = :lng, placeRadiusM = :radiusM WHERE id = :id")
    suspend fun setPlace(id: Long, lat: Double?, lng: Double?, radiusM: Int?)

    @Query("UPDATE tracked_topics SET placeLat = NULL, placeLng = NULL, placeRadiusM = NULL")
    suspend fun clearPlaces()

    @Query("SELECT * FROM topic_suggestions")
    fun observeDecisions(): Flow<List<TopicSuggestion>>

    @Query("SELECT * FROM topic_suggestions WHERE periodKey = :periodKey")
    suspend fun decisions(periodKey: String): List<TopicSuggestion>

    @Upsert
    suspend fun upsertDecision(suggestion: TopicSuggestion)
}
