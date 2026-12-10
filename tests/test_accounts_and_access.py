import json
import os
import tempfile
import unittest
import io
import wave
from concurrent.futures import ThreadPoolExecutor

from fastapi.testclient import TestClient
from test_support import AuthenticatedTestClient

import database
import config
import main
import security


class AccountAndAccessTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.old_import_roots = getattr(config, "MUSIC_IMPORT_ROOTS", [])
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        with open(os.path.join(main.SONGS_DIR, "track001.mp3"), "wb") as stream:
            stream.write(b"audio")
        with open(os.path.join(main.SONGS_DIR, "track002.mp3"), "wb") as stream:
            stream.write(b"second audio")
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as stream:
            json.dump({"songs": {
                "track001": {"title": "Shared track", "filename": "track001.mp3", "favorite": True, "play_count": 8},
                "track002": {"title": "Second shared track", "filename": "track002.mp3", "favorite": False, "play_count": 0},
            }, "playlists": {}, "local_playlists": {}}, stream)
        self.client = AuthenticatedTestClient(main.app)
        self.client.get("/api/library")

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        config.MUSIC_IMPORT_ROOTS = self.old_import_roots
        self.temp.cleanup()

    def test_password_hash_and_revocable_session(self):
        encoded = security.hash_password("correct-horse-battery")
        self.assertNotIn("correct-horse-battery", encoded)
        self.assertTrue(security.verify_password("correct-horse-battery", encoded))
        self.assertFalse(security.verify_password("wrong-password", encoded))
        token = self.client.cookies.get("session")
        self.assertTrue(token)
        sessions = self.client.get("/auth/sessions").json()["sessions"]
        session_id = sessions[0]["id"]
        raw_token = self.client.cookies.get("session")
        self.assertTrue(raw_token)
        self.assertEqual(self.client.post("/auth/logout").status_code, 200)
        self.assertTrue(database.list_auth_sessions(main._database_path(), main.DEFAULT_USER_ID)[0]["revoked_at"])

    def test_user_has_private_library_until_owner_shares_collection(self):
        created = self.client.post("/api/users", json={"username": "guest", "password": "guest-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        guest_id = created.json()["user"]["id"]
        self.client.post("/auth/logout")
        self.client.cookies.clear()
        login = self.client.post("/auth/login", json={"username": "guest", "password": "guest-password-123"})
        self.assertEqual(login.status_code, 200)
        self.assertEqual(self.client.get("/api/users").status_code, 403)
        self.assertEqual(self.client.post("/api/backup").status_code, 403)
        self.assertEqual(self.client.get("/api/backups").status_code, 403)
        self.assertEqual(self.client.get("/api/system/info").status_code, 403)
        self.assertEqual(self.client.get("/api/library").json()["songs"], {})
        guest_scopes = self.client.get("/api/library").json()["collections"]
        self.assertEqual(len(guest_scopes), 1)
        self.assertEqual(guest_scopes[0]["owner_user_id"], guest_id)
        self.assertEqual(guest_scopes[0]["source_ids"], [])
        self.assertEqual(self.client.post("/api/local-playlists", json={"name": "Guest only"}).status_code, 200)
        self.assertEqual(self.client.get("/library/song/track001").status_code, 404)

        self.client.post("/auth/logout")
        self.client.post("/auth/login", json={"username": "owner", "password": "test-password-123"})
        self.assertNotIn("Guest only", [row.get("name") for row in self.client.get("/api/library").json()["local_playlists"].values()])
        shared = self.client.post("/api/collections/private:u_default/members", json={"user_id": guest_id})
        self.assertEqual(shared.status_code, 200, shared.text)
        self.client.post("/auth/logout")
        self.client.post("/auth/login", json={"username": "guest", "password": "guest-password-123"})
        library = self.client.get("/api/library").json()
        self.assertEqual(sorted(library["songs"]), ["track001", "track002"])
        scopes_by_id = {scope["id"]: scope for scope in library["collections"]}
        self.assertEqual(scopes_by_id["private:u_default"]["source_ids"], ["track001", "track002"])
        self.assertEqual(scopes_by_id[f"private:{guest_id}"]["source_ids"], [])
        self.assertFalse(library["songs"]["track001"]["favorite"])
        self.assertEqual(library["songs"]["track001"]["play_count"], 0)
        self.assertEqual(self.client.get("/library/song/track001").status_code, 200)
        self.assertEqual(self.client.patch("/api/songs/track001/favorite", json={"favorite": False}).status_code, 200)
        state = database.load_state(main._database_path())
        self.assertEqual(state["user_libraries"][guest_id], [])
        self.assertFalse(state["user_track_states"][guest_id]["track001"]["favorite"])
        self.client.post("/auth/logout")
        self.client.post("/auth/login", json={"username": "owner", "password": "test-password-123"})
        self.assertTrue(self.client.get("/api/library").json()["songs"]["track001"]["favorite"])

    def test_collection_owner_can_list_and_revoke_access(self):
        created = self.client.post("/api/users", json={"username": "shared-user", "password": "shared-user-password", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        guest_id = created.json()["user"]["id"]
        collection_id = "private:u_default"
        self.assertEqual(self.client.post(f"/api/collections/{collection_id}/members", json={"user_id": guest_id}).status_code, 200)
        members = self.client.get(f"/api/collections/{collection_id}/members")
        self.assertEqual(members.status_code, 200)
        self.assertEqual([row["user_id"] for row in members.json()["members"]], [guest_id])

        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "shared-user", "password": "shared-user-password"}).status_code, 200)
        self.assertEqual(guest.get(f"/api/collections/{collection_id}/members").status_code, 403)
        self.assertEqual(self.client.delete(f"/api/collections/{collection_id}/members/{guest_id}").status_code, 200)
        self.assertEqual(guest.get("/api/library").json()["songs"], {})
        self.assertEqual(self.client.get(f"/api/collections/{collection_id}/members").json()["members"], [])

    def test_regular_collection_owner_can_manage_only_their_own_grants(self):
        owner = self.client.post("/api/users", json={"username": "collection-owner", "password": "collection-owner-password", "role": "user"}).json()["user"]
        target = self.client.post("/api/users", json={"username": "collection-reader", "password": "collection-reader-password", "role": "user"}).json()["user"]
        owner_client = AuthenticatedTestClient(main.app)
        self.assertEqual(owner_client.post("/auth/login", json={"username": "collection-owner", "password": "collection-owner-password"}).status_code, 200)
        collection_id = f"private:{owner['id']}"
        self.assertEqual(owner_client.get(f"/api/collections/{collection_id}/members").status_code, 200)
        targets = owner_client.get(f"/api/collections/{collection_id}/share-targets")
        self.assertEqual(targets.status_code, 200)
        self.assertIn(target["id"], [user["id"] for user in targets.json()["users"]])
        self.assertEqual(owner_client.post(f"/api/collections/{collection_id}/members", json={"user_id": target["id"]}).status_code, 200)
        self.assertEqual(owner_client.delete(f"/api/collections/{collection_id}/members/{target['id']}").status_code, 200)
        self.assertEqual(owner_client.get("/api/collections/private:u_default/members").status_code, 403)

    def test_regular_collection_owner_can_manage_only_their_own_grants(self):
        owner = self.client.post("/api/users", json={"username": "collection-owner", "password": "collection-owner-password", "role": "user"}).json()["user"]
        target = self.client.post("/api/users", json={"username": "collection-reader", "password": "collection-reader-password", "role": "user"}).json()["user"]
        owner_client = AuthenticatedTestClient(main.app)
        self.assertEqual(owner_client.post("/auth/login", json={"username": "collection-owner", "password": "collection-owner-password"}).status_code, 200)
        collection_id = f"private:{owner['id']}"
        self.assertEqual(owner_client.get(f"/api/collections/{collection_id}/members").status_code, 200)
        targets = owner_client.get(f"/api/collections/{collection_id}/share-targets")
        self.assertEqual(targets.status_code, 200)
        self.assertIn(target["id"], [user["id"] for user in targets.json()["users"]])
        self.assertEqual(owner_client.post(f"/api/collections/{collection_id}/members", json={"user_id": target["id"]}).status_code, 200)
        self.assertEqual(owner_client.delete(f"/api/collections/{collection_id}/members/{target['id']}").status_code, 200)
        self.assertEqual(owner_client.get("/api/collections/private:u_default/members").status_code, 403)

    def test_two_authorized_users_can_stream_independent_ranges_concurrently(self):
        created = self.client.post("/api/users", json={"username": "streamer", "password": "streamer-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        guest_id = created.json()["user"]["id"]
        self.assertEqual(self.client.post("/api/collections/private:u_default/members", json={"user_id": guest_id}).status_code, 200)

        guest = AuthenticatedTestClient(main.app)
        self.assertEqual(guest.post("/auth/login", json={"username": "streamer", "password": "streamer-password-123"}).status_code, 200)

        with open(os.path.join(main.SONGS_DIR, "track001.mp3"), "wb") as stream:
            stream.write(bytes(range(256)) * 1024)

        def fetch(client, start, end):
            response = client.get("/library/song/track001", headers={"Range": f"bytes={start}-{end}"})
            return response.status_code, response.content, response.headers.get("content-range")

        with ThreadPoolExecutor(max_workers=2) as pool:
            owner_result = pool.submit(fetch, self.client, 0, 4095)
            guest_result = pool.submit(fetch, guest, 8192, 12287)
            first = owner_result.result(timeout=10)
            second = guest_result.result(timeout=10)

        self.assertEqual(first, (206, bytes(range(256)) * 16, "bytes 0-4095/262144"))
        self.assertEqual(second, (206, bytes(range(256)) * 16, "bytes 8192-12287/262144"))

    def test_api_rejects_missing_account_session(self):
        response = TestClient(main.app).get("/api/library")
        self.assertEqual(response.status_code, 401)

    def test_device_playback_sessions_are_independent_and_revocable(self):
        first = self.client.post("/api/devices", json={"name": "Browser A"}).json()["device"]["id"]
        second_client = AuthenticatedTestClient(main.app)
        self.assertEqual(second_client.post("/auth/login", json={"username": "owner", "password": "test-password-123"}).status_code, 200)
        second = second_client.post("/api/devices", json={"name": "Browser B"}).json()["device"]["id"]
        self.assertNotEqual(first, second)
        self.assertEqual(self.client.put(f"/api/playback-sessions/{first}", json={"track_id": "track001", "position_ms": 1200, "paused": False}).status_code, 200)
        self.assertEqual(second_client.put(f"/api/playback-sessions/{second}", json={"track_id": "track002", "position_ms": 9300, "paused": True}).status_code, 200)
        sessions = {row["device_id"]: row["state"] for row in second_client.get("/api/playback-sessions").json()["sessions"]}
        self.assertEqual(sessions[first]["position_ms"], 1200)
        self.assertEqual(sessions[second]["position_ms"], 9300)
        self.assertEqual(self.client.delete(f"/api/devices/{first}").status_code, 200)
        self.assertEqual(self.client.get("/api/library").status_code, 401)
        self.assertEqual([row["device_id"] for row in second_client.get("/api/playback-sessions").json()["sessions"]], [second])

    def test_device_registration_binds_and_reuses_authenticated_device(self):
        first = self.client.post("/api/devices", json={"name": "Browser"})
        self.assertEqual(first.status_code, 201)
        device_id = first.json()["device"]["id"]
        again = self.client.post("/api/devices", json={"name": "Browser"})
        self.assertEqual(again.status_code, 201)
        self.assertEqual(again.json()["device"]["id"], device_id)
        sessions = self.client.get("/auth/sessions").json()
        self.assertEqual(sessions["sessions"][0]["device_id"], device_id)
        self.assertEqual(sessions["sessions"][0]["id"], sessions["current_session_id"])

    def test_existing_device_can_be_bound_to_a_fresh_login_session(self):
        existing_device = database.create_device(main._database_path(), main.DEFAULT_USER_ID, "Existing browser")
        other_client = AuthenticatedTestClient(main.app)
        self.assertEqual(other_client.post("/auth/login", json={"username": "owner", "password": "test-password-123"}).status_code, 200)
        registered = other_client.post("/api/devices", json={"name": "Existing browser", "device_id": existing_device})
        self.assertEqual(registered.status_code, 201)
        self.assertEqual(registered.json()["device"]["id"], existing_device)
        sessions = other_client.get("/auth/sessions").json()
        current = next(row for row in sessions["sessions"] if row["id"] == sessions["current_session_id"])
        self.assertEqual(current["device_id"], existing_device)

    def test_configured_folder_import_scans_only_supported_files(self):
        source = os.path.join(self.temp.name, "configured music")
        nested = os.path.join(source, "album")
        os.makedirs(nested)
        audio_path = os.path.join(nested, "imported.wav")
        with wave.open(audio_path, "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(bytes(2) * 800)
        with open(os.path.join(nested, "cover.jpg"), "wb") as cover:
            cover.write(b"not audio")
        config.MUSIC_IMPORT_ROOTS = [source]
        roots = self.client.get("/api/library/import-roots")
        self.assertEqual(roots.status_code, 200)
        self.assertEqual(roots.json()["roots"][0]["name"], "configured music")
        root_id = roots.json()["roots"][0]["id"]
        result = self.client.post(f"/api/library/import-folders/{root_id}")
        self.assertEqual(result.status_code, 200, result.text)
        self.assertEqual(result.json()["imported_count"], 1)
        library = self.client.get("/api/library").json()
        self.assertEqual(sum(row.get("title") == "imported" for row in library["songs"].values()), 1)
        duplicate_name_directory = os.path.join(source, "another album")
        os.makedirs(duplicate_name_directory)
        with wave.open(os.path.join(duplicate_name_directory, "imported.wav"), "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(b"\x05\x00" * 800)
        skipped_conflicts = self.client.post(f"/api/library/import-folders/{root_id}?skip_filename_conflicts=true")
        self.assertEqual(skipped_conflicts.status_code, 200, skipped_conflicts.text)
        self.assertEqual(skipped_conflicts.json()["skipped_duplicates"], 1)
        self.assertEqual(skipped_conflicts.json()["skipped_filename_conflicts"], 1)

    def test_browser_import_stores_audio_once_and_skips_duplicate_uploads(self):
        buffer = io.BytesIO()
        with wave.open(buffer, "wb") as audio:
            audio.setnchannels(1)
            audio.setsampwidth(2)
            audio.setframerate(8000)
            audio.writeframes(b"\x00\x00" * 800)
        duplicate = buffer.getvalue()
        response = self.client.post(
            "/api/library/import",
            files=[("files", ("New Track.wav", duplicate, "audio/wav")), ("files", ("Duplicate.wav", duplicate, "audio/wav"))],
        )
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json()["imported_count"], 1)
        self.assertEqual(response.json()["skipped_duplicates"], 1)
        track_id = response.json()["imported"][0]["track_id"]
        self.assertIn(track_id, self.client.get("/api/library").json()["songs"])
        self.assertEqual(self.client.post("/api/library/import", files={"files": ("New Track.wav", duplicate, "audio/wav")}).json()["skipped_duplicates"], 1)

        conflicts = []
        for sample in (b"\x01\x00" * 800, b"\x10\x00" * 800):
            audio_buffer = io.BytesIO()
            with wave.open(audio_buffer, "wb") as audio:
                audio.setnchannels(1)
                audio.setsampwidth(2)
                audio.setframerate(8000)
                audio.writeframes(sample)
            conflicts.append(audio_buffer.getvalue())
        same_name = self.client.post(
            "/api/library/import",
            files=[("files", ("same filename.wav", conflicts[0], "audio/wav")), ("files", ("same filename.wav", conflicts[1], "audio/wav"))],
        )
        self.assertEqual(same_name.status_code, 200, same_name.text)
        self.assertEqual(same_name.json()["imported_count"], 2)
        safe_names = [row["filename"] for row in same_name.json()["imported"]]
        self.assertEqual(len(set(safe_names)), 2)
        self.assertTrue(all(os.path.isfile(os.path.join(main.SONGS_DIR, name)) for name in safe_names))
        stored_bytes = []
        for name in safe_names:
            with open(os.path.join(main.SONGS_DIR, name), "rb") as stored:
                stored_bytes.append(stored.read())
        self.assertCountEqual(stored_bytes, conflicts)

        saved = self.client.get("/api/library").json()
        same_name_tracks = [track for track in saved["songs"].values() if track.get("original_filename") == "same filename.wav"]
        self.assertEqual(len(same_name_tracks), 2)
        skipped_conflict = self.client.post(
            "/api/library/import?skip_filename_conflicts=true",
            files={"files": ("SAME FILENAME.wav", conflicts[0][:-2] + b"\x02\x00", "audio/wav")},
        )
        self.assertEqual(skipped_conflict.status_code, 200, skipped_conflict.text)
        self.assertEqual(skipped_conflict.json()["imported_count"], 0)
        self.assertEqual(skipped_conflict.json()["skipped_filename_conflicts"], 1)
        after_skip = self.client.get("/api/library").json()
        self.assertEqual(sum(track.get("original_filename", "").casefold() == "same filename.wav" for track in after_skip["songs"].values()), 2)

        new_collection = self.client.post("/api/collections", json={"name": "Road collection"})
        self.assertEqual(new_collection.status_code, 201, new_collection.text)
        target_collection_id = new_collection.json()["collection"]["id"]
        managed_files_before_link = set(os.listdir(main.SONGS_DIR))
        linked = self.client.post(
            f"/api/library/import?collection_id={target_collection_id}",
            files={"files": ("Linked.wav", duplicate, "audio/wav")},
        )
        self.assertEqual(linked.status_code, 200, linked.text)
        self.assertEqual(linked.json()["imported_count"], 0)
        self.assertEqual(linked.json()["added_to_collection_count"], 1)
        linked_track_id = linked.json()["imported"][0]["track_id"]
        self.assertEqual(linked_track_id, track_id, "a second collection should reference the existing deduplicated track")
        self.assertEqual(set(os.listdir(main.SONGS_DIR)), managed_files_before_link, "linking a track must not create another audio blob")
        self.assertIn(linked_track_id, self.client.get("/api/library").json()["songs"])
        target_scope = next(row for row in self.client.get("/api/library").json()["collections"] if row["id"] == target_collection_id)
        self.assertEqual(target_scope["source_ids"], [track_id])
        self.assertEqual(self.client.post("/api/collections", json={"name": "road COLLECTION"}).status_code, 400)
        self.assertEqual(self.client.post(f"/api/library/import?collection_id={target_collection_id}", files={"files": ("Again.wav", duplicate, "audio/wav")}).json()["skipped_duplicates"], 1)

        created = self.client.post("/api/users", json={"username": "name-reader", "password": "reader-password-123", "role": "user"})
        self.assertEqual(created.status_code, 201, created.text)
        reader = TestClient(main.app)
        login = reader.post("/auth/login", json={"username": "name-reader", "password": "reader-password-123"})
        self.assertEqual(login.status_code, 200, login.text)
        foreign_import = reader.post(f"/api/library/import?collection_id={target_collection_id}", files={"files": ("forbidden.wav", conflicts[0], "audio/wav")})
        self.assertEqual(foreign_import.status_code, 403)
        reader_import = reader.post("/api/library/import", files={"files": ("reader's copy.wav", conflicts[0], "audio/wav")})
        self.assertEqual(reader_import.status_code, 200, reader_import.text)
        reader_track = next(iter(reader.get("/api/library").json()["songs"].values()))
        self.assertEqual(reader_track["original_filename"], "reader's copy.wav")
        self.assertIn(reader_track["filename"], safe_names, "identical audio should reuse shared bytes but keep per-account names")
        persisted_scope = next(row for row in self.client.get("/api/library").json()["collections"] if row["id"] == target_collection_id)
        self.assertEqual(persisted_scope["source_ids"], [track_id], "unrelated account edits must preserve collection membership")

        invalid = self.client.post("/api/library/import", files={"files": ("broken.mp3", b"not audio", "audio/mpeg")})
        self.assertEqual(invalid.status_code, 415)
        self.assertFalse(any(name.startswith(".import-") for name in os.listdir(main.SONGS_DIR)))


if __name__ == "__main__":
    unittest.main()
