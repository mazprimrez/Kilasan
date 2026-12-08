package com.onedayonesecond.journal

import com.onedayonesecond.data.Felt
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PhoneDay
import com.onedayonesecond.data.SignalSwitches
import java.time.LocalDate
import kotlin.math.abs

/**
 * The four parts of a cycle the recaps show (docs/KILASAN_LIFE_SIGNALS_UI_PROMPT.md, Your
 * cycle): the period, the days after it, the fertile window, and the luteal phase.
 */
enum class CyclePart(val label: String) {
    PERIOD("Period"),
    AFTER("After period"),
    FERTILE("Fertile window"),
    LUTEAL("Luteal"),
    ;

    companion object {
        fun of(info: CycleDayInfo): CyclePart = when {
            info.phase == CyclePhase.PERIOD -> PERIOD
            info.phase == CyclePhase.LUTEAL -> LUTEAL
            info.fertile -> FERTILE
            else -> AFTER
        }
    }
}

/** One part of the cycle over a span: its days, the days you moved, and the mood on its days with one. */
data class CyclePartLine(val part: CyclePart, val days: Int, val movedDays: Int, val average: MoodAverage?) {
    val moodDays: Int get() = average?.days ?: 0
    val tooFew: Boolean get() = moodDays < LifeSignalsRecap.MIN_PART_MOOD_DAYS
}

/** One day of the month strip. */
data class CycleStripCell(val date: LocalDate, val mood: Mood?, val part: CyclePart?, val ovulation: Boolean)

data class CycleRecap(
    val heading: String,
    val cells: List<CycleStripCell>,
    val lines: List<CyclePartLine>,
    val usual: MoodAverage?,
    val fertile: DateSpan?,
    val ovulation: LocalDate?,
)

/** "What goes with your mood": the five groups, each empty when there is nothing for it. */
data class MoodLinks(
    val watching: List<MoodSignals.Result.Watching>,
    val nextDay: MoodSignals.NextDay?,
    val little: List<MoodSignals.Result.LittleLink>,
    val tooFew: List<MoodSignals.Result.TooFew>,
    val felt: MoodSignals.FeltCounts?,
    val usual: MoodAverage?,
) {
    val isEmpty: Boolean get() = watching.isEmpty() && little.isEmpty() && tooFew.isEmpty() && felt == null
}

/** One day of the week's "Around you" rows. */
data class AroundYouDay(val firstUnlockMin: Int?, val screenMin: Int?, val rainMm: Float?, val felt: Felt?)

object LifeSignalsRecap {

    /** A part of the cycle needs this many days with a mood to get a dot. */
    const val MIN_PART_MOOD_DAYS = 3

    /** The year shows cycles only from this many complete ones. */
    const val YEAR_MIN_CYCLES = 3

    fun cycle(
        dates: List<LocalDate>,
        info: Map<LocalDate, CycleDayInfo>,
        moods: Map<LocalDate, Mood>,
        moved: Set<LocalDate>,
    ): CycleRecap? {
        val parts = dates.mapNotNull { d -> info[d]?.takeIf { it.countable || it.phase == CyclePhase.PERIOD }?.let { d to CyclePart.of(it) } }.toMap()
        if (parts.isEmpty()) return null
        val usual = MoodAverage.of(moods.filterKeys { it in parts }.values)
        val lines = CyclePart.entries.mapNotNull { part ->
            val days = parts.filterValues { it == part }.keys
            if (days.isEmpty()) return@mapNotNull null
            CyclePartLine(part, days.size, days.count { it in moved }, MoodAverage.of(days.mapNotNull { moods[it] }))
        }
        val fertileDays = parts.filterValues { it == CyclePart.FERTILE }.keys.sorted()
        return CycleRecap(
            heading = heading(lines, usual),
            cells = dates.map { CycleStripCell(it, moods[it], parts[it], info[it]?.ovulation == true) },
            lines = lines,
            usual = usual,
            fertile = fertileDays.takeIf { it.isNotEmpty() }?.let { DateSpan(it.first(), it.last()) },
            ovulation = dates.firstOrNull { info[it]?.ovulation == true },
        )
    }

    /** The finding, in one sentence: the part furthest from the usual mood, if it is 0.25 or more away. */
    fun heading(lines: List<CyclePartLine>, usual: MoodAverage?): String {
        if (usual == null) return "Your cycle"
        val shown = lines.filter { !it.tooFew && it.average != null }
        val furthest = shown.maxByOrNull { abs(it.average!!.average - usual.average) }
            ?: return "Too few mood days to compare"
        val gap = furthest.average!!.average - usual.average
        val name = furthest.part.label.lowercase().let { if (furthest.part == CyclePart.PERIOD) "your period" else "the $it" }
        return when {
            abs(gap) < MoodSignals.WORTH_WATCHING -> "Your mood stayed close to usual"
            gap > 0 -> "Mood was highest in $name"
            else -> "Mood was lowest in $name"
        }
    }

    /**
     * Tracked topics, a late first unlock and rain against mood, each only while its switch is on,
     * sorted into the five groups. [minSide] is 5 for a month, 10 for a year.
     */
    fun moodLinks(
        dates: List<LocalDate>,
        moods: Map<LocalDate, Mood>,
        ticked: Map<String, Set<LocalDate>>,
        phone: List<PhoneDay>,
        felt: Map<LocalDate, Felt>,
        switches: SignalSwitches,
        minSide: Int,
    ): MoodLinks? {
        val inSpan = dates.toSet()
        val dayMoods = moods.filterKeys { it in inSpan }
        if (dayMoods.isEmpty()) return null
        val phoneIn = phone.filter { it.date in inSpan }
        val splits = buildList {
            ticked.forEach { (name, days) -> add(MoodSignals.topicSplit(name, days, dates)) }
            if (switches.phoneUse && phoneIn.any { it.firstUnlockMin != null }) add(MoodSignals.unlockSplit(phoneIn))
            if (switches.weather && phoneIn.any { it.rainMm != null }) add(MoodSignals.rainSplit(phoneIn))
        }
        val results = splits.map { MoodSignals.judge(it, dayMoods, minSide) }
        val links = MoodLinks(
            watching = results.filterIsInstance<MoodSignals.Result.Watching>().sortedByDescending { it.gap },
            nextDay = MoodSignals.nextDay(results, moods),
            little = results.filterIsInstance<MoodSignals.Result.LittleLink>().sortedByDescending { it.days },
            tooFew = results.filterIsInstance<MoodSignals.Result.TooFew>().sortedByDescending { it.days },
            felt = if (switches.estimateFelt) MoodSignals.feltCounts(felt.filterKeys { it in inSpan }, dayMoods) else null,
            usual = MoodSignals.usual(dayMoods),
        )
        return links.takeIf { !it.isEmpty }
    }

    /** The week's around-you cells, by day. Off switches leave their value out. */
    fun aroundYou(dates: List<LocalDate>, phone: List<PhoneDay>, felt: Map<LocalDate, Felt>, switches: SignalSwitches): Map<LocalDate, AroundYouDay> {
        val byDate = phone.associateBy { it.date }
        return dates.associateWith { d ->
            val p = byDate[d]
            AroundYouDay(
                firstUnlockMin = p?.firstUnlockMin.takeIf { switches.phoneUse },
                screenMin = p?.screenMin.takeIf { switches.phoneUse },
                rainMm = p?.rainMm.takeIf { switches.weather },
                felt = felt[d].takeIf { switches.estimateFelt },
            )
        }
    }

    /** "7:05". */
    fun clock(minutes: Int): String = "%d:%02d".format(minutes / 60, minutes % 60)

    /** "3.5" hours, one decimal. */
    fun hours(minutes: Int): String = "%.1f".format(minutes / 60.0)
}
