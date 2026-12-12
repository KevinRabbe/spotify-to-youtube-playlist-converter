import io
import hashlib
import os
import tempfile
import unittest
import wave

import main
from test_support import AuthenticatedTestClient


def wav_fixture(seed: int = 0) -> bytes:
    stream = io.BytesIO()
    with wave.open(stream, "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(8000)
        audio.writeframes(bytes([seed & 0xFF, 0x20]) * 8000)
    return stream.getvalue()


class ImportOrganizationTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        self.client = AuthenticatedTestClient(main.app)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        self.temp.cleanup()

    def import_track(self, name="Organization fixture.wav", seed=1):
        response = self.client.post(
            "/api/library/import",
            files={"files": (name, wav_fixture(seed), "audio/wav")},
        )
        self.assertEqual(response.status_code, 200, response.text)
        return response.json()["imported"][0]["track_id"]

    def test_unreadable_audio_is_rejected_without_catalog_or_staging_residue(self):
        response = self.client.post(
            "/api/library/import",
            files={"files": ("broken.wav", b"not audio data", "audio/wav")},
        )
        self.assertEqual(response.status_code, 415, response.text)
        self.assertEqual(response.json()["code"], "audio_unreadable")
        self.assertEqual(self.client.get("/api/library").json()["songs"], {})
        self.assertEqual(os.listdir(main.SONGS_DIR), [])

    def test_existing_duplicate_returns_track_id_for_idempotent_organization(self):
        track_id = self.import_track()
        retry = self.client.post(
            "/api/library/import",
            files={"files": ("Organization fixture.wav", wav_fixture(1), "audio/wav")},
        )
        self.assertEqual(retry.status_code, 200, retry.text)
        payload = retry.json()
        self.assertEqual(payload["skipped_duplicates"], 1)
        self.assertEqual(payload["already_present"][0]["track_id"], track_id)
        self.assertEqual(payload["imported_count"], 0)
        self.assertEqual(len(self.client.get("/api/library").json()["songs"]), 1)

    def test_album_override_is_persisted_per_user_without_changing_shared_catalog(self):
        track_id = self.import_track()
        created = self.client.post("/api/users", json={
            "username": "organization-reader", "password": "reader-password-123", "role": "user",
        })
        self.assertEqual(created.status_code, 201, created.text)
        reader_id = created.json()["user"]["id"]
        self.assertEqual(self.client.post(
            "/api/collections/private:u_default/members", json={"user_id": reader_id},
        ).status_code, 200)

        reader = AuthenticatedTestClient(main.app)
        self.assertEqual(reader.post("/auth/login", json={
            "username": "organization-reader", "password": "reader-password-123",
        }).status_code, 200)
        patched = reader.patch(f"/api/songs/{track_id}", json={"album_override": "Reader’s edit"})
        self.assertEqual(patched.status_code, 200, patched.text)
        self.assertEqual(reader.get("/api/library").json()["songs"][track_id]["album"], "Reader’s edit")
        self.assertEqual(self.client.get("/api/library").json()["songs"][track_id]["album"], "")

        state = main.database.load_state(main._database_path())
        catalog_album = state["catalog"]["songs"][track_id]["album"]
        self.assertEqual(catalog_album, "")
        self.assertEqual(state["user_track_states"][reader_id][track_id]["album_override"], "Reader’s edit")

        cleared = reader.patch(f"/api/songs/{track_id}", json={"album_override": None})
        self.assertEqual(cleared.status_code, 200, cleared.text)
        self.assertEqual(reader.get("/api/library").json()["songs"][track_id]["album"], "")
        self.assertEqual(main.database.load_state(main._database_path())["catalog"]["songs"][track_id]["album"], "")

    def test_album_patch_preserves_title_override_and_rejects_bad_values(self):
        track_id = self.import_track()
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"title_override": "My title"}).status_code, 200)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"album_override": "My album"}).status_code, 200)
        song = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(song["title_override"], "My title")
        self.assertEqual(song["album"], "My album")
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"title_override": "t" * 200}).status_code, 200)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"title_override": "t" * 201}).status_code, 400)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"album_override": 42}).status_code, 400)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"album_override": "a" * 201}).status_code, 400)

    def test_bulk_metadata_changes_only_explicit_fields_on_accessible_tracks(self):
        first = self.import_track("First Bulk.wav", seed=11)
        second = self.import_track("Second Bulk.wav", seed=12)
        response = self.client.post("/api/songs/metadata/bulk", json={
            "video_ids": [first, second, first],
            "fields": {"title_override": "Reviewed title"},
        })
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json(), {"ok": True, "updated_count": 2, "fields": ["title_override"]})
        songs = self.client.get("/api/library").json()["songs"]
        for track_id in (first, second):
            self.assertEqual(songs[track_id]["title_override"], "Reviewed title")
            self.assertIsNone(songs[track_id]["artist_override"])
            self.assertIsNone(songs[track_id]["album_override"])
        before = {track_id: dict(songs[track_id]) for track_id in (first, second)}
        denied = self.client.post("/api/songs/metadata/bulk", json={
            "video_ids": [first, "0" * 32],
            "fields": {"album_override": "Must not partially apply"},
        })
        self.assertEqual(denied.status_code, 404)
        after = self.client.get("/api/library").json()["songs"]
        self.assertEqual(after[first]["album_override"], before[first]["album_override"])
        self.assertEqual(after[second]["title_override"], before[second]["title_override"])
        invalid = self.client.post("/api/songs/metadata/bulk", json={
            "video_ids": [first], "fields": {"genre_override": "Unknown field"},
        })
        self.assertEqual(invalid.status_code, 400)

    def test_filename_metadata_preview_is_review_only_and_account_scoped(self):
        track_id = self.import_track("Artist Name - Song - Extended Mix.wav", seed=7)
        library = main.CatalogService.load_user_library(main.DEFAULT_USER_ID)
        library["songs"][track_id]["title"] = "Artist Name - Song - Extended Mix"
        library["songs"][track_id]["artist"] = ""
        main.CatalogService.save_user_library(library, main.DEFAULT_USER_ID)

        preview = self.client.post("/api/library/metadata/filename-preview", json={"track_ids": [track_id]})
        self.assertEqual(preview.status_code, 200, preview.text)
        row = preview.json()["tracks"][0]
        self.assertEqual(row["current_title"], "Artist Name - Song - Extended Mix")
        self.assertEqual(row["suggested_title"], "Song - Extended Mix")
        self.assertEqual(row["suggested_artist"], "Artist Name")
        # Preview must not mutate metadata; the user explicitly applies chosen fields.
        unchanged = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(unchanged["title"], "Artist Name - Song - Extended Mix")
        self.assertEqual(unchanged["artist"], "")
        rejected = self.client.post("/api/library/metadata/filename-apply", json={"updates": [{
            "track_id": track_id, "title": "Unreviewed title", "artist": "Unreviewed artist",
        }]})
        self.assertEqual(rejected.status_code, 200, rejected.text)
        self.assertEqual(rejected.json(), {"applied": 0, "skipped": 2})
        accepted = self.client.post("/api/library/metadata/filename-apply", json={"updates": [{
            "track_id": track_id, "title": "Song - Extended Mix", "artist": "Artist Name",
        }]})
        self.assertEqual(accepted.json(), {"applied": 1, "skipped": 0})
        repaired = self.client.get("/api/library").json()["songs"][track_id]
        self.assertEqual(repaired["title_override"], "Song - Extended Mix")
        self.assertEqual(repaired["artist"], "Artist Name")

        created = self.client.post("/api/users", json={
            "username": "unshared-reader", "password": "reader-password-123", "role": "user",
        })
        self.assertEqual(created.status_code, 201, created.text)
        reader = AuthenticatedTestClient(main.app)
        self.assertEqual(reader.post("/auth/login", json={
            "username": "unshared-reader", "password": "reader-password-123",
        }).status_code, 200)
        self.assertEqual(reader.post("/api/library/metadata/filename-preview", json={"track_ids": [track_id]}).json()["tracks"], [])
        self.assertEqual(reader.post("/api/library/metadata/filename-apply", json={"updates": [{
            "track_id": track_id, "title": "Song - Extended Mix", "artist": "Artist Name",
        }]}).json(), {"applied": 0, "skipped": 1})

    def test_artist_override_is_persisted_without_changing_shared_metadata(self):
        track_id = self.import_track("Tagged Filename.wav", seed=8)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"artist_override": "Personal Artist"}).status_code, 200)
        self.assertEqual(self.client.get("/api/library").json()["songs"][track_id]["artist"], "Personal Artist")
        state = main.database.load_state(main._database_path())
        self.assertEqual(state["catalog"]["songs"][track_id]["artist"], "")
        self.assertEqual(state["user_track_states"][main.DEFAULT_USER_ID][track_id]["artist_override"], "Personal Artist")

    def test_import_analysis_estimates_hash_reuse_quota_and_logical_bytes(self):
        existing_audio = wav_fixture(9)
        existing = self.client.post("/api/library/import", files={
            "files": ("Existing.wav", existing_audio, "audio/wav"),
        })
        self.assertEqual(existing.status_code, 200, existing.text)
        existing_hash = hashlib.sha256(existing_audio).hexdigest()
        new_audio = wav_fixture(10)
        new_hash = hashlib.sha256(new_audio).hexdigest()
        response = self.client.post("/api/library/import/analyze", json={"files": [
            {"id": "existing", "sha256": existing_hash, "bytes": len(existing_audio)},
            {"id": "repeat", "sha256": existing_hash, "bytes": len(existing_audio)},
            {"id": "new", "sha256": new_hash, "bytes": len(new_audio)},
        ]})
        self.assertEqual(response.status_code, 200, response.text)
        analysis = response.json()["analysis"]
        self.assertEqual(analysis["file_count"], 3)
        self.assertEqual(analysis["unique_content_count"], 2)
        self.assertEqual(analysis["reused_blob_count"], 2)
        self.assertEqual(analysis["already_in_library_count"], 1)
        self.assertEqual(analysis["additional_unique_physical_bytes"], len(new_audio))
        self.assertEqual(analysis["additional_logical_bytes"], len(new_audio))
        self.assertTrue(analysis["fits_account_quota"])
        self.assertTrue(analysis["fits_current_filesystem_space"])
        self.assertEqual([row["id"] for row in response.json()["files"]], ["existing", "repeat", "new"])

    def test_regular_import_analysis_does_not_expose_server_storage_details(self):
        created = self.client.post("/api/users", json={
            "username": "preflight-reader", "password": "reader-password-123", "role": "user",
        })
        self.assertEqual(created.status_code, 201, created.text)
        reader = AuthenticatedTestClient(main.app)
        self.assertEqual(reader.post("/auth/login", json={
            "username": "preflight-reader", "password": "reader-password-123",
        }).status_code, 200)
        audio = wav_fixture(11)
        response = reader.post("/api/library/import/analyze", json={"files": [{
            "id": "own-file", "sha256": hashlib.sha256(audio).hexdigest(), "bytes": len(audio),
        }]})
        self.assertEqual(response.status_code, 200, response.text)
        analysis = response.json()["analysis"]
        self.assertTrue(analysis["account_unlimited"])
        self.assertNotIn("global_remaining_bytes", analysis)
        self.assertNotIn("filesystem_free_bytes", analysis)
        self.assertEqual(len(response.json()["files"]), 1)


if __name__ == "__main__":
    unittest.main()
