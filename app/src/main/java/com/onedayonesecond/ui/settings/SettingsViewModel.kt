package com.onedayonesecond.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.onedayonesecond.OneDayApp
import com.onedayonesecond.data.BackfillProgress
import com.onedayonesecond.data.JournalPrefs
import com.onedayonesecond.ui.theme.MessageAction
import com.onedayonesecond.journal.EntryTagger
import com.onedayonesecond.work.JournalWork
import com.onedayonesecond.work.Reminders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import com.onedayonesecond.health.HealthAccess
import com.onedayonesecond.health.HealthConnectStatus
import com.onedayonesecond.journal.BodySwitches
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime

data class SettingsUiState(
    /** What letters call the user. Empty until they give a name. */
    val name: String = "",
    val reminderEnabled: Boolean = true,
    val reminderTime: LocalTime = JournalPrefs.DEFAULT_REMINDER_TIME,
    /** The switch itself; whether a place is really found also needs the phone's permission. */
    val tagPlaces: Boolean = true,
    /** How many seconds are waiting in Recently deleted. */
    val deletedCount: Int = 0,
    /** Where writing past recaps stands, for the row's second line. */
    val backfill: BackfillProgress = BackfillProgress(),
    /** Whether Patterns shows the people entries mention. */
    val showPeople: Boolean = true,
    /** How many entries have tags for Patterns; null when this build has no AI service. */
    val tagging: EntryTagger.Progress? = null,
    val taggingStopped: Boolean = false,
    /** Settings → Health. */
    val health: HealthSettings = HealthSettings(),
)

/** What Settings → Health shows. */
data class HealthSettings(
    val status: HealthConnectStatus = HealthConnectStatus.AVAILABLE,
    val access: HealthAccess = HealthAccess(),
    val switches: BodySwitches = BodySwitches(),
    /** Days marked in Kilasan, for the delete button. */
    val markedHere: Int = 0,
) {
    /** "Connected. Reads workouts, active calories, steps and periods", or why not. */
    val summary: String
        get() = when {
            status != HealthConnectStatus.AVAILABLE -> "Health Connect isn't available on this phone"
            !access.any -> "Not connected. Choose what Kilasan may read"
            else -> {
                val reads = listOfNotNull(
                    "workouts".takeIf { access.workouts },
                    "active calories".takeIf { access.kcal },
                    "steps".takeIf { access.steps },
                    "periods".takeIf { access.cycle },
                )
                "Connected. Reads ${com.onedayonesecond.journal.PatternsWords.names(reads)}"
            }
        }
}

/**
 * The settings that are not about one reel or one backup: the name on letters, the
 * daily reminder, and whether entries get a place. The reel's text and the backup keep
 * their own view models, which their pages share with the Reel tab.
 */
class SettingsViewModel(private val app: OneDayApp) : ViewModel() {

    private val prefs = app.container.journalPrefs

    private val healthAccess = MutableStateFlow(HealthConnectStatus.AVAILABLE to HealthAccess())

    /** Looks again at Health Connect's status and permissions: they change outside the app. */
    fun refreshHealth() {
        viewModelScope.launch {
            val source = app.container.healthConnect
            val status = source.status()
            val granted = runCatching { source.grantedPermissions() }.getOrDefault(emptySet())
            healthAccess.value = status to source.accessOf(granted)
        }
    }

    /** After the permission screen: read what was allowed straight away. */
    fun healthPermissionsChanged() {
        refreshHealth()
        app.container.appScope.launch { runCatching { app.container.healthSync.sync(foreground = true) } }
    }

    fun setWorkoutIcon(on: Boolean) {
        viewModelScope.launch { prefs.setWorkoutIcon(on) }
    }

    fun setHealthLine(on: Boolean) {
        viewModelScope.launch { prefs.setHealthLine(on) }
    }

    fun setCycleEnabled(on: Boolean) {
        viewModelScope.launch {
            prefs.setCycleEnabled(on)
            // Letters may use the cycle only while it is on at all.
            if (!on) prefs.setCycleInLetters(false)
        }
        if (on) app.container.appScope.launch { runCatching { app.container.healthSync.sync(foreground = true) } }
    }

    fun setCycleInLetters(on: Boolean) {
        viewModelScope.launch { prefs.setCycleInLetters(on) }
    }

    fun deleteMarkedPeriodDays() = app.container.periodMarks.deleteMarkedHere()

    val state: StateFlow<SettingsUiState> = combine(
        prefs.name,
        prefs.reminderEnabled,
        prefs.reminderTime,
        prefs.tagPlaces,
        app.container.repository.observeDeleted(),
    ) { name, reminderEnabled, reminderTime, tagPlaces, deleted ->
        SettingsUiState(name, reminderEnabled, reminderTime, tagPlaces, deleted.size)
    }.combine(prefs.backfill) { state, backfill -> state.copy(backfill = backfill) }
        .combine(prefs.showPeopleInPatterns) { state, show -> state.copy(showPeople = show) }
        .combine(app.container.entryTagger.progress()) { state, progress ->
            state.copy(tagging = progress.takeIf { app.container.entryTagger.isConfigured })
        }
        .combine(prefs.taggingStopped) { state, stopped -> state.copy(taggingStopped = stopped) }
        .combine(app.container.bodySource.observeSwitches()) { state, switches ->
            state.copy(health = state.health.copy(switches = switches))
        }
        .combine(healthAccess) { state, (status, access) -> state.copy(health = state.health.copy(status = status, access = access)) }
        .combine(app.container.body.observeAllPeriodDays()) { state, days ->
            state.copy(health = state.health.copy(markedHere = days.count { it.markedHere }))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    /** Whether the phone lets the app know where it is. Asked again each time, since it can change outside the app. */
    val hasLocationPermission: Boolean
        get() = app.container.places.hasPermission

    fun setName(name: String) {
        viewModelScope.launch { prefs.setName(name) }
    }

    fun setReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setReminderEnabled(enabled)
            if (enabled) {
                Reminders.schedule(app, state.value.reminderTime, replace = true)
            } else {
                Reminders.cancel(app)
            }
        }
    }

    fun setReminderTime(time: LocalTime) {
        viewModelScope.launch {
            prefs.setReminderTime(time)
            // The check already waiting is for the old time, so it is replaced.
            if (state.value.reminderEnabled) Reminders.schedule(app, time, replace = true)
        }
    }

    fun setTagPlaces(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setTagPlaces(enabled)
            // Asked here, so the add sheet does not ask a second time.
            if (enabled) prefs.setLocationAsked()
        }
    }

    fun setShowPeople(show: Boolean) {
        viewModelScope.launch { prefs.setShowPeopleInPatterns(show) }
    }

    /** Stops or resumes tagging entries for Patterns. What is tagged stays either way. */
    fun setTaggingStopped(stopped: Boolean) {
        viewModelScope.launch {
            prefs.setTaggingStopped(stopped)
            if (stopped) JournalWork.stopTagging(app) else JournalWork.tagWhenOnline(app)
        }
    }

    /** The phone said no: say so, with the way to the place where it can still be allowed. */
    fun explainBlocked(text: String, openSettings: () -> Unit) {
        app.container.messages.show(text, MessageAction("Open settings", run = { openSettings() }))
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                SettingsViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp)
            }
        }
    }
}
