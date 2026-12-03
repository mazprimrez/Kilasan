package com.onedayonesecond.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.onedayonesecond.data.TopicRepository
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.BodyText
import com.onedayonesecond.ui.theme.Hairline
import com.onedayonesecond.ui.theme.IconAction
import com.onedayonesecond.ui.theme.LineIcons
import com.onedayonesecond.ui.theme.MessageAction
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.SmallText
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
import java.time.format.TextStyle
import java.util.Locale

/** A tracked topic with how many days it came up this month. */
data class TrackedRow(val id: Long, val name: String, val description: String?, val days: Int)

data class TopicsUiState(
    val loaded: Boolean = false,
    val tracked: List<TrackedRow> = emptyList(),
    val suggestions: List<TopicRules.Suggestion> = emptyList(),
    val monthName: String = "",
) {
    /** "6 topics · 2 suggestions to review", for the row in Settings. */
    val summary: String
        get() {
            val topics = if (tracked.size == 1) "1 topic" else "${tracked.size} topics"
            return when (suggestions.size) {
                0 -> topics
                1 -> "$topics · 1 suggestion to review"
                else -> "$topics · ${suggestions.size} suggestions to review"
            }
        }
}

class TopicsViewModel(private val app: OneDayApp) : ViewModel() {

    private val container = app.container
    private val topics = container.topics
    private val today = LocalDate.now()
    private val month = RecapPeriod.monthOf(today)

    init {
        container.appScope.launch { topics.ensureSeeded(today) }
    }

    val state: StateFlow<TopicsUiState> = combine(
        topics.observeTracked(),
        topics.observeDecisions(),
        container.journal.observeEntriesBetween(month.start, month.end),
        container.journal.observeTagsBetween(month.start, month.end),
    ) { tracked, decisions, entries, tags ->
        val days = TopicRules.daysPerTopic(PatternsCalculator.validDayTags(entries, tags))
        TopicsUiState(
            loaded = true,
            tracked = tracked.map { TrackedRow(it.id, it.name, it.description, days[it.name.lowercase()] ?: 0) },
            suggestions = TopicRules.suggestions(
                TopicRules.themeDays(entries, tags),
                tracked.map { it.name },
                decisions.filter { it.periodKey == month.key },
            ),
            monthName = month.month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()),
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TopicsUiState())

    /** Adds a topic; the current week and month are tagged again with it. [onDone] gets why not, or null. */
    fun add(name: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val problem = when (val result = topics.add(name, LocalDate.now())) {
                is TopicRepository.AddResult.Added -> {
                    JournalWork.tagWhenOnline(app)
                    container.messages.show("Tracking ${result.name}. This month is sorted again.")
                    null
                }
                is TopicRepository.AddResult.AlreadyTracked -> "You already track ${result.name}."
                TopicRepository.AddResult.Movement -> "Movement shows under Your body, so it doesn't need a topic."
                TopicRepository.AddResult.Blank -> "Type a topic first."
            }
            onDone(problem)
        }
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
                "Stopped tracking ${row.name}. Your entries are unchanged.",
                MessageAction("Undo", run = { topics.resumeTracking(row.id) }),
            )
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { TopicsViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp) }
        }
    }
}

/**
 * Settings › Recaps › Topics to track: the suggestions from the writing, the topics
 * tracked (with this month's days), and a field to add one.
 */
@Composable
fun TopicsScreen(
    onBack: () -> Unit,
    viewModel: TopicsViewModel = viewModel(factory = TopicsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    val submit = {
        viewModel.add(text) { error ->
            problem = error
            if (error == null) text = ""
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(onBack, title = "Topics to track")
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
            BodyText(
                "Recaps sort what you write into these topics, so the same thing always lands in the same row. " +
                    "A topic counts once a day, however many entries mention it.",
                Modifier.padding(horizontal = ScreenPadding, vertical = 4.dp),
                color = Palette.Muted,
            )

            if (state.suggestions.isNotEmpty()) {
                Heading("Suggested from your writing", icon = true)
                state.suggestions.forEachIndexed { i, s ->
                    if (i > 0) Hairline()
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 16.dp).testTag("suggestion:${s.name}"),
                    ) {
                        Text(s.name, style = AppType.Heading, color = Palette.Ink)
                        Text(
                            "Came up on ${days(s.days)} in ${state.monthName}" + if (s.quote.isNotBlank()) ", like “${s.quote}”" else "",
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
                SmallText(
                    "Not now hides a suggestion until it comes up on ${TopicRules.DISMISS_EXTRA_DAYS} more days.",
                    Modifier.padding(horizontal = ScreenPadding).padding(bottom = 8.dp),
                )
                Hairline()
            }

            Heading("You track ${state.tracked.size}")
            state.tracked.forEachIndexed { i, row ->
                if (i > 0) Hairline()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .padding(start = ScreenPadding, end = 12.dp, top = 4.dp, bottom = 4.dp)
                        .testTag("tracked:${row.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(row.name, style = AppType.Body, color = Palette.Ink)
                        val line = when {
                            row.days == 0 -> "Not this month"
                            row.description != null -> "${row.description} · ${days(row.days)}"
                            else -> "${days(row.days)} in ${state.monthName}"
                        }
                        Text(line, style = AppType.Meta, color = Palette.Muted)
                    }
                    IconAction(LineIcons.Close, "Stop tracking ${row.name}", { viewModel.stop(row) }, tint = Palette.Muted)
                }
            }
            SmallText(
                "A topic shows in Recap once it comes up on 2 or more days. Removing one keeps your entries; it only leaves Recap.",
                Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp),
            )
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
                    placeholder = { Text("e.g. Gardening") },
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
            SmallText(
                "Gym, runs and freediving don’t need a topic: they show under Your body.",
                Modifier.padding(horizontal = ScreenPadding),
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
