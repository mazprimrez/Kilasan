package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * What the model writes for a recap's rows and its good and harder days, and the
 * phone's checks on it. Written once with the recap and stored in [RecapLetter]; never
 * written again when the recap is opened. Pure Kotlin, unit-tested on a plain JVM.
 */

/** One or two sentences on what a topic, activity or person was about in the period. */
data class ItemSummary(val kind: String, val name: String, val text: String) {
    companion object {
        const val KIND_TOPIC = "topic"
        const val KIND_ACTIVITY = "activity"
        const val KIND_PERSON = "person"
    }
}

/**
 * One thing that showed up on many good (or harder) days. [kind] says what it rests on,
 * so the phone can count it again: a topic, person or activity by its row's [name],
 * "moved" for any movement, "phase" for a cycle phase.
 */
data class DriverBullet(val text: String, val kind: String, val name: String, val count: Int) {
    companion object {
        const val KIND_TOPIC = "topic"
        const val KIND_PERSON = "person"
        const val KIND_ACTIVITY = "activity"
        const val KIND_MOVED = "moved"
        const val KIND_PHASE = "phase"
    }
}

/** "What your good days had" and "What your harder days had", with how many days each side counts. */
data class MoodDrivers(
    val good: List<DriverBullet> = emptyList(),
    val harder: List<DriverBullet> = emptyList(),
    val goodDays: Int = 0,
    val harderDays: Int = 0,
) {
    fun encode(): JSONObject = JSONObject()
        .put("good", bullets(good))
        .put("harder", bullets(harder))
        .put("goodDays", goodDays)
        .put("harderDays", harderDays)

    companion object {
        private fun bullets(list: List<DriverBullet>) = JSONArray(
            list.map { JSONObject().put("text", it.text).put("kind", it.kind).put("name", it.name).put("count", it.count) },
        )

        fun decode(json: JSONObject?): MoodDrivers? {
            json ?: return null
            fun side(key: String): List<DriverBullet> {
                val array = json.optJSONArray(key) ?: return emptyList()
                return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { o ->
                    val text = o.optString("text").trim()
                    if (text.isEmpty()) null else DriverBullet(text, o.optString("kind").trim(), o.optString("name").trim(), o.optInt("count"))
                }
            }
            return MoodDrivers(side("good"), side("harder"), json.optInt("goodDays"), json.optInt("harderDays"))
        }
    }
}

/** The days each row came up on, sent with the recap request so the model summarises exactly the rows shown. */
data class RecapRowDays(
    val topics: List<Pair<String, List<LocalDate>>> = emptyList(),
    val activities: List<Pair<String, List<LocalDate>>> = emptyList(),
    val people: List<Pair<String, List<LocalDate>>> = emptyList(),
) {
    val isEmpty: Boolean get() = topics.isEmpty() && activities.isEmpty() && people.isEmpty()

    fun names(kind: String): Set<String> = when (kind) {
        ItemSummary.KIND_TOPIC -> topics
        ItemSummary.KIND_ACTIVITY -> activities
        ItemSummary.KIND_PERSON -> people
        else -> emptyList()
    }.map { it.first }.toSet()

    fun toJson(): JSONObject {
        fun list(rows: List<Pair<String, List<LocalDate>>>) =
            JSONArray(rows.map { (name, days) -> JSONObject().put("name", name).put("days", JSONArray(days.map { it.toString() })) })
        return JSONObject().put("topics", list(topics)).put("activities", list(activities)).put("people", list(people))
    }
}

/** What one day had, for counting a bullet again. Names are lower case. */
data class DayFacts(
    val topics: Set<String> = emptySet(),
    val people: Set<String> = emptySet(),
    val activities: Set<String> = emptySet(),
    val moved: Boolean = false,
    /** "period", "follicular", "fertile" or "luteal"; fertile days are also follicular. */
    val phases: Set<String> = emptySet(),
)

object RecapExtrasRules {

    const val MAX_SUMMARY = 200
    const val MAX_BULLETS = 3

    /** Fewer days than this on a side and the side says "Not enough … to compare yet". */
    const val MIN_SIDE_DAYS = 2

    /** Wording that claims a cause. Same-day things don't prove one; the footer says so once. */
    private val BANNED = Regex(
        "\\b(because|caused?|causes|causing|made you|lifted|boost(ed|s)?|led to|thanks to|helped)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun goodDays(moods: Map<LocalDate, Mood>): List<LocalDate> =
        moods.filterValues { it == Mood.GOOD || it == Mood.GREAT }.keys.sorted()

    fun harderDays(moods: Map<LocalDate, Mood>): List<LocalDate> =
        moods.filterValues { it == Mood.BAD || it == Mood.ROUGH }.keys.sorted()

    /** A bullet must hold on at least half of the side's days, and never on fewer than 2. */
    fun threshold(sideDays: Int): Int = maxOf(MIN_SIDE_DAYS, (sideDays + 1) / 2)

    fun isCausal(text: String): Boolean = BANNED.containsMatchIn(text)

    /** The days of [side] a bullet holds on, counted on the phone. Null when it rests on nothing the phone knows. */
    fun recount(bullet: DriverBullet, side: List<LocalDate>, facts: Map<LocalDate, DayFacts>): Int? {
        val name = bullet.name.trim().lowercase()
        val holds: (DayFacts) -> Boolean = when (bullet.kind) {
            DriverBullet.KIND_TOPIC -> { f -> name in f.topics }
            DriverBullet.KIND_PERSON -> { f -> name in f.people }
            DriverBullet.KIND_ACTIVITY -> { f -> name in f.activities }
            DriverBullet.KIND_MOVED -> { f -> f.moved }
            DriverBullet.KIND_PHASE -> { f -> name in f.phases }
            else -> return null
        }
        if (bullet.kind != DriverBullet.KIND_MOVED && name.isEmpty()) return null
        return side.count { facts[it]?.let(holds) == true }
    }

    /**
     * Keeps the bullets that are true on the phone's own count: a kind it can count, the
     * same number as the model gave, at least [threshold] days, no causal wording, and
     * no other number in the text than the count and the side's days. At most [MAX_BULLETS].
     */
    fun checkSide(bullets: List<DriverBullet>, side: List<LocalDate>, facts: Map<LocalDate, DayFacts>): List<DriverBullet> {
        if (side.size < MIN_SIDE_DAYS) return emptyList()
        val need = threshold(side.size)
        return bullets.filter { b ->
            val counted = recount(b, side, facts) ?: return@filter false
            counted == b.count && counted >= need && !isCausal(b.text) && numbersFit(b.text, counted, side.size)
        }.distinctBy { it.kind to it.name.lowercase() }.take(MAX_BULLETS)
    }

    fun check(raw: MoodDrivers?, moods: Map<LocalDate, Mood>, facts: Map<LocalDate, DayFacts>): MoodDrivers {
        val good = goodDays(moods)
        val harder = harderDays(moods)
        return MoodDrivers(
            good = checkSide(raw?.good.orEmpty(), good, facts),
            harder = checkSide(raw?.harder.orEmpty(), harder, facts),
            goodDays = good.size,
            harderDays = harder.size,
        )
    }

    private fun numbersFit(text: String, count: Int, days: Int): Boolean =
        Regex("\\b\\d+\\b").findAll(text).all { it.value.toIntOrNull() in setOf(count, days) }

    /** Summaries whose row is shown, one per row, not too long, without causal wording about moods. */
    fun checkSummaries(items: List<ItemSummary>, rows: RecapRowDays): List<ItemSummary> =
        items.filter { it.text.isNotBlank() && it.text.length <= MAX_SUMMARY && it.name in rows.names(it.kind) }
            .distinctBy { it.kind to it.name }

    fun decodeSummaries(array: JSONArray?): List<ItemSummary> {
        array ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { o ->
            val text = o.optString("text").trim()
            val name = o.optString("name").trim()
            if (text.isEmpty() || name.isEmpty()) null else ItemSummary(o.optString("kind").trim(), name, text)
        }
    }

    fun encodeSummaries(items: List<ItemSummary>) =
        JSONArray(items.map { JSONObject().put("kind", it.kind).put("name", it.name).put("text", it.text) })
}
