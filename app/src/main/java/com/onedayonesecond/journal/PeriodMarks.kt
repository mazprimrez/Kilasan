package com.onedayonesecond.journal

import com.onedayonesecond.data.BodyRepository
import com.onedayonesecond.data.PeriodEdit
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.health.HealthSync
import com.onedayonesecond.ui.theme.AppMessages
import com.onedayonesecond.ui.theme.MessageAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * Marking period days in Kilasan: the fallback for days Health Connect has nothing on.
 * Every change says what it did, with Undo, and is written to Health Connect on the
 * next sync (Kilasan's own records only; other apps' records are never touched).
 */
class PeriodMarks(
    private val body: BodyRepository,
    private val healthSync: HealthSync,
    private val messages: AppMessages,
    private val scope: CoroutineScope,
) {

    /** Marks or unmarks one day, from the day page's period row. */
    fun toggle(date: LocalDate, on: Boolean, today: LocalDate) {
        scope.launch {
            val before = CycleCalculator.summary(body.allPeriodDays(), today)
            val edit = if (on) body.editPeriodDays(mapOf(date to null)) else body.editPeriodDays(emptyMap(), setOf(date))
            if (edit.dates.isEmpty()) return@launch
            val text = if (on) {
                val after = CycleCalculator.summary(body.allPeriodDays(), today)
                startedText(date, before, after) ?: "Period day marked."
            } else {
                "Period day removed."
            }
            done(edit, text)
        }
    }

    /** Saves the Log period sheet: [mark] days with their flow, [remove] the days taken off. */
    fun save(mark: Map<LocalDate, PeriodFlow?>, remove: Set<LocalDate>, today: LocalDate) {
        scope.launch {
            val before = CycleCalculator.summary(body.allPeriodDays(), today)
            val edit = body.editPeriodDays(mark, remove)
            if (edit.dates.isEmpty()) return@launch
            val after = CycleCalculator.summary(body.allPeriodDays(), today)
            val first = mark.keys.minOrNull()
            val text = first?.let { startedText(it, before, after) }
                ?: when {
                    mark.isEmpty() -> if (remove.size == 1) "Period day removed." else "${remove.size} period days removed."
                    else -> if (mark.size == 1) "Period day saved." else "${mark.size} period days saved."
                }
            done(edit, text)
        }
    }

    /** "My period started. Cycle day 1." when [date] begins a period that wasn't there before. */
    private fun startedText(date: LocalDate, before: CycleSummary, after: CycleSummary): String? {
        val started = after.periods.firstOrNull { it.start == date } ?: return null
        if (before.periods.any { it.start == started.start }) return null
        return "My period started. Cycle day 1."
    }

    private suspend fun done(edit: PeriodEdit, text: String) {
        val from = edit.dates.min()
        val to = edit.dates.max()
        healthSync.periodDaysChanged(from, to)
        push()
        messages.show(
            text,
            MessageAction("Undo", run = {
                body.undo(edit)
                healthSync.periodDaysChanged(from, to)
                push()
            }),
        )
    }

    private fun push() {
        scope.launch { runCatching { healthSync.sync(foreground = true) } }
    }

    /** "Delete period days marked in Kilasan": Kilasan's own records go from Health Connect too. */
    fun deleteMarkedHere() {
        scope.launch {
            val dates = body.deleteMarkedHere()
            if (dates.isEmpty()) {
                messages.show("There were no period days marked in Kilasan.")
                return@launch
            }
            healthSync.periodDaysChanged(dates.min(), dates.max())
            push()
            messages.show(if (dates.size == 1) "1 period day deleted." else "${dates.size} period days deleted.")
        }
    }
}
