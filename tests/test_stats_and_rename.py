import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main


class StatsAndRenameTests(unittest.TestCase):
    def setUp(self):
        # Isolate library.json for each test.
        self._orig_library_path = main.LIBRARY_PATH
        self._orig_songs_dir = main.SONGS_DIR
        self.tmp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.tmp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.tmp.name, "songs")
        os.makedirs(main.SONGS_DIR, exist_ok=True)

        self.client = AuthenticatedTestClient(main.app)

    def tearDown(self):
        main.LIBRARY_PATH = self._orig_library_path
        main.SONGS_DIR = self._orig_songs_dir
        self.tmp.cleanup()

    def _write_lib(self, lib: dict):
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            import json
            json.dump(lib, f, indent=2)

    def test_playlist_rename_local_and_imported(self):
        lib = {
            "songs": {
                "abcDEF_1": {"title": "Artist A - Song A", "filename": "abcDEF_1.webm", "play_count": 0},
            },
            "playlists": {
                "pl_spotify": {"name": "Old Imported", "video_ids": ["abcDEF_1"], "source": "spotify"},
            },
            "local_playlists": {
                "lp_123": {"name": "Old Local", "video_ids": [], "created_at": "x", "updated_at": "x"},
            },
        }
        self._write_lib(lib)

        r1 = self.client.patch("/api/playlists/local/lp_123", json={"name": "New Local"})
        self.assertEqual(r1.status_code, 200)
        r2 = self.client.patch("/api/playlists/imported/pl_spotify", json={"name": "New Imported"})
        self.assertEqual(r2.status_code, 200)

        after = self.client.get("/api/library").json()
        self.assertEqual(after["local_playlists"]["lp_123"]["name"], "New Local")
        self.assertEqual(after["playlists"]["pl_spotify"]["name"], "New Imported")

    def test_song_rename_and_clean_title(self):
        lib = {
            "songs": {
                "abcDEF_1": {"title": "Artist A - Song A [Official Video]", "filename": "abcDEF_1.webm", "play_count": 0},
            },
            "playlists": {},
            "local_playlists": {},
        }
        self._write_lib(lib)

        r = self.client.patch("/api/songs/abcDEF_1", json={"title_override": "Custom Title"})
        self.assertEqual(r.status_code, 200)
        after = self.client.get("/api/songs").json()
        self.assertEqual(after[0]["title"], "Custom Title")

        r2 = self.client.post("/api/songs/abcDEF_1/clean-title", json={"mode": "both"})
        self.assertEqual(r2.status_code, 200)
        after2 = self.client.get("/api/library").json()
        self.assertTrue("title_override" in after2["songs"]["abcDEF_1"])

    def test_stats_aggregation(self):
        lib = {
            "songs": {
                "v1": {"title": "Artist A - Song 1", "filename": "v1.webm", "play_count": 5, "duration_seconds": 60},
                "v2": {"title": "Artist A - Song 2", "filename": "v2.webm", "play_count": 2, "duration_seconds": 120},
                "v3": {"title": "Artist B - Song 3", "filename": "v3.webm", "play_count": 7, "duration_seconds": 30, "favorite": True},
                "v4": {"title": "Unknown duration", "filename": "v4.webm", "play_count": 0, "duration_seconds": 0},
            },
            "playlists": {},
            "local_playlists": {},
        }
        self._write_lib(lib)

        stats = self.client.get("/api/stats").json()
        self.assertEqual(stats["total_songs"], 4)
        self.assertEqual(stats["total_plays"], 14)
        self.assertEqual(stats["total_duration_seconds"], 210)
        self.assertEqual(stats["duration_known_tracks"], 3)
        self.assertEqual(stats["duration_unknown_tracks"], 1)
        self.assertEqual(stats["favorite_songs"], 1)
        self.assertEqual(stats["top_songs"][0]["video_id"], "v3")
        self.assertEqual(stats["top_artists"][0]["artist"], "Artist B")

    def test_listening_event_retries_and_account_scope(self):
        self._write_lib({"songs": {"abcDEF_1": {"title": "Test", "duration_seconds": 120, "play_count": 0}}, "playlists": {}, "local_playlists": {}})
        library = self.client.get("/api/library").json()
        event = {"id": "a" * 32, "track_id": "abcDEF_1", "event_type": "played", "listened_ms": 32000, "occurred_at": "2026-12-10T12:00:00Z"}
        denied = self.client.post("/api/listening-events", json={"expected_user_id": "other-user", "events": [event]})
        self.assertEqual(denied.status_code, 403)
        payload = {"expected_user_id": library["context"]["user_id"], "events": [event]}
        for _ in range(2):
            response = self.client.post("/api/listening-events", json=payload)
            self.assertEqual(response.status_code, 200, response.text)
            self.assertEqual(response.json()["accepted"], [event["id"]])
        updated = self.client.get("/api/library").json()["songs"]["abcDEF_1"]
        self.assertEqual(updated["play_count"], 1)
        self.assertEqual(self.client.get("/api/stats").json()["total_plays"], 1)

    def test_activity_periods_keep_legacy_counters_separate(self):
        from datetime import datetime, timedelta, timezone
        self._write_lib({"songs": {
            "abcDEF_1": {"title": "Recent", "artist": "Artist A", "duration_seconds": 120, "play_count": 50},
            "abcDEF_2": {"title": "Older", "artist": "Artist B", "duration_seconds": 120, "play_count": 100},
        }, "playlists": {}, "local_playlists": {}})
        self.client.get("/api/library")
        now = datetime.now(timezone.utc)
        events = [
            {"id": "c" * 32, "track_id": "abcDEF_1", "event_type": "played", "listened_ms": 45000, "occurred_at": now.isoformat()},
            {"id": "d" * 32, "track_id": "abcDEF_1", "event_type": "skipped", "listened_ms": 5000, "occurred_at": now.isoformat()},
            {"id": "e" * 32, "track_id": "abcDEF_2", "event_type": "played", "listened_ms": 90000, "occurred_at": (now - timedelta(days=60)).isoformat()},
        ]
        result = self.client.post("/api/listening-events", json={"events": events})
        self.assertEqual(len(result.json()["accepted"]), 3)
        recent = self.client.get("/api/stats/activity?period=30d").json()
        self.assertEqual(recent["totals"], {"sessions": 2, "listened_ms": 50000, "skips": 1, "plays": 1, "meaningful_plays": 1})
        self.assertEqual(recent["top_tracks"]["listened_ms"][0]["video_id"], "abcDEF_1")
        self.assertEqual(sum(row["listened_ms"] for row in recent["trend"]), 50000)
        self.assertEqual(sum(row["plays"] for row in recent["trend"]), 1)
        self.assertEqual(sum(row["meaningful_plays"] for row in recent["trend"]), 1)
        self.assertEqual(sum(row["skips"] for row in recent["trend"]), 1)
        self.assertEqual(sum(row["sessions"] for row in recent["trend"]), 2)
        all_time = self.client.get("/api/stats/activity?period=all").json()
        self.assertEqual(all_time["totals"]["listened_ms"], 140000)
        self.assertEqual(all_time["top_tracks"]["listened_ms"][0]["video_id"], "abcDEF_2")
        self.assertEqual(self.client.get("/api/stats/activity?period=12m").json()["totals"]["plays"], 2)
        self.assertEqual(self.client.get("/api/stats/activity?period=invalid").status_code, 400)
        self.assertEqual(self.client.get("/api/stats").json()["total_plays"], 150)

    def test_song_favorite_default_and_patch(self):
        lib = {
            "songs": {
                "abcDEF_1": {"title": "Artist A - Song A", "filename": "abcDEF_1.webm", "play_count": 0},
            },
            "playlists": {},
            "local_playlists": {},
        }
        self._write_lib(lib)

        before = self.client.get("/api/library").json()
        self.assertEqual(before["songs"]["abcDEF_1"]["favorite"], False)

        r1 = self.client.patch("/api/songs/abcDEF_1/favorite", json={"favorite": True})
        self.assertEqual(r1.status_code, 200)
        after1 = self.client.get("/api/library").json()
        self.assertEqual(after1["songs"]["abcDEF_1"]["favorite"], True)

        r2 = self.client.patch("/api/songs/abcDEF_1/favorite", json={"favorite": False})
        self.assertEqual(r2.status_code, 200)
        after2 = self.client.get("/api/library").json()
        self.assertEqual(after2["songs"]["abcDEF_1"]["favorite"], False)


if __name__ == "__main__":
    unittest.main()
