import json
import os
import tempfile
import unittest

from test_support import AuthenticatedTestClient

import main


class SharedPlaylistAccessTests(unittest.TestCase):
    def setUp(self):
        self.old_library = main.LIBRARY_PATH
        self.old_songs = main.SONGS_DIR
        self.temp = tempfile.TemporaryDirectory()
        main.LIBRARY_PATH = os.path.join(self.temp.name, "library.json")
        main.SONGS_DIR = os.path.join(self.temp.name, "songs")
        os.makedirs(main.SONGS_DIR)
        for track_id in ("track001", "track002"):
            with open(os.path.join(main.SONGS_DIR, track_id + ".mp3"), "wb") as stream:
                stream.write((track_id + " audio").encode())
        with open(main.LIBRARY_PATH, "w", encoding="utf-8") as stream:
            json.dump({"songs": {
                "track001": {"title": "First track", "artist": "Aster", "filename": "track001.mp3", "play_count": 9, "favorite": True},
                "track002": {"title": "Second track", "artist": "Birch", "filename": "track002.mp3", "play_count": 0},
            }, "playlists": {"old-private": {"name": "Old private", "video_ids": ["track001"]}}, "local_playlists": {}}, stream)
        self.owner = AuthenticatedTestClient(main.app)
        response = self.owner.get("/api/library")
        self.assertEqual(response.status_code, 200, response.text)
        self.guest_id = self.owner.post("/api/users", json={"username": "listener", "password": "listener-password-123", "role": "user"}).json()["user"]["id"]
        self.restricted_id = self.owner.post("/api/users", json={"username": "restricted", "password": "restricted-password-123", "role": "user"}).json()["user"]["id"]
        self.guest = AuthenticatedTestClient(main.app)
        self.restricted = AuthenticatedTestClient(main.app)
        self.assertEqual(self.guest.post("/auth/login", json={"username": "listener", "password": "listener-password-123"}).status_code, 200)
        self.assertEqual(self.restricted.post("/auth/login", json={"username": "restricted", "password": "restricted-password-123"}).status_code, 200)

    def tearDown(self):
        main.LIBRARY_PATH = self.old_library
        main.SONGS_DIR = self.old_songs
        self.temp.cleanup()

    def test_existing_playlists_remain_private_and_new_manual_defaults_shared(self):
        old = next(row for row in self.owner.get("/api/playlists").json() if row["id"] == "old-private")
        self.assertEqual(old["visibility"], "private")
        self.assertNotIn("old-private", [row["id"] for row in self.guest.get("/api/playlists").json()])
        self.assertEqual(self.guest.get("/api/playlist/imported/old-private").status_code, 404)

        created = self.owner.post("/api/local-playlists", json={"name": "Road mix"})
        self.assertEqual(created.status_code, 200, created.text)
        playlist_id = created.json()["id"]
        self.assertEqual(self.owner.post(f"/api/local-playlists/{playlist_id}/tracks", json={"video_ids": ["track001", "track002"]}).status_code, 200)
        listing = next(row for row in self.owner.get("/api/playlists").json() if row["id"] == playlist_id)
        self.assertEqual(listing["visibility"], "shared")

        self.assertNotIn(playlist_id, [row["id"] for row in self.guest.get("/api/playlists").json()])
        self.assertEqual(self.guest.get(f"/api/playlist/local/{playlist_id}").status_code, 404)
        self.assertNotIn(playlist_id, [row["id"] for row in self.restricted.get("/api/playlists").json()])
        self.assertEqual(self.restricted.get(f"/api/playlist/local/{playlist_id}").status_code, 404)
        self.assertEqual(self.restricted.get("/library/song/track001").status_code, 404)

        # A playlist's visibility never grants track access; an existing collection grant does.
        self.assertEqual(self.owner.post(f"/api/collections/private:u_default/members", json={"user_id": self.guest_id}).status_code, 200)
        guest_listing = next(row for row in self.guest.get("/api/playlists").json() if row["id"] == playlist_id)
        self.assertEqual(guest_listing["count"], 2)
        details = self.guest.get(f"/api/playlist/local/{playlist_id}").json()
        self.assertEqual([row["video_id"] for row in details["tracks"]], ["track001", "track002"])
        self.assertEqual(details["owner_user_id"], main.DEFAULT_USER_ID)
        self.assertTrue(details["read_only"])

    def test_listener_cannot_edit_or_write_shared_playlist_and_pin_is_personal(self):
        created = self.owner.post("/api/local-playlists", json={"name": "No edits"})
        playlist_id = created.json()["id"]
        self.owner.post(f"/api/local-playlists/{playlist_id}/tracks", json={"video_ids": ["track001"]})
        self.owner.post("/api/collections/private:u_default/members", json={"user_id": self.guest_id})
        self.assertEqual(self.guest.patch(f"/api/playlists/local/{playlist_id}", json={"name": "Changed"}).status_code, 404)
        self.assertEqual(self.guest.patch(f"/api/playlists/local/{playlist_id}", json={"visibility": "private"}).status_code, 404)
        self.assertEqual(self.guest.post(f"/api/local-playlists/{playlist_id}/tracks", json={"video_ids": ["track002"]}).status_code, 404)
        self.assertEqual(self.guest.post(f"/api/playlists/local/{playlist_id}/remove-tracks", json={"video_ids": ["track001"]}).status_code, 404)
        self.assertEqual(self.guest.post(f"/api/local-playlists/{playlist_id}/reorder", json={"video_ids": ["track001"]}).status_code, 404)
        self.assertEqual(self.guest.delete(f"/api/playlists/local/{playlist_id}").status_code, 404)
        self.assertEqual(self.guest.patch(f"/api/playlists/local/{playlist_id}", json={"pinned": True}).status_code, 200)
        self.assertTrue(next(row for row in self.guest.get("/api/playlists").json() if row["id"] == playlist_id)["pinned"])
        self.assertFalse(next(row for row in self.owner.get("/api/playlists").json() if row["id"] == playlist_id)["pinned"])

    def test_shared_smart_playlist_uses_owner_rules_and_filters_listener_metadata(self):
        self.owner.post("/api/collections/private:u_default/members", json={"user_id": self.guest_id})
        created = self.owner.post("/api/smart-playlists", json={"name": "Owner history", "rules": {"logic": "and", "rules": [{"field": "play_count", "operator": "gt", "value": 3}]}})
        self.assertEqual(created.status_code, 201, created.text)
        playlist_id = created.json()["id"]
        guest_list = next(row for row in self.guest.get("/api/smart-playlists").json() if row["id"] == playlist_id)
        self.assertEqual(guest_list["count"], 1)
        self.assertNotIn("rules", guest_list)
        tracks = self.guest.get(f"/api/smart-playlists/{playlist_id}/tracks").json()
        self.assertEqual([row["video_id"] for row in tracks], ["track001"])
        self.assertNotIn("play_count", tracks[0])
        self.assertNotIn("favorite", tracks[0])
        self.assertEqual(self.guest.patch(f"/api/smart-playlists/{playlist_id}", json={"rules": {"logic": "and", "rules": []}}).status_code, 404)
        self.assertEqual(self.guest.patch(f"/api/smart-playlists/{playlist_id}", json={"pinned": True}).status_code, 200)


if __name__ == "__main__":
    unittest.main()
