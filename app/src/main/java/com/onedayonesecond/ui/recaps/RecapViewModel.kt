package com.onedayonesecond.ui.recaps

import com.onedayonesecond.journal.TopicRules
import com.onedayonesecond.work.JournalWork
import kotlinx.coroutines.flow.flowOf

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import com.onedayonesecond.AppContainer
import com.onedayonesecond.OneDayApp
import com.onedayonesecond.data.ClipEntity
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.Recap
import com.onedayonesecond.data.RecapFailure
import com.onedayonesecond.journal.BodyData
import com.onedayonesecond.journal.BodySummary
import com.onedayonesecond.journal.EntryTagger
import com.onedayonesecond.journal.Patterns
import com.onedayonesecond.journal.PatternsCalculator
import com.onedayonesecond.journal.RecapContent
import com.onedayonesecond.journal.RecapGenerator
import com.onedayonesecond.journal.RecapLabels
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapPeriod
import com.onedayonesecond.journal.RecapRules
import com.onedayonesecond.journal.RecapSource
import com.onedayonesecond.ui.nav.Routes
import com.onedayonesecond.ui.theme.MessageAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/** Where a period's letter stands. */
sealed interface RecapStatus {
    data object Loading : RecapStatus

    /**
     * A letter to show. [letter] is set for one in layout 2; [content] for one in the
     * old layout, which is still shown the old way.
     */
    data class Ready(val recap: Recap, val letter: RecapLetter?, val content: RecapContent?) : RecapStatus

    /** Being written right now, and there is no earlier letter to show meanwhile. */
    data object Writing : RecapStatus

    /** Too few days were written on for a letter. */
    data class NotEnough(val daysWritten: Int) : RecapStatus

    /** The period is not over yet; the letter comes on [arrives]. */
    data class NotDue(val arrives: LocalDate, val daysWritten: Int) : RecapStatus

    /** Due, enough to write from, and still not there. [failure] says why, if it was tried. */
    data class Missing(val failure: RecapFailure?) : RecapStatus

    /** This build has no AI service to write letters with. */
    data object NotSetUp : RecapStatus
}

data class RecapUiState(
    val period: RecapPeriod,
    val status: RecapStatus = RecapStatus.Loading,
    /** The period's seconds by day, for the tiles and for "Play this week". */
    val clips: Map<LocalDate, ClipEntity> = emptyMap(),
    val moods: Map<LocalDate, Mood> = emptyMap(),
    val name: String = "",
    val today: LocalDate = LocalDate.now(),
    /** A new version of the letter on screen is being written. The old one stays until it succeeds. */
    val rewriting: Boolean = false,
    /** Why the last "Write it again" did not work, in words for the page. The old letter was kept. */
    val rewriteFailure: String? = null,
    /** How the period changed since the letter on screen was written, or null if it has not. */
    val staleness: RecapSource.Staleness? = null,
    /** Whether "Write this recap again" can be offered at all. */
    val canRewrite: Boolean = false,
    /** The period's counts (topics, mood, people, when, places, words), counted now on the phone. */
    val patterns: Patterns? = null,
    /** "Your body", counted now; null without movement, active calories or cycle. */
    val body: RecapBody? = null,
    /** "… so far, in short" while the period is still going, once it has been written. */
    val soFar: String? = null,
    /** Whether the period is still going: then only the summary and when the recap arrives. */
    val inProgress: Boolean = false,
    /** Entries still waiting to be tagged, so the page can say its counts may still grow. */
    val tagging: EntryTagger.Progress? = null,
    /** "Workout next to your mood": the icons on the week's frames. */
    val workoutIcons: Boolean = false,
    /** A month's themes that came up on 3 or more days and aren't tracked yet: the suggestion card. */
    val suggestions: List<TopicRules.Suggestion> = emptyList(),
    /** Around you, Your cycle and What goes with your mood. */
    val signals: RecapSignals = RecapSignals(),
)

/** The life signals of a finished period, counted on the phone; each part empty when off or too thin. */
data class RecapSignals(
    val switches: com.onedayonesecond.data.SignalSwitches = com.onedayonesecond.data.SignalSwitches(),
    /** The week's Around you cells; empty for a month or a year, or with "Show around-you rows" off. */
    val aroundYou: Map<LocalDate, com.onedayonesecond.journal.AroundYouDay> = emptyMap(),
    val cycle: com.onedayonesecond.journal.CycleRecap? = null,
    val links: com.onedayonesecond.journal.MoodLinks? = null,
    /** The year's complete cycles, for Cycles in pixels; empty under three. */
    val cycleRows: List<com.onedayonesecond.journal.CycleRow> = emptyList(),
)

/** "Your body" and what it is compared with. */
data class RecapBody(
    val summary: BodySummary,
    /** The first period start known, for "Cycle from 3 August". */
    val cycleFrom: LocalDate?,
    /** Days moved the week before, for "Since last week"; null for a month or a year. */
    val previousMovedDays: Int?,
)

@UnstableApi
class RecapViewModel(
    private val container: AppContainer,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    // A key that cannot be read falls back to this week rather than crashing the page.
    val period: RecapPeriod = RecapPeriod.parse(savedStateHandle.get<String>(Routes.ARG_KEY).orEmpty())
        ?: RecapPeriod.weekOf(LocalDate.now())

    private val today: LocalDate = LocalDate.now()
    private val inProgress = !today.isAfter(period.end) && !today.isBefore(period.start)

    private data class Days(
        val clips: Map<LocalDate, ClipEntity>,
        val moods: Map<LocalDate, Mood>,
        val daysWritten: Int,
        val entries: List<com.onedayonesecond.data.Entry>,
        val metaMoods: Map<LocalDate, Mood?>,
    )

    private val days = combine(
        container.repository.observeBetween(period.start, period.end),
        container.journal.observeMetaBetween(period.start, period.end),
        container.journal.observeEntriesBetween(period.start, period.end),
    ) { clips, metas, entries ->
        Days(
            clips = clips.filter { it.file.exists() }.associateBy { it.date },
            moods = metas.mapNotNull { meta -> meta.mood?.let { meta.date to it } }.toMap(),
            daysWritten = entries.map { it.date }.distinct().size,
            entries = entries,
            metaMoods = metas.associate { it.date to it.mood },
        )
    }

    /** From the week before to the end of the span: the activities named in the writing, and the body data. */
    private val bodyFrom = period.previous().start
    private val spanEnd = minOf(period.end, today)

    private val writing: Flow<Map<LocalDate, List<String>>> = combine(
        container.journal.observeEntriesBetween(bodyFrom, spanEnd),
        container.journal.observeTagsBetween(bodyFrom, spanEnd),
    ) { entries, tags ->
        PatternsCalculator.activitiesByDay(PatternsCalculator.validDayTags(entries, tags))
    }

    private val bodyInputs = combine(
        container.bodySource.observe(bodyFrom, spanEnd, today),
        writing,
        days,
    ) { data, writing, days -> body(data, writing, days.moods) to data }.flowOn(Dispatchers.Default)

    private fun body(data: BodyData, writing: Map<LocalDate, List<String>>, moods: Map<LocalDate, Mood>): RecapBody? {
        if (inProgress) return null
        val span = dates(period.start, spanEnd)
        val summary = data.summary(span, moods, writing, today).takeIf { !it.isEmpty } ?: return null
        val previous = period.previous()
        return RecapBody(
            summary = summary,
            cycleFrom = data.cycle.periods.firstOrNull()?.start,
            previousMovedDays = if (period is RecapPeriod.Week) {
                data.moved(dates(previous.start, previous.end), writing).size
            } else {
                null
            },
        )
    }

    private fun dates(start: LocalDate, end: LocalDate): List<LocalDate> =
        generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()

    private data class Extras(
        val soFar: com.onedayonesecond.data.SoFarSummary?,
        val tagging: EntryTagger.Progress,
        val icons: Boolean,
        val suggestions: List<TopicRules.Suggestion>,
    )

    /** Only a finished month offers to track a theme. */
    private val suggestions: Flow<List<TopicRules.Suggestion>> =
        if (period !is RecapPeriod.Month || inProgress) {
            flowOf(emptyList())
        } else {
            combine(
                container.journal.observeEntriesBetween(period.start, period.end),
                container.journal.observeTagsBetween(period.start, period.end),
                container.topics.observeTracked(),
                container.topics.observeDecisions(),
            ) { entries, tags, tracked, decisions ->
                TopicRules.suggestions(
                    TopicRules.themeDays(entries, tags),
                    tracked.map { it.name },
                    decisions.filter { it.periodKey == period.key },
                ).take(1)
            }.flowOn(Dispatchers.Default)
        }

    private val extras = combine(
        container.summarySoFar.observe(period),
        container.entryTagger.progress(),
        container.journalPrefs.workoutIcon,
        suggestions,
    ) { soFar, tagging, icons, suggestions -> Extras(soFar, tagging, icons, suggestions) }

    private val writingState = combine(
        container.recapGenerator.writing,
        container.recapGenerator.rewriteFailures,
        container.journalPrefs.recapFailures,
    ) { writing, rewriteFailures, failures -> Triple(writing, rewriteFailures[period.key], failures[period.key]) }

    private val letterState = combine(
        container.journal.observeRecap(period.key),
        writingState,
        container.journalPrefs.name,
    ) { recap, writing, name -> Triple(recap, writing, name) }

    private val signalInputs = combine(
        container.lifeSignals.observePhoneDays(period.start, period.end),
        container.lifeSignals.observeEmotionDays(period.start, period.end),
        container.lifeSignals.observeTickedDays(period.start, spanEnd),
        container.lifeSignalsPrefs.switches,
    ) { phone, felt, ticked, switches -> SignalInputs(phone, felt.associate { it.date to it.label }, ticked, switches) }

    private data class SignalInputs(
        val phone: List<com.onedayonesecond.data.PhoneDay>,
        val felt: Map<LocalDate, com.onedayonesecond.data.Felt>,
        val ticked: Map<com.onedayonesecond.data.TrackedTopic, Set<LocalDate>>,
        val switches: com.onedayonesecond.data.SignalSwitches,
    )

    private val signals: Flow<RecapSignals> = combine(signalInputs, bodyInputs, days, writing) { inputs, (_, bodyData), days, writing ->
        signalsOf(inputs, bodyData, days.moods, writing)
    }.flowOn(Dispatchers.Default)

    private fun signalsOf(
        inputs: SignalInputs,
        bodyData: BodyData,
        moods: Map<LocalDate, Mood>,
        writing: Map<LocalDate, List<String>>,
    ): RecapSignals {
        val switches = inputs.switches
        if (inProgress) return RecapSignals(switches)
        val span = dates(period.start, spanEnd)
        val Recap = com.onedayonesecond.journal.LifeSignalsRecap
        return when (period) {
            is RecapPeriod.Week -> RecapSignals(
                switches,
                aroundYou = if (switches.aroundYouRows) Recap.aroundYou(span, inputs.phone, inputs.felt, switches) else emptyMap(),
            )
            else -> {
                val year = period is RecapPeriod.Year
                val cycleOn = bodyData.switches.cycleEnabled
                val rows = if (year && cycleOn) {
                    com.onedayonesecond.journal.CycleAnalyzer.analyze(bodyData.periodDays, today, moods, emptyMap(), emptyMap(), emptyMap())
                        .rows.filter { !it.cycle.start.isBefore(period.start) && !it.cycle.start.isAfter(period.end) }
                } else {
                    emptyList()
                }
                val cycleShown = cycleOn && (!year || rows.size >= Recap.YEAR_MIN_CYCLES)
                val ticked = inputs.ticked.filterValues { it.isNotEmpty() }.mapKeys { it.key.name }
                RecapSignals(
                    switches,
                    cycle = if (cycleShown) {
                        Recap.cycle(span, bodyData.cycleInfo(span, today), moods, bodyData.moved(span, writing).keys)
                    } else {
                        null
                    },
                    links = Recap.moodLinks(
                        span, moods, ticked, inputs.phone, inputs.felt, switches,
                        if (year) com.onedayonesecond.journal.MoodSignals.YEAR_MIN_SIDE else com.onedayonesecond.journal.MoodSignals.MONTH_MIN_SIDE,
                    ),
                    cycleRows = if (cycleShown && year) rows else emptyList(),
                )
            }
        }
    }

    private val baseState: Flow<RecapUiState> = combine(
        days,
        letterState,
        container.observePatterns(period, today),
        bodyInputs,
        extras,
    ) { days, (recap, writingTriple, name), patterns, (body, bodyData), extras ->
        val (soFar, tagging, icons, suggestions) = extras
        val (writing, rewriteFailure, failure) = writingTriple
        val isWriting = period.key in writing
        val status = when {
            recap != null -> RecapStatus.Ready(
                recap,
                letter = if (recap.schemaVersion >= Recap.LAYOUT_V2) RecapLetter.decode(recap.json) else null,
                content = if (recap.schemaVersion < Recap.LAYOUT_V2) RecapContent.decode(recap.json) else null,
            )
            isWriting -> RecapStatus.Writing
            // Said first, even for a period still under way: it is the one thing the
            // user can do something about.
            !RecapRules.hasEnough(days.daysWritten) -> RecapStatus.NotEnough(days.daysWritten)
            !RecapRules.isDue(period, LocalDateTime.now()) ->
                RecapStatus.NotDue(RecapRules.arrives(period), days.daysWritten)
            !container.recapGenerator.isConfigured -> RecapStatus.NotSetUp
            else -> RecapStatus.Missing(failure)
        }
        // Period days count too when the cycle is on: marking one makes the letter out of date.
        val periods = if (bodyData.switches.cycleEnabled) {
            RecapSource.periodsOf(bodyData.cycle.flows, period.start, period.end)
        } else {
            emptyMap()
        }
        val staleness = recap?.let { RecapSource.staleness(it, days.entries, days.metaMoods, periods) }
        RecapUiState(
            period = period,
            status = status,
            clips = days.clips,
            moods = days.moods,
            name = name,
            rewriting = recap != null && isWriting,
            rewriteFailure = if (recap != null && !isWriting) rewriteFailure?.let(::reason) else null,
            staleness = staleness,
            canRewrite = recap != null && container.recapGenerator.isConfigured,
            patterns = patterns,
            body = body,
            soFar = soFar?.text,
            inProgress = this.inProgress,
            tagging = tagging.takeIf { container.entryTagger.isConfigured },
            workoutIcons = icons,
            today = today,
            suggestions = suggestions,
        )
    }

    val state: StateFlow<RecapUiState> = combine(baseState, signals) { base, signals -> base.copy(signals = signals) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecapUiState(period))

    init {
        if (inProgress) container.appScope.launch { container.summarySoFar.refreshIfDue(period, today) }
    }

    /** "Write the letter now". Runs on the app's scope, so leaving the page does not stop it. */
    fun writeNow() {
        container.appScope.launch { container.recapGenerator.generate(period) }
    }

    /**
     * "Write it again": a new letter from the entries as they are now. The old one stays
     * on screen until the new one is saved; then a message offers to undo, which puts
     * the old one back. Runs on the app's scope, so leaving the page does not stop it.
     */
    fun rewrite() {
        if (period.key in container.recapGenerator.writing.value) return
        container.appScope.launch {
            val outcome = container.recapGenerator.generate(period)
            if (outcome == RecapGenerator.Outcome.Written) {
                container.messages.show(
                    "New letter for ${RecapLabels.long(period)}.",
                    MessageAction("Undo", run = { container.journal.undoRecap(period.key) }),
                )
            }
        }
    }

    /** "Track it" on the suggestion card: tracks the theme from now on. */
    fun trackSuggestion(s: TopicRules.Suggestion) {
        container.appScope.launch {
            container.topics.trackSuggestion(s, period.key, LocalDate.now())
            JournalWork.tagWhenOnline(container.appContext)
        }
    }

    /** "Not now": hidden until it comes up on 3 more days. */
    fun dismissSuggestion(s: TopicRules.Suggestion) {
        container.appScope.launch { container.topics.dismissSuggestion(s, period.key) }
    }

    fun dismissRewriteFailure() = container.recapGenerator.dismissRewriteFailure(period.key)

    private fun reason(outcome: RecapGenerator.Outcome): String = when (outcome) {
        RecapGenerator.Outcome.Offline ->
            "You're offline. The letter is unchanged."
        RecapGenerator.Outcome.NotSetUp ->
            "Letters aren't set up in this build."
        is RecapGenerator.Outcome.NotEnough -> {
            val days = "${outcome.daysWithEntries} day${if (outcome.daysWithEntries == 1) " has" else "s have"}"
            "Only $days entries now; a letter needs ${RecapRules.MIN_DAYS_WITH_ENTRIES}."
        }
        is RecapGenerator.Outcome.Failed ->
            "Couldn't write a new version. The letter is unchanged."
        RecapGenerator.Outcome.Written -> ""
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp
                RecapViewModel(app.container, createSavedStateHandle())
            }
        }
    }
}
