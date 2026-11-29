"""The period so far, in short: one paragraph for a week, month or year still in progress.

The app shows it as "November so far, in short" and asks again as more is written. The
request is a recap request (checked the same way) with `soFar: true` and `through`, the
last day it covers. Only what happened is sent to the model: the entries and the days'
mood, place and caption up to `through`. Health data, stats and anything older app
versions add are left out, so the paragraph has nothing to count or diagnose from.
"""

import json
import logging
import re
from pathlib import Path

from pydantic import BaseModel, ValidationError

from . import model, recap
from .errors import ApiError

log = logging.getLogger(__name__)

PROMPT_PATH = Path(__file__).resolve().parent.parent / "prompts" / "summary.md"

# The parts of a day the summary may draw on.
DAY_FIELDS = ("date", "weekday", "mood", "place", "caption")

SCHEMA = {"type": "OBJECT", "properties": {"summary": {"type": "STRING"}}, "required": ["summary"]}


class SummaryAnswer(BaseModel):
    summary: str


def check_request(request: object) -> dict:
    """Raises a 400 unless [request] is a recap request with a `through` day inside its period
    and an entry on or before it."""
    request = recap.check_request(request)
    start, end, through = (recap._date(request.get(k)) for k in ("start", "end", "through"))
    if through is None or not start <= through <= end:
        raise ApiError(400, "through must be a date from start to end.")
    if not any(_on_or_before(e.get("date"), through.isoformat()) for e in request["entries"]):
        raise ApiError(400, "entries must list at least one entry up to through.")
    return request


async def write_summary(request: dict) -> dict:
    """`{"summary": "…"}` for [request]. One retry if the answer does not parse or is blank, then 502."""
    instruction = PROMPT_PATH.read_text(encoding="utf-8")
    document = json.dumps(model_document(request), ensure_ascii=False)
    feedback: list[str] = []
    retries = 1
    while True:
        parts = [model.text_part(document)] + [model.text_part(f) for f in feedback]
        raw = await model.ask_json(feature="summary", instruction=instruction, parts=parts, schema=SCHEMA)
        try:
            text = _squash(SummaryAnswer.model_validate(raw).summary)
        except ValidationError:
            text = ""
        if text:
            return {"summary": text}
        if retries == 0:
            raise ApiError(502, "The model wrote a summary that could not be read. Try again later.")
        retries -= 1
        feedback.append(
            "Your previous answer had no summary. Answer with JSON holding `summary`: "
            "one paragraph of what has happened so far."
        )


def model_document(request: dict) -> dict:
    """The request cut to what the summary is written from, up to and including `through`."""
    through = request["through"]
    days = request.get("days") if isinstance(request.get("days"), list) else []
    return {
        "period": request["period"],
        "start": request["start"],
        "end": request["end"],
        "through": through,
        "name": request.get("name") or "",
        "entries": [e for e in request["entries"] if _on_or_before(e.get("date"), through)],
        "days": [
            {k: day[k] for k in DAY_FIELDS if k in day}
            for day in days
            if isinstance(day, dict) and _on_or_before(day.get("date"), through)
        ],
    }


def _on_or_before(date: object, through: str) -> bool:
    day = recap._date(date)
    return day is not None and day.isoformat() <= through


def _squash(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()
