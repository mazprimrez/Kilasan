package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import java.time.DayOfWeek
import java.time.LocalDate

/** One day as the recaps and pictures see it. */
data class DaySummary(
    val date: LocalDate,
    val hasClip: Boolean = false,
    val caption: String = "",
    val mood: Mood? = null,
    val place: String? = null,
    /** The words of the day's entries, oldest first. Empty text is left out. */
    val texts: List<String> = emptyList(),
    /** How many entries of any kind the day has, including photos with no words. */
    val entryCount: Int = 0,
    /** The activities of the day (Health Connect first, the writing as the fallback). */
    val moved: List<Activity> = emptyList(),
    val activeKcal: Int? = null,
    val steps: Int? = null,
    /** Where the day sits in the cycle, only when letters may use the cycle. */
    val cycle: CycleDayInfo? = null,
)

/** The numbers a recap compares with the period before. */
data class PeriodStats(
    val daysKept: Int,
    val daysWritten: Int,
    val words: Int,
    /** Mean of [Mood.score] over the days that have a mood, or null if none do. */
    val averageMood: Double?,
) {
    companion object {
        fun of(days: Collection<DaySummary>): PeriodStats {
            val moods = days.mapNotNull { it.mood?.score }
            return PeriodStats(
                daysKept = days.count { it.hasClip },
                daysWritten = days.count { it.entryCount > 0 },
                words = days.sumOf { day -> day.texts.sumOf(::countWords) },
                averageMood = if (moods.isEmpty()) null else moods.average(),
            )
        }

        fun countWords(text: String): Int = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    }
}

/** Pure helpers shared by the recap screens and the year-in-pixels picture. */
object JournalMath {

    /**
     * The city part of a place such as "Kemang, Jakarta Selatan": what follows the last
     * comma. Days are counted per city, not per neighbourhood.
     */
    fun city(place: String): String = place.substringAfterLast(',').trim().ifEmpty { place.trim() }

    /** Days spent in each city, most days first, ties in alphabetical order. */
    fun daysPerCity(places: Collection<String?>): List<PlaceDays> =
        places.filterNotNull().filter { it.isNotBlank() }
            .groupingBy(::city).eachCount()
            .map { PlaceDays(it.key, it.value) }
            .sortedWith(compareByDescending<PlaceDays> { it.days }.thenBy { it.name })

    /** How many days have each mood, for the legend. Moods nobody chose count as zero. */
    fun moodCounts(moods: Collection<Mood?>): Map<Mood, Int> =
        Mood.entries.associateWith { mood -> moods.count { it == mood } }

    /** A recap's quote: the words, the day they draw on most, and every day they draw on. */
    data class RecapQuote(val text: String, val date: LocalDate, val days: List<LocalDate>)

    /**
     * The model's quote, tidied, with only real days kept. The quote is the user's voice
     * but not necessarily their exact words: a paraphrase, or a few of their lines put
     * together. The backend already tidies it; this is the second guard.
     *
     * Days that are not days with entries are dropped. The main day is the claimed one if
     * it is real, else the last real day it draws on, else the last day with entries.
     *
     * @return null when there is no quote worth showing (missing, or too short).
     */
    fun writtenQuote(
        quote: String,
        claimedDate: LocalDate?,
        claimedDays: Collection<LocalDate>,
        days: Collection<DaySummary>,
    ): RecapQuote? {
        var text = squash(quote.trim().trim('"', '“', '”', '\'', '‘', '’'))
        if (text.length < MIN_QUOTE_LENGTH) return null
        if (text.length > MAX_WRITTEN_QUOTE_LENGTH) {
            val cut = text.take(MAX_WRITTEN_QUOTE_LENGTH)
            text = (if (' ' in cut) cut.substringBeforeLast(' ') else cut).trimEnd(' ', ',', ';', ':') + "…"
        }
        val written = days.filter { it.entryCount > 0 }.map { it.date }.toSet()
        val real = (claimedDays + listOfNotNull(claimedDate)).filter { it in written }.distinct().sorted()
        val date = claimedDate?.takeIf { it in written } ?: real.lastOrNull() ?: written.maxOrNull() ?: return null
        return RecapQuote(text, date, real.ifEmpty { listOf(date) })
    }

    /**
     * A quote to fall back on when the model sent none worth showing: the first
     * sentence of reasonable length from the longest entry.
     */
    fun fallbackQuote(days: Collection<DaySummary>): Pair<String, LocalDate>? {
        val candidates = days.flatMap { day -> day.texts.map { squash(it) to day.date } }
            .sortedByDescending { it.first.length }
        for ((text, date) in candidates) {
            val sentence = text.split(Regex("(?<=[.!?…])\\s+"))
                .map { it.trim() }
                .firstOrNull { it.length in MIN_QUOTE_LENGTH..MAX_QUOTE_LENGTH }
            if (sentence != null) return sentence to date
        }
        val (text, date) = candidates.firstOrNull { it.first.length >= MIN_QUOTE_LENGTH } ?: return null
        return text.take(MAX_QUOTE_LENGTH).trimEnd() to date
    }

    /**
     * The average mood of each weekday over a month or a year: the average of that
     * weekday's moods, rounded the way "Since last …" rounds. Null for a weekday without
     * any mood.
     */
    fun moodByWeekday(moods: Map<LocalDate, Mood>): Map<DayOfWeek, Mood?> =
        DayOfWeek.entries.associateWith { weekday ->
            val scores = moods.filterKeys { it.dayOfWeek == weekday }.values.map { it.score }
            if (scores.isEmpty()) null else SinceLast.moodOf(scores.average())
        }

    private fun squash(text: String): String = text.trim().replace(Regex("\\s+"), " ")

    private const val MIN_QUOTE_LENGTH = 8
    private const val MAX_QUOTE_LENGTH = 160
    private const val MAX_WRITTEN_QUOTE_LENGTH = 280
}

/** Turns what the phone's geocoder knows about a spot into a short name such as "Kemang, Jakarta Selatan". */
object PlaceNames {

    /**
     * @param neighbourhood the smallest named area (sub-locality), if known.
     * @param district the next one up (locality), used when there is no neighbourhood.
     * @param city the city or regency (sub-admin area), falling back to [region].
     */
    fun short(neighbourhood: String?, district: String?, city: String?, region: String?): String? {
        val small = tidy(neighbourhood) ?: tidy(district)
        val large = tidy(city) ?: tidy(district)?.takeIf { it != small } ?: tidy(region)
        return listOfNotNull(small, large?.takeIf { !it.equals(small, ignoreCase = true) })
            .joinToString(", ")
            .ifEmpty { null }
    }

    /** Geocoders in Indonesia prefix administrative levels ("Kota Jakarta Selatan"); people do not. */
    private fun tidy(name: String?): String? =
        name?.trim()
            ?.replace(Regex("^(Kota|Kabupaten|Kecamatan|Kelurahan|Daerah Khusus Ibukota)\\s+", RegexOption.IGNORE_CASE), "")
            ?.ifEmpty { null }
}

/** One cell of the year-in-pixels grid. */
enum class PixelKind {
    /** A day with a mood: filled with the mood's colour. */
    MOOD,

    /** A day that has happened but has no mood: an empty outline. */
    EMPTY,

    /** A day still to come: drawn faintly. */
    FUTURE,

    /** Not a day at all, such as 30 February: nothing is drawn. */
    ABSENT,
}

data class Pixel(val kind: PixelKind, val mood: Mood? = null)

/**
 * The year-in-pixels grid: one column per month, one row per day of the month. Shared
 * by the screen and the picture that is saved to the gallery, so they cannot disagree.
 */
object Pixels {
    const val MONTHS = 12
    const val DAYS = 31

    /** @param month 1 to 12. @param day 1 to 31. */
    fun at(year: Int, month: Int, day: Int, moods: Map<LocalDate, Mood>, today: LocalDate): Pixel {
        if (day > java.time.YearMonth.of(year, month).lengthOfMonth()) return Pixel(PixelKind.ABSENT)
        val date = LocalDate.of(year, month, day)
        val mood = moods[date]
        return when {
            mood != null -> Pixel(PixelKind.MOOD, mood)
            date.isAfter(today) -> Pixel(PixelKind.FUTURE)
            else -> Pixel(PixelKind.EMPTY)
        }
    }
}
