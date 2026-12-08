package com.onedayonesecond.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * Its own file so Android's backup can leave it out (res/xml/backup_rules.xml): it holds
 * the home point, which never leaves the phone.
 */
private val Context.lifeSignalsDataStore: DataStore<Preferences> by preferencesDataStore(name = "life_signals")

/** One point and a radius. No address and no name, ever. */
data class Home(val lat: Double, val lng: Double, val radiusM: Int)

/** The life-signal switches in Topics to track. All on unless turned off. */
data class SignalSwitches(
    val phoneUse: Boolean = true,
    val weather: Boolean = true,
    val speechPace: Boolean = true,
    val tickFromNotes: Boolean = true,
    val estimateFelt: Boolean = true,
    val aroundYouRows: Boolean = true,
)

class LifeSignalsPrefs(context: Context) {

    private val dataStore = context.applicationContext.lifeSignalsDataStore

    private val safeData: Flow<Preferences> = dataStore.data.catch { e ->
        if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw e
    }

    val switches: Flow<SignalSwitches> = safeData.map { p ->
        SignalSwitches(
            phoneUse = p[PHONE_USE] ?: true,
            weather = p[WEATHER] ?: true,
            speechPace = p[SPEECH_PACE] ?: true,
            tickFromNotes = p[TICK_FROM_NOTES] ?: true,
            estimateFelt = p[ESTIMATE_FELT] ?: true,
            aroundYouRows = p[AROUND_YOU] ?: true,
        )
    }

    suspend fun current(): SignalSwitches = switches.first()

    suspend fun set(switch: Switch, on: Boolean) {
        dataStore.edit { it[switch.key] = on }
    }

    val home: Flow<Home?> = safeData.map { p ->
        val lat = p[HOME_LAT] ?: return@map null
        val lng = p[HOME_LNG] ?: return@map null
        Home(lat, lng, p[HOME_RADIUS] ?: com.onedayonesecond.journal.Geo.DEFAULT_RADIUS)
    }

    /** The radius picked before home is saved, so "I am home now" uses it. */
    val pendingRadius: Flow<Int> = safeData.map { it[HOME_RADIUS] ?: com.onedayonesecond.journal.Geo.DEFAULT_RADIUS }

    suspend fun setHome(lat: Double, lng: Double, radiusM: Int) {
        dataStore.edit {
            it[HOME_LAT] = lat
            it[HOME_LNG] = lng
            it[HOME_RADIUS] = radiusM
        }
    }

    suspend fun setHomeRadius(radiusM: Int) {
        dataStore.edit { it[HOME_RADIUS] = radiusM }
    }

    suspend fun removeHome() {
        dataStore.edit {
            it.remove(HOME_LAT)
            it.remove(HOME_LNG)
        }
    }

    /** When phone days were last refreshed, so the daily refresh does not run on every open. */
    suspend fun lastRefreshAt(): Long? = safeData.first()[LAST_REFRESH]

    suspend fun setLastRefreshAt(millis: Long) {
        dataStore.edit { it[LAST_REFRESH] = millis }
    }

    enum class Switch(internal val key: Preferences.Key<Boolean>) {
        PHONE_USE(booleanPreferencesKey("phone_use")),
        WEATHER(booleanPreferencesKey("weather")),
        SPEECH_PACE(booleanPreferencesKey("speech_pace")),
        TICK_FROM_NOTES(booleanPreferencesKey("tick_from_notes")),
        ESTIMATE_FELT(booleanPreferencesKey("estimate_felt")),
        AROUND_YOU(booleanPreferencesKey("around_you_rows")),
    }

    private companion object {
        val PHONE_USE = Switch.PHONE_USE.key
        val WEATHER = Switch.WEATHER.key
        val SPEECH_PACE = Switch.SPEECH_PACE.key
        val TICK_FROM_NOTES = Switch.TICK_FROM_NOTES.key
        val ESTIMATE_FELT = Switch.ESTIMATE_FELT.key
        val AROUND_YOU = Switch.AROUND_YOU.key
        val HOME_LAT = doublePreferencesKey("home_lat")
        val HOME_LNG = doublePreferencesKey("home_lng")
        val HOME_RADIUS = intPreferencesKey("home_radius_m")
        val LAST_REFRESH = longPreferencesKey("last_refresh_at")
    }
}
