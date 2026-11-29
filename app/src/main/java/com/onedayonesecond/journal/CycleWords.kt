package com.onedayonesecond.journal

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * The sentences of "Your cycle and mood" and the cycle lines elsewhere, chosen from
 * templates by the phone's numbers. Phases are estimates; nothing here is advice, and
 * no sentence says one thing caused another.
 */
object CycleWords {

    const val DISCLAIMER = "Don't rely on these dates to avoid or plan a pregnancy, or for medical decisions."

    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    private fun day(date: LocalDate) =
        "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}"

    private fun phaseWord(info: CycleDayInfo): String = when {
        info.phase == CyclePhase.PERIOD -> "period"
        info.ovulation -> "ovulation, estimated"
        info.fertile -> "fertile window"
        else -> info.phase.name.lowercase()
    }

    /** The day page's cycle line: "Cycle day 18 · luteal", "Period day 1 · started today", "Period day 3 · expected". */
    fun dayLine(info: CycleDayInfo, isToday: Boolean): String = when {
        info.periodDay != null && info.periodDay == 1 && isToday && !info.expected -> "Period day 1 · started today"
        info.periodDay != null && info.expected -> "Period day ${info.periodDay} · expected"
        info.periodDay != null -> "Period day ${info.periodDay}"
        info.lateBy != null && info.lateBy > 0 && isToday -> "Cycle day ${info.cycleDay} · your period is late by ${days(info.lateBy)}"
        else -> "Cycle day ${info.cycleDay} · ${phaseWord(info)}"
    }

    /** "Today: cycle day 4, period". */
    fun today(info: CycleDayInfo): String = "Today: cycle day ${info.cycleDay}, ${phaseWord(info)}"

    /** "Your period is late by 3 days." when it is, else null. */
    fun late(info: CycleDayInfo?): String? = info?.lateBy?.takeIf { it > 0 }?.let { "Your period is late by ${days(it)}." }

    /** "Next period expected 24–26 November." with the ±1 window; "estimate, log more cycles" with too few. */
    fun next(summary: CycleSummary, today: LocalDate): String? {
        val window = summary.nextWindow ?: return null
        if (window.endInclusive.isBefore(today)) return null
        val start = window.start
        val end = window.endInclusive
        val span = if (start.month == end.month) "${start.dayOfMonth}–${day(end)}" else "${day(start)}–${day(end)}"
        val average = if (summary.averageIsEstimate) {
            " Based on a 28-day cycle: an estimate, log more cycles."
        } else {
            " Your cycles average ${summary.averageLength} days."
        }
        return "Next period expected $span.$average"
    }

    /** Cycles left out of the average: "A 52-day cycle from 3 March is unusual, left out of the average." */
    fun unusual(summary: CycleSummary): String? {
        val odd = summary.cycles.filter { !it.usual }
        if (odd.isEmpty()) return null
        val list = PatternsWords.names(odd.map { "${it.length}-day cycle from ${day(it.start)}" })
        return if (odd.size == 1) "A $list is unusual, left out of the average." else "The $list are unusual, left out of the average."
    }

    /** Where the periods come from. */
    fun source(fromHealthConnect: Boolean): String = if (fromHealthConnect) {
        "Your periods come from Health Connect, from your cycle app. Kilasan doesn't track your cycle; it looks at how your days felt across it."
    } else {
        "Your periods are the days you marked in Kilasan. Kilasan doesn't track your cycle; it looks at how your days felt across it."
    }

    /** "From 3 August to 25 November: 4 complete cycles, 95 days with a mood. Counted on your phone." */
    fun coverage(a: CycleAnalysis): String {
        val span = a.coverage ?: return "No complete cycle yet: the numbers start once your next period begins."
        val cycles = if (a.completeCycles == 1) "1 complete cycle" else "${a.completeCycles} complete cycles"
        return "From ${day(span.start)} to ${day(span.end)}: $cycles, ${days(a.moodDays)} with a mood. Counted on your phone."
    }

    private fun label(row: PhaseRow) = when (row) {
        PhaseRow.PERIOD -> "your period"
        PhaseRow.FOLLICULAR -> "the follicular days"
        PhaseRow.FERTILE -> "your fertile window"
        PhaseRow.LUTEAL -> "the luteal days"
    }

    /** The mood section's heading: the lightest and heaviest phase. */
    fun moodHeading(a: CycleAnalysis): String {
        val known = a.phases.filter { it.average != null }
        if (known.size < 2) return "Too few days with a mood to compare phases yet"
        val light = known.maxBy { it.average!!.average }
        val heavy = known.minBy { it.average!!.average }
        if (light.average!!.average - heavy.average!!.average < 0.2) return "Your mood was about the same in every phase"
        return "${label(heavy.row).replaceFirstChar { it.uppercase() }} felt heaviest; ${label(light.row)} the lightest"
    }

    /** Under the mood chart. */
    fun moodSentence(a: CycleAnalysis): String? {
        val usual = a.usual ?: return null
        val known = a.phases.filter { it.average != null }
        if (known.size < 2) return null
        val parts = known.map { "${label(it.row)} ${MoodWords.relative(it.average!!.average, usual.average)}" }
        return "Across ${if (a.completeCycles == 1) "1 cycle" else "${a.completeCycles} cycles"}: " +
            PatternsWords.names(parts) + "."
    }

    /** "Period: days 1–5", "Luteal: day 16 on". */
    fun range(row: PhaseRow, d: PhaseDays): String = when (row) {
        PhaseRow.PERIOD -> span(d.period)
        PhaseRow.FOLLICULAR -> span(d.follicular)
        PhaseRow.FERTILE -> span(d.fertile)
        PhaseRow.LUTEAL -> "day ${d.lutealFrom} on"
    }

    private fun span(r: IntRange) = if (r.first == r.last) "day ${r.first}" else "days ${r.first}–${r.last}"

    /** The moving section's heading. */
    fun movingHeading(a: CycleAnalysis): String {
        val share = a.phases.filter { it.days > 0 }.maxByOrNull { it.movedDays.toDouble() / it.days }
            ?: return "No movement in your cycles yet"
        if (share.movedDays == 0) return "No movement in your cycles yet"
        return "You moved most in ${label(share.row)}"
    }

    /** Under the moving table. */
    fun movingSentence(a: CycleAnalysis): String? {
        val top = a.phases.filter { it.days > 0 && it.movedDays > 0 }.maxByOrNull { it.movedDays.toDouble() / it.days } ?: return null
        val half = if (top.movedDays * 2 > top.days) "more than half" else "${top.movedDays} of ${top.days}"
        return "You moved on $half of ${label(top.row)} (${top.movedDays} of ${top.days})."
    }

    /** The pixels' heading. */
    fun pixelsHeading(a: CycleAnalysis): String = when (a.completeCycles) {
        0 -> "Your cycles show here once one is complete"
        1 -> "Your last complete cycle"
        else -> "Your ${a.completeCycles} complete cycles, side by side"
    }

    fun pixelsLabel(d: PhaseDays): String =
        "Cycles in pixels · one row per cycle, one cell per day, colored by mood. Day ${d.ovulation}, estimated ovulation, is outlined."

    /** The topics' heading: the phase with the most topic days, and its top topic. */
    fun topicsHeading(a: CycleAnalysis): String {
        val best = a.topics.entries.filter { it.value.isNotEmpty() }.maxByOrNull { it.value.first().days }
            ?: return "No topic came up twice in one phase yet"
        val top = best.value.first()
        return "${top.name} came up most in ${label(best.key)}"
    }

    /** "How it's estimated". */
    fun estimate(d: PhaseDays): String =
        "Periods come from Health Connect, or the days you mark. Ovulation is estimated at 14 days before the next period, " +
            "the fertile window is the 5 days before it plus that day, and the follicular phase runs from the end of your " +
            "period through ovulation. Every number here is counted on days with a mood. (Your ovulation day is about day ${d.ovulation}.)"

    /** The Log period sheet's line: "Your period started Thursday 26 November. Last cycle was 29 days. Next one around 25 December." */
    fun logSummary(summary: CycleSummary, date: LocalDate): String {
        val period = summary.periods.lastOrNull { !it.start.isAfter(date) } ?: return "No period days marked yet."
        val weekday = period.start.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        val last = summary.cycles.lastOrNull()?.let { " Last cycle was ${days(it.length)}." }.orEmpty()
        val next = summary.nextStart?.takeIf { it.isAfter(date) }?.let { " Next one around ${day(it)}." }.orEmpty()
        return "Your period started $weekday ${day(period.start)}.$last$next"
    }

    const val NOT_A_TRACKER =
        "Kilasan reflects on your days; it isn't a cycle tracker. $DISCLAIMER"

    const val FOOTER = "Things that happen in the same phase don't prove one caused the other. A reflection, not therapy."
}
