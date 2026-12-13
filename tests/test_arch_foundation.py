import json
import os
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

from fastapi.testclient import TestClient
from test_support import AuthenticatedTestClient

import config
import database
import main


class ArchitectureFoundationTests(unittest.TestCase):
    def setUp(self):
        self._orig_library_path = main.LIBRARY_PATH
        self._orig_songs_dir = main.SONGS_DIR
        self._orig_backup_root = config.BACKUP_ROOT
        self._orig_mode = config.MODE
        self._orig_lan = config.LAN_MODE
        self._orig_token = config.STREAM_ACCESS_TOKEN
        self._orig_trust_proxy = config.TRUST_PROXY_HEADERS
        self._orig_enforce_https = config.ENFORCE_HTTPS_IN_REMOTE
        self.tmp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.tmp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.tmp.name, "songs")
        config.BACKUP_ROOT = os.path.join(self.tmp.name, "backups")
        os.makedirs(main.SONGS_DIR, exist_ok=True)
        self.client = AuthenticatedTestClient(main.app)

    def tearDown(self):
        config.MODE = self._orig_mode
        config.LAN_MODE = self._orig_lan
        config.STREAM_ACCESS_TOKEN = self._orig_token
        config.TRUST_PROXY_HEADERS = self._orig_trust_proxy
        config.ENFORCE_HTTPS_IN_REMOTE = self._orig_enforce_https
        main.LIBRARY_PATH = self._orig_library_path
        main.SONGS_DIR = self._orig_songs_dir
        config.BACKUP_ROOT = self._orig_backup_root
        self.tmp.cleanup()

    def _write_legacy_library(self):
        legacy = {
            "songs": {
                "abc12345": {
                    "title": "Song",
                    "filename": "abc12345.mp3",
                    "playlists": ["sp1"],
                    "favorite": False,
                    "duration_seconds": 12,
                }
            },
            "playlists": {"sp1": {"name": "P1", "video_ids": ["abc12345"], "source": "spotify"}},
            "local_playlists": {},
            "download_jobs": [],
        }
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(legacy, f, indent=2)

    def test_migration_to_canonical_is_idempotent(self):
        self._write_legacy_library()
        lib = main.load_library()
        self.assertIn("songs", lib)
        main.save_library(lib)
        first = database.load_state(main._database_path())
        self.assertIn("catalog", first)
        self.assertIn("users", first)
        self.assertIn(main.DEFAULT_USER_ID, first.get("users") or {})

        # second pass should stay stable
        lib2 = main.load_library()
        main.save_library(lib2)
        second = database.load_state(main._database_path())
        self.assertEqual(first, second)
        self.assertEqual(database.initialize(main._database_path()), database.SCHEMA_VERSION)

    def test_streaming_range_206_and_headers(self):
        self._write_legacy_library()
        p = os.path.join(main.SONGS_DIR, "abc12345.mp3")
        with open(p, "wb") as f:
            f.write(b"0123456789")

        r = self.client.get("/library/song/abc12345", headers={"Range": "bytes=2-5"})
        self.assertEqual(r.status_code, 206)
        self.assertEqual(r.content, b"2345")
        self.assertEqual(r.headers.get("accept-ranges"), "bytes")
        self.assertIn("bytes 2-5/10", r.headers.get("content-range", ""))

    def test_streaming_supports_suffix_and_clamped_ranges(self):
        self._write_legacy_library()
        with open(os.path.join(main.SONGS_DIR, "abc12345.mp3"), "wb") as f:
            f.write(b"0123456789")

        suffix = self.client.get("/library/song/abc12345", headers={"Range": "bytes=-3"})
        self.assertEqual(suffix.status_code, 206)
        self.assertEqual(suffix.content, b"789")
        self.assertEqual(suffix.headers.get("content-range"), "bytes 7-9/10")

        clamped = self.client.get("/library/song/abc12345", headers={"Range": "bytes=8-99"})
        self.assertEqual(clamped.status_code, 206)
        self.assertEqual(clamped.content, b"89")
        self.assertEqual(clamped.headers.get("content-range"), "bytes 8-9/10")

    def test_unsatisfiable_ranges_return_standard_content_range(self):
        self._write_legacy_library()
        with open(os.path.join(main.SONGS_DIR, "abc12345.mp3"), "wb") as f:
            f.write(b"0123456789")

        for value in ("bytes=10-", "bytes=5-2", "bytes=-0", "bytes=0-1,4-5"):
            with self.subTest(range=value):
                response = self.client.get("/library/song/abc12345", headers={"Range": value})
                self.assertEqual(response.status_code, 416)
                self.assertEqual(response.headers.get("content-range"), "bytes */10")
                self.assertEqual(response.headers.get("accept-ranges"), "bytes")

    def test_song_stream_rejects_parent_path_escape(self):
        self._write_legacy_library()
        outside = os.path.join(self.tmp.name, "outside.mp3")
        with open(outside, "wb") as f:
            f.write(b"private")

        with open(main.LIBRARY_PATH, "r", encoding="utf-8") as f:
            lib = json.load(f)
        lib["songs"]["abc12345"]["filename"] = ".." + os.sep + "outside.mp3"
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f)
        response = self.client.get("/library/song/abc12345")
        self.assertEqual(response.status_code, 404)

    def test_song_stream_rejects_symlink_escape(self):
        self._write_legacy_library()
        outside = os.path.join(self.tmp.name, "outside.mp3")
        with open(outside, "wb") as f:
            f.write(b"private")
        try:
            os.symlink(outside, os.path.join(main.SONGS_DIR, "linked.mp3"))
        except (OSError, NotImplementedError):
            self.skipTest("This Windows environment does not permit creating symlinks for the regression fixture.")
        with open(main.LIBRARY_PATH, "r", encoding="utf-8") as f:
            lib = json.load(f)
        lib["songs"]["abc12345"]["filename"] = "linked.mp3"
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f)
        response = self.client.get("/library/song/abc12345")
        self.assertEqual(response.status_code, 404)

    def test_song_stream_rejects_path_resolved_outside_media_root(self):
        self._write_legacy_library()
        outside = os.path.join(self.tmp.name, "outside.mp3")
        with open(outside, "wb") as f:
            f.write(b"private")
        with open(main.LIBRARY_PATH, "r", encoding="utf-8") as f:
            lib = json.load(f)
        lib["songs"]["abc12345"]["filename"] = "linked.mp3"
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as f:
            json.dump(lib, f)

        realpath = os.path.realpath
        escaped_path = os.path.join(main.SONGS_DIR, "linked.mp3")
        outside_path = realpath(outside)

        def resolve_target(path, *args, **kwargs):
            if os.fspath(path) == escaped_path:
                return outside_path
            return realpath(path, *args, **kwargs)

        # Exercise the exact resolved-path containment guard without relying on
        # Windows symlink-creation privileges in the test environment.
        with mock.patch.object(main.os.path, "realpath", side_effect=resolve_target):
            response = self.client.get("/library/song/abc12345")
        self.assertEqual(response.status_code, 404)

    def test_lan_mode_requires_individual_account(self):
        self._write_legacy_library()
        config.MODE = "lan"
        config.LAN_MODE = True
        config.STREAM_ACCESS_TOKEN = "secret123"

        unauth = TestClient(main.app).get("/api/library")
        self.assertEqual(unauth.status_code, 401)

        retired_token_login = TestClient(main.app).post("/auth/token-login", data={"token": "secret123"})
        self.assertEqual(retired_token_login.status_code, 401)

        self.client.post("/auth/setup", json={"username": "owner", "password": "test-password-123", "confirm_password": "test-password-123"})
        login = self.client.post("/auth/login", json={"username": "owner", "password": "test-password-123"})
        self.assertEqual(login.status_code, 200)

        authed = self.client.get("/api/library")
        self.assertEqual(authed.status_code, 200)

    def test_public_health_reports_mode_without_disclosing_filesystem_paths(self):
        r = TestClient(main.app).get("/api/health")
        self.assertEqual(r.status_code, 200)
        p = r.json()
        self.assertIn("mode", p)
        for field in ("data_root", "media_root", "backup_root", "temp_root", "database_path", "migration_report", "bind_host"):
            self.assertNotIn(field, p)

        info = self.client.get("/api/system/info")
        self.assertEqual(info.status_code, 200)
        self.assertIn("media_root", info.json()["paths"])
        admin_health = self.client.get("/api/health")
        self.assertIn("data_root", admin_health.json())

    def test_system_info_endpoint(self):
        r = self.client.get("/api/system/info")
        self.assertEqual(r.status_code, 200)
        p = r.json()
        self.assertEqual(p.get("app"), "personal-music-platform")
        self.assertIn("paths", p)
        self.assertIn("capabilities", p)

    def test_error_envelope_contains_request_id(self):
        r = self.client.get("/library/song/invalid@@id")
        self.assertEqual(r.status_code, 400)
        p = r.json()
        self.assertEqual(p.get("code"), "invalid_video_id")
        self.assertIn("message", p)
        self.assertIn("request_id", p)
        self.assertTrue(isinstance(p.get("request_id"), str))

    def test_unauthorized_error_shape_in_lan_mode(self):
        config.MODE = "lan"
        config.LAN_MODE = True
        config.STREAM_ACCESS_TOKEN = "secret123"
        r = TestClient(main.app).get("/api/songs")
        self.assertEqual(r.status_code, 401)
        p = r.json()
        self.assertEqual(p.get("code"), "authentication_required")
        self.assertIn("request_id", p)

    def test_remote_configuration_requires_loopback_and_https(self):
        for overrides in (
            {"APP_BIND_HOST": "0.0.0.0", "ENFORCE_HTTPS_IN_REMOTE": "1", "SESSION_SECRET": "x" * 48},
            {"APP_BIND_HOST": "127.0.0.1", "ENFORCE_HTTPS_IN_REMOTE": "0", "SESSION_SECRET": "x" * 48},
            {"APP_BIND_HOST": "127.0.0.1", "ENFORCE_HTTPS_IN_REMOTE": "1", "SESSION_SECRET": "x"},
        ):
            env = os.environ.copy()
            env.update({"MODE": "remote", **overrides})
            result = subprocess.run([sys.executable, "-c", "import config"], env=env, capture_output=True, text=True)
            self.assertNotEqual(result.returncode, 0, result.stdout + result.stderr)

        env = os.environ.copy()
        env.update({"MODE": "remote", "APP_BIND_HOST": "127.0.0.1", "ENFORCE_HTTPS_IN_REMOTE": "1", "SESSION_SECRET": "x" * 48})
        result = subprocess.run([sys.executable, "-c", "import config"], env=env, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_remote_mode_enforces_https(self):
        config.MODE = "remote"
        config.LAN_MODE = True
        config.STREAM_ACCESS_TOKEN = "secret123"
        config.ENFORCE_HTTPS_IN_REMOTE = True
        config.TRUST_PROXY_HEADERS = False
        r = self.client.get("/api/songs")
        self.assertEqual(r.status_code, 400)
        p = r.json()
        self.assertEqual(p.get("code"), "https_required")

    def test_remote_mode_trusted_proxy_https_allows_request(self):
        config.MODE = "remote"
        config.LAN_MODE = True
        config.STREAM_ACCESS_TOKEN = "secret123"
        config.ENFORCE_HTTPS_IN_REMOTE = True
        config.TRUST_PROXY_HEADERS = True
        r = self.client.get(
            "/api/library",
            headers={
                "X-Forwarded-Proto": "https",
                "Authorization": "Bearer secret123",
            },
        )
        self.assertEqual(r.status_code, 200)



if __name__ == "__main__":
    unittest.main()
