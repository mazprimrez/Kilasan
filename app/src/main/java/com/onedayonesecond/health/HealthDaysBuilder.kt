package com.onedayonesecond.health

import com.onedayonesecond.data.HealthDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.data.Workout
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** A stretch of time Health Connect recorded, with the offset it was recorded in if it said. */
data class TimeSpan(val start: Instant, val end: Instant, val offset: ZoneOffset? = null)

/** An exercise session as read: its record id, time, type as a word ("Running") and the app that wrote it. */
data class Session(val id: String, val span: TimeSpan, val type: String, val source: String)

/** A period record another app wrote. */
data class PeriodRecord(val id: String, val span: TimeSpan)

/** A menstrual flow logged at one moment. [flow] is null for "unknown". */
data class FlowMark(val id: String, val time: Instant, val offset: ZoneOffset?, val flow: PeriodFlow?)

/** A period day as Health Connect has it, with the record behind it. */
data class HcPeriodDay(val flow: PeriodFlow?, val recordId: String)

/**
 * Turns what was read from Health Connect into what Kilasan keeps: workouts, one
 * [HealthDay] per day, and period days. Pure, so it is unit-tested on a plain JVM.
 *
 * Several apps often write the same workout (Huawei Health and Health Sync, say), so
 * overlapping sessions count once, the longest kept.
 */
object HealthDaysBuilder {

    /**
     * The only apps read, in order: Huawei Health first, then Health Sync. Every other
     * app is ignored (docs/KILASAN_LIFE_SIGNALS_PROMPT.md, Periods and Health Connect).
     */
    const val HUAWEI_HEALTH = "com.huawei.health"
    const val HEALTH_SYNC = "nl.appyhapps.healthsync"
    val SOURCES = listOf(HUAWEI_HEALTH, HEALTH_SYNC)

    /** Each day's sessions from the first source in [SOURCES] that has any that day; other apps never. */
    fun fromPreferredSource(sessions: List<Session>, zone: ZoneId): List<Session> =
        sessions.filter { it.source in SOURCES }
            .groupBy { it.span.start.atZone(zone).toLocalDate() }
            .flatMap { (_, day) ->
                val source = SOURCES.first { s -> day.any { it.source == s } }
                day.filter { it.source == source }
            }

    /** Each day's total from the first source in [SOURCES] with more than zero that day. */
    fun <T : Number> preferredTotals(bySource: Map<String, Map<LocalDate, T>>): Map<LocalDate, T> {
        val dates = bySource.values.flatMap { it.keys }.toSortedSet()
        return dates.mapNotNull { date ->
            SOURCES.firstNotNullOfOrNull { s -> bySource[s]?.get(date)?.takeIf { it.toDouble() > 0 } }?.let { date to it }
        }.toMap()
    }

    /** Workouts on the day they started in the phone's time zone, overlaps removed. */
    fun workouts(sessions: List<Session>, zone: ZoneId): List<Workout> =
        withoutOverlaps(sessions) { it.span }.map {
            Workout(
                hcId = it.id,
                date = it.span.start.atZone(zone).toLocalDate(),
                type = it.type,
                startTime = it.span.start.toEpochMilli(),
                minutes = minutes(it.span),
                source = it.source,
            )
        }

    /** The longest workout of each day: the one its icon shows. */
    fun longestPerDay(workouts: List<Workout>): Map<LocalDate, Workout> =
        workouts.groupBy { it.date }.mapValues { (_, list) -> list.maxWith(compareBy<Workout> { it.minutes }.thenBy { -it.startTime }) }

    /**
     * Days in [from]..[to] with active calories or steps. A day with neither gets no
     * row, so "no data" is never mistaken for "did not move".
     */
    fun days(
        from: LocalDate,
        to: LocalDate,
        kcal: Map<LocalDate, Double>,
        steps: Map<LocalDate, Long>,
        readAt: Long,
    ): List<HealthDay> {
        val dates = (kcal.filterValues { it > 0 }.keys + steps.filterValues { it > 0 }.keys)
            .filter { !it.isBefore(from) && !it.isAfter(to) }
            .sorted()
        return dates.map { date ->
            HealthDay(
                date = date,
                activeKcal = kcal[date]?.takeIf { it > 0 }?.let { Math.round(it).toInt() },
                steps = steps[date]?.takeIf { it > 0 }?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt(),
                readAt = readAt,
            )
        }
    }

    /**
     * Each day another app has as a period day or a logged flow, with the heavier flow
     * if one was logged. A flow on a day outside any period still marks it: some apps
     * write only flows. Days use the offset the record was written in, so a period
     * logged while travelling stays on its days.
     */
    fun periodDays(periods: List<PeriodRecord>, flows: List<FlowMark>, zone: ZoneId): Map<LocalDate, HcPeriodDay> {
        val days = mutableMapOf<LocalDate, HcPeriodDay>()
        for (period in periods) {
            val first = dateOf(period.span.start, period.span.offset, zone)
            // The end is the moment the period was over: one ending at midnight does not reach into the next day.
            val last = dateOf(period.span.end.minusMillis(1), period.span.offset, zone).let { if (it.isBefore(first)) first else it }
            var day = first
            while (!day.isAfter(last)) {
                days.putIfAbsent(day, HcPeriodDay(null, period.id))
                day = day.plusDays(1)
            }
        }
        for (mark in flows) {
            val date = dateOf(mark.time, mark.offset, zone)
            val current = days[date]
            if (current == null) {
                days[date] = HcPeriodDay(mark.flow, mark.id)
            } else if (mark.flow != null && (current.flow == null || mark.flow.ordinal > current.flow.ordinal)) {
                days[date] = current.copy(flow = mark.flow)
            }
        }
        return days
    }

    /** Keeps the longest of any sessions that overlap, so the same run written twice counts once. */
    fun <T> withoutOverlaps(items: List<T>, span: (T) -> TimeSpan): List<T> {
        val kept = mutableListOf<T>()
        for (item in items.sortedByDescending { minutes(span(it)) }) {
            val s = span(item)
            if (kept.none { overlaps(span(it), s) }) kept += item
        }
        return kept.sortedBy { span(it).start }
    }

    /** Runs of consecutive days, for writing hand-marked days back as period records. */
    fun runs(dates: Collection<LocalDate>): List<ClosedRange<LocalDate>> {
        val sorted = dates.distinct().sorted()
        val runs = mutableListOf<ClosedRange<LocalDate>>()
        for (date in sorted) {
            val last = runs.lastOrNull()
            if (last != null && last.endInclusive.plusDays(1) == date) runs[runs.lastIndex] = last.start..date else runs += date..date
        }
        return runs
    }

    private fun overlaps(a: TimeSpan, b: TimeSpan) = a.start.isBefore(b.end) && b.start.isBefore(a.end)

    fun minutes(span: TimeSpan): Int = Duration.between(span.start, span.end).toMinutes().toInt().coerceAtLeast(0)

    private fun dateOf(instant: Instant, offset: ZoneOffset?, zone: ZoneId): LocalDate =
        if (offset != null) instant.atOffset(offset).toLocalDate() else instant.atZone(zone).toLocalDate()
}
