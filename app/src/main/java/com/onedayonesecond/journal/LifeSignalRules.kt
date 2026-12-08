package com.onedayonesecond.journal

import com.onedayonesecond.data.DayTick
import com.onedayonesecond.data.Felt
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.PhoneDay
import com.onedayonesecond.data.TickState
import com.onedayonesecond.data.TrackedTopic
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The rules behind life signals (docs/KILASAN_LIFE_SIGNALS_PROMPT.md), pure Kotlin so they
 * are unit-tested on a plain JVM: when a topic is ticked, when a day is at a place, and
 * what "What goes with your mood" may say.
 */
object TickRules {

    /**
     * Whether [topic] is ticked on a day. A manual choice always wins; otherwise it needs
     * evidence the topic accepts: words with "I write or say it", a place with
     * "I am at that place". Built-ins accept their own evidence regardless.
     */
    fun ticked(topic: TrackedTopic, tick: DayTick?, wordsEvidence: Boolean): Boolean = when (tick?.state) {
        TickState.MANUAL_ON -> true
        TickState.MANUAL_OFF -> false
        else -> {
            val place = tick?.evidence == DayTick.EVIDENCE_PLACE
            when (topic.builtIn) {
                TrackedTopic.BUILT_IN_WENT_OUT -> place
                TrackedTopic.BUILT_IN_SAW_PEOPLE -> wordsEvidence
                else -> (wordsEvidence && topic.tickOnWords) || (place && topic.tickOnPlace)
            }
        }
    }

    /**
     * The tick to store when place evidence arrives. A manual state is kept as it is,
     * only gaining the evidence, so "Reset to automatic" can fall back to it.
     */
    fun withPlace(existing: DayTick?, date: LocalDate, topicId: Long, now: Long): DayTick =
        existing?.copy(evidence = DayTick.EVIDENCE_PLACE, updatedAt = now)
            ?: DayTick(date, topicId, TickState.AUTO, DayTick.EVIDENCE_PLACE, now)

    /** A chip tapped: the opposite of what shows, as a manual choice. */
    fun toggled(existing: DayTick?, date: LocalDate, topicId: Long, showing: Boolean, now: Long): DayTick =
        DayTick(date, topicId, if (showing) TickState.MANUAL_OFF else TickState.MANUAL_ON, existing?.evidence, now)

    /** "Reset to automatic": back to [TickState.AUTO], or nothing to store when there was no place evidence. */
    fun reset(existing: DayTick?): DayTick? =
        existing?.takeIf { it.evidence != null }?.copy(state = TickState.AUTO)

    /**
     * Whether the day's words name [topic]: a topic tag with its name, or for Saw people
     * any person. With "Tick topics from my notes" off, words never tick anything.
     */
    fun wordsEvidence(topic: TrackedTopic, dayTags: List<PatternsCalculator.Companion.DayTag>, fromNotes: Boolean): Boolean {
        if (!fromNotes) return false
        return when (topic.builtIn) {
            TrackedTopic.BUILT_IN_SAW_PEOPLE -> dayTags.any { it.kind == com.onedayonesecond.data.EntryTag.KIND_PERSON }
            TrackedTopic.BUILT_IN_WENT_OUT -> false
            else -> dayTags.any {
                (it.kind == com.onedayonesecond.data.EntryTag.KIND_TOPIC || it.kind == com.onedayonesecond.data.EntryTag.KIND_HABIT) &&
                    it.value.equals(topic.name, ignoreCase = true)
            }
        }
    }

    /**
     * The one list behind the Day chips, the Sheet and the recaps: for each tracked topic,
     * the days in [dates] it is ticked on. A topic counts once a day.
     */
    fun tickedDays(
        topics: List<TrackedTopic>,
        ticks: Collection<DayTick>,
        tags: List<PatternsCalculator.Companion.DayTag>,
        fromNotes: Boolean,
        dates: Collection<LocalDate>,
    ): Map<TrackedTopic, Set<LocalDate>> {
        val tickOf = ticks.associateBy { it.date to it.topicId }
        val tagsOn = tags.groupBy { it.date }
        return topics.associateWith { topic ->
            dates.filter { date ->
                ticked(topic, tickOf[date to topic.id], wordsEvidence(topic, tagsOn[date].orEmpty(), fromNotes))
            }.toSet()
        }
    }
}

/** One point and a radius, and the distance check that decides whether a fix is inside it. */
object Geo {
    val RADII = listOf(100, 200, 300)
    const val DEFAULT_RADIUS = 200
    private const val EARTH_M = 6_371_000.0

    fun distanceM(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * EARTH_M * asin(sqrt(a))
    }

    fun inside(lat: Double, lng: Double, centerLat: Double, centerLng: Double, radiusM: Int): Boolean =
        distanceM(lat, lng, centerLat, centerLng) <= radiusM

    /** Rounded to 2 decimals (about a kilometre) for the weather lookup. */
    fun rounded(value: Double): Double = Math.round(value * 100) / 100.0
}

/** "Matched your mood": the pairs, in one place. */
object FeltRules {
    val MATCHES: Map<Felt, Set<Mood>> = mapOf(
        Felt.CHEERFUL to setOf(Mood.GOOD, Mood.GREAT),
        Felt.CALM to setOf(Mood.NEUTRAL, Mood.GOOD),
        Felt.TIRED to setOf(Mood.ROUGH, Mood.BAD, Mood.NEUTRAL),
    )

    fun matches(felt: Felt, mood: Mood): Boolean = mood in MATCHES.getValue(felt)

    /** The day's label: the one most of its entries had; a tie goes to the latest entry's. */
    fun dayLabel(inOrder: List<Felt>): Felt? {
        if (inOrder.isEmpty()) return null
        val counts = inOrder.groupingBy { it }.eachCount()
        val top = counts.values.max()
        return inOrder.last { counts[it] == top }
    }
}

/** Speech pace: words over speaking minutes, the day's voice notes together. */
object SpeechPace {
    /** Notes shorter than this say too little about pace. */
    const val MIN_SECONDS = 10L

    fun wordsPerMinute(notes: List<Pair<String, Long>>): Float? {
        val usable = notes.filter { (_, ms) -> ms >= MIN_SECONDS * 1000 }
        val words = usable.sumOf { (text, _) -> text.split(Regex("\\s+")).count { w -> w.any(Char::isLetterOrDigit) } }
        val minutes = usable.sumOf { it.second } / 60_000.0
        if (words == 0 || minutes <= 0.0) return null
        return (words / minutes).toFloat()
    }
}

/** "What goes with your mood", counted on the phone. */
object MoodSignals {

    const val MONTH_MIN_SIDE = 5
    const val YEAR_MIN_SIDE = 10
    const val WORTH_WATCHING = 0.25
    const val LATE_UNLOCK_MIN = 9 * 60
    const val EARLY_UNLOCK_MIN = 7 * 60 + 30
    const val RAINY_MM = 5f

    /** Where a mood average sits on a track, 0 to 1. */
    fun position(average: Double): Float = ((average - 1.0) / 4.0).toFloat().coerceIn(0f, 1f)

    /** The mean mood of all days with a mood. */
    fun usual(moods: Map<LocalDate, Mood>): MoodAverage? = MoodAverage.of(moods.values)

    /** Two sides of one signal: the days with it and the days without. */
    data class Split(
        val name: String,
        val withLabel: String,
        val withoutLabel: String,
        val with: Set<LocalDate>,
        val without: Set<LocalDate>,
    )

    sealed interface Result {
        val split: Split

        data class Watching(override val split: Split, val with: MoodAverage, val without: MoodAverage) : Result {
            val gap: Double get() = abs(with.average - without.average)
        }

        data class LittleLink(override val split: Split, val days: Int) : Result

        /** [days] is the smaller side, for "3 of 5 d". */
        data class TooFew(override val split: Split, val days: Int, val needed: Int) : Result
    }

    /**
     * Sorts one split. Each side needs [minSide] days with a mood; then the two averages
     * differ by [WORTH_WATCHING] or more (Worth watching) or less (Little or no link).
     */
    fun judge(split: Split, moods: Map<LocalDate, Mood>, minSide: Int): Result {
        val with = MoodAverage.of(split.with.mapNotNull { moods[it] })
        val without = MoodAverage.of(split.without.mapNotNull { moods[it] })
        val withDays = with?.days ?: 0
        val withoutDays = without?.days ?: 0
        if (with == null || without == null || withDays < minSide || withoutDays < minSide) {
            return Result.TooFew(split, minOf(withDays, withoutDays), minSide)
        }
        return if (abs(with.average - without.average) >= WORTH_WATCHING - 1e-9) {
            Result.Watching(split, with, without)
        } else {
            Result.LittleLink(split, withDays)
        }
    }

    /** Seeing people and every other tracked topic: ticked days against the other days. */
    fun topicSplit(name: String, ticked: Set<LocalDate>, days: Collection<LocalDate>): Split =
        Split(name, "With", "Without", ticked.intersect(days.toSet()), days.toSet() - ticked)

    /** Late first unlock: after 9:00 against before 7:30. Days in between are left out. */
    fun unlockSplit(phone: Collection<PhoneDay>): Split = Split(
        "Late first unlock",
        "After 9:00",
        "Before 7:30",
        phone.filter { (it.firstUnlockMin ?: -1) > LATE_UNLOCK_MIN }.map { it.date }.toSet(),
        phone.filter { it.firstUnlockMin != null && it.firstUnlockMin < EARLY_UNLOCK_MIN }.map { it.date }.toSet(),
    )

    /** Rain: over 5 mm against dry (0 mm). Light rain is left out. */
    fun rainSplit(phone: Collection<PhoneDay>): Split = Split(
        "Rain",
        "Over 5 mm",
        "Dry",
        phone.filter { (it.rainMm ?: -1f) > RAINY_MM }.map { it.date }.toSet(),
        phone.filter { it.rainMm == 0f }.map { it.date }.toSet(),
    )

    /** The next day: for the strongest Worth watching item, the mood of the days after its days. */
    data class NextDay(val name: String, val usual: MoodAverage, val next: MoodAverage)

    fun nextDay(results: List<Result>, moods: Map<LocalDate, Mood>): NextDay? {
        val strongest = results.filterIsInstance<Result.Watching>().maxByOrNull { it.gap } ?: return null
        val usual = usual(moods) ?: return null
        val after = MoodAverage.of(strongest.split.with.mapNotNull { moods[it.plusDays(1)] }) ?: return null
        return NextDay(strongest.split.name, usual, after)
    }

    /** Words and voice: days of each label, and on how many days with both a label and a mood they matched. */
    data class FeltCounts(val counts: Map<Felt, Int>, val matched: Int, val comparable: Int)

    fun feltCounts(felt: Map<LocalDate, Felt>, moods: Map<LocalDate, Mood>): FeltCounts? {
        if (felt.isEmpty()) return null
        val both = felt.filterKeys { it in moods }
        return FeltCounts(
            counts = Felt.entries.associateWith { label -> felt.values.count { it == label } },
            matched = both.count { (date, label) -> FeltRules.matches(label, moods.getValue(date)) },
            comparable = both.size,
        )
    }
}
