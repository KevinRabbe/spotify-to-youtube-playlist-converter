"""Validated, reusable rule evaluation for library filters and smart playlists."""

from __future__ import annotations

from typing import Any
import math
from datetime import datetime, timedelta, timezone


FIELDS = {
    "title", "artist", "album", "genre", "custom_tags", "duration_seconds",
    "added_at", "play_count", "skip_count", "last_played_at", "favorite", "playlist_ids",
}
TEXT_FIELDS = {"title", "artist", "album", "genre", "added_at", "last_played_at"}
NUMBER_FIELDS = {"duration_seconds", "play_count", "skip_count"}
LIST_FIELDS = {"custom_tags", "playlist_ids"}
OPERATORS = {"eq", "neq", "contains", "not_contains", "gt", "gte", "lt", "lte", "in", "not_in", "older_than_days"}
MAX_DEPTH = 6
MAX_RULES = 100
MAX_LIMIT = 5000


class RuleValidationError(ValueError):
    pass


def validate_rules(rule_set: Any) -> dict[str, Any]:
    if not isinstance(rule_set, dict):
        raise RuleValidationError("Rules must be an object.")
    count = [0]
    _validate_group(rule_set, 0, count)
    sort = rule_set.get("sort")
    if sort is not None:
        if not isinstance(sort, dict) or not isinstance(sort.get("field"), str) or sort.get("field") not in FIELDS:
            raise RuleValidationError("Sort must name a supported field.")
        if sort.get("direction", "asc") not in {"asc", "desc"}:
            raise RuleValidationError("Sort direction must be asc or desc.")
    limit = rule_set.get("limit", MAX_LIMIT)
    if not isinstance(limit, int) or isinstance(limit, bool) or not 1 <= limit <= MAX_LIMIT:
        raise RuleValidationError(f"Limit must be between 1 and {MAX_LIMIT}.")
    return rule_set


def _validate_group(group: dict[str, Any], depth: int, count: list[int]) -> None:
    if depth > MAX_DEPTH:
        raise RuleValidationError(f"Rule groups may be nested at most {MAX_DEPTH} levels.")
    logic = group.get("logic", "and")
    rules = group.get("rules")
    if not isinstance(logic, str) or logic not in {"and", "or"} or not isinstance(rules, list):
        raise RuleValidationError("Each rule group needs logic 'and' or 'or' and a rules list.")
    for rule in rules:
        count[0] += 1
        if count[0] > MAX_RULES:
            raise RuleValidationError(f"A rule set may contain at most {MAX_RULES} conditions and groups.")
        if not isinstance(rule, dict):
            raise RuleValidationError("Rules and groups must be objects.")
        if "rules" in rule:
            _validate_group(rule, depth + 1, count)
            continue
        field = rule.get("field")
        operator = rule.get("operator")
        value = rule.get("value")
        if not isinstance(field, str) or field not in FIELDS or not isinstance(operator, str) or operator not in OPERATORS or "value" not in rule:
            raise RuleValidationError("A condition needs a supported field, operator and value.")
        if "exclude" in rule and not isinstance(rule["exclude"], bool):
            raise RuleValidationError("Condition exclude must be a boolean.")
        if operator == "older_than_days":
            if field not in {"added_at", "last_played_at"} or not isinstance(value, int) or isinstance(value, bool) or not 1 <= value <= 36500:
                raise RuleValidationError("Relative date comparisons require a date field and 1 to 36500 days.")
            continue
        if operator in {"gt", "gte", "lt", "lte"} and field in LIST_FIELDS | {"favorite"}:
            raise RuleValidationError("Ordering comparisons require text, dates or numbers.")
        if field in NUMBER_FIELDS and (not isinstance(value, (int, float)) or isinstance(value, bool) or isinstance(value, float) and not math.isfinite(value)):
            raise RuleValidationError(f"{field} comparisons require a number.")
        if field == "favorite" and not isinstance(value, bool):
            raise RuleValidationError("Favorite comparisons require a boolean.")
        if operator in {"in", "not_in"} and not isinstance(value, list):
            raise RuleValidationError("in/not_in comparisons require a list.")
        if field == "playlist_ids":
            values = value if isinstance(value, list) else [value]
            if any(isinstance(item, str) and item.startswith(("sp_", "smart:")) for item in values):
                raise RuleValidationError("Smart playlists cannot depend on other smart playlists.")
        if field in TEXT_FIELDS and operator in {"contains", "not_contains", "gt", "gte", "lt", "lte"} and not isinstance(value, str):
            raise RuleValidationError(f"{field} comparisons require text.")


def _compare(actual: Any, operator: str, expected: Any, now: datetime | None = None) -> bool:
    if operator == "older_than_days":
        if not isinstance(actual, str) or not actual:
            return False
        try:
            timestamp = datetime.fromisoformat(actual.replace("Z", "+00:00"))
        except ValueError:
            return False
        if timestamp.tzinfo is None:
            timestamp = timestamp.replace(tzinfo=timezone.utc)
        return timestamp < (now or datetime.now(timezone.utc)) - timedelta(days=expected)
    if operator == "eq":
        return actual == expected
    if operator == "neq":
        return actual != expected
    if operator == "contains":
        if isinstance(actual, (list, tuple, set)):
            return any(str(expected).casefold() == str(item).casefold() for item in actual)
        return str(expected).casefold() in str(actual or "").casefold()
    if operator == "not_contains":
        return not _compare(actual, "contains", expected)
    if operator == "in":
        return actual in expected
    if operator == "not_in":
        return actual not in expected
    if operator == "gt":
        return actual not in (None, "") and actual > expected
    if operator == "gte":
        return actual not in (None, "") and actual >= expected
    if operator == "lt":
        return actual not in (None, "") and actual < expected
    if operator == "lte":
        return actual not in (None, "") and actual <= expected
    return False


def _matches_group(track: dict[str, Any], group: dict[str, Any], now: datetime) -> bool:
    results = []
    for rule in group["rules"]:
        if "rules" in rule:
            result = _matches_group(track, rule, now)
        else:
            result = _compare(track.get(rule["field"]), rule["operator"], rule["value"], now)
            if rule.get("exclude", False):
                result = not result
        results.append(result)
    return all(results) if group.get("logic", "and") == "and" else any(results)


def evaluate(tracks: list[dict[str, Any]], rule_set: Any, *, now: datetime | None = None) -> list[dict[str, Any]]:
    rules = validate_rules(rule_set)
    evaluation_time = now or datetime.now(timezone.utc)
    result = [track for track in tracks if isinstance(track, dict) and _matches_group(track, rules, evaluation_time)]
    sort = rules.get("sort")
    if sort:
        field = sort["field"]
        present = [track for track in result if track.get(field) is not None]
        missing = [track for track in result if track.get(field) is None]
        present.sort(
            key=lambda track: str(track[field]).casefold() if field not in NUMBER_FIELDS | {"favorite"} else track[field],
            reverse=sort.get("direction", "asc") == "desc",
        )
        result = present + missing
    return result[:rules.get("limit", MAX_LIMIT)]
