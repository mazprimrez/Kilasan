"""POST /v1/summary: the period so far, in short."""

import json

import pytest

from app import summary

from conftest import sample

ANSWER = {"summary": "On Monday the deck deadline moved up to Wednesday, and you sent it that night. Halfway through, the week is getting lighter."}


def so_far(through: str = "2026-11-11") -> dict:
    """The week sample (9 to 15 November, entries on the 9th, 11th, 13th and 14th) as a week in progress."""
    return {**sample("week"), "soFar": True, "through": through}


def post(client, owner, body, path="/v1/summary"):
    return client.post(path, json=body, headers=owner)


def test_a_summary_comes_back_as_one_paragraph(client, fake, owner):
    fake.answer = {"summary": "  On Monday the deadline moved.\n\nYou sent the deck on Wednesday.  "}

    response = post(client, owner, so_far())

    assert response.status_code == 200
    assert response.json() == {"summary": "On Monday the deadline moved. You sent the deck on Wednesday."}
    assert len(fake.calls) == 1


def test_the_summary_also_answers_without_the_v1_prefix(client, fake, owner):
    fake.answer = ANSWER

    assert post(client, owner, so_far(), path="/summary").json() == ANSWER


def test_only_what_happened_up_to_through_reaches_the_model(client, fake, owner):
    fake.answer = ANSWER
    request = so_far("2026-11-11")
    request["days"][0].update({"workouts": [{"activity": "Strength", "minutes": 45, "source": "health_connect"}],
                               "steps": 8123, "phase": "LUTEAL", "cycleDay": 22, "sleepHours": 6.0})
    request["body"] = {"usualMood": {"average": 3.4, "mood": "NEUTRAL", "days": 4}}
    request["previousThreads"] = [{"title": "Old", "line": "Old."}]

    post(client, owner, request)

    sent = json.loads(fake.calls[0].parts[0].text)
    assert sent["through"] == "2026-11-11"
    assert {e["date"] for e in sent["entries"]} == {"2026-11-09", "2026-11-11"}
    assert [d["date"] for d in sent["days"]] == ["2026-11-09", "2026-11-11"]
    assert set(sent["days"][0]) == {"date", "weekday", "mood", "place", "caption"}
    for left_out in ("body", "stats", "previousStats", "previousThreads"):
        assert left_out not in sent
    # Indonesian and English are sent as written.
    assert sample("week")["entries"][0]["text"] in fake.calls[0].parts[0].text


def test_the_prompt_comes_from_its_own_file_and_the_usage_line_names_summary(client, fake, owner, capsys):
    fake.answer = ANSWER

    post(client, owner, so_far())

    assert summary.PROMPT_PATH.name == "summary.md"
    assert fake.calls[0].config.system_instruction == summary.PROMPT_PATH.read_text(encoding="utf-8")
    lines = [json.loads(line) for line in capsys.readouterr().out.splitlines() if line.startswith("{")]
    assert [line["feature"] for line in lines if line.get("event") == "model_usage"] == ["summary"]


@pytest.mark.parametrize("blank", [{"summary": "   "}, {"summary": ""}, {"text": "wrong shape"}, {"summary": None}])
def test_a_blank_summary_is_asked_for_again_once(client, fake, owner, blank):
    fake.answers = [blank, ANSWER]

    response = post(client, owner, so_far())

    assert response.status_code == 200
    assert response.json() == ANSWER
    assert len(fake.calls) == 2
    assert "summary" in fake.calls[1].parts[-1].text


def test_a_summary_still_blank_after_the_retry_is_an_error_the_app_retries(client, fake, owner):
    fake.answer = {"summary": " "}

    response = post(client, owner, so_far())

    assert response.status_code == 502
    assert response.json()["error"]
    assert len(fake.calls) == 2


@pytest.mark.parametrize(
    "change",
    [
        {"through": None},
        {"through": "yesterday"},
        {"through": "2026-11-08"},  # before the period
        {"through": "2026-11-16"},  # after it
        {"through": "2026-11-09", "entries": [{"date": "2026-11-10", "text": "Later."}]},  # nothing up to through
        {"period": "decade"},
        {"entries": []},
    ],
)
def test_a_request_that_is_not_a_period_so_far_is_refused(client, fake, owner, change):
    request = {**so_far(), **change}
    if change.get("through") is None and "through" in change:
        del request["through"]

    response = post(client, owner, request)

    assert response.status_code == 400
    assert fake.calls == []


def test_a_request_that_is_not_json_is_refused(client, fake, owner):
    response = client.post("/v1/summary", content=b"not json", headers={**owner, "Content-Type": "application/json"})

    assert response.status_code == 400
    assert fake.calls == []


def test_the_prompt_keeps_the_summary_plain_and_ongoing():
    prompt = summary.PROMPT_PATH.read_text(encoding="utf-8")
    assert "time order" in prompt
    assert "No numbers or counts other than dates" in prompt
    assert "no advice" in prompt and "no medical claims" in prompt
    assert 'never "you missed"' in prompt
    assert "60 to 90 words for a week, 90 to 140 for a month or a year" in prompt
    assert "Halfway through" in prompt
