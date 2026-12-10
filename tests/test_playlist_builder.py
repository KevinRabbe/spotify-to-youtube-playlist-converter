import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main


class PlaylistBuilderApiTests(unittest.TestCase):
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
                    "track-a": {"title": "Morning Light", "artist": "Aster", "duration_seconds": 150},
                    "track-b": {"title": "Night Drive", "artist": "Birch", "duration_seconds": 210},
                    "track-c": {"title": "Quiet Rain", "artist": "Cedar", "duration_seconds": 90},
                },
                "playlists": {},
                "local_playlists": {},
            }, stream)
        self.client = AuthenticatedTestClient(main.app)
        self.assertEqual(self.client.get("/api/library").status_code, 200)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        self.temp.cleanup()

    def test_create_add_reorder_remove_and_preview_playlist_contents(self):
        created = self.client.post("/api/local-playlists", json={"name": "Evening set"})
        self.assertEqual(created.status_code, 200, created.text)
        playlist_id = created.json()["id"]

        added = self.client.post(f"/api/local-playlists/{playlist_id}/tracks", json={"video_ids": ["track-a", "track-b", "track-a", "missing"]})
        self.assertEqual(added.status_code, 200, added.text)
        self.assertEqual(
            [track["video_id"] for track in self.client.get(f"/api/playlist/local/{playlist_id}").json()["tracks"]],
            ["track-a", "track-b"],
        )

        reordered = self.client.post(f"/api/local-playlists/{playlist_id}/reorder", json={"video_ids": ["track-b", "track-a"]})
        self.assertEqual(reordered.status_code, 200, reordered.text)
        invalid = self.client.post(f"/api/local-playlists/{playlist_id}/reorder", json={"video_ids": ["track-b", "track-c"]})
        self.assertEqual(invalid.status_code, 400)
        self.assertEqual(
            [track["video_id"] for track in self.client.get(f"/api/playlist/local/{playlist_id}").json()["tracks"]],
            ["track-b", "track-a"],
        )

        removed = self.client.post(f"/api/playlists/local/{playlist_id}/remove-tracks", json={"video_ids": ["track-b"]})
        self.assertEqual(removed.status_code, 200, removed.text)
        playlist = self.client.get(f"/api/playlist/local/{playlist_id}").json()
        self.assertEqual([track["video_id"] for track in playlist["tracks"]], ["track-a"])
        self.assertEqual(playlist["tracks"][0]["duration_seconds"], 150)


if __name__ == "__main__":
    unittest.main()
