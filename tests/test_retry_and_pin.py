import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main


class RetryAndPinTests(unittest.TestCase):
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
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f, indent=2)

    def test_playlist_pin_update_and_sorting(self):
        lib = {
            "songs": {},
            "playlists": {
                "sp_1": {"name": "B Playlist", "video_ids": [], "source": "spotify", "pinned": False},
                "sp_2": {"name": "A Playlist", "video_ids": [], "source": "spotify", "pinned": False},
            },
            "local_playlists": {
                "lp_1": {"name": "Local Z", "video_ids": [], "created_at": "x", "updated_at": "x", "pinned": False},
            },
        }
        self._write_lib(lib)

        p = self.client.patch("/api/playlists/imported/sp_1", json={"pinned": True})
        self.assertEqual(p.status_code, 200)

        playlists = self.client.get("/api/playlists").json()
        self.assertTrue(playlists[0]["pinned"])
        self.assertEqual(playlists[0]["id"], "sp_1")
        self.assertEqual(playlists[0]["type"], "imported")
        self.assertTrue(playlists[0]["updated_at"])


if __name__ == "__main__":
    unittest.main()
