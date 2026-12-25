import asyncio
import hashlib
import io
import json
import os
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
import wave
from unittest import mock
import httpx

from fastapi.testclient import TestClient
from test_support import AuthenticatedTestClient

import config
import database
import main


def wav_fixture(seed: int, frames: int = 800) -> bytes:
    output = io.BytesIO()
    samples = bytes(((seed + i) % 255 for i in range(frames * 2)))
    with wave.open(output, "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(8000)
        audio.writeframes(samples)
    return output.getvalue()


class StorageManagementTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.old_import_roots = getattr(config, "MUSIC_IMPORT_ROOTS", [])
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        with open(os.path.join(main.SONGS_DIR, "legacy.mp3"), "wb") as stream:
            stream.write(b"old legacy audio")
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as stream:
            json.dump({"songs": {"legacy": {"title": "Legacy", "filename": "legacy.mp3"}}, "playlists": {}, "local_playlists": {}}, stream)
        self.admin = AuthenticatedTestClient(main.app)
        self.admin.get("/api/library")
        created = self.admin.post("/api/users", json={"username": "quota-user", "password": "quota-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        self.account_id = created.json()["user"]["id"]
        self.user = TestClient(main.app)
        login = self.user.post("/auth/login", json={"username": "quota-user", "password": "quota-password-123"})
        self.assertEqual(login.status_code, 200, login.text)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        config.MUSIC_IMPORT_ROOTS = self.old_import_roots
        self.temp.cleanup()

    def import_one(self, client, name, content):
        return client.post("/api/library/import", files={"files": (name, content, "audio/wav")})

    def test_library_exposes_hash_manifest_for_accessible_legacy_tracks(self):
        response = self.admin.get("/api/library")
        self.assertEqual(response.status_code, 200, response.text)
        track = response.json()["songs"]["legacy"]
        self.assertEqual(track["content_sha256"], hashlib.sha256(b"old legacy audio").hexdigest())
        self.assertEqual(track["byte_size"], len(b"old legacy audio"))

        # A regular account with no access to the owner's collection must not receive the track or its manifest.
        other_account = self.user.get("/api/library")
        self.assertEqual(other_account.status_code, 200, other_account.text)
        self.assertNotIn("legacy", other_account.json()["songs"])

    def test_legacy_admin_catalog_without_library_items_still_has_download_manifest(self):
        # Older single-user databases can retain catalog/audio rows while the
        # normalized collection projection is empty. The admin library view
        # already supports this state; offline downloads need matching hashes.
        state = database.load_state(main._database_path())
        state["user_libraries"][main.DEFAULT_USER_ID] = []
        database.save_state(main._database_path(), state, main.SONGS_DIR, main.DEFAULT_USER_ID)
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 0)

        response = self.admin.get("/api/library")
        self.assertEqual(response.status_code, 200, response.text)
        track = response.json()["songs"]["legacy"]
        self.assertEqual(track["content_sha256"], hashlib.sha256(b"old legacy audio").hexdigest())
        self.assertEqual(track["byte_size"], len(b"old legacy audio"))
        streamed = self.admin.get("/library/song/legacy")
        self.assertEqual(streamed.status_code, 200, streamed.text)
        self.assertEqual(streamed.content, b"old legacy audio")

        # The admin compatibility path must never grant the fallback catalog
        # to a different account.
        other_account = self.user.get("/api/library")
        self.assertEqual(other_account.json()["songs"], {})
        self.assertEqual(self.user.get("/library/song/legacy").status_code, 404)

    def test_legacy_admin_catalog_without_library_items_accepts_listening_events(self):
        # The legacy admin library remains visible when this older database
        # has no normalized library links. Listening writes must honor that
        # same compatibility scope instead of leaving valid offline events
        # permanently rejected on the device.
        track_id = "abcDEF12345"
        audio = b"legacy audio for listening-event compatibility"
        with open(os.path.join(main.SONGS_DIR, f"{track_id}.mp3"), "wb") as stream:
            stream.write(audio)
        state = database.load_state(main._database_path())
        state["catalog"]["songs"][track_id] = {
            "title": "Legacy compatibility track",
            "filename": f"{track_id}.mp3",
        }
        state["user_libraries"][main.DEFAULT_USER_ID] = []
        database.save_state(main._database_path(), state, main.SONGS_DIR, main.DEFAULT_USER_ID)
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 0)

        library = self.admin.get("/api/library").json()
        self.assertIn(track_id, library["songs"])
        self.assertEqual(library["songs"][track_id]["content_sha256"], hashlib.sha256(audio).hexdigest())
        self.assertEqual(library["songs"][track_id]["byte_size"], len(audio))
        self.assertEqual(self.admin.get(f"/library/song/{track_id}").content, audio)
        event = {
            "id": "f" * 32,
            "track_id": track_id,
            "event_type": "played",
            "listened_ms": 45000,
            "occurred_at": "2026-12-12T12:00:00Z",
        }
        response = self.admin.post("/api/listening-events", json={"events": [event]})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["accepted"], [event["id"]])
        self.assertEqual(response.json()["rejected"], [])
        retried = self.admin.post("/api/listening-events", json={"events": [event]})
        self.assertEqual(retried.json()["accepted"], [event["id"]])
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM listening_events WHERE id=?", (event["id"],)).fetchone()[0], 1)

        # The admin's compatibility access must not transfer to a normal
        # account that has no collection membership.
        denied = self.user.post("/api/listening-events", json={"events": [event]})
        self.assertEqual(denied.status_code, 200, denied.text)
        self.assertEqual(denied.json()["accepted"], [])
        self.assertEqual(denied.json()["rejected"], [event["id"]])

    def test_play_recorded_before_its_track_was_removed_is_still_accepted(self):
        for track_id in ("keepDEF1234", "goneDEF1234", "elseDEF1234"):
            with open(os.path.join(main.SONGS_DIR, f"{track_id}.mp3"), "wb") as stream:
                stream.write(track_id.encode())
        state = database.load_state(main._database_path())
        for track_id in ("keepDEF1234", "goneDEF1234", "elseDEF1234"):
            state["catalog"]["songs"][track_id] = {"title": track_id, "filename": f"{track_id}.mp3"}
        state["user_libraries"][main.DEFAULT_USER_ID] = ["keepDEF1234"]
        state["legacy_catalog_exclusions"] = {main.DEFAULT_USER_ID: ["goneDEF1234"]}
        database.save_state(main._database_path(), state, main.SONGS_DIR, main.DEFAULT_USER_ID)

        def event(marker, track_id):
            return {"id": marker * 32, "track_id": track_id, "event_type": "played",
                    "listened_ms": 25679, "occurred_at": "2026-12-11T14:04:00Z"}

        removed, never_owned = event("a", "goneDEF1234"), event("b", "elseDEF1234")
        response = self.admin.post("/api/listening-events", json={"events": [removed, never_owned]})
        self.assertEqual(response.json()["accepted"], [removed["id"]])
        self.assertEqual(response.json()["rejected"], [never_owned["id"]])
        self.assertNotIn("goneDEF1234", self.admin.get("/api/library").json()["songs"])
        # One account's removal record grants nothing to another account.
        denied = self.user.post("/api/listening-events", json={"events": [event("c", "goneDEF1234")]})
        self.assertEqual(denied.json()["accepted"], [])

    def test_import_preserves_legacy_admin_catalog_when_library_items_are_empty(self):
        # Importing into a legacy catalog with no normalized collection links
        # must migrate the existing visible tracks as well as the new track.
        os.remove(os.path.join(main.SONGS_DIR, "legacy.mp3"))
        state = database.load_state(main._database_path())
        state["user_libraries"][main.DEFAULT_USER_ID] = []
        database.save_state(main._database_path(), state, main.SONGS_DIR, main.DEFAULT_USER_ID)
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 0)

        imported = self.import_one(self.admin, "new-track.wav", wav_fixture(217))
        self.assertEqual(imported.status_code, 200, imported.text)
        visible = self.admin.get("/api/library").json()["songs"]
        self.assertEqual(set(visible), {"legacy", imported.json()["imported"][0]["track_id"]})
        self.assertEqual(visible["legacy"]["health_status"], "missing_file")
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM library_items").fetchone()[0], 2)

    def set_limits(self, global_limit=None, account_limits=None):
        response = self.admin.put("/api/storage/limits", json={
            "global_limit_bytes": global_limit,
            "account_limits": account_limits or {},
        })
        self.assertEqual(response.status_code, 200, response.text)
        return response.json()

    async def concurrent_uploads(self, credentials, uploads):
        clients = [httpx.AsyncClient(transport=httpx.ASGITransport(app=main.app), base_url="http://testserver") for _ in credentials]
        try:
            for client, (username, password) in zip(clients, credentials):
                login = await client.post("/auth/login", json={"username": username, "password": password})
                self.assertEqual(login.status_code, 200, login.text)
            return await asyncio.gather(*(
                client.post("/api/library/import", files={"files": (name, data, "audio/wav")})
                for client, (name, data) in zip(clients, uploads)
            ))
        finally:
            await asyncio.gather(*(client.aclose() for client in clients))

    def test_exact_content_attribution_quotas_and_account_isolation(self):
        legacy = self.admin.get("/api/storage").json()
        self.assertEqual(legacy["server"]["unattributed_file_count"], 1)
        self.assertEqual(legacy["server"]["unattributed_bytes"], len(b"old legacy audio"))
        self.assertNotIn("accounts", self.user.get("/api/storage").json())
        self.assertNotIn("server", self.user.get("/api/storage").json())
        self.assertEqual(self.user.put("/api/storage/limits", json={"global_limit_bytes": 100}).status_code, 403)

        audio = wav_fixture(7)
        initial = self.admin.get("/api/storage").json()["server"]["managed_music_bytes"]
        self.set_limits(global_limit=initial + len(audio), account_limits={main.DEFAULT_USER_ID: len(audio), self.account_id: 0})
        first = self.import_one(self.admin, "first.wav", audio)
        self.assertEqual(first.status_code, 200, first.text)
        attributed = self.admin.get("/api/storage").json()
        admin_usage = next(row for row in attributed["accounts"] if row["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(admin_usage["attributed_bytes"], len(audio))
        self.assertEqual(attributed["server"]["global_remaining_bytes"], 0)

        # Exact duplicates remain legal after both per-account and global limits are exhausted.
        duplicate = self.import_one(self.user, "shared-copy.wav", audio)
        self.assertEqual(duplicate.status_code, 200, duplicate.text)
        own = self.user.get("/api/storage").json()
        self.assertEqual(own["account"]["attributed_bytes"], 0)
        self.assertEqual(own["account"]["remaining_bytes"], 0)
        playlist = self.user.post("/api/local-playlists", json={"name": "Quota test"})
        self.assertEqual(playlist.status_code, 200, playlist.text)
        track_id = duplicate.json()["imported"][0]["track_id"]
        added = self.user.post(f"/api/local-playlists/{playlist.json()['id']}/tracks", json={"video_ids": [track_id]})
        self.assertEqual(added.status_code, 200, added.text)
        self.assertEqual(self.user.get("/api/storage").json()["account"]["attributed_bytes"], 0)
        self.assertEqual(self.import_one(self.admin, "again.wav", audio).status_code, 200)
        different = self.import_one(self.user, "different.wav", wav_fixture(81))
        self.assertEqual(different.status_code, 413)
        self.assertEqual(different.json()["code"], "global_storage_limit_exceeded")
        self.assertTrue(os.path.isfile(os.path.join(main.SONGS_DIR, first.json()["imported"][0]["filename"])))

        # Lowering the owner's quota below current usage preserves existing media and blocks growth.
        self.set_limits(global_limit=None, account_limits={main.DEFAULT_USER_ID: 0, self.account_id: None})
        reduced = self.admin.get("/api/storage").json()
        admin_usage = next(row for row in reduced["accounts"] if row["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(admin_usage["remaining_bytes"], 0)
        self.assertEqual(self.import_one(self.admin, "same-after-reduction.wav", audio).status_code, 200)
        rejected = self.import_one(self.admin, "new-after-reduction.wav", wav_fixture(99))
        self.assertEqual(rejected.status_code, 413)
        self.assertEqual(rejected.json()["code"], "account_storage_limit_exceeded")

        database.initialize(main._database_path())  # Reopening after a simulated server restart retains limits and attribution.
        after_restart = self.admin.get("/api/storage").json()
        admin_usage = next(row for row in after_restart["accounts"] if row["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(admin_usage["attributed_bytes"], len(audio))
        self.assertEqual(admin_usage["limit_bytes"], 0)
        self.assertGreaterEqual(after_restart["server"]["logical_library_bytes"], after_restart["server"]["managed_music_bytes"])
        script = "import json,sys,database; print(json.dumps(database.storage_snapshot(sys.argv[1],sys.argv[2],sys.argv[3],True)))"
        reopened = subprocess.run(
            [sys.executable, "-c", script, main._database_path(), main.SONGS_DIR, main.DEFAULT_USER_ID],
            cwd=os.path.dirname(os.path.dirname(__file__)), text=True, capture_output=True, check=True, timeout=15,
        )
        fresh_process_storage = json.loads(reopened.stdout.strip().splitlines()[-1])
        fresh_admin = next(row for row in fresh_process_storage["accounts"] if row["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(fresh_admin["limit_bytes"], 0)
        self.assertEqual(fresh_admin["attributed_bytes"], len(audio))

    def test_configured_folder_import_uses_same_quota_and_contributor_rules(self):
        root = os.path.join(self.temp.name, "configured")
        os.makedirs(root)
        audio = wav_fixture(24)
        with open(os.path.join(root, "folder.wav"), "wb") as stream:
            stream.write(audio)
        config.MUSIC_IMPORT_ROOTS = [root]
        root_id = self.admin.get("/api/library/import-roots").json()["roots"][0]["id"]
        self.set_limits(account_limits={main.DEFAULT_USER_ID: len(audio)})
        result = self.admin.post(f"/api/library/import-folders/{root_id}")
        self.assertEqual(result.status_code, 200, result.text)
        row = next(item for item in self.admin.get("/api/storage").json()["accounts"] if item["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(row["attributed_bytes"], len(audio))
        with open(os.path.join(root, "second.wav"), "wb") as stream:
            stream.write(wav_fixture(25))
        rejected = self.admin.post(f"/api/library/import-folders/{root_id}")
        self.assertEqual(rejected.status_code, 413)
        self.assertEqual(rejected.json()["code"], "account_storage_limit_exceeded")

    def test_unlimited_accounts_still_respect_global_limit(self):
        audio = wav_fixture(45)
        used = self.admin.get("/api/storage").json()["server"]["managed_music_bytes"]
        self.set_limits(global_limit=used, account_limits={self.account_id: None})
        response = self.import_one(self.user, "global-full.wav", audio)
        self.assertEqual(response.status_code, 413)
        self.assertEqual(response.json()["code"], "global_storage_limit_exceeded")
        self.assertTrue(self.user.get("/api/storage").json()["account"]["unlimited"])

    def test_concurrent_different_imports_preserve_both_and_share_identical_blob_once(self):
        one, two = wav_fixture(51), wav_fixture(91)
        self.set_limits(account_limits={main.DEFAULT_USER_ID: len(one) + len(two)})
        responses = asyncio.run(self.concurrent_uploads(
            [("owner", "test-password-123"), ("owner", "test-password-123")],
            [("one.wav", one), ("two.wav", two)],
        ))
        self.assertEqual([response.status_code for response in responses], [200, 200], [response.text for response in responses])
        storage = self.admin.get("/api/storage").json()
        admin_usage = next(row for row in storage["accounts"] if row["user_id"] == main.DEFAULT_USER_ID)
        self.assertEqual(admin_usage["attributed_bytes"], len(one) + len(two))
        songs = self.admin.get("/api/library").json()["songs"]
        self.assertEqual(sum(song.get("original_filename") in {"one.wav", "two.wav"} for song in songs.values()), 2)

        duplicate = wav_fixture(121)
        self.set_limits(account_limits={main.DEFAULT_USER_ID: len(one) + len(two) + len(duplicate)})
        same_responses = asyncio.run(self.concurrent_uploads(
            [("owner", "test-password-123"), ("quota-user", "quota-password-123")],
            [("duplicate.wav", duplicate), ("duplicate.wav", duplicate)],
        ))
        self.assertEqual([response.status_code for response in same_responses], [200, 200], [response.text for response in same_responses])
        storage = self.admin.get("/api/storage").json()
        self.assertEqual(sum(row["attributed_bytes"] for row in storage["accounts"]), len(one) + len(two) + len(duplicate))
        with database.connection(main._database_path()) as conn:
            digest = __import__("hashlib").sha256(duplicate).hexdigest()
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM media_files WHERE sha256=?", (digest,)).fetchone()[0], 1)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_reservations").fetchone()[0], 0)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_locks").fetchone()[0], 0)

        current_managed = storage["server"]["managed_music_bytes"]
        quota_a, quota_b = wav_fixture(201), wav_fixture(202)
        self.set_limits(global_limit=current_managed + len(quota_a), account_limits={main.DEFAULT_USER_ID: None})
        quota_race = asyncio.run(self.concurrent_uploads(
            [("owner", "test-password-123"), ("owner", "test-password-123")],
            [("limit-a.wav", quota_a), ("limit-b.wav", quota_b)],
        ))
        self.assertEqual(sorted(response.status_code for response in quota_race), [200, 413], [response.text for response in quota_race])
        self.assertEqual(self.admin.get("/api/storage").json()["server"]["managed_music_bytes"], current_managed + len(quota_a))

    def test_failed_database_commit_removes_staged_audio_and_quota_reservations(self):
        before = self.admin.get("/api/storage").json()["server"]["managed_music_bytes"]
        broken_client = TestClient(main.app, raise_server_exceptions=False)
        self.assertEqual(broken_client.post("/auth/login", json={"username": "owner", "password": "test-password-123"}).status_code, 200)
        audio = wav_fixture(161)
        with mock.patch.object(database, "save_state", side_effect=RuntimeError("simulated interrupted database write")):
            failed = self.import_one(broken_client, "interrupted.wav", audio)
        self.assertEqual(failed.status_code, 500)
        after = self.admin.get("/api/storage").json()["server"]
        self.assertEqual(after["managed_music_bytes"], before)
        self.assertEqual(after["reserved_import_bytes"], 0)
        self.assertFalse(any(name.startswith((".import-",)) or name.endswith(".wav") for name in os.listdir(main.SONGS_DIR)))
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_locks").fetchone()[0], 0)

    def test_import_staging_respects_current_filesystem_free_space(self):
        audio = wav_fixture(177)
        with mock.patch.object(main.shutil, "disk_usage", return_value=SimpleNamespace(free=0)):
            response = self.import_one(self.admin, "no-space.wav", audio)
        self.assertEqual(response.status_code, 507)
        self.assertEqual(response.json()["code"], "filesystem_storage_full")
        self.assertEqual(self.admin.get("/api/storage").json()["server"]["reserved_import_bytes"], 0)
        self.assertFalse(any(name.startswith(".import-") for name in os.listdir(main.SONGS_DIR)))

    def test_interrupted_import_clears_dead_reservation_and_only_its_staging_file(self):
        abandoned_stage = os.path.join(main.SONGS_DIR, f".import-{'a' * 32}.tmp")
        with open(abandoned_stage, "wb") as stream:
            stream.write(b"partial upload")
        unrelated = os.path.join(main.SONGS_DIR, ".import-not-an-application-stage.tmp")
        with open(unrelated, "wb") as stream:
            stream.write(b"preserve this file")

        abandoned_digest = "f" * 64
        with database.connection(main._database_path()) as conn:
            conn.execute(
                "INSERT INTO storage_import_reservations(sha256,user_id,byte_size,created_at,owner_pid) VALUES (?,?,?,?,?)",
                (abandoned_digest, main.DEFAULT_USER_ID, len(b"partial upload"), "interrupted", os.getpid() + 1_000_000),
            )
            conn.execute(
                "INSERT INTO storage_import_locks(lock_name,token,user_id,created_at,owner_pid) VALUES ('imports','dead-token',?,?,?)",
                (main.DEFAULT_USER_ID, "interrupted", os.getpid() + 1_000_000),
            )

        with mock.patch.object(database, "_process_is_alive", return_value=False):
            before_retry = self.admin.get("/api/storage").json()["server"]
        self.assertEqual(before_retry["reserved_import_bytes"], 0)

        result = self.import_one(self.admin, "after-interruption.wav", wav_fixture(178))
        self.assertEqual(result.status_code, 200, result.text)
        self.assertFalse(os.path.exists(abandoned_stage))
        self.assertTrue(os.path.isfile(unrelated))
        after_retry = self.admin.get("/api/storage").json()["server"]
        self.assertEqual(after_retry["reserved_import_bytes"], 0)
        with database.connection(main._database_path()) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_reservations WHERE sha256=?", (abandoned_digest,)).fetchone()[0], 0)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_locks").fetchone()[0], 0)


if __name__ == "__main__":
    unittest.main()
