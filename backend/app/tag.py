"""Entries to tags: the topics, habits, people and themes each entry is about.

This is the only thing the model does for Patterns. Every number on the Patterns
screen is counted on the phone from these tags; the model never counts anything.

The answer is held to what was asked before it reaches the phone: only the entries
that were sent, at most three topics each, every name spelled the way it already is
in the user's vocabulary when it is the same word, and no person who is neither in
the entry nor in the vocabulary.

When the request carries the user's tracked `topics`, an entry's topics come only from
that list, and each entry may also get up to two themes: something it is clearly about
that no tracked topic covers, each with a piece of the entry's own words. Without
`topics` (older app builds) topics are free, as before, and themes are always empty.
"""

import json
import logging
import re
from pathlib import Path

from pydantic import BaseModel, Field, ValidationError

from . import model
from .errors import ApiError

log = logging.getLogger(__name__)

PROMPT_PATH = Path(__file__).resolve().parent.parent / "prompts" / "tag.md"

MAX_ENTRIES = 20
MAX_TEXT = 4000
MAX_VOCABULARY = 300
MAX_TOPICS = 3
MAX_HABITS = 3
MAX_PEOPLE = 8
MAX_TAG_LENGTH = 40
MAX_TRACKED = 100
MAX_DESCRIPTION = 300
MAX_THEMES = 2
MAX_THEME_WORDS = 3
MAX_THEME_QUOTE = 80
KINDS = ("topics", "habits", "people")
# How an entry's words felt, with a tracked list only. Shown on the phone apart from mood.
FELT = ("calm", "tired", "cheerful")

# A theme is never about moving: movement is counted as habits (activities). Any word
# of a theme's name in this list drops the theme.
MOVEMENT_WORDS = frozenset(
    """
    gym gyms run runs running jog jogging swim swims swimming freediving freedive diving
    walk walks walking workout workouts exercise exercising olahraga lari renang sepeda
    yoga cycling bike biking hike hikes hiking badminton pilates climbing bouldering
    dance dancing tennis football futsal soccer basketball stretching fitness training
    cardio lifting weightlifting strength marathon sport sports
    """.split()
)


class Theme(BaseModel):
    # Defaults, so one theme with a missing part is dropped rather than failing the answer.
    name: str = ""
    quote: str = ""


class EntryTags(BaseModel):
    entryId: int
    topics: list[str]
    habits: list[str]
    people: list[str]
    themes: list[Theme] = Field(default_factory=list)
    # A default, so an answer without it still reads; anything but the three labels is none.
    felt: str = ""


class TagAnswer(BaseModel):
    tags: list[EntryTags]


_STRS = {"type": "ARRAY", "items": {"type": "STRING"}}
SCHEMA = {
    "type": "OBJECT",
    "properties": {
        "tags": {
            "type": "ARRAY",
            "items": {
                "type": "OBJECT",
                "properties": {"entryId": {"type": "INTEGER"}, "topics": _STRS, "habits": _STRS, "people": _STRS},
                "required": ["entryId", "topics", "habits", "people"],
            },
        }
    },
    "required": ["tags"],
}

# With tracked topics: the same, and themes too.
_THEME = {
    "type": "OBJECT",
    "properties": {"name": {"type": "STRING"}, "quote": {"type": "STRING"}},
    "required": ["name", "quote"],
}
TRACKED_SCHEMA = {
    "type": "OBJECT",
    "properties": {
        "tags": {
            "type": "ARRAY",
            "items": {
                "type": "OBJECT",
                "properties": {
                    "entryId": {"type": "INTEGER"},
                    "topics": _STRS,
                    "habits": _STRS,
                    "people": _STRS,
                    "themes": {"type": "ARRAY", "items": _THEME},
                    "felt": {"type": "STRING", "enum": [*FELT, "none"]},
                },
                "required": ["entryId", "topics", "habits", "people", "themes", "felt"],
            },
        }
    },
    "required": ["tags"],
}


def check_request(request: object) -> dict:
    """Raises a 400 unless [request] is 1 to 20 entries with text, and a vocabulary and
    tracked topics if any.

    Returns the request tidied: texts cut to MAX_TEXT, vocabulary as lists of names.
    With tracked `topics` (a list, even an empty one), the result has `topics` as
    `{"name", "description"}` items and the vocabulary has `themes` in place of
    `topics`; without, it is exactly what older app builds always got back.
    """
    if not isinstance(request, dict):
        raise ApiError(400, "The tag request must be a JSON object.")
    entries = request.get("entries")
    if not isinstance(entries, list) or not entries:
        raise ApiError(400, "entries must list at least one entry.")
    if len(entries) > MAX_ENTRIES:
        raise ApiError(400, f"Send at most {MAX_ENTRIES} entries at a time.")
    tidy_entries = []
    seen: set[int] = set()
    for entry in entries:
        if not isinstance(entry, dict):
            raise ApiError(400, "Each entry must be a JSON object.")
        entry_id, text = entry.get("id"), entry.get("text")
        if not isinstance(entry_id, int) or isinstance(entry_id, bool):
            raise ApiError(400, "Each entry needs a whole-number id.")
        if entry_id in seen:
            raise ApiError(400, f"Entry {entry_id} was sent twice.")
        if not isinstance(text, str) or not text.strip():
            raise ApiError(400, f"Entry {entry_id} has no text to tag.")
        seen.add(entry_id)
        tidy_entries.append(
            {"id": entry_id, "date": str(entry.get("date") or ""), "text": text.strip()[:MAX_TEXT]}
        )
    vocabulary = request.get("vocabulary") or {}
    if not isinstance(vocabulary, dict):
        raise ApiError(400, "vocabulary must be an object of topics, habits and people.")
    tidy_vocabulary = {}
    for kind in KINDS:
        names = vocabulary.get(kind) or []
        if not isinstance(names, list) or not all(isinstance(n, str) for n in names):
            raise ApiError(400, f"vocabulary.{kind} must be a list of names.")
        tidy_vocabulary[kind] = _unique_names(names)[:MAX_VOCABULARY]
    tracked = request.get("topics")
    if tracked is None:
        return {"entries": tidy_entries, "vocabulary": tidy_vocabulary}
    themes = vocabulary.get("themes") or []
    if not isinstance(themes, list) or not all(isinstance(n, str) for n in themes):
        raise ApiError(400, "vocabulary.themes must be a list of names.")
    tidy_vocabulary = {
        "habits": tidy_vocabulary["habits"],
        "people": tidy_vocabulary["people"],
        "themes": _unique_names(themes)[:MAX_VOCABULARY],
    }
    return {"entries": tidy_entries, "vocabulary": tidy_vocabulary, "topics": _tracked_topics(tracked)}


def _tracked_topics(tracked: object) -> list[dict]:
    """The tracked topics, names kept exactly as the user spelled them (only spaces at the ends trimmed)."""
    if not isinstance(tracked, list):
        raise ApiError(400, "topics must be a list of tracked topics.")
    out: list[dict] = []
    seen: set[str] = set()
    for topic in tracked:
        if not isinstance(topic, dict) or not isinstance(topic.get("name"), str):
            raise ApiError(400, "Each tracked topic needs a name.")
        description = topic.get("description")
        if description is not None and not isinstance(description, str):
            raise ApiError(400, "A tracked topic's description must be text or null.")
        name = topic["name"].strip()
        if not name or name in seen:
            continue
        seen.add(name)
        description = (description or "").strip()[:MAX_DESCRIPTION] or None
        out.append({"name": name, "description": description})
    return out[:MAX_TRACKED]


async def tag_entries(request: dict) -> dict:
    """The tags for every entry in [request] the model answered for: `{"tags": [...]}`.

    One retry if the answer does not match the schema. An entry the model left out is
    left out of the answer too, so the phone asks for it again later rather than
    recording it as having no tags.
    """
    instruction = PROMPT_PATH.read_text(encoding="utf-8")
    document = json.dumps(request, ensure_ascii=False)
    tracked = "topics" in request
    schema = TRACKED_SCHEMA if tracked else SCHEMA
    lists = "topics, habits, people and themes lists" if tracked else "topics, habits and people lists"
    feedback: list[str] = []
    retries = 1
    while True:
        parts = [model.text_part(document)] + [model.text_part(f) for f in feedback]
        raw = await model.ask_json(feature="tag", instruction=instruction, parts=parts, schema=schema)
        try:
            answer = TagAnswer.model_validate(raw)
        except ValidationError as e:
            if retries == 0:
                raise ApiError(502, "The model sent tags that could not be read. Try again later.") from e
            retries -= 1
            problems = "; ".join(f"{'.'.join(map(str, x['loc']))}: {x['msg']}" for x in e.errors()[:8])
            feedback.append(
                f"Your previous answer did not match the required JSON shape ({problems}). "
                f"Answer again with one item per entry id, each with {lists}."
            )
            continue
        return {"tags": shape(answer, request)}


def shape(answer: TagAnswer, request: dict) -> list[dict]:
    """The model's tags, held to the rules. One item per entry that was sent and answered, in the order sent."""
    texts = {entry["id"]: entry["text"] for entry in request["entries"]}
    vocabulary = request["vocabulary"]
    tracked = request.get("topics")
    tracked_names = [t["name"] for t in tracked] if tracked is not None else None
    by_id: dict[int, EntryTags] = {}
    for item in answer.tags:
        if item.entryId in texts and item.entryId not in by_id:
            by_id[item.entryId] = item
    out = []
    for entry in request["entries"]:
        item = by_id.get(entry["id"])
        if item is None:
            continue
        text = texts[entry["id"]]
        people = [
            name
            for name in _snap(item.people, vocabulary["people"])
            if _in_text(name, text) or _known(name, vocabulary["people"])
        ]
        people = people[:MAX_PEOPLE]
        if tracked_names is None:
            topics = _snap(item.topics, vocabulary["topics"])
            themes: list[dict] = []
        else:
            topics = _only_tracked(item.topics, tracked_names)
            themes = _themes(item.themes, text, tracked_names, vocabulary["themes"], [*people, *vocabulary["people"]])
        shaped = {
            "entryId": entry["id"],
            "topics": topics[:MAX_TOPICS],
            "habits": _snap(item.habits, vocabulary["habits"])[:MAX_HABITS],
            "people": people,
            "themes": themes,
        }
        if tracked_names is not None:
            felt = item.felt.strip().lower()
            shaped["felt"] = felt if felt in FELT else None
        out.append(shaped)
    return out


def _only_tracked(names: list[str], tracked: list[str]) -> list[str]:
    """Only names on the tracked list, spelled as the list does. An exact match wins; a
    match ignoring case and spaces is mapped to the list's spelling; anything else
    (a synonym, a new name) is dropped."""
    exact = set(tracked)
    by_key: dict[str, str] = {}
    for name in tracked:
        by_key.setdefault(_key(name), name)
    out: list[str] = []
    for name in names:
        spelled = name if name in exact else by_key.get(_key(name))
        if spelled is not None and spelled not in out:
            out.append(spelled)
    return out


def _themes(themes: list[Theme], text: str, tracked: list[str], known: list[str], people: list[str]) -> list[dict]:
    """The model's themes, held to the rules; a theme that breaks one is dropped, never cut.

    The name is tidied and spelled as an earlier theme when it is the same one. Dropped:
    a name longer than three words or 40 characters, the name of a tracked topic or a
    person, a name with a movement word in it, and a quote that is longer than 80
    characters or is not in the entry (ignoring case and runs of whitespace). The quote
    comes back as the entry spells it.
    """
    tracked_keys = {_key(t) for t in tracked}
    people_keys = {_key(p) for p in people}
    spelled_as = {_key(k): k for k in known}
    out: list[dict] = []
    seen: set[str] = set()
    for theme in themes:
        name = _squash(theme.name).strip(".,;:!?\"'“”‘’()[]#")
        if not name or len(name) > MAX_TAG_LENGTH or len(name.split()) > MAX_THEME_WORDS:
            continue
        name = spelled_as.get(_key(name), name[0].upper() + name[1:])
        key = _key(name)
        if key in seen or key in tracked_keys or key in people_keys or _is_movement(name):
            continue
        quote = _verbatim(theme.quote, text)
        if quote is None:
            continue
        seen.add(key)
        out.append({"name": name, "quote": quote})
    return out[:MAX_THEMES]


def _is_movement(name: str) -> bool:
    return any(word in MOVEMENT_WORDS for word in re.findall(r"\w+", name.casefold()))


def _verbatim(quote: str, text: str) -> str | None:
    """[quote] as it is written in [text], or None if it is not there or too long.

    Quotation marks around the whole quote are ignored, and so are case and runs of
    whitespace.
    """
    tidy = _squash(quote).strip("\"'“”‘’").strip()
    if not tidy or len(tidy) > MAX_THEME_QUOTE:
        return None
    match = re.search(re.escape(tidy), _squash(text), flags=re.IGNORECASE)
    return match.group() if match else None


def _squash(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def normalize(name: str) -> str:
    """One space between words, no stray punctuation at the ends, first letter capital, at most 40 characters."""
    tidy = re.sub(r"\s+", " ", name).strip().strip(".,;:!?\"'“”‘’()[]#")
    if not tidy:
        return ""
    return (tidy[0].upper() + tidy[1:])[:MAX_TAG_LENGTH].rstrip()


def _key(name: str) -> str:
    return re.sub(r"[\s\-_]+", " ", name).strip().casefold()


def _snap(names: list[str], vocabulary: list[str]) -> list[str]:
    """Each name tidied, spelled as the vocabulary spells it when it is the same word, duplicates dropped."""
    known = {_key(v): v for v in vocabulary}
    out: list[str] = []
    seen: set[str] = set()
    for name in names:
        tidy = normalize(name)
        if not tidy:
            continue
        spelled = known.get(_key(tidy), tidy)
        if _key(spelled) not in seen:
            seen.add(_key(spelled))
            out.append(spelled)
    return out


def _known(name: str, vocabulary: list[str]) -> bool:
    return _key(name) in {_key(v) for v in vocabulary}


def _in_text(name: str, text: str) -> bool:
    """Whether [name] is in [text] as a whole word or words, ignoring case."""
    pattern = r"(?<![\w])" + re.escape(name) + r"(?![\w])"
    return re.search(pattern, text, flags=re.IGNORECASE) is not None


def _unique_names(names: list[str]) -> list[str]:
    out: list[str] = []
    seen: set[str] = set()
    for name in names:
        tidy = normalize(name)
        if tidy and _key(tidy) not in seen:
            seen.add(_key(tidy))
            out.append(tidy)
    return out
