"""SQLite persistence and import of the previous JSON library format."""

from __future__ import annotations

import hashlib
import json
import os
import sqlite3
import time
import uuid
from contextlib import contextmanager
from pathlib import Path
from typing import Any


SCHEMA_VERSION = 11


MIGRATIONS = {
    1: (
        """
        CREATE TABLE IF NOT EXISTS users (
            id TEXT PRIMARY KEY,
            username TEXT NOT NULL UNIQUE,
            password_hash TEXT,
            role TEXT NOT NULL CHECK (role IN ('admin', 'user')),
            active INTEGER NOT NULL DEFAULT 1,
            created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS collections (
            id TEXT PRIMARY KEY,
            owner_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            name TEXT NOT NULL,
            visibility TEXT NOT NULL CHECK (visibility IN ('private', 'shared')),
            created_at TEXT NOT NULL,
            UNIQUE(owner_user_id, name)
        );
        CREATE TABLE IF NOT EXISTS media_files (
            id TEXT PRIMARY KEY,
            sha256 TEXT NOT NULL UNIQUE,
            byte_size INTEGER NOT NULL,
            storage_key TEXT NOT NULL,
            mtime_ns INTEGER NOT NULL DEFAULT 0,
            created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS tracks (
            id TEXT PRIMARY KEY,
            media_file_id TEXT REFERENCES media_files(id),
            title TEXT NOT NULL,
            artist TEXT NOT NULL DEFAULT '',
            album TEXT NOT NULL DEFAULT '',
            duration_seconds INTEGER NOT NULL DEFAULT 0,
            added_at TEXT NOT NULL DEFAULT '',
            modified_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS track_source_ids (
            source TEXT NOT NULL,
            source_id TEXT NOT NULL,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            PRIMARY KEY(source, source_id)
        );
        CREATE TABLE IF NOT EXISTS library_items (
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            collection_id TEXT NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            added_at TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(user_id, collection_id, track_id)
        );
        CREATE TABLE IF NOT EXISTS user_track_state (
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            favorite INTEGER NOT NULL DEFAULT 0,
            title_override TEXT,
            play_count INTEGER NOT NULL DEFAULT 0,
            last_played_at TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(user_id, track_id)
        );
        CREATE TABLE IF NOT EXISTS playlists (
            id TEXT PRIMARY KEY,
            legacy_id TEXT NOT NULL,
            owner_user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            collection_id TEXT NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
            name TEXT NOT NULL,
            kind TEXT NOT NULL CHECK (kind IN ('imported', 'manual')),
            source TEXT NOT NULL DEFAULT '',
            visibility TEXT NOT NULL CHECK (visibility IN ('private', 'shared')),
            pinned INTEGER NOT NULL DEFAULT 0,
            created_at TEXT NOT NULL DEFAULT '',
            updated_at TEXT NOT NULL DEFAULT '',
            UNIQUE(owner_user_id, kind, legacy_id)
        );
        CREATE TABLE IF NOT EXISTS playlist_tracks (
            playlist_id TEXT NOT NULL REFERENCES playlists(id) ON DELETE CASCADE,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            position INTEGER NOT NULL,
            PRIMARY KEY(playlist_id, position)
        );
        CREATE INDEX IF NOT EXISTS idx_playlist_tracks_track ON playlist_tracks(track_id);
        CREATE TABLE IF NOT EXISTS legacy_state (
            id INTEGER PRIMARY KEY CHECK(id = 1),
            schema_version INTEGER NOT NULL,
            state_json TEXT NOT NULL,
            updated_at TEXT NOT NULL
        );
        """,
    ),
    2: (
        """
        CREATE TABLE IF NOT EXISTS listening_events (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            event_type TEXT NOT NULL,
            listened_ms INTEGER NOT NULL DEFAULT 0,
            occurred_at TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_listening_user_time ON listening_events(user_id, occurred_at);
        CREATE TABLE IF NOT EXISTS devices (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            name TEXT NOT NULL,
            credential_hash TEXT,
            created_at TEXT NOT NULL,
            revoked_at TEXT
        );
        CREATE TABLE IF NOT EXISTS auth_sessions (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            device_id TEXT REFERENCES devices(id) ON DELETE SET NULL,
            token_hash TEXT NOT NULL UNIQUE,
            created_at TEXT NOT NULL,
            last_seen_at TEXT NOT NULL,
            revoked_at TEXT
        );
        CREATE TABLE IF NOT EXISTS playback_sessions (
            id TEXT PRIMARY KEY,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            device_id TEXT REFERENCES devices(id) ON DELETE CASCADE,
            state_json TEXT NOT NULL,
            updated_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS sync_changes (
            sequence INTEGER PRIMARY KEY AUTOINCREMENT,
            entity_type TEXT NOT NULL,
            entity_id TEXT NOT NULL,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            operation TEXT NOT NULL,
            changed_at TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_sync_user_sequence ON sync_changes(user_id, sequence);
        """,
    ),
    3: (
        """
        CREATE TABLE IF NOT EXISTS collection_members (
            collection_id TEXT NOT NULL REFERENCES collections(id) ON DELETE CASCADE,
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            can_read INTEGER NOT NULL DEFAULT 1,
            can_manage INTEGER NOT NULL DEFAULT 0,
            created_at TEXT NOT NULL,
            PRIMARY KEY(collection_id, user_id)
        );
        CREATE INDEX IF NOT EXISTS idx_collection_members_user ON collection_members(user_id);
        """,
    ),
    4: (
        """
        CREATE TABLE IF NOT EXISTS track_artwork (
            track_id TEXT PRIMARY KEY REFERENCES tracks(id) ON DELETE CASCADE,
            sha256 TEXT NOT NULL,
            storage_key TEXT NOT NULL,
            mime_type TEXT NOT NULL
        );
        CREATE INDEX IF NOT EXISTS idx_track_artwork_hash ON track_artwork(sha256);
        """,
    ),
    5: (
        """
        CREATE TABLE IF NOT EXISTS user_track_tags (
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            track_id TEXT NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
            tag TEXT NOT NULL,
            PRIMARY KEY(user_id, track_id, tag)
        );
        CREATE INDEX IF NOT EXISTS idx_user_track_tags_tag ON user_track_tags(user_id, tag);
        CREATE TABLE IF NOT EXISTS smart_playlists (
            user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            id TEXT NOT NULL,
            name TEXT NOT NULL,
            rules_json TEXT NOT NULL,
            created_at TEXT NOT NULL DEFAULT '',
            updated_at TEXT NOT NULL DEFAULT '',
            PRIMARY KEY(user_id, id)
        );
        """,
    ),
    6: (
        """
        CREATE TABLE IF NOT EXISTS user_preferences (
            user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
            preferences_json TEXT NOT NULL DEFAULT '{}'
        );
        """,
    ),
    7: (
        "ALTER TABLE smart_playlists ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0;",
    ),
    8: (
        "ALTER TABLE user_track_state ADD COLUMN original_filename TEXT NOT NULL DEFAULT '';",
    ),
    9: (
        "ALTER TABLE media_files ADD COLUMN contributed_by_user_id TEXT REFERENCES users(id) ON DELETE SET NULL;",
        "CREATE TABLE IF NOT EXISTS server_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);",
        "CREATE TABLE IF NOT EXISTS user_storage_limits (user_id TEXT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, limit_bytes INTEGER CHECK(limit_bytes IS NULL OR limit_bytes >= 0));",
        "CREATE TABLE IF NOT EXISTS storage_import_reservations (sha256 TEXT PRIMARY KEY, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, byte_size INTEGER NOT NULL CHECK(byte_size > 0), created_at TEXT NOT NULL, owner_pid INTEGER NOT NULL DEFAULT 0);",
        "CREATE INDEX IF NOT EXISTS idx_storage_reservations_user ON storage_import_reservations(user_id);",
        "CREATE TABLE IF NOT EXISTS storage_import_locks (lock_name TEXT PRIMARY KEY, token TEXT NOT NULL, user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE, created_at TEXT NOT NULL, owner_pid INTEGER NOT NULL DEFAULT 0);",
    ),
    10: (
        "ALTER TABLE user_track_state ADD COLUMN album_override TEXT;",
    ),
    11: (
        "ALTER TABLE user_track_state ADD COLUMN artist_override TEXT;",
    ),
}


class StorageLimitExceeded(Exception):
    def __init__(self, limit: str, used_bytes: int, requested_bytes: int, limit_bytes: int):
        super().__init__(limit)
        self.limit = limit
        self.used_bytes = used_bytes
        self.requested_bytes = requested_bytes
        self.limit_bytes = limit_bytes


def _process_is_alive(pid: int) -> bool:
    if pid <= 0:
        return False
    if pid == os.getpid():
        return True
    if os.name == "nt":
        import ctypes
        from ctypes import wintypes

        kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
        kernel32.OpenProcess.argtypes = (wintypes.DWORD, wintypes.BOOL, wintypes.DWORD)
        kernel32.OpenProcess.restype = wintypes.HANDLE
        kernel32.GetExitCodeProcess.argtypes = (wintypes.HANDLE, ctypes.POINTER(wintypes.DWORD))
        kernel32.GetExitCodeProcess.restype = wintypes.BOOL
        kernel32.CloseHandle.argtypes = (wintypes.HANDLE,)
        handle = kernel32.OpenProcess(0x1000, False, pid)  # PROCESS_QUERY_LIMITED_INFORMATION
        if not handle:
            return ctypes.get_last_error() == 5  # Access denied means the process exists but is not queryable.
        try:
            exit_code = wintypes.DWORD()
            return bool(kernel32.GetExitCodeProcess(handle, ctypes.byref(exit_code))) and exit_code.value == 259  # STILL_ACTIVE
        finally:
            kernel32.CloseHandle(handle)
    try:
        os.kill(pid, 0)
    except PermissionError:
        return True
    except OSError:
        return False
    return True


def acquire_storage_import_lock(path: str | os.PathLike[str], user_id: str) -> str | None:
    initialize(path)
    token = uuid.uuid4().hex
    with connection(path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        lock = conn.execute("SELECT owner_pid,created_at FROM storage_import_locks WHERE lock_name='imports'").fetchone()
        if lock and (int(lock["owner_pid"]) <= 0 or not _process_is_alive(int(lock["owner_pid"]))):
            conn.execute("DELETE FROM storage_import_locks WHERE lock_name='imports'")
        try:
            conn.execute("INSERT INTO storage_import_locks(lock_name,token,user_id,created_at,owner_pid) VALUES ('imports',?,?,?,?)",
                         (token, user_id, str(time.time()), os.getpid()))
        except sqlite3.IntegrityError:
            return None
    return token


def release_storage_import_lock(path: str | os.PathLike[str], token: str) -> None:
    initialize(path)
    with connection(path) as conn:
        conn.execute("DELETE FROM storage_import_locks WHERE lock_name='imports' AND token=?", (token,))


def connect(path: str | os.PathLike[str]) -> sqlite3.Connection:
    db_path = Path(path)
    db_path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(str(db_path), timeout=15)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    conn.execute("PRAGMA busy_timeout = 15000")
    return conn


@contextmanager
def connection(path: str | os.PathLike[str]):
    conn = connect(path)
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def initialize(path: str | os.PathLike[str]) -> int:
    with connection(path) as conn:
        conn.execute("PRAGMA journal_mode = WAL")
        conn.execute(
            "CREATE TABLE IF NOT EXISTS schema_migrations "
            "(version INTEGER PRIMARY KEY, applied_at TEXT NOT NULL)"
        )
        version = int(conn.execute("PRAGMA user_version").fetchone()[0])
        for target in range(version + 1, SCHEMA_VERSION + 1):
            for statement in MIGRATIONS[target]:
                conn.executescript(statement)
            applied_at = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
            conn.execute("INSERT INTO schema_migrations(version, applied_at) VALUES (?, ?)", (target, applied_at))
            conn.execute(f"PRAGMA user_version = {target}")
        return SCHEMA_VERSION


def _file_hash(path: Path) -> tuple[str, int, int]:
    stat = path.stat()
    hasher = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            hasher.update(chunk)
    return hasher.hexdigest(), stat.st_size, stat.st_mtime_ns


def load_state(path: str | os.PathLike[str]) -> dict[str, Any] | None:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute("SELECT state_json FROM legacy_state WHERE id = 1").fetchone()
    if row is None:
        return None
    state = json.loads(row["state_json"])
    return state if isinstance(state, dict) else None


def get_media_by_sha256(path: str | os.PathLike[str], digest: str) -> dict[str, Any] | None:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute("SELECT id, sha256, byte_size, storage_key FROM media_files WHERE sha256=?", (digest,)).fetchone()
    return dict(row) if row else None


def reserve_media_import(path: str | os.PathLike[str], user_id: str, digest: str, byte_size: int) -> str:
    """Atomically reserve quota for one new SHA-256 blob; returns stored, wait, or reserved."""
    initialize(path)
    with connection(path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        stale = conn.execute("SELECT sha256,owner_pid,created_at FROM storage_import_reservations").fetchall()
        for row in stale:
            if int(row["owner_pid"]) <= 0 or not _process_is_alive(int(row["owner_pid"])):
                conn.execute("DELETE FROM storage_import_reservations WHERE sha256=?", (row["sha256"],))
        if conn.execute("SELECT 1 FROM media_files WHERE sha256=?", (digest,)).fetchone():
            return "stored"
        if conn.execute("SELECT 1 FROM storage_import_reservations WHERE sha256=?", (digest,)).fetchone():
            return "wait"

        global_row = conn.execute("SELECT value FROM server_settings WHERE key='global_storage_limit_bytes'").fetchone()
        global_limit = int(global_row["value"]) if global_row else None
        global_used = int(conn.execute("SELECT COALESCE(SUM(byte_size),0) FROM media_files").fetchone()[0])
        global_reserved = int(conn.execute("SELECT COALESCE(SUM(byte_size),0) FROM storage_import_reservations").fetchone()[0])
        if global_limit is not None and global_used + global_reserved + byte_size > global_limit:
            raise StorageLimitExceeded("global_storage_limit_exceeded", global_used + global_reserved, byte_size, global_limit)

        account_row = conn.execute("SELECT limit_bytes FROM user_storage_limits WHERE user_id=?", (user_id,)).fetchone()
        account_limit = int(account_row["limit_bytes"]) if account_row and account_row["limit_bytes"] is not None else None
        account_used = int(conn.execute(
            "SELECT COALESCE(SUM(byte_size),0) FROM media_files WHERE contributed_by_user_id=?", (user_id,)
        ).fetchone()[0])
        account_reserved = int(conn.execute(
            "SELECT COALESCE(SUM(byte_size),0) FROM storage_import_reservations WHERE user_id=?", (user_id,)
        ).fetchone()[0])
        if account_limit is not None and account_used + account_reserved + byte_size > account_limit:
            raise StorageLimitExceeded("account_storage_limit_exceeded", account_used + account_reserved, byte_size, account_limit)

        conn.execute(
            "INSERT INTO storage_import_reservations(sha256,user_id,byte_size,created_at,owner_pid) VALUES (?,?,?,?,?)",
            (digest, user_id, int(byte_size), str(time.time()), os.getpid()),
        )
    return "reserved"


def release_storage_reservations(path: str | os.PathLike[str], digests: set[str] | list[str] | tuple[str, ...]) -> None:
    if not digests:
        return
    initialize(path)
    with connection(path) as conn:
        conn.executemany("DELETE FROM storage_import_reservations WHERE sha256=?", [(str(digest),) for digest in digests])


def update_storage_limits(
    path: str | os.PathLike[str], global_limit_bytes: int | None, account_limits: dict[str, int | None] | None = None
) -> None:
    initialize(path)
    with connection(path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        if global_limit_bytes is None:
            conn.execute("DELETE FROM server_settings WHERE key='global_storage_limit_bytes'")
        else:
            conn.execute(
                "INSERT INTO server_settings(key,value) VALUES ('global_storage_limit_bytes',?) "
                "ON CONFLICT(key) DO UPDATE SET value=excluded.value", (str(int(global_limit_bytes)),)
            )
        for user_id, limit_bytes in (account_limits or {}).items():
            if not conn.execute("SELECT 1 FROM users WHERE id=?", (str(user_id),)).fetchone():
                raise ValueError("unknown_account")
            conn.execute(
                "INSERT INTO user_storage_limits(user_id,limit_bytes) VALUES (?,?) "
                "ON CONFLICT(user_id) DO UPDATE SET limit_bytes=excluded.limit_bytes",
                (str(user_id), None if limit_bytes is None else int(limit_bytes)),
            )


def storage_snapshot(
    path: str | os.PathLike[str], media_root: str | os.PathLike[str], requester_id: str, is_admin: bool
) -> dict[str, Any]:
    """Return clearly separated managed-blob, logical-library, quota and filesystem metrics."""
    initialize(path)
    import shutil

    disk = shutil.disk_usage(str(media_root))
    with connection(path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        stale = conn.execute("SELECT sha256,owner_pid,created_at FROM storage_import_reservations").fetchall()
        for row in stale:
            if int(row["owner_pid"]) <= 0 or not _process_is_alive(int(row["owner_pid"])):
                conn.execute("DELETE FROM storage_import_reservations WHERE sha256=?", (row["sha256"],))
        lock = conn.execute("SELECT owner_pid,created_at FROM storage_import_locks WHERE lock_name='imports'").fetchone()
        if lock and (int(lock["owner_pid"]) <= 0 or not _process_is_alive(int(lock["owner_pid"]))):
            conn.execute("DELETE FROM storage_import_locks WHERE lock_name='imports'")
        managed = int(conn.execute("SELECT COALESCE(SUM(byte_size),0) FROM media_files").fetchone()[0])
        reserved = int(conn.execute("SELECT COALESCE(SUM(byte_size),0) FROM storage_import_reservations").fetchone()[0])
        global_row = conn.execute("SELECT value FROM server_settings WHERE key='global_storage_limit_bytes'").fetchone()
        global_limit = int(global_row["value"]) if global_row else None
        logical = int(conn.execute(
            "SELECT COALESCE(SUM(size_bytes),0) FROM ("
            "SELECT library_items.user_id, media_files.id, MAX(media_files.byte_size) AS size_bytes "
            "FROM library_items JOIN tracks ON tracks.id=library_items.track_id "
            "JOIN media_files ON media_files.id=tracks.media_file_id "
            "GROUP BY library_items.user_id, media_files.id)"
        ).fetchone()[0])
        unattributed = conn.execute(
            "SELECT COUNT(*) AS file_count, COALESCE(SUM(byte_size),0) AS bytes FROM media_files WHERE contributed_by_user_id IS NULL"
        ).fetchone()
        accounts = conn.execute(
            "SELECT users.id,users.username,users.role,"
            "COALESCE(SUM(media_files.byte_size),0) AS attributed_bytes, user_storage_limits.limit_bytes,"
            "COALESCE((SELECT SUM(byte_size) FROM storage_import_reservations WHERE user_id=users.id),0) AS reserved_bytes "
            "FROM users LEFT JOIN media_files ON media_files.contributed_by_user_id=users.id "
            "LEFT JOIN user_storage_limits ON user_storage_limits.user_id=users.id "
            "GROUP BY users.id ORDER BY users.username COLLATE NOCASE"
        ).fetchall()
        account = next((row for row in accounts if row["id"] == requester_id), None)
        own_used = int(account["attributed_bytes"] + account["reserved_bytes"]) if account else 0
        own_limit = int(account["limit_bytes"]) if account and account["limit_bytes"] is not None else None
        response: dict[str, Any] = {
            "account": {
                "user_id": requester_id,
                "attributed_bytes": own_used,
                "limit_bytes": own_limit,
                "remaining_bytes": None if own_limit is None else max(0, own_limit - own_used),
                "unlimited": own_limit is None,
            }
        }
        if is_admin:
            response["server"] = {
                "managed_music_bytes": managed,
                "logical_library_bytes": logical,
                "deduplication_saved_bytes": max(0, logical - managed),
                "global_limit_bytes": global_limit,
                "global_remaining_bytes": None if global_limit is None else max(0, global_limit - managed - reserved),
                "reserved_import_bytes": reserved,
                "filesystem_total_bytes": int(disk.total),
                "filesystem_free_bytes": int(disk.free),
                "unattributed_file_count": int(unattributed["file_count"]),
                "unattributed_bytes": int(unattributed["bytes"]),
            }
            response["accounts"] = [
                {
                    "user_id": row["id"], "username": row["username"], "role": row["role"],
                    "attributed_bytes": int(row["attributed_bytes"] + row["reserved_bytes"]),
                    "limit_bytes": int(row["limit_bytes"]) if row["limit_bytes"] is not None else None,
                    "remaining_bytes": None if row["limit_bytes"] is None else max(0, int(row["limit_bytes"]) - int(row["attributed_bytes"]) - int(row["reserved_bytes"])),
                    "unlimited": row["limit_bytes"] is None,
                }
                for row in accounts
            ]
        return response


def user_track_original_filenames(path: str | os.PathLike[str], user_id: str) -> dict[str, str]:
    """Return original import names for one user's library, keyed by legacy track ID."""
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT source_ids.source_id, user_track_state.original_filename "
            "FROM user_track_state JOIN track_source_ids AS source_ids ON source_ids.track_id=user_track_state.track_id "
            "WHERE user_track_state.user_id=? AND source_ids.source='legacy' AND user_track_state.original_filename<>''",
            (user_id,),
        ).fetchall()
    return {str(row["source_id"]): str(row["original_filename"]) for row in rows}


def user_has_media_sha256(path: str | os.PathLike[str], user_id: str, digest: str) -> bool:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT 1 FROM library_items JOIN tracks ON tracks.id=library_items.track_id "
            "JOIN media_files ON media_files.id=tracks.media_file_id "
            "WHERE library_items.user_id=? AND media_files.sha256=? LIMIT 1",
            (user_id, digest),
        ).fetchone()
    return row is not None


def owned_media_source(path: str | os.PathLike[str], user_id: str, digest: str) -> str | None:
    """Find one existing source ID for identical media in the user's own collections."""
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT source_ids.source_id FROM library_items "
            "JOIN collections ON collections.id=library_items.collection_id "
            "JOIN tracks ON tracks.id=library_items.track_id "
            "JOIN media_files ON media_files.id=tracks.media_file_id "
            "JOIN track_source_ids AS source_ids ON source_ids.track_id=tracks.id "
            "WHERE collections.owner_user_id=? AND media_files.sha256=? AND source_ids.source='legacy' "
            "ORDER BY library_items.added_at, source_ids.source_id LIMIT 1",
            (user_id, digest),
        ).fetchone()
    return str(row["source_id"]) if row else None


def save_state(
    path: str | os.PathLike[str],
    state: dict[str, Any],
    media_root: str | os.PathLike[str],
    default_user_id: str,
    changed_by: str | None = None,
    contributed_media_hashes: set[str] | None = None,
) -> None:
    """Persist the compatibility state and its normalized SQLite projection atomically."""
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    media_root_path = Path(media_root)
    canonical_users = state.get("users") if isinstance(state.get("users"), dict) else {}
    users = dict(canonical_users)
    users.setdefault(default_user_id, {})
    state["users"] = users
    catalog = state.get("catalog") if isinstance(state.get("catalog"), dict) else {}
    songs = catalog.get("songs") if isinstance(catalog.get("songs"), dict) else {}
    user_libraries = state.get("user_libraries") if isinstance(state.get("user_libraries"), dict) else {}
    user_libraries = dict(user_libraries)
    user_libraries.setdefault(default_user_id, list(songs))
    state["user_libraries"] = user_libraries
    user_states = state.get("user_track_states") if isinstance(state.get("user_track_states"), dict) else {}
    user_states = dict(user_states)
    collection_memberships = state.get("user_collection_memberships") if isinstance(state.get("user_collection_memberships"), dict) else {}
    if default_user_id not in user_states:
        user_states[default_user_id] = {
            str(source_id): {
                "favorite": bool((song or {}).get("favorite")),
                "title_override": (song or {}).get("title_override"),
                "album_override": (song or {}).get("album_override"),
                "artist_override": (song or {}).get("artist_override"),
                "play_count": int((song or {}).get("play_count") or 0),
                "last_played_at": str((song or {}).get("last_played_at") or ""),
                "original_filename": str((song or {}).get("original_filename") or ""),
            }
            for source_id, song in songs.items() if isinstance(song, dict)
        }
    for user_id in users:
        user_states.setdefault(str(user_id), {})
        user_libraries.setdefault(str(user_id), list(songs) if str(user_id) == default_user_id else [])
    state["user_track_states"] = user_states
    state["user_collection_memberships"] = collection_memberships
    state_json = json.dumps(state, ensure_ascii=False, separators=(",", ":"))
    duplicate_files: list[Path] = []
    with connection(path) as conn:
        # Preserve stable ids and avoid rehashing unchanged files on ordinary writes.
        prior_tracks = {
            row["source_id"]: (row["track_id"], row["media_file_id"])
            for row in conn.execute(
                "SELECT source_ids.source_id, source_ids.track_id, tracks.media_file_id "
                "FROM track_source_ids AS source_ids JOIN tracks ON tracks.id = source_ids.track_id "
                "WHERE source_ids.source = 'legacy'"
            )
        }
        prior_media = {
            row["id"]: (row["sha256"], row["byte_size"], row["storage_key"], row["mtime_ns"])
            for row in conn.execute("SELECT id, sha256, byte_size, storage_key, mtime_ns FROM media_files")
        }
        conn.execute("BEGIN IMMEDIATE")
        conn.execute(
            "INSERT INTO legacy_state(id, schema_version, state_json, updated_at) VALUES (1, ?, ?, ?) "
            "ON CONFLICT(id) DO UPDATE SET schema_version=excluded.schema_version, "
            "state_json=excluded.state_json, updated_at=excluded.updated_at",
            (int(state.get("version") or 1), state_json, now),
        )

        for user_id, user in users.items():
            user = user if isinstance(user, dict) else {}
            conn.execute(
                "INSERT INTO users(id, username, password_hash, role, active, created_at) "
                "VALUES (?, ?, NULL, ?, 1, ?) ON CONFLICT(id) DO UPDATE SET role=excluded.role",
                (str(user_id), str(user.get("username") or ("owner" if user_id == default_user_id else user_id)),
                 "admin" if user_id == default_user_id else str(user.get("role") or "user"), now),
            )

        # Refresh user-facing references while retaining stable track rows,
        # content records, listening events and sessions.
        conn.execute("DELETE FROM playlists")
        conn.execute("DELETE FROM library_items")
        conn.execute("DELETE FROM user_track_state")
        conn.execute("DELETE FROM track_artwork")
        conn.execute("DELETE FROM user_track_tags")
        conn.execute("DELETE FROM smart_playlists")
        conn.execute("DELETE FROM user_preferences")
        collection_ids: dict[str, str] = {}
        for user_id in users:
            collection_id = f"private:{user_id}"
            collection_ids[str(user_id)] = collection_id
            conn.execute(
                "INSERT INTO collections(id, owner_user_id, name, visibility, created_at) VALUES (?, ?, ?, 'private', ?) "
                "ON CONFLICT(id) DO UPDATE SET owner_user_id=excluded.owner_user_id, name=excluded.name, visibility='private'",
                (collection_id, str(user_id), "Personal library", now),
            )

        song_ids: dict[str, str] = {}
        media_ids_by_hash: dict[str, str] = {}
        storage_keys_by_hash: dict[str, str] = {}
        for source_id, raw_song in songs.items():
            song = raw_song if isinstance(raw_song, dict) else {}
            track_id, prior_media_id = prior_tracks.get(str(source_id), (uuid.uuid4().hex, None))
            media_file_id = None
            filename = str(song.get("filename") or "")
            candidate = (media_root_path / filename).resolve() if filename else None
            if candidate and candidate.is_file() and media_root_path.resolve() in candidate.parents:
                stat = candidate.stat()
                previous = prior_media.get(prior_media_id or "")
                if previous and previous[2] == filename and previous[1] == stat.st_size and previous[3] == stat.st_mtime_ns:
                    digest, size, mtime_ns = previous[0], previous[1], previous[3]
                else:
                    digest, size, mtime_ns = _file_hash(candidate)
                media_file_id = media_ids_by_hash.get(digest)
                if media_file_id is None:
                    media_file_id = digest
                    media_ids_by_hash[digest] = media_file_id
                    storage_keys_by_hash[digest] = filename
                    conn.execute(
                        "INSERT INTO media_files(id, sha256, byte_size, storage_key, mtime_ns, created_at, contributed_by_user_id) "
                        "VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET "
                        "byte_size=excluded.byte_size, storage_key=excluded.storage_key, mtime_ns=excluded.mtime_ns",
                        (media_file_id, digest, size, filename, mtime_ns, now,
                         changed_by if changed_by and digest in (contributed_media_hashes or set()) else None),
                    )
                else:
                    canonical_key = storage_keys_by_hash[digest]
                    if filename and filename != canonical_key:
                        duplicate_files.append(candidate)
                        song["filename"] = canonical_key
            song_ids[str(source_id)] = track_id
            conn.execute(
                "INSERT INTO tracks(id, media_file_id, title, artist, album, duration_seconds, added_at, modified_at) "
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO UPDATE SET "
                "media_file_id=excluded.media_file_id, title=excluded.title, artist=excluded.artist, "
                "album=excluded.album, duration_seconds=excluded.duration_seconds, added_at=excluded.added_at, "
                "modified_at=excluded.modified_at",
                (track_id, media_file_id, str(song.get("title") or source_id), str(song.get("artist") or ""),
                 str(song.get("album") or ""), int(song.get("duration_seconds") or 0), str(song.get("added_at") or ""), now),
            )
            conn.execute(
                "INSERT INTO track_source_ids(source, source_id, track_id) VALUES ('legacy', ?, ?) "
                "ON CONFLICT(source, source_id) DO UPDATE SET track_id=excluded.track_id",
                (str(source_id), track_id),
            )
            artwork_filename = str(song.get("artwork_filename") or "")
            artwork_mime = str(song.get("artwork_mime") or "")
            artwork_path = (media_root_path / artwork_filename).resolve() if artwork_filename else None
            if artwork_path and artwork_path.is_file() and media_root_path.resolve() in artwork_path.parents and artwork_mime.startswith("image/"):
                artwork_hash, _, _ = _file_hash(artwork_path)
                conn.execute(
                    "INSERT INTO track_artwork(track_id, sha256, storage_key, mime_type) VALUES (?, ?, ?, ?)",
                    (track_id, artwork_hash, artwork_filename, artwork_mime),
                )

        for user_id, raw_user in users.items():
            user = raw_user if isinstance(raw_user, dict) else {}
            uid = str(user_id)
            collection_id = collection_ids[uid]
            visible_source_ids = set(str(value) for value in (user_libraries.get(uid) or []))
            for source_id, track_id in song_ids.items():
                song = songs.get(source_id) if isinstance(songs.get(source_id), dict) else {}
                prefs = (user_states.get(uid) or {}).get(source_id) or {}
                if source_id in visible_source_ids:
                    requested_collections = (collection_memberships.get(uid) or {}).get(source_id)
                    if not isinstance(requested_collections, list) or not requested_collections:
                        requested_collections = [collection_id]
                    for target_collection_id in dict.fromkeys(str(value) for value in requested_collections):
                        owner = conn.execute("SELECT owner_user_id FROM collections WHERE id=?", (target_collection_id,)).fetchone()
                        if owner and str(owner["owner_user_id"]) == uid:
                            conn.execute(
                                "INSERT INTO library_items(user_id, collection_id, track_id, added_at) VALUES (?, ?, ?, ?)",
                                (uid, target_collection_id, track_id, str(song.get("added_at") or "")),
                            )
                if source_id in (user_states.get(uid) or {}):
                    conn.execute(
                        "INSERT INTO user_track_state(user_id, track_id, favorite, title_override, album_override, artist_override, play_count, last_played_at, original_filename) "
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        (uid, track_id, int(bool(prefs.get("favorite"))), prefs.get("title_override"), prefs.get("album_override"), prefs.get("artist_override"), int(prefs.get("play_count") or 0), str(prefs.get("last_played_at") or ""), str(prefs.get("original_filename") or "")),
                    )

            playlist_groups = (
                ("imported", user.get("playlists") or {}),
                ("manual", user.get("local_playlists") or {}),
            )
            for kind, group in playlist_groups:
                if not isinstance(group, dict):
                    continue
                for legacy_id, raw_playlist in group.items():
                    playlist = raw_playlist if isinstance(raw_playlist, dict) else {}
                    playlist_id = f"{kind}:{uid}:{legacy_id}"
                    source = str(playlist.get("source") or "") if kind == "imported" else ""
                    conn.execute(
                        "INSERT INTO playlists(id, legacy_id, owner_user_id, collection_id, name, kind, source, visibility, pinned, created_at, updated_at) "
                        "VALUES (?, ?, ?, ?, ?, ?, ?, 'private', ?, ?, ?)",
                        (playlist_id, str(legacy_id), uid, collection_id, str(playlist.get("name") or legacy_id), kind, source,
                         int(bool(playlist.get("pinned"))), str(playlist.get("created_at") or ""), str(playlist.get("updated_at") or "")),
                    )
                    for position, source_id in enumerate(playlist.get("video_ids") or []):
                        track_id = song_ids.get(str(source_id))
                        if track_id:
                            conn.execute(
                                "INSERT INTO playlist_tracks(playlist_id, track_id, position) VALUES (?, ?, ?)",
                                (playlist_id, track_id, position),
                            )

            track_tags = user.get("track_tags") if isinstance(user.get("track_tags"), dict) else {}
            for source_id, tags in track_tags.items():
                track_id = song_ids.get(str(source_id))
                if not track_id or not isinstance(tags, list):
                    continue
                for tag in dict.fromkeys(str(value).strip() for value in tags if isinstance(value, str) and value.strip()):
                    conn.execute(
                        "INSERT INTO user_track_tags(user_id, track_id, tag) VALUES (?, ?, ?)",
                        (uid, track_id, tag),
                    )

            smart_playlists = user.get("smart_playlists") if isinstance(user.get("smart_playlists"), dict) else {}
            for smart_id, raw_smart in smart_playlists.items():
                smart = raw_smart if isinstance(raw_smart, dict) else {}
                conn.execute(
                    "INSERT INTO smart_playlists(user_id, id, name, rules_json, created_at, updated_at, pinned) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    (uid, str(smart_id), str(smart.get("name") or smart_id),
                     json.dumps(smart.get("rules") or {"logic": "and", "rules": []}, ensure_ascii=False, separators=(",", ":")),
                     str(smart.get("created_at") or ""), str(smart.get("updated_at") or ""), int(bool(smart.get("pinned")))),
                )
            preferences = user.get("preferences") if isinstance(user.get("preferences"), dict) else {}
            conn.execute(
                "INSERT INTO user_preferences(user_id, preferences_json) VALUES (?, ?)",
                (uid, json.dumps(preferences, ensure_ascii=False, separators=(",", ":"))),
            )
        conn.execute(
            "INSERT INTO sync_changes(entity_type, entity_id, user_id, operation, changed_at) "
            "VALUES ('library_snapshot', ?, ?, 'updated', ?)",
            (str(changed_by or default_user_id), str(changed_by or default_user_id), now),
        )
        conn.execute(
            "UPDATE legacy_state SET state_json=? WHERE id=1",
            (json.dumps(state, ensure_ascii=False, separators=(",", ":")),),
        )

    # Only remove exact SHA-256 duplicates after the DB transaction commits;
    # every logical track already points at the retained managed copy.
    for duplicate in duplicate_files:
        try:
            duplicate.unlink(missing_ok=True)
        except OSError:
            pass


def import_json_once(
    path: str | os.PathLike[str],
    canonical_state: dict[str, Any],
    media_root: str | os.PathLike[str],
    default_user_id: str,
) -> bool:
    """Import the existing JSON library only when the SQLite state is empty."""
    if load_state(path) is not None:
        return False
    save_state(path, canonical_state, media_root, default_user_id)
    return True


def _user_removed_legacy_track(conn: sqlite3.Connection, user_id: str, legacy_track_id: str) -> bool:
    """Whether this account itself removed the track from its library."""
    legacy = conn.execute("SELECT state_json FROM legacy_state WHERE id=1").fetchone()
    if legacy is None:
        return False
    try:
        exclusions = json.loads(str(legacy["state_json"])).get("legacy_catalog_exclusions")
    except (AttributeError, TypeError, ValueError):
        return False
    removed = exclusions.get(user_id) if isinstance(exclusions, dict) else None
    return isinstance(removed, list) and legacy_track_id in removed


def record_listening_event(
    path: str | os.PathLike[str],
    user_id: str,
    legacy_track_id: str,
    occurred_at: str,
    listened_ms: int = 0,
    event_id: str | None = None,
    event_type: str = "played",
    allow_legacy_admin_fallback: bool = False,
) -> bool:
    initialize(path)
    event_type = str(event_type or "played")
    if event_type not in {"played", "skipped"}:
        return False
    with connection(path) as conn:
        row = conn.execute(
            "SELECT DISTINCT tracks.id AS track_id FROM track_source_ids "
            "JOIN tracks ON tracks.id=track_source_ids.track_id "
            "JOIN library_items ON library_items.track_id=tracks.id "
            "JOIN collections ON collections.id=library_items.collection_id "
            "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
            "WHERE track_source_ids.source='legacy' AND track_source_ids.source_id=? "
            "AND (collections.owner_user_id=? OR (collection_members.user_id=? AND collection_members.can_read=1))",
            (legacy_track_id, user_id, user_id),
        ).fetchone()
        if row is None and allow_legacy_admin_fallback:
            # The original single-user admin library has a compatibility view
            # when its normalized collection projection is empty. Keep event
            # authorization consistent with that view, but only for the
            # explicitly designated default-admin caller. Never use this path
            # once any normalized library links exist.
            account = conn.execute(
                "SELECT role, active FROM users WHERE id=?", (user_id,)
            ).fetchone()
            normalized_access = conn.execute(
                "SELECT 1 FROM library_items "
                "JOIN collections ON collections.id=library_items.collection_id "
                "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
                "WHERE collections.owner_user_id=? OR collection_members.user_id=? LIMIT 1",
                (user_id, user_id),
            ).fetchone()
            legacy = conn.execute("SELECT state_json FROM legacy_state WHERE id=1").fetchone()
            legacy_visible = False
            if account and str(account["role"]) == "admin" and int(account["active"]) == 1 and not normalized_access and legacy:
                try:
                    state = json.loads(str(legacy["state_json"]))
                    catalog_songs = ((state.get("catalog") or {}).get("songs") or {})
                    exclusions = state.get("legacy_catalog_exclusions")
                    excluded = set(exclusions.get(user_id) or []) if isinstance(exclusions, dict) else set()
                    legacy_visible = isinstance(catalog_songs, dict) and legacy_track_id in catalog_songs and legacy_track_id not in excluded
                except (AttributeError, TypeError, ValueError):
                    legacy_visible = False
            if legacy_visible:
                row = conn.execute(
                    "SELECT tracks.id AS track_id FROM track_source_ids "
                    "JOIN tracks ON tracks.id=track_source_ids.track_id "
                    "WHERE track_source_ids.source='legacy' AND track_source_ids.source_id=?",
                    (legacy_track_id,),
                ).fetchone()
        if row is None and _user_removed_legacy_track(conn, user_id, legacy_track_id):
            # Devices upload plays later, so a track may have left the library
            # in the meantime. The user's own removal record proves the play
            # was theirs; rejecting it would strand it on the device forever.
            row = conn.execute(
                "SELECT track_id FROM track_source_ids WHERE source='legacy' AND source_id=?",
                (legacy_track_id,),
            ).fetchone()
        if row is None:
            return False
        event_id = str(event_id or uuid.uuid4().hex)
        existing = conn.execute(
            "SELECT user_id, track_id, event_type, listened_ms FROM listening_events WHERE id=?", (event_id,)
        ).fetchone()
        if existing:
            if str(existing["user_id"]) != user_id or str(existing["track_id"]) != str(row["track_id"]):
                return False
            updated_listened_ms = max(int(existing["listened_ms"]), max(0, int(listened_ms)))
            if updated_listened_ms > int(existing["listened_ms"]) or event_type != str(existing["event_type"]):
                conn.execute(
                    "UPDATE listening_events SET listened_ms=?, event_type=? WHERE id=? AND user_id=?",
                    (updated_listened_ms, event_type, event_id, user_id),
                )
                conn.execute(
                    "INSERT INTO sync_changes(entity_type, entity_id, user_id, operation, changed_at) "
                    "VALUES ('listening_event', ?, ?, 'updated', ?)",
                    (event_id, user_id, occurred_at),
                )
            return True
        conn.execute(
            "INSERT INTO listening_events(id, user_id, track_id, event_type, listened_ms, occurred_at) "
            "VALUES (?, ?, ?, ?, ?, ?)",
            (event_id, user_id, row["track_id"], event_type, max(0, int(listened_ms)), occurred_at),
        )
        conn.execute(
            "INSERT INTO sync_changes(entity_type, entity_id, user_id, operation, changed_at) "
            "VALUES ('listening_event', ?, ?, 'created', ?)",
            (event_id, user_id, occurred_at),
        )
    return True


def listening_summary(path: str | os.PathLike[str], user_id: str) -> dict[str, Any]:
    """Return per-user listening duration, meaningful plays, skips and daily totals."""
    initialize(path)
    with connection(path) as conn:
        totals = conn.execute(
            "SELECT COALESCE(SUM(listening_events.listened_ms),0) AS listened_ms, "
            "COUNT(*) AS sessions, "
            "SUM(CASE WHEN listening_events.event_type='skipped' THEN 1 ELSE 0 END) AS skips, "
            "SUM(CASE WHEN listening_events.event_type='played' AND listening_events.listened_ms >= "
            "CASE WHEN tracks.duration_seconds > 0 THEN MIN(30000, MAX(1000, tracks.duration_seconds * 500)) ELSE 30000 END "
            "THEN 1 ELSE 0 END) AS meaningful_plays "
            "FROM listening_events JOIN tracks ON tracks.id=listening_events.track_id "
            "WHERE listening_events.user_id=?",
            (user_id,),
        ).fetchone()
        days = conn.execute(
            "SELECT substr(occurred_at,1,10) AS day, SUM(listened_ms) AS listened_ms "
            "FROM listening_events WHERE user_id=? AND date(occurred_at)>=date('now','-29 days') "
            "GROUP BY substr(occurred_at,1,10) ORDER BY day",
            (user_id,),
        ).fetchall()
        months = conn.execute(
            "SELECT substr(occurred_at,1,7) AS month, SUM(listened_ms) AS listened_ms "
            "FROM listening_events WHERE user_id=? AND date(occurred_at)>=date('now','start of month','-11 months') "
            "GROUP BY substr(occurred_at,1,7) ORDER BY month",
            (user_id,),
        ).fetchall()
    return {
        "total_listening_ms": int(totals["listened_ms"] or 0),
        "listening_sessions": int(totals["sessions"] or 0),
        "skip_count": int(totals["skips"] or 0),
        "meaningful_play_count": int(totals["meaningful_plays"] or 0),
        "daily_listening": [{"date": str(row["day"]), "listened_ms": int(row["listened_ms"] or 0)} for row in days],
        "monthly_listening": [{"month": str(row["month"]), "listened_ms": int(row["listened_ms"] or 0)} for row in months],
    }


def listening_activity(path: str | os.PathLike[str], user_id: str, period: str) -> dict[str, Any]:
    """Account-owned recorded activity grouped by canonical track ID and UTC date."""
    if period not in {"30d", "12m", "all"}:
        raise ValueError("Invalid activity period")
    initialize(path)
    with connection(path) as conn:
        anchor = str(conn.execute("SELECT date('now')").fetchone()[0])
        month_start = str(conn.execute("SELECT date(?, 'start of month', '-11 months')", (anchor,)).fetchone()[0])
        day_start = str(conn.execute("SELECT date(?, '-29 days')", (anchor,)).fetchone()[0])
        start = {"30d": day_start, "12m": month_start, "all": None}[period]
        where = "e.user_id=? AND date(e.occurred_at)<=?"
        args = [user_id, anchor]
        if start is not None:
            where += " AND date(e.occurred_at)>=?"
            args.append(start)
        rows = conn.execute(
            "SELECT e.track_id, COUNT(*) AS sessions, SUM(e.listened_ms) AS listened_ms, "
            "SUM(CASE WHEN e.event_type='skipped' THEN 1 ELSE 0 END) AS skips, "
            "SUM(CASE WHEN e.event_type='played' THEN 1 ELSE 0 END) AS plays, "
            "SUM(CASE WHEN e.event_type='played' AND e.listened_ms >= "
            "CASE WHEN t.duration_seconds>0 THEN MIN(30000,MAX(1000,t.duration_seconds*500)) ELSE 30000 END "
            "THEN 1 ELSE 0 END) AS meaningful_plays, "
            "MAX(CASE WHEN e.event_type='played' THEN e.occurred_at ELSE '' END) AS last_played_at "
            "FROM listening_events e JOIN tracks t ON t.id=e.track_id WHERE " + where +
            " GROUP BY e.track_id", args
        ).fetchall()
        sources = conn.execute(
            "SELECT DISTINCT s.track_id,s.source_id FROM track_source_ids s "
            "JOIN listening_events e ON e.track_id=s.track_id "
            "WHERE s.source='legacy' AND e.user_id=? ORDER BY s.source_id", (user_id,)
        ).fetchall()
        aliases: dict[str, list[str]] = {}
        for source in sources:
            aliases.setdefault(str(source["track_id"]), []).append(str(source["source_id"]))
        metrics = ("sessions", "listened_ms", "skips", "plays", "meaningful_plays")
        totals = {metric: sum(int(row[metric] or 0) for row in rows) for metric in metrics}
        tracks = [{**{metric: int(row[metric] or 0) for metric in metrics},
                   "source_ids": aliases.get(str(row["track_id"]), []),
                   "last_played_at": str(row["last_played_at"] or "")} for row in rows]
        daily = period == "30d"
        bucket = "date(e.occurred_at)" if daily else "strftime('%Y-%m',e.occurred_at)"
        trend = conn.execute(
            "SELECT " + bucket + " AS bucket,SUM(e.listened_ms) AS listened_ms,COUNT(*) AS sessions, "
            "SUM(CASE WHEN e.event_type='skipped' THEN 1 ELSE 0 END) AS skips, "
            "SUM(CASE WHEN e.event_type='played' THEN 1 ELSE 0 END) AS plays, "
            "SUM(CASE WHEN e.event_type='played' AND e.listened_ms >= "
            "CASE WHEN t.duration_seconds>0 THEN MIN(30000,MAX(1000,t.duration_seconds*500)) ELSE 30000 END "
            "THEN 1 ELSE 0 END) AS meaningful_plays "
            "FROM listening_events e JOIN tracks t ON t.id=e.track_id WHERE e.user_id=? AND date(e.occurred_at)>=? "
            "AND date(e.occurred_at)<=? GROUP BY bucket ORDER BY bucket",
            (user_id, day_start if daily else month_start, anchor)
        ).fetchall()
    return {"period": period, "anchor": anchor, "start": start, "totals": totals, "tracks": tracks,
            "trend": [{"bucket": str(row["bucket"]), **{metric: int(row[metric] or 0) for metric in metrics}} for row in trend],
            "trend_unit": "day" if daily else "month"}


def track_skip_counts(path: str | os.PathLike[str], user_id: str) -> dict[str, int]:
    """Return skipped-event counts keyed by the legacy IDs exposed to clients."""
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT source_ids.source_id, COUNT(*) AS skip_count "
            "FROM listening_events "
            "JOIN track_source_ids AS source_ids ON source_ids.track_id=listening_events.track_id "
            "WHERE listening_events.user_id=? AND listening_events.event_type='skipped' "
            "AND source_ids.source='legacy' GROUP BY source_ids.source_id",
            (user_id,),
        ).fetchall()
    return {str(row["source_id"]): int(row["skip_count"] or 0) for row in rows}


def track_listening_stats(path: str | os.PathLike[str], user_id: str) -> dict[str, dict[str, Any]]:
    """Return actual per-track playback totals for legacy track IDs in one account."""
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT source_ids.source_id AS track_id, "
            "SUM(listening_events.listened_ms) AS listened_ms, "
            "SUM(CASE WHEN listening_events.event_type='played' THEN 1 ELSE 0 END) AS starts, "
            "SUM(CASE WHEN listening_events.event_type='skipped' THEN 1 ELSE 0 END) AS skips, "
            "MAX(CASE WHEN listening_events.event_type='played' THEN listening_events.occurred_at ELSE '' END) AS last_played_at, "
            "SUM(CASE WHEN listening_events.event_type='played' AND listening_events.listened_ms >= "
            "CASE WHEN tracks.duration_seconds > 0 THEN MIN(30000, MAX(1000, tracks.duration_seconds * 500)) ELSE 30000 END "
            "THEN 1 ELSE 0 END) AS meaningful_plays "
            "FROM listening_events "
            "JOIN tracks ON tracks.id=listening_events.track_id "
            "JOIN track_source_ids AS source_ids ON source_ids.track_id=tracks.id AND source_ids.source='legacy' "
            "WHERE listening_events.user_id=? GROUP BY source_ids.source_id",
            (user_id,),
        ).fetchall()
    return {
        str(row["track_id"]): {
            "listened_ms": int(row["listened_ms"] or 0),
            "starts": int(row["starts"] or 0),
            "skips": int(row["skips"] or 0),
            "last_played_at": str(row["last_played_at"] or ""),
            "meaningful_plays": int(row["meaningful_plays"] or 0),
        }
        for row in rows
    }


def initial_setup_required(path: str | os.PathLike[str], default_user_id: str) -> bool:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute("SELECT password_hash FROM users WHERE id=? AND role='admin'", (default_user_id,)).fetchone()
    return row is None or not row["password_hash"]


def set_initial_admin(path: str | os.PathLike[str], user_id: str, username: str, password_hash: str) -> bool:
    initialize(path)
    with connection(path) as conn:
        cursor = conn.execute(
            "UPDATE users SET username=?, password_hash=?, role='admin', active=1 "
            "WHERE id=? AND role='admin' AND (password_hash IS NULL OR password_hash='')",
            (username, password_hash, user_id),
        )
        return cursor.rowcount == 1


def get_user_by_username(path: str | os.PathLike[str], username: str) -> dict[str, Any] | None:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT id, username, password_hash, role, active FROM users WHERE username=? COLLATE NOCASE",
            (username,),
        ).fetchone()
    return dict(row) if row else None


def get_user_by_id(path: str | os.PathLike[str], user_id: str) -> dict[str, Any] | None:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT id, username, role, active FROM users WHERE id=?",
            (user_id,),
        ).fetchone()
    return dict(row) if row else None


def create_auth_session(path: str | os.PathLike[str], user_id: str) -> str:
    initialize(path)
    token = os.urandom(32).hex()
    token_hash = hashlib.sha256(token.encode("ascii")).hexdigest()
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        conn.execute(
            "INSERT INTO auth_sessions(id, user_id, token_hash, created_at, last_seen_at) VALUES (?, ?, ?, ?, ?)",
            (uuid.uuid4().hex, user_id, token_hash, now, now),
        )
    return token


def resolve_auth_session(path: str | os.PathLike[str], token: str) -> dict[str, Any] | None:
    if not token:
        return None
    initialize(path)
    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
    with connection(path) as conn:
        row = conn.execute(
            "SELECT users.id, users.username, users.role, users.active "
            "FROM auth_sessions JOIN users ON users.id=auth_sessions.user_id "
            "WHERE auth_sessions.token_hash=? AND auth_sessions.revoked_at IS NULL AND users.active=1",
            (token_hash,),
        ).fetchone()
    return dict(row) if row else None


def revoke_auth_session(path: str | os.PathLike[str], token: str) -> bool:
    if not token:
        return False
    initialize(path)
    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        cursor = conn.execute(
            "UPDATE auth_sessions SET revoked_at=? WHERE token_hash=? AND revoked_at IS NULL",
            (now, token_hash),
        )
    return cursor.rowcount == 1


def revoke_auth_session_id(path: str | os.PathLike[str], user_id: str, session_id: str) -> bool:
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        cursor = conn.execute(
            "UPDATE auth_sessions SET revoked_at=? WHERE id=? AND user_id=? AND revoked_at IS NULL",
            (now, session_id, user_id),
        )
    return cursor.rowcount == 1


def list_auth_sessions(path: str | os.PathLike[str], user_id: str) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT id, device_id, created_at, last_seen_at, revoked_at FROM auth_sessions "
            "WHERE user_id=? ORDER BY created_at DESC",
            (user_id,),
        ).fetchall()
    return [dict(row) for row in rows]


def auth_session_id_for_token(path: str | os.PathLike[str], user_id: str, token: str) -> str:
    if not token:
        return ""
    initialize(path)
    token_hash = hashlib.sha256(token.encode("utf-8")).hexdigest()
    with connection(path) as conn:
        row = conn.execute(
            "SELECT id FROM auth_sessions WHERE token_hash=? AND user_id=? AND revoked_at IS NULL",
            (token_hash, user_id),
        ).fetchone()
    return str(row["id"]) if row else ""


def create_user(
    path: str | os.PathLike[str],
    state: dict[str, Any],
    media_root: str | os.PathLike[str],
    default_user_id: str,
    username: str,
    password_hash: str,
    role: str = "user",
) -> str:
    if role not in {"admin", "user"}:
        raise ValueError("Invalid user role")
    user_id = uuid.uuid4().hex
    updated = json.loads(json.dumps(state))
    users = updated.setdefault("users", {})
    users[user_id] = {"username": username, "role": role, "playlists": {}, "local_playlists": {}}
    save_state(path, updated, media_root, default_user_id)
    with connection(path) as conn:
        conn.execute(
            "UPDATE users SET username=?, password_hash=?, role=?, active=1 WHERE id=?",
            (username, password_hash, role, user_id),
        )
    return user_id


def list_users(path: str | os.PathLike[str]) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute("SELECT id, username, role, active, created_at FROM users ORDER BY username COLLATE NOCASE").fetchall()
    return [dict(row) for row in rows]


def accessible_track_sources(path: str | os.PathLike[str], user_id: str) -> set[str]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT DISTINCT track_source_ids.source_id FROM library_items "
            "JOIN collections ON collections.id=library_items.collection_id "
            "JOIN track_source_ids ON track_source_ids.track_id=library_items.track_id "
            "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
            "WHERE track_source_ids.source='legacy' "
            "AND (collections.owner_user_id=? OR (collection_members.user_id=? AND collection_members.can_read=1))",
            (user_id, user_id),
        ).fetchall()
    return {str(row["source_id"]) for row in rows}


def accessible_media_manifest(path: str | os.PathLike[str], user_id: str) -> dict[str, dict[str, Any]]:
    """Return content identity and size only for tracks this user can access."""
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT DISTINCT track_source_ids.source_id, media_files.sha256, media_files.byte_size "
            "FROM library_items "
            "JOIN collections ON collections.id=library_items.collection_id "
            "JOIN tracks ON tracks.id=library_items.track_id "
            "JOIN media_files ON media_files.id=tracks.media_file_id "
            "JOIN track_source_ids ON track_source_ids.track_id=tracks.id "
            "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
            "WHERE track_source_ids.source='legacy' "
            "AND (collections.owner_user_id=? OR (collection_members.user_id=? AND collection_members.can_read=1))",
            (user_id, user_id),
        ).fetchall()
        if not rows:
            # Compatibility: the original single-user library can contain a
            # populated catalog while its normalized library_items projection
            # is empty. The legacy view intentionally exposes that catalog to
            # the active administrator in this exact state. Supply matching
            # manifests for the same catalog; never use this fallback for a
            # regular account or when any normalized access rows exist.
            account = conn.execute(
                "SELECT role, active FROM users WHERE id=?", (user_id,)
            ).fetchone()
            legacy = conn.execute("SELECT state_json FROM legacy_state WHERE id=1").fetchone()
            catalog_ids: list[str] = []
            if account and str(account["role"]) == "admin" and int(account["active"]) == 1 and legacy:
                try:
                    state = json.loads(str(legacy["state_json"]))
                    songs = ((state.get("catalog") or {}).get("songs") or {})
                    if isinstance(songs, dict):
                        catalog_ids = [str(source_id) for source_id in songs]
                except (TypeError, ValueError):
                    catalog_ids = []
            if catalog_ids:
                placeholders = ",".join("?" for _ in catalog_ids)
                rows = conn.execute(
                    "SELECT DISTINCT track_source_ids.source_id, media_files.sha256, media_files.byte_size "
                    "FROM track_source_ids "
                    "JOIN tracks ON tracks.id=track_source_ids.track_id "
                    "JOIN media_files ON media_files.id=tracks.media_file_id "
                    f"WHERE track_source_ids.source='legacy' AND track_source_ids.source_id IN ({placeholders})",
                    catalog_ids,
                ).fetchall()
    return {
        str(row["source_id"]): {"sha256": str(row["sha256"]), "byte_size": int(row["byte_size"])}
        for row in rows
    }


def list_collections(path: str | os.PathLike[str], user_id: str) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT DISTINCT collections.id, collections.owner_user_id, users.username AS owner_username, collections.name, collections.visibility "
            "FROM collections JOIN users ON users.id=collections.owner_user_id "
            "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
            "WHERE collections.owner_user_id=? OR collection_members.user_id=? "
            "OR (SELECT role FROM users WHERE id=?)='admin' ORDER BY collections.name COLLATE NOCASE",
            (user_id, user_id, user_id),
        ).fetchall()
    return [dict(row) for row in rows]


def collection_track_sources(path: str | os.PathLike[str], user_id: str) -> dict[str, list[str]]:
    """List source IDs within collections the account can actually read, including empty ones."""
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT collections.id AS collection_id, track_source_ids.source_id "
            "FROM collections "
            "LEFT JOIN library_items ON library_items.collection_id=collections.id "
            "LEFT JOIN track_source_ids ON track_source_ids.track_id=library_items.track_id AND track_source_ids.source='legacy' "
            "LEFT JOIN collection_members ON collection_members.collection_id=collections.id "
            "AND collection_members.user_id=? AND collection_members.can_read=1 "
            "WHERE collections.owner_user_id=? OR collection_members.user_id IS NOT NULL "
            "ORDER BY collections.id, track_source_ids.source_id",
            (user_id, user_id),
        ).fetchall()
    result: dict[str, list[str]] = {}
    for row in rows:
        result.setdefault(str(row["collection_id"]), [])
        if row["source_id"] is not None:
            result[str(row["collection_id"])].append(str(row["source_id"]))
    return result


def create_collection(path: str | os.PathLike[str], owner_user_id: str, name: str) -> dict[str, Any]:
    initialize(path)
    collection_id = f"collection:{owner_user_id}:{uuid.uuid4().hex}"
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        conn.execute(
            "INSERT INTO collections(id, owner_user_id, name, visibility, created_at) VALUES (?, ?, ?, 'private', ?)",
            (collection_id, owner_user_id, name, now),
        )
        row = conn.execute(
            "SELECT collections.id, collections.owner_user_id, users.username AS owner_username, collections.name, collections.visibility "
            "FROM collections JOIN users ON users.id=collections.owner_user_id WHERE collections.id=?",
            (collection_id,),
        ).fetchone()
    return dict(row)


def owned_collection(path: str | os.PathLike[str], owner_user_id: str, collection_id: str) -> dict[str, Any] | None:
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT id, owner_user_id, name, visibility FROM collections WHERE id=? AND owner_user_id=?",
            (collection_id, owner_user_id),
        ).fetchone()
    return dict(row) if row else None


def set_collection_member(
    path: str | os.PathLike[str], collection_id: str, user_id: str, can_manage: bool = False
) -> bool:
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        exists = conn.execute("SELECT 1 FROM collections WHERE id=?", (collection_id,)).fetchone()
        user = conn.execute("SELECT 1 FROM users WHERE id=? AND active=1", (user_id,)).fetchone()
        if not exists or not user:
            return False
        conn.execute(
            "INSERT INTO collection_members(collection_id, user_id, can_read, can_manage, created_at) "
            "VALUES (?, ?, 1, ?, ?) ON CONFLICT(collection_id, user_id) "
            "DO UPDATE SET can_read=1, can_manage=excluded.can_manage",
            (collection_id, user_id, int(can_manage), now),
        )
        conn.execute("UPDATE collections SET visibility='shared' WHERE id=?", (collection_id,))
    return True


def list_collection_members(path: str | os.PathLike[str], collection_id: str) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT users.id AS user_id, users.username, users.active, collection_members.can_manage, collection_members.created_at "
            "FROM collection_members JOIN users ON users.id=collection_members.user_id "
            "WHERE collection_members.collection_id=? ORDER BY users.username COLLATE NOCASE",
            (collection_id,),
        ).fetchall()
    return [dict(row) for row in rows]


def remove_collection_member(path: str | os.PathLike[str], collection_id: str, user_id: str) -> bool:
    initialize(path)
    with connection(path) as conn:
        cursor = conn.execute(
            "DELETE FROM collection_members WHERE collection_id=? AND user_id=?",
            (collection_id, user_id),
        )
        if cursor.rowcount != 1:
            return False
        remaining = conn.execute(
            "SELECT COUNT(*) FROM collection_members WHERE collection_id=? AND can_read=1",
            (collection_id,),
        ).fetchone()[0]
        if remaining == 0:
            conn.execute("UPDATE collections SET visibility='private' WHERE id=?", (collection_id,))
    return True


def set_user_active(path: str | os.PathLike[str], user_id: str, active: bool) -> bool:
    initialize(path)
    with connection(path) as conn:
        target = conn.execute("SELECT role, active FROM users WHERE id=?", (user_id,)).fetchone()
        if not target:
            return False
        if not active and target["role"] == "admin" and target["active"]:
            active_admins = conn.execute("SELECT COUNT(*) FROM users WHERE role='admin' AND active=1").fetchone()[0]
            if active_admins <= 1:
                return False
        cursor = conn.execute("UPDATE users SET active=? WHERE id=?", (int(active), user_id))
        return cursor.rowcount == 1


def release_unreferenced_media(path: str | os.PathLike[str], source_id: str) -> str | None:
    """Detach and return the physical key only when no user's library references it."""
    initialize(path)
    with connection(path) as conn:
        row = conn.execute(
            "SELECT tracks.id AS track_id, tracks.media_file_id, media_files.storage_key "
            "FROM track_source_ids JOIN tracks ON tracks.id=track_source_ids.track_id "
            "LEFT JOIN media_files ON media_files.id=tracks.media_file_id "
            "WHERE track_source_ids.source='legacy' AND track_source_ids.source_id=?",
            (source_id,),
        ).fetchone()
        if not row or not row["media_file_id"]:
            return None
        refs = conn.execute(
            "SELECT COUNT(DISTINCT library_items.track_id) FROM library_items "
            "JOIN tracks ON tracks.id=library_items.track_id WHERE tracks.media_file_id=?",
            (row["media_file_id"],),
        ).fetchone()[0]
        if refs:
            return None
        conn.execute("UPDATE tracks SET media_file_id=NULL WHERE media_file_id=?", (row["media_file_id"],))
        conn.execute("DELETE FROM media_files WHERE id=?", (row["media_file_id"],))
        return str(row["storage_key"] or "")


def create_device(
    path: str | os.PathLike[str], user_id: str, name: str,
    session_token: str = "", requested_device_id: str = "",
) -> str:
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        if session_token:
            token_hash = hashlib.sha256(session_token.encode("utf-8")).hexdigest()
            session = conn.execute(
                "SELECT id, device_id FROM auth_sessions WHERE token_hash=? AND user_id=? AND revoked_at IS NULL",
                (token_hash, user_id),
            ).fetchone()
            if not session:
                return ""
            current_id = str(session["device_id"] or "")
            if current_id:
                current = conn.execute(
                    "SELECT id FROM devices WHERE id=? AND user_id=? AND revoked_at IS NULL",
                    (current_id, user_id),
                ).fetchone()
                if current:
                    return current_id
            if requested_device_id:
                requested = conn.execute(
                    "SELECT id FROM devices WHERE id=? AND user_id=? AND revoked_at IS NULL",
                    (requested_device_id, user_id),
                ).fetchone()
                if requested:
                    conn.execute(
                        "UPDATE auth_sessions SET device_id=? WHERE id=? AND user_id=? AND revoked_at IS NULL",
                        (requested_device_id, session["id"], user_id),
                    )
                    return requested_device_id
        device_id = uuid.uuid4().hex
        conn.execute("INSERT INTO devices(id, user_id, name, created_at) VALUES (?, ?, ?, ?)", (device_id, user_id, name, now))
        if session_token:
            cursor = conn.execute(
                "UPDATE auth_sessions SET device_id=? WHERE token_hash=? AND user_id=? AND revoked_at IS NULL",
                (device_id, token_hash, user_id),
            )
            if cursor.rowcount != 1:
                raise RuntimeError("The authenticated session could not be linked to its device.")
    return device_id


def list_devices(path: str | os.PathLike[str], user_id: str) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute("SELECT id, name, created_at, revoked_at FROM devices WHERE user_id=? ORDER BY created_at DESC", (user_id,)).fetchall()
    return [dict(row) for row in rows]


def revoke_device(path: str | os.PathLike[str], user_id: str, device_id: str) -> bool:
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    with connection(path) as conn:
        cursor = conn.execute("UPDATE devices SET revoked_at=? WHERE id=? AND user_id=? AND revoked_at IS NULL", (now, device_id, user_id))
        conn.execute("UPDATE auth_sessions SET revoked_at=? WHERE device_id=? AND revoked_at IS NULL", (now, device_id))
        return cursor.rowcount == 1


def save_playback_session(path: str | os.PathLike[str], user_id: str, device_id: str, state: dict[str, Any]) -> bool:
    initialize(path)
    now = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    encoded = json.dumps(state, ensure_ascii=False, separators=(",", ":"))
    with connection(path) as conn:
        device = conn.execute("SELECT id FROM devices WHERE id=? AND user_id=? AND revoked_at IS NULL", (device_id, user_id)).fetchone()
        if not device:
            return False
        conn.execute(
            "INSERT INTO playback_sessions(id, user_id, device_id, state_json, updated_at) VALUES (?, ?, ?, ?, ?) "
            "ON CONFLICT(id) DO UPDATE SET state_json=excluded.state_json, updated_at=excluded.updated_at "
            "WHERE playback_sessions.user_id=excluded.user_id AND playback_sessions.device_id=excluded.device_id",
            (device_id, user_id, device_id, encoded, now),
        )
        conn.execute("INSERT INTO sync_changes(entity_type, entity_id, user_id, operation, changed_at) VALUES ('playback_session', ?, ?, 'updated', ?)", (device_id, user_id, now))
    return True


def list_playback_sessions(path: str | os.PathLike[str], user_id: str) -> list[dict[str, Any]]:
    initialize(path)
    with connection(path) as conn:
        rows = conn.execute(
            "SELECT playback_sessions.device_id, playback_sessions.state_json, playback_sessions.updated_at "
            "FROM playback_sessions JOIN devices ON devices.id=playback_sessions.device_id "
            "WHERE playback_sessions.user_id=? AND devices.revoked_at IS NULL ORDER BY playback_sessions.updated_at DESC",
            (user_id,),
        ).fetchall()
    return [{"device_id": row["device_id"], "state": json.loads(row["state_json"]), "updated_at": row["updated_at"]} for row in rows]
