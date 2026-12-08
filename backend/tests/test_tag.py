import json

import pytest

from app import tag

ENTRIES = [
    {"id": 11, "date": "2026-11-16", "text": "Abis gym pagi, terus meeting sama Raka soal launch."},
    {"id": 12, "date": "2026-11-17", "text": "Makan malam sama Ma. Mau ke gym besok."},
    {"id": 13, "date": "2026-11-18", "text": "Quiet day. Read on the train."},
]
VOCABULARY = {"topics": ["Work", "Family"], "habits": ["Gym"], "people": ["Mama", "Raka"]}
REQUEST = {"entries": ENTRIES, "vocabulary": VOCABULARY}

ANSWER = {
    "tags": [
        {"entryId": 11, "topics": ["Work"], "habits": ["Gym"], "people": ["Raka"]},
        {"entryId": 12, "topics": ["Family", "Food"], "habits": [], "people": ["Mama"]},
        {"entryId": 13, "topics": ["Reading"], "habits": ["Reading"], "people": []},
    ]
}
# Without tracked topics (older app builds) every item comes back with no themes.
RESULT = {"tags": [{**item, "themes": []} for item in ANSWER["tags"]]}


def post(client, owner, body):
    return client.post("/v1/tag", json=body, headers=owner)


def test_tags_come_back_one_item_per_entry_in_the_order_sent(client, fake, owner):
    fake.answer = {"tags": list(reversed(ANSWER["tags"]))}

    response = post(client, owner, REQUEST)

    assert response.status_code == 200
    assert response.json() == RESULT
    assert len(fake.calls) == 1


def test_the_entries_and_vocabulary_reach_the_model_and_the_prompt_comes_from_its_file(client, fake, owner):
    fake.answer = ANSWER

    post(client, owner, REQUEST)

    sent = json.loads(fake.calls[0].parts[0].text)
    assert sent["vocabulary"] == VOCABULARY
    assert [e["id"] for e in sent["entries"]] == [11, 12, 13]
    assert "Abis gym pagi" in fake.calls[0].parts[0].text
    assert fake.calls[0].config.system_instruction == tag.PROMPT_PATH.read_text(encoding="utf-8")
    assert fake.calls[0].config.response_schema == tag.SCHEMA


def test_the_route_also_answers_without_the_v1_prefix(client, fake, owner):
    fake.answer = ANSWER

    assert client.post("/tag", json=REQUEST, headers=owner).status_code == 200


def test_a_stranger_cannot_tag(client, fake):
    response = client.post("/v1/tag", json=REQUEST, headers={"Authorization": "Bearer stranger-token"})

    assert response.status_code == 403
    assert fake.calls == []


# Name consistency against the vocabulary


def test_names_are_spelled_as_the_vocabulary_spells_them(client, fake, owner):
    fake.answer = {
        "tags": [
            {"entryId": 11, "topics": ["work", " WORK "], "habits": ["gym."], "people": ["raka"]},
            {"entryId": 12, "topics": ["family"], "habits": [], "people": ["mama"]},
        ]
    }

    body = post(client, owner, REQUEST).json()

    assert body["tags"][0] == {"entryId": 11, "topics": ["Work"], "habits": ["Gym"], "people": ["Raka"], "themes": []}
    assert body["tags"][1]["people"] == ["Mama"]
    assert body["tags"][1]["topics"] == ["Family"]


def test_a_new_name_is_kept_tidied(client, fake, owner):
    fake.answer = {"tags": [{"entryId": 13, "topics": ["  train   rides "], "habits": [], "people": []}]}

    body = post(client, owner, REQUEST).json()

    assert body["tags"] == [{"entryId": 13, "topics": ["Train rides"], "habits": [], "people": [], "themes": []}]


def test_a_person_mapped_to_the_vocabulary_is_kept_but_an_invented_one_is_dropped(client, fake, owner):
    # Entry 12 says "Ma"; mapping it to the known "Mama" is the model's job and is kept.
    # "Budi" is in neither the entry nor the vocabulary.
    fake.answer = {"tags": [{"entryId": 12, "topics": [], "habits": [], "people": ["Mama", "Budi"]}]}

    body = post(client, owner, REQUEST).json()

    assert body["tags"][0]["people"] == ["Mama"]


def test_a_new_person_written_in_the_entry_is_kept(client, fake, owner):
    request = {"entries": [{"id": 1, "date": "2026-11-20", "text": "Ngopi sama Bu Sari."}], "vocabulary": VOCABULARY}
    fake.answer = {"tags": [{"entryId": 1, "topics": [], "habits": [], "people": ["Bu Sari"]}]}

    assert post(client, owner, request).json()["tags"][0]["people"] == ["Bu Sari"]


def test_at_most_three_topics(client, fake, owner):
    fake.answer = {"tags": [{"entryId": 11, "topics": ["Work", "Launch", "Health", "Money"], "habits": [], "people": []}]}

    assert post(client, owner, REQUEST).json()["tags"][0]["topics"] == ["Work", "Launch", "Health"]


def test_entries_that_were_not_sent_are_dropped_and_left_out_ones_are_not_invented(client, fake, owner):
    fake.answer = {
        "tags": [
            {"entryId": 99, "topics": ["Work"], "habits": [], "people": []},
            {"entryId": 11, "topics": ["Work"], "habits": [], "people": []},
            {"entryId": 11, "topics": ["Other"], "habits": [], "people": []},
        ]
    }

    body = post(client, owner, REQUEST).json()

    # 12 and 13 were left out by the model: the phone asks for them again later.
    assert body["tags"] == [{"entryId": 11, "topics": ["Work"], "habits": [], "people": [], "themes": []}]


# Schema validation


def test_an_answer_in_the_wrong_shape_is_asked_for_once_more(client, fake, owner):
    fake.answers = [{"tags": [{"entryId": "eleven", "topics": "Work"}]}, ANSWER]

    response = post(client, owner, REQUEST)

    assert response.status_code == 200
    assert response.json() == RESULT
    assert len(fake.calls) == 2
    assert "did not match" in fake.calls[1].parts[-1].text


def test_two_answers_in_the_wrong_shape_are_an_error(client, fake, owner):
    fake.answers = [{"nope": 1}, {"tags": "no"}]

    response = post(client, owner, REQUEST)

    assert response.status_code == 502
    assert len(fake.calls) == 2


@pytest.mark.parametrize(
    "body, message",
    [
        ({}, "entries"),
        ({"entries": []}, "entries"),
        ({"entries": [{"id": i, "text": "x"} for i in range(21)]}, "at most 20"),
        ({"entries": [{"id": "1", "text": "x"}]}, "id"),
        ({"entries": [{"id": True, "text": "x"}]}, "id"),
        ({"entries": [{"id": 1, "text": "  "}]}, "no text"),
        ({"entries": [{"id": 1, "text": "a"}, {"id": 1, "text": "b"}]}, "twice"),
        ({"entries": [{"id": 1, "text": "a"}], "vocabulary": {"people": "Mama"}}, "vocabulary.people"),
    ],
)
def test_bad_requests_are_refused_before_the_model_is_asked(client, fake, owner, body, message):
    response = post(client, owner, body)

    assert response.status_code == 400
    assert message in response.json()["error"]
    assert fake.calls == []


def test_vocabulary_is_optional_and_tidied():
    checked = tag.check_request({"entries": [{"id": 1, "text": " a "}], "vocabulary": {"people": ["mama", "Mama", " "]}})

    assert checked["entries"] == [{"id": 1, "date": "", "text": "a"}]
    assert checked["vocabulary"] == {"topics": [], "habits": [], "people": ["Mama"]}
    assert tag.check_request({"entries": [{"id": 1, "text": "a"}]})["vocabulary"] == {"topics": [], "habits": [], "people": []}


def test_the_usage_line_names_the_tag_feature(client, fake, owner, capsys):
    fake.answer = ANSWER

    post(client, owner, REQUEST)

    lines = [json.loads(l) for l in capsys.readouterr().out.splitlines() if l.startswith("{")]
    assert any(l.get("feature") == "tag" for l in lines)


def test_the_prompt_says_tired_not_sleep_and_names_activities():
    prompt = tag.PROMPT_PATH.read_text(encoding="utf-8")
    assert '"Tired"' in prompt and '"Sleep"' not in prompt
    for activity in ("Gym", "Running", "Walking", "Swimming", "Freediving", "Yoga", "Cycling"):
        assert f'"{activity}"' in prompt


# Tracked topics and themes


ENTRY_APP = {
    "id": 14,
    "date": "2026-11-19",
    "text": "Begadang lagi benerin app-nya.\nStayed up   fixing the app again, padahal besok meeting sama Raka.",
}
TRACKED = [
    {"name": "Work", "description": "The office, meetings, the launch"},
    {"name": "Family", "description": None},
]
TRACKED_REQUEST = {
    "entries": [*ENTRIES, ENTRY_APP],
    "topics": TRACKED,
    "vocabulary": {"topics": ["Kerjaan"], "habits": ["Gym"], "people": ["Mama", "Raka"], "themes": ["Side projects"]},
}


def tracked_answer(**fields) -> dict:
    return {"tags": [{"entryId": 14, "topics": [], "habits": [], "people": [], "themes": [], **fields}]}


def test_tracked_topics_and_themes_reach_the_model_with_their_own_schema(client, fake, owner):
    fake.answer = tracked_answer()

    post(client, owner, TRACKED_REQUEST)

    sent = json.loads(fake.calls[0].parts[0].text)
    assert sent["topics"] == TRACKED
    # Free topics are not used with a tracked list; themes are, for their spelling.
    assert sent["vocabulary"] == {"habits": ["Gym"], "people": ["Mama", "Raka"], "themes": ["Side projects"]}
    assert fake.calls[0].config.response_schema == tag.TRACKED_SCHEMA


def test_only_tracked_topics_are_kept_and_synonyms_and_new_names_are_dropped(client, fake, owner):
    fake.answer = tracked_answer(topics=["Job", "Work", "Kerjaan", "Launch", "Work"])

    body = post(client, owner, TRACKED_REQUEST).json()

    assert body["tags"][0]["topics"] == ["Work"]


def test_a_case_variant_of_a_tracked_topic_is_spelled_as_the_list_does(client, fake, owner):
    fake.answer = tracked_answer(topics=["work", " FAMILY "])

    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["topics"] == ["Work", "Family"]


def test_tracked_names_are_kept_exactly_as_the_user_spelled_them(client, fake, owner):
    request = {**TRACKED_REQUEST, "topics": [{"name": "  tech Cantik ", "description": None}]}
    fake.answer = tracked_answer(topics=["Tech Cantik", "tech Cantik"])

    assert post(client, owner, request).json()["tags"][0]["topics"] == ["tech Cantik"]


def test_an_empty_tracked_list_means_no_topics(client, fake, owner):
    fake.answer = tracked_answer(topics=["Work"], themes=[{"name": "Side projects", "quote": "fixing the app again"}])

    body = post(client, owner, {**TRACKED_REQUEST, "topics": []}).json()

    assert body["tags"][0]["topics"] == []
    assert body["tags"][0]["themes"] == [{"name": "Side projects", "quote": "fixing the app again"}]


def test_a_good_theme_is_kept_spelled_as_before_with_the_quote_as_the_entry_has_it(client, fake, owner):
    # Whitespace and case differ from the entry; the entry's own spelling comes back.
    fake.answer = tracked_answer(themes=[{"name": "side Projects", "quote": "“stayed up fixing the APP again”"}])

    body = post(client, owner, TRACKED_REQUEST).json()

    assert body["tags"][0]["themes"] == [{"name": "Side projects", "quote": "Stayed up fixing the app again"}]


@pytest.mark.parametrize(
    "theme",
    [
        {"name": "Morning runs", "quote": "benerin app-nya"},  # movement
        {"name": "Gym", "quote": "benerin app-nya"},
        {"name": "Olahraga", "quote": "benerin app-nya"},
        {"name": "work", "quote": "benerin app-nya"},  # a tracked topic, any case
        {"name": "Raka", "quote": "meeting sama Raka"},  # a person
        {"name": "Side projects", "quote": "I stayed up late fixing my app"},  # not their words
        {"name": "Side projects", "quote": "stayed up fixing the app again, padahal besok meeting sama Raka and more"},
        {"name": "Side projects", "quote": ""},
        {"name": "Late nights fixing apps", "quote": "benerin app-nya"},  # more than three words
        {"name": "", "quote": "benerin app-nya"},
    ],
)
def test_a_theme_that_breaks_a_rule_is_dropped(client, fake, owner, theme):
    fake.answer = tracked_answer(themes=[theme])

    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["themes"] == []


def test_a_quote_from_another_entry_is_dropped(client, fake, owner):
    fake.answer = {"tags": [
        {"entryId": 13, "topics": [], "habits": [], "people": [], "themes": [{"name": "Side projects", "quote": "benerin app-nya"}]},
    ]}

    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["themes"] == []


def test_at_most_two_themes_without_repeats(client, fake, owner):
    fake.answer = tracked_answer(themes=[
        {"name": "Side projects", "quote": "benerin app-nya"},
        {"name": "Side Projects", "quote": "fixing the app"},
        {"name": "Late nights", "quote": "Begadang lagi"},
        {"name": "Apps", "quote": "the app"},
    ])

    themes = post(client, owner, TRACKED_REQUEST).json()["tags"][0]["themes"]

    assert [t["name"] for t in themes] == ["Side projects", "Late nights"]


def test_a_theme_missing_its_quote_is_dropped_without_asking_again(client, fake, owner):
    fake.answer = tracked_answer(themes=[{"name": "Side projects"}])

    response = post(client, owner, TRACKED_REQUEST)

    assert response.status_code == 200
    assert response.json()["tags"][0]["themes"] == []
    assert len(fake.calls) == 1


def test_without_tracked_topics_themes_are_always_empty(client, fake, owner):
    fake.answer = {"tags": [
        {"entryId": 11, "topics": ["Launch"], "habits": [], "people": [], "themes": [{"name": "Launch", "quote": "soal launch"}]},
    ]}

    body = post(client, owner, REQUEST).json()

    # Free topics as before, and no themes.
    assert body["tags"] == [{"entryId": 11, "topics": ["Launch"], "habits": [], "people": [], "themes": []}]
    assert fake.calls[0].config.response_schema == tag.SCHEMA


@pytest.mark.parametrize(
    "topics, message",
    [
        ("Work", "topics must be a list"),
        ([{"description": "x"}], "needs a name"),
        ([{"name": 3}], "needs a name"),
        ([{"name": "Work", "description": 3}], "description"),
    ],
)
def test_bad_tracked_topics_are_refused(client, fake, owner, topics, message):
    response = post(client, owner, {**TRACKED_REQUEST, "topics": topics})

    assert response.status_code == 400
    assert message in response.json()["error"]
    assert fake.calls == []


def test_tracked_topics_are_tidied():
    checked = tag.check_request({
        "entries": [{"id": 1, "text": "a"}],
        "topics": [{"name": " Work "}, {"name": "Work", "description": "again"}, {"name": " "}, {"name": "Family", "description": "  "}],
        "vocabulary": {"themes": ["side projects", "Side projects"]},
    })

    assert checked["topics"] == [{"name": "Work", "description": None}, {"name": "Family", "description": None}]
    assert checked["vocabulary"] == {"habits": [], "people": [], "themes": ["Side projects"]}


def test_the_prompt_holds_topics_to_the_tracked_list_and_habits_to_movement():
    prompt = tag.PROMPT_PATH.read_text(encoding="utf-8")
    assert "`themes`" in prompt and "copied exactly" in prompt
    assert "Never a synonym" in prompt
    assert '"Reading", "Cooking", "Journaling", "Praying" are never habits' in prompt


def test_felt_comes_back_with_a_tracked_list_as_one_of_three_labels_or_none(client, fake, owner):
    fake.answer = tracked_answer(felt="Tired")
    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["felt"] == "tired"

    fake.answer = tracked_answer(felt="anxious")
    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["felt"] is None

    fake.answer = tracked_answer(felt="none")
    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["felt"] is None


def test_an_answer_without_felt_still_reads(client, fake, owner):
    fake.answer = tracked_answer()
    assert post(client, owner, TRACKED_REQUEST).json()["tags"][0]["felt"] is None


def test_older_requests_get_no_felt(client, fake, owner):
    fake.answer = ANSWER
    assert all("felt" not in item for item in post(client, owner, REQUEST).json()["tags"])


def test_the_tracked_schema_asks_for_felt():
    item = tag.TRACKED_SCHEMA["properties"]["tags"]["items"]
    assert item["properties"]["felt"]["enum"] == ["calm", "tired", "cheerful", "none"]
    assert "felt" in item["required"]
    assert "felt" not in tag.SCHEMA["properties"]["tags"]["items"]["properties"]
