package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * What is sent to the backend to have a recap written (layout 2), and how its answer
 * is read. Pure JSON in and out, so both directions can be unit-tested on a plain JVM.
 * The shape is documented in docs/JOURNAL_BACKEND.md.
 */
object RecapRequest {

    const val SCHEMA_VERSION = 2

    /**
     * Entries are cut to this many characters each before they are sent. A year is a
     * lot of text; the recap needs the gist of each day, not every word.
     */
    fun maxEntryChars(period: RecapPeriod): Int = when (period) {
        is RecapPeriod.Week -> 4000
        is RecapPeriod.Month -> 1500
        is RecapPeriod.Year -> 400
    }

    /**
     * @param entries every entry of the period.
     * @param days every day of the period that has anything at all: its mood, place and caption.
     * @param previous the numbers of the period before, or null if there was nothing then.
     * @param name what the letter should call the user; blank leaves it to the model.
     * @param body the period's movement, active calories and (when letters may use it)
     * cycle in numbers, counted on the phone; null when there is nothing of the body.
     * Days carry their own workouts, calories, steps and phase either way.
     * @param cycleInLetters whether the letter may be told the cycle at all.
     */
    fun build(
        period: RecapPeriod,
        entries: List<Entry>,
        days: List<DaySummary>,
        previous: PeriodStats?,
        name: String,
        body: BodySummary? = null,
        cycleInLetters: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault(),
        rows: RecapRowDays? = null,
        moods: Map<LocalDate, com.onedayonesecond.data.Mood> = emptyMap(),
    ): JSONObject {
        val limit = maxEntryChars(period)
        val request = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("period", period.noun)
            .put("key", period.key)
            .put("start", period.start.toString())
            .put("end", period.end.toString())
            .put("name", name.trim())
            .put("language", Locale.getDefault().toLanguageTag())
            .put(
                "entries",
                JSONArray(
                    entries.sortedWith(compareBy({ it.date }, { it.createdAt }, { it.id })).map { entry ->
                        JSONObject()
                            .put("date", entry.date.toString())
                            .put("weekday", weekday(entry.date))
                            .put("time", TIME.format(Instant.ofEpochMilli(entry.createdAt).atZone(zone)))
                            .put("type", entry.type.name)
                            .put("text", entry.text?.trim().orEmpty().take(limit))
                            .put("place", entry.placeName ?: JSONObject.NULL)
                    },
                ),
            )
            .put(
                "days",
                JSONArray(
                    days.sortedBy { it.date }.map { day ->
                        JSONObject()
                            .put("date", day.date.toString())
                            .put("weekday", weekday(day.date))
                            .put("mood", day.mood?.name ?: JSONObject.NULL)
                            .put("place", day.place ?: JSONObject.NULL)
                            .put("caption", day.caption)
                            .also { json -> putBody(json, day) }
                    },
                ),
            )
            .put("body", body?.let { body(it, cycleInLetters) }?.takeIf { it.length() > 1 } ?: JSONObject.NULL)
            .put("stats", stats(PeriodStats.of(days)))
            .put("previousStats", previous?.let(::stats) ?: JSONObject.NULL)
        // The rows the recap shows, so the model writes a summary for each, and the good and harder days.
        if (rows != null && !rows.isEmpty) request.put("rows", rows.toJson())
        if (moods.isNotEmpty()) {
            request.put(
                "moodDays",
                JSONObject()
                    .put("good", JSONArray(RecapExtrasRules.goodDays(moods).map { it.toString() }))
                    .put("harder", JSONArray(RecapExtrasRules.harderDays(moods).map { it.toString() })),
            )
        }
        return request
    }

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    /**
     * A day's movement, active calories, steps and phase, only the ones it has, so a day
     * without any looks exactly as it did before these existed. Never the period history.
     */
    private fun putBody(json: JSONObject, day: DaySummary) {
        if (day.moved.isNotEmpty()) {
            json.put(
                "workouts",
                JSONArray(
                    day.moved.map {
                        JSONObject()
                            .put("activity", it.name)
                            .put("minutes", it.minutes ?: JSONObject.NULL)
                            .put("source", if (it.source == MoveSource.HEALTH_CONNECT) "health_connect" else "writing")
                    },
                ),
            )
        }
        day.activeKcal?.let { json.put("activeKcal", it) }
        day.steps?.let { json.put("steps", it) }
        day.cycle?.let { json.put("phase", it.detail).put("cycleDay", it.cycleDay) }
    }

    /** The phone's numbers for "Your body". The letter may use only these. */
    fun body(body: BodySummary, cycleInLetters: Boolean): JSONObject {
        val usual = body.usual
        val json = JSONObject()
        usual?.let { json.put("usualMood", JSONObject().put("average", tenth(it.average)).put("mood", it.mood.name).put("days", it.days)) }
        if (body.movedDays > 0) {
            json.put(
                "moved",
                JSONObject()
                    .put("days", body.movedDays)
                    .put("fromHealthConnect", body.fromHealthConnect)
                    .put("onlyInWriting", body.onlyInWriting)
                    .put("healthConnectSince", body.healthConnectSince?.toString() ?: JSONObject.NULL),
            )
            json.put("movedVsOther", JSONArray(body.movedVsOther.map { group(it, usual) }))
            json.put(
                "activities",
                JSONArray(
                    body.activities.map {
                        JSONObject().put("activity", it.name).put("days", it.days)
                    },
                ),
            )
        }
        if (body.kcalGroups.isNotEmpty()) json.put("activeKcal", JSONArray(body.kcalGroups.map { group(it, usual) }))
        if (cycleInLetters && body.hasCycle) {
            json.put(
                "cycle",
                JSONObject()
                    .put("completeCycles", body.completeCycles)
                    .put(
                        "phases",
                        JSONArray(
                            body.phases.map { phase ->
                                JSONObject()
                                    .put("phase", phase.row.name)
                                    .put("days", phase.moodDays)
                                    .put("averageMood", phase.average?.let { tenth(it.average) } ?: JSONObject.NULL)
                                    .put("mood", phase.average?.mood?.name ?: JSONObject.NULL)
                                    .put("relative", relative(phase.average, usual) ?: JSONObject.NULL)
                                    .put("tooFew", phase.average == null)
                                    .put("movedDays", phase.movedDays)
                            },
                        ),
                    ),
            )
        }
        return json
    }

    private fun group(group: MoodGroup, usual: MoodAverage?): JSONObject = JSONObject()
        .put("label", group.label)
        .put("days", group.count)
        .put("averageMood", group.average?.let { tenth(it.average) } ?: JSONObject.NULL)
        .put("mood", group.average?.mood?.name ?: JSONObject.NULL)
        .put("relative", relative(group.average, usual) ?: JSONObject.NULL)
        .put("tooFew", group.average == null)

    private fun relative(average: MoodAverage?, usual: MoodAverage?): String? =
        if (average == null || usual == null) null else MoodWords.relative(average.average, usual.average)

    private fun tenth(value: Double): Double = Math.round(value * 10) / 10.0

    private fun stats(stats: PeriodStats): JSONObject = JSONObject()
        .put("daysKept", stats.daysKept)
        .put("daysWritten", stats.daysWritten)
        .put("words", stats.words)
        .put("averageMood", stats.averageMood ?: JSONObject.NULL)

    /** A recap as the backend sent it, before the phone adds its own numbers. */
    data class Draft(
        val title: String,
        val quote: String,
        val quoteDate: LocalDate?,
        val letter: RecapLetter,
        /** Every day the quote draws on; it may be a paraphrase of several. */
        val quoteDays: List<LocalDate> = emptyList(),
    )

    /**
     * Null when the answer has no title or no note: that is not a recap worth showing.
     * Numbers the backend may have sent are not trusted: only the words are taken,
     * and the people and topics as names with the model's own estimate of their count.
     */
    fun parse(reply: JSONObject): Draft? {
        val title = reply.optString("title").trim()
        val note = reply.optString("note").trim()
        if (title.isEmpty() || note.isEmpty()) return null
        val quote = reply.optJSONObject("quote")
        // The answer's dayByDay lines are {"date", "line"}; the letter keeps them as {"date", "text"}.
        val stored = JSONObject(reply.toString()).apply {
            val lines = optJSONArray("dayByDay") ?: JSONArray()
            put(
                "dayByDay",
                JSONArray((0 until lines.length()).mapNotNull { lines.optJSONObject(it) }.map { line ->
                    JSONObject().put("date", line.optString("date")).put("text", line.optString("line"))
                }),
            )
            remove("stats")
            remove("previousStats")
            remove("places")
        }
        return Draft(
            title = title,
            quote = quote?.optString("text")?.trim().orEmpty(),
            quoteDate = runCatching { LocalDate.parse(quote?.optString("date")) }.getOrNull(),
            letter = RecapLetter.decode(stored.toString()),
            quoteDays = quote?.optJSONArray("days")?.let { days ->
                (0 until days.length()).mapNotNull { runCatching { LocalDate.parse(days.optString(it)) }.getOrNull() }
            }.orEmpty(),
        )
    }
}
