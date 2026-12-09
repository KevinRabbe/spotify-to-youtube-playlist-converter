import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main
import config


class ApiCompatTests(unittest.TestCase):
    def setUp(self):
        self._orig_library_path = main.LIBRARY_PATH
        self._orig_songs_dir = main.SONGS_DIR
        self._orig_backup_root = config.BACKUP_ROOT
        self.tmp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.tmp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.tmp.name, "songs")
        config.BACKUP_ROOT = os.path.join(self.tmp.name, "backups")
        os.makedirs(main.SONGS_DIR, exist_ok=True)
        self.client = AuthenticatedTestClient(main.app)

    def tearDown(self):
        main.LIBRARY_PATH = self._orig_library_path
        main.SONGS_DIR = self._orig_songs_dir
        config.BACKUP_ROOT = self._orig_backup_root
        self.tmp.cleanup()

    def _write_lib(self, lib: dict):
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f, indent=2)

    def test_health_response_contains_both_ffmpeg_keys(self):
        r = self.client.get("/api/health")
        self.assertEqual(r.status_code, 200)
        payload = r.json()
        self.assertIn("has_ffmpeg", payload)
        self.assertIn("ffmpeg_found", payload)
        self.assertEqual(bool(payload["has_ffmpeg"]), bool(payload["ffmpeg_found"]))
        self.assertIn("mode", payload)
        self.assertIn("range_streaming_enabled", payload)
        self.assertIn("api_contract_version", payload)


    def test_request_id_header_present(self):
        r = self.client.get("/api/health")
        self.assertEqual(r.status_code, 200)
        self.assertIn("x-request-id", {k.lower(): v for k, v in r.headers.items()})

    def test_release_gates_contract(self):
        r = self.client.get("/api/release-gates")
        self.assertEqual(r.status_code, 200)
        payload = r.json()
        self.assertIn("gates", payload)
        self.assertIn("all_gates_green", payload)
        self.assertIn("path_checks", payload)

    def test_contract_version_endpoint(self):
        r = self.client.get("/api/contract-version")
        self.assertEqual(r.status_code, 200)
        p = r.json()
        self.assertIn("api_contract_version", p)
        self.assertIn("schema_version", p)
        self.assertIn("capabilities", p)
        self.assertTrue(p["capabilities"].get("structured_errors"))

    def test_backup_and_restore_contract(self):
        # create simple library state
        lib = {
            "songs": {
                "abc12345": {
                    "title": "Song X",
                    "filename": "abc12345.mp3",
                    "playlists": ["sp_1"],
                    "favorite": False,
                    "duration_seconds": 10,
                }
            },
            "playlists": {"sp_1": {"name": "P1", "video_ids": ["abc12345"], "source": "spotify"}},
            "local_playlists": {},
            "download_jobs": [],
        }
        self._write_lib(lib)

        b = self.client.post("/api/backup")
        self.assertEqual(b.status_code, 200)
        bp = b.json()
        self.assertTrue(bp.get("backup_file"))
        self.assertTrue(bp.get("sha256"))

        bl = self.client.get("/api/backups")
        self.assertEqual(bl.status_code, 200)
        self.assertTrue(any(x.get("file") == bp["backup_file"] for x in bl.json()))

        # mutate lib and restore
        lib2 = {
            "songs": {},
            "playlists": {},
            "local_playlists": {},
            "download_jobs": [],
        }
        self._write_lib(lib2)
        r = self.client.post("/api/restore", json={"backup_file": bp["backup_file"]})
        self.assertEqual(r.status_code, 200)
        payload = r.json()
        self.assertEqual(payload.get("ok"), True)
        restored = self.client.get("/api/library").json()
        self.assertIn("abc12345", (restored.get("songs") or {}))

    def test_auth_sessions_contract(self):
        r = self.client.get("/auth/sessions")
        self.assertEqual(r.status_code, 200)
        p = r.json()
        self.assertIn("sessions", p)
        self.assertTrue(isinstance(p["sessions"], list))
        self.assertTrue(p["sessions"][0]["id"])
        self.assertIsNone(p["sessions"][0]["revoked_at"])

        d = self.client.delete("/auth/sessions/current")
        self.assertEqual(d.status_code, 200)
        self.assertEqual(d.json().get("ok"), True)


if __name__ == "__main__":
    unittest.main()
