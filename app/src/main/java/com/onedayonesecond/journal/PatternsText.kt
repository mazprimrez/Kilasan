package com.onedayonesecond.journal

import com.onedayonesecond.data.Mood
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/**
 * How the Recap screen writes its dates. One place, so the navigator, the counted line and the
 * comparisons always agree: "9–15 November 2026", "1–16 November 2026",
 * "January–16 November 2026".
 */
object PatternsLabels {

    private val locale: Locale get() = Locale.getDefault()

    private fun month(date: LocalDate, style: TextStyle = TextStyle.FULL) = date.month.getDisplayName(style, locale)

    /** The period navigator: "16–22 November 2026", "26 October–1 November 2026", "January–24 November 2026". */
    fun range(period: RecapPeriod, span: DateSpan): String = when (period) {
        is RecapPeriod.Year ->
            if (span.end == period.end) {
                "${month(span.start)}–${month(span.end)} ${span.end.year}"
            } else {
                "${month(span.start)}–${span.end.dayOfMonth} ${month(span.end)} ${span.end.year}"
            }
        else -> {
            val (start, end) = span.start to span.end
            when {
                start.year != end.year -> "${day(start)} ${start.year}–${day(end)} ${end.year}"
                start.month != end.month -> "${day(start)}–${day(end)} ${end.year}"
                else -> "${start.dayOfMonth}–${day(end)} ${end.year}"
            }
        }
    }

    /** The start of the counted line: "From 16 to 22 November", "From 1 January to 24 November". */
    fun from(span: DateSpan): String {
        val (start, end) = span.start to span.end
        return when {
            start == end -> "On ${day(start)}"
            start.month == end.month && start.year == end.year -> "From ${start.dayOfMonth} to ${day(end)}"
            start.year == end.year -> "From ${day(start)} to ${day(end)}"
            else -> "From ${day(start)} ${start.year} to ${day(end)} ${end.year}"
        }
    }

    /** What a comparison is against, short: "9–15 Nov", "1–24 Oct", "Jan–24 Nov 2025". */
    fun short(period: RecapPeriod, span: DateSpan): String {
        val (start, end) = span.start to span.end
        fun d(date: LocalDate) = "${date.dayOfMonth} ${month(date, TextStyle.SHORT)}"
        return when {
            period is RecapPeriod.Year && span.length >= 365 -> start.year.toString()
            period is RecapPeriod.Year -> "${month(start, TextStyle.SHORT)}–${d(end)} ${end.year}"
            start == end -> d(start)
            start.month == end.month -> "${start.dayOfMonth}–${d(end)}"
            else -> "${d(start)}–${d(end)}"
        }
    }

    /** "You, Saturday 14 November". */
    fun quoteSource(date: LocalDate, days: List<LocalDate> = emptyList(), period: RecapPeriod? = null): String =
        if (period != null && days.distinct().size > 1) {
            RecapLabels.quoteSource(period, date, days)
        } else {
            "You, ${date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${day(date)}"
        }

    /** "The week in short", "November so far, in short", "The year so far, in short", "2025, in short". */
    fun inShort(period: RecapPeriod, span: DateSpan): String {
        val whole = span.end == period.end
        return when (period) {
            is RecapPeriod.Week -> "The week in short"
            is RecapPeriod.Month -> if (whole) "${month(period.start)}, in short" else "${month(period.start)} so far, in short"
            is RecapPeriod.Year -> if (whole) "${period.year}, in short" else "The year so far, in short"
        }
    }

    /** What a footer link or the empty state's button calls a period: "November’s", "last week’s", "2025’s". */
    fun possessive(period: RecapPeriod, today: LocalDate): String = when (period) {
        is RecapPeriod.Week -> if (RecapPeriod.weekOf(today) == period.next()) "last week’s" else "${range(period, DateSpan(period.start, period.end))}’s"
        is RecapPeriod.Month -> "${month(period.start)}’s"
        is RecapPeriod.Year -> "${period.year}’s"
    }

    fun weekday(day: DayOfWeek, style: TextStyle = TextStyle.FULL): String = day.getDisplayName(style, locale)

    fun monthName(month: Int, style: TextStyle = TextStyle.FULL): String = Month.of(month).getDisplayName(style, locale)

    /** "14 November". */
    fun day(date: LocalDate): String = "${date.dayOfMonth} ${month(date)}"
}

/**
 * Every sentence and heading the Recap screen counts, chosen from templates by the numbers.
 * The model writes none of them. A heading states the finding; it is only as strong as
 * the numbers: moods are always averages, and nothing claims that one thing caused
 * another. Wording follows the Recap boards of the Kilasan design canvas.
 */
object PatternsWords {

    const val NOT_PROOF = "Showing up on the same day isn't proof that one caused the other."

    /** The one footer at the end of a recap. */
    fun footer(period: RecapPeriod): String {
        val main = "Counted on your phone from your entries and Health Connect. Things that happen on the same day " +
            "don't prove one caused the other. A reflection, not therapy."
        return if (period is RecapPeriod.Week) "$main A week is short: these are single days, not habits." else main
    }

    fun mood(mood: Mood): String = mood.label.lowercase()

    fun days(n: Int): String = if (n == 1) "1 day" else "$n days"

    private fun entries(n: Int): String = if (n == 1) "1 entry" else "$n entries"

    /** "Work", "Work and Family", "Work, Family and Gym". */
    fun names(names: List<String>): String = when (names.size) {
        0 -> ""
        1 -> names[0]
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }

    /** A name inside a sentence: "reading", but "Tech Cantik" and "GBK" keep their capitals. */
    fun inline(name: String): String {
        val words = name.split(" ")
        val plain = words.all { w -> w.drop(1).all { !it.isUpperCase() } } && words.drop(1).all { w -> w.firstOrNull()?.isLowerCase() != false }
        return if (plain) name.replaceFirstChar { it.lowercase() } else name
    }

    private fun weekday(date: LocalDate) = PatternsLabels.weekday(date.dayOfWeek)

    /** The 1–2 sentences that open the screen. */
    fun summary(p: Patterns): String {
        val top = PatternsCalculator.tiedTop(p.topics) { it.count }
        val first = when {
            top.size == 1 && p.daysWithEntries > 0 ->
                "${top[0].name} came up most, on ${top[0].count} of your ${days(p.daysWithEntries)} with entries."
            top.size > 1 -> "${names(top.take(3).map { it.name })} came up most, on ${days(top[0].count)} each."
            p.daysWithEntries > 0 -> "You wrote on ${days(p.daysWithEntries)}."
            else -> "Nothing written yet."
        }
        val second = p.usualMood?.let { " Your average mood was ${mood(it.mood)}." }.orEmpty()
        return first + second
    }

    /** "From 16 to 22 November: 6 days with entries, 14 entries. Counted on your phone." */
    fun counted(p: Patterns): String =
        "${PatternsLabels.from(p.span)}: ${days(p.daysWithEntries)} with entries, ${entries(p.entryCount)}. Counted on your phone."

    private fun monthName(period: RecapPeriod) = PatternsLabels.monthName(period.start.monthValue)

    /** What the recap is called in a sentence: "this week's recap", "Your November recap", "Your 2026 recap". */
    private fun recapName(period: RecapPeriod): String = when (period) {
        is RecapPeriod.Week -> "Your recap for this week"
        is RecapPeriod.Month -> "Your ${monthName(period)} recap"
        is RecapPeriod.Year -> "Your ${period.year} recap"
    }

    /** "Your November recap arrives on 1 December", "Your recap for this week arrives on Monday". */
    fun arrives(period: RecapPeriod): String {
        val day = RecapRules.arrives(period)
        val on = if (period is RecapPeriod.Week) PatternsLabels.weekday(day.dayOfWeek) else PatternsLabels.day(day)
        return "${recapName(period)} arrives on $on"
    }

    /** The line under [arrives]. */
    fun arrivesLine(period: RecapPeriod): String {
        val brings = when (period) {
            is RecapPeriod.Week -> "It brings your letter, your week day by day, your body and when you wrote."
            is RecapPeriod.Month -> "It brings your letter, mood, topics, your body, people and places for the whole month."
            is RecapPeriod.Year -> "It brings your letter, mood, topics, your body, people and places for the whole year."
        }
        return "$brings Until then, this summary updates as you write."
    }

    /** While "… so far, in short" has not been written yet. */
    const val SO_FAR_PENDING = "Your summary so far is written once a day while you keep writing. It shows here once it's ready."

    /** The empty state's heading: "Your December recap starts after a few days". */
    fun emptyHeading(period: RecapPeriod): String = "${recapName(period)} starts after a few days"

    /** Under [emptyHeading]. */
    fun empty(p: Patterns): String {
        val noun = p.period.noun
        val count = if (p.daysWithEntries == 0) "Nothing written yet this $noun." else "You have ${days(p.daysWithEntries)} so far this $noun."
        val arrives = RecapRules.arrives(p.period)
        val on = if (p.period is RecapPeriod.Week) PatternsLabels.weekday(arrives.dayOfWeek) else PatternsLabels.day(arrives)
        return "$count Keep adding seconds and entries: topics, people and your body show up once something " +
            "comes up on 2 or more days. The letter arrives on $on."
    }

    /**
     * A section: its heading (the finding), its label (a Rose name, then " · " and a
     * Muted line saying what the chart counts), the sentence after the chart, and a
     * smaller footnote under it.
     */
    data class Section(val heading: String, val label: String, val sentence: String? = null, val footnote: String? = null)

    private fun than(p: Patterns) = PatternsLabels.short(p.period, p.previousSpan)

    /** "Tuesday to Thursday", "Monday and Wednesday"; null when there are too many to name. */
    private fun dayRun(days: List<LocalDate>): String? {
        val sorted = days.sorted()
        if (sorted.isEmpty()) return null
        val consecutive = sorted.zipWithNext().all { (a, b) -> b == a.plusDays(1) }
        return when {
            sorted.size == 1 -> weekday(sorted[0])
            consecutive -> "${weekday(sorted.first())} to ${weekday(sorted.last())}"
            sorted.size <= 3 -> names(sorted.map(::weekday))
            else -> null
        }
    }

    fun glance(p: Patterns): Section {
        // The two busiest topics whose days can be named as a run.
        val parts = p.topics.filter { dayRun(it.days) != null }.take(2).mapNotNull { tag ->
            dayRun(tag.days)?.let { run -> tag to run }
        }
        val heading = when {
            parts.isEmpty() -> {
                val top = (p.topics + p.people).maxByOrNull { it.count }
                top?.let { "${it.name} came up on ${it.count} of ${days(p.span.length)}" } ?: "Nothing came up twice yet"
            }
            else -> parts.mapIndexed { i, (tag, run) -> "${if (i == 0) tag.name else inline(tag.name)} $run" }.joinToString(", ")
        }
        return Section(
            heading,
            "Your week · topics, people and how you moved, day by day. A dot means it came up that day; tap a day to open it.",
        )
    }

    /** The week's mood: where it was lowest and highest. Null with fewer than 2 days with a mood. */
    fun weekMood(p: Patterns): Section? {
        if (p.moods.size < PatternsCalculator.MIN_DAYS) return null
        val low = p.moods.entries.sortedWith(compareBy({ it.value.score }, { it.key })).first()
        val high = p.moods.entries.sortedWith(compareBy({ -it.value.score }, { it.key })).first()
        val heading: String
        val label: String
        if (low.value == high.value) {
            heading = "Your mood stayed ${mood(low.value)} all week"
            label = "Mood · ${mood(low.value)} on every day with a mood."
        } else if (low.key.isBefore(high.key)) {
            heading = "Your mood climbed from ${weekday(low.key)} to ${weekday(high.key)}"
            label = "Mood · from ${mood(low.value)} on ${weekday(low.key)} to ${mood(high.value)} on ${weekday(high.key)}."
        } else {
            heading = "Your mood dipped from ${weekday(high.key)} to ${weekday(low.key)}"
            label = "Mood · from ${mood(high.value)} on ${weekday(high.key)} to ${mood(low.value)} on ${weekday(low.key)}."
        }
        return Section(heading, label)
    }

    fun topics(p: Patterns): Section {
        val top = PatternsCalculator.tiedTop(p.topics) { it.count }
        val heading = when (top.size) {
            0 -> "No topic came up twice yet"
            1 -> "${top[0].name} came up most, on ${days(top[0].count)}"
            else -> "${names(top.take(3).map { it.name })} came up most, on ${days(top[0].count)} each"
        }
        val first = p.topics.firstOrNull()
        val sentence = first?.let { compare(it.name, it.count, it.previousDays, than(p)) }
        return Section(heading, "Topics · days each topic came up. Tap one to see its weekdays.", sentence)
    }

    /**
     * Topics and their mood in one section: the finding across both counts and mood
     * ("Work came up most; reading days felt lightest").
     */
    fun topicsWithMood(p: Patterns): Section {
        val top = PatternsCalculator.tiedTop(p.topics) { it.count }
        val above = p.moodAndTopics.firstOrNull { it.versusUsual == Versus.ABOVE }
        val below = p.moodAndTopics.lastOrNull { it.versusUsual == Versus.BELOW }
        val most = when (top.size) {
            0 -> null
            1 -> "${top[0].name} came up most"
            else -> "${names(top.take(3).map { it.name })} came up most"
        }
        val mood = when {
            above != null -> "${inline(above.name)} days felt lightest"
            below != null -> "${inline(below.name)} days felt heaviest"
            else -> null
        }
        val heading = when {
            most != null && mood != null -> "$most; $mood"
            most != null -> most
            else -> "No topic came up twice yet"
        }
        return Section(
            heading,
            "Topics · days each topic came up and your mood on them. Tap one to see its weekdays.",
            moodAndTopics(p).sentence,
        )
    }

    /** A row's change against the same span before: "↑ +3 vs 1–16 Oct", "↓ −1 vs 1–16 Oct", "Same as 1–16 Oct", "Not in 1–16 Oct". */
    fun versusSub(now: Int, before: Int, than: String): String = when {
        before == 0 -> "Not in $than"
        now > before -> "↑ +${now - before} vs $than"
        now < before -> "↓ −${before - now} vs $than"
        else -> "Same as $than"
    }

    /** When a person comes up in a month: "Sundays", "Weekdays", "Weekends", "Mostly Mondays", "Any day". */
    fun whenTheyComeUp(days: List<LocalDate>): String {
        if (days.isEmpty()) return ""
        val weekdays = days.map { it.dayOfWeek }
        val counts = weekdays.groupingBy { it }.eachCount()
        val plural = { d: DayOfWeek -> PatternsLabels.weekday(d) + "s" }
        return when {
            counts.size == 1 -> plural(weekdays.first())
            weekdays.all { it.value <= 5 } -> "Weekdays"
            weekdays.all { it.value >= 6 } -> "Weekends"
            else -> {
                val top = counts.maxBy { it.value }
                if (top.value * 2 >= days.size && counts.values.count { it == top.value } == 1) "Mostly ${plural(top.key)}" else "Any day"
            }
        }
    }

    /** When a person comes up in a year: "Every month", "Since September", "Most months", "3 months". */
    fun monthsTheyComeUp(byMonth: List<Int>, lastMonth: Int): String {
        val months = (1..lastMonth).filter { byMonth[it - 1] > 0 }
        if (months.isEmpty()) return ""
        val first = months.first()
        return when {
            months.size == lastMonth && lastMonth > 1 -> "Every month"
            first > 1 && months.size == lastMonth - first + 1 && months.size >= 2 -> "Since ${PatternsLabels.monthName(first)}"
            months.size * 2 > lastMonth -> "Most months"
            months.size == 1 -> PatternsLabels.monthName(first)
            else -> "${months.size} months"
        }
    }

    /** Under a topic's bar: "3 more than 1–16 Oct", "1 fewer than 1–16 Oct", "Same as 1–16 Oct", "Not in 1–16 Oct". */
    fun versusBefore(now: Int, before: Int, than: String): String = when {
        before == 0 -> "Not in $than"
        now > before -> "${now - before} more than $than"
        now < before -> "${before - now} fewer than $than"
        else -> "Same as $than"
    }

    /** "That's 3 more days than 1–24 Oct.", "It didn't come up in 1–24 Oct." */
    fun compare(name: String, now: Int, before: Int, than: String): String = when {
        before == 0 -> "$name didn't come up in $than."
        now > before -> "${now - before} more ${if (now - before == 1) "day" else "days"} for $name than $than (${days(before)})."
        now < before -> "${before - now} fewer ${if (before - now == 1) "day" else "days"} for $name than $than (${days(before)})."
        else -> "$name came up on as many days as $than."
    }

    /** Under a topic's weekday columns: "Most often on Monday and Thursday. It never came up on a weekend." */
    fun weekdays(byWeekday: Map<DayOfWeek, Int>): String? {
        val top = byWeekday.values.maxOrNull() ?: 0
        if (top == 0) return null
        val most = DayOfWeek.entries.filter { byWeekday[it] == top }
        val weekend = (byWeekday[DayOfWeek.SATURDAY] ?: 0) + (byWeekday[DayOfWeek.SUNDAY] ?: 0)
        val weekdays = byWeekday.filterKeys { it.value <= 5 }.values.sum()
        val first = if (most.size >= 5) "About as often on any day." else "Most often on ${names(most.map { PatternsLabels.weekday(it) })}."
        val second = when {
            weekend == 0 -> " It never came up on a weekend."
            weekdays == 0 -> " Only at weekends."
            else -> ""
        }
        return first + second
    }

    fun topicsByMonth(p: Patterns, decemberAhead: Boolean): Section {
        val top = PatternsCalculator.tiedTop(p.topics) { it.count }
        val lastMonth = p.span.end.monthValue
        val everyMonth = top.firstOrNull()?.takeIf { t -> (1..lastMonth).all { t.byMonth[it - 1] > 0 } && lastMonth > 1 }
        val heading = when {
            everyMonth != null -> "${everyMonth.name} was there every month"
            top.isEmpty() -> "No topic came up twice yet"
            top.size == 1 -> "${top[0].name} came up most, on ${days(top[0].count)}"
            else -> "${names(top.take(3).map { it.name })} came up most, on ${days(top[0].count)} each"
        }
        val sofar = if (p.span.end != p.period.end) " ${PatternsLabels.monthName(lastMonth)} is so far;" else ""
        val sentence = "Numbers are days that month. Darker means more days." +
            if (decemberAhead) "$sofar December hasn't happened yet." else ""
        return Section(heading, "Topics · days each topic came up, month by month.", footnote = sentence)
    }

    fun moodAndTopics(p: Patterns): Section {
        val usual = p.usualMood
        val above = p.moodAndTopics.firstOrNull { it.versusUsual == Versus.ABOVE }
        val below = p.moodAndTopics.lastOrNull { it.versusUsual == Versus.BELOW }
        val heading = when {
            above != null && below != null -> "${above.name} days felt lightest, ${inline(below.name)} days heaviest"
            above != null -> "${above.name} days felt lightest"
            below != null -> "${below.name} days felt heaviest"
            else -> "Your mood was about the same whatever came up"
        }
        val footnote = "Filled dots are above your usual mood across ${days(usual?.days ?: 0)}, hollow dots below. " +
            "Topics showing up on a day with a mood is not proof one caused the other."
        val sentence = usual?.let { u ->
            listOfNotNull(
                above?.let { "${it.name} days averaged ${mood(it.mood.mood)}" },
                below?.let { "${inline(it.name).replaceFirstChar { c -> if (above == null) c.uppercase() else c.toString() }} days ${mood(it.mood.mood)}" },
            ).takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "$it; your usual is ${mood(u.mood)}." }
        }
        return Section(heading, "Mood and topics · your average mood on the days each topic came up.", sentence, footnote)
    }

    fun people(p: Patterns): Section {
        val top = PatternsCalculator.tiedTop(p.people) { it.count }
        val heading = when (top.size) {
            0 -> "No one came up twice yet"
            1 -> "${top[0].name} came up most, on ${days(top[0].count)}"
            else -> "${names(top.take(3).map { it.name })} came up most, on ${days(top[0].count)} each"
        }
        val label = if (p.period is RecapPeriod.Year) {
            "People · days you mentioned each person, month by month. Only you see this."
        } else {
            "People · names from your entries. Only you see this."
        }
        val first = p.people.firstOrNull()
        val sentence = first?.let { person -> weekdays(person.byWeekday)?.let { "${person.name}: ${it.replaceFirstChar { c -> c.lowercase() }}" } }
        return Section(heading, label, sentence)
    }

    fun moodByTime(p: Patterns): Section {
        val year = p.period is RecapPeriod.Year
        val buckets = if (year) p.moodByMonth else p.moodByWeekday
        val known = buckets.filter { it.average != null }
        fun name(key: Int) = if (year) PatternsLabels.monthName(key) else PatternsLabels.weekday(DayOfWeek.of(key)) + "s"
        val best = known.maxOfOrNull { it.average!!.average }
        val worst = known.minOfOrNull { it.average!!.average }
        val lightest = known.filter { it.average!!.average == best }
        val heaviest = known.filter { it.average!!.average == worst }
        val heading = when {
            known.size < 2 -> "Too few days with a mood to compare ${if (year) "months" else "weekdays"}"
            best == worst -> "Your ${if (year) "months" else "weekdays"} felt about the same on average"
            year -> "${names(lightest.map { name(it.key) })} ${if (lightest.size == 1) "was your lightest month" else "were your lightest months"}"
            else -> "${names(lightest.map { name(it.key) })} were the lightest"
        }
        val label = if (year) "Mood · average mood each month." else "Mood by weekday · average mood on each weekday and how many days it’s based on."
        val tooFew = buckets.filter { it.average == null && it.days > 0 }
        val sentence = if (known.size >= 2 && best != worst) {
            val main = if (year) {
                "${names(lightest.map { name(it.key) })} ${if (lightest.size == 1) "was" else "were"} the lightest and ${names(heaviest.map { name(it.key) })} the heaviest."
            } else {
                "${names(lightest.map { name(it.key) })} were your lightest days; ${names(heaviest.map { name(it.key) })} the heaviest."
            }
            val few = if (!year && tooFew.isNotEmpty()) {
                " ${names(tooFew.map { PatternsLabels.weekday(DayOfWeek.of(it.key)) })} ${if (tooFew.size == 1) "has" else "have"} only one day so far."
            } else {
                ""
            }
            main + few + if (year) " The number under each face is how many days it’s based on." else ""
        } else {
            null
        }
        return Section(heading, label, sentence)
    }

    fun whenYouWrite(p: Patterns): Section {
        val year = p.dayPartHalves.size == 2
        val counts = p.dayParts.counts
        val total = counts.values.sum()
        val top = counts.values.maxOrNull() ?: 0
        val tied = DayPart.entries.filter { counts[it] == top }
        val week = p.period is RecapPeriod.Week
        fun topOf(parts: DayParts): DayPart? = parts.counts.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key
        val heading = when {
            total == 0 -> "No entries yet"
            year && topOf(p.dayPartHalves[0]) != null && topOf(p.dayPartHalves[0]) != topOf(p.dayPartHalves[1]) ->
                "You moved from ${topOf(p.dayPartHalves[0])!!.label.lowercase()} to ${topOf(p.dayPartHalves[1])!!.label.lowercase()}"
            week -> {
                // The two busiest parts when they hold most entries, as the week's board says it.
                val two = DayPart.entries.sortedByDescending { counts[it] ?: 0 }.take(2)
                val both = two.sumOf { counts[it] ?: 0 }
                if (tied.size == 1 && top * 2 > total) "You wrote ${partPhrase(tied[0])}"
                else if (both * 2 > total) "You wrote ${names(two.sortedBy { it.ordinal }.map(::partPhrase))}"
                else "You wrote at all times of day"
            }
            tied.size == 1 -> "You write ${partPhrase(tied[0])}"
            else -> "You write as much ${names(tied.map(::partPhrase))}"
        }
        val after17 = (counts[DayPart.EVENING] ?: 0) + (counts[DayPart.NIGHT] ?: 0)
        val label = when {
            year -> "When · entries by time of day, first half vs second half."
            week -> "When · $after17 of ${entries(total)} came after 17:00."
            else -> "When · ${entries(total)} by time of day."
        }
        val sentence = when {
            total == 0 || week -> null
            year -> null
            tied.size == 1 -> "More of your entries came ${partPhrase(tied[0])} than at any other time."
            else -> null
        }
        return Section(heading, label, sentence)
    }

    fun partPhrase(part: DayPart): String = when (part) {
        DayPart.MORNING -> "in the morning"
        DayPart.AFTERNOON -> "in the afternoon"
        DayPart.EVENING -> "in the evening"
        DayPart.NIGHT -> "at night"
    }

    /** Topics against the same days of last week: "Work went up from 2 to 3 days." */
    fun sinceLastLines(p: Patterns): List<SinceLast.Line> {
        val tags = p.topics
        fun line(t: TagCount): SinceLast.Line = when {
            t.count > t.previousDays -> SinceLast.Line(Direction.UP, "${t.name} went up from ${t.previousDays} to ${days(t.count)}.")
            t.count < t.previousDays -> SinceLast.Line(Direction.DOWN, "${t.name} went down from ${t.previousDays} to ${days(t.count)}.")
            else -> SinceLast.Line(Direction.SAME, "${t.name} stayed at ${days(t.count)}.")
        }
        val ups = tags.filter { it.count > it.previousDays }.sortedByDescending { it.count - it.previousDays }
        val same = tags.filter { it.count == it.previousDays }
        val downs = tags.filter { it.count < it.previousDays }.sortedByDescending { it.previousDays - it.count }
        return (ups + same + downs).take(4).map(::line)
    }

    /** [movedUp]: days moved went up too, so "Moving" leads the list ("Moving, work and family went up"). */
    fun sinceLast(p: Patterns, movedUp: Boolean = false): Section {
        val tags = p.topics
        val ups = tags.filter { it.count > it.previousDays }.sortedByDescending { it.count - it.previousDays }.take(2)
        val downs = tags.filter { it.count < it.previousDays }.sortedByDescending { it.previousDays - it.count }.take(2)
        fun list(t: List<TagCount>) = names(t.mapIndexed { i, tag -> if (i == 0) tag.name else inline(tag.name) })
        val heading = when {
            movedUp -> "${names(listOf("Moving") + ups.map { inline(it.name) })} went up"
            ups.isNotEmpty() -> "${list(ups)} went up"
            downs.isNotEmpty() -> "${list(downs)} went down"
            else -> "About the same as last week"
        }
        val against = PatternsLabels.range(p.period, p.previousSpan).substringBeforeLast(' ')
        return Section(heading, "Since last week · compared with $against.")
    }

    fun places(p: Patterns): Section {
        val top = p.places.firstOrNull()
        val withMood = p.places.filter { it.mood != null }
        val lightest = withMood.maxByOrNull { it.mood!!.average }?.takeIf { withMood.size >= 2 }
        val sentence = lightest?.let {
            "Your ${days(it.days)} in ${it.name.substringBefore(',')} were the lightest of the ${p.period.noun}."
        }
        return Section(
            heading = top?.let { "Most days happened in ${it.name.substringBefore(',')}" } ?: "No place came up twice yet",
            label = "Places · days at each place and your average mood there.",
            sentence = sentence,
        )
    }

    fun words(p: Patterns): Section {
        val top = PatternsCalculator.tiedTop(p.words) { it.count }
        val noun = p.period.noun
        val heading = when (top.size) {
            0 -> "No word came up on 2 days yet"
            1 -> "“${top[0].word.replaceFirstChar { it.uppercase() }}” was your word of the $noun"
            else -> "${names(top.take(3).map { "“${it.word}”" })} were your words of the $noun"
        }
        return Section(heading, "Words · small words like “yang” and “the” are left out.")
    }

    /** What a screen reader hears for a list of bars: "Work, 9 days. Family, 6 days." */
    fun bars(items: List<Pair<String, Int>>, unit: (Int) -> String = ::days): String =
        items.joinToString(" ") { (name, n) -> "$name, ${unit(n)}." }
}
