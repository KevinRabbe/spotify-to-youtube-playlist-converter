import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import database
import main


class RemoveAndDeleteTests(unittest.TestCase):
    def setUp(self):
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
        import json
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f, indent=2)

    def test_remove_persists_for_legacy_catalog_with_no_normalized_library_items(self):
        self._write_lib({
            "songs": {
                "v1": {"title": "Missing song 1", "filename": "missing-1.mp3"},
                "v2": {"title": "Missing song 2", "filename": "missing-2.mp3"},
            },
            "playlists": {}, "local_playlists": {},
        })
        self.client.get("/api/library")  # Import the synthetic legacy catalog.
        state = database.load_state(main._database_path())
        state["user_libraries"][main.DEFAULT_USER_ID] = []
        database.save_state(main._database_path(), state, main.SONGS_DIR, main.DEFAULT_USER_ID)
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 0)

        removed_first = self.client.post("/api/songs/remove", json={"video_ids": ["v1"], "mode": "library_only"})
        self.assertEqual(removed_first.status_code, 200, removed_first.text)
        self.assertEqual(removed_first.json()["removed"], 1)
        self.assertEqual(set(self.client.get("/api/library").json()["songs"]), {"v2"})
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 1)

        # Removing the final normalized row must not reactivate the legacy
        # all-catalog fallback; files are intentionally left untouched.
        removed_last = self.client.post("/api/songs/remove", json={"video_ids": ["v2"], "mode": "library_only"})
        self.assertEqual(removed_last.status_code, 200, removed_last.text)
        self.assertEqual(removed_last.json()["removed"], 1)
        self.assertEqual(self.client.get("/api/library").json()["songs"], {})
        self.assertFalse(os.path.exists(os.path.join(main.SONGS_DIR, "missing-1.mp3")))
        self.assertFalse(os.path.exists(os.path.join(main.SONGS_DIR, "missing-2.mp3")))

    def test_remove_from_playlist_only(self):
        lib = {
            "songs": {
                "v1": {"title": "Song 1", "filename": "v1.webm", "play_count": 0},
                "v2": {"title": "Song 2", "filename": "v2.webm", "play_count": 0},
            },
            "playlists": {
                "pl_sp": {"name": "Imported", "video_ids": ["v1", "v2"], "source": "spotify"},
            },
            "local_playlists": {
                "lp1": {"name": "Local", "video_ids": ["v1", "v2"], "created_at": "x", "updated_at": "x"},
            },
        }
        self._write_lib(lib)

        r = self.client.post("/api/playlists/imported/pl_sp/remove-tracks", json={"video_ids": ["v2"]})
        self.assertEqual(r.status_code, 200)
        after = self.client.get("/api/library").json()
        self.assertEqual(after["playlists"]["pl_sp"]["video_ids"], ["v1"])
        # Song still exists in library.
        self.assertIn("v2", after["songs"])

        r2 = self.client.post("/api/playlists/local/lp1/remove-tracks", json={"video_ids": ["v1"]})
        self.assertEqual(r2.status_code, 200)
        after2 = self.client.get("/api/library").json()
        self.assertEqual(after2["local_playlists"]["lp1"]["video_ids"], ["v2"])
        self.assertIn("v1", after2["songs"])

    def test_delete_song_deletes_files_and_removes_everywhere(self):
        lib = {
            "songs": {
                "v1": {"title": "Song 1", "filename": "v1.webm", "play_count": 0},
                "v2": {"title": "Song 2", "filename": "v2.webm", "play_count": 0},
            },
            "playlists": {
                "pl_sp": {"name": "Imported", "video_ids": ["v1", "v2"], "source": "spotify"},
            },
            "local_playlists": {
                "lp1": {"name": "Local", "video_ids": ["v2"], "created_at": "x", "updated_at": "x"},
            },
        }
        self._write_lib(lib)

        # Create two fake files for v2.
        p1 = os.path.join(main.SONGS_DIR, "v2.webm")
        p2 = os.path.join(main.SONGS_DIR, "v2.m4a")
        with open(p1, "wb") as f:
            f.write(b"x")
        with open(p2, "wb") as f:
            f.write(b"x")

        r = self.client.post("/api/songs/remove", json={"video_ids": ["v2"], "mode": "delete_files"})
        self.assertEqual(r.status_code, 200)
        payload = r.json()
        self.assertEqual(payload["removed"], 1)
        self.assertGreaterEqual(payload["deleted_files"], 1)

        after = self.client.get("/api/library").json()
        self.assertNotIn("v2", after["songs"])
        self.assertEqual(after["playlists"]["pl_sp"]["video_ids"], ["v1"])
        self.assertEqual(after["local_playlists"]["lp1"]["video_ids"], [])

        self.assertFalse(os.path.exists(p1))
        self.assertTrue(os.path.exists(p2))

    def test_delete_imported_playlist_deletes_only_orphan_songs(self):
        lib = {
            "songs": {
                "v1": {"title": "Song 1", "filename": "v1.webm", "playlists": ["pl_sp"], "play_count": 0},
                "v2": {"title": "Song 2", "filename": "v2.webm", "playlists": ["pl_sp", "other"], "play_count": 0},
            },
            "playlists": {
                "pl_sp": {"name": "Imported", "video_ids": ["v1", "v2"], "source": "spotify"},
                "other": {"name": "Other", "video_ids": ["v2"], "source": "spotify"},
            },
            "local_playlists": {
                "lp1": {"name": "Local", "video_ids": ["v1"], "created_at": "x", "updated_at": "x"},
            },
        }
        self._write_lib(lib)
        p1 = os.path.join(main.SONGS_DIR, "v1.webm")
        p2 = os.path.join(main.SONGS_DIR, "v2.webm")
        with open(p1, "wb") as f:
            f.write(b"x")
        with open(p2, "wb") as f:
            f.write(b"x")

        r = self.client.delete("/api/playlists/imported/pl_sp")
        self.assertEqual(r.status_code, 200)
        payload = r.json()
        self.assertEqual(payload["removed_playlist"], 1)
        self.assertEqual(payload["removed_song_refs"], 2)
        self.assertEqual(payload["deleted_songs"], 0)

        after = self.client.get("/api/library").json()
        self.assertNotIn("pl_sp", after["playlists"])
        self.assertIn("v1", after["songs"])
        self.assertIn("v2", after["songs"])
        self.assertEqual(after["songs"]["v2"]["playlists"], ["other"])
        self.assertIn("lp1", after["local_playlists"])
        # Playlist deletion must preserve the physical audio file.
        self.assertTrue(os.path.exists(p1))
        # Exact byte duplicates share the first managed storage key.
        self.assertFalse(os.path.exists(p2))


if __name__ == "__main__":
    unittest.main()
