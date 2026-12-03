package com.onedayonesecond.journal

import com.onedayonesecond.ai.AiException
import com.onedayonesecond.ai.AiNotConfiguredException
import com.onedayonesecond.ai.AiSignInNeededException
import com.onedayonesecond.ai.JournalAi
import com.onedayonesecond.data.ClipRepository
import com.onedayonesecond.data.DayMeta
import com.onedayonesecond.data.JournalPrefs
import com.onedayonesecond.data.JournalRepository
import com.onedayonesecond.data.Recap
import com.onedayonesecond.data.RecapFailure
import com.onedayonesecond.data.RecapFailureReason
import com.onedayonesecond.health.HealthSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.io.IOException
import java.time.LocalDate

/** Gathers a period's days, has the recap written, checks it and stores it. */
class RecapGenerator(
    private val clips: ClipRepository,
    private val journal: JournalRepository,
    private val ai: JournalAi,
    private val prefs: JournalPrefs,
    /** Movement, active calories and the cycle. Null leaves recaps as they were before these existed. */
    private val bodySource: BodySource? = null,
    /** Reads Health Connect first, when it may be read with the app closed. */
    private val healthSync: HealthSync? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {

    sealed interface Outcome {
        data object Written : Outcome

        /** Fewer than [RecapRules.MIN_DAYS_WITH_ENTRIES] days were written on. */
        data class NotEnough(val daysWithEntries: Int) : Outcome
        data object Offline : Outcome
        data object NotSetUp : Outcome
        data class Failed(val message: String) : Outcome
    }

    private val _writing = MutableStateFlow<Set<String>>(emptySet())

    /** Keys of the recaps being written right now, for the "still writing" state. */
    val writing: StateFlow<Set<String>> = _writing.asStateFlow()

    private val _rewriteFailures = MutableStateFlow<Map<String, Outcome>>(emptyMap())

    /**
     * Recaps that already existed, were asked to be written again, and could not be.
     * The old recap stays; the page says why and offers to try again. Cleared when the
     * next attempt starts. Kept for as long as the app runs.
     */
    val rewriteFailures: StateFlow<Map<String, Outcome>> = _rewriteFailures.asStateFlow()

    val isConfigured: Boolean get() = ai.isConfigured

    private fun dates(start: LocalDate, end: LocalDate): List<LocalDate> =
        generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()

    /** The activities named in each day's tags from [start] to [end]: the writing side of Moving. */
    private suspend fun writing(start: LocalDate, end: LocalDate): Map<LocalDate, List<String>> =
        PatternsCalculator.activitiesByDay(
            PatternsCalculator.validDayTags(journal.entriesBetween(start, end), journal.tagsBetween(start, end)),
        )

    /** Every day from [start] to [end] that has a clip, a mood, a place or an entry. */
    suspend fun summaries(start: LocalDate, end: LocalDate): List<DaySummary> = summaries(start, end, null, emptyMap())

    private suspend fun summaries(
        start: LocalDate,
        end: LocalDate,
        body: BodyData?,
        writing: Map<LocalDate, List<String>>,
    ): List<DaySummary> {
        val clipsByDay = clips.clipsBetween(start, end).associateBy { it.date }
        val metaByDay = journal.metaBetween(start, end).associateBy { it.date }
        val entriesByDay = journal.entriesBetween(start, end).groupBy { it.date }
        val today = LocalDate.now()
        val moved = body?.moved(dates(start, end), writing).orEmpty()
        val cycle = if (body?.switches?.cycleInLetters == true) body.cycleInfo(dates(start, end), today) else emptyMap()
        return (clipsByDay.keys + metaByDay.keys + entriesByDay.keys).sorted().map { date ->
            val entries = entriesByDay[date].orEmpty()
            DaySummary(
                date = date,
                hasClip = date in clipsByDay,
                caption = clipsByDay[date]?.caption.orEmpty(),
                mood = metaByDay[date]?.mood,
                place = metaByDay[date]?.placeName,
                texts = entries.mapNotNull { it.text?.trim()?.ifEmpty { null } },
                entryCount = entries.size,
                moved = moved[date]?.activities.orEmpty(),
                activeKcal = body?.health?.get(date)?.activeKcal,
                steps = body?.health?.get(date)?.steps,
                cycle = cycle[date],
            )
        }
    }

    /**
     * Writes [period]'s recap, in place of the one already there if there is one (which
     * is kept for Undo). Safe to call again: a second call while one is running for the
     * same period returns straight away. A recap that already exists is replaced only
     * when it is written successfully; until then, and if it fails, the old one stays.
     */
    suspend fun generate(period: RecapPeriod): Outcome {
        val key = period.key
        var claimed = false
        _writing.update { if (key in it) it else (it + key).also { claimed = true } }
        if (!claimed) return Outcome.Written
        _rewriteFailures.update { it - key }

        return try {
            val existed = journal.recap(key) != null
            val outcome = write(period)
            if (existed) {
                if (outcome != Outcome.Written) _rewriteFailures.update { it + (key to outcome) }
            } else {
                prefs.setRecapFailure(
                    key,
                    when (outcome) {
                        Outcome.Offline -> RecapFailure(RecapFailureReason.OFFLINE, now())
                        Outcome.NotSetUp -> RecapFailure(RecapFailureReason.NOT_SET_UP, now())
                        is Outcome.Failed -> RecapFailure(RecapFailureReason.FAILED, now())
                        else -> null
                    },
                )
            }
            outcome
        } finally {
            _writing.update { it - key }
        }
    }

    /** Hides the reason a rewrite failed, once it has been read or the user moved on. */
    fun dismissRewriteFailure(key: String) {
        _rewriteFailures.update { it - key }
    }

    private suspend fun write(period: RecapPeriod): Outcome {
        val entries = journal.entriesBetween(period.start, period.end)
        val metas = journal.metaBetween(period.start, period.end)
        // Best effort: if Health Connect may be read with the app closed, today's workout
        // is in. Otherwise the totals from the last time the app was open are used.
        healthSync?.sync(foreground = false)
        val today = LocalDate.now()
        val bodyData = bodySource?.load(period.start, period.end, today)
        val writing = writing(period.start, period.end)
        val days = summaries(period.start, period.end, bodyData, writing)
        val written = days.count { it.entryCount > 0 }
        if (!RecapRules.hasEnough(written)) return Outcome.NotEnough(written)
        if (!ai.isConfigured) return Outcome.NotSetUp

        val before = period.previous()
        val previousDays = summaries(before.start, before.end)
        val previousStats = previousDays.takeIf { it.isNotEmpty() }?.let(PeriodStats::of)
        val moods = metas.mapNotNull { meta -> meta.mood?.let { meta.date to it } }.toMap()
        val body = bodyData?.summary(dates(period.start, period.end), moods, writing, today)?.takeIf { !it.isEmpty }
        val cycleInLetters = bodyData?.switches?.cycleInLetters == true
        val (rows, facts) = rowsAndFacts(period, today, entries, metas, body, cycleInLetters)
        val request = RecapRequest.build(
            period = period,
            entries = entries,
            days = days,
            previous = previousStats,
            name = prefs.name.first(),
            body = body,
            cycleInLetters = cycleInLetters,
            rows = rows,
            moods = moods,
        )

        val draft = try {
            RecapRequest.parse(ai.writeRecap(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiNotConfiguredException) {
            return Outcome.NotSetUp
        } catch (e: AiSignInNeededException) {
            return Outcome.Failed(e.message ?: "Confirm your Google account first.")
        } catch (e: IOException) {
            return Outcome.Offline
        } catch (e: AiException) {
            return Outcome.Failed(e.message ?: "The letter could not be written.")
        } ?: return Outcome.Failed("The letter came back empty.")

        // The quote may paraphrase or combine the user's lines; only its days are checked.
        // Without one worth showing, a sentence is taken from the entries directly.
        val quote = JournalMath.writtenQuote(draft.quote, draft.quoteDate, draft.quoteDays, days)
            ?: JournalMath.fallbackQuote(days)?.let { (text, date) -> JournalMath.RecapQuote(text, date, listOf(date)) }
        val letter = withNumbers(draft.letter, period, days, previousStats, earliest())
            .copy(
                quoteDays = quote?.days.orEmpty(),
                // Only summaries of rows the recap shows, and only bullets the phone counts the same way.
                itemSummaries = RecapExtrasRules.checkSummaries(draft.letter.itemSummaries, rows),
                moodDrivers = RecapExtrasRules.check(draft.letter.moodDrivers, moods, facts),
            )
        journal.replaceRecap(
            Recap(
                key = period.key,
                title = draft.title,
                quote = quote?.text.orEmpty(),
                quoteDate = quote?.date ?: period.end,
                json = letter.encode(),
                createdAt = now(),
                schemaVersion = Recap.LAYOUT_V2,
                sourceHash = RecapSource.hash(
                    entries,
                    metas.associate { it.date to it.mood },
                    bodyData?.cycle?.flows?.let { RecapSource.periodsOf(it, period.start, period.end) }.orEmpty(),
                ),
                entryCount = entries.size,
            ),
        )
        return Outcome.Written
    }

    /**
     * The rows the recap shows (topics, activities, people, each with its days) and what
     * each day had, for checking the good and harder days. Counted the way Recap counts.
     */
    private suspend fun rowsAndFacts(
        period: RecapPeriod,
        today: LocalDate,
        entries: List<com.onedayonesecond.data.Entry>,
        metas: List<com.onedayonesecond.data.DayMeta>,
        body: BodySummary?,
        cycleInLetters: Boolean,
    ): Pair<RecapRowDays, Map<LocalDate, DayFacts>> {
        val patterns = PatternsCalculator().calculate(
            period,
            maxOf(today, period.end.plusDays(1)),
            PatternsCalculator.Input(
                entries = entries,
                moods = metas.mapNotNull { m -> m.mood?.let { m.date to it } }.toMap(),
                places = emptyMap(),
                tags = journal.tagsBetween(period.start, period.end),
            ),
            includePeople = prefs.showPeopleInPatterns.first(),
        )
        val rows = RecapRowDays(
            topics = patterns?.topics.orEmpty().map { it.name to it.days },
            activities = body?.activities.orEmpty().map { it.name to it.dates },
            people = patterns?.people.orEmpty().map { it.name to it.days },
        )
        val facts = dates(period.start, period.end).associateWith { date ->
            val info = if (cycleInLetters) body?.cycle?.get(date) else null
            DayFacts(
                topics = rows.topics.filter { date in it.second }.map { it.first.lowercase() }.toSet(),
                people = rows.people.filter { date in it.second }.map { it.first.lowercase() }.toSet(),
                activities = rows.activities.filter { date in it.second }.map { it.first.lowercase() }.toSet(),
                moved = body?.moved?.containsKey(date) == true,
                phases = info?.let { setOfNotNull(it.phase.name.lowercase(), "fertile".takeIf { _ -> it.fertile }) }.orEmpty(),
            )
        }
        return rows to facts
    }

    /** The first day anything was kept or written, to tell a first week from a gap. */
    private suspend fun earliest(): LocalDate? =
        listOfNotNull(journal.earliestEntryDate(), clips.earliestDate()).minOrNull()

    companion object {

        /**
         * Puts the phone's own numbers into a letter the model wrote: the stats of this
         * period and the one before, and days per place for a year.
         */
        fun withNumbers(
            letter: RecapLetter,
            period: RecapPeriod,
            days: List<DaySummary>,
            previousStats: PeriodStats?,
            earliest: LocalDate?,
        ): RecapLetter = letter.copy(
            places = if (period is RecapPeriod.Year) JournalMath.daysPerCity(days.map { it.place }) else emptyList(),
            stats = PeriodStats.of(days),
            previousStats = previousStats,
            hadEarlier = earliest != null && earliest.isBefore(period.start),
        )
    }
}
