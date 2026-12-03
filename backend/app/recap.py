"""A week's, month's or year's entries to a recap (layout version 2).

The model writes the letter: a title, the quote, the period in short, a note, one or
two things to try, and a few sentences on how mood went with movement and the cycle.
This module holds it to them before anything reaches the phone: the answer must parse,
the quote's days must be days in the period that have entries, and every number in the
body sentences must be one the phone sent. The quote is the user's voice but not
necessarily their exact words: a paraphrase, or a few of their lines put together, that
holds the period. All other numbers the recap shows are worked out on the phone, never
here and never by the model.

When the phone sends the rows it shows (`rows`) and its good and harder days
(`moodDays`), the model also writes a line or two for each row (`itemSummaries`) and
what the good and the harder days had in common (`moodDrivers`). These are checked
here too, but a bad one is only dropped: it never costs a retry or the recap.
"""

import datetime
import json
import logging
import math
import re
from pathlib import Path

from typing import Annotated

from pydantic import BaseModel, Field, StringConstraints, ValidationError, field_validator

from . import model
from .errors import ApiError

log = logging.getLogger(__name__)

# The prompt is a file of its own so it can be tuned without touching code.
PROMPT_PATH = Path(__file__).resolve().parent.parent / "prompts" / "recap.md"

SCHEMA_VERSION = 2
PERIODS = ("week", "month", "year")

MAX_TRIES = 2
MAX_BODY_LINES = 2
MIN_QUOTE = 8
# The fallback picks one sentence up to this long; the model's own quote may be longer.
MAX_QUOTE = 160
MAX_WRITTEN_QUOTE = 280

# Day fields older versions of the app sent. They are tolerated in a request but never
# passed on: the app no longer reads sleep, and the cycle now comes as `phase`.
OLD_DAY_FIELDS = ("workout", "sleepHours", "cycle")

# Row summaries and mood drivers. Each `rows` key and the `kind` it is answered with.
ROW_KINDS = {"topics": "topic", "activities": "activity", "people": "person"}
DRIVER_KINDS = ("topic", "person", "moved", "activity", "phase")
# The cycle phases a driver may rest on, as the phone names them.
DRIVER_PHASES = ("period", "follicular", "fertile", "luteal")
MOOD_SIDES = ("good", "harder")
MAX_ITEM_SUMMARY = 200
MAX_DRIVERS = 3
MIN_SIDE_DAYS = 2
# Words that say one thing caused another. Drivers say what went together, never why.
CAUSAL = re.compile(
    r"\b(?:because|caused|cause|made you|lifted|boosted|boost|led to|thanks to|helped)\b", re.IGNORECASE
)


# What the model must send back. Gemini is held to SCHEMA while it writes; the same
# shape is checked again here with Pydantic, because "held to" is not "guaranteed".


# A part the page cannot do without: spaces alone do not count as written.
NonBlank = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1)]


class Quote(BaseModel):
    text: str
    # The day it mostly comes from, and every day it draws on.
    date: str = ""
    days: list[str] = Field(default_factory=list)


class Body(BaseModel):
    # The strongest finding, in one sentence; the section's heading.
    finding: str = ""
    # One or two sentences tying the low and high days to activity, the cycle and the entries.
    lines: list[str] = Field(default_factory=list)


class RecapAnswer(BaseModel):
    title: NonBlank
    quote: Quote
    # What happened, in time order: "The week, in short".
    summary: NonBlank
    note: NonBlank
    # "Something to try": at least one, drawn from the entries.
    tries: list[str]
    # Empty when the request has no body data or nothing in it is worth saying.
    body: Body = Field(default_factory=Body)

    @field_validator("tries")
    @classmethod
    def _some_tries(cls, tries: list[str]) -> list[str]:
        kept = [t.strip() for t in tries if t.strip()]
        if not kept:
            raise ValueError("write one or two things to try")
        return kept


def _obj(properties: dict, required: list[str]) -> dict:
    return {"type": "OBJECT", "properties": properties, "required": required}


_STR = {"type": "STRING"}
_STRS = {"type": "ARRAY", "items": _STR}
_ITEM_SUMMARY = _obj(
    {"kind": {"type": "STRING", "enum": list(ROW_KINDS.values())}, "name": _STR, "text": _STR},
    ["kind", "name", "text"],
)
_DRIVER = _obj(
    {"text": _STR, "kind": {"type": "STRING", "enum": list(DRIVER_KINDS)}, "name": _STR, "count": {"type": "INTEGER"}},
    ["text", "kind", "name", "count"],
)

SCHEMA = _obj(
    {
        "title": _STR,
        "quote": _obj({"text": _STR, "date": _STR, "days": _STRS}, ["text", "date", "days"]),
        "summary": _STR,
        "note": _STR,
        "tries": _STRS,
        "body": _obj({"finding": _STR, "lines": _STRS}, ["finding", "lines"]),
        "itemSummaries": {"type": "ARRAY", "items": _ITEM_SUMMARY},
        "moodDrivers": _obj(
            {"good": {"type": "ARRAY", "items": _DRIVER}, "harder": {"type": "ARRAY", "items": _DRIVER}},
            ["good", "harder"],
        ),
    },
    ["title", "quote", "summary", "note", "tries", "body", "itemSummaries", "moodDrivers"],
)


def check_request(request: object) -> dict:
    """Raises a 400 unless [request] is a period with entries to write from."""
    if not isinstance(request, dict):
        raise ApiError(400, "The recap request must be a JSON object.")
    if request.get("period") not in PERIODS:
        raise ApiError(400, "period must be week, month or year.")
    start, end = _date(request.get("start")), _date(request.get("end"))
    if start is None or end is None or end < start:
        raise ApiError(400, "start and end must be dates, start first.")
    entries = request.get("entries")
    if not isinstance(entries, list) or not entries or not all(isinstance(e, dict) for e in entries):
        raise ApiError(400, "entries must list at least one entry.")
    return request


async def write_recap(request: dict) -> dict:
    """The recap for [request], in the shape the app reads (schemaVersion 2).

    At most three model calls: the first, one more if the answer does not parse, and
    one more if a body sentence holds a number the phone did not send. A body sentence
    that still does after that is dropped. The quote is the model's paraphrase of the
    period in the user's voice; only when it is missing or too short is a sentence
    picked from the entries here instead.
    """
    instruction = PROMPT_PATH.read_text(encoding="utf-8")
    sent = model_document(request)
    document = json.dumps(sent, ensure_ascii=False)
    texts_by_day = _texts_by_day(request)
    valid_days = _valid_days(request)
    has_body = isinstance(sent.get("body"), dict)
    allowed = allowed_numbers(sent) if has_body else set()
    rows = tidy_rows(request.get("rows"))
    mood_days = tidy_mood_days(request.get("moodDays"))

    feedback: list[str] = []
    schema_retries = body_retries = 1
    while True:
        parts = [model.text_part(document)] + [model.text_part(f) for f in feedback]
        raw = await model.ask_json(feature="recap", instruction=instruction, parts=parts, schema=SCHEMA)
        try:
            answer = RecapAnswer.model_validate(raw)
        except ValidationError as e:
            if schema_retries == 0:
                raise ApiError(502, "The model wrote a recap that could not be read. Try again later.") from e
            schema_retries -= 1
            feedback.append(_schema_feedback(e))
            continue

        body = {"finding": "", "lines": []}
        if has_body:
            body = _tidy_body(answer.body)
            bad = bad_sentences(body, allowed)
            if bad and body_retries > 0:
                body_retries -= 1
                feedback.append(_number_feedback(bad))
                continue
            if bad:
                log.info("Dropping %d body sentence(s) with numbers the phone did not send.", len(bad))
                body = _without(body, bad)

        quote = written_quote(answer.quote, valid_days)
        if quote is None:
            log.info("The recap came without a usable quote; picking one from the entries.")
            text, date = fallback_quote(texts_by_day)
            quote = (text, date, [date] if date else [])
        summaries = item_summaries(raw, rows)
        drivers = mood_drivers(raw, sent, rows, mood_days)
        return _shape(answer, quote, body, summaries, drivers)


def model_document(request: dict) -> dict:
    """What the model is sent: the request without what older app versions added.

    `previousThreads` and the old day fields (`workout`, `sleepHours`, `cycle`) are
    left out, and so is anything about sleep in `body`: the app no longer reads sleep.
    """
    document = {k: v for k, v in request.items() if k != "previousThreads"}
    if isinstance(request.get("days"), list):
        document["days"] = [
            {k: v for k, v in day.items() if k not in OLD_DAY_FIELDS} if isinstance(day, dict) else day
            for day in request["days"]
        ]
    if "body" in request:
        document["body"] = _without_sleep(request["body"])
    if "rows" in request:
        rows = tidy_rows(request["rows"]) or {}
        document["rows"] = {
            key: [{"name": name, "days": sorted(days)} for name, days in rows.get(kind, {}).items()]
            for key, kind in ROW_KINDS.items()
        }
    if "moodDays" in request:
        mood_days = tidy_mood_days(request["moodDays"]) or {}
        document["moodDays"] = {side: mood_days.get(side, []) for side in MOOD_SIDES}
    return document


def _without_sleep(value: object) -> object:
    """[value] without keys about sleep, and without list items that are about sleep
    (an old app's `{"kind": "SLEEP", …}` finding)."""
    if isinstance(value, dict):
        return {k: _without_sleep(v) for k, v in value.items() if not _about_sleep(k)}
    if isinstance(value, list):
        return [
            _without_sleep(v)
            for v in value
            if not (isinstance(v, dict) and any(_about_sleep(x) for x in v.values() if isinstance(x, str)))
        ]
    return value


def _about_sleep(text: object) -> bool:
    return "sleep" in str(text).lower()


# The number check


# A number as written in a sentence: "11,240" (or "11.240") with thousands separators,
# or a whole number or decimal ("9", "3.4").
_NUMBER = re.compile(r"\d{1,3}(?:[,.]\d{3})+(?!\d)|\d+(?:\.\d+)?")
_GROUPED = re.compile(r"\d{1,3}(?:[,.]\d{3})+")


def numbers_in(text: str) -> list[list[float]]:
    """Every number in [text], each as the values it can stand for.

    "11,240" is 11240. "11.240" could be either 11240 or 11.24, so it stands for both;
    any other number stands for itself. Number words ("three") are not numbers here.
    """
    found = []
    for match in _NUMBER.finditer(text):
        s = match.group()
        if "," in s:
            found.append([float(s.replace(",", ""))])
        elif _GROUPED.fullmatch(s):
            found.append([float(s.replace(".", "")), float(s)])
        else:
            found.append([float(s)])
    return found


def allowed_numbers(request: dict) -> set[float]:
    """The numbers a body sentence may use: only ones the phone sent.

    Every number anywhere in `body` (values, and digits inside its strings such as
    "150–350 kcal" or a date), each day's workout `minutes`, `activeKcal`, `steps` and
    `cycleDay`, and the day of the month and the year of every date in the period.
    """
    allowed: set[float] = set()

    def walk(value: object) -> None:
        if isinstance(value, bool) or value is None:
            return
        if isinstance(value, (int, float)):
            allowed.add(float(value))
        elif isinstance(value, str):
            for values in numbers_in(value):
                allowed.update(values)
        elif isinstance(value, dict):
            for v in value.values():
                walk(v)
        elif isinstance(value, list):
            for v in value:
                walk(v)

    walk(request.get("body"))
    for day in _list(request.get("days")):
        if not isinstance(day, dict):
            continue
        for key in ("activeKcal", "steps", "cycleDay"):
            walk(_number(day.get(key)))
        for workout in _list(day.get("workouts")):
            if isinstance(workout, dict):
                walk(_number(workout.get("minutes")))
    start, end = _date(request.get("start")), _date(request.get("end"))
    if start is not None and end is not None:
        day = start
        while day <= end:
            allowed.update((float(day.day), float(day.year)))
            day += datetime.timedelta(days=1)
    return allowed


def bad_sentences(body: dict, allowed: set[float]) -> dict[str, list[str]]:
    """The body sentences holding a number not in [allowed], each with those numbers as written."""
    bad: dict[str, list[str]] = {}
    for sentence in [body["finding"], *body["lines"]]:
        wrong = [
            m.group()
            for m, values in zip(_NUMBER.finditer(sentence), numbers_in(sentence))
            if not any(v in allowed for v in values)
        ]
        if wrong:
            bad[sentence] = wrong
    return bad


def _without(body: dict, bad: dict[str, list[str]]) -> dict:
    return {
        "finding": "" if body["finding"] in bad else body["finding"],
        "lines": [line for line in body["lines"] if line not in bad],
    }


def _tidy_body(body: Body) -> dict:
    return {
        "finding": _squash(body.finding),
        "lines": [_squash(line) for line in body.lines if line.strip()][:MAX_BODY_LINES],
    }


def _list(value: object) -> list:
    return value if isinstance(value, list) else []


def _number(value: object) -> object:
    return value if isinstance(value, (int, float)) and not isinstance(value, bool) else None


def _number_feedback(bad: dict[str, list[str]]) -> str:
    listed = "; ".join(f"\"{sentence}\" ({', '.join(numbers)})" for sentence, numbers in bad.items())
    return (
        "In your previous answer, these `body` sentences use numbers that are not in the document: "
        f"{listed}. Use only numbers given in `body`, the days' minutes, activeKcal, steps and cycleDay, "
        "or dates in the period; never work out a number of your own. Write the whole recap again, "
        "with those sentences rewritten without the made-up numbers."
    )


def written_quote(quote: Quote, valid: set[str]) -> tuple[str, str, list[str]] | None:
    """The model's quote, tidied, with only real days kept; None if there is nothing to show.

    Quotation marks around the whole quote are dropped (the page adds its own) and runs
    of whitespace become one space. Days that are not days with entries in the period
    are dropped. The main day is the claimed one if it is real, else the last real day
    it draws on, else the last day with entries.
    """
    text = _squash(quote.text.strip().strip("\"'“”‘’"))
    if len(text) < MIN_QUOTE:
        return None
    if len(text) > MAX_WRITTEN_QUOTE:
        cut = text[:MAX_WRITTEN_QUOTE]
        text = (cut[: cut.rfind(" ")] if " " in cut else cut).rstrip(" ,;:") + "…"
    days = _unique(d for d in [*quote.days, quote.date] if d in valid)
    date = quote.date if quote.date in valid else (days[-1] if days else max(valid, default=""))
    return text, date, days or ([date] if date else [])


def fallback_quote(texts_by_day: dict[str, list[str]]) -> tuple[str, str]:
    """A sentence taken straight from the entries: the first of fitting length in the longest entry."""
    candidates = sorted(
        ((_squash(text), date) for date, texts in texts_by_day.items() for text in texts),
        key=lambda pair: len(pair[0]),
        reverse=True,
    )
    for text, date in candidates:
        for sentence in re.split(r"(?<=[.!?…])\s+", text):
            if MIN_QUOTE <= len(sentence.strip()) <= MAX_QUOTE:
                return sentence.strip(), date
    for text, date in candidates:
        if len(text) >= MIN_QUOTE:
            return text[:MAX_QUOTE].rstrip(), date
    return "", ""


# Row summaries and mood drivers. Never a reason to ask again: a bad item is dropped.


def tidy_rows(value: object) -> dict[str, dict[str, set[str]]] | None:
    """`rows` as {kind: {name: days}}, with kind `topic`, `activity` or `person`; None if not sent.

    Names are kept exactly as sent (the phone matches them exactly). Anything not in
    the expected shape is skipped rather than refused, so an odd row never costs the recap.
    """
    if not isinstance(value, dict):
        return None
    rows: dict[str, dict[str, set[str]]] = {}
    for key, kind in ROW_KINDS.items():
        rows[kind] = {}
        for row in _list(value.get(key)):
            if not isinstance(row, dict) or not isinstance(row.get("name"), str) or not row["name"].strip():
                continue
            days = {d for d in _list(row.get("days")) if _date(d) is not None}
            rows[kind].setdefault(row["name"], set()).update(days)
    return rows


def tidy_mood_days(value: object) -> dict[str, list[str]] | None:
    """`moodDays` as {"good": days, "harder": days}, each a sorted list of real dates; None if not sent."""
    if not isinstance(value, dict):
        return None
    return {side: _unique(d for d in _list(value.get(side)) if _date(d) is not None) for side in MOOD_SIDES}


def item_summaries(raw: object, rows: dict[str, dict[str, set[str]]] | None) -> list[dict]:
    """The model's row summaries, one per row at most, only for rows that were sent.

    Dropped: a kind and name that is not a row (names match exactly), a repeat, a blank
    text, a text over 200 characters, and a text that mentions Health Connect.
    """
    if not rows:
        return []
    out: list[dict] = []
    seen: set[tuple[str, str]] = set()
    for item in _list(raw.get("itemSummaries") if isinstance(raw, dict) else None):
        if not isinstance(item, dict):
            continue
        kind, name, text = item.get("kind"), item.get("name"), _squash(_text(item.get("text")))
        if not isinstance(kind, str) or not isinstance(name, str) or name not in rows.get(kind, {}):
            continue
        if (kind, name) in seen or not text or len(text) > MAX_ITEM_SUMMARY or "health connect" in text.lower():
            continue
        seen.add((kind, name))
        out.append({"kind": kind, "name": name, "text": text})
    return out


def mood_drivers(
    raw: object, request: dict, rows: dict[str, dict[str, set[str]]] | None, mood_days: dict[str, list[str]] | None
) -> dict[str, list[dict]]:
    """What the good and the harder days had in common, each side held to the rules.

    A side with fewer than 2 days is always empty. A bullet is dropped when its text says
    one thing caused another, its kind and name are not a row (or a cycle phase the
    request carries, or `moved` with an empty name), its count is not the number of that
    side's days it is really on (recounted here from `rows`, the days' workouts and
    phases), or it is on fewer than half of that side's days (in a week, also fewer than
    2). At most 3 per side.
    """
    drivers: dict[str, list[dict]] = {side: [] for side in MOOD_SIDES}
    if not rows or not mood_days:
        return drivers
    written = raw.get("moodDrivers") if isinstance(raw, dict) else None
    if not isinstance(written, dict):
        return drivers
    days_of = _driver_days(request, rows)
    for side in MOOD_SIDES:
        side_days = set(mood_days.get(side, []))
        if len(side_days) < MIN_SIDE_DAYS:
            continue
        need = math.ceil(len(side_days) / 2)
        if request.get("period") == "week":
            need = max(need, MIN_SIDE_DAYS)
        seen: set[tuple[str, str]] = set()
        for bullet in _list(written.get(side)):
            if not isinstance(bullet, dict):
                continue
            text, kind, name, count = _squash(_text(bullet.get("text"))), bullet.get("kind"), bullet.get("name"), bullet.get("count")
            name = name if isinstance(name, str) else ""
            if not text or CAUSAL.search(text) or (kind, name) not in days_of or (kind, name) in seen:
                continue
            real = len(side_days & days_of[(kind, name)])
            if _number(count) is None or count != real or real < need:
                continue
            seen.add((kind, name))
            drivers[side].append({"text": text, "kind": kind, "name": name, "count": real})
        drivers[side] = drivers[side][:MAX_DRIVERS]
    return drivers


def _driver_days(request: dict, rows: dict[str, dict[str, set[str]]]) -> dict[tuple[str, str], set[str]]:
    """Every (kind, name) a driver may rest on, with the days it is on.

    Rows by their exact names; `moved` (name "") on any day with an activity row or a
    workout; and a cycle phase only when the request's days carry phases.
    """
    days_of: dict[tuple[str, str], set[str]] = {}
    for kind, named in rows.items():
        for name, days in named.items():
            days_of[(kind, name)] = set(days)
    moved = set().union(*rows.get("activity", {}).values())
    phases: dict[str, set[str]] = {}
    for day in _list(request.get("days")):
        if not isinstance(day, dict) or not _text(day.get("date")):
            continue
        if _list(day.get("workouts")):
            moved.add(day["date"])
        phase = _text(day.get("phase")).lower()
        if phase:
            phases.setdefault(phase, set()).add(day["date"])
    days_of[("moved", "")] = moved
    if phases:
        for phase in DRIVER_PHASES:
            days_of[("phase", phase)] = phases.get(phase, set())
    return days_of


def _shape(
    answer: RecapAnswer,
    quote: tuple[str, str, list[str]],
    body: dict,
    summaries: list[dict] | None = None,
    drivers: dict[str, list[dict]] | None = None,
) -> dict:
    """The answer in the shape the app reads, cut to the sizes the page has room for."""
    return {
        "schemaVersion": SCHEMA_VERSION,
        "title": answer.title.strip(),
        "quote": {"text": quote[0], "date": quote[1], "days": quote[2]},
        "summary": answer.summary.strip(),
        "note": answer.note.strip(),
        "tries": [_squash(t) for t in answer.tries][:MAX_TRIES],
        "body": body,
        "itemSummaries": summaries or [],
        "moodDrivers": drivers or {side: [] for side in MOOD_SIDES},
    }


def _schema_feedback(error: ValidationError) -> str:
    problems = "; ".join(f"{'.'.join(map(str, e['loc']))}: {e['msg']}" for e in error.errors()[:8])
    return (
        "Your previous answer did not match the required JSON shape "
        f"({problems}). Write the whole recap again, with every field filled in."
    )


def _texts_by_day(request: dict) -> dict[str, list[str]]:
    days: dict[str, list[str]] = {}
    for entry in request.get("entries", []):
        date, text = _text(entry.get("date")), _text(entry.get("text"))
        if date and text:
            days.setdefault(date, []).append(text)
    return days


def _valid_days(request: dict) -> set[str]:
    """Days a recap may point at: inside the period, with at least one entry."""
    start, end = _date(request.get("start")), _date(request.get("end"))
    days = set()
    for entry in request.get("entries", []):
        day = _date(entry.get("date"))
        if day is not None and start <= day <= end:
            days.add(day.isoformat())
    return days


def _date(value: object) -> datetime.date | None:
    try:
        return datetime.date.fromisoformat(value) if isinstance(value, str) else None
    except ValueError:
        return None


def _unique(days) -> list[str]:
    return sorted(set(days))


def _squash(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def _text(value: object) -> str:
    return value.strip() if isinstance(value, str) else ""
