package com.onedayonesecond.journal

import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.Mood
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RecapLetterTest {

    private val monday = LocalDate.of(2026, 11, 16)
    private val week = RecapPeriod.Week(monday)

    @Test
    fun `a letter survives being stored and read back`() {
        val letter = RecapLetter(
            howYouFelt = "Gym days were the best.",
            howYouFeltDays = listOf(monday, monday.plusDays(1)),
            threads = listOf(RecapThread("Tech Cantik", "Prepared Wed, spoke Sat.", listOf(monday.plusDays(2), monday.plusDays(5)))),
            dayByDay = listOf(DatedLine(monday, "Gym, lalu kerja.")),
            wins = listOf(DatedNote("Spoke at Tech Cantik.", monday.plusDays(5))),
            stillOpen = listOf(DatedNote("Bug di checkout.", monday.plusDays(3))),
            note = "A note.",
            question = "Which one?",
            summary = "On Monday the gym, on Saturday the talk.",
            places = listOf(PlaceDays("Jakarta Selatan", 6)),
            stats = PeriodStats(7, 6, 2310, 3.6),
            previousStats = null,
            hadEarlier = true,
        )

        assertEquals(letter, RecapLetter.decode(letter.encode()))
    }

    @Test
    fun `a damaged letter reads as an empty one`() {
        assertEquals(RecapLetter(), RecapLetter.decode("not json"))
    }

    @Test
    fun `an answer from the backend becomes a draft, without any numbers it may have sent`() {
        val reply = JSONObject(
            """
            {"schemaVersion": 2, "title": "Minggu Tech Cantik",
             "quote": {"text": "Akhirnya ngomong di depan orang.", "date": "2026-11-21"},
             "howYouFelt": {"text": "Steady.", "days": []},
             "threads": [{"title": "Tech Cantik", "line": "Prepared, then spoke.", "days": ["2026-11-18", "2026-11-21"]}],
             "dayByDay": [{"date": "2026-11-16", "line": "Gym."}],
             "wins": [], "stillOpen": [], "note": "A note.", "question": "Q?",
             "summary": "  Gym on Monday, the talk on Saturday.  ",
             "stats": {"daysKept": 99}, "places": [{"name": "Mars", "days": 3}]}
            """,
        )

        val draft = RecapRequest.parse(reply)!!

        assertEquals("Minggu Tech Cantik", draft.title)
        assertEquals("Akhirnya ngomong di depan orang.", draft.quote)
        assertEquals(LocalDate.of(2026, 11, 21), draft.quoteDate)
        assertEquals(listOf(DatedLine(monday, "Gym.")), draft.letter.dayByDay)
        assertEquals(2, draft.letter.threads.single().days.size)
        assertEquals(0, draft.letter.stats.daysKept)
        assertTrue(draft.letter.places.isEmpty())
        assertEquals("Gym on Monday, the talk on Saturday.", draft.letter.summary)
    }

    @Test
    fun `a letter written before the summary existed reads with an empty one and ignores its people and topics`() {
        val old = """{"note": "N", "topPeople": [{"name": "Ibu", "count": 4}], "topTopics": []}"""

        val letter = RecapLetter.decode(old)

        assertEquals("", letter.summary)
        assertEquals("N", letter.note)
        assertTrue(!letter.encode().contains("topPeople"))
    }

    @Test
    fun `an answer without a title or a note is no recap`() {
        assertNull(RecapRequest.parse(JSONObject("""{"title": "T", "note": " "}""")))
        assertNull(RecapRequest.parse(JSONObject("""{"title": "", "note": "N"}""")))
    }

    @Test
    fun `the request carries every entry with its time and type, the moods and the previous threads`() {
        val entries = listOf(
            Entry(id = 2, date = monday.plusDays(1), createdAt = 1_000_000, type = EntryType.VOICE, text = " Review PR. "),
            Entry(id = 1, date = monday, createdAt = 0, type = EntryType.PHOTO, placeName = "Kemang"),
        )
        val days = listOf(
            DaySummary(monday, hasClip = true, mood = Mood.GOOD, entryCount = 1),
            DaySummary(monday.plusDays(1), mood = Mood.BAD, texts = listOf("Review PR."), entryCount = 1),
        )

        val request = RecapRequest.build(
            week,
            entries,
            days,
            previous = null,
            name = "Eza",
            zone = ZoneOffset.UTC,
        )

        assertEquals(2, request.getInt("schemaVersion"))
        val sent = request.getJSONArray("entries")
        assertEquals("2026-11-16", sent.getJSONObject(0).getString("date"))
        assertEquals("PHOTO", sent.getJSONObject(0).getString("type"))
        assertEquals("", sent.getJSONObject(0).getString("text"))
        assertEquals("00:16", sent.getJSONObject(1).getString("time"))
        assertEquals("Review PR.", sent.getJSONObject(1).getString("text"))
        assertEquals("GOOD", request.getJSONArray("days").getJSONObject(0).getString("mood"))
        assertTrue(request.isNull("previousStats"))
        assertTrue(!request.has("previousThreads"))
    }

    @Test
    fun `a day sends its workouts, kcal, steps and phase, and a day without them sends none`() {
        val gym = Activity("Strength training", ActivityKind.STRENGTH, 45, MoveSource.HEALTH_CONNECT)
        val walk = Activity("Walking", ActivityKind.WALKING, null, MoveSource.WRITING)
        val cycle = CycleDayInfo(CyclePhase.FOLLICULAR, cycleDay = 12, fertile = true, complete = true)
        val days = listOf(
            DaySummary(monday, mood = Mood.GOOD, entryCount = 1, moved = listOf(gym, walk), activeKcal = 420, steps = 8123, cycle = cycle),
            DaySummary(monday.plusDays(1), mood = Mood.BAD, entryCount = 1),
        )
        val moved = mapOf(monday to MovedDay(monday, listOf(gym, walk)))
        val body = BodyPatterns.of(
            dates = listOf(monday, monday.plusDays(1)),
            moods = mapOf(monday to Mood.GOOD, monday.plusDays(1) to Mood.BAD),
            moved = moved,
            kcal = mapOf(monday to 420, monday.plusDays(1) to 90),
            cycle = mapOf(monday to cycle),
            healthConnectSince = monday.minusDays(30),
        )

        val request = RecapRequest.build(week, emptyList(), days, null, "", body = body, cycleInLetters = false, zone = ZoneOffset.UTC)

        val first = request.getJSONArray("days").getJSONObject(0)
        val workouts = first.getJSONArray("workouts")
        assertEquals("Strength training", workouts.getJSONObject(0).getString("activity"))
        assertEquals(45, workouts.getJSONObject(0).getInt("minutes"))
        assertEquals("health_connect", workouts.getJSONObject(0).getString("source"))
        assertTrue(workouts.getJSONObject(1).isNull("minutes"))
        assertEquals("writing", workouts.getJSONObject(1).getString("source"))
        assertEquals(420, first.getInt("activeKcal"))
        assertEquals(8123, first.getInt("steps"))
        assertEquals("FERTILE", first.getString("phase"))
        val second = request.getJSONArray("days").getJSONObject(1)
        assertTrue(listOf("workouts", "activeKcal", "steps", "phase", "cycleDay", "sleepHours").none(second::has))
        val sent = request.getJSONObject("body")
        assertEquals(1, sent.getJSONObject("moved").getInt("days"))
        assertEquals(3, sent.getJSONArray("activeKcal").length())
        assertTrue("the cycle stays out of the letter's numbers unless allowed", !sent.has("cycle"))
        assertTrue(!sent.has("sleep") && !sent.has("findings"))
    }

    @Test
    fun `the cycle goes into the letter's numbers only when allowed`() {
        val cycle = CycleDayInfo(CyclePhase.LUTEAL, cycleDay = 20, complete = true)
        val dates = listOf(monday, monday.plusDays(1), monday.plusDays(2))
        val body = BodyPatterns.of(
            dates = dates,
            moods = dates.associateWith { Mood.GOOD },
            moved = emptyMap(),
            kcal = emptyMap(),
            cycle = dates.associateWith { cycle },
            healthConnectSince = null,
            completeCycles = 1,
        )
        val days = dates.map { DaySummary(it, mood = Mood.GOOD, entryCount = 1) }
        val with = RecapRequest.build(week, emptyList(), days, null, "", body = body, cycleInLetters = true)
        val phases = with.getJSONObject("body").getJSONObject("cycle").getJSONArray("phases")
        val luteal = (0 until phases.length()).map(phases::getJSONObject).single { it.getString("phase") == "LUTEAL" }
        assertEquals(3, luteal.getInt("days"))
        val without = RecapRequest.build(week, emptyList(), days, null, "", body = body, cycleInLetters = false)
        assertTrue(without.isNull("body") || !without.getJSONObject("body").has("cycle"))
    }

    @Test
    fun `without body data the request says so with null`() {
        val days = listOf(DaySummary(monday, mood = Mood.GOOD, entryCount = 1))
        assertTrue(RecapRequest.build(week, emptyList(), days, null, "").isNull("body"))
    }

    @Test
    fun `a quote drawn from several days is credited to the period, one day to the day`() {
        val saturday = monday.plusDays(5)
        assertEquals("You, on Saturday", RecapLabels.quoteSource(week, saturday, listOf(saturday)))
        assertEquals("You, on Saturday", RecapLabels.quoteSource(week, saturday))
        assertEquals("You, this week", RecapLabels.quoteSource(week, saturday, listOf(monday, saturday)))
        assertEquals("You, in November", RecapLabels.quoteSource(RecapPeriod.monthOf(monday), saturday, listOf(monday, saturday)))
        assertEquals("You, in 2026", RecapLabels.quoteSource(RecapPeriod.Year(2026), saturday, listOf(monday, saturday)))
    }

    @Test
    fun `the days a quote draws on come from the answer and survive the letter`() {
        val reply = org.json.JSONObject(
            """{"title":"T","note":"N","quote":{"text":"Capek, tapi lega.","date":"2026-11-21","days":["2026-11-16","2026-11-21"]}}""",
        )
        val draft = RecapRequest.parse(reply)!!
        assertEquals(listOf(monday, monday.plusDays(5)), draft.quoteDays)
        assertEquals(listOf(monday, monday.plusDays(5)), draft.letter.quoteDays)
        val again = RecapLetter.decode(draft.letter.copy(quoteDays = draft.quoteDays).encode())
        assertEquals(draft.quoteDays, again.quoteDays)
        assertTrue(RecapLetter.decode("""{"note":"n"}""").quoteDays.isEmpty())
    }

    @Test
    fun `tries and the body finding survive the letter and old letters have none`() {
        val letter = RecapLetter(
            note = "n",
            tries = listOf("Protect one early night midweek."),
            bodyFinding = "Your most active days were your best ones",
            bodyLines = listOf("Friday to Sunday you moved."),
        )
        val again = RecapLetter.decode(letter.encode())
        assertEquals(letter.tries, again.tries)
        assertEquals(letter.bodyFinding, again.bodyFinding)
        assertEquals(letter.bodyLines, again.bodyLines)
        val old = RecapLetter.decode("""{"note":"n","body":{"text":"Gym days.","days":["2026-11-16"]}}""")
        assertEquals("", old.bodyFinding)
        assertTrue(old.tries.isEmpty() && old.bodyLines.isEmpty())
    }

    @Test
    fun `the trimmed reply is parsed with its tries and body`() {
        val reply = org.json.JSONObject(
            """{"schemaVersion":2,"title":"T","quote":{"text":"q","date":"2026-11-21","days":["2026-11-21"]},""" +
                """"summary":"s","note":"N","tries":["a","b"],"body":{"finding":"f","lines":["l1"]}}""",
        )
        val draft = RecapRequest.parse(reply)!!
        assertEquals(listOf("a", "b"), draft.letter.tries)
        assertEquals("f", draft.letter.bodyFinding)
        assertEquals(listOf("l1"), draft.letter.bodyLines)
        assertEquals("s", draft.letter.summary)
    }

    @Test
    fun `a year has places and a week has none`() {
        val days = listOf(DaySummary(monday, place = "Kemang, Jakarta Selatan", entryCount = 1))

        assertTrue(RecapGenerator.withNumbers(RecapLetter(), week, days, null, null).places.isEmpty())
        val year = RecapGenerator.withNumbers(RecapLetter(), RecapPeriod.Year(2026), days, null, null)
        assertEquals(listOf(PlaceDays("Jakarta Selatan", 1)), year.places)
    }

    @Test
    fun `the stats are this period's own, and whether anything came before is remembered`() {
        val days = listOf(DaySummary(monday, hasClip = true, texts = listOf("satu dua tiga"), entryCount = 1))
        val got = RecapGenerator.withNumbers(RecapLetter(), week, days, PeriodStats(2, 1, 9, null), earliest = monday.minusDays(30))

        assertEquals(PeriodStats(1, 1, 3, null), got.stats)
        assertEquals(PeriodStats(2, 1, 9, null), got.previousStats)
        assertTrue(got.hadEarlier)
        assertEquals(false, RecapGenerator.withNumbers(RecapLetter(), week, days, null, earliest = monday).hadEarlier)
    }
}
