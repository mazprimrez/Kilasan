# The journal's AI backend

Four things in the journal need an AI model: writing out voice notes, typing out
notebook photos and pen pages, writing the weekly, monthly and yearly recaps, and
writing a book's summary and review ideas from the thoughts logged while reading it.
The design names the model (Gemini Flash-Lite) and says it is reached **through a
backend**, so nothing that can reach the model ships inside the app.

The backend is in [`backend/`](../backend/README.md): a FastAPI service for Cloud Run
that calls Gemini through Vertex AI as its own service account. How to test and
deploy it is in its README. Until a backend's address is set in the app, the app says
so in plain words (see "Without a backend") and everything else works.

## The model

All the endpoints use one model, named by one setting on the backend: the
environment variable `GEMINI_MODEL`, which defaults to `gemini-3.5-flash-lite`.
Moving to a newer model is changing that value; the command is in the backend's
README.

## Pointing the app at it

In `local.properties` (not committed):

```
journal.backend.url=https://your-backend.example.com
```

It ends up in `BuildConfig.JOURNAL_BACKEND_URL`. Nothing secret is built into the app.

## Who may call it

Only one Google account, named in the backend's `ALLOWED_EMAIL`. Every request
carries `Authorization: Bearer <token>`, where the token is one of:

- a **Google access token**, which is what the app sends. The backend asks Google
  whom it belongs to and which app it was given to, and lets it through only if it
  was given to this app (`GOOGLE_CLIENT_ID`, the app's Android OAuth client), belongs
  to the allowed account with a verified address, and has not expired;
- a **Google ID token** for the same client and account, checked against Google's
  public keys.

Anyone else gets 401 (no token Google vouches for) or 403 (another account).

The app gets its token in `ai/BackendAuth.kt`, the same way it gets one for Drive
(`backup/DriveAuth.kt`), asking only for the account's email address. The first time,
Google has to ask: the app shows "Typing out and letters need to confirm your Google
account once." with an **Allow** button. After that a token comes back with no screen,
which is what lets the nightly recap job run with the app closed. If the backend
refuses a token (they last an hour), the app asks Google for a fresh one and tries
once more.

Why an access token and not an ID token: on a real phone, the calls that return an ID
token without showing a screen either were refused by Google or belong to its
deprecated sign-in library, and the nightly job cannot show a screen. The Android
OAuth client is the one made for Drive backup (docs/DRIVE_BACKUP.md); no other client
is needed.

The client is `ai/BackendJournalAi.kt`, behind the `JournalAi` interface. Swapping in
a different service means writing another implementation of that interface and
changing one line in `AppContainer`.

## The contract

All are `POST`. A reply outside 200–299 is an error; its body may be
`{"error": "…"}`. The backend also answers each path without the `/v1` prefix.

The app treats 408, 429 and 5xx as "try again later" (the entry waits and is retried
by itself), and any other error as "failed" (the user gets a "Try again" button).
The backend chooses its statuses with that in mind:

| Status | When |
| --- | --- |
| 400 | An empty request, a recap request that is not a period with days, a summary request without a `through` day in the period, or a book summary request with fewer than three thoughts |
| 401, 403 | No Google token the backend accepts, or a token for another account |
| 413 | Over 10 MB of audio or image, or 2 MB of recap or book summary request |
| 415 | Not audio for `/transcribe`; not JPEG or PNG for `/extract-text` |
| 422 | The model could not read this file, or declined to |
| 429 | The model is busy |
| 500 | The model name or the service account's access is wrong. Retried by the app, so entries recover once the setting is fixed |
| 502 | The model's answer could not be used (cut short, not the agreed shape, a recap with no title, summary, note or anything to try, a blank period summary, a book summary with no title, summary or points) |
| 503 | The model could not be reached |

### `POST /v1/transcribe`

Body: the voice note, `Content-Type: audio/mp4` (AAC, mono, 64 kbit/s, at most 5
minutes, so about 2.4 MB).

Reply: `{"text": "What was said, as plain text."}`. Empty text is a valid answer.

The transcript is verbatim. The speaker mostly mixes Indonesian and English, and the
model is told to write each word in the language it was spoken in and never to
translate. Who does the transcribing is behind one function,
`transcribe(audio, mime_type)` in `backend/app/transcription.py`; using another
provider means rewriting that function only.

### `POST /v1/extract-text`

Body: one image, `Content-Type: image/jpeg` (a photo, longest side 2048 px) or
`image/png` (a pen page).

Reply: `{"text": "The handwriting or print on the page."}`. Line breaks are kept.
Empty text means nothing was written on the page.

### `POST /v1/recap`

Recap layout 2 (`schemaVersion: 2`). Body, `application/json`:

```json
{
  "schemaVersion": 2,
  "period": "week",
  "key": "week-2026-11-16",
  "start": "2026-11-16",
  "end": "2026-11-22",
  "name": "Eza",
  "language": "en-ID",
  "entries": [
    {
      "date": "2026-11-21",
      "weekday": "Saturday",
      "time": "16:50",
      "type": "WRITTEN",
      "text": "Akhirnya ngomong di Tech Cantik! Tangan gemeteran di 2 menit pertama, terus lancar.",
      "place": "Kemang, Jakarta Selatan"
    }
  ],
  "days": [
    {"date": "2026-11-21", "weekday": "Saturday", "mood": "GREAT", "place": "Kemang, Jakarta Selatan", "caption": "Tech Cantik!",
     "workouts": [{"activity": "Strength", "minutes": 45, "source": "health_connect"},
                  {"activity": "Walking", "minutes": null, "source": "writing"}],
     "activeKcal": 380, "steps": 11240,
     "phase": "LUTEAL", "cycleDay": 22}
  ],
  "body": {
    "usualMood": {"average": 3.4, "mood": "NEUTRAL", "days": 7},
    "moved": {"days": 4, "fromHealthConnect": 3, "onlyInWriting": 1, "healthConnectSince": "2026-06-03"},
    "movedVsOther": [
      {"label": "Days you moved", "days": 4, "averageMood": 3.9, "mood": "GOOD", "relative": "a little above your usual"},
      {"label": "Other days", "days": 3, "averageMood": 2.7, "mood": "NEUTRAL", "relative": "below your usual"}
    ],
    "activities": [{"activity": "Strength", "days": 3, "source": "health_connect"}],
    "activeKcal": [
      {"label": "over 350 kcal", "days": 2, "averageMood": 4.0, "mood": "GOOD", "relative": "above your usual"},
      {"label": "150–350 kcal", "days": 1, "averageMood": null, "mood": null, "relative": null, "tooFew": true}
    ],
    "cycle": {"completeCycles": 3, "phases": [
      {"phase": "LUTEAL", "days": 4, "averageMood": 2.9, "mood": "NEUTRAL", "relative": "a little below your usual"}
    ]}
  },
  "rows": {
    "topics": [{"name": "Work", "days": ["2026-11-16", "2026-11-17", "2026-11-19"]}],
    "activities": [{"name": "Gym", "days": ["2026-11-16", "2026-11-18", "2026-11-21"]}],
    "people": [{"name": "Raka", "days": ["2026-11-17", "2026-11-19"]}]
  },
  "moodDays": {"good": ["2026-11-18", "2026-11-21"], "harder": ["2026-11-17", "2026-11-19"]},
  "stats": {"daysKept": 7, "daysWritten": 7, "words": 412, "averageMood": 3.9},
  "previousStats": {"daysKept": 4, "daysWritten": 4, "words": 70, "averageMood": 3.5}
}
```

- `period` is `week`, `month` or `year`; `start` and `end` are the period's first and
  last day.
- `entries` are every entry of the period, oldest first. `type` is `WRITTEN`, `VOICE`,
  `NOTEBOOK_PHOTO`, `PEN` or `PHOTO`; `text` is the written text, transcript or
  typed-out page (empty for a photo), cut to 4000 characters for a week, 1500 for a
  month and 400 for a year. `place` may be `null`.
- `days` lists only days that have something: the mood (`ROUGH` … `GREAT` or `null`),
  place and the second's caption. Only when the user turned these on, a day may also
  have any of: `workouts` (each `activity`, `minutes` or `null`, and `source`:
  `health_connect`, or `writing` when it only comes from the day's tags), `activeKcal`
  and `steps` (Health Connect daily totals, may be `null`), and `phase` (`PERIOD`,
  `FOLLICULAR`, `FERTILE`, `OVULATION` or `LUTEAL`) with `cycleDay`, only when the user
  allows the cycle in letters. Any of them may be missing or `null`.
- `body` is `null`, or the phone's own stats for the period: the usual mood, how many
  days they moved and from which source (with `healthConnectSince`), mood on days they
  moved against other days, activities, mood by active-calorie band, and, with cycle
  tracking allowed, mood by cycle phase (`cycle`, or `null`). A group with fewer than 2
  days has a `null` mood and `tooFew: true`. The backend reads its keys loosely; the
  number check walks it generically.
- `rows` (optional) are the rows the phone shows in this recap, `topics`, `activities`
  and `people`, each with its `name` and the `days` it came up on. The model writes a
  line or two for each (`itemSummaries` in the reply). Names are matched exactly.
- `moodDays` (optional) are the `good` days (mood good or great) and the `harder` days
  (bad or rough). With `rows`, the model writes what each side's days had in common
  (`moodDrivers` in the reply).
- `stats` and `previousStats` are counted on the phone and only give the model
  context; the model is told never to repeat their numbers.
- **No sleep is read.** The old day fields `workout`, `sleepHours` and `cycle`, and the
  old top-level `previousThreads`, may still come from older app versions: they are
  accepted but not passed to the model, and nothing about sleep in `body` is either.

Reply:

```json
{
  "schemaVersion": 2,
  "title": "Minggu Tech Cantik",
  "quote": {"text": "Capek banget minggu ini, tapi akhirnya ngomong di Tech Cantik and it went fine.",
            "date": "2026-11-21", "days": ["2026-11-19", "2026-11-21"]},
  "summary": "The week opened with gym on Monday and a deadlift PR on Tuesday. ... You gave the talk on Saturday.",
  "note": "One short paragraph, without a greeting.",
  "tries": ["You wrote that the walk after the talk cleared your head. Try one on a weekday evening."],
  "body": {"finding": "Your most active days were your best ones",
           "lines": ["Your three strength days were all good ones; the quieter days were the ones you wrote about the launch."]},
  "itemSummaries": [
    {"kind": "topic", "name": "Work", "text": "The checkout review and a moved deadline; twice you stayed late to finish it."},
    {"kind": "person", "name": "Raka", "text": "Standups and the checkout review he asked for before Friday."}
  ],
  "moodDrivers": {
    "good": [{"text": "you went to the gym on both of them", "kind": "activity", "name": "Gym", "count": 2}],
    "harder": [{"text": "both had work deadlines in them", "kind": "topic", "name": "Work", "count": 2}]
  }
}
```

That is all the letter fills: the title, the quote, "… in short" (`summary`), "A note
for you" (`note`), "Something to try" (`tries`, one or two short suggestions drawn
from the entries, never a chore) and "Your body" (`body.finding` as the heading,
`body.lines` as up to two sentences), plus a line or two under each row
(`itemSummaries`) and what the good and harder days had in common (`moodDrivers`),
both empty (`[]` and `{"good": [], "harder": []}`) when `rows` or `moodDays` were not
sent. The old chapters (`howYouFelt`, `threads`,
`dayByDay`, `wins`, `stillOpen`, `question`) are gone from the reply.

`summary` is one paragraph of what happened, in time order, naming concrete days,
people and events, with no numbers, advice or judgement (3–6 sentences for a week, up
to 8 for a month or year). `body` ties mood to movement and, when sent, the cycle, as
patterns and never causes, with no diagnosis, medical claims, advice, calorie targets
or period predictions (see the prompt). Before it answers, the backend
(`backend/app/recap.py`):

- **parses** the model's answer with a Pydantic model. If it does not parse (or
  `title`, `note` or `summary` is blank, or there is nothing in `tries`) it asks once
  more with the errors fed back, then answers 502;
- **tidies the quote**: the quote is the period in the user's voice, paraphrased or
  combined from their lines, not necessarily word for word. Quotation marks around it
  are dropped, it is cut at a word past 280 characters, and `days` keeps only days with
  entries in the period; `date` is the claimed day if real, else the last real day it
  draws on, else the last day with entries. A missing or too short quote is replaced
  with a sentence picked from the entries;
- **checks every number in `body`**. The allowed numbers are every number in the
  request's `body` (values, and digits inside its strings, such as "over 350 kcal",
  "150–350 kcal" or a date), each day's workout `minutes`, `activeKcal`, `steps` and
  `cycleDay`, and the day of the month and the year of every date in the period. Each
  digit run in `body.finding` and `body.lines` is read with thousands separators
  ("11,240" is 11240; "11.240" may be either 11240 or 11.24) and decimals. A sentence
  with a number that is not allowed makes the backend ask once more, naming the
  sentences and numbers; if they are still there, just those sentences are dropped (a
  dropped finding becomes `""`). Number words ("three days") are not checked;
- **empties `body`** (`{"finding": "", "lines": []}`) when the request's `body` is
  `null` or missing, whatever the model wrote;
- cuts `tries` to 2 and `body.lines` to 2;
- **checks `itemSummaries`**: one per row at most (the first for each `kind` and
  `name`), only for a `kind` (`topic`, `activity`, `person`) and exact `name` that is in
  `rows`; whitespace squashed; a blank text, one over 200 characters, or one that
  mentions Health Connect is dropped. The prompt asks for one or two sentences (about
  140 characters) to "you", only from that row's days' entries, concrete, with no advice,
  judgement or feelings not written, nothing private about a person beyond the
  entries, and never the source of an activity;
- **checks `moodDrivers`**: each bullet is `{"text", "kind", "name", "count"}`, where
  `kind` is `topic`, `person` or `activity` (with `name` a row's exact name), `moved`
  (any movement that day, `name` `""`: an activity row's day or a day with `workouts`),
  or `phase` (`name` `period`, `follicular`, `fertile` or `luteal`, only when the
  request's days carry `phase`, that is with the cycle allowed in letters). A bullet is
  dropped when its text has a causal word (whole word, any case: because, caused, cause,
  made you, lifted, boosted, boost, led to, thanks to, helped), its kind and name are
  not one of those, its `count` is not the number of that side's days it is really on
  (recounted from `rows`, the days' `workouts` and `phase` against `moodDays`), or that
  count is under half the side's days rounded up (and, for a week, under 2). Repeats are
  dropped, and each side is cut to 3. A side with fewer than 2 days in `moodDays` is
  always `[]`. The prompt asks for 2–3 bullets a side worded as things that went
  together ("had", "came with", "came after"), never causes.

Nothing in `itemSummaries` or `moodDrivers` ever makes the backend ask again or fail
the recap: a bad item is only dropped. So one recap is still at most three model calls:
the first, one retry for the shape, and one for the numbers.

### `POST /v1/summary`

"November so far, in short": one paragraph for a week, month or year still in
progress, asked for again as the user writes more. Body: the same JSON as `/v1/recap`
(checked the same way), plus:

```json
{"soFar": true, "through": "2026-11-18"}
```

`through` is the last day the summary covers, from `start` to `end`, and at least one
entry must be on or before it; otherwise the answer is 400. Only the entries and the
days' `date`, `weekday`, `mood`, `place` and `caption` up to `through` reach the model;
`body`, the days' health fields, `stats`, `previousStats` and `previousThreads` are left
out.

Reply: `{"summary": "One paragraph of what has happened so far, in time order."}`.

The prompt is [`backend/prompts/summary.md`](../backend/prompts/summary.md): plain
English (quoted words may stay in their language), specific (names, places, topics
from the entries), neutral about days without entries ("the 4th and the 9th have no
entry"), no advice, no numbers other than dates, no medical claims, about 60–90 words
for a week and 90–140 for a month or year so far, written as an ongoing period. The
backend (`backend/app/summary.py`) squashes whitespace into one paragraph. A blank or
unreadable answer is asked for once more, then answered with 502. The usage log line
has `feature: "summary"`.

### `POST /v1/tag`

Gives entries the topics, habits, people and themes that Patterns counts. Body:

```json
{
  "entries": [
    {"id": 41, "date": "2026-11-17", "text": "Gym lagi, PR deadlift 80kg! Nggak nyangka bisa."},
    {"id": 42, "date": "2026-11-17", "text": "Standup tadi Raka minta review PR checkout sebelum Jumat."},
    {"id": 43, "date": "2026-11-17", "text": "Begadang lagi benerin app-nya, stayed up fixing the app again."}
  ],
  "topics": [
    {"name": "Work", "description": "The office, standups, reviews"},
    {"name": "Public speaking", "description": null}
  ],
  "vocabulary": {"habits": ["Gym"], "people": ["Raka", "Ibu"], "themes": ["Side projects"]}
}
```

- 1–20 entries, each with a unique integer `id` and non-blank `text` (cut to 4000
  characters). `vocabulary` lists the names already in use, most used first (up to
  300 per kind), so the same thing keeps one spelling. Anything else is a 400.
- `topics` (optional) is the user's tracked topic list: each a `name` and a
  `description` (or `null`, cut to 300 characters). Names are kept exactly as sent
  (only spaces at the ends trimmed). A `topics` that is not a list, or an item without a
  text `name`, is a 400. An empty list means nothing is tracked, so no entry gets a
  topic.
- With `topics`, `vocabulary.topics` is not used, and `vocabulary.themes` lists the
  themes already seen, so the model reuses their spelling. Without `topics` (older app
  builds), `vocabulary` is `topics`, `habits` and `people` as before, and
  `vocabulary.themes` is ignored.

Reply:

```json
{"tags": [
  {"entryId": 41, "topics": [], "habits": ["Gym"], "people": [], "themes": []},
  {"entryId": 42, "topics": ["Work"], "habits": [], "people": ["Raka"], "themes": []},
  {"entryId": 43, "topics": [], "habits": [], "people": [],
   "themes": [{"name": "Side projects", "quote": "stayed up fixing the app again"}]}
]}
```

`themes` is always there; without `topics` in the request it is always `[]`.

Before it answers, the backend (`backend/app/tag.py`, prompt
[`backend/prompts/tag.md`](../backend/prompts/tag.md)):

- parses the answer with Pydantic; one retry with the errors fed back, then 502;
- keeps only ids it was sent (the first answer per id), in the order sent; an entry
  the model left out is simply missing, and the app asks again later;
- tidies names (spaces squashed, punctuation trimmed at the ends, first letter
  capital, at most 40 characters), spells them as the vocabulary does when they match
  ignoring case, spaces, `-` and `_`, removes repeats, and caps topics at 3, habits
  at 3, people at 8;
- keeps a person only if the name appears in the entry as a whole word or is in the
  vocabulary (so the model cannot invent one);
- **with `topics`**: keeps only topics on the tracked list. An exact name is kept; a
  name that matches one ignoring case and spaces is spelled as the list does; anything
  else (a synonym, a new name) is dropped. At most 3;
- **themes, with `topics`**: up to 2 per entry, each `{"name", "quote"}`. The name is
  tidied and spelled as in `vocabulary.themes` when it is the same one. A theme is
  dropped, never cut, when its name is longer than 3 words or 40 characters, equals a
  tracked topic or a person (ignoring case), or has a movement word in it (a blocklist
  in `tag.py`: gym, run, running, swim, freediving, walk, workout, olahraga, yoga, …),
  or when its quote is blank, longer than 80 characters, or not in that entry's text
  (compared ignoring case and runs of whitespace). The quote comes back as the entry
  spells it. A theme with a missing part is dropped without asking again.

Topics are, with a tracked list, only its exact names, and without one, short English
nouns; habits are only ways of moving actually done (not plans), named by the activity
("Gym", "Running", "Freediving"…), and no longer things like reading, cooking or
praying, which are a topic or a theme when they matter; people are names as written,
not groups or public figures. A theme is something the entry is clearly about that no
tracked topic covers: a 1–3 word English noun phrase, never movement, a person or a
mood, with a verbatim quote of up to 80 characters from that entry. An empty list is a fine answer:
the app stores an entry tagged with nothing as tagged, so it is not sent again. One
call per request; the usage log line has `feature: "tag"`.

### The recap prompt

The prompt is a file of its own, [`backend/prompts/recap.md`](../backend/prompts/recap.md),
so it can be tuned without touching code. Its rules: show what reading day by day
does not, be specific over generic, invent nothing, no diagnosis, no to-do list, and
write in plain English even though the entries mix Indonesian and English (the quote
is in their own voice and language mix, untranslated). Days without entries are
described neutrally ("the 4th and the 9th have no entry", never "you missed"). The
note must mention at least two specific things from the period and may name a pattern
the writer might not want to see; lines that would fit anyone's week ("it's okay to be
tired") are ruled out. `tries` are invitations drawn from what they wrote, not chores,
goals or advice about diet, training or the cycle. The quote may paraphrase or combine
their lines from across the period, but adds nothing they did not write.

The body chapter: only numbers given in the document, never a computed one; patterns,
not causes (no "lifted", "made", "caused", "because of"); "quieter days", never
"lazy"; never "mostly" from an average; nothing about a group with fewer than 2 days;
no "all year" when Health Connect starts mid-period. Medical words (PMS, luteal phase,
hormones) are fine, but no diagnosis, medical claims, cycle or training advice, calorie
targets or period predictions; active calories are Health Connect's estimate; the cycle
is mentioned only when `phase` or `body.cycle` is sent.

### `POST /v1/book-recap`

The "Summary and review ideas" page of a book. Body, `application/json`:

```json
{
  "language": "en-ID",
  "book": {
    "title": "Rumah di Ujung Musim",
    "author": "Sekar Wulandari",
    "totalPages": 379,
    "currentPage": 215,
    "status": "READING"
  },
  "thoughts": [
    {"page": 214, "date": "2026-11-14", "text": "I think this book is less about leaving than about who stays."}
  ],
  "otherBooks": [{"title": "Pulang ke Timur", "author": "Raka Mahendra"}]
}
```

- `thoughts` are the reader's own notes, lowest page first: what they wrote, or the
  transcript of a voice note. A photo of a page is never sent and never typed out, so
  the book's own text does not reach the model.
- At least **three** thoughts with words and a page. Fewer is a 400, and the model is
  not asked.
- `otherBooks` are the other books finished this year; may be empty. `author` and
  `totalPages` may be `null`. `status` is `READING` or `FINISHED`.

Reply:

```json
{
  "title": "Pembaca yang awalnya ragu lalu pelan-pelan jatuh hati",
  "quote": "I think this book is less about leaving than about who stays.",
  "quotePage": 214,
  "summary": "One short paragraph on how the reader's thoughts changed.",
  "points": [
    {"title": "Siapa yang tinggal", "line": "One line on what they noticed.", "pages": [214], "fromNotes": true},
    {"title": "Dibanding Pulang ke Timur", "line": "One line.", "pages": [], "fromNotes": false}
  ],
  "gap": "Who would you recommend it to?"
}
```

`title`, `summary` and at least one point are required; without them the answer is a
502, which the app retries. `quote` may be empty, and then `quotePage` is `null`.

### The book summary prompt

[`backend/prompts/book_recap.md`](../backend/prompts/book_recap.md). Two rules come
before everything else in it: **never quote the book**, and **never write the review**.
The model points at what the reader noticed; the writing is theirs. It asks for a
one-line title on how they read the book, their strongest line word for word, a short
paragraph on how their thoughts changed, four or five points with the pages they come
from, and one thing the notes do not cover yet.

The backend does not leave those rules to the prompt alone:

- **The quote is the reader's.** Words that are not in the thoughts are dropped, the
  quote comes back in the reader's own spelling, and the page is corrected to the
  thought it is really from.
- **Never the book.** A thought sometimes copies out a line of the book. Three or more
  words inside quotation marks are taken to be such a line, and a quote that is one, or
  runs into one, is dropped. A single word or two in quotation marks is the reader's
  own emphasis and is left alone.
- **Never the review.** A point is a title and one line: line breaks are removed and
  the line is cut at 220 characters. The summary is cut at 900. At most five points.
- **Points say where they come from.** Pages that have no thought are removed. A point
  left with no pages, or one the model marked as its own suggestion, comes back with
  `fromNotes: false` and no pages, and the app shows it unticked.

## What the app checks for itself

- **The quote's days**, a second time. The quote may be a paraphrase, so its words
  are not checked against the entries; its days are, the same way the backend does,
  and without a quote worth showing the app takes a sentence from the entries itself
  (`JournalMath.writtenQuote`). Drawn from more than one day, it is credited to the
  period: "You, this week", "You, in November".
- **Every number.** "Since last week" is worked out on the phone from its own counts
  (`SinceLast`): "went up from 3 to 7", "went down from 7 to 5", "stayed at 7", and no
  comparison at all when the period before had no days kept ("Your first week in
  Kilasan." with this period's totals). Average mood is a face and a word ("mostly
  good"), never a decimal. The counts are stored with the recap when it is written.
- **People's counts** are recounted on the phone: the days whose entries contain the
  name as a whole word. A topic keeps the model's count. The arrow compares with the
  previous period's recap.
- **Places.** "Where you were" on the year recap is counted on the phone from each
  day's place. Anything the model says about places is dropped.
- **Enough to write from.** No request is sent for a period with fewer than three
  days that have an entry (the same for a week, a month and a year).

For a book's summary the phone does the same checks the backend does, and does not
take the backend's word for them (`books/BookSummaryContent.kt`, `BookSummaryTest`):

- **Only the reader's words are sent.** Thoughts with words go, lowest page first.
  A photo of a page is never sent, so the book's own text does not leave the phone.
- **The quote is the reader's, or there is none.** The quote must be found in one
  of the thoughts. It is shown as the reader spelled it, with the page it is really
  on. Three or more words inside quotation marks in a thought are taken to be a
  line copied out of the book, and a quote that touches one is not used. If the
  model's quote cannot be used, the phone takes a sentence of the reader's own; if
  there is none, the page has no quote.
- **Points name only pages that have notes.** A point left with no such page is
  shown as "A suggestion, not from your notes" and starts unticked. At most five.
- **Enough to write from.** No request is sent for a book with fewer than three
  thoughts that have words.

## When book summaries are written

Opening "Summary and review ideas" writes the summary if there is none, or if the
number of thoughts with words has changed since it was written (a thought added, or
one deleted that it may be quoting). Otherwise the kept one in `book_summaries` is
shown and nothing is sent. Ticking and unticking points is saved with it. If the
phone is offline, a job waits for a connection and writes it then.

"Start my review" does not ask the model for anything. It opens today's write screen
with the book's name and the ticked points' titles as starting lines, and what is
written is saved as an ordinary diary entry.

## When recaps are written

A WorkManager job runs each night a little after 21:00 and writes whichever of these
is due and missing (`RecapRules`):

| Recap | Due |
| --- | --- |
| Week (Monday to Sunday) | Sunday, 21:00 |
| Month | the 1st of the next month |
| Year | 31 December, 21:00 |

It also catches up the newest one of each kind after a night the phone was off, and
replaces a recap that was written before its period was due (the year so far, see
below). If the phone is offline that night the failure is recorded (the recap page
then says "Your phone was offline on Sunday night. Your entries are safe.") and a
second job waits for a connection. "Write the letter now" on a recap page does the
same by hand.

**Write this recap again.** From the ⋯ menu on a recap. The old letter stays on screen
until the new one is saved, and is kept (one version, `Recap.previousJson`) so Undo
can put it back. If it fails, the old letter stays and the page says why.

**Past weeks and months** (Settings → Recaps). Lists the due periods with enough
entries and no recap, the recaps in the old layout (opt-in), and this year so far
(opt-in), then writes them oldest first as a chain of one-period WorkManager jobs, 5
seconds apart, each waiting for a connection and retrying with backoff
(`work/RecapBackfillWorker.kt`). Progress shows in Settings and in a notification
with Stop; stopping keeps what was written.

## Without a backend

With `journal.backend.url` empty, which is the default:

- Voice notes, notebook photos and pen pages are saved and can be played and viewed.
  In place of their text the day page says typing out is not set up in this build.
  The words can be typed by hand from the entry's options.
- Recap pages show the days, moods and "Play this week", and say that letters cannot
  be written yet.
- A book's "Summary and review ideas" page says summaries are not set up in this
  build. Books, thoughts and search do not need the backend.
- No request of any kind is made.

## Privacy

Everything else in the journal stays on the phone (and in the user's own Drive, if
they back up). These four calls are the exception: voice notes, photos the user
marks as notebook pages, pen pages, the text of entries for a recap, and the thoughts
logged on a book for its summary are sent to the backend, and from there to the model (Gemini on Vertex AI, in the Google Cloud
project the backend is deployed to). The backend keeps nothing: it does not store or
log what it is sent, only that a request came and how it ended. Ordinary photos are
never sent. The "It's a notebook page" switch says so where the choice is made.

Workouts, active calories, steps and the cycle phase go to a recap only as daily
totals and the phone's own comparisons (see `days` and `body` above), and only when
the user turned them on (the cycle only when they allow it in letters). Sleep is not
sent, and the backend ignores it if an older app version sends it. The period summary
(`/v1/summary`) gets none of these, only the entries and the days' moods, places and
captions. Health
Connect records themselves never leave the phone: Kilasan reads them, keeps the daily
totals, and backs those up only to the user's own Drive.
