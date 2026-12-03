package com.onedayonesecond.journal

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * The sentences of "Your body", chosen from templates by the phone's own numbers. Only
 * as strong as the numbers: averages, never a cause. No sleep, no medical advice.
 */
object BodyWords {

    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    private fun month(date: LocalDate) = date.month.getDisplayName(TextStyle.FULL, Locale.getDefault())

    private fun ordinalDay(date: LocalDate) = "the ${ordinal(date.dayOfMonth)}"

    fun ordinal(n: Int): String {
        val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
            1 -> "st"
            2 -> "nd"
            3 -> "rd"
            else -> "th"
        }
        return "$n$suffix"
    }

    /** The section's heading when the letter has no finding of its own. */
    fun heading(body: BodySummary): String {
        val moved = body.movedVsOther.getOrNull(0)?.average
        val other = body.movedVsOther.getOrNull(1)?.average
        val high = body.kcalGroups.firstOrNull()?.average
        val low = body.kcalGroups.lastOrNull()?.average
        return when {
            moved != null && other != null && moved.average - other.average >= 0.2 -> "You felt better on the days you moved"
            moved != null && other != null && other.average - moved.average >= 0.2 -> "The days you moved felt heavier"
            moved != null && other != null -> "The days you moved felt about the same as the rest"
            high != null && low != null && high.average - low.average >= 0.2 -> "Your most active days felt the best"
            body.movedDays > 0 -> "You moved on ${days(body.movedDays)}"
            body.hasCycle -> "How each phase of your cycle felt"
            else -> "Your body"
        }
    }

    private const val ONCE = "A day counts once, however many activities it had."

    /**
     * Where movement comes from, once per section, both sources together: "From Health
     * Connect and your writing together. A day counts once, however many activities it
     * had." When Health Connect was connected partway through: "Movement from your
     * writing all year, plus Health Connect from June: 158 days with a mood since then. …"
     * A year adds the cycle's reach.
     */
    fun coverage(period: RecapPeriod, body: BodySummary, cycleFrom: LocalDate?): String {
        val since = body.healthConnectSince
        val start = body.dates.firstOrNull() ?: period.start
        val main = when {
            since == null -> "Movement comes from your writing. $ONCE"
            since.isAfter(start) -> {
                val name = if (period is RecapPeriod.Year) month(since) else "${since.dayOfMonth} ${month(since)}"
                val withMood = body.dates.count { !it.isBefore(since) && body.moodDates.contains(it) }
                "Movement from your writing all ${period.noun}, plus Health Connect from $name: " +
                    "${days(withMood)} with a mood since then. $ONCE"
            }
            else -> "From Health Connect and your writing together. $ONCE"
        }
        val cycle = if (period is RecapPeriod.Year && cycleFrom != null && body.completeCycles > 0) {
            " Cycle from ${cycleFrom.dayOfMonth} ${month(cycleFrom)}: ${body.completeCycles} complete " +
                "${if (body.completeCycles == 1) "cycle" else "cycles"}."
        } else {
            ""
        }
        return main + cycle
    }

    /** "You moved on 9 of 16 days, most often strength training." */
    fun moved(body: BodySummary): String {
        val total = body.movedDays
        if (total == 0) return "No days with movement yet."
        val top = body.activities.firstOrNull()
        val tie = body.activities.getOrNull(1)?.days == top?.days
        val most = if (top != null && !tie && body.activities.size > 1) ", most often ${top.name.lowercase()}" else ""
        return "You moved on $total of ${days(body.dates.size)}$most."
    }

    /**
     * Under "How you moved", when one day had two different activities: "On the 14th you
     * did strength training and walking: both activities count, and the day counts once
     * in Days you moved."
     */
    fun bothCount(body: BodySummary): String? {
        val day = body.moved.values.sortedBy { it.date }.firstOrNull { d -> d.activities.distinctBy { it.kind }.size >= 2 } ?: return null
        val names = day.activities.distinctBy { it.kind }.take(2).map { it.name.lowercase() }
        return "On ${ordinalDay(day.date)} you did ${names[0]} and ${names[1]}: both activities count, " +
            "and the day counts once in Days you moved."
    }

    /** "On your 5 most active days your mood sat above your usual; on your 4 quietest, below it." */
    fun kcal(body: BodySummary): String? {
        val usual = body.usual ?: return null
        val high = body.kcalGroups.firstOrNull()?.takeIf { it.average != null } ?: return null
        val low = body.kcalGroups.lastOrNull()?.takeIf { it.average != null && it !== high } ?: return null
        fun side(g: MoodGroup) = MoodWords.relative(g.average!!.average, usual.average).removeSuffix(" your usual")
        val highSide = side(high)
        val lowSide = side(low)
        return "On your ${high.count} most active days your mood sat ${place(highSide)}; " +
            "on your ${low.count} quietest, ${place(lowSide)}."
    }

    private fun place(side: String) = if (side == "about") "about at your usual" else "$side your usual"

    /** The lightest and heaviest phase, with how often you moved in them. */
    fun cycle(body: BodySummary): String? {
        val known = body.phases.filter { it.average != null && it.row != PhaseRow.FERTILE }
        if (known.size < 2) return null
        val lightest = known.maxBy { it.average!!.average }
        val heaviest = known.minBy { it.average!!.average }
        if (lightest.average!!.average - heaviest.average!!.average < 0.2) {
            return "Your mood sat close to your usual in every phase."
        }
        val across = if (body.completeCycles >= 2) "Across ${body.completeCycles} complete cycles, the " else "The "
        return "$across${lightest.row.label.lowercase()} days were your lightest and the " +
            "${heaviest.row.label.lowercase()} days your heaviest. You moved on ${lightest.movedDays} of ${days(lightest.days)} " +
            "in the ${lightest.row.label.lowercase()} phase."
    }

    const val CYCLE_FOOTNOTE =
        "Phases are estimated from your periods and counted on days with a mood. The fertile window sits inside the follicular days."

    /** The rule of every mood track: "The line is your usual mood, the average of all 14 days with a mood (neutral). …" */
    fun usualLine(usual: MoodAverage): String =
        "The line is your usual mood, the average of all ${days(usual.days)} with a mood (${usual.mood.label.lowercase()}). " +
            "Filled dot: above it; hollow: below."

    /** For a year: "You moved most in October (10 days)." */
    fun busiestMonth(byMonth: List<Int>): String? {
        val top = byMonth.maxOrNull()?.takeIf { it > 0 } ?: return null
        val months = byMonth.indices.filter { byMonth[it] == top }
        val names = months.map { java.time.Month.of(it + 1).getDisplayName(TextStyle.FULL, Locale.getDefault()) }
        return "You moved most in ${PatternsWords.names(names)} (${days(top)}${if (names.size > 1) " each" else ""})."
    }

    /**
     * The week's cycle in the words of its cells: "Monday to Wednesday were the end of
     * your follicular phase, in the fertile window, with estimated ovulation on
     * Wednesday. Thursday to Sunday were luteal."
     */
    fun cycleLine(cycle: Map<LocalDate, CycleDayInfo>): String? {
        val days = cycle.entries.sortedBy { it.key }
        if (days.isEmpty()) return null
        val runs = mutableListOf<MutableList<Map.Entry<LocalDate, CycleDayInfo>>>()
        for (d in days) {
            val last = runs.lastOrNull()
            if (last != null && last.last().value.phase == d.value.phase && last.last().key.plusDays(1) == d.key) last += d else runs += mutableListOf(d)
        }
        fun wd(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        fun span(run: List<Map.Entry<LocalDate, CycleDayInfo>>) =
            if (run.size == 1) wd(run.first().key) else "${wd(run.first().key)} to ${wd(run.last().key)}"
        return runs.joinToString(" ") { run ->
            val phase = run.first().value.phase
            val plural = run.size > 1
            val verb = if (plural) "were" else "was"
            when (phase) {
                CyclePhase.PERIOD -> "${span(run)} $verb period days."
                CyclePhase.LUTEAL -> "${span(run)} $verb luteal."
                CyclePhase.FOLLICULAR -> {
                    val fertile = run.any { it.value.fertile || it.value.ovulation }
                    val ovulation = run.firstOrNull { it.value.ovulation }?.key
                    val end = if (runs.indexOf(run) < runs.lastIndex) "the end of your follicular phase" else "follicular"
                    buildString {
                        append(span(run)).append(" $verb ").append(end)
                        if (fertile) append(", in the fertile window")
                        if (ovulation != null) append(", with estimated ovulation on ${wd(ovulation)}")
                        append(".")
                    }
                }
            }
        }
    }

    /** The week's two sentences when the letter has none of its own. */
    fun weekLines(body: BodySummary): List<String> {
        val lines = mutableListOf<String>()
        if (body.movedDays > 0) {
            val withMood = body.moved.keys.count { it in body.moodDates }
            lines += "You moved on ${days(body.movedDays)}, $withMood of them with a mood."
        }
        cycleLine(body.cycle)?.let { lines += it }
        return lines
    }
}
