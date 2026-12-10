import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main


class M1ScopeTests(unittest.TestCase):
    def setUp(self):
        self.original_library_path = main.LIBRARY_PATH
        self.original_songs_dir = main.SONGS_DIR
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        self.client = AuthenticatedTestClient(main.app)

    def tearDown(self):
        main.LIBRARY_PATH = self.original_library_path
        main.SONGS_DIR = self.original_songs_dir
        self.temp.cleanup()

    def test_external_conversion_and_download_routes_are_gone(self):
        for path in (
            "/auth/youtube/login",
            "/api/songs/retry",
            "/api/download-jobs/example",
            "/api/playlist-jobs/example",
        ):
            response = self.client.get(path) if path != "/api/songs/retry" else self.client.post(path, json={})
            self.assertIn(response.status_code, (404, 405), path)

        self.assertEqual(self.client.post("/convert", data={"playlist_url": "https://example.invalid"}).status_code, 404)
        self.assertEqual(self.client.post("/download", data={}).status_code, 404)
        self.assertEqual(self.client.post("/create-youtube-playlist", data={}).status_code, 404)

    def test_library_player_and_imported_playlists_remain(self):
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump({
                "songs": {"abcDEF_1": {"title": "Song", "filename": "abcDEF_1.mp3", "favorite": True, "play_count": 3}},
                "playlists": {"old-id": {"name": "Saved", "source": "spotify", "video_ids": ["abcDEF_1"]}},
                "local_playlists": {},
            }, f)
        song_path = os.path.join(main.SONGS_DIR, "abcDEF_1.mp3")
        with open(song_path, "wb") as f:
            f.write(b"audio")

        page = self.client.get("/")
        self.assertEqual(page.status_code, 200)
        self.assertIn("Music Library", page.text)
        self.assertNotIn("youtube.com", page.text.lower())
        # `/convert` is now also used by the local smart-playlist copy action;
        # the retired external form route is asserted as a 404 above.

        library = self.client.get("/api/library").json()
        self.assertNotIn("_canonical", library)
        self.assertTrue(library["songs"]["abcDEF_1"]["favorite"])
        self.assertEqual(library["songs"]["abcDEF_1"]["play_count"], 3)
        playlists = self.client.get("/api/playlists").json()
        self.assertEqual(playlists[0]["type"], "imported")
        self.assertEqual(self.client.get("/library/song/abcDEF_1").content, b"audio")


if __name__ == "__main__":
    unittest.main()
