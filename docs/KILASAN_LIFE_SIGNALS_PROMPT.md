# Kilasan: Life signals data (build brief for Claude Code)

Source: https://claude.ai/artifact/H2YgKse4gu1g6sHW3k4cyp (2026-12-08)

## Scope and rules

This brief defines the data and rules behind the Life signals screens. `KILASAN_LIFE_SIGNALS_UI_PROMPT.md` says how they look. `KILASAN_CYCLE_WORKOUTS_PROMPT.md` keeps the phase math (`CycleCalculator`).

- Data brief wins on data and rules. UI brief wins on looks.
- This brief wins over the cycle brief on one point: periods are logged by hand in Kilasan and are never read from Health Connect.
- Everything is computed on the phone and stored in Room. Nothing here is sent to the backend except the existing recap text.
- Every signal has a switch. Off means no collection and no rows or sections in recaps. Data already stored stays until "Delete life signals".
- Permissions are asked when the switch is first turned on, not at install.

## Tracked topics and ticks

One list feeds the Topics screen, the Day chips, the Sheet and the recaps.

```kotlin
@Entity(tableName = "tracked_topics")
data class TrackedTopic(
    @PrimaryKey val id: String, val name: String,
    val builtIn: Boolean,            // Went out, Saw people
    val tickOnWords: Boolean = true, // "I write or say it"
    val tickOnPlace: Boolean = true, // "I am at that place"
    val placeLat: Double?, val placeLng: Double?, val placeRadiusM: Int?
)

enum class TickState { AUTO, MANUAL_ON, MANUAL_OFF }

@Entity(tableName = "day_ticks", primaryKeys = ["date", "topicId"])
data class DayTick(val date: LocalDate, val topicId: String, val state: TickState, val evidence: String?) // WORDS, PLACE or null
```

- A topic is ticked on a day when `MANUAL_ON`, or when `AUTO` has evidence (words or place). `MANUAL_OFF` is never ticked.
- A manual choice always wins. The tagger and the place check never overwrite `MANUAL_ON` or `MANUAL_OFF`. Tapping a chip sets a manual state; there is no way back to `AUTO` except "Reset to automatic" in the Sheet.
- Words evidence needs `tickOnWords`. Place evidence needs `tickOnPlace` and a saved place. Both default on for every new topic.
- A topic counts once per day, however many entries mention it.
- Built-in Went out: ticked on a day with an entry or clip located outside the home radius. Needs home saved. Built-in Saw people: ticked when the tagger finds a person in that day's entries.

## Phone, weather and speech signals

One row per day, written once the day is over (and refreshed while it is today).

```kotlin
@Entity(tableName = "phone_days")
data class PhoneDay(
    @PrimaryKey val date: LocalDate,
    val firstUnlockMin: Int?, // minutes after midnight
    val pickups: Int?, val screenMin: Int?,
    val rainMm: Float?, val tempC: Float?,
    val wordsPerMin: Float?   // speech pace
)
```

| Signal | Source | Rule |
|---|---|---|
| First unlock | `ACTION_USER_PRESENT` | First one after 04:00 local time |
| Pickups, screen time | `UsageStatsManager` (usage access) | Daily sum; null if access is not granted |
| Rain, temperature | Open-Meteo daily values | Looked up with the home point rounded to 2 decimals; no home, no weather |
| Speech pace | Voice note transcripts | Words divided by speaking minutes, day average |

- Missing data stays null. Never fill a gap with a guess.
- Switches in Topics to track: Phone use, Weather, Speech pace. Each controls its own columns.

## Home and places

- Home is one point and a radius: `homeLat`, `homeLng`, `homeRadiusM` (100, 200 or 300, default 200). No address, no reverse geocoding, no place names.
- A topic place uses the same three fields on the topic and the same picker.
- Location comes only from entries and clips Eza records. No background location tracking.
- A day is at a place when any located entry or clip that day falls inside the radius (haversine distance).
- Home is left out of the Drive backup.

## Words and voice

- The tagger that already sorts entries into topics also ticks `AUTO` topics when `tickOnWords` is on.
- Emotion estimate: one label per day, Calm, Tired or Cheerful, or none. Stored in `emotion_days(date, label)`. It comes from the same recap call as the tagger and adds no extra data sent.
- The estimate is shown apart from mood. It is never a driver in "What goes with your mood", never edits mood, and never changes a mood average.
- "Matched your mood": a day matches when Cheerful meets good or great, Calm meets neutral or good, and Tired meets rough, bad or neutral. Keep these pairs as constants in one file.
- With "Estimate how it felt" off, the Words felt row and the Words and voice section disappear.

## Periods and Health Connect

- Periods are logged by hand in Kilasan (the drop on the Day page and the Log period sheet). They live in `period_days` and in the Drive backup.
- Kilasan does not read or write `MenstruationPeriodRecord` or `MenstruationFlowRecord`. Remove `READ_MENSTRUATION` and `WRITE_MENSTRUATION` from the permissions, and the "only when Health Connect has no period" logic from the cycle brief. The period row on the Day page is always editable.
- Other Health Connect data (workouts, active kcal, steps) comes only from Huawei Health first, then Health Sync. Filter by data origin and ignore every other app. Check the package names on the device before shipping.
- If neither source has data for a day, show nothing for it.

## Recap numbers

- Usual mood is the mean mood of all days with a mood in the period. A dot sits at (average − 1) / 4. Averages round half up.
- A signal needs at least 5 days on each side in a month, and 10 in a year. The week has no comparison.
- Splits: Seeing people (ticked vs not), Late first unlock (after 9:00 vs before 7:30, days between are left out), Rain (over 5 mm vs 0 mm).
- Worth watching: the two averages differ by 0.25 mood points or more. Little or no link: they differ by less. Too few days: show "N of 5 d", never a guess.
- The next day: for the strongest Worth watching item, average mood of the day after its days, against usual.
- Cycle: a phase needs at least 3 days with a mood. Year-level cycle views need at least 3 complete cycles.
- No p-values, no "significant". Correlation is not cause stays as the closing line.

## Privacy, delete and acceptance

- Phone, weather, home and place data never leave the phone. The backend sees only the recap text it already gets.
- Delete life signals (confirm dialog, no undo) removes `phone_days`, `emotion_days`, home, topic places and every `AUTO` tick. Topics, entries and manual ticks stay.
- Acceptance:
  - A `MANUAL_OFF` tick stays off after the tagger runs again.
  - A new topic has both tick options on.
  - A missing signal is null, not zero.
  - With a switch off, its rows and sections are gone from recaps, with no empty headings.
  - Unit tests cover tick resolution, the 5 and 10 day thresholds, the 0.25 rule and the matching pairs.
