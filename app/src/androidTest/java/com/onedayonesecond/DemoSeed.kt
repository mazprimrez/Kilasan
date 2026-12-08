package com.onedayonesecond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.onedayonesecond.data.Entry
import com.onedayonesecond.data.EntryType
import com.onedayonesecond.data.Mood
import com.onedayonesecond.data.Recap
import com.onedayonesecond.journal.DatedNote
import com.onedayonesecond.journal.DriverBullet
import com.onedayonesecond.journal.ItemSummary
import com.onedayonesecond.journal.MoodDrivers
import com.onedayonesecond.journal.PeriodStats
import com.onedayonesecond.journal.RecapLetter
import com.onedayonesecond.journal.RecapThread
import com.onedayonesecond.journal.TagHash
import com.onedayonesecond.journal.TagSet
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.onedayonesecond.data.HealthDay
import com.onedayonesecond.data.PeriodFlow
import com.onedayonesecond.data.Workout
import java.io.File
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Not a test: fills an emulator with a made-up diary so the recap screens can be seen
 * and photographed. Skipped unless asked for by name:
 *
 * ```
 * adb shell am instrument -w -e seed true -e class com.onedayonesecond.DemoSeed \
 *   com.onedayonesecond.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 *
 * The week of 16 to 22 November 2026 gets a second, a mood and entries every day; the
 * week before gets four days; October gets enough scattered days for past recaps to be
 * offered; the week of 9 November gets a recap in the old layout; and the week of
 * 16 November and October get letters in the new layout. Every entry is given the
 * tags /tag would give it, so the Recap screen has something to count without a server.
 * 3 August to 29 November also gets periods, workouts, active calories, steps and moods
 * (see [seedBody]), with the cycle, workout icon and health line switched on.
 */
@RunWith(AndroidJUnit4::class)
class DemoSeed {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val zone = ZoneId.systemDefault()

    private data class Day(
        val date: String,
        val mood: Mood,
        val place: String,
        val caption: String,
        val color: Int,
        /** Time of day to words. */
        val entries: List<Pair<String, String>>,
    )

    private val week = listOf(
        Day(
            "2026-11-16", Mood.GOOD, "Senayan, Jakarta Selatan", "gym pagi", 0xFFB8527A.toInt(),
            listOf(
                "06:40" to "Gym pagi jam 6, leg day. Badan pegel tapi kepala jernih banget.",
                "21:10" to "Kerja lancar hari ini, akhirnya nemu flow lagi buat refactor payment module. " +
                    "Feels good to be in the zone again.",
            ),
        ),
        Day(
            "2026-11-17", Mood.GREAT, "Senayan, Jakarta Selatan", "PR deadlift", 0xFFAE4A6B.toInt(),
            listOf(
                "07:05" to "Gym lagi, PR deadlift 80kg! Nggak nyangka bisa.",
                "22:00" to "Standup tadi Raka minta review PR checkout sebelum Jumat. Malamnya makan sate sama Ibu, " +
                    "dia cerita soal arisan dan kebun tomatnya.",
            ),
        ),
        Day(
            "2026-11-18", Mood.ROUGH, "Kuningan, Jakarta Selatan", "slide jam 1 pagi", 0xFF6E2445.toInt(),
            listOf(
                "01:20" to "Cuma tidur 4 jam gara-gara mikirin slide Tech Cantik. Prepare talk sampai jam 1 pagi. " +
                    "Honestly I'm scared, ngomong di depan 100 orang itu bukan aku banget.",
                "19:45" to "Bug di checkout muncul lagi di production, belum ketemu penyebabnya. Capek.",
            ),
        ),
        Day(
            "2026-11-19", Mood.NEUTRAL, "Kuningan, Jakarta Selatan", "rehearsal", 0xFFE58AAB.toInt(),
            listOf(
                "20:30" to "Rehearsal talk sama Dinda via Zoom. Dia bilang opening-ku terlalu panjang. " +
                    "Review PR Raka belum aku kerjain, I keep pushing it.",
            ),
        ),
        Day(
            "2026-11-20", Mood.GOOD, "Senayan, Jakarta Selatan", "jalan sore GBK", 0xFFF7BDD0.toInt(),
            listOf(
                "18:15" to "Skip gym, jalan sore di GBK aja. Aku sadar aku lebih suka comfort: rumah, kopi, playlist lama. " +
                    "Tapi besok harus adrenaline mode.",
            ),
        ),
        Day(
            "2026-11-21", Mood.GREAT, "Kemang, Jakarta Selatan", "Tech Cantik!", 0xFFAE4A6B.toInt(),
            listOf(
                "16:50" to "Akhirnya ngomong di Tech Cantik! Tangan gemeteran di 2 menit pertama, terus lancar. " +
                    "Ada 3 orang yang nyamperin habis talk dan nanya soal design system kita.",
            ),
        ),
        Day(
            "2026-11-22", Mood.GOOD, "Kemang, Jakarta Selatan", "nulis blog", 0xFFF9D3E0.toInt(),
            listOf(
                "10:30" to "Nulis recap talk kemarin di blog. Pelajaran: opening pendek itu penting.",
                "21:40" to "Belum mutusin mau ambil tawaran jadi speaker lagi bulan depan atau nggak. " +
                    "Comfort atau adrenaline, lagi-lagi.",
            ),
        ),
    )

    private val weekBefore = listOf(
        Day(
            "2026-11-09", Mood.BAD, "Kuningan, Jakarta Selatan", "deadline", 0xFFB8527A.toInt(),
            listOf("21:00" to "Meeting dari pagi sampai sore, terus deadline dimajuin ke Rabu."),
        ),
        Day(
            "2026-11-11", Mood.NEUTRAL, "Kuningan, Jakarta Selatan", "", 0xFFE58AAB.toInt(),
            listOf("22:10" to "Deck akhirnya ke-submit jam 9 malam. Lega sih, tapi rasanya kosong aja."),
        ),
        Day(
            "2026-11-13", Mood.GOOD, "Kemang, Jakarta Selatan", "makan malam sama Ibu", 0xFFF7BDD0.toInt(),
            listOf(
                // Only in the writing (no Health Connect workout that day): the calendar still shows the swim.
                "06:50" to "Renang 1 km pagi sebelum kerja, airnya dingin banget.",
                "20:45" to "Makan malam sama Ibu di Kemang. For the first time this week I wasn't thinking about work.",
            ),
        ),
        Day(
            "2026-11-14", Mood.GREAT, "Senayan, Jakarta Selatan", "lari pagi", 0xFFF9D3E0.toInt(),
            listOf("08:00" to "Lari pagi 5K di GBK, terus ngopi. It was the first quiet morning in weeks."),
        ),
    )

    @Test
    fun seed() {
        assumeTrue("Run with -e seed true", InstrumentationRegistry.getArguments().getString("seed") == "true")
        val container = (context.applicationContext as OneDayApp).container
        runBlocking {
            container.journalPrefs.setName("Eza")
            for (day in week + weekBefore) put(container, day)

            // October: scattered days, enough for a few past weeks and the month to be offered.
            val october = listOf(5, 6, 8, 12, 14, 15, 20, 21, 23, 27).map { LocalDate.of(2026, 10, it) }
            october.forEachIndexed { i, date ->
                val text = OCTOBER[i % OCTOBER.size]
                val put = container.journal.putEntry(
                    Entry(
                        date = date,
                        createdAt = date.atTime(LocalTime.of(21, 0)).atZone(zone).toInstant().toEpochMilli(),
                        type = EntryType.WRITTEN,
                        text = text,
                    ),
                )
                // Three October days also mention the app on the side: a theme to suggest tracking.
                tag(container, put, themes = if (i in setOf(0, 3, 6)) listOf(TagSet.Theme("Side projects", "the app on the side")) else emptyList())
                container.journal.setMood(date, Mood.entries[(i * 3) % 5])
            }

            seedBody(container)

            // A recap written before this version, in the old layout.
            container.journal.saveRecap(
                Recap(
                    key = "week-2026-11-09",
                    title = "Dari deadline ke pagi yang tenang",
                    quote = "It was the first quiet morning in weeks.",
                    quoteDate = LocalDate.of(2026, 11, 14),
                    json = """{"whatHappened":[{"date":"2026-11-09","text":"Meeting seharian; deadline dimajukan ke Rabu."},
                        {"date":"2026-11-14","text":"Lari pagi 5K di GBK, lalu ngopi."}],
                        "note":"Capek itu valid, pelan-pelan aja.","changes":[],"tries":["Tidur lebih awal."]}""",
                    createdAt = LocalDate.of(2026, 11, 15).atTime(21, 5).atZone(zone).toInstant().toEpochMilli(),
                ),
            )

            // This week's letter in the new layout, as the server would write it.
            container.journal.saveRecap(
                Recap(
                    key = "week-2026-11-16",
                    title = "The week of the Tech Cantik talk",
                    quote = "Honestly I'm scared, ngomong di depan 100 orang itu bukan aku banget.",
                    quoteDate = LocalDate.of(2026, 11, 18),
                    json = THIS_WEEK.encode(),
                    createdAt = LocalDate.of(2026, 11, 22).atTime(21, 5).atZone(zone).toInstant().toEpochMilli(),
                    schemaVersion = Recap.LAYOUT_V2,
                ),
            )

            // October's letter, for the finished month with Your body.
            container.journal.saveRecap(
                Recap(
                    key = "month-2026-10",
                    title = "A month of sprints, Bandung and a fever",
                    quote = "Satu-satu aja.",
                    quoteDate = LocalDate.of(2026, 10, 12),
                    json = OCTOBER_LETTER.encode(),
                    createdAt = LocalDate.of(2026, 11, 1).atTime(0, 5).atZone(zone).toInstant().toEpochMilli(),
                    schemaVersion = Recap.LAYOUT_V2,
                ),
            )

            // 2026's letter, so the year can be seen finished once the emulator's clock is in 2027.
            container.journal.saveRecap(
                Recap(
                    key = "year-2026",
                    title = "The year you said yes to the stage",
                    quote = "Satu-satu aja.",
                    quoteDate = LocalDate.of(2026, 10, 12),
                    json = YEAR_LETTER.encode(),
                    createdAt = LocalDate.of(2027, 1, 1).atTime(0, 5).atZone(zone).toInstant().toEpochMilli(),
                    schemaVersion = Recap.LAYOUT_V2,
                ),
            )
        }
    }

    /**
     * 3 August to 29 November: periods starting 3 Aug, 1 Sep, 30 Sep, 28 Oct and 26 Nov,
     * all logged in Kilasan; workouts, active calories and steps
     * as Health Connect would give them; and a mood on most days, a little lower on
     * period days and late in each cycle, so the cycle screens have something to show.
     */
    private suspend fun seedBody(container: AppContainer) {
        val prefs = container.journalPrefs
        prefs.setCycleEnabled(true)
        prefs.setCycleInLetters(true)
        prefs.setWorkoutIcon(true)
        prefs.setHealthLine(true)
        prefs.setHealthConnectSinceIfUnset(LocalDate.of(2026, 8, 3))

        val first = LocalDate.of(2026, 8, 3)
        val today = LocalDate.of(2026, 11, 29)
        val dates = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(today) }.toList()
        val hcStarts = listOf(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 28))
        val flows = listOf(PeriodFlow.MEDIUM, PeriodFlow.HEAVY, PeriodFlow.HEAVY, PeriodFlow.MEDIUM, PeriodFlow.LIGHT)
        val periods = hcStarts.flatMap { start ->
            (0..4).map { i -> start.plusDays(i.toLong()) to flows[i] }
        }.toMap()
        val allStarts = hcStarts + LocalDate.of(2026, 11, 26)
        fun cycleDay(date: LocalDate): Int {
            val start = allStarts.last { !it.isAfter(date) }
            return java.time.temporal.ChronoUnit.DAYS.between(start, date).toInt() + 1
        }

        // Workouts follow the writing where there is writing, and a weekly pattern elsewhere.
        val written = mapOf(
            LocalDate.of(2026, 11, 14) to ("Running" to 32),
            LocalDate.of(2026, 11, 16) to ("Strength training" to 50),
            LocalDate.of(2026, 11, 17) to ("Strength training" to 55),
            LocalDate.of(2026, 11, 20) to ("Walking" to 40),
        )
        val seededDays = (week + weekBefore).map { LocalDate.parse(it.date) }.toSet()
        val workouts = mutableListOf<Workout>()
        val health = mutableListOf<HealthDay>()
        for ((i, date) in dates.withIndex()) {
            val day = cycleDay(date)
            val session = when {
                date in written -> written.getValue(date)
                date in seededDays -> null
                day <= 2 -> null
                date.dayOfWeek == java.time.DayOfWeek.MONDAY || date.dayOfWeek == java.time.DayOfWeek.THURSDAY ->
                    "Strength training" to (40 + (i * 7) % 25)
                date.dayOfWeek == java.time.DayOfWeek.SATURDAY -> (if (i % 3 == 0) "Swimming" else "Running") to (28 + (i * 5) % 20)
                i % 5 == 2 -> "Walking" to (20 + (i * 3) % 25)
                i % 11 == 4 -> "Yoga" to 30
                else -> null
            }
            if (session != null) {
                val start = date.atTime(if (session.first == "Walking") 17 else 6, 30).atZone(zone).toInstant().toEpochMilli()
                workouts += Workout("seed-$date", date, session.first, start, session.second, "com.huawei.health")
            }
            run {
                val moved = session?.second ?: 0
                val steps = 3800 + (i * 1373) % 6200 + if (session?.first == "Walking" || session?.first == "Running") 4000 else 0
                val kcal = 90 + (i * 37) % 140 + moved * 6
                health += HealthDay(date, activeKcal = if (date == today) kcal / 3 else kcal, steps = if (date == today) steps / 3 else steps, readAt = 0)
            }
        }
        container.body.replaceFromHealthConnect(first, today, health, workouts)
        container.body.editPeriodDays(periods)
        container.body.editPeriodDays(
            mapOf(
                LocalDate.of(2026, 11, 26) to PeriodFlow.MEDIUM,
                LocalDate.of(2026, 11, 27) to PeriodFlow.HEAVY,
                LocalDate.of(2026, 11, 28) to PeriodFlow.MEDIUM,
                LocalDate.of(2026, 11, 29) to PeriodFlow.LIGHT,
            ),
        )

        // A mood on most days not already written about.
        val octoberDays = listOf(5, 6, 8, 12, 14, 15, 20, 21, 23, 27).map { LocalDate.of(2026, 10, it) }.toSet()
        for ((i, date) in dates.withIndex()) {
            if (date in seededDays || date in octoberDays || i % 6 == 5) continue
            val day = cycleDay(date)
            val base = when {
                day <= 2 -> 1
                day <= 5 -> 2
                day in 10..15 -> 4
                day >= 25 -> 2
                else -> 3
            }
            val movedBonus = if (workouts.any { it.date == date }) 1 else 0
            val wobble = listOf(0, 0, -1, 1, 0, 0, -1)[i % 7]
            container.journal.setMood(date, Mood.entries[(base + movedBonus + wobble).coerceIn(0, 4)])
        }
        seedSignals(container, dates)
    }

    /**
     * Life signals for the same days: first unlock, screen time and rain, a little later and
     * wetter on lower-mood days, and how the words felt; a home so weather is on.
     */
    private suspend fun seedSignals(container: AppContainer, dates: List<LocalDate>) {
        val moods = container.journal.observeMetaBetween(dates.first(), dates.last()).first()
            .mapNotNull { m -> m.mood?.let { m.date to it } }.toMap()
        container.lifeSignalsPrefs.setHome(-6.2, 106.8, 200)
        val phone = dates.mapIndexed { i, date ->
            val low = (moods[date]?.score ?: 3) <= 2
            com.onedayonesecond.data.PhoneDay(
                date = date,
                firstUnlockMin = if (low) 9 * 60 + 20 + (i * 7) % 50 else 6 * 60 + 40 + (i * 11) % 45,
                pickups = 40 + (i * 13) % 60,
                screenMin = 150 + (i * 29) % 200 + if (low) 60 else 0,
                rainMm = when {
                    i % 4 == 0 -> 0f
                    low && i % 3 == 0 -> 8f + i % 10
                    i % 5 == 1 -> 2f
                    else -> 0f
                },
                tempC = 27f + (i % 5),
                wordsPerMin = 120f + (i % 30),
            )
        }
        container.lifeSignals.savePhoneDays(phone)
        container.lifeSignals.setEmotionDays(
            moods.mapValues { (_, mood) ->
                when (mood) {
                    Mood.GREAT, Mood.GOOD -> com.onedayonesecond.data.Felt.CHEERFUL
                    Mood.NEUTRAL -> com.onedayonesecond.data.Felt.CALM
                    else -> com.onedayonesecond.data.Felt.TIRED
                }
            },
        )
    }

    /** The tags /tag would give this entry, stored against its words as they are. */
    private suspend fun tag(container: AppContainer, entry: Entry, themes: List<TagSet.Theme> = emptyList()) {
        val text = entry.text ?: return
        val lower = text.lowercase()
        fun has(vararg words: String) = words.any { it in lower }
        val topics = buildList {
            if (has("kerja", "refactor", "pr ", "bug", "meeting", "deadline", "deck", "sprint", "ngoding", "inbox", "klien")) add("Work")
            if (has("talk", "tech cantik", "rehearsal", "speaker", "slide", "presentasi")) add("Public speaking")
            if (has("ibu")) add("Family")
            if (has("tidur")) add("Sleep")
            if (has("comfort")) add("Comfort vs adrenaline")
            if (has("blog")) add("Writing")
        }.take(3)
        val habits = buildList {
            if (has("gym") && !has("skip gym")) add("Gym")
            if (has("jalan sore")) add("Walking")
            if (has("lari")) add("Running")
            if (has("renang")) add("Swimming")
            if (has("blog")) add("Writing")
        }
        val people = listOf("Raka", "Ibu", "Dinda").filter { it in text }
        container.journal.setTags(entry.id, TagSet(topics, habits, people, themes), TagHash.of(text)!!)
    }

    private suspend fun put(container: AppContainer, day: Day) {
        val date = LocalDate.parse(day.date)
        for ((time, text) in day.entries) {
            val put = container.journal.putEntry(
                Entry(
                    date = date,
                    createdAt = date.atTime(LocalTime.parse(time)).atZone(zone).toInstant().toEpochMilli(),
                    type = EntryType.WRITTEN,
                    text = text,
                    placeName = day.place,
                ),
            )
            tag(container, put)
        }
        container.journal.setMood(date, day.mood)
        container.journal.setPlace(date, day.place)
        if (container.repository.clipFor(date) == null) {
            container.repository.saveClip(date, clip(date, day), 1000, day.caption)
        }
    }

    /** A one-second portrait video of a coloured card with the day of the month on it. */
    private fun clip(date: LocalDate, day: Day): File {
        val image = File(context.cacheDir, "seed-${day.date}.png")
        val bitmap = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 720f, 1280f, day.color, Color.WHITE, Shader.TileMode.CLAMP)
            drawRect(0f, 0f, 720f, 1280f, paint)
            paint.shader = null
            paint.color = Color.WHITE
            paint.textSize = 220f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            drawText(date.dayOfMonth.toString(), 360f, 700f, paint)
        }
        image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val output = File(context.cacheDir, "seed-${day.date}.mp4")
        output.delete()
        val done = CountDownLatch(1)
        var error: Exception? = null
        instrumentation.runOnMainSync {
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) = done.countDown()

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        error = exportException
                        done.countDown()
                    }
                })
                .build()
            val item = MediaItem.Builder().setUri(Uri.fromFile(image)).setImageDurationMs(1000).build()
            transformer.start(EditedMediaItem.Builder(item).setFrameRate(30).build(), output.absolutePath)
        }
        check(done.await(60, TimeUnit.SECONDS)) { "Making the clip for ${day.date} timed out" }
        error?.let { throw it }
        return output
    }

    private companion object {
        private fun d(day: Int) = LocalDate.of(2026, 11, day)

        val THIS_WEEK = RecapLetter(
            howYouFelt = "The two gym days (Mon, Tue) were your best start; Wednesday, after four hours of sleep, was the lowest.",
            howYouFeltDays = listOf(d(16), d(17), d(18)),
            threads = listOf(
                RecapThread("Tech Cantik", "Slides until 1am on Wednesday, a rehearsal with Dinda on Thursday, the talk on Saturday.", listOf(d(18), d(19), d(21), d(22))),
                RecapThread("Raka's PR", "Asked for on Tuesday, still pushed back on Thursday.", listOf(d(17), d(19))),
                RecapThread("Comfort or adrenaline", "Friday's walk at GBK, and again on Sunday with the speaker offer.", listOf(d(20), d(22))),
            ),
            wins = listOf(DatedNote("Deadlift PR at 80 kg", d(17)), DatedNote("Gave the talk at Tech Cantik", d(21))),
            stillOpen = listOf(DatedNote("The checkout bug still has no known cause", d(18))),
            note = "You were scared of the stage on Wednesday and on it by Saturday, hands shaking for two minutes and then fine. " +
                "Raka's review kept sliding while the talk took the room.",
            question = "You wrote about comfort and adrenaline twice. Which one is the speaker offer?",
            tries = listOf(
                "Before saying yes to the next talk, write down what Saturday felt like after the first two minutes.",
                "Give Raka's review one fixed slot on Monday morning, before the gym.",
            ),
            bodyFinding = "Your gym days were your best ones",
            bodyLines = listOf(
                "You trained on Monday and Tuesday and felt good and great; Wednesday, with no workout and little sleep, was the lowest.",
                "Friday's walk at GBK came before a great Saturday.",
            ),
            summary = "The week opened with gym on Monday and a deadlift PR on Tuesday, and Raka asked for a review of the checkout PR before Friday. " +
                "That night you had sate with Ibu, who talked about her arisan and her tomatoes. " +
                "On Wednesday you barely slept after working on the Tech Cantik slides, and the checkout bug came back in production. " +
                "Dinda heard a rehearsal on Thursday and said the opening was too long. " +
                "You walked at GBK on Friday instead of the gym, gave the talk on Saturday, and wrote it up on your blog on Sunday.",
            stats = PeriodStats(daysKept = 7, daysWritten = 7, words = 260, averageMood = 26.0 / 7),
            previousStats = PeriodStats(daysKept = 4, daysWritten = 4, words = 55, averageMood = 3.5),
            hadEarlier = true,
            itemSummaries = listOf(
                ItemSummary(ItemSummary.KIND_TOPIC, "Work", "Raka's checkout PR review and the checkout bug that came back in production."),
                ItemSummary(ItemSummary.KIND_TOPIC, "Public speaking", "Slides for Tech Cantik, Dinda's rehearsal notes, and the talk on Saturday."),
                ItemSummary(ItemSummary.KIND_PERSON, "Raka", "Asked for a review of the checkout PR, and asked again on Thursday."),
            ),
            moodDrivers = MoodDrivers(
                good = listOf(
                    DriverBullet("You moved on 3 of them", DriverBullet.KIND_MOVED, "", 3),
                    DriverBullet("Public speaking came up on 2 of them", DriverBullet.KIND_TOPIC, "Public speaking", 2),
                ),
                harder = listOf(DriverBullet("Work came up on 2 of them", DriverBullet.KIND_TOPIC, "Work", 2)),
                goodDays = 4,
                harderDays = 2,
            ),
        )

        val OCTOBER_LETTER = RecapLetter(
            note = "October asked a lot of you: sprints, a client presentation, and a fever that took a whole day. " +
                "You kept coming back to one thing at a time.",
            summary = "Sprint planning opened the month, and a trip to Bandung with old colleagues broke it up. " +
                "A fever kept you home one day; the inbox was waiting after. The client presentation went well.",
            tries = listOf("Keep one quiet morning a week, like the run that started November."),
            bodyFinding = "Days you moved sat a little above your usual",
            bodyLines = listOf("Strength mornings came on most Mondays and Thursdays; the fever week had none."),
            hadEarlier = true,
            itemSummaries = listOf(
                ItemSummary(ItemSummary.KIND_TOPIC, "Work", "Sprint planning, a pile-up in the inbox after the fever, and the client presentation."),
                ItemSummary(ItemSummary.KIND_ACTIVITY, "Strength training", "Mostly Monday and Thursday mornings, none in the fever week."),
            ),
            moodDrivers = MoodDrivers(
                good = listOf(DriverBullet("You moved on 2 of them", DriverBullet.KIND_MOVED, "", 2)),
                harder = emptyList(),
                goodDays = 4,
                harderDays = 1,
            ),
        )

        val YEAR_LETTER = OCTOBER_LETTER.copy(
            summary = "The year turned in the autumn: sprints and a fever in October, then the Tech Cantik talk in November.",
            itemSummaries = listOf(
                ItemSummary(ItemSummary.KIND_TOPIC, "Work", "Sprints, a client presentation and Raka's reviews, most weeks from October on."),
                ItemSummary(ItemSummary.KIND_PERSON, "Raka", "Code reviews, from October."),
            ),
        )

        val OCTOBER = listOf(
            "Sprint planning, terus ngoding sampai sore.",
            "Ke Bandung sama anak-anak kantor lama. Dingin tapi seru.",
            "Demam, izin kerja, tidur seharian.",
            "Balik kerja, inbox numpuk. Satu-satu aja.",
            "Presentasi ke klien lancar. Bos bilang good job.",
        )
    }
}
