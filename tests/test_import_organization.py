import io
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
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"album_override": 42}).status_code, 400)
        self.assertEqual(self.client.patch(f"/api/songs/{track_id}", json={"album_override": "a" * 201}).status_code, 400)


if __name__ == "__main__":
    unittest.main()
