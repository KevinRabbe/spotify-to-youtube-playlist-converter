import os
import sqlite3
import tempfile
import unittest
from contextlib import closing

import database


class DatabaseMigrationTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.db_path = os.path.join(self.temp.name, "music.sqlite3")
        self.media_root = os.path.join(self.temp.name, "songs")
        os.makedirs(self.media_root)

    def tearDown(self):
        self.temp.cleanup()

    def test_versioned_migrations_are_idempotent(self):
        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        with closing(sqlite3.connect(self.db_path)) as conn:
            self.assertEqual(conn.execute("PRAGMA user_version").fetchone()[0], database.SCHEMA_VERSION)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM schema_migrations").fetchone()[0], database.SCHEMA_VERSION)

    def test_v6_smart_playlists_migrate_without_losing_rules(self):
        with closing(sqlite3.connect(self.db_path)) as conn:
            conn.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL)")
            for version in range(1, 7):
                for statement in database.MIGRATIONS[version]:
                    conn.executescript(statement)
                conn.execute("INSERT INTO schema_migrations(version, applied_at) VALUES (?, 'test')", (version,))
                conn.execute(f"PRAGMA user_version = {version}")
            conn.execute("INSERT INTO users(id, username, role, created_at) VALUES ('u1', 'owner', 'admin', 'test')")
            rules = '{"logic":"and","rules":[]}'
            conn.execute("INSERT INTO smart_playlists(user_id, id, name, rules_json) VALUES ('u1', 'sp1', 'Saved', ?)", (rules,))
            conn.commit()

        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        with closing(sqlite3.connect(self.db_path)) as conn:
            row = conn.execute("SELECT name, rules_json, pinned FROM smart_playlists WHERE user_id='u1' AND id='sp1'").fetchone()
            self.assertEqual(row, ("Saved", rules, 0))
            columns = {row[1] for row in conn.execute("PRAGMA table_info(user_track_state)")}
            self.assertIn("original_filename", columns)
            self.assertIn("album_override", columns)
            self.assertIn("artist_override", columns)

    def test_v7_original_filename_migration_preserves_existing_track_state(self):
        with closing(sqlite3.connect(self.db_path)) as conn:
            conn.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL)")
            for version in range(1, 8):
                for statement in database.MIGRATIONS[version]:
                    conn.executescript(statement)
                conn.execute("INSERT INTO schema_migrations(version, applied_at) VALUES (?, 'test')", (version,))
                conn.execute(f"PRAGMA user_version = {version}")
            conn.execute("INSERT INTO users(id, username, role, created_at) VALUES ('u1', 'owner', 'admin', 'test')")
            conn.execute("INSERT INTO tracks(id, title, modified_at) VALUES ('t1', 'Track', 'test')")
            conn.execute("INSERT INTO track_source_ids(source, source_id, track_id) VALUES ('legacy', 'source-1', 't1')")
            conn.execute("INSERT INTO user_track_state(user_id, track_id, favorite, play_count) VALUES ('u1', 't1', 1, 4)")
            conn.commit()

        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        with closing(sqlite3.connect(self.db_path)) as conn:
            self.assertEqual(conn.execute("SELECT favorite, play_count, original_filename FROM user_track_state WHERE user_id='u1' AND track_id='t1'").fetchone(), (1, 4, ""))
            self.assertIsNone(conn.execute("SELECT album_override FROM user_track_state WHERE user_id='u1' AND track_id='t1'").fetchone()[0])
            self.assertIsNone(conn.execute("SELECT artist_override FROM user_track_state WHERE user_id='u1' AND track_id='t1'").fetchone()[0])

    def test_v8_storage_migration_preserves_existing_media_without_inventing_attribution(self):
        with closing(sqlite3.connect(self.db_path)) as conn:
            conn.execute("CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL)")
            for version in range(1, 9):
                for statement in database.MIGRATIONS[version]:
                    conn.executescript(statement)
                conn.execute("INSERT INTO schema_migrations(version, applied_at) VALUES (?, 'test')", (version,))
                conn.execute(f"PRAGMA user_version = {version}")
            conn.execute("INSERT INTO users(id, username, role, created_at) VALUES ('u1', 'owner', 'admin', 'test')")
            conn.execute("INSERT INTO media_files(id,sha256,byte_size,storage_key,created_at) VALUES ('m1',? ,123,'legacy.mp3','test')", ("a" * 64,))
            conn.commit()

        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        self.assertEqual(database.initialize(self.db_path), database.SCHEMA_VERSION)
        with closing(sqlite3.connect(self.db_path)) as conn:
            row = conn.execute("SELECT sha256,byte_size,storage_key,contributed_by_user_id FROM media_files WHERE id='m1'").fetchone()
            self.assertEqual(row, ("a" * 64, 123, "legacy.mp3", None))
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM server_settings").fetchone()[0], 0)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM storage_import_reservations").fetchone()[0], 0)

    def test_legacy_import_preserves_stats_and_shares_identical_media(self):
        for name in ("one.m4a", "two.m4a"):
            with open(os.path.join(self.media_root, name), "wb") as f:
                f.write(b"same audio bytes")
        state = {
            "version": 2,
            "catalog": {"songs": {
                "old-id-1": {"title": "First", "filename": "one.m4a", "favorite": True, "play_count": 4, "last_played_at": "2026-01-02T03:04:05"},
                "old-id-2": {"title": "Second", "filename": "two.m4a", "favorite": False, "play_count": 2},
            }},
            "users": {"u_default": {
                "playlists": {"imported-list": {"name": "Saved", "source": "legacy", "video_ids": ["old-id-1", "old-id-2"]}},
                "local_playlists": {},
            }},
        }

        self.assertTrue(database.import_json_once(self.db_path, state, self.media_root, "u_default"))
        self.assertFalse(database.import_json_once(self.db_path, {"version": 2}, self.media_root, "u_default"))
        loaded = database.load_state(self.db_path)
        self.assertEqual(loaded, state)
        self.assertTrue(os.path.exists(os.path.join(self.media_root, "one.m4a")))
        self.assertFalse(os.path.exists(os.path.join(self.media_root, "two.m4a")))
        self.assertEqual(loaded["catalog"]["songs"]["old-id-2"]["filename"], "one.m4a")

        with closing(sqlite3.connect(self.db_path)) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM users").fetchone()[0], 1)
            self.assertEqual(conn.execute("SELECT role FROM users WHERE id='u_default'").fetchone()[0], "admin")
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM tracks").fetchone()[0], 2)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM media_files").fetchone()[0], 1)
            self.assertEqual(conn.execute("SELECT play_count FROM user_track_state WHERE track_id=(SELECT track_id FROM track_source_ids WHERE source_id='old-id-1')").fetchone()[0], 4)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM playlist_tracks").fetchone()[0], 2)
            original_track_ids = conn.execute("SELECT source_id, track_id FROM track_source_ids ORDER BY source_id").fetchall()

        database.save_state(self.db_path, state, self.media_root, "u_default")
        with closing(sqlite3.connect(self.db_path)) as conn:
            track_ids = conn.execute("SELECT track_id FROM track_source_ids ORDER BY source_id").fetchall()
        self.assertEqual(track_ids, [(row[1],) for row in original_track_ids])
        self.assertTrue(database.record_listening_event(self.db_path, "u_default", "old-id-1", "2026-03-04T05:06:07", 1500))
        database.save_state(self.db_path, state, self.media_root, "u_default")
        with closing(sqlite3.connect(self.db_path)) as conn:
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM listening_events").fetchone()[0], 1)
            self.assertEqual(conn.execute("SELECT COUNT(*) FROM sync_changes WHERE entity_type='listening_event'").fetchone()[0], 1)
            self.assertGreaterEqual(conn.execute("SELECT COUNT(*) FROM sync_changes").fetchone()[0], 2)


if __name__ == "__main__":
    unittest.main()
