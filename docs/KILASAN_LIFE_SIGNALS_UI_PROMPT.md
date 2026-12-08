# Kilasan: Life signals UI (build brief for Claude Code)

Source: https://claude.ai/artifact/HNKRVyvutDahyi4gubLS7o (2026-12-08)

Build the UI for the Life signals feature in the Android app. Data and logic are in `KILASAN_LIFE_SIGNALS_PROMPT.md` and `KILASAN_CYCLE_WORKOUTS_PROMPT.md`. This brief only says how it looks and where it lives. If the two disagree on data or rules, the earlier briefs win. If they disagree on looks, this brief wins.

## Source of truth

The design canvas "Kilasan" (artifact `L9grcGqcfBxgxZ3x56j16T`). Boards to match: Day page, Sheet, Topics to track, Set my home, Settings, Recap week / month / year. All numbers on the boards are sample data. Follow `KILASAN_DESIGN_SYSTEM.md` for colors, type, spacing and components. No new colors, no emoji, no shadows, one filled Rose button per screen.

Copy rule for every screen below: labels only. No explanatory sentence under a heading, no legend lines, no "Counted on your phone" notes. Keep only the two safety lines (cycle: estimates, not for planning pregnancy; correlation is not cause) at the end of a recap.

## One place for topics and signals

"Topics to track" is the only screen for both. Settings has one row for it ("Topics to track"). There is no separate Life signals screen and no separate "What goes with your mood" screen.

Topics to track, top to bottom:

1. Suggested from your writing (unchanged).
2. You track N (unchanged). This list is the activity list: Work, Reading, Film photography, Tired, Cooking, Travel, plus the automatic Went out and Saw people. The Day chips and the Sheet use this same list, nothing else.
3. Add a topic: name field, then **Tick it when** with two toggle chips, **both on by default**: "I write or say it" (text and voice notes) and "I am at that place" (detected from location; when on, show the link "Pick the place" which opens Set my home's picker). Filled Rose button "Add".
4. From your phone: switches for Phone use (first unlock, pickups, screen time), Weather (rain, temperature), Speech pace. Default on.
5. Home: row to Set my home ("Saved, 200 m around").
6. From your words and voice: "Tick topics from my notes", "Estimate how it felt" (shown apart from mood). Default on.
7. Recaps: "Show around-you rows".
8. Health Connect: one line, "Huawei Health, then Health Sync. Nothing else." Periods are the exception: Eza logs them by hand in Kilasan, so nothing about periods is read from Health Connect.
9. Delete life signals (Error color text button).

## Day page

Under the cycle and health lines, a "What happened" row of chips (40dp high, 8dp radius, 8dp gap):

- Ticked: Blush background, Rose check, 14sp 600 label. Unticked: Frame Line outline, Muted label.
- A last 40dp square "+" button opens the Sheet.
- Chips come from the tracked list. Auto ticks come from the writing/voice tagger and from location. The user can tick or untick by hand; a manual choice always beats auto (see MANUAL_ON / MANUAL_OFF in the data brief).

Sheet "What happened": bottom sheet, 28dp top radius, scrim 40% Plum Ink, drag handle. One switch row per tracked topic (52x32 switch, Rose when on, check in the thumb), link "Edit topics and activities" to Topics to track. No descriptions under the rows.

## Set my home

Map preview with a circle, segmented control 100 / 200 / 300 m (default 200), filled Rose "I am home now", text button "Remove my home". Stores one point and a radius, never an address. The same picker serves "Pick the place" for a topic.

## Week recap

In the existing day grid (112dp label column, 7 equal columns, hairline rows), add a group "Around you" after Your body:

- First unlock: mono 11sp, h:mm per day.
- Screen h: mono 11sp.
- Rain mm: mono 11sp; 0 shows a 4dp dot.
- Words felt: one small mood-face per day (from the emotion estimate).

No mood comparison in the week. The existing topic dots already carry "what happened".

## Month recap

Two new sections: Your cycle after Your body, and What goes with your mood before the letter.

**Your cycle** (replaces the old Cycle screen, which is deleted; every "Cycle day" link now opens the month recap):

- Heading is one sentence stating the finding.
- Strip: one cell per day of the month, colored by mood (rough darkest to great lightest, no-mood days hollow with a hairline). Above it, phase labels with a 4dp bar (Period, After period, Fertile window, Luteal). Estimated ovulation day has a 2dp Plum Ink outline.
- Phase rows: name and "moved X of Y d" under it, a mood track, days count. A phase with fewer than 3 days with mood shows "Too few days" instead of a track.
- One sentence on what came up most in the fertile window, then the safety line.
- Phase math is in `KILASAN_CYCLE_WORKOUTS_PROMPT.md`; do not change it.

**What goes with your mood** (subsections in this order):

1. Worth watching: per item two stacked mood tracks (with / without), e.g. Seeing people, Late first unlock (after 9:00 vs before 7:30), Rain (over 5 mm vs dry).
2. The next day: two faces with an arrow (usual then next day).
3. Little or no link: name and day count.
4. Too few days: name and "N of 5 d".
5. Words and voice: counts of Calm / Tired / Cheerful days, and "Matched your mood N of M d". Counts only, never used as drivers of mood.

Rules: a signal needs at least 5 days on each side in a month; no p-values in the recap.

**Mood track** (shared component): label column (96 to 132dp), 24dp pill track in Blush Tint, 1dp hairline at the user's usual mood (52.5%), 16dp dot at the average mood, **filled Rose above usual, hollow Muted 2dp below**, days count right (mono 12sp). Position = (average - 1) / 4. Usual = mean of all days with a mood in the period.

## Year recap

- Cycle: mood by phase across all complete cycles, and "Cycles in pixels" (one row per cycle, one cell per day, colored by mood, estimated ovulation outlined), moved from the deleted Cycle screen.
- What goes with your mood: same five subsections as the month, minimum 10 days on each side.
- Year-level cycle needs at least 3 complete cycles; otherwise show only the month-level view.

## Build order

1. Tracked list model shared by Day chips, Sheet and recaps (single source).
2. Topics to track screen with Tick it when (both defaults on) and the phone / home / words sections.
3. Day chips + Sheet, auto ticks wired to the tagger, manual override.
4. Set my home and the place picker.
5. Mood track component, then Month sections, then Year, then the Week grid rows.
6. Remove the old Cycle screen and repoint its links.

## Acceptance

- Topics, Day chips and Sheet always show the same list.
- A new topic has both "Tick it when" options on until the user turns one off.
- With phone or words signals off, their rows and sections disappear from the recaps; nothing shows an empty heading.
- A phase or signal below its day threshold shows "Too few days", never a guess.
- Every control has a name; dots, tracks and strips have text alternatives; nothing relies on color alone (filled vs hollow dot, labels on the strip).
- Touch targets at least 44dp for buttons and chips as drawn (40dp chips need 48dp hit area).
