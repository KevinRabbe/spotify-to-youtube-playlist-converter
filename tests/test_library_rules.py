import unittest
from datetime import datetime, timezone

from library_rules import RuleValidationError, evaluate, validate_rules


class LibraryRuleTests(unittest.TestCase):
    def setUp(self):
        self.tracks = [
            {"video_id": "track01", "title": "Alpha", "artist": "Aster", "genre": "Jazz", "duration_seconds": 180, "play_count": 4, "favorite": True, "custom_tags": ["warm", "late"], "playlist_ids": ["lp_one"], "added_at": "2026-01-03", "last_played_at": "2026-12-01"},
            {"video_id": "track02", "title": "Beta", "artist": "Birch", "genre": "Rock", "duration_seconds": 240, "play_count": 1, "favorite": False, "custom_tags": ["warm"], "playlist_ids": ["lp_two"], "added_at": "2026-01-02", "last_played_at": "2026-12-02"},
            {"video_id": "track03", "title": "Gamma", "artist": "Aster", "genre": "Folk", "duration_seconds": 95, "play_count": 0, "favorite": False, "custom_tags": [], "playlist_ids": [], "added_at": "2026-01-01", "last_played_at": ""},
        ]

    def test_grouped_and_or_conditions_and_exclusion(self):
        rules = {"logic": "and", "rules": [
            {"field": "artist", "operator": "eq", "value": "Aster"},
            {"logic": "or", "rules": [
                {"field": "favorite", "operator": "eq", "value": True},
                {"field": "custom_tags", "operator": "contains", "value": "warm", "exclude": True},
            ]},
        ]}
        self.assertEqual([row["video_id"] for row in evaluate(self.tracks, rules)], ["track01", "track03"])

    def test_sort_and_limit_are_applied_after_matching(self):
        rules = {"logic": "and", "rules": [], "sort": {"field": "duration_seconds", "direction": "desc"}, "limit": 2}
        self.assertEqual([row["video_id"] for row in evaluate(self.tracks, rules)], ["track02", "track01"])

    def test_empty_groups_match_all_or_none_by_logic(self):
        self.assertEqual(len(evaluate(self.tracks, {"logic": "and", "rules": []})), 3)
        self.assertEqual(len(evaluate(self.tracks, {"logic": "or", "rules": []})), 0)

    def test_rejects_unknown_field_invalid_operator_and_smart_playlist_cycle(self):
        for rule_set in (
            {"logic": "and", "rules": [{"field": "secret", "operator": "eq", "value": "x"}]},
            {"logic": "and", "rules": [{"field": "artist", "operator": "regex", "value": ".*"}]},
            {"logic": "and", "rules": [{"field": "playlist_ids", "operator": "contains", "value": "sp_abc123"}]},
        ):
            with self.subTest(rule_set=rule_set), self.assertRaises(RuleValidationError):
                validate_rules(rule_set)

    def test_relative_date_re_evaluates_without_rewriting_saved_rules(self):
        rules = {"logic": "or", "rules": [
            {"field": "last_played_at", "operator": "eq", "value": ""},
            {"field": "last_played_at", "operator": "older_than_days", "value": 90},
        ]}
        tracks = [
            {"video_id": "old", "last_played_at": "2026-09-10T12:00:00Z"},
            {"video_id": "new", "last_played_at": "2026-12-01T10:00:00"},
            {"video_id": "never", "last_played_at": ""},
        ]
        before = datetime(2026, 12, 1, tzinfo=timezone.utc)
        after = datetime(2026, 12, 11, tzinfo=timezone.utc)
        self.assertEqual([x["video_id"] for x in evaluate(tracks, rules, now=before)], ["never"])
        self.assertEqual([x["video_id"] for x in evaluate(tracks, rules, now=after)], ["old", "never"])
        self.assertEqual(rules["rules"][1]["value"], 90)
        for field, value in (("artist", 90), ("last_played_at", 0), ("added_at", True), ("added_at", "90")):
            with self.assertRaises(RuleValidationError):
                validate_rules({"rules": [{"field": field, "operator": "older_than_days", "value": value}]})

    def test_incompatible_ordering_and_nonfinite_numeric_values_are_rejected(self):
        for field, operator, value in (("custom_tags", "gt", "warm"), ("playlist_ids", "lt", "lp_one"), ("favorite", "gte", True), ("play_count", "eq", float("inf")), ("duration_seconds", "gte", float("nan"))):
            with self.subTest(field=field, operator=operator), self.assertRaises(RuleValidationError):
                validate_rules({"logic": "and", "rules": [{"field": field, "operator": operator, "value": value}]})

    def test_rejects_excessive_depth_and_limits(self):
        rules = {"logic": "and", "rules": []}
        for _ in range(8):
            rules = {"logic": "and", "rules": [rules]}
        with self.assertRaises(RuleValidationError):
            validate_rules(rules)
        with self.assertRaises(RuleValidationError):
            validate_rules({"logic": "and", "rules": [], "limit": 0})


if __name__ == "__main__":
    unittest.main()
