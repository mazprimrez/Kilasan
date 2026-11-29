# Kilasan

Kilasan is an Android diary built around one second of video a day. ("Kilasan" is
Indonesian for a glimpse.) You record the day's second, add as much or as little as
you like around it (a few lines, a voice note, a photo, a page from your notebook)
and note how the day felt. Every week, month and year it gives you a recap: the
patterns it counted from your days, and a letter about them. At any time it can
stitch your seconds into a single video. With Health Connect it also knows when you
moved and when your period came, and it can show how your moods line up with your
cycle. And it keeps a reading log: the books you are reading, and what you thought
on which page.

Kilasan is made for personal use. It holds the things its author wanted to keep in
one place, which is why its contents are a bit random: a video diary, moods,
recaps, a year in pixels, workouts, a cycle and a reading log.

Everything is kept on your phone, and there is no account to make. Three things can
leave the phone, and each is your choice: a backup to your own Google Drive, the
features that need an AI model (typing out voice notes and notebook pages, tagging
entries with topics, people and activities, writing the recaps' summaries and
letters, and book summaries), and searching for a book, which sends what you typed
or the ISBN you scanned to Open Library. Health Connect data is read on the phone
and stays there; only the period days you mark yourself go into the backup.

## What it looks like

<img src="docs/screenshots/screens.png" width="720" alt="Three screens of Kilasan. Days: November as a sheet of small frames, one for each day, numbered underneath; days with a second show its still and the mood's face, missed days are dashed, today is outlined, and there is an Add today button. A day: the day's second with its mood, caption and place, then what was added around it: writing, a voice note and a notebook page. A letter: the week's recap, with a title, a quote from the week's entries, a frame for each day and what happened.">

These are the screens as designed, with made-up entries, not captures from a phone.
In the app the pink frames are stills from your own videos.

## What it is for

A diary is easy to start and hard to keep. One second of video is small enough to do
every day, including the days with nothing to say, and a whole year of them plays
back in about six minutes.

Kilasan is for:

- **Keeping a record of ordinary days** without it becoming a chore. The second is
  the only thing a day needs, and a reminder in the evening (8 pm unless you
  choose another time, or switch it off) asks for it only if it is still missing.
- **Saying more on the days that have more.** Write, talk, add photos, or
  photograph what you wrote on paper. Talking and handwriting are typed out for
  you, so everything ends up as words you can read back.
- **Looking back.** A recap of each week, month and year, a picture of the year's
  moods, how your cycle and your moods line up, and a reel of your seconds.

It was built for one person's own use, and it shows in a few places: there is one
language pairing it is tuned for (Indonesian mixed with English), and the AI
backend answers a single Google account.

## Where it is going

The secret long-term plan: turn Kilasan into my own personal big data. A dataset
with exactly one subject, and that subject is me.

Every day drops a few more rows in: a second of video, the words around it, a mood,
a place, the topics and people that came up, and, from Health Connect, workouts,
steps, active calories and period days. One day on its own is just a day. A few
years of them, though, start to answer the fun questions. What do my good weeks
have in common? Am I happier on gym days, or in the week after my period? Who do I
write about when things are going well? Did I really get less stressed this year,
or does it just feel that way?

So Kilasan keeps everything in a shape that can be counted, and does the counting
on the phone, not in someone else's cloud. The recaps and the cycle analysis are
the first things built on that pile of data. More will come as the years (and the
rows) pile up.

## What it can do

**Each day**

- Record up to five seconds and keep the best one, or pick a video already on the
  phone. One second per day; taking a day again replaces it.
- Give the second a caption, the day a mood (five faces, rough to great) and a
  place ("Kemang, Jakarta Selatan"; the coordinates are not stored).
- Add entries: writing, voice notes of up to five minutes, photos, photos of
  notebook pages, and pages drawn with the S Pen.
- Have voice notes, notebook pages and pen pages typed out. Speech is written word
  for word in the languages it was spoken in.
- Fill in past days, with a dot on the days that have videos in your gallery but
  no second yet.
- Undo: a deleted or replaced second waits in "Recently deleted" for 30 days.

**Looking back**

- A month calendar with a frame from each day's second, plus a drop on period days
  and a small icon on days you moved.
- A recap for each week, month and year, on one screen with Week / Month / Year
  tabs. In a fixed order: what happened in short, your mood (by weekday or by
  month), what you wrote about, how each topic felt, your body, the people you
  mentioned, when you write, where you were, the words you used most, and a short
  letter with something to try. Every number is counted on the phone; the model
  only writes the summary and the letter.
- While a week, month or year is still going, its recap shows a summary so far,
  written once a day, and says when the full recap arrives.
- Write a recap again from your entries as they are now (the old one comes back
  with Undo), and write recaps for past weeks and months in one go.
- The year in pixels: one cell per day in the colour of its mood, saved as a
  picture.

**Body and cycle** (all off until you switch it on)

- Connect Health Connect to read workouts, active calories, steps and periods from
  the apps you already use (a watch app, a cycle app). Kilasan never reads sleep.
- See the day's workout as an icon on the calendar and in the week's recap. Days
  you only wrote about ("abis renang", "gym pagi") get the icon too, when Health
  Connect has nothing that day.
- A health line on each day: "55 min strength training · 6,738 steps".
- Mark period days by hand, with a flow, if you don't use a cycle app. They are
  written to Health Connect so your other apps see them too.
- **Menstrual cycle** (under Year in pixels): how each phase felt, how much you
  moved in each, every cycle side by side in mood pixels, and what you wrote about
  in each phase. It is an analysis, not a tracker: phases are estimated from your
  periods and say so.
- **Your body** in each recap: the days you moved against your mood, your
  activities, active calories, and, if you want it there, your cycle phases.

**Reading**

- Keep a shelf: what you are reading now, with a bookmark and a progress bar, and
  what you finished this year. Find a book by title, author or ISBN, or scan the
  barcode on its back cover.
- Log a thought on a page: a few words, a voice note or a photo of the page. It can
  also show on that day's diary page, linking back to the book.
- Once a book has three thoughts, read a summary of how your thoughts went, with
  points you could build a review from. It quotes you, never the book, and it does
  not write the review.

**The reel**

- Stitch this year, the last 30 days or the last week into one video, with the
  date, caption and place drawn on each second, in a font and position you
  choose. Saved to `Movies/Kilasan`.

**Keeping it safe**

- Back up to a `Kilasan` folder in your own Google Drive, one folder per month,
  and restore from it on a new phone.

## How it works

```
 camera ─▶ trim ─▶ one second per day ──┐
 writing, voice notes, photos, pages ───┤
 mood, place ───────────────────────────┼─▶ kept on the phone ─▶ reel ─▶ Movies/Kilasan
 Health Connect: workouts, steps, ──────┘      │   │    │
   active calories, periods                    │   │    └─▶ your Google Drive (when you tap Back up now)
                                               │   └─▶ counted on the phone: recaps' numbers, cycle analysis
                                               ▼
              voice notes, notebook and pen pages, entries to tag, a period's entries
                                               │
                                               ▼
                       the backend (Cloud Run) ─▶ Gemini Flash-Lite
                                               │
                                               ▼
               typed-out words, tags, summaries and letters, back on the phone
```

- **The second.** The camera records up to five seconds, and the trim screen picks
  which one-second window to keep. That second is re-encoded to one fixed format, so
  that any two days can later be joined without re-encoding trouble, and stored in
  the app's private storage under its date.
- **The journal.** Entries, moods and places live in a database on the phone, with
  voice notes, photos and pen pages as files beside it. An entry is saved on the
  phone before anything else is attempted, so nothing below can lose one.
- **Typing out.** A voice note, a photo you mark as a notebook page, or a pen page
  is sent to a small backend, which asks Google's Gemini Flash-Lite model for the
  words and sends them back. Ordinary photos are never sent. Offline, the entry
  waits and is retried by itself.
- **Tags.** Each entry with words is sent to the backend once to be tagged with its
  topics ("Work"), people ("Raka") and activities ("Swimming"), in the background
  and only online. Tags count only while the entry's words are unchanged. When the
  tagging rules get better, every entry is tagged again by itself, and the old tags
  keep counting until then.
- **Recaps.** Everything you see as a number (topics, moods, people, places, words,
  your body, your cycle) is counted on the phone from your entries, moods, tags and
  Health Connect. A job runs early each morning and writes whichever recap is due,
  the day after its period ends: the week's on Monday, the month's on the 1st, the
  year's on 1 January. It sends that period's entries and numbers to the backend,
  which returns the summary and the letter. A period needs three days with an entry.
  The quote can paraphrase or combine your own words, never invent new ones.
- **Health Connect.** Read on the phone, once a day and whenever the app opens,
  from the day you connected it. Workouts, steps and active calories are a copy
  that is never backed up. Period days come from your cycle app; the ones you mark
  in Kilasan are written back to Health Connect.
- **The backend** is a FastAPI service on Cloud Run ([backend/](backend/README.md)).
  It holds no data. It answers one Google account only: the app sends proof of who
  is signed in with each request, and Google confirms it. The model is named by one
  setting, so moving to a newer one is a one-line change. Without a backend
  configured, nothing is sent and the features that need it simply say so.
- **Books.** Search goes straight from the phone to Open Library, which is free and
  needs no key; covers come from there too. Barcodes are read on
  the phone. Books and thoughts live in the same database as the journal. A book's
  summary is written by the backend from your thoughts only, and kept until you
  add or delete a thought.
- **The reel** is built on the phone. The text is drawn as the reel is made and the
  stored seconds are never changed, so it can be made again differently at any time.
- **Backup** copies plain files to your own Drive, and the app can only see the
  files it put there itself.

More detail: [docs/JOURNAL_BACKEND.md](docs/JOURNAL_BACKEND.md) (the backend and what
is sent to it), [docs/DRIVE_BACKUP.md](docs/DRIVE_BACKUP.md) (the backup),
[docs/MEDIA_PIPELINE.md](docs/MEDIA_PIPELINE.md) (recording, trimming and stitching),
and [JOURNAL_DESIGN.md](JOURNAL_DESIGN.md) (the design the journal was built from).

## The screens

Four tabs at the bottom: **Days**, **Recaps**, **Books**, **Reel**.

```
Days (calendar)
  ├─ tap a day ──▶ Day page ──⋯──▶ Replace / Move to another day / Caption / Place / Delete
  │                  ├─ the second, playable ── mood ── period ── place
  │                  ├─ cycle line ──▶ Period sheet (on a period day) / Menstrual cycle
  │                  ├─ health line: workout and steps from Health Connect
  │                  └─ entries: written, voice note, notebook page, pen page, photos
  └─ Add to today ──▶ Record ──▶ Camera ──▶ Trim ──▶ Day page ("saved", Undo)
                      │            └─ or pick an existing video (gallery / Google Photos)
                      └─ Write / Voice note / Photo / Draw with S Pen / Period
Recaps (one page per year, swipe between years)
  ├─ the year's recap ── Year in pixels ──▶ Download PNG
  ├─ Menstrual cycle ──▶ Your cycle and mood (Turn on, when it is off)
  └─ months, opening out into weeks ──▶ Recap (Week / Month / Year tabs)
Books
  ├─ + ──▶ Add a book (search / scan the barcode / add by hand) ──▶ "added", Undo
  ├─ Reading now ──▶ Book page ──⋯──▶ Mark as finished / Edit book / Change cover / Remove book
  │    │               ├─ your thoughts, by page ──▶ Summary and review ideas ──▶ Start my review
  │    │               └─ Add a thought ──▶ Log a thought
  │    └─ "Log a thought" on each row ──▶ Log a thought (that book)
  └─ Finished this year ──▶ Book page
Reel
  ├─ range: Year / 30 days / Week
  ├─ Text on each second ──▶ its page (date, caption, place, font, position)
  ├─ Google Drive backup ──▶ its page (a folder per month)  ◀── Restore
  └─ Make my reel ──▶ saved to Movies/Kilasan
Settings (the gear on every tab)
  ├─ What letters call you · when letters arrive
  ├─ Daily reminder (on / off, and at what time)
  ├─ Text on each second · the range a reel starts with
  ├─ Tag entries with a place (on / off)
  ├─ Health: Health Connect · Workout next to your mood · Health line on each day
  │          · Cycle in your recap · Use your cycle in letters · Delete period days marked here
  ├─ Recaps: write recaps for past weeks and months · Show people in Recap · tags
  ├─ Google Drive backup
  └─ Recently deleted · About Kilasan (where book data comes from)
```

## In the code

On the phone, a second is `filesDir/clips/<date>.mp4` with a Room row keyed by date.
Journal media (voice notes, photos, pen pages) lives in `filesDir/journal/`, book
covers and thoughts' media in `filesDir/books/`, and deleted seconds wait in
`filesDir/trash/`.


| Path | What lives there |
| --- | --- |
| `data/` | Room entities, DAOs, database and migrations, repositories, file paths |
| `journal/` | Recap periods and rules, recap writing, the summary so far, typing out and tagging entries; everything the recaps count (`PatternsCalculator`, `BodyPatterns`, `Moving`) and the cycle (`CycleCalculator`, `CycleAnalysis`), with their sentences |
| `health/` | Health Connect: reading workouts, steps, active calories and periods, writing period days, the sync |
| `books/` | Book search (Open Library), ISBNs, adding books and thoughts, the book summary |
| `ai/` | The client for the AI backend |
| `location/` | The place line: one location fix per entry, turned into a short name |
| `media/` | Trim, compile, gallery scan/import/export, Transformer plumbing |
| `backup/` | Google Drive sign-in, Drive HTTP calls, folder layout, backup/restore logic |
| `ui/camera/` | CameraX capture, front/back switch |
| `ui/trim/` | 1-second window picker with looping preview |
| `ui/theme/` | Palette, type scale, line icons, mood faces, shared components, the message bar |
| `ui/nav/` | Routes, the navigation host and the tab bar |
| `ui/home/` | Days tab: month calendar; the Recently deleted page |
| `ui/day/` | Day page, Add sheet, move dialog, write / voice / pen screens |
| `ui/recaps/` | Recaps tab, the Recap screen and its sections (Your body included), year in pixels |
| `ui/cycle/` | Menstrual cycle (Your cycle and mood), the Period sheet |
| `ui/body/` | Shared pieces for the body: the mood track rows, activity icons |
| `ui/books/` | Books tab, Add a book and the barcode scanner, book page, Log a thought, summary |
| `ui/about/` | About page, with the credit for book data |
| `ui/reel/` | Reel tab (uses the view models in `ui/compile/` and `ui/backup/`) |
| `ui/settings/` | Settings (the gear on every tab), the pages for the reel's text and the Drive backup, and the Health Connect explanation page |
| `ui/compile/` | Range selection, stitching, export; the preview of text on a frame |
| `ui/backup/` | Drive backup state |
| `ui/gallery/` | One day's gallery videos, to pick from |
| `work/` | Daily reminder; nightly recaps; typing out and tagging entries once back online; the daily Health Connect read; covers and book summaries once back online |

Architecture is MVVM with a hand-rolled `AppContainer` for dependencies. No DI
framework — the graph is a couple of dozen objects.

See [docs/MEDIA_PIPELINE.md](docs/MEDIA_PIPELINE.md) for why Media3 Transformer
rather than FFmpeg, and why clips are normalised on the way in. Building the app
from source is covered in [docs/BUILDING.md](docs/BUILDING.md).

## Behaviour in detail

### The second

- **One clip per day.** Date is the primary key; re-recording a day replaces it.
- **Nothing is deleted on the spot.** Deleting a second (the ⋯ menu on its day),
  taking a day again, or moving a second onto a day that already has one all send
  the old video to a trash folder. A message offers Undo straight away; after that
  it is listed under "Recently deleted" in Settings, from where it can be put
  back, for 30 days. Only then, or with "Remove for good" there, is the file
  really gone. Writing and photos are never touched by deleting a second.
- **Backfill works.** Tapping any past day opens its page, which offers to record
  that day's second. Future days are not tappable.
- **Audio is optional.** Denying microphone permission still records; silence is
  inserted at compile time so the reel stays in sync.
- **The reminder is conditional.** The worker fires daily at the time set in
  Settings (20:00 local unless changed) and only notifies if that day has no clip
  yet. It can be switched off there.
- **Move a second to another day.** ⋯ on the day page, then "Move to another day".
  Type the day ("15 Nov 2026", "15/11/2026", or "15 Nov" for the most recent one)
  or pick it from the calendar, where a dot marks days that already have a second.
  Days after today cannot be chosen and the dialog says why. Choosing a day that
  has a second shows what is there, by its caption, before anything happens; the
  button then reads "Move and replace", and the replaced second goes to Recently
  deleted. Cancel has the focus when the dialog opens. The next Drive backup also
  removes the old day's copy from Drive (see `docs/DRIVE_BACKUP.md`), so a restore
  does not bring the clip back on the wrong day.
- **Thumbnails.** A day with a clip shows a frame from the middle of that clip, in
  portrait. Pictures are made on demand, a few at a time, and kept in a small
  memory cache (not on disk), so a month fills in over a moment after opening it.
  If a clip cannot be read the day keeps its plain blush tile.
- **Captions.** Up to 80 characters per second, typed on the trim screen or later
  from the day's ⋯ menu. It is shown on the day page and, on the reel, drawn above
  the date, wrapped over at most three lines; a caption that would not fit ends
  with "…". Taking a day again, or moving its clip to another day, keeps the
  caption. Saving it empty removes it. Captions are backed up too, in a small
  `captions.json` file in the Drive folder (see `docs/DRIVE_BACKUP.md`).
- **Use an existing video.** "Gallery" on the camera screen opens Android's Photo
  Picker (gallery, plus Google Photos where the phone supports it; no storage
  permission needed). The chosen video is copied into app cache and goes through
  the same trim step as a recording, and lands on the day you opened, so it also
  works for backfilling past days. Videos must be 1 second to 5 minutes and under
  1 GB. Landscape videos are centre-cropped to the portrait frame, and the trim
  preview shows that crop.
- **Past days highlighted from your gallery (opt-in).** "Find videos for missed
  days" on the Days tab asks Android for permission to read the gallery index, then
  puts a dot on every day that has videos but no clip yet. Such a day's page offers
  "Choose from N videos of this day", which lists them with thumbnails; picking one
  goes to the usual trim step. Only dates and lengths are read to build the
  highlights — nothing is copied until you pick a video, and nothing leaves the
  phone. The permission is never requested at launch, and on Android 14+ you can
  share just some videos. A video's day is its capture time, or the file's
  modified time if the capture time is missing (common for downloaded or chat-app
  videos), in the phone's time zone. Reels exported by this app are ignored.
- **Front camera.** The camera screen shows a switch button when the device has
  both cameras. It is locked while recording. Front-camera clips are saved
  unmirrored, as other people would see you.
- **Tap to focus.** Tapping the camera preview focuses (and sets exposure) at that
  point and shows a ring there: white while it works, red if the camera could not
  lock. The camera drops back to continuous autofocus by itself after a few
  seconds. The app has to forward taps to the camera itself, because CameraX only
  does this automatically when driven through a `CameraController`, which this
  app does not use. Focus has a physical limit: the main lens of the phone this
  was built on cannot focus closer than about 10 cm.

### The journal

- **Entries.** A day can have any number of entries: writing, voice notes (up to
  five minutes), photos, notebook pages and pen pages. They are listed on the day
  page under the second, oldest first, each with its time and kind. Photos chosen
  together are shown as one row. An entry is saved on the phone before anything
  else is attempted.
- **Typed out for you.** A voice note, a photo marked "It's a notebook page" and a
  pen page have their words typed out by the AI backend. The voice note can be
  played the moment it is saved; its text follows. Offline, the entry says so and
  is retried by itself once the phone is back online, or at once with "Try now".
  Ordinary photos are never sent anywhere. The typed-out words can be corrected,
  or typed by hand, from the entry's ⋯ menu.
- **Mood.** Five line-drawn faces, from rough to great. Today's page asks "How was
  today?" until one is chosen; any day's face can be tapped to change or remove it.
- **Place.** The first time something is added, the app asks for location. With it,
  each entry made today and each second saved today gets a short place name
  ("Kemang, Jakarta Selatan") from one location fix; the coordinates are not
  stored and nothing is tracked in between. A day's place can be changed or
  removed from its ⋯ menu. Without the permission, place lines are simply left out.
- **Recaps.** One screen for each week, month and year, written the day after it
  ends (Monday, the 1st, 1 January). Its sections are counted on the phone and
  never rest on fewer than two days; a comparison with the period before uses the
  same span ("1–16 Oct" against "1–16 Nov"); moods are averages and never "mostly";
  and wherever a mood sits next to something else, the page says that happening on
  the same day doesn't prove one caused the other. The model writes only the title,
  the quote, the summary, the letter and something to try. A period needs at least
  three days with an entry. A period still going shows its summary so far.
  See [docs/JOURNAL_BACKEND.md](docs/JOURNAL_BACKEND.md).
- **Moving.** Health Connect first, your writing as the fallback: a day with a
  workout uses it; a day without one uses the activities in your entries' tags; both
  count when they name different activities; and a more specific word of yours
  ("freediving") replaces Health Connect's ("swimming") and keeps its minutes.
- **Year in pixels.** One column per month, one row per day, each cell the colour of
  that day's mood. "Download PNG" saves a 1080 × 1920 picture to Pictures/Kilasan.
- **Messages.** "Today's second is saved." and its like stay for at least ten
  seconds, wait while they are being touched or have keyboard focus, can be closed
  by hand, and are announced politely by screen readers without taking focus.

### Body and cycle

- **Off by default.** Every switch in Settings → Health starts off, and the
  Health Connect permissions are asked for only from there (with a page that says
  what is read, what is written and where it goes).
- **Periods.** From your cycle app through Health Connect. A day you mark in
  Kilasan counts only where Health Connect has no period within a week, so a cycle
  your cycle app knows is never changed by a hand mark. Tap the period row on a day
  to mark it, hold it (or tap the cycle line on a period day) for the Period sheet.
- **Estimates, not tracking.** Cycle length is the average of your last six
  complete cycles (28 until there are two); ovulation is estimated 14 days before
  the next period, the fertile window is the five days before it plus that day.
  Phases are counted only in complete cycles and on days with a mood. Don't use any
  of it to plan or avoid a pregnancy.
- **No sleep.** Kilasan never asks for or reads sleep data.

### Books

- **The shelf.** "Reading now" lists each book with its cover, where the bookmark
  is, and a "Log a thought" link of its own. "Finished this year" is a grid of
  covers; earlier years are behind a button. An empty shelf says so and offers
  "Add a book".
- **Adding a book.** Search by title, author or ISBN, or scan the barcode on the
  back cover; only ISBN barcodes are accepted, so a price sticker is ignored. Each
  result is one edition, with its publisher, year and page count, because progress
  depends on the right one. Results come from Open Library, with the title you
  typed first; a page count it gives for
  all editions of a book is shown as "about 322 pages" and can be corrected under
  "Edit book". When search finds nothing, has no connection or is not
  answering, the screen says which and offers adding by hand, with a photo of the
  cover. A book with an ISBN and no cover gets one once the phone is online; until
  then, and if none is found, its title is printed on a plain cover.
- **Thoughts.** A thought belongs to a page. The page field starts on the page
  after the bookmark. Saving moves the bookmark only forward; it can be moved back
  under "Edit book". A thought can have a photo of the page or a voice note. A
  voice note with no typed words is typed out like a diary voice note; typed words
  are always kept as they are. Closing "Log a thought" keeps what was started, per
  book. A logged thought's page and words can be corrected from its ⋯ menu on the
  book page; if a mistyped page had put the bookmark too far on, correcting it
  brings the bookmark back to the furthest page thought about.
- **In the diary.** With "Also show it in today's diary" on, the thought appears on
  that day's page as "21:10, from Laut Bercerita, page 214" and opens the book. It
  is not copied: it stays the book's, is changed or deleted there, and does not
  count as a diary entry for recaps.
- **Summary and review ideas.** Needs three thoughts with words. It is kept until a
  thought is added or deleted, then written again when next opened. The quote is
  checked on the phone against your thoughts, and a line you copied out of the book
  in quotation marks is never shown as your quote. "Start my review" opens today's
  write screen with the ticked points as starting lines; the review is saved as an
  ordinary diary entry.

### The reel and the backup

- **One button.** "Make my reel" stitches the chosen range and saves the result to
  Movies/Kilasan in one go; the finished reel can be played on the Reel tab.
- **Text on each second.** Date, caption and place can each be switched on or off.
  The text is drawn when the reel is built; the stored clips themselves are never
  modified, so the switches can be flipped and the reel made again at any time.
  The place is the day's place, on one line under the date.
- **Text style.** "Change style" opens a dialog with a live preview to pick the
  font (seven built-in Android families), the side (left, center, right) and the
  edge (top or bottom) for the text as a block. The default is the original
  bottom-left. There is no background box; a soft shadow keeps the white text
  readable on bright footage. The choice is remembered, and changing it discards a
  reel that is already built.
- **Drive backup is opt-in and manual.** Nothing is uploaded until you tap
  "Back up now". Clips go up as ordinary `.mp4` files, unencrypted, so anyone with
  access to your Google account can watch them. They are filed one folder per
  month: `Kilasan/2026-11/2026-11-07.mp4`. Each day's journal goes beside its
  clip: a small JSON file with the mood, place and entries, and the entries' voice
  notes, photos and pen pages, and the period days you marked in Kilasan; recaps are
  saved too. Nothing read from Health Connect is backed up. Books go in `Kilasan/books/`,
  each with its cover and its thoughts. It only ever sees files it
  created (`drive.file` scope). A dropped connection is retried automatically, the
  screen stays on during a backup, and a run that still fails can simply be tapped
  again: it skips what is already uploaded and carries on.
- **Restore from Drive** adds days that are in Drive but missing on the phone
  (for a new phone) and never overwrites a day already present. For the journal,
  "missing" means the phone has no mood, place or entry at all for that day. Books
  that are in Drive and not on the phone come back too.
