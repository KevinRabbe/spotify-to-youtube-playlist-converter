import datetime
import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import database
import main


class SmartPlaylistsAndTagsTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR, exist_ok=True)
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as stream:
            json.dump({
                "songs": {
                    "track01": {"title": "Blue Morning", "artist": "Aster", "album": "First", "genre": "Jazz", "duration_seconds": 180, "favorite": True, "play_count": 4, "added_at": "2026-01-02T10:00:00", "last_played_at": "2026-12-01T10:00:00"},
                    "track02": {"title": "Red Evening", "artist": "Birch", "album": "Second", "genre": "Rock", "duration_seconds": 240, "favorite": False, "play_count": 1, "added_at": "2026-02-03T10:00:00", "last_played_at": "2026-12-02T10:00:00"},
                },
                "playlists": {},
                "local_playlists": {"lp_evening": {"name": "Evening", "video_ids": ["track02"]}},
            }, stream)
        self.client = AuthenticatedTestClient(main.app)
        self.assertEqual(self.client.get("/api/library").status_code, 200)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        self.temp.cleanup()

    def test_tags_are_normalized_persistent_and_account_private(self):
        response = self.client.put("/api/songs/track01/tags", json={"tags": ["  Late   night ", "late night", "Warm"]})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["tags"], ["Late night", "Warm"])
        self.assertEqual(self.client.get("/api/tags").json(), [{"tag": "Late night", "track_count": 1}, {"tag": "Warm", "track_count": 1}])
        self.assertEqual(self.client.get("/api/library").json()["track_tags"]["track01"], ["Late night", "Warm"])
        state = database.load_state(main._database_path())
        self.assertEqual(state["users"][main.DEFAULT_USER_ID]["track_tags"]["track01"], ["Late night", "Warm"])

        created = self.client.post("/api/users", json={"username": "guest", "password": "guest-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        self.client.post("/auth/logout")
        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "guest", "password": "guest-password-123"}).status_code, 200)
        self.assertEqual(guest.get("/api/tags").json(), [])
        self.assertEqual(guest.get("/api/smart-playlists").json(), [])

    def test_bulk_tags_add_remove_replace_and_validate_selection_atomically(self):
        response = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track01", "track02", "track01"],
            "tags": ["  Road   trip ", "road trip"],
            "mode": "add",
        })
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["updated"], 2)
        library = self.client.get("/api/library").json()
        self.assertEqual(library["track_tags"]["track01"], ["Road trip"])
        self.assertEqual(library["track_tags"]["track02"], ["Road trip"])

        removed = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track01"], "tags": ["ROAD TRIP"], "mode": "remove",
        })
        self.assertEqual(removed.status_code, 200, removed.text)
        library = self.client.get("/api/library").json()
        self.assertNotIn("track01", library["track_tags"])
        self.assertEqual(library["track_tags"]["track02"], ["Road trip"])

        replaced = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track02"], "tags": [], "mode": "replace",
        })
        self.assertEqual(replaced.status_code, 200, replaced.text)
        self.assertNotIn("track02", self.client.get("/api/library").json()["track_tags"])

        invalid = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track01", "missing1"], "tags": ["untouched"], "mode": "add",
        })
        self.assertEqual(invalid.status_code, 404)
        self.assertEqual(self.client.get("/api/library").json()["track_tags"], {})
        malformed_mode = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track01"], "tags": ["tag"], "mode": [],
        })
        self.assertEqual(malformed_mode.status_code, 400)

        existing = [f"tag-{index}" for index in range(50)]
        self.assertEqual(self.client.put("/api/songs/track02/tags", json={"tags": existing}).status_code, 200)
        overflow = self.client.put("/api/songs/tags/bulk", json={
            "video_ids": ["track01", "track02"], "tags": ["extra"], "mode": "add",
        })
        self.assertEqual(overflow.status_code, 400)
        library = self.client.get("/api/library").json()
        self.assertNotIn("track01", library["track_tags"])
        self.assertEqual(library["track_tags"]["track02"], existing)

    def test_smart_playlist_evaluates_converts_edits_and_deletes(self):
        rules = {"logic": "and", "rules": [
            {"field": "artist", "operator": "contains", "value": "aster"},
            {"logic": "or", "rules": [
                {"field": "duration_seconds", "operator": "gte", "value": 120},
                {"field": "favorite", "operator": "eq", "value": False},
            ]},
        ], "sort": {"field": "title", "direction": "asc"}, "limit": 10}
        created = self.client.post("/api/smart-playlists", json={"name": "Evening jazz", "rules": rules})
        self.assertEqual(created.status_code, 201, created.text)
        playlist_id = created.json()["id"]
        self.assertFalse(self.client.get("/api/smart-playlists").json()[0]["pinned"])
        self.assertEqual(self.client.patch(f"/api/smart-playlists/{playlist_id}", json={"pinned": True}).status_code, 200)
        self.assertTrue(self.client.get("/api/smart-playlists").json()[0]["pinned"])
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT pinned FROM smart_playlists WHERE user_id=? AND id=?", (main.DEFAULT_USER_ID, playlist_id)).fetchone()["pinned"], 1)
        self.assertEqual(self.client.patch(f"/api/smart-playlists/{playlist_id}", json={"pinned": "true"}).status_code, 400)
        with database.connection(main._database_path()) as conn:
            saved_rules = conn.execute("SELECT rules_json FROM smart_playlists WHERE user_id=? AND id=?", (main.DEFAULT_USER_ID, playlist_id)).fetchone()
        self.assertEqual(json.loads(saved_rules["rules_json"]), rules)
        self.assertEqual(self.client.get("/api/smart-playlists").json()[0]["count"], 1)
        self.assertEqual([row["video_id"] for row in self.client.get(f"/api/smart-playlists/{playlist_id}/tracks").json()], ["track01"])
        self.assertEqual(self.client.post(f"/api/smart-playlists/{playlist_id}/convert", json={"name": "Evening drive" * 10}).status_code, 400)
        unnamed = self.client.post(f"/api/smart-playlists/{playlist_id}/convert")
        self.assertEqual(unnamed.status_code, 201, unnamed.text)
        self.assertEqual(unnamed.json()["name"], "Evening jazz")
        converted = self.client.post(f"/api/smart-playlists/{playlist_id}/convert", json={"name": "Evening drive"})
        self.assertEqual(converted.status_code, 201, converted.text)
        manual_id = converted.json()["id"]
        self.assertEqual(converted.json()["name"], "Evening drive")
        self.assertEqual(self.client.get("/api/library").json()["local_playlists"][manual_id]["name"], "Evening drive")
        self.assertEqual(self.client.get(f"/api/playlist/local/{manual_id}").json()["tracks"][0]["video_id"], "track01")

        nested_update = {"logic": "or", "rules": [
            {"field": "favorite", "operator": "eq", "value": True},
            {"logic": "and", "rules": [
                {"field": "artist", "operator": "eq", "value": "Birch"},
                {"field": "duration_seconds", "operator": "gte", "value": 200},
            ]},
        ]}
        updated = self.client.patch(f"/api/smart-playlists/{playlist_id}", json={"name": "Aster tracks", "rules": nested_update})
        self.assertEqual(updated.status_code, 200, updated.text)
        self.assertEqual(self.client.get("/api/smart-playlists").json()[0]["rules"], nested_update)
        self.assertEqual(self.client.get(f"/api/smart-playlists/{playlist_id}/tracks").json()[0]["video_id"], "track01")
        self.assertEqual(self.client.delete(f"/api/smart-playlists/{playlist_id}").status_code, 200)
        self.assertEqual(self.client.get("/api/smart-playlists").json(), [])

    def test_query_supports_tags_and_rejects_cycles_or_invalid_limits(self):
        self.client.put("/api/songs/track02/tags", json={"tags": ["road"]})
        response = self.client.post("/api/library/query", json={"logic": "or", "rules": [
            {"field": "custom_tags", "operator": "contains", "value": "road"},
            {"field": "favorite", "operator": "eq", "value": True},
        ]})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual({row["video_id"] for row in response.json()}, {"track01", "track02"})
        self.assertEqual(self.client.post("/api/library/query", json={"logic": "and", "rules": [], "limit": 0}).status_code, 400)
        cycle = self.client.post("/api/smart-playlists", json={"name": "Cycle", "rules": {"logic": "and", "rules": [{"field": "playlist_ids", "operator": "contains", "value": "sp_abc123"}]}})
        self.assertEqual(cycle.status_code, 400)

    def test_library_query_supports_every_playlist_builder_property(self):
        self.client.put("/api/songs/track02/tags", json={"tags": ["road"]})
        self.client.post("/api/listening-events", json={"events": [
            {"id": "c" * 32, "track_id": "track02", "event_type": "skipped", "listened_ms": 3000, "occurred_at": main.now_iso()},
        ]})
        rules = [
            ({"field": "title", "operator": "contains", "value": "red"}, "track02"),
            ({"field": "artist", "operator": "eq", "value": "Aster"}, "track01"),
            ({"field": "album", "operator": "contains", "value": "second"}, "track02"),
            ({"field": "genre", "operator": "contains", "value": "rock"}, "track02"),
            ({"field": "custom_tags", "operator": "contains", "value": "road"}, "track02"),
            ({"field": "duration_seconds", "operator": "gte", "value": 200}, "track02"),
            ({"field": "added_at", "operator": "contains", "value": "2026-01"}, "track01"),
            ({"field": "play_count", "operator": "gt", "value": 2}, "track01"),
            ({"field": "skip_count", "operator": "gte", "value": 1}, "track02"),
            ({"field": "last_played_at", "operator": "contains", "value": "2026-12-02"}, "track02"),
            ({"field": "favorite", "operator": "eq", "value": True}, "track01"),
            ({"field": "playlist_ids", "operator": "contains", "value": "lp_evening"}, "track02"),
        ]
        for rule, expected_track in rules:
            with self.subTest(field=rule["field"]):
                response = self.client.post("/api/library/query", json={"logic": "and", "rules": [rule]})
                self.assertEqual(response.status_code, 200, response.text)
                self.assertEqual([row["video_id"] for row in response.json()], [expected_track])

    def test_mobile_listening_events_feed_home_activity_collections(self):
        library = main.CatalogService.load_user_library(main.DEFAULT_USER_ID)
        library["songs"]["track02"]["play_count"] = 0
        library["songs"]["track02"]["last_played_at"] = ""
        main.CatalogService.save_user_library(library, main.DEFAULT_USER_ID)
        response = self.client.post("/api/listening-events", json={"events": [
            {"id": "e" * 32, "track_id": "track02", "event_type": "played", "listened_ms": 45000, "occurred_at": main.now_iso()},
        ]})
        self.assertEqual(response.status_code, 200, response.text)
        stats = self.client.get("/api/stats").json()
        self.assertEqual(stats["home_collections"]["recently_played"][0]["video_id"], "track02")
        self.assertIn("track02", [row["video_id"] for row in stats["home_collections"]["frequently_played"]])
        self.assertEqual(next(row for row in stats["top_songs"] if row["video_id"] == "track02")["play_count"], 1)

    def test_stats_use_persisted_listening_duration_and_skip_events(self):
        now = main.now_iso()
        prior_month = (datetime.datetime.now(datetime.timezone.utc).replace(day=1) - datetime.timedelta(days=1)).strftime("%Y-%m-%dT12:00:00+00:00")
        response = self.client.post("/api/listening-events", json={"events": [
            {"id": "a" * 32, "track_id": "track01", "event_type": "played", "listened_ms": 45000, "occurred_at": now},
            {"id": "b" * 32, "track_id": "track02", "event_type": "skipped", "listened_ms": 4000, "occurred_at": now},
            {"id": "d" * 32, "track_id": "track01", "event_type": "played", "listened_ms": 45000, "occurred_at": prior_month},
        ]})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(len(response.json()["accepted"]), 3)
        stats = self.client.get("/api/stats").json()
        self.assertEqual(stats["total_listening_ms"], 94000)
        self.assertEqual(stats["meaningful_play_count"], 2)
        self.assertEqual(stats["skip_count"], 1)
        self.assertEqual(stats["listening_sessions"], 3)
        self.assertEqual(stats["daily_listening"][-1]["listened_ms"], 49000)
        monthly = {row["month"]: row["listened_ms"] for row in stats["monthly_listening"]}
        self.assertEqual(monthly[now[:7]], 49000)
        self.assertEqual(monthly[prior_month[:7]], 45000)
        top_track = next(row for row in stats["top_songs"] if row["video_id"] == "track01")
        self.assertEqual(top_track["meaningful_plays"], 2)
        self.assertEqual(top_track["listened_ms"], 90000)
        top_artist = next(row for row in stats["top_artists"] if row["artist"] == "Aster")
        self.assertEqual(top_artist["meaningful_plays"], 2)
        self.assertEqual(top_artist["listened_ms"], 90000)
        songs = self.client.get("/api/library").json()["songs"]
        self.assertEqual(songs["track01"]["skip_count"], 0)
        self.assertEqual(songs["track02"]["skip_count"], 1)
        self.client.post("/api/users", json={"username": "history-guest", "password": "guest-password-123", "role": "user"})
        self.client.post("/auth/logout")
        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "history-guest", "password": "guest-password-123"}).status_code, 200)
        guest_stats = guest.get("/api/stats").json()
        self.assertEqual(guest_stats["total_listening_ms"], 0)
        self.assertEqual(guest_stats["monthly_listening"], [])
        self.assertTrue(all(row["listened_ms"] == 0 and row["meaningful_plays"] == 0 for row in guest_stats["top_songs"]))

    def test_home_preferences_persist_and_are_account_private(self):
        sections = ["favorites", "smart_playlists"]
        shortcuts = ["section:favorites", "section:recently_added"]
        preset = {"logic": "and", "rules": [{"field": "artist", "operator": "eq", "value": "Birch"}], "sort": {"field": "title", "direction": "asc"}, "limit": 4}
        defaults = self.client.get("/api/preferences").json()["home_rules"]
        self.assertIn("forgotten_favorites", defaults)
        saved = self.client.put("/api/preferences", json={"home_sections": sections, "home_shortcuts": shortcuts, "home_rules": {"favorites": preset}})
        self.assertEqual(saved.status_code, 200, saved.text)
        self.assertEqual(self.client.get("/api/preferences").json()["home_sections"], sections)
        self.assertEqual(self.client.get("/api/preferences").json()["home_shortcuts"], shortcuts)
        self.assertEqual(self.client.get("/api/preferences").json()["home_rules"]["favorites"], preset)
        self.assertEqual([row["video_id"] for row in self.client.get("/api/stats").json()["home_collections"]["favorites"]], ["track02"])
        state = database.load_state(main._database_path())
        self.assertEqual(state["users"][main.DEFAULT_USER_ID]["preferences"]["home_sections"], sections)
        self.assertEqual(state["users"][main.DEFAULT_USER_ID]["preferences"]["home_rules"]["favorites"], preset)
        with database.connection(main._database_path()) as conn:
            projection = conn.execute("SELECT preferences_json FROM user_preferences WHERE user_id=?", (main.DEFAULT_USER_ID,)).fetchone()
        projected = json.loads(projection["preferences_json"])
        self.assertEqual(projected["home_sections"], sections)
        self.assertEqual(projected["home_shortcuts"], shortcuts)
        self.assertEqual(projected["home_rules"]["favorites"], preset)

        created = self.client.post("/api/users", json={"username": "guest", "password": "guest-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        self.client.post("/auth/logout")
        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "guest", "password": "guest-password-123"}).status_code, 200)
        guest_preferences = guest.get("/api/preferences").json()
        self.assertEqual(guest_preferences["home_sections"], list(main.HOME_DEFAULT_SECTIONS))
        self.assertEqual(guest_preferences["home_shortcuts"], main.HOME_DEFAULT_SHORTCUTS)
        self.assertNotEqual(guest_preferences["home_rules"]["favorites"], preset)
        self.assertEqual(guest.get("/api/stats").json()["home_collections"]["favorites"], [])

    def test_home_defaults_remain_dynamic_and_restore_removes_only_overrides(self):
        initial = self.client.get("/api/preferences").json()
        forgotten = initial["home_rules"]["forgotten_favorites"]
        self.assertEqual(forgotten["rules"][1]["rules"][1]["operator"], "older_than_days")
        self.assertEqual(forgotten["rules"][1]["rules"][1]["value"], 90)
        sections = ["rarely_played", "favorites"]
        preset = {"logic": "and", "rules": [{"field": "artist", "operator": "eq", "value": "Birch"}], "limit": 4}
        response = self.client.put("/api/preferences", json={"home_sections": sections, "home_rules": {"favorites": preset}})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["home_sections"], sections)
        stored = database.load_state(main._database_path())["users"][main.DEFAULT_USER_ID]["preferences"]["home_rules"]
        self.assertEqual(stored, {"favorites": preset})
        stats = self.client.get("/api/stats").json()
        self.assertEqual(stats["home_collection_counts"]["rarely_played"], 1)
        self.assertEqual([row["video_id"] for row in stats["home_collections"]["rarely_played"]], ["track02"])
        reset = self.client.put("/api/preferences", json={"home_sections": sections, "home_rules": {"favorites": None}})
        self.assertEqual(reset.status_code, 200, reset.text)
        self.assertEqual(reset.json()["home_rules"]["favorites"], initial["home_default_rules"]["favorites"])

    def test_home_rule_updates_merge_only_changed_account_overrides(self):
        sections = list(main.HOME_SECTION_IDS)
        favorites = {"logic": "and", "rules": [{"field": "artist", "operator": "eq", "value": "Birch"}], "limit": 4}
        recent = {"logic": "and", "rules": [{"field": "title", "operator": "contains", "value": "Night"}], "limit": 7}
        shortcuts = ["section:unplayed_tracks"]
        first = self.client.put("/api/preferences", json={"home_sections": sections, "home_shortcuts": shortcuts, "home_rules": {"favorites": favorites, "recently_played": recent}})
        self.assertEqual(first.status_code, 200, first.text)
        partial = self.client.put("/api/preferences", json={"home_sections": sections, "home_rules": {"favorites": None}})
        self.assertEqual(partial.status_code, 200, partial.text)
        self.assertEqual(partial.json()["home_rules"]["favorites"], partial.json()["home_default_rules"]["favorites"])
        self.assertEqual(partial.json()["home_rules"]["recently_played"], recent)
        self.assertEqual(partial.json()["home_shortcuts"], shortcuts)
        saved = database.load_state(main._database_path())["users"][main.DEFAULT_USER_ID]["preferences"]["home_rules"]
        self.assertEqual(saved, {"recently_played": recent})

    def test_home_preferences_reject_unknown_and_duplicate_sections(self):
        unknown = self.client.put("/api/preferences", json={"home_sections": ["not-a-section"]})
        self.assertEqual(unknown.status_code, 400)
        duplicate = self.client.put("/api/preferences", json={"home_sections": ["favorites", "favorites"]})
        self.assertEqual(duplicate.status_code, 400)
        unknown_rule = self.client.put("/api/preferences", json={"home_sections": ["favorites"], "home_rules": {"unknown": {"logic": "and", "rules": []}}})
        self.assertEqual(unknown_rule.status_code, 400)
        invalid_rule = self.client.put("/api/preferences", json={"home_sections": ["favorites"], "home_rules": {"favorites": {"logic": "and", "rules": [{"field": "unknown", "operator": "eq", "value": "x"}]}}})
        self.assertEqual(invalid_rule.status_code, 400)

    def test_home_shortcuts_accept_owned_collections_and_prune_deleted_ones(self):
        manual = self.client.post("/api/local-playlists", json={"name": "Evening"})
        self.assertEqual(manual.status_code, 200, manual.text)
        smart = self.client.post("/api/smart-playlists", json={"name": "Quiet music", "rules": {"logic": "and", "rules": []}})
        self.assertEqual(smart.status_code, 201, smart.text)
        shortcuts = [f"manual:{manual.json()['id']}", f"smart:{smart.json()['id']}", "section:unplayed_tracks"]
        saved = self.client.put("/api/preferences", json={"home_sections": ["favorites"], "home_shortcuts": shortcuts})
        self.assertEqual(saved.status_code, 200, saved.text)
        self.assertEqual(saved.json()["home_shortcuts"], shortcuts)
        deleted = self.client.delete(f"/api/smart-playlists/{smart.json()['id']}")
        self.assertEqual(deleted.status_code, 200, deleted.text)
        self.assertEqual(self.client.get("/api/preferences").json()["home_shortcuts"], [shortcuts[0], shortcuts[2]])

        self.client.post("/api/users", json={"username": "shortcut-guest", "password": "guest-password-123", "role": "user"})
        self.client.post("/auth/logout")
        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "shortcut-guest", "password": "guest-password-123"}).status_code, 200)
        unauthorized = guest.put("/api/preferences", json={"home_sections": ["favorites"], "home_shortcuts": [shortcuts[0]]})
        self.assertEqual(unauthorized.status_code, 400)

    def test_home_shortcuts_reject_unavailable_duplicate_and_oversized_values(self):
        base = {"home_sections": ["favorites"]}
        unknown = self.client.put("/api/preferences", json={**base, "home_shortcuts": ["manual:someone-elses"]})
        self.assertEqual(unknown.status_code, 400)
        duplicate = self.client.put("/api/preferences", json={**base, "home_shortcuts": ["section:favorites", "section:favorites"]})
        self.assertEqual(duplicate.status_code, 400)
        too_many = self.client.put("/api/preferences", json={**base, "home_shortcuts": [f"section:{value}" for value in main.HOME_SHORTCUT_SECTION_IDS[:main.HOME_SHORTCUT_LIMIT + 1]]})
        self.assertEqual(too_many.status_code, 400)


if __name__ == "__main__":
    unittest.main()
