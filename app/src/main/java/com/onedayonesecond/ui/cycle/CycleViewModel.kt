package com.onedayonesecond.ui.cycle

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import com.onedayonesecond.AppContainer
import com.onedayonesecond.OneDayApp
import com.onedayonesecond.data.PeriodDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.journal.CycleAnalysis
import com.onedayonesecond.journal.CycleAnalyzer
import com.onedayonesecond.journal.PatternsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class CycleUiState(
    val today: LocalDate = LocalDate.now(),
    val loading: Boolean = true,
    val analysis: CycleAnalysis? = null,
    val periodDays: List<PeriodDay> = emptyList(),
    /** Whether any period day came from Health Connect. */
    val fromHealthConnect: Boolean = false,
    /** "Cycle in your recap" in Settings. Off: the screen says so instead of counting. */
    val enabled: Boolean = false,
)

@UnstableApi
class CycleViewModel(private val container: AppContainer) : ViewModel() {

    private val today = LocalDate.now()

    /** Two years back is longer than anything the screen shows: it counts complete cycles only. */
    private val from = today.minusYears(2)

    private val writing = combine(
        container.journal.observeEntriesBetween(from, today),
        container.journal.observeTagsBetween(from, today),
    ) { entries, tags ->
        val valid = PatternsCalculator.validDayTags(entries, tags)
        PatternsCalculator.activitiesByDay(valid) to PatternsCalculator.topicsByDay(valid)
    }

    val state: StateFlow<CycleUiState> = combine(
        container.body.observeAllPeriodDays(),
        container.journal.observeMetaBetween(from, today),
        container.bodySource.observe(from, today, today),
        writing,
        container.journalPrefs.cycleEnabled,
    ) { periods, metas, body, (activities, topics), enabled ->
        val moods = metas.mapNotNull { m -> m.mood?.let { m.date to it } }.toMap()
        val dates = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        val moved = body.moved(dates, activities)
        CycleUiState(
            today = today,
            loading = false,
            analysis = CycleAnalyzer.analyze(periods, today, moods, moved, body.kcal, topics),
            periodDays = periods,
            fromHealthConnect = periods.any { !it.markedHere },
            enabled = enabled,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CycleUiState())

    fun save(mark: Map<LocalDate, PeriodFlow?>, remove: Set<LocalDate>) = container.periodMarks.save(mark, remove, today)

    /** The same switch as Settings → Health → Cycle in your recap; reads periods from Health Connect once it is on. */
    fun turnOn() {
        viewModelScope.launch { container.journalPrefs.setCycleEnabled(true) }
        container.appScope.launch { runCatching { container.healthSync.sync(foreground = true) } }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp
                CycleViewModel(app.container)
            }
        }
    }
}
