import json

import pytest

from app import recap

from conftest import sample

# What a well-behaved model writes for tests/samples/week.json (9 to 15 November 2026;
# entries on the 9th, 11th, 13th and 14th).
WEEK_ANSWER = sample("week_answer")
# The sample has no body data, so the body chapter comes back empty.
# The sample's quote names no days, so it draws on its one date.
WEEK_RESULT = {
    "schemaVersion": 2,
    **WEEK_ANSWER,
    "quote": {**WEEK_ANSWER["quote"], "days": [WEEK_ANSWER["quote"]["date"]]},
    "body": {"finding": "", "lines": []},
    # Without `rows` and `moodDays` there is nothing to summarise per row or per side.
    "itemSummaries": [],
    "moodDrivers": {"good": [], "harder": []},
}


def post(client, owner, body):
    return client.post("/v1/recap", json=body, headers=owner)


# The request and the prompt


@pytest.mark.parametrize("period", ["week", "month", "year"])
def test_the_entries_reach_the_model_as_they_were_sent(client, fake, owner, period):
    request = sample(period)
    first = request["entries"][0]
    fake.answer = {**WEEK_ANSWER, "quote": {"text": first["text"], "date": first["date"]}}

    response = post(client, owner, request)

    assert response.status_code == 200
    assert json.loads(fake.calls[0].parts[0].text) == request
    # Indonesian and English are sent as written, not as escape codes.
    assert first["text"] in fake.calls[0].parts[0].text


def test_the_prompt_comes_from_its_own_file(client, fake, owner):
    fake.answer = WEEK_ANSWER

    post(client, owner, sample("week"))

    assert recap.PROMPT_PATH.name == "recap.md"
    assert fake.calls[0].config.system_instruction == recap.PROMPT_PATH.read_text(encoding="utf-8")


def test_a_recap_comes_back_in_the_shape_the_app_reads(client, fake, owner):
    fake.answer = WEEK_ANSWER

    response = post(client, owner, sample("week"))

    assert response.status_code == 200
    assert response.json() == WEEK_RESULT
    assert len(fake.calls) == 1


def test_the_recap_also_answers_without_the_v1_prefix(client, fake, owner):
    fake.answer = WEEK_ANSWER

    response = client.post("/recap", json=sample("week"), headers=owner)

    assert response.status_code == 200


# The quote


def test_a_paraphrased_quote_is_kept_as_the_model_wrote_it(client, fake, owner):
    quote = {"text": "Deadline dulu, then finally a quiet morning.", "date": "2026-11-14", "days": ["2026-11-09", "2026-11-14"]}
    fake.answer = {**WEEK_ANSWER, "quote": quote}

    body = post(client, owner, sample("week")).json()

    assert body["quote"] == quote
    # No longer held to the entries word for word, so no second call.
    assert len(fake.calls) == 1


def test_a_quote_is_tidied_and_keeps_only_real_days(client, fake, owner):
    fake.answer = {
        **WEEK_ANSWER,
        # The 10th has no entries and the 16th is next week.
        "quote": {"text": "  “Capek,   but the week\nended quiet.”", "date": "2026-11-10", "days": ["2026-11-16", "2026-11-11", "2026-11-13"]},
    }

    body = post(client, owner, sample("week")).json()

    # The claimed day is not real, so the last real day it draws on stands in.
    assert body["quote"] == {"text": "Capek, but the week ended quiet.", "date": "2026-11-13", "days": ["2026-11-11", "2026-11-13"]}


def test_a_quote_with_no_real_day_is_dated_to_the_last_day_with_entries(client, fake, owner):
    fake.answer = {**WEEK_ANSWER, "quote": {"text": "A week that started loud and ended quiet.", "date": "", "days": []}}

    body = post(client, owner, sample("week")).json()

    assert body["quote"] == {"text": "A week that started loud and ended quiet.", "date": "2026-11-14", "days": ["2026-11-14"]}


def test_a_very_long_quote_is_cut_at_a_word(client, fake, owner):
    fake.answer = {**WEEK_ANSWER, "quote": {"text": "kata " * 100, "date": "2026-11-14", "days": []}}

    text = post(client, owner, sample("week")).json()["quote"]["text"]

    assert len(text) <= recap.MAX_WRITTEN_QUOTE + 1
    assert text.endswith("kata…")


@pytest.mark.parametrize("quote", [{"text": "", "date": ""}, {"text": " “ok” ", "date": "2026-11-14"}])
def test_a_missing_quote_is_picked_from_the_entries_without_asking_again(client, fake, owner, quote):
    fake.answer = {**WEEK_ANSWER, "quote": quote}

    body = post(client, owner, sample("week")).json()

    assert len(fake.calls) == 1
    entries = {(e["date"], e["text"]) for e in sample("week")["entries"]}
    assert body["quote"]["text"]
    assert body["quote"]["days"] == [body["quote"]["date"]]
    assert any(date == body["quote"]["date"] and body["quote"]["text"] in text for date, text in entries)


def test_the_prompt_lets_the_quote_paraphrase_and_combine():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")
    assert "does not have to be word for word" in prompt
    assert "put together a few of their lines" in prompt


def test_the_picked_quote_is_a_whole_sentence():
    texts = {"2026-11-09": ["Pendek.", "Kalimat pertama yang cukup panjang. Kalimat kedua juga ada di sini."]}

    assert recap.fallback_quote(texts) == ("Kalimat pertama yang cukup panjang.", "2026-11-09")


# The shape of the letter


def test_the_reply_holds_only_what_the_letter_shows(client, fake, owner):
    # A model that still writes the old chapters is not passed on.
    fake.answer = {
        **WEEK_ANSWER,
        "howYouFelt": {"text": "Steady.", "days": ["2026-11-09"]},
        "threads": [{"title": "Kerjaan", "line": "Deadline.", "days": ["2026-11-09"]}],
        "dayByDay": [{"date": "2026-11-09", "line": "Meeting."}],
        "wins": [{"text": "Real.", "date": "2026-11-14"}],
        "stillOpen": [],
        "question": "What next?",
    }

    body = post(client, owner, sample("week")).json()

    assert set(body) == {"schemaVersion", "title", "quote", "summary", "note", "tries", "body", "itemSummaries", "moodDrivers"}
    assert set(body["body"]) == {"finding", "lines"}


def test_the_old_chapters_are_gone_from_the_schema_and_the_prompt():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")
    for old in ("howYouFelt", "threads", "dayByDay", "wins", "stillOpen", "question", "previousThreads"):
        assert old not in recap.SCHEMA["properties"]
        assert f"`{old}`" not in prompt
    assert set(recap.SCHEMA["required"]) == {
        "title", "quote", "summary", "note", "tries", "body", "itemSummaries", "moodDrivers"
    }


def test_tries_are_tidied_and_cut_to_two(client, fake, owner):
    fake.answer = {**WEEK_ANSWER, "tries": ["  Run at GBK   again. ", "", "Ask Ibu about the garden.", "A third."]}

    body = post(client, owner, sample("week")).json()

    assert body["tries"] == ["Run at GBK again.", "Ask Ibu about the garden."]
    assert recap.MAX_TRIES == 2


@pytest.mark.parametrize("tries", [[], ["  ", ""]])
def test_a_recap_without_anything_to_try_is_asked_for_again(client, fake, owner, tries):
    fake.answers = [{**WEEK_ANSWER, "tries": tries}, WEEK_ANSWER]

    response = post(client, owner, sample("week"))

    assert response.status_code == 200
    assert response.json()["tries"] == WEEK_ANSWER["tries"]
    assert len(fake.calls) == 2
    assert "tries" in fake.calls[1].parts[-1].text


def test_the_prompt_asks_for_tries_drawn_from_the_entries():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")
    assert "`tries`" in prompt
    assert "drawn from what they wrote" in prompt
    assert "not a chore" in prompt


def test_the_recap_names_no_people_or_topics(client, fake, owner):
    # People and topics are counted on the phone from /tag's tags.
    month = sample("month")
    first = month["entries"][0]
    fake.answer = {
        **WEEK_ANSWER,
        "quote": {"text": first["text"], "date": first["date"]},
        "topPeople": [{"name": "Ibu", "count": 2}],
        "topTopics": [{"name": "Kerjaan", "count": 3}],
    }

    body = post(client, owner, month).json()

    assert "topPeople" not in body and "topTopics" not in body
    assert "topPeople" not in json.dumps(recap.SCHEMA)


# The summary


def test_the_summary_comes_back_trimmed(client, fake, owner):
    fake.answer = {**WEEK_ANSWER, "summary": "  On Monday the deadline moved.  "}

    body = post(client, owner, sample("week")).json()

    assert body["summary"] == "On Monday the deadline moved."
    assert "summary" in recap.SCHEMA["required"]


@pytest.mark.parametrize("summary", [None, "", "   "])
def test_a_recap_without_a_summary_is_asked_for_again(client, fake, owner, summary):
    missing = {k: v for k, v in WEEK_ANSWER.items() if k != "summary"}
    if summary is not None:
        missing["summary"] = summary
    fake.answers = [missing, WEEK_ANSWER]

    response = post(client, owner, sample("week"))

    assert response.status_code == 200
    assert response.json()["summary"] == WEEK_ANSWER["summary"]
    assert len(fake.calls) == 2
    assert "summary" in fake.calls[1].parts[-1].text


def test_the_prompt_asks_for_the_summary_in_time_order():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")

    assert "`summary`" in prompt and "time order" in prompt
    assert "topPeople" not in prompt


# Parsing


def test_an_answer_that_does_not_parse_is_asked_for_again_once(client, fake, owner):
    broken = {key: value for key, value in WEEK_ANSWER.items() if key != "note"}
    fake.answers = [broken, WEEK_ANSWER]

    response = post(client, owner, sample("week"))

    assert response.status_code == 200
    assert len(fake.calls) == 2
    assert "note" in fake.calls[1].parts[-1].text
    assert response.json() == WEEK_RESULT


@pytest.mark.parametrize("missing", ["title", "note", "summary"])
def test_an_answer_still_broken_after_the_retry_is_an_error_the_app_retries(client, fake, owner, missing):
    fake.answer = {**WEEK_ANSWER, missing: "  "}

    response = post(client, owner, sample("week"))

    assert response.status_code == 502
    assert response.json()["error"]
    assert len(fake.calls) == 2


def test_a_broken_answer_is_asked_for_again_once_and_then_used(client, fake, owner):
    broken = {key: value for key, value in WEEK_ANSWER.items() if key != "tries"}
    fake.answers = [broken, WEEK_ANSWER]

    response = post(client, owner, sample("week"))

    assert response.status_code == 200
    assert len(fake.calls) == 2


@pytest.mark.parametrize(
    "body",
    [
        b"not json",
        b"[]",
        json.dumps({**sample("week"), "period": "decade"}).encode(),
        json.dumps({**sample("week"), "entries": []}).encode(),
        json.dumps({**sample("week"), "entries": "all of them"}).encode(),
        json.dumps({**sample("week"), "start": "yesterday"}).encode(),
        json.dumps({**sample("week"), "start": "2026-11-15", "end": "2026-11-09"}).encode(),
    ],
)
def test_a_request_that_is_not_a_period_with_entries_is_refused(client, fake, owner, body):
    response = client.post("/v1/recap", content=body, headers={**owner, "Content-Type": "application/json"})

    assert response.status_code == 400
    assert fake.calls == []


# Old app versions


def test_previous_threads_from_an_old_app_are_ignored(client, fake, owner):
    fake.answer = WEEK_ANSWER
    request = {**sample("week"), "previousThreads": [{"title": "Deadline deck", "line": "Dimajuin Monday."}]}

    response = post(client, owner, request)

    assert response.status_code == 200
    assert "previousThreads" not in json.loads(fake.calls[0].parts[0].text)


def test_old_day_fields_and_sleep_are_tolerated_but_not_passed_on(client, fake, owner):
    fake.answer = WEEK_ANSWER
    request = sample("week")
    request["days"][0].update(
        {"workout": {"minutes": 45, "kinds": ["Running"]}, "sleepHours": 6.9,
         "cycle": {"phase": "BETWEEN", "cycleDay": 12, "periodDay": None}, "steps": 8123}
    )
    request["body"] = {"averageSleepHours": 6.8, "workoutDays": 3, "findings": [{"kind": "SLEEP", "notable": True}]}

    response = post(client, owner, request)

    assert response.status_code == 200
    sent = json.loads(fake.calls[0].parts[0].text)
    assert "workout" not in sent["days"][0] and "sleepHours" not in sent["days"][0] and "cycle" not in sent["days"][0]
    assert sent["days"][0]["steps"] == 8123
    assert "averageSleepHours" not in sent["body"]
    assert "sleep" not in json.dumps(sent).lower().replace("just want to sleep", "")


# The body chapter


def week_with_body() -> dict:
    """The week sample with movement on the 9th and 14th, the luteal phase on the 13th and 14th,
    a mood-only day on the 12th, and the phone's body stats."""
    request = sample("week")
    days = {day["date"]: day for day in request["days"]}
    days["2026-11-09"]["workouts"] = [{"activity": "Strength", "minutes": 45, "source": "health_connect"}]
    days["2026-11-09"]["activeKcal"] = 420
    days["2026-11-14"]["workouts"] = [{"activity": "Running", "minutes": None, "source": "writing"}]
    days["2026-11-14"]["steps"] = 11240
    days["2026-11-13"].update({"phase": "LUTEAL", "cycleDay": 22})
    days["2026-11-14"].update({"phase": "LUTEAL", "cycleDay": 23})
    request["days"].append({"date": "2026-11-12", "weekday": "Thursday", "mood": "BAD", "place": None, "caption": "",
                            "activeKcal": 130, "steps": None})
    request["body"] = {
        "usualMood": {"average": 3.4, "mood": "NEUTRAL", "days": 5},
        "moved": {"days": 2, "fromHealthConnect": 1, "onlyInWriting": 1, "healthConnectSince": "2026-06-03"},
        "movedVsOther": [
            {"label": "Days you moved", "days": 2, "averageMood": 3.5, "mood": "GOOD", "relative": "a little above your usual"},
            {"label": "Other days", "days": 3, "averageMood": 3.0, "mood": "NEUTRAL", "relative": "a little below your usual"},
        ],
        "activities": [{"activity": "Strength", "days": 1, "source": "health_connect"},
                       {"activity": "Running", "days": 1, "source": "writing"}],
        "activeKcal": [
            {"label": "over 350 kcal", "days": 1, "averageMood": None, "mood": None, "relative": None, "tooFew": True},
            {"label": "150–350 kcal", "days": 0, "averageMood": None, "mood": None, "relative": None, "tooFew": True},
            {"label": "under 150 kcal", "days": 1, "averageMood": None, "mood": None, "relative": None, "tooFew": True},
        ],
        "cycle": {"completeCycles": 3, "phases": [
            {"phase": "LUTEAL", "days": 2, "averageMood": 4.5, "mood": "GREAT", "relative": "above your usual"},
        ]},
    }
    return request


def answer_with_body(finding: str, *lines: str) -> dict:
    return {**WEEK_ANSWER, "body": {"finding": finding, "lines": list(lines)}}


GOOD_FINDING = "Your 2 days of moving were a little above your usual."
GOOD_LINE = "On the 14th you walked 11,240 steps and wrote about the quiet morning at GBK."


def test_the_body_data_reaches_the_model_as_it_was_sent(client, fake, owner):
    fake.answer = WEEK_ANSWER
    request = week_with_body()

    post(client, owner, request)

    sent = json.loads(fake.calls[0].parts[0].text)
    assert sent["body"] == request["body"]
    assert sent["days"][0]["workouts"] == [{"activity": "Strength", "minutes": 45, "source": "health_connect"}]


def test_a_body_chapter_with_only_numbers_the_phone_sent_is_kept(client, fake, owner):
    fake.answer = answer_with_body(f"  {GOOD_FINDING} ", GOOD_LINE)

    body = post(client, owner, week_with_body()).json()

    assert body["body"] == {"finding": GOOD_FINDING, "lines": [GOOD_LINE]}
    assert len(fake.calls) == 1


@pytest.mark.parametrize(
    "sentence",
    [
        "Your luteal days averaged 4.5, above your usual 3.4.",  # numbers from body
        "Days over 350 kcal (Health Connect's estimate) and under 150 kcal were both few.",  # digits inside labels
        "Health Connect only has data since 3 June 2026.",  # a date inside a string
        "The 45 minutes of strength on Monday, cycle day 22 on the 13th.",  # day fields and days of the month
        "On the 9th you burned 420 active kcal.",
        "Three strength days were your best ones.",  # number words are not checked
    ],
)
def test_numbers_from_the_request_and_dates_are_allowed(client, fake, owner, sentence):
    fake.answer = answer_with_body(sentence)

    body = post(client, owner, week_with_body()).json()

    assert body["body"]["finding"] == sentence
    assert len(fake.calls) == 1


def test_a_made_up_number_is_asked_for_again_once(client, fake, owner):
    fake.answers = [
        answer_with_body("Your active days were 40% better.", GOOD_LINE),
        answer_with_body(GOOD_FINDING, GOOD_LINE),
    ]

    response = post(client, owner, week_with_body())

    assert response.status_code == 200
    assert response.json()["body"] == {"finding": GOOD_FINDING, "lines": [GOOD_LINE]}
    assert len(fake.calls) == 2
    feedback = fake.calls[1].parts[-1].text
    assert "Your active days were 40% better." in feedback and "(40)" in feedback


def test_sentences_still_made_up_after_the_retry_are_dropped(client, fake, owner):
    fake.answers = [
        answer_with_body("Your 3 best days were active.", "You averaged 4.2 on gym days.", GOOD_LINE),
        answer_with_body("Moving days averaged 3.9.", GOOD_LINE, "That is 7 more steps than usual."),
    ]

    body = post(client, owner, week_with_body()).json()

    # A dropped finding is an empty heading; the good line stays.
    assert body["body"] == {"finding": "", "lines": [GOOD_LINE]}
    assert len(fake.calls) == 2


def test_a_recap_is_at_most_three_model_calls(client, fake, owner):
    broken = {key: value for key, value in WEEK_ANSWER.items() if key != "title"}
    fake.answers = [broken, answer_with_body("You moved 17 days.", GOOD_LINE), answer_with_body(GOOD_FINDING, "Up 40%.")]

    response = post(client, owner, week_with_body())

    assert response.status_code == 200
    assert response.json()["body"] == {"finding": GOOD_FINDING, "lines": []}
    assert len(fake.calls) == 3


@pytest.mark.parametrize(
    "sentence,ok",
    [
        ("You took 11,240 steps on Saturday.", True),
        ("You took 11.240 steps on Saturday.", True),
        ("You took 11240 steps on Saturday.", True),
        ("You took 11,241 steps on Saturday.", False),
        ("Friday the 13th was a luteal day.", True),
        ("The 20th was quieter.", False),
        ("November 2026 was a steady month.", True),
    ],
)
def test_thousands_separators_and_days_of_the_month(client, fake, owner, sentence, ok):
    fake.answers = [answer_with_body(sentence), answer_with_body(sentence)]

    body = post(client, owner, week_with_body()).json()

    assert body["body"]["finding"] == (sentence if ok else "")
    assert len(fake.calls) == (1 if ok else 2)


def test_body_lines_are_cut_to_two(client, fake, owner):
    fake.answer = answer_with_body(GOOD_FINDING, "One.", "", "Two.", "Three.")

    body = post(client, owner, week_with_body()).json()

    assert body["body"]["lines"] == ["One.", "Two."]


@pytest.mark.parametrize("body_value", [None, "missing"])
def test_a_body_chapter_written_without_body_data_is_emptied(client, fake, owner, body_value):
    # Days may still carry movement, but without the phone's body stats there is no chapter.
    request = week_with_body()
    if body_value == "missing":
        del request["body"]
    else:
        request["body"] = body_value
    fake.answer = answer_with_body("You moved 17 days and it lifted your mood.", "Made up.")

    body = post(client, owner, request).json()

    assert body["body"] == {"finding": "", "lines": []}
    # Nothing to check, so nothing to ask again about.
    assert len(fake.calls) == 1


def test_an_answer_without_a_body_chapter_still_reads(client, fake, owner):
    fake.answer = {key: value for key, value in WEEK_ANSWER.items() if key != "body"}

    response = post(client, owner, week_with_body())

    assert response.status_code == 200
    assert response.json()["body"] == {"finding": "", "lines": []}
    assert len(fake.calls) == 1


def test_numbers_are_read_with_their_separators():
    assert recap.numbers_in("11,240 steps, 3.4 average, 12.500 kcal, the 14th, 150–350 kcal, 2026-06-03.") == [
        [11240.0], [3.4], [12500.0, 12.5], [14.0], [150.0], [350.0], [2026.0], [6.0], [3.0]
    ]
    assert recap.numbers_in("three days, no digits") == []


def test_the_allowed_numbers_come_only_from_what_the_phone_sent():
    allowed = recap.allowed_numbers(recap.model_document(week_with_body()))

    assert {3.4, 2.0, 3.5, 350.0, 150.0, 2026.0, 6.0, 45.0, 420.0, 11240.0, 22.0, 130.0} <= allowed
    assert {9.0, 15.0} <= allowed and 16.0 not in allowed
    assert 4.2 not in allowed and 40.0 not in allowed
    # Booleans (tooFew) are not numbers, and a stray old `minutes` outside workouts is not read.
    only_flags = {"start": "2026-11-09", "end": "2026-11-15", "body": {"tooFew": True}, "days": [{"minutes": 50}]}
    assert recap.allowed_numbers(only_flags) == {2026.0, *(float(d) for d in range(9, 16))}


def test_the_prompt_keeps_the_body_chapter_to_patterns_not_causes():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")
    assert "`finding`" in prompt and "`lines`" in prompt
    assert "Only numbers from the document" in prompt
    assert "Patterns, not causes" in prompt
    assert '"lazy"' in prompt and "quieter days" in prompt
    assert "fewer than 2 days" in prompt and "`healthConnectSince`" in prompt
    assert "Never diagnose" in prompt and "never predict a period" in prompt
    assert "Medical words are fine" in prompt
    assert "Health Connect's estimate" in prompt
    for field in ("`workouts`", "`activeKcal`", "`steps`", "`phase`", "`cycleDay`"):
        assert field in prompt
    assert "sleep" not in prompt.lower()
    assert 'never "you missed"' in prompt
    assert "body" in recap.SCHEMA["required"]


# Row summaries and mood drivers


ROWS = {
    "topics": [{"name": "Work", "days": ["2026-11-09", "2026-11-11", "2026-11-13"]}],
    "activities": [{"name": "Running", "days": ["2026-11-14"]}],
    "people": [{"name": "Ibu", "days": ["2026-11-13", "2026-11-14"]}],
}
MOOD_DAYS = {"good": ["2026-11-13", "2026-11-14"], "harder": ["2026-11-09", "2026-11-11"]}


def week_with_rows(**changes) -> dict:
    """The week sample with the rows the phone shows, its good and harder days, and a
    workout on the 13th (so both good days are days they moved)."""
    request = {**sample("week"), "rows": ROWS, "moodDays": MOOD_DAYS, **changes}
    for day in request["days"]:
        if day["date"] == "2026-11-13":
            day["workouts"] = [{"activity": "Walking", "minutes": None, "source": "writing"}]
    return request


WORK = {"kind": "topic", "name": "Work", "text": "The deck deadline moved up on Monday and you sent it Wednesday night."}
IBU = {"kind": "person", "name": "Ibu", "text": "Dinner in Kemang on Friday, where she told you about the garden."}
RUNNING = {"kind": "activity", "name": "Running", "text": "A morning run at GBK on Saturday, then coffee."}
MOVED = {"text": "you moved on both of them", "kind": "moved", "name": "", "count": 2}
WITH_IBU = {"text": "both came with time with Ibu", "kind": "person", "name": "Ibu", "count": 2}
AT_WORK = {"text": "both had work deadlines in them", "kind": "topic", "name": "Work", "count": 2}


def answer_with_rows(summaries=(), good=(), harder=()) -> dict:
    return {**WEEK_ANSWER, "itemSummaries": list(summaries), "moodDrivers": {"good": list(good), "harder": list(harder)}}


def test_rows_and_mood_days_reach_the_model(client, fake, owner):
    fake.answer = WEEK_ANSWER

    post(client, owner, week_with_rows())

    sent = json.loads(fake.calls[0].parts[0].text)
    assert sent["rows"] == ROWS
    assert sent["moodDays"] == MOOD_DAYS


def test_row_summaries_and_drivers_that_keep_the_rules_come_back(client, fake, owner):
    fake.answer = answer_with_rows([WORK, {**IBU, "text": "  Dinner in Kemang   on Friday. "}, RUNNING], [MOVED, WITH_IBU], [AT_WORK])

    body = post(client, owner, week_with_rows()).json()

    assert body["itemSummaries"] == [WORK, {**IBU, "text": "Dinner in Kemang on Friday."}, RUNNING]
    assert body["moodDrivers"] == {"good": [MOVED, WITH_IBU], "harder": [AT_WORK]}
    assert len(fake.calls) == 1


def test_a_summary_for_a_row_that_was_not_sent_is_dropped(client, fake, owner):
    fake.answer = answer_with_rows([
        {"kind": "topic", "name": "Kerjaan", "text": "Not a row."},
        {"kind": "topic", "name": "work", "text": "Not the row's exact name."},
        {"kind": "person", "name": "Work", "text": "The wrong kind."},
        {"kind": "place", "name": "Kemang", "text": "Not a kind."},
        WORK,
        {**WORK, "text": "A second one for the same row."},
        {"kind": "person", "name": "Ibu", "text": "x" * 201},
        {"kind": "activity", "name": "Running", "text": "Health Connect logged a run on Saturday."},
        {"kind": "activity", "name": "Running", "text": "  "},
    ])

    assert post(client, owner, week_with_rows()).json()["itemSummaries"] == [WORK]


@pytest.mark.parametrize(
    "text",
    [
        "the gym lifted your mood",
        "Work deadlines CAUSED them",
        "they came because you moved",
        "moving made you lighter",
        "a run boosted both",
        "running led to them",
        "thanks to Ibu",
        "time with Ibu helped",
        "a boost from moving",
        "what could cause them: moving",
    ],
)
def test_a_driver_that_says_why_is_dropped(client, fake, owner, text):
    fake.answer = answer_with_rows(good=[{**MOVED, "text": text}, WITH_IBU])

    assert post(client, owner, week_with_rows()).json()["moodDrivers"]["good"] == [WITH_IBU]


def test_causal_words_are_matched_as_whole_words():
    assert recap.CAUSAL.search("came with a helpful talk") is None
    assert recap.CAUSAL.search("came after a causeway walk") is None
    assert recap.CAUSAL.search("Lifted") is not None


def test_drivers_that_are_not_rows_or_have_the_wrong_count_are_dropped(client, fake, owner):
    fake.answer = answer_with_rows(good=[
        {"text": "both had Mama", "kind": "person", "name": "Mama", "count": 2},  # not a row
        {"text": "both had work", "kind": "topic", "name": "Work", "count": 2},  # really on 1 of them
        {"text": "one had work", "kind": "topic", "name": "Work", "count": 1},  # too few
        {"text": "you moved", "kind": "moved", "name": "Running", "count": 2},  # moved has no name
        {"text": "luteal days", "kind": "phase", "name": "luteal", "count": 2},  # no phases sent
        {"text": "both had Ibu", "kind": "person", "name": "Ibu", "count": "2"},
        MOVED,
    ])

    assert post(client, owner, week_with_rows()).json()["moodDrivers"]["good"] == [MOVED]


def test_a_driver_needs_half_of_that_sides_days():
    request = {"period": "month", "days": []}
    days = [f"2026-11-{d:02d}" for d in range(1, 8)]
    rows = recap.tidy_rows({"topics": [{"name": "Work", "days": days[:4]}], "people": [{"name": "Ibu", "days": days[:3]}]})
    raw = {"moodDrivers": {"good": [
        {"text": "had work", "kind": "topic", "name": "Work", "count": 4},
        {"text": "had Ibu", "kind": "person", "name": "Ibu", "count": 3},
    ], "harder": []}}

    drivers = recap.mood_drivers(raw, request, rows, {"good": days, "harder": []})

    # 7 good days: at least 4 (half, rounded up).
    assert [d["name"] for d in drivers["good"]] == ["Work"]


def test_a_side_with_fewer_than_two_days_is_always_empty(client, fake, owner):
    fake.answer = answer_with_rows(good=[MOVED, WITH_IBU], harder=[{**AT_WORK, "count": 1}])

    body = post(client, owner, week_with_rows(moodDays={"good": MOOD_DAYS["good"], "harder": ["2026-11-09"]})).json()

    assert body["moodDrivers"] == {"good": [MOVED, WITH_IBU], "harder": []}


def test_at_most_three_drivers_a_side_and_no_repeats(client, fake, owner):
    request = week_with_rows()
    request["days"] = [{**day, "phase": "LUTEAL", "cycleDay": 20} for day in request["days"]]
    luteal = {"text": "both were luteal days", "kind": "phase", "name": "luteal", "count": 2}
    fake.answer = answer_with_rows(good=[MOVED, {**MOVED, "text": "again"}, WITH_IBU, luteal, {**WITH_IBU, "text": "x"}])

    good = post(client, owner, request).json()["moodDrivers"]["good"]

    # With phases sent, a phase bullet is fine.
    assert good == [MOVED, WITH_IBU, luteal]


@pytest.mark.parametrize("missing", ["rows", "moodDays", "both"])
def test_without_rows_or_mood_days_both_come_back_empty(client, fake, owner, missing):
    request = week_with_rows()
    for key in (["rows", "moodDays"] if missing == "both" else [missing]):
        del request[key]
    fake.answer = answer_with_rows([WORK], [MOVED, WITH_IBU], [AT_WORK])

    body = post(client, owner, request).json()

    assert body["moodDrivers"] == {"good": [], "harder": []}
    assert body["itemSummaries"] == ([WORK] if missing == "moodDays" else [])


@pytest.mark.parametrize(
    "written",
    [
        {"itemSummaries": "nope", "moodDrivers": "nope"},
        {"itemSummaries": [None, 3, {"kind": "topic"}], "moodDrivers": {"good": [None, {"count": 2}], "harder": "x"}},
        {},
    ],
)
def test_broken_summaries_or_drivers_never_cost_a_retry_or_the_recap(client, fake, owner, written):
    fake.answer = {**{k: v for k, v in WEEK_ANSWER.items()}, **written}

    response = post(client, owner, week_with_rows())

    assert response.status_code == 200
    assert response.json()["itemSummaries"] == []
    assert response.json()["moodDrivers"] == {"good": [], "harder": []}
    assert len(fake.calls) == 1


def test_the_prompt_asks_for_row_summaries_and_drivers_without_causes():
    prompt = recap.PROMPT_PATH.read_text(encoding="utf-8")
    assert "`itemSummaries`" in prompt and "`moodDrivers`" in prompt
    assert "Never mention Health Connect" in prompt
    for word in ("because", "made you", "lifted", "boosted", "led to", "thanks to", "helped"):
        assert f'"{word}"' in prompt
    assert "at least half" in prompt
    assert "fewer than 2 days in `moodDays`" in prompt
