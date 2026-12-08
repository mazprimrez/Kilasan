package com.onedayonesecond.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.onedayonesecond.OneDayApp
import com.onedayonesecond.data.Home
import com.onedayonesecond.data.LifeSignalsPrefs
import com.onedayonesecond.data.SignalSwitches
import com.onedayonesecond.data.TopicRepository
import com.onedayonesecond.data.TrackedTopic
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.ui.theme.ActionRow
import com.onedayonesecond.ui.theme.AppDialog
import com.onedayonesecond.ui.theme.AppSheet
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.Chip
import com.onedayonesecond.ui.theme.MetaText
import com.onedayonesecond.ui.theme.SwitchRow
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.Hairline
import com.onedayonesecond.ui.theme.IconAction
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MessageAction
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.TextAction
import com.onedayonesecond.ui.theme.appTextFieldColors
import com.onedayonesecond.work.JournalWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A tracked topic with how many days it came up this month. */
data class TrackedRow(
    val id: Long,
    val name: String,
    val description: String?,
    val days: Int,
    val builtIn: Boolean = false,
    val tickOnWords: Boolean = true,
    val tickOnPlace: Boolean = true,
    val placeRadiusM: Int? = null,
)

data class TopicsUiState(
    val loaded: Boolean = false,
    val tracked: List<TrackedRow> = emptyList(),
    val suggestions: List<TopicRules.Suggestion> = emptyList(),
    val switches: SignalSwitches = SignalSwitches(),
    val home: Home? = null,
) {
    /** "6 topics · 2 suggested", for the row in Settings. */
    val summary: String
        get() {
            val topics = if (tracked.size == 1) "1 topic" else "${tracked.size} topics"
            return when (suggestions.size) {
                0 -> topics
                else -> "$topics · ${suggestions.size} suggested"
            }
        }
}

class TopicsViewModel(private val app: OneDayApp) : ViewModel() {

    private val container = app.container
    private val topics = container.topics
    private val signals = container.lifeSignals
    private val today = LocalDate.now()
    private val month = RecapPeriod.monthOf(today)

    init {
        container.appScope.launch { topics.ensureSeeded(today) }
    }

    private val monthDays = combine(
        container.journal.observeEntriesBetween(month.start, month.end),
        container.journal.observeTagsBetween(month.start, month.end),
        signals.observeTickedDays(month.start, month.end),
    ) { entries, tags, ticked -> Triple(entries, tags, ticked) }

    val state: StateFlow<TopicsUiState> = combine(
        topics.observeTracked(),
        topics.observeDecisions(),
        monthDays,
        container.lifeSignalsPrefs.switches,
        container.lifeSignalsPrefs.home,
    ) { tracked, decisions, (entries, tags, ticked), switches, home ->
        val byId = ticked.mapKeys { it.key.id }
        TopicsUiState(
            loaded = true,
            tracked = tracked.map { it.row(byId[it.id]?.size ?: 0) },
            suggestions = TopicRules.suggestions(
                TopicRules.themeDays(entries, tags),
                tracked.map { it.name },
                decisions.filter { it.periodKey == month.key },
            ),
            switches = switches,
            home = home,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TopicsUiState())

    private fun TrackedTopic.row(days: Int) =
        TrackedRow(id, name, description, days, builtIn != null, tickOnWords, tickOnPlace, placeRadiusM.takeIf { hasPlace })

    val hasUsageAccess: Boolean get() = container.phoneSignals.hasUsageAccess
    fun usageAccessIntent() = container.phoneSignals.usageAccessIntent()

    /** The place picked for the topic being added, if any. */
    val pickedPlace: Home? get() = container.pickedPlace

    /** Adds a topic; the current week and month are tagged again with it. [onDone] gets why not, or null. */
    fun add(name: String, words: Boolean, place: Boolean, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val problem = when (val result = topics.add(name, LocalDate.now(), words, place, container.pickedPlace.takeIf { place })) {
                is TopicRepository.AddResult.Added -> {
                    container.pickedPlace = null
                    JournalWork.tagWhenOnline(app)
                    container.messages.show("Tracking ${result.name}.")
                    null
                }
                is TopicRepository.AddResult.AlreadyTracked -> "You already track ${result.name}."
                TopicRepository.AddResult.Movement -> "Movement is already under Your body."
                TopicRepository.AddResult.Blank -> "Type a topic first."
            }
            onDone(problem)
        }
    }

    fun setTickOptions(row: TrackedRow, words: Boolean, place: Boolean) {
        container.appScope.launch { topics.setTickOptions(row.id, words, place) }
    }

    fun track(s: TopicRules.Suggestion) {
        container.appScope.launch {
            topics.trackSuggestion(s, month.key, LocalDate.now())
            JournalWork.tagWhenOnline(app)
        }
    }

    fun notNow(s: TopicRules.Suggestion) {
        container.appScope.launch { topics.dismissSuggestion(s, month.key) }
    }

    /** Stops tracking, with Undo. Entries keep their words; the topic only leaves Recap. */
    fun stop(row: TrackedRow) {
        container.appScope.launch {
            topics.stopTracking(row.id)
            container.messages.show(
                "Stopped tracking ${row.name}.",
                MessageAction("Undo", run = { topics.resumeTracking(row.id) }),
            )
        }
    }

    fun setSwitch(switch: LifeSignalsPrefs.Switch, on: Boolean) {
        container.appScope.launch {
            container.lifeSignalsPrefs.set(switch, on)
            if (on && switch != LifeSignalsPrefs.Switch.AROUND_YOU) runCatching { container.phoneSignals.refresh() }
        }
    }

    /** Delete life signals: phone days, felt, home, places and automatic ticks. Topics, entries and manual ticks stay. */
    fun deleteAll() {
        container.appScope.launch {
            signals.deleteAll()
            container.pickedPlace = null
            container.messages.show("Life signals deleted.")
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { TopicsViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp) }
        }
    }
}

/**
 * Settings › Topics to track: the one screen for topics and life signals. Suggested, the
 * topics tracked, adding one, then each signal's switch, your home, and Delete.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicsScreen(
    onBack: () -> Unit,
    onSetHome: () -> Unit,
    onPickPlace: (topicId: Long) -> Unit,
    viewModel: TopicsViewModel = viewModel(factory = TopicsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var text by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var tickWords by rememberSaveable { mutableStateOf(true) }
    var tickPlace by rememberSaveable { mutableStateOf(true) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var usageAccess by remember { mutableStateOf(viewModel.hasUsageAccess) }
    var picked by remember { mutableStateOf(viewModel.pickedPlace) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        usageAccess = viewModel.hasUsageAccess
        picked = viewModel.pickedPlace
    }
    val submit = {
        viewModel.add(text, tickWords, tickPlace) { error ->
            problem = error
            if (error == null) {
                text = ""
                tickWords = true
                tickPlace = true
                picked = null
            }
        }
    }
    val switches = state.switches

    Column(Modifier.fillMaxSize()) {
        BackBar(onBack, title = "Topics to track")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            if (state.suggestions.isNotEmpty()) {
                Heading("Suggested", icon = true)
                state.suggestions.forEachIndexed { i, s ->
                    if (i > 0) Hairline()
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 16.dp).testTag("suggestion:${s.name}"),
                    ) {
                        Text(s.name, style = AppType.Heading, color = Palette.Ink)
                        Text(
                            "${days(s.days)} · “${s.quote}”".removeSuffix(" · “”"),
                            style = AppType.Meta,
                            color = Palette.Muted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RoseButton("Track it", { viewModel.track(s) })
                            TextAction("Not now", { viewModel.notNow(s) }, Modifier.padding(start = 8.dp))
                        }
                    }
                }
                Hairline()
            }

            Heading("You track ${state.tracked.size}")
            state.tracked.forEachIndexed { i, row ->
                if (i > 0) Hairline()
                ActionRow(
                    title = row.name,
                    onClick = if (row.builtIn) null else ({ editing = row.id }),
                    subtitle = listOfNotNull(
                        if (row.days == 0) "Not this month" else "${days(row.days)} this month",
                        row.placeRadiusM?.let { "Place, $it m" },
                    ).joinToString(" · "),
                    modifier = Modifier.testTag("tracked:${row.name}"),
                    trailing = {
                        IconAction(LineIcons.Close, "Stop tracking ${row.name}", { viewModel.stop(row) }, tint = Palette.Muted)
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Hairline()

            Heading("Add a topic")
            Row(
                Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it.take(40)
                        problem = null
                    },
                    label = { Text("New topic") },
                    isError = problem != null,
                    supportingText = problem?.let { message -> { Text(message) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    colors = appTextFieldColors(),
                    textStyle = AppType.Body,
                    modifier = Modifier.weight(1f).testTag("newTopic"),
                )
                RoseButton("Add", { submit() })
            }
            TickOptions(
                words = tickWords,
                place = tickPlace,
                placeRadiusM = picked?.radiusM,
                onWords = { tickWords = it },
                onPlace = { tickPlace = it },
                onPickPlace = { onPickPlace(com.onedayonesecond.ui.nav.Routes.PLACE_NEW_TOPIC) },
            )
            Spacer(Modifier.height(8.dp))
            Hairline()

            Heading("From your phone")
            SwitchRow(
                "Phone use",
                checked = switches.phoneUse && usageAccess,
                onCheckedChange = { on ->
                    viewModel.setSwitch(LifeSignalsPrefs.Switch.PHONE_USE, on)
                    if (on && !usageAccess) context.startActivity(viewModel.usageAccessIntent())
                },
                icon = LineIcons.Phone,
                subtitle = if (switches.phoneUse && !usageAccess) "Allow usage access" else null,
            )
            SwitchRow(
                "Weather",
                checked = switches.weather,
                onCheckedChange = { viewModel.setSwitch(LifeSignalsPrefs.Switch.WEATHER, it) },
                icon = LineIcons.Rain,
                subtitle = if (switches.weather && state.home == null) "Needs your home" else null,
            )
            SwitchRow(
                "Speech pace",
                checked = switches.speechPace,
                onCheckedChange = { viewModel.setSwitch(LifeSignalsPrefs.Switch.SPEECH_PACE, it) },
                icon = LineIcons.Mic,
            )
            ActionRow(
                "Set my home",
                onSetHome,
                subtitle = state.home?.let { "Saved, ${it.radiusM} m around" },
                icon = LineIcons.Home,
                modifier = Modifier.testTag("setHome"),
            )
            Hairline()

            Heading("From your words and voice")
            SwitchRow(
                "Tick topics from my notes",
                checked = switches.tickFromNotes,
                onCheckedChange = { viewModel.setSwitch(LifeSignalsPrefs.Switch.TICK_FROM_NOTES, it) },
            )
            SwitchRow(
                "Estimate how it felt",
                checked = switches.estimateFelt,
                onCheckedChange = { viewModel.setSwitch(LifeSignalsPrefs.Switch.ESTIMATE_FELT, it) },
            )
            Hairline()

            Heading("Recaps")
            SwitchRow(
                "Show around-you rows",
                checked = switches.aroundYouRows,
                onCheckedChange = { viewModel.setSwitch(LifeSignalsPrefs.Switch.AROUND_YOU, it) },
            )
            Hairline()

            Heading("Health Connect")
            MetaText("Huawei Health, then Health Sync. Nothing else.", Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp))
            Hairline()

            TextAction(
                "Delete life signals",
                { confirmingDelete = true },
                Modifier.padding(horizontal = 4.dp, vertical = 8.dp).testTag("deleteSignals"),
                color = Palette.Error,
                icon = LineIcons.Trash,
            )
        }
    }

    val row = state.tracked.firstOrNull { it.id == editing }
    if (row != null) {
        AppSheet(onDismiss = { editing = null }, title = row.name) {
            TickOptions(
                words = row.tickOnWords,
                place = row.tickOnPlace,
                placeRadiusM = row.placeRadiusM,
                onWords = { viewModel.setTickOptions(row, it, row.tickOnPlace) },
                onPlace = { viewModel.setTickOptions(row, row.tickOnWords, it) },
                onPickPlace = {
                    editing = null
                    onPickPlace(row.id)
                },
            )
        }
    }

    if (confirmingDelete) {
        AppDialog(
            onDismiss = { confirmingDelete = false },
            title = "Delete life signals?",
            buttons = {
                TextAction("Cancel", { confirmingDelete = false })
                TextAction(
                    "Delete",
                    {
                        confirmingDelete = false
                        viewModel.deleteAll()
                    },
                    color = Palette.Error,
                )
            },
        ) {
            MetaText("Phone use, weather, speech pace, how it felt, your home, places and automatic ticks. No undo.")
        }
    }
}

/** "Tick it when": the two chips, and the place they need. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TickOptions(
    words: Boolean,
    place: Boolean,
    placeRadiusM: Int?,
    onWords: (Boolean) -> Unit,
    onPlace: (Boolean) -> Unit,
    onPickPlace: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Text("Tick it when", style = AppType.TitleSmall, color = Palette.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("I write or say it", words, { onWords(!words) })
            Chip("I am at that place", place, { onPlace(!place) })
        }
        if (place) {
            TextAction(
                if (placeRadiusM == null) "Pick the place" else "Place, $placeRadiusM m",
                onPickPlace,
                Modifier.padding(top = 4.dp),
                icon = LineIcons.Place,
            )
        }
    }
}

@Composable
private fun Heading(text: String, icon: Boolean = false) {
    Row(
        Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 16.dp, bottom = 4.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon) Icon(LineIcons.Sparkle, null, tint = Palette.Rose, modifier = Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, style = AppType.TitleSmall, color = Palette.Muted)
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"
