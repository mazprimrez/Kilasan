package com.onedayonesecond.signals

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.JournalRepository
import com.onedayonesecond.data.LifeSignalsRepository
import com.onedayonesecond.data.PhoneDay
import com.onedayonesecond.data.ProcessingState
import com.onedayonesecond.journal.Geo
import com.onedayonesecond.journal.SpeechPace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Unlocks and screen time from the phone's usage events, pure so it is unit-tested.
 *
 * The brief names `ACTION_USER_PRESENT` for the first unlock, but Android 8 and later do
 * not deliver it to an app that is not running. The usage events hold the same moment
 * (the keyguard going away), so first unlock, pickups and screen time all come from them.
 */
object PhoneUsage {

    /** The day starts here for "first unlock": a 2:30 glance at the clock is not the morning. */
    val DAY_STARTS: LocalTime = LocalTime.of(4, 0)

    const val UNLOCK = 1
    const val SCREEN_ON = 2
    const val SCREEN_OFF = 3

    data class Event(val type: Int, val at: Long)

    data class Usage(val firstUnlockMin: Int?, val pickups: Int?, val screenMin: Int?)

    /**
     * [events] cover [date] (and may spill over); only [date]'s part counts. Screen time is
     * the screen-on stretches clipped to the day; a stretch still open at the end runs to
     * [until] (now, for today).
     */
    fun of(events: List<Event>, date: LocalDate, zone: ZoneId, until: Long): Usage {
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(), until)
        val morning = date.atTime(DAY_STARTS).atZone(zone).toInstant().toEpochMilli()
        val sorted = events.sortedBy { it.at }
        val unlocks = sorted.filter { it.type == UNLOCK && it.at in start until end }
        val first = unlocks.firstOrNull { it.at >= morning }?.let {
            val time = Instant.ofEpochMilli(it.at).atZone(zone).toLocalTime()
            time.hour * 60 + time.minute
        }
        var onSince: Long? = null
        var screenMs = 0L
        var sawScreen = false
        for (e in sorted) {
            when (e.type) {
                SCREEN_ON -> {
                    sawScreen = true
                    if (onSince == null) onSince = e.at
                }
                SCREEN_OFF -> {
                    sawScreen = true
                    val from = onSince ?: start
                    screenMs += (minOf(e.at, end) - maxOf(from, start)).coerceAtLeast(0)
                    onSince = null
                }
            }
        }
        onSince?.let { screenMs += (end - maxOf(it, start)).coerceAtLeast(0) }
        return Usage(
            firstUnlockMin = first,
            pickups = unlocks.size,
            screenMin = if (sawScreen) (screenMs / 60_000).toInt() else null,
        )
    }
}

/** Open-Meteo's daily answer, pure so it is unit-tested. Missing values stay null. */
object Weather {

    data class Day(val rainMm: Float?, val tempC: Float?)

    fun url(lat: Double, lng: Double, pastDays: Int): String =
        "https://api.open-meteo.com/v1/forecast?latitude=${Geo.rounded(lat)}&longitude=${Geo.rounded(lng)}" +
            "&daily=precipitation_sum,temperature_2m_mean&timezone=auto&past_days=$pastDays&forecast_days=1"

    fun parse(body: String): Map<LocalDate, Day> {
        val daily = JSONObject(body).optJSONObject("daily") ?: return emptyMap()
        val time = daily.optJSONArray("time") ?: return emptyMap()
        val rain = daily.optJSONArray("precipitation_sum")
        val temp = daily.optJSONArray("temperature_2m_mean")
        fun at(array: org.json.JSONArray?, i: Int): Float? =
            if (array == null || i >= array.length() || array.isNull(i)) null else array.optDouble(i).toFloat()
        return (0 until time.length()).mapNotNull { i ->
            val date = runCatching { LocalDate.parse(time.optString(i)) }.getOrNull() ?: return@mapNotNull null
            date to Day(at(rain, i), at(temp, i))
        }.toMap()
    }
}

/**
 * Fills phone_days for the last days: phone use, weather and speech pace, each only while
 * its switch is on. A switch that is off leaves what is already stored alone.
 */
class PhoneSignals(
    context: Context,
    private val signals: LifeSignalsRepository,
    private val journal: JournalRepository,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val appContext = context.applicationContext

    /** Usage access, which phone use needs. Granted in system Settings, not by a dialog. */
    val hasUsageAccess: Boolean
        get() {
            val ops = appContext.getSystemService(AppOpsManager::class.java) ?: return false
            @Suppress("DEPRECATION")
            val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), appContext.packageName)
            return mode == AppOpsManager.MODE_ALLOWED
        }

    fun usageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** At most every few hours, from the app's front door and the daily job. */
    suspend fun refreshIfDue(now: Long = System.currentTimeMillis()) {
        val last = signals.prefs.lastRefreshAt()
        if (last != null && now - last < REFRESH_EVERY_MS) return
        refresh()
    }

    suspend fun refresh(days: Int = DAYS) = withContext(Dispatchers.IO) {
        val switches = signals.prefs.current()
        val today = LocalDate.now(zone())
        val dates = (days - 1 downTo 0).map { today.minusDays(it.toLong()) }
        val existing = signals.phoneDays(dates.first(), today).associateBy { it.date }
        val canUse = switches.phoneUse && hasUsageAccess
        val usage = if (canUse) usage(dates) else emptyMap()
        val weather = if (switches.weather) weather(days) else emptyMap()
        val pace = if (switches.speechPace) speech(dates.first(), today) else emptyMap()
        val rows = dates.mapNotNull { date ->
            val old = existing[date]
            var row = old ?: PhoneDay(date)
            if (canUse) {
                usage[date]?.let { u -> row = row.copy(firstUnlockMin = u.firstUnlockMin, pickups = u.pickups, screenMin = u.screenMin) }
            }
            // A lookup that failed leaves the day as it was rather than blanking it.
            weather[date]?.let { row = row.copy(rainMm = it.rainMm, tempC = it.tempC) }
            if (switches.speechPace) row = row.copy(wordsPerMin = pace[date])
            row.takeIf { it != old && (old != null || it.hasAny) }
        }
        if (rows.isNotEmpty()) signals.savePhoneDays(rows)
        signals.prefs.setLastRefreshAt(System.currentTimeMillis())
    }

    private val PhoneDay.hasAny: Boolean
        get() = listOf(firstUnlockMin, pickups, screenMin, rainMm, tempC, wordsPerMin).any { it != null }

    private fun usage(dates: List<LocalDate>): Map<LocalDate, PhoneUsage.Usage> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return emptyMap() // no keyguard or screen events before 9
        val manager = appContext.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val zone = zone()
        val now = System.currentTimeMillis()
        // From the evening before, so a screen already on at midnight is counted from midnight.
        val from = dates.first().minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val events = ArrayList<PhoneUsage.Event>()
        val raw = manager.queryEvents(from, now) ?: return emptyMap()
        val e = UsageEvents.Event()
        while (raw.hasNextEvent()) {
            raw.getNextEvent(e)
            val type = when (e.eventType) {
                UsageEvents.Event.KEYGUARD_HIDDEN -> PhoneUsage.UNLOCK
                UsageEvents.Event.SCREEN_INTERACTIVE -> PhoneUsage.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> PhoneUsage.SCREEN_OFF
                else -> null
            }
            if (type != null) events += PhoneUsage.Event(type, e.timeStamp)
        }
        if (events.isEmpty()) return emptyMap()
        // Days that start before the oldest event Android kept are unknown, not zero.
        val oldest = events.minOf { it.at }
        return dates.filter { it.atStartOfDay(zone).toInstant().toEpochMilli() >= oldest }
            .associateWith { PhoneUsage.of(events, it, zone, now) }
    }

    private suspend fun weather(days: Int): Map<LocalDate, Weather.Day> {
        val home = signals.prefs.home.first() ?: return emptyMap() // no home, no weather
        return try {
            val connection = URL(Weather.url(home.lat, home.lng, days)).openConnection() as HttpURLConnection
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            try {
                if (connection.responseCode != 200) return emptyMap()
                Weather.parse(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            emptyMap() // offline or refused: tried again on the next refresh
        }
    }

    private suspend fun speech(start: LocalDate, end: LocalDate): Map<LocalDate, Float> =
        journal.entriesBetween(start, end)
            .filter { it.type == EntryType.VOICE && it.processing == ProcessingState.DONE && !it.text.isNullOrBlank() }
            .groupBy { it.date }
            .mapNotNull { (date, notes) ->
                val timed = notes.mapNotNull { note -> durationMs(note.mediaPath)?.let { note.text.orEmpty() to it } }
                SpeechPace.wordsPerMinute(timed)?.let { date to it }
            }.toMap()

    private fun durationMs(path: String?): Long? {
        if (path == null || !java.io.File(path).exists()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val DAYS = 8
        const val REFRESH_EVERY_MS = 3 * 60 * 60 * 1000L
        const val TIMEOUT_MS = 10_000
    }
}
