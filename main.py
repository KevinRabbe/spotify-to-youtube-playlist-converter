import glob
import base64
import asyncio
import hashlib
import json
import mimetypes
import os
import re
import time
import uuid
import shutil
import wave
from urllib.parse import quote
from fastapi import Body, File, HTTPException, Request, Response, UploadFile
from fastapi.exceptions import RequestValidationError
from fastapi import FastAPI as _FastAPI
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse, RedirectResponse, StreamingResponse
from fastapi.staticfiles import StaticFiles
from fastapi.templating import Jinja2Templates
from starlette.middleware.sessions import SessionMiddleware

import config
import database
import security
from library_rules import RuleValidationError, evaluate as evaluate_library_rules, validate_rules

DEFAULT_USER_ID = "u_default"
LIBRARY_SCHEMA_VERSION = 2
HOME_SECTION_IDS = (
    "recently_played", "favorites", "recently_added", "manual_playlists",
    "forgotten_favorites", "frequently_played", "rarely_played", "unplayed_tracks", "smart_playlists",
)
HOME_DEFAULT_SECTIONS = ["recently_played", "recently_added", "manual_playlists"]
HOME_RULE_SECTION_IDS = (
    "recently_played", "favorites", "recently_added", "frequently_played",
    "forgotten_favorites", "rarely_played", "unplayed_tracks",
)
HOME_SHORTCUT_SECTION_IDS = tuple(section for section in HOME_RULE_SECTION_IDS if section != "recently_played") + ("recently_played",)
HOME_DEFAULT_SHORTCUTS = ["section:favorites", "section:recently_played", "section:recently_added", "section:frequently_played"]
HOME_SHORTCUT_LIMIT = 6
API_CONTRACT_VERSION = "2026-12-09.v1"


def _default_home_rules() -> dict[str, dict]:
    return {
        "recently_played": {"logic": "and", "rules": [{"field": "last_played_at", "operator": "neq", "value": ""}], "sort": {"field": "last_played_at", "direction": "desc"}, "limit": 5000},
        "favorites": {"logic": "and", "rules": [{"field": "favorite", "operator": "eq", "value": True}], "sort": {"field": "added_at", "direction": "desc"}, "limit": 5000},
        "recently_added": {"logic": "and", "rules": [{"field": "added_at", "operator": "neq", "value": ""}], "sort": {"field": "added_at", "direction": "desc"}, "limit": 5000},
        "frequently_played": {"logic": "and", "rules": [{"field": "play_count", "operator": "gt", "value": 0}], "sort": {"field": "play_count", "direction": "desc"}, "limit": 5000},
        "forgotten_favorites": {"logic": "and", "rules": [
            {"field": "favorite", "operator": "eq", "value": True},
            {"logic": "or", "rules": [
                {"field": "last_played_at", "operator": "eq", "value": ""},
                {"field": "last_played_at", "operator": "older_than_days", "value": 90},
            ]},
        ], "sort": {"field": "last_played_at", "direction": "asc"}, "limit": 5000},
        "rarely_played": {"logic": "and", "rules": [{"field": "play_count", "operator": "gte", "value": 1}, {"field": "play_count", "operator": "lte", "value": 2}], "sort": {"field": "last_played_at", "direction": "asc"}, "limit": 5000},
        "unplayed_tracks": {"logic": "and", "rules": [{"field": "play_count", "operator": "eq", "value": 0}], "sort": {"field": "added_at", "direction": "desc"}, "limit": 5000},
    }


def _effective_home_rules(preferences: dict) -> dict[str, dict]:
    rules = _default_home_rules()
    saved = preferences.get("home_rules") if isinstance(preferences, dict) else None
    if isinstance(saved, dict):
        for section_id, rule_set in saved.items():
            if section_id not in HOME_RULE_SECTION_IDS or not isinstance(rule_set, dict):
                continue
            try:
                rules[section_id] = validate_rules(rule_set)
            except RuleValidationError:
                continue
    return rules


def _available_home_shortcuts(library: dict, user_id: str = DEFAULT_USER_ID) -> set[str]:
    available = {f"section:{section}" for section in HOME_SHORTCUT_SECTION_IDS}
    manuals = library.get("local_playlists") if isinstance(library.get("local_playlists"), dict) else {}
    smart = library.get("smart_playlists") if isinstance(library.get("smart_playlists"), dict) else {}
    available.update(f"manual:{playlist_id}" for playlist_id in manuals)
    available.update(f"smart:{playlist_id}" for playlist_id in smart)
    for owner_id, owner in _playlist_owner_index().items():
        if owner_id == user_id or not isinstance(owner, dict) or not _playlist_owner_active(str(owner_id)):
            continue
        for key, prefix in (("local_playlists", "manual"), ("smart_playlists", "smart")):
            values = owner.get(key) if isinstance(owner.get(key), dict) else {}
            for playlist_id, playlist in values.items():
                if not isinstance(playlist, dict) or _playlist_visibility(playlist) != "shared":
                    continue
                if key == "local_playlists":
                    track_ids = playlist.get("video_ids") or []
                else:
                    try:
                        owner_lib = CatalogService.load_user_library(str(owner_id))
                        matched = evaluate_library_rules(_library_rule_rows(owner_lib, str(owner_id)), playlist.get("rules"))
                        track_ids = [row.get("video_id") for row in matched]
                    except RuleValidationError:
                        track_ids = []
                if _accessible_playlist_track_ids(user_id, {"video_ids": track_ids}):
                    available.add(f"{prefix}:{playlist_id}")
    return available


def _effective_home_shortcuts(preferences: dict, library: dict, user_id: str = DEFAULT_USER_ID) -> list[str]:
    saved = preferences.get("home_shortcuts")
    if not isinstance(saved, list):
        saved = HOME_DEFAULT_SHORTCUTS
    available = _available_home_shortcuts(library, user_id)
    return list(dict.fromkeys(shortcut for shortcut in saved if isinstance(shortcut, str) and shortcut in available))[:HOME_SHORTCUT_LIMIT]


def _build_app() -> _FastAPI:
    return _FastAPI(title='Personal Music Library')


app = _build_app()

app.mount('/static', StaticFiles(directory='static'), name='static')

templates = Jinja2Templates(directory='templates')
DATA_ROOT = config.DATA_ROOT
LIBRARY_PATH = os.path.join(DATA_ROOT, 'library.json')
DATABASE_PATH = os.path.join(DATA_ROOT, 'music.sqlite3')
SONGS_DIR = config.MEDIA_ROOT
VIDEO_ID_RE = re.compile(r'^[A-Za-z0-9_-]{6,32}$')
ISO_TS_RE = re.compile(r'^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}$')
AUTH_EXEMPT_PREFIXES = ("/static",)
AUTH_EXEMPT_EXACT = {"/auth/setup", "/auth/login", "/api/health"}
LAST_MIGRATION_REPORT = {"migrated": False, "at": "", "from": "", "to": LIBRARY_SCHEMA_VERSION}


def _error_payload(code: str, message: str, request: Request | None = None, context: dict | None = None) -> dict:
    rid = getattr(getattr(request, "state", object()), "request_id", "")
    return {
        "code": code,
        "message": message,
        "context": context or {},
        "request_id": rid or "",
    }


def _raise_bad_request(request: Request, code: str, message: str, context: dict | None = None) -> None:
    raise HTTPException(status_code=400, detail=_error_payload(code, message, request, context))


def _raise_not_found(request: Request, code: str, message: str, context: dict | None = None) -> None:
    raise HTTPException(status_code=404, detail=_error_payload(code, message, request, context))

def _validate_storage_roots() -> None:
    for p in (DATA_ROOT, SONGS_DIR, config.BACKUP_ROOT, config.TEMP_ROOT):
        try:
            os.makedirs(p, exist_ok=True)
        except OSError as e:
            raise RuntimeError(f"Failed to create storage root '{p}': {e}") from e
        if not os.access(p, os.R_OK | os.W_OK):
            raise RuntimeError(f"Storage root is not readable/writable: {p}")


_validate_storage_roots()


def _database_path() -> str:
    # Keep tests and alternate data roots isolated by placing SQLite beside the
    # configured library document.
    return os.path.join(os.path.dirname(os.path.abspath(LIBRARY_PATH)), "music.sqlite3")


def _normalize_legacy_shape(lib: dict) -> dict:
    if not isinstance(lib, dict):
        lib = {}
    lib.setdefault("songs", {})
    lib.setdefault("playlists", {})
    lib.setdefault("local_playlists", {})
    lib.setdefault("download_jobs", [])
    return lib


def _legacy_to_canonical(legacy: dict) -> tuple[dict, bool]:
    migrated = False
    legacy = _normalize_legacy_shape(dict(legacy or {}))
    if isinstance(legacy.get("catalog"), dict) and isinstance(legacy.get("users"), dict):
        return legacy, migrated

    migrated = True
    user = {
        "playlists": legacy.get("playlists") or {},
        "local_playlists": legacy.get("local_playlists") or {},
    }
    canonical = {
        "version": LIBRARY_SCHEMA_VERSION,
        "catalog": {"songs": legacy.get("songs") or {}},
        "users": {DEFAULT_USER_ID: user},
        "download_jobs": legacy.get("download_jobs") or [],
    }
    return canonical, migrated


def _effective_user_id(request: Request | None = None) -> str:
    if request is None:
        return DEFAULT_USER_ID
    uid = getattr(request.state, "user_id", None)
    return str(uid) if uid else DEFAULT_USER_ID


def _playlist_owner_index() -> dict[str, dict]:
    state = database.load_state(_database_path()) or {}
    users = state.get("users") if isinstance(state.get("users"), dict) else {}
    return users


def _playlist_visibility(playlist: dict) -> str:
    # Missing metadata on pre-feature playlists is deliberately private.
    return "shared" if playlist.get("visibility") == "shared" else "private"


def _playlist_record_for_viewer(request: Request, playlist_type: str, playlist_id: str) -> tuple[str, dict] | None:
    viewer_id = _effective_user_id(request)
    users = _playlist_owner_index()
    for owner_id, user in users.items():
        if not isinstance(user, dict):
            continue
        key = "smart_playlists" if playlist_type == "smart" else "local_playlists" if playlist_type == "local" else "playlists"
        playlists = user.get(key) if isinstance(user.get(key), dict) else {}
        playlist = playlists.get(playlist_id)
        if not isinstance(playlist, dict):
            continue
        if owner_id == viewer_id:
            return str(owner_id), playlist
        if not _playlist_owner_active(str(owner_id)) or _playlist_visibility(playlist) != "shared":
            continue
        if playlist_type == "smart":
            try:
                owner_lib = CatalogService.load_user_library(str(owner_id))
                matched = evaluate_library_rules(_library_rule_rows(owner_lib, str(owner_id)), playlist.get("rules"))
            except RuleValidationError:
                continue
            matched_ids = [str(row.get("video_id")) for row in matched if row.get("video_id")]
            if not _accessible_playlist_track_ids(viewer_id, {"video_ids": matched_ids}):
                continue
        elif not _accessible_playlist_track_ids(viewer_id, playlist):
            continue
        return str(owner_id), playlist
    return None


def _playlist_owner_name(owner_id: str) -> str:
    user = database.get_user_by_id(_database_path(), owner_id)
    return str(user.get("username") or "") if user else ""


def _playlist_owner_active(owner_id: str) -> bool:
    user = database.get_user_by_id(_database_path(), owner_id)
    return bool(user and user.get("active"))


def _accessible_playlist_track_ids(user_id: str, playlist: dict) -> list[str]:
    accessible = database.accessible_track_sources(_database_path(), user_id)
    songs = CatalogService.load_user_library(user_id).get("songs") or {}
    return [str(track_id) for track_id in (playlist.get("video_ids") or []) if isinstance(track_id, str) and track_id in accessible and track_id in songs]


def _canonical_to_legacy_view(canonical: dict, user_id: str = DEFAULT_USER_ID) -> dict:
    canonical = canonical if isinstance(canonical, dict) else {}
    users = canonical.get("users") if isinstance(canonical.get("users"), dict) else {}
    user = users.get(user_id) if isinstance(users.get(user_id), dict) else {}
    songs = dict((canonical.get("catalog") or {}).get("songs") or {})
    visible = set(database.accessible_track_sources(_database_path(), user_id))
    if user_id != DEFAULT_USER_ID or visible:
        songs = {key: value for key, value in songs.items() if key in visible}
    else:
        exclusions = canonical.get("legacy_catalog_exclusions")
        excluded = set(exclusions.get(user_id) or []) if isinstance(exclusions, dict) else set()
        if excluded:
            songs = {key: value for key, value in songs.items() if key not in excluded}
    original_filenames = database.user_track_original_filenames(_database_path(), user_id)
    skip_counts = database.track_skip_counts(_database_path(), user_id)
    for source_id, song in list(songs.items()):
        if isinstance(song, dict):
            enriched = dict(song)
            enriched["skip_count"] = skip_counts.get(str(source_id), 0)
            if source_id in original_filenames:
                enriched["original_filename"] = original_filenames[source_id]
            songs[source_id] = enriched
    states = canonical.get("user_track_states") if isinstance(canonical.get("user_track_states"), dict) else {}
    personal = states.get(user_id) if isinstance(states.get(user_id), dict) else {}
    for source_id, song in songs.items():
        if not isinstance(song, dict):
            continue
        prefs = personal.get(source_id)
        if isinstance(prefs, dict):
            song = dict(song)
            song.update(prefs)
            songs[source_id] = song
        elif user_id != DEFAULT_USER_ID:
            song = dict(song)
            song.update({"favorite": False, "title_override": None, "album_override": None, "artist_override": None, "play_count": 0, "last_played_at": ""})
            songs[source_id] = song
        song = dict(songs[source_id])
        song["album"] = str(song.get("album_override") or song.get("album") or "")
        song["artist"] = str(song.get("artist_override") or song.get("artist") or "")
        songs[source_id] = song
    view = {
        "songs": songs,
        "playlists": user.get("playlists") or {},
        "local_playlists": user.get("local_playlists") or {},
        "track_tags": user.get("track_tags") or {},
        "smart_playlists": user.get("smart_playlists") or {},
        "preferences": user.get("preferences") or {},
        "download_jobs": canonical.get("download_jobs") or [],
        "_canonical": canonical,
    }
    return _normalize_legacy_shape(view)


def _legacy_view_to_canonical(lib_view: dict, user_id: str = DEFAULT_USER_ID) -> dict:
    lib_view = _normalize_legacy_shape(dict(lib_view or {}))
    existing_canonical = lib_view.get("_canonical")
    if not isinstance(existing_canonical, dict):
        existing_canonical = {
            "version": LIBRARY_SCHEMA_VERSION,
            "catalog": {"songs": {}},
            "users": {user_id: {"playlists": {}, "local_playlists": {}}},
            "download_jobs": [],
        }

    canonical = dict(existing_canonical)
    canonical["version"] = LIBRARY_SCHEMA_VERSION
    catalog = canonical.get("catalog") if isinstance(canonical.get("catalog"), dict) else {}
    users = canonical.get("users") if isinstance(canonical.get("users"), dict) else {}
    user = users.get(user_id) if isinstance(users.get(user_id), dict) else {}
    user["playlists"] = lib_view.get("playlists") or {}
    user["local_playlists"] = lib_view.get("local_playlists") or {}
    user["track_tags"] = lib_view.get("track_tags") or {}
    user["smart_playlists"] = lib_view.get("smart_playlists") or {}
    user["preferences"] = lib_view.get("preferences") or {}
    users[user_id] = user
    canonical["users"] = users
    catalog_songs = dict(catalog.get("songs") or {})
    states = canonical.get("user_track_states") if isinstance(canonical.get("user_track_states"), dict) else {}
    libraries = canonical.get("user_libraries") if isinstance(canonical.get("user_libraries"), dict) else {}
    user_state = dict(states.get(user_id) or {})
    view_ids = {str(source_id) for source_id in (lib_view.get("songs") or {})}
    legacy_admin_fallback = user_id == DEFAULT_USER_ID and not database.accessible_track_sources(_database_path(), user_id)
    # Materialize the administrator's visible legacy fallback into normalized
    # library membership on its first subsequent write. Otherwise the first
    # new import/reference would make every old legacy entry disappear.
    visible = view_ids if legacy_admin_fallback else set(
        str(source_id) for source_id in (libraries.get(user_id) or []) if str(source_id) in view_ids
    )
    for source_id, raw_song in (lib_view.get("songs") or {}).items():
        song = dict(raw_song) if isinstance(raw_song, dict) else {}
        user_state[str(source_id)] = {key: song.get(key) for key in ("favorite", "title_override", "album_override", "artist_override", "play_count", "last_played_at", "original_filename")}
        # Keep shared catalog metadata separate from per-user metadata overrides and stats.
        prior = dict(catalog_songs.get(str(source_id)) or {})
        metadata = {key: value for key, value in song.items() if key not in {"favorite", "title_override", "album_override", "artist_override", "play_count", "last_played_at", "original_filename"}}
        if song.get("album_override"):
            metadata["album"] = prior.get("album") or ""
        if song.get("artist_override"):
            metadata["artist"] = prior.get("artist") or ""
        prior.update(metadata)
        catalog_songs[str(source_id)] = prior
    states[user_id] = user_state
    libraries[user_id] = sorted(visible)
    canonical["user_track_states"] = states
    canonical["user_libraries"] = libraries
    catalog["songs"] = catalog_songs
    canonical["catalog"] = catalog
    canonical["download_jobs"] = lib_view.get("download_jobs") or canonical.get("download_jobs") or []
    return canonical


def _load_library_json() -> dict:
    if not os.path.exists(LIBRARY_PATH):
        canonical = {
            "version": LIBRARY_SCHEMA_VERSION,
            "catalog": {"songs": {}},
            "users": {DEFAULT_USER_ID: {"playlists": {}, "local_playlists": {}}},
            "download_jobs": [],
        }
        return _canonical_to_legacy_view(canonical, DEFAULT_USER_ID)
    try:
        with open(LIBRARY_PATH, 'r', encoding='utf-8') as f:
            lib = json.load(f)
    except (OSError, json.JSONDecodeError) as exc:
        raise RuntimeError(f"Could not safely read the existing library JSON: {exc}") from exc

    canonical, migrated = _legacy_to_canonical(lib)
    lib = _canonical_to_legacy_view(canonical, DEFAULT_USER_ID)

    # Normalize playlist source metadata for UI.
    for pid, pdata in list((lib.get("playlists") or {}).items()):
        if isinstance(pdata, dict):
            if "name" not in pdata:
                pdata["name"] = str(pid)
            pdata.setdefault("source", "legacy" if str(pid).startswith("legacy:") else "imported")
            pdata.setdefault("video_ids", [])
            pdata.setdefault("pinned", False)

    # Normalize songs for UI + stats fields.
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict):
        songs = {}
        lib["songs"] = songs
    for vid, s in list(songs.items()):
        if not isinstance(s, dict):
            continue
        s.setdefault("title", str(vid))
        s.setdefault("filename", "")
        s.setdefault("playlists", [])
        s.setdefault("play_count", 0)
        s.setdefault("last_played_at", "")
        s.setdefault("duration_seconds", 0)
        s.setdefault("title_override", None)
        s.setdefault("original_title", s.get("title"))
        s.setdefault("added_at", "")
        s.setdefault("favorite", False)

    for pid, pdata in list((lib.get("local_playlists") or {}).items()):
        if isinstance(pdata, dict):
            pdata.setdefault("pinned", False)

    # If downloads exist on disk but library.json is missing song entries (for example,
    # when ffmpeg isn't installed and post-processing fails), hydrate minimal entries
    # so the UI can play files that are already present.
    if os.path.isdir(SONGS_DIR):
        referenced = set()
        for pid, pdata in (lib.get("playlists") or {}).items():
            if isinstance(pdata, dict):
                for vid in (pdata.get("video_ids") or []):
                    if isinstance(vid, str):
                        referenced.add(vid)
        for pid, pdata in (lib.get("local_playlists") or {}).items():
            if isinstance(pdata, dict):
                for vid in (pdata.get("video_ids") or []):
                    if isinstance(vid, str):
                        referenced.add(vid)

        for vid in referenced:
            entry = songs.get(vid)
            if isinstance(entry, dict) and entry.get("filename") and os.path.exists(os.path.join(SONGS_DIR, entry["filename"])):
                continue

            candidates = glob.glob(os.path.join(SONGS_DIR, f"{vid}.*"))
            if not candidates:
                continue

            filename = os.path.basename(candidates[0])
            try:
                mtime = os.path.getmtime(candidates[0])
                added_at = time.strftime('%Y-%m-%dT%H:%M:%S', time.localtime(mtime))
            except Exception:
                added_at = None
            songs[vid] = {
                "title": (entry.get("title") if isinstance(entry, dict) else None) or vid,
                "filename": filename,
                "playlists": list(sorted(set((entry.get("playlists") if isinstance(entry, dict) else []) or []))),
                "added_at": (entry.get("added_at") if isinstance(entry, dict) else None) or added_at or now_iso(),
                "original_title": (entry.get("original_title") if isinstance(entry, dict) else None) or ((entry.get("title") if isinstance(entry, dict) else None) or vid),
                "title_override": (entry.get("title_override") if isinstance(entry, dict) else None),
                "play_count": int((entry.get("play_count") if isinstance(entry, dict) else 0) or 0),
                "last_played_at": (entry.get("last_played_at") if isinstance(entry, dict) else None) or "",
                "duration_seconds": int((entry.get("duration_seconds") if isinstance(entry, dict) else 0) or 0),
                "favorite": bool((entry.get("favorite") if isinstance(entry, dict) else False) or False),
            }

    if migrated:
        LAST_MIGRATION_REPORT["migrated"] = True
        LAST_MIGRATION_REPORT["at"] = now_iso()
        LAST_MIGRATION_REPORT["from"] = "legacy"
        LAST_MIGRATION_REPORT["to"] = LIBRARY_SCHEMA_VERSION
        print("[migration] legacy library normalized for SQLite import")

    return lib


def load_library() -> dict:
    db_path = _database_path()
    state = database.load_state(db_path)
    if state is None:
        legacy_view = _load_library_json()
        canonical = legacy_view.get("_canonical")
        if not isinstance(canonical, dict):
            canonical = _legacy_view_to_canonical(legacy_view, DEFAULT_USER_ID)
        imported = database.import_json_once(db_path, canonical, SONGS_DIR, DEFAULT_USER_ID)
        state = database.load_state(db_path) or canonical
        if imported:
            LAST_MIGRATION_REPORT.update({
                "migrated": True,
                "at": now_iso(),
                "from": "library.json",
                "to": database.SCHEMA_VERSION,
            })
    return _canonical_to_legacy_view(state, DEFAULT_USER_ID)


def load_user_library(user_id: str) -> dict:
    state = database.load_state(_database_path())
    if state is None:
        load_library()
        state = database.load_state(_database_path()) or {}
    return _canonical_to_legacy_view(state, user_id)


def _song_file_exists(video_id: str, filename: str = "") -> bool:
    expected_path = os.path.join(SONGS_DIR, filename) if filename else ""
    if expected_path and os.path.exists(expected_path):
        return True
    for ext in ("mp3", "m4a", "webm", "opus", "aac"):
        if os.path.exists(os.path.join(SONGS_DIR, f"{video_id}.{ext}")):
            return True
    return False


def _fallback_audio_check(path: str, extension: str, title: str) -> tuple[str, str, str, int]:
    with open(path, "rb") as stream:
        header = stream.read(16)
    signatures = {
        ".flac": header.startswith(b"fLaC"),
        ".wav": header.startswith(b"RIFF") and header[8:12] == b"WAVE",
        ".ogg": header.startswith(b"OggS"),
        ".opus": header.startswith(b"OggS"),
        ".aiff": header.startswith(b"FORM") and header[8:12] in (b"AIFF", b"AIFC"),
        ".aif": header.startswith(b"FORM") and header[8:12] in (b"AIFF", b"AIFC"),
        ".m4a": header[4:8] == b"ftyp",
        ".aac": header.startswith(b"\xff\xf1") or header.startswith(b"\xff\xf9"),
        ".mp3": header.startswith(b"ID3") or (len(header) > 1 and header[0] == 0xff and (header[1] & 0xe0) == 0xe0),
        ".wma": header.startswith(bytes.fromhex("3026b2758e66cf11a6d900aa0062ce6c")),
    }
    if not signatures.get(extension, False):
        raise HTTPException(status_code=415, detail={"code": "audio_unreadable", "message": f"Could not recognize audio data: {os.path.basename(path)}"})
    duration = 0
    if extension == ".wav":
        try:
            with wave.open(path, "rb") as audio:
                duration = int(audio.getnframes() / max(1, audio.getframerate()))
        except (wave.Error, OSError):
            raise HTTPException(status_code=415, detail={"code": "audio_unreadable", "message": f"Could not read audio data: {os.path.basename(path)}"})
    return title, "", "", duration


def _read_wave_info_tags(path: str) -> dict[str, str]:
    """Read bounded RIFF INFO title/artist/album fields omitted by Mutagen's easy WAVE parser."""
    names = {b"INAM": "title", b"IART": "artist", b"IPRD": "album"}
    result: dict[str, str] = {}
    try:
        file_size = os.path.getsize(path)
        with open(path, "rb") as stream:
            header = stream.read(12)
            if len(header) != 12 or header[:4] != b"RIFF" or header[8:12] != b"WAVE":
                return result
            riff_end = min(file_size, 8 + int.from_bytes(header[4:8], "little"))
            while stream.tell() + 8 <= riff_end:
                chunk_id = stream.read(4)
                chunk_size = int.from_bytes(stream.read(4), "little")
                chunk_end = stream.tell() + chunk_size
                if chunk_end > riff_end:
                    break
                if chunk_id == b"LIST" and chunk_size >= 4:
                    list_type = stream.read(4)
                    while stream.tell() + 8 <= chunk_end:
                        field_id = stream.read(4)
                        field_size = int.from_bytes(stream.read(4), "little")
                        field_end = stream.tell() + field_size
                        if field_end > chunk_end:
                            break
                        key = names.get(field_id)
                        if list_type == b"INFO" and key and key not in result and field_size <= 1024 * 1024:
                            value = stream.read(field_size).decode("cp1252", errors="replace").strip("\x00 \t\r\n")
                            if value:
                                result[key] = value
                        stream.seek(field_end + (field_size & 1))
                    stream.seek(chunk_end)
                else:
                    stream.seek(chunk_end)
                stream.seek(chunk_end + (chunk_size & 1))
    except (OSError, OverflowError, ValueError):
        return {}
    return result


def _filename_metadata_fallback(original_filename: str) -> tuple[str, str]:
    """Return conservative Artist/Title filename fallback, preserving later separators."""
    stem = os.path.splitext(os.path.basename(str(original_filename or "")))[0].strip()
    artist, separator, title = stem.partition(" - ")
    if separator and artist.strip() and title.strip():
        return artist.strip(), title.strip()
    return "", stem or "Untitled track"


def _extract_embedded_artwork(path: str) -> tuple[bytes, str] | None:
    try:
        from mutagen import File as MutagenFile
        from mutagen.flac import Picture
        audio = MutagenFile(path)
        if not audio:
            return None
        candidates = []
        tags = audio.tags
        if tags is not None:
            if hasattr(tags, "getall"):
                candidates.extend(getattr(frame, "data", b"") for frame in tags.getall("APIC"))
            for value in (tags.get("covr") or []):
                candidates.append(bytes(value))
            for value in (tags.get("metadata_block_picture") or []):
                try:
                    candidates.append(Picture(base64.b64decode(value)).data)
                except Exception:
                    continue
        candidates.extend(getattr(picture, "data", b"") for picture in (getattr(audio, "pictures", None) or []))
        for data in candidates:
            data = bytes(data or b"")
            if data.startswith(b"\xff\xd8\xff"):
                mime = "image/jpeg"
            elif data.startswith(b"\x89PNG\r\n\x1a\n"):
                mime = "image/png"
            elif data.startswith((b"GIF87a", b"GIF89a")):
                mime = "image/gif"
            elif data.startswith(b"RIFF") and data[8:12] == b"WEBP":
                mime = "image/webp"
            else:
                continue
            if 0 < len(data) <= 15 * 1024 * 1024:
                return data, mime
    except Exception:
        return None
    return None






def save_library(lib: dict, user_id: str = DEFAULT_USER_ID) -> None:
    os.makedirs(DATA_ROOT, exist_ok=True)
    canonical = _legacy_view_to_canonical(lib, user_id)
    database.save_state(_database_path(), canonical, SONGS_DIR, DEFAULT_USER_ID, changed_by=user_id)
















def now_iso() -> str:
    return time.strftime('%Y-%m-%dT%H:%M:%S', time.localtime())


def _sha256_file(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            chunk = f.read(64 * 1024)
            if not chunk:
                break
            h.update(chunk)
    return h.hexdigest()


class AuthService:
    @staticmethod
    def token_required() -> bool:
        return False

    @staticmethod
    def resolve_user_from_request(request: Request) -> tuple[str | None, str]:
        token = str(request.session.get("session_token") or "")
        user = database.resolve_auth_session(_database_path(), token)
        if user:
            return str(user["id"]), "session"
        return None, "missing_or_invalid_session"

    @staticmethod
    def attach_request_context(request: Request) -> None:
        user_id, method = AuthService.resolve_user_from_request(request)
        request.state.user_id = user_id
        request.state.auth_method = method
        record = database.get_user_by_id(_database_path(), user_id) if user_id else None
        request.state.role = str(record["role"]) if record else "anonymous"


class CatalogService:
    @staticmethod
    def load_user_library(user_id: str = DEFAULT_USER_ID) -> dict:
        return load_user_library(user_id)

    @staticmethod
    def save_user_library(lib: dict, user_id: str = DEFAULT_USER_ID) -> None:
        save_library(lib, user_id)

    @staticmethod
    def songs(lib: dict) -> dict:
        songs = lib.get("songs") or {}
        return songs if isinstance(songs, dict) else {}


class UserLibraryService:
    @staticmethod
    def playlists(lib: dict, local: bool = False) -> dict:
        key = "local_playlists" if local else "playlists"
        p = lib.get(key) or {}
        return p if isinstance(p, dict) else {}




@app.middleware("http")
async def auth_context_middleware(request: Request, call_next):
    request.state.request_id = uuid.uuid4().hex[:12]
    path = request.url.path or "/"
    exempt = path in AUTH_EXEMPT_EXACT or any(path.startswith(p) for p in AUTH_EXEMPT_PREFIXES)
    AuthService.attach_request_context(request)
    if config.MODE == "remote" and config.ENFORCE_HTTPS_IN_REMOTE:
        scheme = (request.url.scheme or "").lower()
        if config.TRUST_PROXY_HEADERS:
            xf_proto = (request.headers.get("x-forwarded-proto") or "").split(",")[0].strip().lower()
            if xf_proto:
                scheme = xf_proto
        if scheme != "https":
            wants_html = "text/html" in (request.headers.get("accept") or "").lower()
            if wants_html:
                return HTMLResponse(
                    "<html><body><h2>HTTPS required</h2><p>Remote mode requires TLS termination at proxy.</p></body></html>",
                    status_code=400,
                )
            return JSONResponse(
                _error_payload("https_required", "Remote mode requires HTTPS.", request, {"mode": config.MODE}),
                status_code=400,
            )
    if path == "/" and not request.state.user_id:
        target = "/auth/setup" if database.initial_setup_required(_database_path(), DEFAULT_USER_ID) else "/auth/login"
        return RedirectResponse(target, status_code=303)
    if not exempt and not request.state.user_id:
        wants_html = "text/html" in (request.headers.get("accept") or "").lower()
        if wants_html:
            return RedirectResponse("/auth/login", status_code=303)
        return JSONResponse(_error_payload("authentication_required", "Authentication required.", request), status_code=401)
    response = await call_next(request)
    response.headers["X-Request-Id"] = request.state.request_id
    return response


# Wrap request-context middleware so account sessions are available to it.
app.add_middleware(
    SessionMiddleware,
    secret_key=config.SESSION_SECRET,
    same_site="lax",
    https_only=(config.MODE == "remote"),
)


@app.exception_handler(HTTPException)
async def http_exception_handler(request: Request, exc: HTTPException):
    detail = exc.detail
    if isinstance(detail, dict) and "code" in detail and "message" in detail:
        payload = dict(detail)
        payload.setdefault("context", {})
        payload["request_id"] = getattr(request.state, "request_id", "")
    elif isinstance(detail, str):
        payload = _error_payload("http_error", detail, request)
    else:
        payload = _error_payload("http_error", "Request failed", request, {"detail": detail})
    return JSONResponse(payload, status_code=exc.status_code, headers=exc.headers)


@app.exception_handler(RequestValidationError)
async def validation_exception_handler(request: Request, exc: RequestValidationError):
    return JSONResponse(
        _error_payload("validation_error", "Invalid request payload.", request, {"errors": exc.errors()}),
        status_code=422,
    )




def _clean_title(raw: str, mode: str) -> str:
    s = (raw or "").strip()
    if not s:
        return s

    if mode in ("strip_brackets", "both"):
        s = re.sub(r"\[[^\]]*\]", "", s)
        s = re.sub(r"\([^\)]*\)", "", s)

    if mode in ("shorten", "both"):
        # Collapse common suffixes.
        s = re.sub(r"\bofficial\b.*$", "", s, flags=re.IGNORECASE).strip()
        s = re.sub(r"\blyrics?\b.*$", "", s, flags=re.IGNORECASE).strip()
        s = re.sub(r"\bHD\b.*$", "", s, flags=re.IGNORECASE).strip()

    # Normalize whitespace.
    s = re.sub(r"\s+", " ", s).strip(" -")
    return s.strip()


@app.get('/', response_class=HTMLResponse)
def index(request: Request):
    return templates.TemplateResponse(
        request=request,
        name='library.html',
        context={},
    )


def _auth_page(title: str, action: str, first_run: bool = False, message: str = "") -> HTMLResponse:
    username = "owner" if first_run else ""
    heading = "Create administrator account" if first_run else "Sign in to your music library"
    confirm = "<label>Confirm password</label><input name='confirm_password' type='password' required minlength='12' autocomplete='new-password'>" if first_run else ""
    html = f"""<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'><title>{title}</title>
    <style>body{{font:16px system-ui;background:#111827;color:#f3f4f6;max-width:28rem;margin:10vh auto;padding:1.5rem}}input,button{{box-sizing:border-box;width:100%;padding:.8rem;margin:.45rem 0;border-radius:.5rem}}input{{background:#1f2937;color:white;border:1px solid #4b5563}}button{{background:#2563eb;color:white;border:0;font-weight:600}}p{{color:#fca5a5}}</style></head>
    <body><h1>{heading}</h1>{f'<p>{message}</p>' if message else ''}<form method='post' action='{action}'>
    <label>Username</label><input name='username' required minlength='3' maxlength='64' autocomplete='username' value='{username}'>
    <label>Password</label><input name='password' type='password' required minlength='12' autocomplete='{'new-password' if first_run else 'current-password'}'>{confirm}
    <button type='submit'>{'Create account' if first_run else 'Sign in'}</button></form></body></html>"""
    return HTMLResponse(html)


@app.get("/auth/setup", response_class=HTMLResponse)
def setup_page():
    load_library()
    if not database.initial_setup_required(_database_path(), DEFAULT_USER_ID):
        return RedirectResponse("/auth/login", status_code=303)
    return _auth_page("Initial setup", "/auth/setup", first_run=True)


@app.post("/auth/setup")
async def setup_admin(request: Request):
    load_library()
    if not database.initial_setup_required(_database_path(), DEFAULT_USER_ID):
        raise HTTPException(status_code=409, detail="Initial setup has already been completed.")
    values = await _request_values(request)
    username = str(values.get("username") or "owner").strip()
    password = str(values.get("password") or "")
    if len(username) < 3 or len(password) < 12 or password != str(values.get("confirm_password") or password):
        return _auth_page("Initial setup", "/auth/setup", True, "Use a username of at least 3 characters and matching passwords of at least 12 characters.")
    if not database.set_initial_admin(_database_path(), DEFAULT_USER_ID, username, security.hash_password(password)):
        raise HTTPException(status_code=409, detail="Initial setup has already been completed.")
    request.session["session_token"] = database.create_auth_session(_database_path(), DEFAULT_USER_ID)
    return RedirectResponse("/", status_code=303) if "text/html" in request.headers.get("accept", "") else JSONResponse({"ok": True, "user_id": DEFAULT_USER_ID})


@app.get("/auth/login", response_class=HTMLResponse)
def login_page():
    if database.initial_setup_required(_database_path(), DEFAULT_USER_ID):
        return RedirectResponse("/auth/setup", status_code=303)
    return _auth_page("Sign in", "/auth/login")


@app.post("/auth/login")
async def account_login(request: Request):
    values = await _request_values(request)
    user = database.get_user_by_username(_database_path(), str(values.get("username") or "").strip())
    if not user or not user.get("active") or not security.verify_password(str(values.get("password") or ""), user.get("password_hash")):
        if "text/html" in request.headers.get("accept", ""):
            return _auth_page("Sign in", "/auth/login", message="Username or password is incorrect.")
        return JSONResponse({"ok": False, "code": "credentials_invalid", "message": "Username or password is incorrect."}, status_code=401)
    request.session["session_token"] = database.create_auth_session(_database_path(), str(user["id"]))
    return RedirectResponse("/", status_code=303) if "text/html" in request.headers.get("accept", "") else JSONResponse({"ok": True, "user_id": user["id"]})


async def _request_values(request: Request) -> dict:
    if "application/json" in request.headers.get("content-type", ""):
        return await request.json()
    return dict(await request.form())


@app.post("/auth/logout")
def token_logout(request: Request):
    token = str(request.session.pop("session_token", ""))
    database.revoke_auth_session(_database_path(), token)
    request.session.clear()
    return JSONResponse({"ok": True})


@app.get("/auth/sessions")
def auth_sessions(request: Request):
    user_id = _effective_user_id(request)
    sessions = database.list_auth_sessions(_database_path(), user_id)
    token = str(request.session.get("session_token") or "")
    current_session_id = database.auth_session_id_for_token(_database_path(), user_id, token)
    return JSONResponse({"sessions": sessions, "current_session_id": current_session_id})


@app.delete("/auth/sessions/{session_id}")
def auth_session_revoke(request: Request, session_id: str):
    if session_id == "current":
        return auth_session_revoke_current(request)
    user_id = _effective_user_id(request)
    if not database.revoke_auth_session_id(_database_path(), user_id, session_id):
        raise HTTPException(status_code=404, detail={"code": "session_not_found", "message": "Active session not found."})
    return JSONResponse({"ok": True, "revoked": session_id})


@app.delete("/auth/sessions/current")
def auth_session_revoke_current(request: Request):
    token = str(request.session.pop("session_token", ""))
    database.revoke_auth_session(_database_path(), token)
    return JSONResponse({"ok": True, "revoked": "current"})


def _require_admin(request: Request) -> str:
    if getattr(request.state, "role", "") != "admin":
        raise HTTPException(status_code=403, detail={"code": "admin_required", "message": "Administrator permission required."})
    return _effective_user_id(request)


@app.get("/api/users")
def api_users(request: Request):
    _require_admin(request)
    return JSONResponse({"users": database.list_users(_database_path())})


@app.post("/api/users")
async def api_user_create(request: Request):
    admin_id = _require_admin(request)
    values = await _request_values(request)
    username = str(values.get("username") or "").strip()
    password = str(values.get("password") or "")
    role = str(values.get("role") or "user")
    if len(username) < 3 or len(password) < 12 or role not in {"user", "admin"}:
        raise HTTPException(status_code=400, detail={"code": "invalid_user", "message": "Username and password must be at least 3 and 12 characters."})
    state = database.load_state(_database_path()) or _legacy_view_to_canonical(load_library())
    try:
        user_id = database.create_user(_database_path(), state, SONGS_DIR, DEFAULT_USER_ID, username, security.hash_password(password), role)
    except Exception as exc:
        if "UNIQUE" in str(exc).upper():
            raise HTTPException(status_code=409, detail={"code": "username_exists", "message": "That username is already in use."})
        raise
    return JSONResponse({"ok": True, "user": database.get_user_by_id(_database_path(), user_id), "created_by": admin_id}, status_code=201)


@app.patch("/api/users/{user_id}/active")
def api_user_active(request: Request, user_id: str, payload: dict = Body(...)):
    _require_admin(request)
    active = (payload or {}).get("active")
    if not isinstance(active, bool):
        raise HTTPException(status_code=400, detail={"code": "invalid_active_value", "message": "active must be boolean."})
    if not database.set_user_active(_database_path(), user_id, active):
        raise HTTPException(status_code=409, detail={"code": "user_not_found_or_last_admin", "message": "User could not be updated."})
    return JSONResponse({"ok": True, "user_id": user_id, "active": active})


@app.post("/api/collections/{collection_id}/members")
def api_collection_share(request: Request, collection_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    target_id = str((payload or {}).get("user_id") or "")
    collection = next((item for item in database.list_collections(_database_path(), user_id) if item["id"] == collection_id), None)
    if not collection or (collection["owner_user_id"] != user_id and getattr(request.state, "role", "") != "admin"):
        raise HTTPException(status_code=403, detail={"code": "collection_owner_required", "message": "Only the collection owner can share it."})
    if not database.set_collection_member(_database_path(), collection_id, target_id):
        raise HTTPException(status_code=404, detail={"code": "user_not_found", "message": "Active user not found."})
    return JSONResponse({"ok": True, "collection_id": collection_id, "user_id": target_id})


@app.get("/api/collections/{collection_id}/members")
def api_collection_members(request: Request, collection_id: str):
    user_id = _effective_user_id(request)
    collection = next((item for item in database.list_collections(_database_path(), user_id) if item["id"] == collection_id), None)
    if not collection or (collection["owner_user_id"] != user_id and getattr(request.state, "role", "") != "admin"):
        raise HTTPException(status_code=403, detail={"code": "collection_owner_required", "message": "Only the collection owner can manage its access."})
    return JSONResponse({"members": database.list_collection_members(_database_path(), collection_id)})


@app.get("/api/collections/{collection_id}/share-targets")
def api_collection_share_targets(request: Request, collection_id: str):
    user_id = _effective_user_id(request)
    collection = next((item for item in database.list_collections(_database_path(), user_id) if item["id"] == collection_id), None)
    if not collection or (collection["owner_user_id"] != user_id and getattr(request.state, "role", "") != "admin"):
        raise HTTPException(status_code=403, detail={"code": "collection_owner_required", "message": "Only the collection owner can manage its access."})
    users = [
        {"id": user["id"], "username": user["username"]}
        for user in database.list_users(_database_path())
        if user["active"]
    ]
    return JSONResponse({"users": users})


@app.delete("/api/collections/{collection_id}/members/{member_user_id}")
def api_collection_member_revoke(request: Request, collection_id: str, member_user_id: str):
    user_id = _effective_user_id(request)
    collection = next((item for item in database.list_collections(_database_path(), user_id) if item["id"] == collection_id), None)
    if not collection or (collection["owner_user_id"] != user_id and getattr(request.state, "role", "") != "admin"):
        raise HTTPException(status_code=403, detail={"code": "collection_owner_required", "message": "Only the collection owner can manage its access."})
    if not database.remove_collection_member(_database_path(), collection_id, member_user_id):
        raise HTTPException(status_code=404, detail={"code": "collection_member_not_found", "message": "Collection access grant not found."})
    return JSONResponse({"ok": True, "collection_id": collection_id, "user_id": member_user_id})


@app.get("/api/collections")
def api_collections(request: Request):
    return JSONResponse({"collections": database.list_collections(_database_path(), _effective_user_id(request))})


@app.post("/api/collections")
def api_collection_create(request: Request, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    name = str((payload or {}).get("name") or "").strip()
    if not name or len(name) > 80 or any(ord(char) < 32 for char in name):
        _raise_bad_request(request, "invalid_collection_name", "Collection names must contain 1–80 printable characters.")
    if any(item["name"].casefold() == name.casefold() for item in database.list_collections(_database_path(), user_id) if item["owner_user_id"] == user_id):
        _raise_bad_request(request, "collection_name_exists", "You already have a collection with that name.")
    try:
        collection = database.create_collection(_database_path(), user_id, name)
    except Exception as exc:
        if "UNIQUE constraint failed" in str(exc):
            _raise_bad_request(request, "collection_name_exists", "You already have a collection with that name.")
        raise
    return JSONResponse({"ok": True, "collection": collection}, status_code=201)


@app.get("/api/devices")
def api_devices(request: Request):
    return JSONResponse({"devices": database.list_devices(_database_path(), _effective_user_id(request))})


@app.post("/api/devices")
def api_device_create(request: Request, payload: dict = Body(...)):
    name = str((payload or {}).get("name") or "").strip()
    if not name or len(name) > 120:
        raise HTTPException(status_code=400, detail={"code": "invalid_device_name", "message": "Device name must be 1 to 120 characters."})
    user_id = _effective_user_id(request)
    token = str(request.session.get("session_token") or "")
    requested_device_id = str((payload or {}).get("device_id") or "")
    device_id = database.create_device(_database_path(), user_id, name, token, requested_device_id)
    if not device_id:
        raise HTTPException(status_code=401, detail={"code": "authentication_required", "message": "Sign in again to register this device."})
    return JSONResponse({"ok": True, "device": {"id": device_id, "name": name}}, status_code=201)


@app.delete("/api/devices/{device_id}")
def api_device_revoke(request: Request, device_id: str):
    if not database.revoke_device(_database_path(), _effective_user_id(request), device_id):
        raise HTTPException(status_code=404, detail={"code": "device_not_found", "message": "Active device not found."})
    return JSONResponse({"ok": True, "revoked": device_id})


@app.get("/api/playback-sessions")
def api_playback_sessions(request: Request):
    return JSONResponse({"sessions": database.list_playback_sessions(_database_path(), _effective_user_id(request))})


@app.put("/api/playback-sessions/{device_id}")
def api_playback_session_update(request: Request, device_id: str, payload: dict = Body(...)):
    state = payload if isinstance(payload, dict) else {}
    if len(json.dumps(state, ensure_ascii=False)) > 32768:
        raise HTTPException(status_code=413, detail={"code": "playback_state_too_large", "message": "Playback state exceeds 32 KB."})
    track_id = state.get("track_id")
    if track_id is not None and str(track_id) not in database.accessible_track_sources(_database_path(), _effective_user_id(request)):
        raise HTTPException(status_code=404, detail={"code": "track_not_found", "message": "Track is not in an authorized library."})
    if not database.save_playback_session(_database_path(), _effective_user_id(request), device_id, state):
        raise HTTPException(status_code=404, detail={"code": "device_not_found", "message": "Active device not found."})
    return JSONResponse({"ok": True, "device_id": device_id})


@app.get('/api/library')
def api_library(request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    account = database.get_user_by_id(_database_path(), user_id) or {}
    # Keep retired downloader records in local backups, but do not expose them
    # through the active library API.
    lib.pop("download_jobs", None)
    lib.pop("_canonical", None)
    songs = CatalogService.songs(lib)
    media_manifest = database.accessible_media_manifest(_database_path(), user_id)
    listening_stats = database.track_listening_stats(_database_path(), user_id)
    if isinstance(songs, dict):
        for vid, data in songs.items():
            if not isinstance(data, dict):
                continue
            listening = listening_stats.get(str(vid), {})
            data["play_count"] = max(0, int(data.get("play_count") or 0), int(listening.get("starts") or 0))
            data["skip_count"] = max(0, int(data.get("skip_count") or 0), int(listening.get("skips") or 0))
            data["last_played_at"] = max(str(data.get("last_played_at") or ""), str(listening.get("last_played_at") or ""))
            media_info = media_manifest.get(str(vid))
            if media_info:
                data["content_sha256"] = media_info["sha256"]
                data["byte_size"] = media_info["byte_size"]
            filename = str(data.get("filename") or "")
            if _song_file_exists(str(vid), filename):
                data["health_status"] = "ok"
            else:
                data["health_status"] = "missing_file"
            artwork_filename = str(data.pop("artwork_filename", "") or "")
            artwork_mime = str(data.pop("artwork_mime", "") or "")
            if artwork_filename and artwork_mime.startswith("image/"):
                data["thumbnail_url"] = f"/library/artwork/{quote(str(vid))}"
    lib["context"] = {
        "user_id": user_id,
        "mode": config.MODE,
        "role": getattr(request.state, "role", "user"),
        "username": account.get("username", ""),
    }
    collection_sources = database.collection_track_sources(_database_path(), user_id)
    lib["collections"] = [
        {**collection, "source_ids": collection_sources[collection["id"]]}
        for collection in database.list_collections(_database_path(), user_id)
        if collection["id"] in collection_sources
    ]
    return JSONResponse(lib)


@app.post("/api/listening-events")
async def api_sync_listening_events(request: Request):
    user_id = _effective_user_id(request)
    values = await _request_values(request)
    expected_user = values.get("expected_user_id") if isinstance(values, dict) else None
    if expected_user is not None and expected_user != user_id:
        raise HTTPException(status_code=403, detail="Listening history belongs to another account.")
    events = values.get("events") if isinstance(values, dict) else None
    if not isinstance(events, list) or len(events) > 500:
        _raise_bad_request(request, "invalid_listening_events", "Provide up to 500 listening events.")
    accepted: list[str] = []
    rejected: list[str] = []
    for event in events:
        if not isinstance(event, dict):
            continue
        event_id = str(event.get("id") or "")
        track_id = str(event.get("track_id") or "")
        if not re.fullmatch(r"[a-fA-F0-9]{32}", event_id) or not VIDEO_ID_RE.fullmatch(track_id):
            rejected.append(event_id[:64])
            continue
        occurred_at = str(event.get("occurred_at") or now_iso())[:40]
        try:
            listened_ms = max(0, min(int(event.get("listened_ms") or 0), 86_400_000))
        except (TypeError, ValueError):
            listened_ms = 0
        event_type = str(event.get("event_type") or "played")
        if event_type not in {"played", "skipped"}:
            rejected.append(event_id)
            continue
        saved = database.record_listening_event(
            _database_path(), user_id, track_id, occurred_at, listened_ms,
            event_id=event_id, event_type=event_type,
            allow_legacy_admin_fallback=(user_id == DEFAULT_USER_ID),
        )
        (accepted if saved else rejected).append(event_id)
    return JSONResponse({"ok": True, "accepted": accepted, "rejected": rejected})


def _import_filename_key(value: str) -> str:
    return os.path.normcase(os.path.basename(value.strip())).casefold()


def _cleanup_abandoned_import_staging_files() -> None:
    """Remove partial app staging files while the exclusive import lease is held."""
    try:
        entries = os.scandir(SONGS_DIR)
    except OSError:
        return
    try:
        with entries:
            for entry in entries:
                if not re.fullmatch(r"\.import-[0-9a-f]{32}\.tmp", entry.name):
                    continue
                try:
                    if entry.is_file(follow_symlinks=False):
                        os.remove(entry.path)
                except OSError:
                    # A stale stage must not prevent a later import; filesystem space
                    # checks below will reject the upload if cleanup could not free it.
                    continue
    except OSError:
        return


@app.post("/api/library/import/analyze")
async def api_library_import_analyze(request: Request):
    payload = await request.json()
    files = payload.get("files") if isinstance(payload, dict) else None
    if not isinstance(files, list) or not files or len(files) > 500:
        _raise_bad_request(request, "invalid_import_analysis", "Provide 1 to 500 staged file hashes for analysis.")
    normalized = []
    total_upload_bytes = 0
    for row in files:
        if not isinstance(row, dict) or not isinstance(row.get("id"), str):
            _raise_bad_request(request, "invalid_import_analysis", "Each staged file needs an ID, SHA-256 hash and byte size.")
        digest = row.get("sha256")
        size = row.get("bytes")
        if not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest):
            _raise_bad_request(request, "invalid_import_analysis", "Each staged file needs a lowercase SHA-256 hash.")
        if isinstance(size, bool) or not isinstance(size, int) or size <= 0 or size > 250 * 1024 * 1024:
            _raise_bad_request(request, "invalid_import_analysis", "Each staged audio file must be between 1 byte and 250 MB.")
        normalized.append({"id": row["id"], "sha256": digest, "bytes": size})
        total_upload_bytes += size
    if total_upload_bytes > 1_000 * 1024 * 1024:
        _raise_bad_request(request, "import_too_large", "The staged analysis is limited to 1 GB.")

    user_id = _effective_user_id(request)
    is_admin = getattr(request.state, "role", "") == "admin"
    storage = database.storage_snapshot(_database_path(), SONGS_DIR, user_id, is_admin)
    internal_admin_storage = storage if is_admin else database.storage_snapshot(_database_path(), SONGS_DIR, user_id, True)
    account = storage.get("account", {})
    account_remaining = account.get("remaining_bytes")
    global_remaining = (internal_admin_storage.get("server") or {}).get("global_remaining_bytes")
    filesystem_free = int((internal_admin_storage.get("server") or {}).get("filesystem_free_bytes", 0))
    unique_physical: dict[str, int] = {}
    unique_logical: dict[str, int] = {}
    reuse_count = 0
    already_accessible = 0
    media_root = os.path.abspath(SONGS_DIR)
    for row in normalized:
        digest, size = row["sha256"], row["bytes"]
        if digest in unique_physical:
            reuse_count += 1
            continue
        media = database.get_media_by_sha256(_database_path(), digest)
        if media:
            key = str(media.get("storage_key") or "")
            candidate = os.path.abspath(os.path.join(media_root, key))
            try:
                blob_exists = os.path.commonpath((media_root, candidate)) == media_root and os.path.isfile(candidate) and not os.path.islink(candidate)
            except (OSError, ValueError):
                blob_exists = False
        else:
            blob_exists = False
        physical_bytes = 0 if blob_exists else size
        existing_source = database.owned_media_source(_database_path(), user_id, digest)
        logical_bytes = 0 if existing_source else size
        unique_physical[digest] = physical_bytes
        unique_logical[digest] = logical_bytes
        if blob_exists:
            reuse_count += 1
        if existing_source:
            already_accessible += 1
    additional_physical = sum(unique_physical.values())
    additional_logical = sum(unique_logical.values())
    account_fits = account_remaining is None or additional_physical <= int(account_remaining)
    global_fits = global_remaining is None or additional_physical <= int(global_remaining)
    disk_fits = total_upload_bytes <= filesystem_free
    file_results = []
    seen_hashes: set[str] = set()
    for row in normalized:
        digest = row["sha256"]
        file_results.append({"id": row["id"], "reuses_blob": digest in seen_hashes or unique_physical[digest] == 0,
                             "already_in_library": database.owned_media_source(_database_path(), user_id, digest) is not None})
        seen_hashes.add(digest)
    response = {
        "analysis": {
            "file_count": len(normalized),
            "unique_content_count": len(unique_physical),
            "reused_blob_count": reuse_count,
            "already_in_library_count": already_accessible,
            "additional_unique_physical_bytes": additional_physical,
            "additional_logical_bytes": additional_logical,
            "upload_staging_bytes": total_upload_bytes,
            "account_remaining_bytes": account_remaining,
            "account_unlimited": bool(account.get("unlimited")),
            "fits_account_quota": account_fits,
            "fits_server_constraints": global_fits,
            "fits_current_filesystem_space": disk_fits,
            "estimate_only": True,
        },
        "files": file_results,
    }
    if is_admin:
        response["analysis"].update({"global_remaining_bytes": global_remaining, "filesystem_free_bytes": filesystem_free})
    return JSONResponse(response)


@app.post("/api/library/import")
async def api_library_import(request: Request, files: list[UploadFile] = File(...), skip_filename_conflicts: bool = False, collection_id: str | None = None):
    user_id = _effective_user_id(request)
    target_collection_id = str(collection_id or f"private:{user_id}")
    if not database.owned_collection(_database_path(), user_id, target_collection_id):
        raise HTTPException(status_code=403, detail={"code": "collection_write_forbidden", "message": "Choose a collection that belongs to your account."})
    if not files:
        raise HTTPException(status_code=400, detail={"code": "import_files_required", "message": "Choose one or more audio files."})
    allowed_extensions = {".mp3", ".m4a", ".aac", ".flac", ".wav", ".ogg", ".opus", ".aiff", ".aif", ".wma"}
    temp_paths = []
    uncommitted_media_paths: set[str] = set()
    reserved_storage_hashes: set[str] = set()
    import_lock_token = None
    while import_lock_token is None:
        import_lock_token = database.acquire_storage_import_lock(_database_path(), user_id)
        if import_lock_token is None:
            await asyncio.sleep(0.05)
    try:
        _cleanup_abandoned_import_staging_files()
        state = database.load_state(_database_path())
        if state is None:
            load_library()
            state = database.load_state(_database_path()) or {}
        catalog = state.setdefault("catalog", {}).setdefault("songs", {})
        users = state.setdefault("users", {})
        user = users.setdefault(user_id, {"username": "owner" if user_id == DEFAULT_USER_ID else user_id, "role": "admin" if user_id == DEFAULT_USER_ID else "user", "playlists": {}, "local_playlists": {}})
        libraries = state.setdefault("user_libraries", {})
        membership = set(str(value) for value in libraries.get(user_id, []))
        user_states = state.setdefault("user_track_states", {}).setdefault(user_id, {})
        imported = []
        already_present = []
        imported_count = 0
        skipped_duplicates = 0
        skipped_filename_conflicts = 0
        added_to_collection = 0
        imported_hashes: set[str] = set()
        imported_track_ids_by_hash: dict[str, str] = {}
        original_names = database.user_track_original_filenames(_database_path(), user_id)
        all_collection_memberships = state.get("user_collection_memberships")
        if not isinstance(all_collection_memberships, dict):
            all_collection_memberships = {}
            state["user_collection_memberships"] = all_collection_memberships
        collection_memberships = all_collection_memberships.get(user_id)
        if not isinstance(collection_memberships, dict):
            collection_memberships = {}
            all_collection_memberships[user_id] = collection_memberships
        if user_id == DEFAULT_USER_ID and not database.accessible_track_sources(_database_path(), user_id):
            exclusions_by_user = state.get("legacy_catalog_exclusions")
            exclusions = exclusions_by_user.get(user_id, []) if isinstance(exclusions_by_user, dict) else []
            membership.update(set(str(source_id) for source_id in catalog) - set(str(value) for value in exclusions))
        target_source_ids = set(database.collection_track_sources(_database_path(), user_id).get(target_collection_id, []))
        imported_filename_keys = {
            _import_filename_key(original_names.get(track_id) or str(catalog.get(track_id, {}).get("filename") or ""))
            for track_id in target_source_ids
            if isinstance(catalog.get(track_id), dict)
        }
        total_bytes = 0
    except Exception:
        database.release_storage_import_lock(_database_path(), import_lock_token)
        raise
    try:
        for upload in files:
            original_name = os.path.basename((upload.filename or "audio").replace("\\", "/"))
            extension = os.path.splitext(original_name)[1].lower()
            if extension not in allowed_extensions:
                raise HTTPException(status_code=415, detail={"code": "audio_format_unsupported", "message": f"Unsupported audio format: {extension or 'unknown'}"})
            # Keep staging on the media volume so promotion with os.replace is atomic.
            temp_path = os.path.join(SONGS_DIR, f".import-{uuid.uuid4().hex}.tmp")
            temp_paths.append(temp_path)
            digest = hashlib.sha256()
            size = 0
            with open(temp_path, "wb") as destination:
                while True:
                    chunk = await upload.read(1024 * 1024)
                    if not chunk:
                        break
                    size += len(chunk)
                    total_bytes += len(chunk)
                    if size > 250 * 1024 * 1024 or total_bytes > 1_000 * 1024 * 1024:
                        raise HTTPException(status_code=413, detail={"code": "import_too_large", "message": "Each file is limited to 250 MB and each import to 1 GB."})
                    if len(chunk) > shutil.disk_usage(SONGS_DIR).free:
                        raise HTTPException(status_code=507, detail={"code": "filesystem_storage_full", "message": "The server's music storage volume does not have enough free space to stage this import."})
                    digest.update(chunk)
                    destination.write(chunk)
            digest_hex = digest.hexdigest()
            if digest_hex not in imported_hashes:
                try:
                    reservation = database.reserve_media_import(_database_path(), user_id, digest_hex, size)
                    if reservation == "wait":
                        deadline = time.monotonic() + 7200
                        while reservation == "wait" and time.monotonic() < deadline:
                            await asyncio.sleep(0.1)
                            reservation = database.reserve_media_import(_database_path(), user_id, digest_hex, size)
                        if reservation == "wait":
                            raise HTTPException(status_code=409, detail={"code": "storage_import_in_progress", "message": "An identical file import is still in progress. Please retry after it finishes."})
                    if reservation == "reserved":
                        reserved_storage_hashes.add(digest_hex)
                except database.StorageLimitExceeded as exc:
                    message = "The global server music storage limit would be exceeded." if exc.limit == "global_storage_limit_exceeded" else "Your account's additional storage allowance would be exceeded."
                    raise HTTPException(status_code=413, detail={"code": exc.limit, "message": message,
                        "used_bytes": exc.used_bytes, "requested_bytes": exc.requested_bytes, "limit_bytes": exc.limit_bytes}) from exc
            existing_media = database.get_media_by_sha256(_database_path(), digest_hex)
            if digest_hex in imported_hashes:
                existing_track_id = imported_track_ids_by_hash.get(digest_hex)
                if existing_track_id:
                    existing_song = catalog.get(existing_track_id) if isinstance(catalog.get(existing_track_id), dict) else {}
                    already_present.append({"track_id": existing_track_id, "title": str(existing_song.get("title") or ""),
                                            "artist": str(existing_song.get("artist") or ""), "sha256": digest_hex, "bytes": size})
                os.remove(temp_path)
                temp_paths.remove(temp_path)
                skipped_duplicates += 1
                continue
            existing_user_source = database.owned_media_source(_database_path(), user_id, digest_hex)
            if existing_user_source:
                if existing_user_source in target_source_ids:
                    existing_song = catalog.get(existing_user_source) if isinstance(catalog.get(existing_user_source), dict) else {}
                    already_present.append({"track_id": existing_user_source, "title": str(existing_song.get("title") or ""),
                                            "artist": str(existing_song.get("artist") or ""), "sha256": digest_hex, "bytes": size})
                    imported_hashes.add(digest_hex)
                    imported_track_ids_by_hash[digest_hex] = existing_user_source
                    os.remove(temp_path)
                    temp_paths.remove(temp_path)
                    skipped_duplicates += 1
                    continue
            filename_key = _import_filename_key(original_name)
            if skip_filename_conflicts and filename_key in imported_filename_keys:
                os.remove(temp_path)
                temp_paths.remove(temp_path)
                skipped_filename_conflicts += 1
                continue
            if existing_user_source:
                membership.add(existing_user_source)
                libraries[user_id] = sorted(membership)
                memberships = collection_memberships.get(existing_user_source)
                if not isinstance(memberships, list):
                    memberships = [f"private:{user_id}"]
                    collection_memberships[existing_user_source] = memberships
                if target_collection_id not in memberships:
                    memberships.append(target_collection_id)
                target_source_ids.add(existing_user_source)
                imported.append({"track_id": existing_user_source, "added_existing_media": True})
                imported_hashes.add(digest_hex)
                imported_track_ids_by_hash[digest_hex] = existing_user_source
                imported_filename_keys.add(filename_key)
                added_to_collection += 1
                os.remove(temp_path)
                temp_paths.remove(temp_path)
                continue
            if existing_media:
                filename = str(existing_media["storage_key"])
                managed_path = os.path.abspath(os.path.join(SONGS_DIR, filename))
                if os.path.commonpath((os.path.abspath(SONGS_DIR), managed_path)) == os.path.abspath(SONGS_DIR) and os.path.isfile(managed_path):
                    os.remove(temp_path)
                    temp_paths.remove(temp_path)
                else:
                    existing_media = None
            if not existing_media:
                filename = f"{digest_hex}{extension}"
                destination = os.path.join(SONGS_DIR, filename)
                if os.path.exists(destination):
                    os.remove(temp_path)
                else:
                    os.replace(temp_path, destination)
                    uncommitted_media_paths.add(destination)
                temp_paths.remove(temp_path)

            filename_artist, filename_title = _filename_metadata_fallback(original_name)
            title = filename_title
            artist = filename_artist
            album = ""
            duration_seconds = 0
            try:
                from mutagen import File as MutagenFile
                audio_path = os.path.join(SONGS_DIR, filename)
                audio = MutagenFile(audio_path, easy=True)
                if audio is None:
                    # Mutagen does not provide a parser for every supported format
                    # (notably RIFF/WAVE). Validate those with the strict signature
                    # and structural fallback instead of rejecting valid audio.
                    storage_extension = os.path.splitext(filename)[1].lower() or extension
                    title, artist, album, duration_seconds = _fallback_audio_check(audio_path, storage_extension, title)
                else:
                    tags = audio.tags or {}
                    storage_extension = os.path.splitext(filename)[1].lower() or extension
                    wave_info = _read_wave_info_tags(audio_path) if storage_extension == ".wav" else {}
                    title = str((tags.get("title") or [wave_info.get("title") or filename_title])[0]).strip() or filename_title
                    artist = str((tags.get("artist") or [wave_info.get("artist") or filename_artist])[0]).strip() or filename_artist
                    album = str((tags.get("album") or [wave_info.get("album") or ""])[0])
                    duration_seconds = int(float(getattr(audio.info, "length", 0) or 0))
            except ImportError:
                storage_extension = os.path.splitext(filename)[1].lower() or extension
                title, artist, album, duration_seconds = _fallback_audio_check(os.path.join(SONGS_DIR, filename), storage_extension, title)
            except HTTPException:
                raise
            except Exception as exc:
                raise HTTPException(status_code=415, detail={"code": "audio_unreadable", "message": f"Could not read audio file: {original_name}"}) from exc
            if not artist:
                artist = filename_artist
            if not title:
                title = filename_title
            artwork_filename = ""
            artwork_mime = ""
            artwork = _extract_embedded_artwork(os.path.join(SONGS_DIR, filename))
            if artwork:
                artwork_data, artwork_mime = artwork
                artwork_hash = hashlib.sha256(artwork_data).hexdigest()
                artwork_extension = {"image/jpeg": ".jpg", "image/png": ".png", "image/gif": ".gif", "image/webp": ".webp"}[artwork_mime]
                artwork_directory = os.path.join(SONGS_DIR, ".artwork")
                os.makedirs(artwork_directory, exist_ok=True)
                artwork_filename = os.path.join(".artwork", f"{artwork_hash}{artwork_extension}")
                artwork_path = os.path.join(SONGS_DIR, artwork_filename)
                if not os.path.exists(artwork_path):
                    with open(artwork_path, "xb") as artwork_file:
                        artwork_file.write(artwork_data)
                    uncommitted_media_paths.add(artwork_path)
            track_id = uuid.uuid4().hex
            added_at = now_iso()
            catalog[track_id] = {
                "title": title, "artist": artist, "album": album, "filename": filename,
                "duration_seconds": duration_seconds, "added_at": added_at, "playlists": [],
                "play_count": 0, "last_played_at": "", "favorite": False,
                "title_override": None, "original_title": title,
                "artwork_filename": artwork_filename, "artwork_mime": artwork_mime,
            }
            membership.add(track_id)
            user_states[track_id] = {"favorite": False, "title_override": None, "play_count": 0, "last_played_at": "", "original_filename": original_name}
            collection_memberships[track_id] = [target_collection_id]
            target_source_ids.add(track_id)
            imported.append({"track_id": track_id, "title": title, "artist": artist, "filename": filename, "sha256": digest_hex, "bytes": size})
            imported_hashes.add(digest_hex)
            imported_track_ids_by_hash[digest_hex] = track_id
            imported_filename_keys.add(filename_key)
            imported_count += 1
        libraries[user_id] = sorted(membership)
        state["version"] = LIBRARY_SCHEMA_VERSION
        database.save_state(_database_path(), state, SONGS_DIR, DEFAULT_USER_ID, changed_by=user_id,
                            contributed_media_hashes=reserved_storage_hashes)
        uncommitted_media_paths.clear()
    finally:
        database.release_storage_reservations(_database_path(), reserved_storage_hashes)
        database.release_storage_import_lock(_database_path(), import_lock_token)
        for temp_path in temp_paths:
            try:
                os.remove(temp_path)
            except OSError:
                pass
        for media_path in uncommitted_media_paths:
            try:
                os.remove(media_path)
            except OSError:
                pass
        for upload in files:
            await upload.close()
    return JSONResponse({"ok": True, "imported_count": imported_count, "skipped_duplicates": skipped_duplicates,
                         "added_to_collection_count": added_to_collection,
                         "skipped_filename_conflicts": skipped_filename_conflicts, "imported": imported,
                         "already_present": already_present})


@app.get("/api/library/import-roots")
def api_library_import_roots(request: Request):
    _effective_user_id(request)
    roots = []
    for configured in getattr(config, "MUSIC_IMPORT_ROOTS", []):
        root = os.path.realpath(os.path.abspath(configured))
        if not os.path.isdir(root):
            continue
        root_id = hashlib.sha256(os.path.normcase(root).encode("utf-8")).hexdigest()[:16]
        roots.append({"id": root_id, "name": os.path.basename(root) or root})
    return JSONResponse({"roots": roots})


@app.post("/api/library/import-folders/{root_id}")
async def api_library_import_folder(root_id: str, request: Request, skip_filename_conflicts: bool = False, collection_id: str | None = None):
    user_id = _effective_user_id(request)
    target_collection_id = str(collection_id or f"private:{user_id}")
    if not database.owned_collection(_database_path(), user_id, target_collection_id):
        raise HTTPException(status_code=403, detail={"code": "collection_write_forbidden", "message": "Choose a collection that belongs to your account."})
    roots = []
    for configured in getattr(config, "MUSIC_IMPORT_ROOTS", []):
        root = os.path.realpath(os.path.abspath(configured))
        if os.path.isdir(root):
            candidate_id = hashlib.sha256(os.path.normcase(root).encode("utf-8")).hexdigest()[:16]
            roots.append((candidate_id, root))
    root = next((path for candidate_id, path in roots if candidate_id == root_id), None)
    if not root:
        raise HTTPException(status_code=404, detail={"code": "import_root_not_found", "message": "Configured import folder not found."})
    uploads = []
    allowed_extensions = {".mp3", ".m4a", ".aac", ".flac", ".wav", ".ogg", ".opus", ".aiff", ".aif", ".wma"}
    try:
        for current, dirs, names in os.walk(root, followlinks=False):
            dirs[:] = [name for name in dirs if not os.path.islink(os.path.join(current, name))]
            for name in names:
                path = os.path.join(current, name)
                if os.path.islink(path) or not os.path.isfile(path):
                    continue
                resolved = os.path.realpath(path)
                if os.path.commonpath((root, resolved)) != root:
                    continue
                if os.path.splitext(name)[1].lower() not in allowed_extensions:
                    continue
                uploads.append(UploadFile(filename=name, file=open(resolved, "rb")))
                if len(uploads) > 5000:
                    raise HTTPException(status_code=413, detail={"code": "import_folder_too_many_files", "message": "A folder scan is limited to 5,000 files."})
        if not uploads:
            return JSONResponse({"ok": True, "imported_count": 0, "skipped_duplicates": 0, "added_to_collection_count": 0, "skipped_filename_conflicts": 0, "imported": []})
        return await api_library_import(request, uploads, skip_filename_conflicts, collection_id)
    except Exception:
        for upload in uploads:
            if not upload.file.closed:
                upload.file.close()
        raise


@app.get('/api/health')
def api_health(request: Request):
    has_ffmpeg = shutil.which("ffmpeg") is not None
    payload = {
        "has_ffmpeg": has_ffmpeg,
        # Backward-compatible alias for older frontend checks.
        "ffmpeg_found": has_ffmpeg,
        "mode": config.MODE,
        "token_required": AuthService.token_required(),
        "account_authentication_required": True,
        "range_streaming_enabled": True,
        "enforce_https_in_remote": config.ENFORCE_HTTPS_IN_REMOTE,
        "api_contract_version": API_CONTRACT_VERSION,
    }
    try:
        _require_admin(request)
    except HTTPException:
        pass
    else:
        payload.update({
            "library_path": LIBRARY_PATH,
            "database_path": _database_path(),
            "songs_dir": SONGS_DIR,
            "data_root": DATA_ROOT,
            "media_root": SONGS_DIR,
            "backup_root": config.BACKUP_ROOT,
            "temp_root": config.TEMP_ROOT,
            "lan_mode": config.LAN_MODE,
            "bind_host": config.APP_BIND_HOST,
            "port": config.APP_PORT,
            "trust_proxy_headers": config.TRUST_PROXY_HEADERS,
            "migration_report": LAST_MIGRATION_REPORT,
        })
    return JSONResponse(payload)


@app.get('/api/system/info')
def api_system_info(request: Request):
    _require_admin(request)
    return JSONResponse({
        "app": "personal-music-platform",
        "api_contract_version": API_CONTRACT_VERSION,
        "has_ffmpeg": shutil.which("ffmpeg") is not None,
        "mode": config.MODE,
        "bind_host": config.APP_BIND_HOST,
        "port": config.APP_PORT,
        "user_id": _effective_user_id(request),
        "token_required": AuthService.token_required(),
        "account_authentication_required": True,
        "paths": {
            "data_root": DATA_ROOT,
            "media_root": SONGS_DIR,
            "backup_root": config.BACKUP_ROOT,
            "temp_root": config.TEMP_ROOT,
            "library_path": LIBRARY_PATH,
            "database_path": _database_path(),
        },
        "capabilities": {
            "range_streaming": True,
            "schema_version": LIBRARY_SCHEMA_VERSION,
            "canonical_storage": True,
            "multi_user_internal_ready": True,
            "trust_proxy_headers": config.TRUST_PROXY_HEADERS,
            "enforce_https_in_remote": config.ENFORCE_HTTPS_IN_REMOTE,
        },
    })


@app.get("/api/storage")
def api_storage_usage(request: Request):
    user_id = _effective_user_id(request)
    is_admin = getattr(request.state, "role", "") == "admin"
    return JSONResponse(database.storage_snapshot(_database_path(), SONGS_DIR, user_id, is_admin))


@app.put("/api/storage/limits")
async def api_storage_limits_update(request: Request):
    _require_admin(request)
    payload = await request.json()
    if not isinstance(payload, dict) or "global_limit_bytes" not in payload:
        raise HTTPException(status_code=400, detail={"code": "invalid_storage_limits", "message": "Provide the global storage limit in bytes or null for unlimited."})

    def parse_limit(value, field):
        if value is None:
            return None
        if isinstance(value, bool) or not isinstance(value, int) or value < 0 or value > 9_223_372_036_854_775_807:
            raise HTTPException(status_code=400, detail={"code": "invalid_storage_limits", "message": f"{field} must be a non-negative integer byte count or null for unlimited."})
        return value

    global_limit = parse_limit(payload.get("global_limit_bytes"), "global_limit_bytes")
    raw_accounts = payload.get("account_limits", {})
    if not isinstance(raw_accounts, dict):
        raise HTTPException(status_code=400, detail={"code": "invalid_storage_limits", "message": "account_limits must be an object keyed by account ID."})
    account_limits = {str(user_id): parse_limit(limit, f"account_limits.{user_id}") for user_id, limit in raw_accounts.items()}
    lock_token = None
    while lock_token is None:
        lock_token = database.acquire_storage_import_lock(_database_path(), _effective_user_id(request))
        if lock_token is None:
            await asyncio.sleep(0.05)
    try:
        try:
            database.update_storage_limits(_database_path(), global_limit, account_limits)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail={"code": "storage_account_not_found", "message": "A storage limit references an unknown account."}) from exc
        return JSONResponse(database.storage_snapshot(_database_path(), SONGS_DIR, _effective_user_id(request), True))
    finally:
        database.release_storage_import_lock(_database_path(), lock_token)


@app.get("/api/contract-version")
def api_contract_version(request: Request):
    return JSONResponse({
        "api_contract_version": API_CONTRACT_VERSION,
        "schema_version": LIBRARY_SCHEMA_VERSION,
        "mode": config.MODE,
        "user_id": _effective_user_id(request),
        "capabilities": {
            "range_streaming": True,
            "canonical_storage": True,
            "structured_errors": True,
            "release_gates_endpoint": True,
            "backup_restore": True,
            "session_revocation": True,
        },
    })


@app.get('/api/release-gates')
def api_release_gates(request: Request):
    has_ffmpeg = shutil.which("ffmpeg") is not None
    paths = {
        "data_root": DATA_ROOT,
        "media_root": SONGS_DIR,
        "backup_root": config.BACKUP_ROOT,
        "temp_root": config.TEMP_ROOT,
    }
    path_checks = {k: (os.path.isdir(v) and os.access(v, os.R_OK | os.W_OK)) for k, v in paths.items()}
    gates = {
        "storage_roots_ready": all(path_checks.values()),
        "canonical_schema_enabled": True,
        "account_authentication_required": True,
        "range_streaming_enabled": True,
        "error_contract_enabled": True,
        "request_id_header_enabled": True,
        "jobs_alias_compat_enabled": True,
    }
    return JSONResponse({
        "mode": config.MODE,
        "user_id": _effective_user_id(request),
        "ffmpeg_available": has_ffmpeg,
        "paths": paths,
        "path_checks": path_checks,
        "gates": gates,
        "all_gates_green": all(bool(v) for v in gates.values()),
        "migration_report": LAST_MIGRATION_REPORT,
    })


@app.post("/api/backup")
def api_backup(request: Request):
    _require_admin(request)
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    os.makedirs(config.BACKUP_ROOT, exist_ok=True)
    ts = time.strftime("%Y%m%d_%H%M%S", time.localtime())
    backup_name = f"library_backup_{ts}.json"
    backup_path = os.path.join(config.BACKUP_ROOT, backup_name)

    canonical = _legacy_view_to_canonical(lib, user_id)
    payload = {
        "meta": {
            "created_at": now_iso(),
            "schema_version": LIBRARY_SCHEMA_VERSION,
            "mode": config.MODE,
            "user_id": user_id,
        },
        "library": canonical,
    }
    with open(backup_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2)

    size = os.path.getsize(backup_path)
    return JSONResponse({
        "ok": True,
        "backup_file": backup_name,
        "backup_path": backup_path,
        "size_bytes": size,
        "sha256": _sha256_file(backup_path),
    })


@app.get("/api/backups")
def api_backups(request: Request):
    _require_admin(request)
    items = []
    for p in sorted(glob.glob(os.path.join(config.BACKUP_ROOT, "library_backup_*.json")), reverse=True):
        try:
            stat = os.stat(p)
            items.append({
                "file": os.path.basename(p),
                "path": p,
                "size_bytes": int(stat.st_size),
                "modified_at": time.strftime('%Y-%m-%dT%H:%M:%S', time.localtime(stat.st_mtime)),
            })
        except OSError:
            continue
    return JSONResponse(items[:50])


@app.post("/api/restore")
def api_restore(request: Request, payload: dict = Body(...)):
    _require_admin(request)
    user_id = _effective_user_id(request)
    backup_file = str((payload or {}).get("backup_file") or "").strip()
    if not backup_file:
        raise HTTPException(status_code=400, detail={"code": "backup_file_required", "message": "Missing backup_file"})
    if "/" in backup_file or "\\" in backup_file:
        raise HTTPException(status_code=400, detail={"code": "backup_file_invalid", "message": "Invalid backup file"})

    backup_path = os.path.join(config.BACKUP_ROOT, backup_file)
    if not os.path.exists(backup_path):
        raise HTTPException(status_code=404, detail={"code": "backup_not_found", "message": "Backup file not found"})

    try:
        with open(backup_path, "r", encoding="utf-8") as f:
            raw = json.load(f)
    except (OSError, json.JSONDecodeError):
        raise HTTPException(status_code=400, detail={"code": "backup_invalid_json", "message": "Backup JSON is invalid"})

    lib = raw.get("library") if isinstance(raw, dict) else None
    if not isinstance(lib, dict):
        raise HTTPException(status_code=400, detail={"code": "backup_invalid_shape", "message": "Backup payload is invalid"})

    view = _canonical_to_legacy_view(lib, user_id)
    CatalogService.save_user_library(view, user_id)
    return JSONResponse({
        "ok": True,
        "restored_from": backup_file,
        "sha256": _sha256_file(backup_path),
    })








@app.get('/api/playlists')
def api_playlists(request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    playlists = []
    preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
    shared_pins = set(item for item in preferences.get("shared_playlist_pins", []) if isinstance(item, str))

    owners = _playlist_owner_index()
    usernames = {str(user["id"]): str(user["username"]) for user in database.list_users(_database_path())}
    for owner_id, owner in owners.items():
        if not isinstance(owner, dict):
            continue
        if owner_id != user_id and not _playlist_owner_active(str(owner_id)):
            continue
        for key, playlist_type in (("local_playlists", "local"), ("playlists", "imported")):
            values = owner.get(key) if isinstance(owner.get(key), dict) else {}
            for pid, pdata in values.items():
                if not isinstance(pdata, dict) or (owner_id != user_id and _playlist_visibility(pdata) != "shared"):
                    continue
                if key == "playlists":
                    playlist_type = str(pdata.get("source") or "imported")
                    if str(pid).startswith("legacy:"):
                        playlist_type = "legacy"
                    elif playlist_type in {"spotify", "youtube"}:
                        playlist_type = "imported"
                track_ids = [str(track_id) for track_id in (pdata.get("video_ids") or []) if isinstance(track_id, str) and track_id in (lib.get("songs") or {})] if owner_id == user_id else _accessible_playlist_track_ids(user_id, pdata)
                if owner_id != user_id and not track_ids:
                    continue
                is_owner = owner_id == user_id
                playlists.append({
                    "type": playlist_type,
                    "id": str(pid),
                    "name": str(pdata.get("name") or pid),
                    "count": len(track_ids),
                    "pinned": bool((pdata.get("pinned") or False) if is_owner else str(pid) in shared_pins),
                    "updated_at": str(pdata.get("updated_at") or ""),
                    "owner_user_id": str(owner_id),
                    "owner_username": usernames.get(str(owner_id), ""),
                    "visibility": _playlist_visibility(pdata),
                    "is_owner": is_owner,
                })

    playlists.sort(key=lambda x: (0 if x.get("pinned") else 1, x["type"], x["name"].lower()))
    return JSONResponse(playlists)


@app.get('/api/songs')
def api_songs(request: Request):
    lib = CatalogService.load_user_library(_effective_user_id(request))
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict):
        songs = {}

    items = []
    for vid, data in songs.items():
        if not isinstance(data, dict):
            continue
        items.append({
            "video_id": str(vid),
            "title": str(data.get("title_override") or data.get("title") or vid),
            "artist": str(data.get("artist") or ""),
            "album": str(data.get("album") or ""),
            "thumbnail_url": str(data.get("thumbnail_url") or ""),
            "filename": str(data.get("filename") or ""),
            "added_at": str(data.get("added_at") or ""),
            "playlists": list(data.get("playlists") or []),
            "play_count": int(data.get("play_count") or 0),
            "last_played_at": str(data.get("last_played_at") or ""),
            "duration_seconds": int(data.get("duration_seconds") or 0),
            "favorite": bool(data.get("favorite") or False),
        })

    # Newest first; if missing added_at, fall back to empty string (sorts last).
    items.sort(key=lambda x: x.get("added_at") or "", reverse=True)
    return JSONResponse(items)


def _library_rule_rows(lib: dict, user_id: str) -> list[dict]:
    songs = lib.get("songs") if isinstance(lib.get("songs"), dict) else {}
    tags_by_track = lib.get("track_tags") if isinstance(lib.get("track_tags"), dict) else {}
    listening_by_track = database.track_listening_stats(_database_path(), user_id)
    playlist_ids_by_track: dict[str, list[str]] = {}
    for group in (lib.get("playlists") or {}, lib.get("local_playlists") or {}):
        if not isinstance(group, dict):
            continue
        for playlist_id, playlist in group.items():
            if not isinstance(playlist, dict):
                continue
            for track_id in playlist.get("video_ids") or []:
                if isinstance(track_id, str):
                    playlist_ids_by_track.setdefault(track_id, []).append(str(playlist_id))
    rows = []
    for track_id, song in songs.items():
        if not isinstance(song, dict):
            continue
        tags = tags_by_track.get(str(track_id), [])
        if not isinstance(tags, list):
            tags = []
        listening = listening_by_track.get(str(track_id), {})
        play_count = max(0, int(song.get("play_count") or 0), int(listening.get("starts") or 0))
        stored_last_played = str(song.get("last_played_at") or "")
        event_last_played = str(listening.get("last_played_at") or "")
        rows.append({
            "video_id": str(track_id),
            "title": str(song.get("title_override") or song.get("title") or track_id),
            "artist": str(song.get("artist") or ""),
            "album": str(song.get("album") or ""),
            "genre": str(song.get("genre") or ""),
            "duration_seconds": max(0, int(song.get("duration_seconds") or 0)),
            "added_at": str(song.get("added_at") or ""),
            "play_count": play_count,
            "skip_count": max(0, int(song.get("skip_count") or 0), int(listening.get("skips") or 0)),
            "last_played_at": max(stored_last_played, event_last_played),
            "favorite": bool(song.get("favorite")),
            "custom_tags": [str(tag) for tag in tags if isinstance(tag, str)],
            "playlist_ids": playlist_ids_by_track.get(str(track_id), []),
        })
    return rows


@app.get("/api/tags")
def api_list_tags(request: Request):
    lib = CatalogService.load_user_library(_effective_user_id(request))
    tags_by_track = lib.get("track_tags") if isinstance(lib.get("track_tags"), dict) else {}
    counts: dict[str, int] = {}
    for tags in tags_by_track.values():
        if isinstance(tags, list):
            for tag in set(str(item) for item in tags if isinstance(item, str)):
                counts[tag] = counts.get(tag, 0) + 1
    return JSONResponse([{"tag": tag, "track_count": count} for tag, count in sorted(counts.items(), key=lambda item: item[0].casefold())])


@app.put("/api/songs/{video_id}/tags")
def api_set_song_tags(request: Request, video_id: str, payload: dict = Body(...)):
    if not VIDEO_ID_RE.fullmatch(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})
    tags = _normalize_personal_tags(request, (payload or {}).get("tags"))
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    if video_id not in (lib.get("songs") or {}):
        _raise_not_found(request, "song_not_found", "Song not found", {"video_id": video_id})
    values = lib.get("track_tags") if isinstance(lib.get("track_tags"), dict) else {}
    lib["track_tags"] = values
    if tags:
        values[video_id] = tags
    else:
        values.pop(video_id, None)
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"video_id": video_id, "tags": tags})


def _normalize_personal_tags(request: Request, tags: object) -> list[str]:
    if not isinstance(tags, list) or len(tags) > 50:
        _raise_bad_request(request, "invalid_tags", "Provide up to 50 tags.")
    normalized = []
    seen = set()
    for raw in tags:
        if not isinstance(raw, str):
            _raise_bad_request(request, "invalid_tags", "Tags must be text.")
        tag = re.sub(r"\s+", " ", raw).strip()
        if not tag or len(tag) > 40:
            _raise_bad_request(request, "invalid_tags", "Tags must contain 1 to 40 characters.")
        key = tag.casefold()
        if key not in seen:
            normalized.append(tag)
            seen.add(key)
    return normalized


@app.put("/api/songs/tags/bulk")
def api_set_songs_tags_bulk(request: Request, payload: dict = Body(...)):
    values = payload or {}
    video_ids = values.get("video_ids")
    if not isinstance(video_ids, list) or not video_ids or len(video_ids) > 5000:
        _raise_bad_request(request, "invalid_video_ids", "Select between 1 and 5,000 tracks.")
    if any(not isinstance(video_id, str) or not VIDEO_ID_RE.fullmatch(video_id) for video_id in video_ids):
        _raise_bad_request(request, "invalid_video_ids", "One or more track identifiers are invalid.")
    video_ids = list(dict.fromkeys(video_ids))
    mode = values.get("mode")
    if not isinstance(mode, str) or mode not in {"add", "remove", "replace"}:
        _raise_bad_request(request, "invalid_tag_mode", "Choose add, remove, or replace.")
    tags = _normalize_personal_tags(request, values.get("tags"))
    if mode in {"add", "remove"} and not tags:
        _raise_bad_request(request, "invalid_tags", "Add or remove requires at least one tag.")

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    unknown = [video_id for video_id in video_ids if video_id not in songs]
    if unknown:
        _raise_not_found(request, "song_not_found", "One or more tracks are not in your library.", {"video_ids": unknown[:20]})
    tags_by_track = lib.get("track_tags") if isinstance(lib.get("track_tags"), dict) else {}
    lib["track_tags"] = tags_by_track
    for video_id in video_ids:
        current = tags_by_track.get(video_id, [])
        current = current if isinstance(current, list) else []
        if mode == "replace":
            updated = list(tags)
        elif mode == "add":
            updated = list(current)
            seen = {tag.casefold() for tag in updated if isinstance(tag, str)}
            for tag in tags:
                if tag.casefold() not in seen:
                    updated.append(tag)
                    seen.add(tag.casefold())
        else:
            remove = {tag.casefold() for tag in tags}
            updated = [tag for tag in current if isinstance(tag, str) and tag.casefold() not in remove]
        if len(updated) > 50:
            _raise_bad_request(request, "invalid_tags", "A track can have at most 50 personal tags.")
        if updated:
            tags_by_track[video_id] = updated
        else:
            tags_by_track.pop(video_id, None)
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"updated": len(video_ids), "video_ids": video_ids, "mode": mode})


@app.get("/api/preferences")
def api_get_preferences(request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
    sections = preferences.get("home_sections")
    if not isinstance(sections, list):
        sections = list(HOME_DEFAULT_SECTIONS)
    sections = [section for section in sections if section in HOME_SECTION_IDS]
    shortcuts = _effective_home_shortcuts(preferences, lib, user_id)
    return JSONResponse({"home_sections": sections, "home_shortcuts": shortcuts, "home_default_shortcuts": list(HOME_DEFAULT_SHORTCUTS), "home_rules": _effective_home_rules(preferences), "home_default_sections": list(HOME_DEFAULT_SECTIONS), "home_default_rules": _default_home_rules()})


@app.put("/api/preferences")
def api_set_preferences(request: Request, payload: dict = Body(...)):
    sections = (payload or {}).get("home_sections")
    if not isinstance(sections, list) or len(sections) > len(HOME_SECTION_IDS):
        _raise_bad_request(request, "invalid_home_sections", "Provide a list of supported Home sections.")
    if any(not isinstance(section, str) or section not in HOME_SECTION_IDS for section in sections):
        _raise_bad_request(request, "invalid_home_sections", "One or more Home sections are not supported.")
    if len(set(sections)) != len(sections):
        _raise_bad_request(request, "invalid_home_sections", "Home section choices must not contain duplicates.")
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
    preferences["home_sections"] = sections
    requested_shortcuts = (payload or {}).get("home_shortcuts")
    if "home_shortcuts" in (payload or {}):
        available_shortcuts = _available_home_shortcuts(lib, user_id)
        if not isinstance(requested_shortcuts, list) or len(requested_shortcuts) > HOME_SHORTCUT_LIMIT:
            _raise_bad_request(request, "invalid_home_shortcuts", f"Choose up to {HOME_SHORTCUT_LIMIT} Home shortcuts.")
        if any(not isinstance(shortcut, str) or shortcut not in available_shortcuts for shortcut in requested_shortcuts):
            _raise_bad_request(request, "invalid_home_shortcuts", "One or more Home shortcuts are unavailable to this account.")
        if len(set(requested_shortcuts)) != len(requested_shortcuts):
            _raise_bad_request(request, "invalid_home_shortcuts", "Home shortcuts must not contain duplicates.")
        preferences["home_shortcuts"] = requested_shortcuts
    requested_rules = (payload or {}).get("home_rules")
    if requested_rules is not None:
        if not isinstance(requested_rules, dict) or len(requested_rules) > len(HOME_RULE_SECTION_IDS):
            _raise_bad_request(request, "invalid_home_rules", "Home collection rules must be an object with supported section IDs.")
        # Store only overrides; defaults remain dynamic and can evolve independently.
        merged_rules = dict(preferences.get("home_rules") or {}) if isinstance(preferences.get("home_rules"), dict) else {}
        for section_id, rule_set in requested_rules.items():
            if section_id not in HOME_RULE_SECTION_IDS:
                _raise_bad_request(request, "invalid_home_rules", "One or more Home collection IDs are unsupported.")
            if rule_set is None:
                merged_rules.pop(section_id, None)
                continue
            try:
                merged_rules[section_id] = validate_rules(rule_set)
            except RuleValidationError as exc:
                _raise_bad_request(request, "invalid_home_rules", str(exc))
        preferences["home_rules"] = merged_rules
    lib["preferences"] = preferences
    CatalogService.save_user_library(lib, user_id)
    shortcuts = _effective_home_shortcuts(preferences, lib, user_id)
    return JSONResponse({"home_sections": sections, "home_shortcuts": shortcuts, "home_default_shortcuts": list(HOME_DEFAULT_SHORTCUTS), "home_rules": _effective_home_rules(preferences), "home_default_sections": list(HOME_DEFAULT_SECTIONS), "home_default_rules": _default_home_rules()})


@app.post("/api/library/query")
def api_library_query(request: Request, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    try:
        rows = evaluate_library_rules(_library_rule_rows(CatalogService.load_user_library(user_id), user_id), payload or {})
    except RuleValidationError as exc:
        _raise_bad_request(request, "invalid_library_rules", str(exc))
    return JSONResponse(rows)


@app.get("/api/smart-playlists")
def api_smart_playlists(request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    saved = lib.get("smart_playlists") if isinstance(lib.get("smart_playlists"), dict) else {}
    rows = _library_rule_rows(lib, user_id)
    response = []
    preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
    shared_pins = set(item for item in preferences.get("shared_playlist_pins", []) if isinstance(item, str))
    for playlist_id, playlist in saved.items():
        if not isinstance(playlist, dict):
            continue
        try:
            count = len(evaluate_library_rules(rows, playlist.get("rules") or {"logic": "and", "rules": []}))
        except RuleValidationError:
            count = 0
        response.append({"id": playlist_id, "name": str(playlist.get("name") or playlist_id), "count": count, "rules": playlist.get("rules") or {"logic": "and", "rules": []}, "pinned": bool(playlist.get("pinned")), "updated_at": str(playlist.get("updated_at") or ""), "owner_user_id": user_id, "owner_username": _playlist_owner_name(user_id), "visibility": _playlist_visibility(playlist), "is_owner": True})
    accessible = database.accessible_track_sources(_database_path(), user_id)
    viewer_track_ids = set((lib.get("songs") or {}).keys())
    owners = _playlist_owner_index()
    for owner_id, owner in owners.items():
        if owner_id == user_id or not isinstance(owner, dict) or not _playlist_owner_active(str(owner_id)):
            continue
        other = owner.get("smart_playlists") if isinstance(owner.get("smart_playlists"), dict) else {}
        for playlist_id, playlist in other.items():
            if not isinstance(playlist, dict) or _playlist_visibility(playlist) != "shared":
                continue
            owner_lib = CatalogService.load_user_library(str(owner_id))
            try:
                matched = evaluate_library_rules(_library_rule_rows(owner_lib, str(owner_id)), playlist.get("rules") or {"logic": "and", "rules": []})
                count = sum(1 for row in matched if str(row.get("video_id") or "") in accessible and str(row.get("video_id") or "") in viewer_track_ids)
            except RuleValidationError:
                count = 0
            if count == 0:
                continue
            response.append({"id": playlist_id, "name": str(playlist.get("name") or playlist_id), "count": count, "pinned": str(playlist_id) in shared_pins, "updated_at": str(playlist.get("updated_at") or ""), "owner_user_id": str(owner_id), "owner_username": _playlist_owner_name(str(owner_id)), "visibility": "shared", "is_owner": False})
    return JSONResponse(sorted(response, key=lambda row: row["name"].casefold()))


@app.post("/api/smart-playlists")
def api_smart_playlist_create(request: Request, payload: dict = Body(...)):
    name = str((payload or {}).get("name") or "").strip()
    if not name or len(name) > 100:
        _raise_bad_request(request, "invalid_smart_playlist_name", "Name must contain 1 to 100 characters.")
    try:
        rules = validate_rules((payload or {}).get("rules"))
    except RuleValidationError as exc:
        _raise_bad_request(request, "invalid_library_rules", str(exc))
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    saved = lib.setdefault("smart_playlists", {})
    playlist_id = f"sp_{uuid.uuid4().hex[:12]}"
    saved[playlist_id] = {"name": name, "rules": rules, "pinned": False, "visibility": "shared", "created_at": now_iso(), "updated_at": now_iso()}
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"id": playlist_id, "name": name}, status_code=201)


@app.patch("/api/smart-playlists/{playlist_id}")
def api_smart_playlist_update(request: Request, playlist_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    record = _playlist_record_for_viewer(request, "smart", playlist_id)
    requested_pin = (payload or {}).get("pinned")
    requested_visibility = (payload or {}).get("visibility")
    if record and record[0] != user_id:
        if isinstance(requested_pin, bool) and set(payload or {}) == {"pinned"}:
            preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
            pins = set(item for item in preferences.get("shared_playlist_pins", []) if isinstance(item, str))
            if requested_pin:
                pins.add(playlist_id)
            else:
                pins.discard(playlist_id)
            preferences["shared_playlist_pins"] = sorted(pins)
            lib["preferences"] = preferences
            CatalogService.save_user_library(lib, user_id)
            return JSONResponse({"ok": True, "pinned": requested_pin})
        _raise_not_found(request, "smart_playlist_not_found", "Smart playlist not found.")
    playlist = (lib.get("smart_playlists") or {}).get(playlist_id)
    if not isinstance(playlist, dict):
        _raise_not_found(request, "smart_playlist_not_found", "Smart playlist not found.")
    if "name" in (payload or {}):
        name = str(payload.get("name") or "").strip()
        if not name or len(name) > 100:
            _raise_bad_request(request, "invalid_smart_playlist_name", "Name must contain 1 to 100 characters.")
        playlist["name"] = name
    if "rules" in (payload or {}):
        try:
            playlist["rules"] = validate_rules(payload["rules"])
        except RuleValidationError as exc:
            _raise_bad_request(request, "invalid_library_rules", str(exc))
    if "pinned" in (payload or {}):
        if not isinstance(payload["pinned"], bool):
            _raise_bad_request(request, "invalid_smart_playlist_pin", "Pinned must be true or false.")
        playlist["pinned"] = payload["pinned"]
    if "visibility" in (payload or {}):
        if requested_visibility not in {"private", "shared"}:
            _raise_bad_request(request, "invalid_playlist_visibility", "Visibility must be shared or private.")
        playlist["visibility"] = requested_visibility
    playlist["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.delete("/api/smart-playlists/{playlist_id}")
def api_smart_playlist_delete(request: Request, playlist_id: str):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    saved = lib.get("smart_playlists") if isinstance(lib.get("smart_playlists"), dict) else {}
    if playlist_id not in saved:
        _raise_not_found(request, "smart_playlist_not_found", "Smart playlist not found.")
    del saved[playlist_id]
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.get("/api/smart-playlists/{playlist_id}/tracks")
def api_smart_playlist_tracks(request: Request, playlist_id: str):
    user_id = _effective_user_id(request)
    record = _playlist_record_for_viewer(request, "smart", playlist_id)
    if not record:
        _raise_not_found(request, "smart_playlist_not_found", "Smart playlist not found.")
    owner_id, playlist = record
    lib = CatalogService.load_user_library(owner_id)
    try:
        rows = evaluate_library_rules(_library_rule_rows(lib, owner_id), playlist.get("rules"))
    except RuleValidationError as exc:
        _raise_bad_request(request, "invalid_library_rules", str(exc))
    if owner_id != user_id:
        viewer_lib = CatalogService.load_user_library(user_id)
        songs = viewer_lib.get("songs") if isinstance(viewer_lib.get("songs"), dict) else {}
        allowed = database.accessible_track_sources(_database_path(), user_id) & set(songs)
        rows = [
            {"video_id": row["video_id"], "title": str((songs.get(row["video_id"]) or {}).get("title_override") or (songs.get(row["video_id"]) or {}).get("title") or row["video_id"]), "artist": str((songs.get(row["video_id"]) or {}).get("artist") or ""), "album": str((songs.get(row["video_id"]) or {}).get("album") or ""), "duration_seconds": int((songs.get(row["video_id"]) or {}).get("duration_seconds") or 0)}
            for row in rows if row.get("video_id") in allowed and isinstance(songs.get(row.get("video_id")), dict)
        ]
    return JSONResponse(rows)


@app.post("/api/smart-playlists/{playlist_id}/convert")
def api_smart_playlist_convert(request: Request, playlist_id: str, payload: dict | None = Body(default=None)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    playlist = (lib.get("smart_playlists") or {}).get(playlist_id)
    if not isinstance(playlist, dict):
        _raise_not_found(request, "smart_playlist_not_found", "Smart playlist not found.")
    try:
        rows = evaluate_library_rules(_library_rule_rows(lib, user_id), playlist.get("rules"))
    except RuleValidationError as exc:
        _raise_bad_request(request, "invalid_library_rules", str(exc))
    requested_name = str((payload or {}).get("name") or "").strip()
    if requested_name and len(requested_name) > 100:
        _raise_bad_request(request, "invalid_local_playlist_name", "Name must contain 1 to 100 characters.")
    local = lib.setdefault("local_playlists", {})
    manual_id = f"lp_{uuid.uuid4().hex[:10]}"
    manual_name = requested_name or str(playlist.get("name") or "Smart playlist")
    local[manual_id] = {"name": manual_name, "video_ids": [row["video_id"] for row in rows], "visibility": "shared", "created_at": now_iso(), "updated_at": now_iso()}
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"id": manual_id, "name": manual_name, "count": len(rows)}, status_code=201)


@app.patch('/api/playlists/{playlist_type}/{playlist_id}')
def api_playlist_rename(request: Request, playlist_type: str, playlist_id: str, payload: dict = Body(...)):
    name = (payload or {}).get("name")
    pin_value = (payload or {}).get("pinned")
    visibility = (payload or {}).get("visibility")
    has_name = isinstance(name, str) and bool(name.strip())
    has_pin = isinstance(pin_value, bool)
    has_visibility = isinstance(visibility, str)
    if not has_name and not has_pin and not has_visibility:
        _raise_bad_request(request, "missing_update_fields", "Missing update fields")

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    record = _playlist_record_for_viewer(request, playlist_type, playlist_id)
    if record and record[0] != user_id:
        if has_pin and not has_name and not has_visibility:
            preferences = lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {}
            pins = set(item for item in preferences.get("shared_playlist_pins", []) if isinstance(item, str))
            if pin_value:
                pins.add(playlist_id)
            else:
                pins.discard(playlist_id)
            preferences["shared_playlist_pins"] = sorted(pins)
            lib["preferences"] = preferences
            CatalogService.save_user_library(lib, user_id)
            return JSONResponse({"ok": True, "pinned": pin_value})
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})
    if playlist_type == "local":
        local = lib.get("local_playlists") or {}
        pdata = local.get(playlist_id)
        if not isinstance(pdata, dict):
            _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})
        if has_name:
            pdata["name"] = str(name).strip()
        if has_pin:
            pdata["pinned"] = pin_value
        if has_visibility:
            if visibility not in {"private", "shared"}:
                _raise_bad_request(request, "invalid_playlist_visibility", "Visibility must be shared or private.")
            pdata["visibility"] = visibility
        pdata["updated_at"] = now_iso()
        CatalogService.save_user_library(lib, user_id)
        return JSONResponse({"ok": True})

    playlists = lib.get("playlists") or {}
    pdata = playlists.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})
    if has_name:
        pdata["name"] = str(name).strip()
    if has_pin:
        pdata["pinned"] = pin_value
    if has_visibility:
        if visibility not in {"private", "shared"}:
            _raise_bad_request(request, "invalid_playlist_visibility", "Visibility must be shared or private.")
        pdata["visibility"] = visibility
    pdata["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.delete('/api/playlists/{playlist_type}/{playlist_id}')
def api_playlist_delete(request: Request, playlist_type: str, playlist_id: str):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)

    if playlist_type == "local":
        collection = lib.get("local_playlists") or {}
    else:
        collection = lib.get("playlists") or {}

    if playlist_id not in collection:
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})

    pdata = collection.get(playlist_id)
    deleted_playlist_video_ids = []
    if isinstance(pdata, dict):
        deleted_playlist_video_ids = [v for v in (pdata.get("video_ids") or []) if isinstance(v, str)]

    del collection[playlist_id]

    removed_song_refs = 0
    songs = lib.get("songs") or {}
    if isinstance(songs, dict):
        for data in songs.values():
            if not isinstance(data, dict):
                continue
            refs = list(data.get("playlists") or [])
            if playlist_id in refs:
                data["playlists"] = [p for p in refs if p != playlist_id]
                removed_song_refs += len(refs) - len(data["playlists"])

    referenced_after = set()
    for pdata in (lib.get("playlists") or {}).values():
        if not isinstance(pdata, dict):
            continue
        referenced_after.update(v for v in (pdata.get("video_ids") or []) if isinstance(v, str))
    for pdata in (lib.get("local_playlists") or {}).values():
        if not isinstance(pdata, dict):
            continue
        referenced_after.update(v for v in (pdata.get("video_ids") or []) if isinstance(v, str))

    deleted_songs = 0
    deleted_files = 0
    missing_files = 0
    if isinstance(songs, dict):
        for vid in sorted(set(deleted_playlist_video_ids)):
            if vid in referenced_after:
                continue
            if vid in songs:
                del songs[vid]
                deleted_songs += 1
            # Playlist cleanup removes the orphaned personal library entry;
            # permanent audio deletion is a separate administrator action.


    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({
        "ok": True,
        "removed_playlist": 1,
        "removed_song_refs": removed_song_refs,
        "deleted_songs": deleted_songs,
        "deleted_files": deleted_files,
        "missing_files": missing_files,
    })


def _filename_metadata_proposal(track_id: str, song: dict) -> dict:
    original_filename = str(song.get("original_filename") or "")
    fallback_artist, fallback_title = _filename_metadata_fallback(original_filename)
    stem = os.path.splitext(os.path.basename(original_filename))[0].strip()
    has_separator = bool(fallback_artist and fallback_title and " - " in stem)
    current_title = str(song.get("title_override") or song.get("title") or "").strip()
    current_artist = str(song.get("artist_override") or song.get("artist") or "").strip()
    title_missing = current_title.casefold() in {"", "unknown", "unknown title", "untitled track"}
    artist_missing = current_artist.casefold() in {"", "unknown", "unknown artist"}
    title_is_filename = current_title.casefold() == stem.casefold()
    suggested_title = None
    suggested_artist = None
    if not song.get("title_override") and has_separator and (title_missing or title_is_filename):
        suggested_title = fallback_title
    if not song.get("artist_override") and has_separator and artist_missing:
        suggested_artist = fallback_artist
    return {
        "track_id": track_id,
        "original_filename": original_filename,
        "current_title": current_title,
        "current_artist": current_artist,
        "suggested_title": suggested_title,
        "suggested_artist": suggested_artist,
        "reason": "filename_fallback" if suggested_title or suggested_artist else "no_safe_change",
    }


@app.post("/api/library/metadata/filename-preview")
async def api_filename_metadata_preview(request: Request):
    payload = await request.json()
    raw_ids = payload.get("track_ids") if isinstance(payload, dict) else None
    if not isinstance(raw_ids, list) or len(raw_ids) > 500 or any(not isinstance(value, str) for value in raw_ids):
        _raise_bad_request(request, "invalid_track_ids", "track_ids must be an array of at most 500 track IDs")
    lib = CatalogService.load_user_library(_effective_user_id(request))
    songs = lib.get("songs") if isinstance(lib.get("songs"), dict) else {}
    rows = [_filename_metadata_proposal(track_id, songs[track_id]) for track_id in dict.fromkeys(raw_ids) if isinstance(songs.get(track_id), dict)]
    return JSONResponse({"tracks": rows})


@app.post("/api/library/metadata/filename-apply")
async def api_filename_metadata_apply(request: Request):
    payload = await request.json()
    updates = payload.get("updates") if isinstance(payload, dict) else None
    if not isinstance(updates, list) or len(updates) > 500 or any(not isinstance(row, dict) or not isinstance(row.get("track_id"), str) for row in updates):
        _raise_bad_request(request, "invalid_metadata_updates", "updates must be an array of at most 500 track metadata choices")
    lib = CatalogService.load_user_library(_effective_user_id(request))
    songs = lib.get("songs") if isinstance(lib.get("songs"), dict) else {}
    applied = 0
    skipped = 0
    for update in updates:
        track_id = update["track_id"]
        song = songs.get(track_id)
        if not isinstance(song, dict):
            skipped += 1
            continue
        proposal = _filename_metadata_proposal(track_id, song)
        changed = False
        for field, override_key in (("title", "title_override"), ("artist", "artist_override")):
            chosen = update.get(field)
            suggested = proposal.get("suggested_" + field)
            if chosen is None:
                continue
            if not isinstance(chosen, str) or not suggested or chosen != suggested:
                skipped += 1
                continue
            song[override_key] = chosen
            song[field] = chosen
            changed = True
        applied += int(changed)
    if applied:
        CatalogService.save_user_library(lib, _effective_user_id(request))
    return JSONResponse({"applied": applied, "skipped": skipped})


@app.patch('/api/songs/{video_id}')
def api_song_patch(request: Request, video_id: str, payload: dict = Body(...)):
    if not VIDEO_ID_RE.match(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})

    values = payload if isinstance(payload, dict) else {}
    override = values.get("title_override")
    album_override = values.get("album_override")
    artist_override = values.get("artist_override")
    if "title_override" in values and override is not None and not isinstance(override, str):
        _raise_bad_request(request, "invalid_title_override", "title_override must be string or null")
    if "album_override" in values and album_override is not None and not isinstance(album_override, str):
        _raise_bad_request(request, "invalid_album_override", "album_override must be string or null")
    if "artist_override" in values and artist_override is not None and not isinstance(artist_override, str):
        _raise_bad_request(request, "invalid_artist_override", "artist_override must be string or null")
    if isinstance(override, str) and len(override.strip()) > 200:
        _raise_bad_request(request, "invalid_title_override", "title_override must be 200 characters or fewer")
    if isinstance(album_override, str) and len(album_override.strip()) > 200:
        _raise_bad_request(request, "invalid_album_override", "album_override must be 200 characters or fewer")
    if isinstance(artist_override, str) and len(artist_override.strip()) > 200:
        _raise_bad_request(request, "invalid_artist_override", "artist_override must be 200 characters or fewer")

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict) or video_id not in songs or not isinstance(songs[video_id], dict):
        _raise_not_found(request, "song_not_found", "Song not found", {"video_id": video_id})

    if "title_override" in values:
        if override is None or override.strip() == "":
            songs[video_id]["title_override"] = None
        else:
            songs[video_id]["title_override"] = override.strip()
            songs[video_id].setdefault("original_title", songs[video_id].get("title") or video_id)
    if "album_override" in values:
        songs[video_id]["album_override"] = album_override.strip() if isinstance(album_override, str) and album_override.strip() else None
        if not songs[video_id]["album_override"]:
            canonical = lib.get("_canonical") if isinstance(lib.get("_canonical"), dict) else {}
            base_song = ((canonical.get("catalog") or {}).get("songs") or {}).get(video_id)
            songs[video_id]["album"] = str((base_song or {}).get("album") or "")
    if "artist_override" in values:
        songs[video_id]["artist_override"] = artist_override.strip() if isinstance(artist_override, str) and artist_override.strip() else None
        if not songs[video_id]["artist_override"]:
            canonical = lib.get("_canonical") if isinstance(lib.get("_canonical"), dict) else {}
            base_song = ((canonical.get("catalog") or {}).get("songs") or {}).get(video_id)
            songs[video_id]["artist"] = str((base_song or {}).get("artist") or "")

    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True, "album_override": songs[video_id].get("album_override"), "artist_override": songs[video_id].get("artist_override")})


@app.post("/api/songs/metadata/bulk")
def api_songs_metadata_bulk(request: Request, payload: dict = Body(...)):
    values = payload if isinstance(payload, dict) else {}
    track_ids = values.get("video_ids")
    fields = values.get("fields")
    allowed = {"title_override", "artist_override", "album_override"}
    if not isinstance(track_ids, list) or not track_ids or len(track_ids) > 500 or any(not isinstance(track_id, str) or not VIDEO_ID_RE.fullmatch(track_id) for track_id in track_ids):
        _raise_bad_request(request, "invalid_metadata_tracks", "video_ids must contain 1 to 500 valid track IDs.")
    track_ids = list(dict.fromkeys(track_ids))
    if not isinstance(fields, dict) or not fields or set(fields) - allowed:
        _raise_bad_request(request, "invalid_metadata_fields", "Choose one or more supported metadata fields.")
    cleaned = {}
    for field, value in fields.items():
        if value is not None and not isinstance(value, str):
            _raise_bad_request(request, "invalid_metadata_value", f"{field} must be a string or null.")
        text = value.strip() if isinstance(value, str) else ""
        if len(text) > 200:
            _raise_bad_request(request, "invalid_metadata_value", f"{field} must be 200 characters or fewer.")
        cleaned[field] = text or None

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") if isinstance(lib.get("songs"), dict) else {}
    if any(track_id not in songs or not isinstance(songs.get(track_id), dict) for track_id in track_ids):
        _raise_not_found(request, "song_not_found", "One or more selected tracks are unavailable.")
    canonical = lib.get("_canonical") if isinstance(lib.get("_canonical"), dict) else {}
    canonical_data = canonical.get("catalog") if isinstance(canonical.get("catalog"), dict) else {}
    canonical_catalog = canonical_data.get("songs") if isinstance(canonical_data.get("songs"), dict) else {}
    for track_id in track_ids:
        song = songs[track_id]
        base_song = canonical_catalog.get(track_id)
        for field, value in cleaned.items():
            song[field] = value
            data_field = field.removesuffix("_override")
            if field == "title_override" and value:
                song.setdefault("original_title", song.get("title") or track_id)
            if value is None and data_field in {"artist", "album"}:
                song[data_field] = str((base_song or {}).get(data_field) or "")
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True, "updated_count": len(track_ids), "fields": sorted(cleaned)})


@app.patch('/api/songs/{video_id}/favorite')
def api_song_favorite(request: Request, video_id: str, payload: dict = Body(...)):
    if not VIDEO_ID_RE.match(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})

    value = (payload or {}).get("favorite")
    if not isinstance(value, bool):
        _raise_bad_request(request, "invalid_favorite_value", "favorite must be boolean")

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict) or video_id not in songs or not isinstance(songs[video_id], dict):
        _raise_not_found(request, "song_not_found", "Song not found", {"video_id": video_id})

    songs[video_id]["favorite"] = value
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True, "favorite": value})




@app.post('/api/playlists/{playlist_type}/{playlist_id}/remove-tracks')
def api_playlist_remove_tracks(request: Request, playlist_type: str, playlist_id: str, payload: dict = Body(...)):
    video_ids = (payload or {}).get("video_ids") or []
    if not isinstance(video_ids, list):
        _raise_bad_request(request, "invalid_video_ids", "video_ids must be a list")

    remove = set([v for v in video_ids if isinstance(v, str)])
    if not remove:
        return JSONResponse({"ok": True, "removed": 0})

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    if playlist_type == "local":
        local = lib.get("local_playlists") or {}
        pdata = local.get(playlist_id)
        if not isinstance(pdata, dict):
            _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})
        current = list(pdata.get("video_ids") or [])
        pdata["video_ids"] = [v for v in current if v not in remove]
        pdata["updated_at"] = now_iso()
        CatalogService.save_user_library(lib, user_id)
        return JSONResponse({"ok": True, "removed": len(current) - len(pdata["video_ids"])})

    playlists = lib.get("playlists") or {}
    pdata = playlists.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": playlist_type, "playlist_id": playlist_id})
    current = list(pdata.get("video_ids") or [])
    pdata["video_ids"] = [v for v in current if v not in remove]
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True, "removed": len(current) - len(pdata["video_ids"])})


@app.post('/api/songs/remove')
def api_songs_remove(request: Request, payload: dict = Body(...)):
    video_ids = (payload or {}).get("video_ids") or []
    mode = str((payload or {}).get("mode") or "library_only")
    if mode not in ("library_only", "delete_files"):
        _raise_bad_request(request, "invalid_remove_mode", "Invalid mode", {"mode": mode})
    user_id = _effective_user_id(request)
    if mode == "delete_files" and getattr(request.state, "role", "") != "admin":
        raise HTTPException(status_code=403, detail={"code": "admin_required", "message": "Only administrators can permanently delete audio files."})
    if not isinstance(video_ids, list):
        _raise_bad_request(request, "invalid_video_ids", "video_ids must be a list")

    # Legacy library identifiers may predate provider-shaped IDs. They are
    # never used as filesystem paths; physical paths come from the DB manifest.
    vids = list(dict.fromkeys(v for v in video_ids if isinstance(v, str)))
    if not vids:
        return JSONResponse({"ok": True, "removed": 0, "deleted_files": 0, "missing_files": 0})

    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict):
        songs = {}
        lib["songs"] = songs

    removed = 0
    removed_ids = []
    for vid in vids:
        if vid in songs:
            del songs[vid]
            removed += 1
            removed_ids.append(vid)

    # Remove from all imported and local playlists.
    for pid, pdata in (lib.get("playlists") or {}).items():
        if not isinstance(pdata, dict):
            continue
        cur = list(pdata.get("video_ids") or [])
        pdata["video_ids"] = [v for v in cur if v not in vids]

    for pid, pdata in (lib.get("local_playlists") or {}).items():
        if not isinstance(pdata, dict):
            continue
        cur = list(pdata.get("video_ids") or [])
        pdata["video_ids"] = [v for v in cur if v not in vids]
        pdata["updated_at"] = now_iso()

    if user_id == DEFAULT_USER_ID and removed_ids:
        canonical = lib.get("_canonical")
        if isinstance(canonical, dict):
            exclusions_by_user = canonical.get("legacy_catalog_exclusions")
            exclusions_by_user = dict(exclusions_by_user) if isinstance(exclusions_by_user, dict) else {}
            excluded = set(str(source_id) for source_id in (exclusions_by_user.get(user_id) or []))
            excluded.update(removed_ids)
            exclusions_by_user[user_id] = sorted(excluded)
            canonical["legacy_catalog_exclusions"] = exclusions_by_user
    CatalogService.save_user_library(lib, user_id)
    deleted_files = 0
    missing_files = 0
    if mode == "delete_files":
        for vid in vids:
            storage_key = database.release_unreferenced_media(_database_path(), vid)
            if not storage_key:
                continue
            path = os.path.abspath(os.path.join(SONGS_DIR, storage_key))
            root = os.path.abspath(SONGS_DIR)
            if os.path.commonpath((root, path)) != root:
                continue
            try:
                if os.path.isfile(path):
                    os.remove(path)
                    deleted_files += 1
                else:
                    missing_files += 1
            except OSError:
                missing_files += 1
    return JSONResponse({"ok": True, "removed": removed, "deleted_files": deleted_files, "missing_files": missing_files})


@app.post('/api/songs/{video_id}/clean-title')
def api_song_clean_title(request: Request, video_id: str, payload: dict = Body(...)):
    if not VIDEO_ID_RE.match(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})

    mode = str((payload or {}).get("mode") or "both")
    if mode not in ("strip_brackets", "shorten", "both"):
        _raise_bad_request(request, "invalid_clean_mode", "Invalid mode", {"mode": mode})

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict) or video_id not in songs or not isinstance(songs[video_id], dict):
        _raise_not_found(request, "song_not_found", "Song not found", {"video_id": video_id})

    base = songs[video_id].get("title_override") or songs[video_id].get("title") or video_id
    cleaned = _clean_title(str(base), mode)
    songs[video_id]["title_override"] = cleaned if cleaned else None
    songs[video_id].setdefault("original_title", songs[video_id].get("title") or video_id)
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True, "title_override": songs[video_id]["title_override"]})


@app.post('/api/songs/{video_id}/played')
def api_song_played(request: Request, video_id: str):
    if not VIDEO_ID_RE.match(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict) or video_id not in songs or not isinstance(songs[video_id], dict):
        _raise_not_found(request, "song_not_found", "Song not found", {"video_id": video_id})

    songs[video_id]["play_count"] = int(songs[video_id].get("play_count") or 0) + 1
    songs[video_id]["last_played_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    database.record_listening_event(_database_path(), user_id, video_id, songs[video_id]["last_played_at"])
    return JSONResponse({"ok": True})


@app.get("/api/stats/activity")
def api_stats_activity(request: Request, period: str = "30d"):
    if period not in {"30d", "12m", "all"}:
        raise HTTPException(status_code=400, detail="Choose 30d, 12m or all.")
    user_id = _effective_user_id(request)
    songs = CatalogService.songs(CatalogService.load_user_library(user_id))
    activity = database.listening_activity(_database_path(), user_id, period)
    tracks = []
    artists: dict[str, dict] = {}
    metrics = ("sessions", "listened_ms", "plays", "skips", "meaningful_plays")
    for row in activity.pop("tracks"):
        ids = [source for source in row["source_ids"] if isinstance(songs.get(source), dict)]
        if not ids:
            continue
        track_id = ids[0]
        song = songs[track_id]
        artist = str(song.get("artist") or "").strip() or "Unknown artist"
        title = str(song.get("title_override") or song.get("title") or track_id)
        item = {"video_id": track_id, "title": title, "artist": artist,
                "last_played_at": row["last_played_at"],
                **{metric: row[metric] for metric in metrics}}
        tracks.append(item)
        aggregate = artists.setdefault(artist, {"artist": artist, **dict.fromkeys(metrics, 0)})
        for metric in metrics:
            aggregate[metric] += row[metric]
    def rankings(rows):
        return {metric: sorted((row for row in rows if row[metric] > 0),
                               key=lambda row: (-row[metric], str(row.get("title") or row["artist"]).casefold()))[:10]
                for metric in ("listened_ms", "meaningful_plays", "plays")}
    activity["top_tracks"] = rankings(tracks)
    activity["top_artists"] = rankings(list(artists.values()))
    activity["recent"] = sorted((row for row in tracks if row["last_played_at"]),
                                key=lambda row: row["last_played_at"], reverse=True)[:20]
    return JSONResponse(activity)


@app.get('/api/stats')
def api_stats(request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    songs = lib.get("songs") or {}
    if not isinstance(songs, dict):
        songs = {}

    total_songs = 0
    total_duration = 0
    duration_known_tracks = 0
    duration_unknown_tracks = 0
    total_plays = 0
    favorite_songs = 0

    top_songs = []
    artist_counts = {}
    artist_listening = {}
    event_stats = database.track_listening_stats(_database_path(), user_id)

    for vid, data in songs.items():
        if not isinstance(data, dict):
            continue
        total_songs += 1
        listening = event_stats.get(str(vid), {})
        pc = max(0, int(data.get("play_count") or 0), int(listening.get("starts") or 0))
        ds = int(data.get("duration_seconds") or 0)
        if ds > 0:
            total_duration += ds
            duration_known_tracks += 1
        else:
            duration_unknown_tracks += 1
        total_plays += max(0, pc)
        if bool(data.get("favorite") or False):
            favorite_songs += 1

        title = str(data.get("title_override") or data.get("title") or vid)
        top_songs.append({
            "video_id": str(vid),
            "title": title,
            "play_count": pc,
            "listened_ms": event_stats.get(str(vid), {}).get("listened_ms", 0),
            "meaningful_plays": event_stats.get(str(vid), {}).get("meaningful_plays", 0),
        })

        artist = str(data.get("artist") or "").strip()
        if not artist:
            # Fallback heuristic: "Artist - Song" => Artist
            artist = "Unknown"
            if " - " in title:
                artist = title.split(" - ", 1)[0].strip() or "Unknown"
        artist_counts[artist] = artist_counts.get(artist, 0) + pc
        artist_metrics = artist_listening.setdefault(artist, {"listened_ms": 0, "meaningful_plays": 0})
        artist_metrics["listened_ms"] += event_stats.get(str(vid), {}).get("listened_ms", 0)
        artist_metrics["meaningful_plays"] += event_stats.get(str(vid), {}).get("meaningful_plays", 0)

    top_songs.sort(key=lambda x: x["play_count"], reverse=True)
    top_songs = top_songs[:10]

    top_artists = [{"artist": k, "play_count": v, **artist_listening.get(k, {})} for k, v in artist_counts.items()]
    top_artists.sort(key=lambda x: (x["play_count"], x["artist"]), reverse=True)
    top_artists = top_artists[:10]

    track_rows = []
    for track_id, data in songs.items():
        if not isinstance(data, dict):
            continue
        title = str(data.get("title_override") or data.get("title") or track_id)
        track_rows.append({
            "video_id": str(track_id),
            "title": title,
            "artist": str(data.get("artist") or "Unknown"),
            "play_count": max(0, int(data.get("play_count") or 0), int(event_stats.get(str(track_id), {}).get("starts") or 0)),
            "favorite": bool(data.get("favorite")),
            "last_played_at": max(str(data.get("last_played_at") or ""), str(event_stats.get(str(track_id), {}).get("last_played_at") or "")),
            "added_at": str(data.get("added_at") or ""),
        })
    recent = sorted((row for row in track_rows if row["last_played_at"]), key=lambda row: row["last_played_at"], reverse=True)[:20]
    frequent = sorted((row for row in track_rows if row["play_count"] > 0), key=lambda row: (row["play_count"], row["last_played_at"]), reverse=True)[:20]
    rarely_played = sorted((row for row in track_rows if 0 < row["play_count"] <= 2), key=lambda row: row["last_played_at"])[:20]
    forgotten_favorites = sorted((row for row in track_rows if row["favorite"] and (not row["last_played_at"] or row["last_played_at"] < time.strftime("%Y-%m-%d", time.gmtime(time.time() - 90 * 86400)))), key=lambda row: row["last_played_at"])[:20]
    unplayed = [row for row in track_rows if row["play_count"] == 0][:20]
    listening = database.listening_summary(_database_path(), user_id)
    home_rules = _effective_home_rules(lib.get("preferences") if isinstance(lib.get("preferences"), dict) else {})
    home_rows = _library_rule_rows(lib, user_id)
    evaluated_home = {
        section_id: evaluate_library_rules(home_rows, home_rules[section_id])
        for section_id in HOME_RULE_SECTION_IDS
    }
    home_collections = {section_id: rows[:8] for section_id, rows in evaluated_home.items()}
    home_collection_counts = {section_id: len(rows) for section_id, rows in evaluated_home.items()}

    return JSONResponse({
        "total_songs": total_songs,
        "total_duration_seconds": total_duration,
        "duration_known_tracks": duration_known_tracks,
        "duration_unknown_tracks": duration_unknown_tracks,
        "total_plays": total_plays,
        "favorite_songs": favorite_songs,
        "top_songs": top_songs,
        "top_artists": top_artists,
        **listening,
        "home_collections": home_collections,
        "home_collection_counts": home_collection_counts,
        "recently_played": recent,
        "frequently_played": frequent,
        "rarely_played": rarely_played,
        "forgotten_favorites": forgotten_favorites,
        "unplayed_tracks": unplayed,
    })


@app.get('/api/playlist/{playlist_type}/{playlist_id}')
def api_playlist(request: Request, playlist_type: str, playlist_id: str):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    record = _playlist_record_for_viewer(request, playlist_type, playlist_id)
    if not record:
        raise HTTPException(status_code=404, detail="Playlist not found")
    owner_id, pdata = record
    video_ids = list(pdata.get("video_ids") or []) if owner_id == user_id else _accessible_playlist_track_ids(user_id, pdata)
    name = str(pdata.get("name") or playlist_id)

    songs = CatalogService.songs(lib)
    tracks = []
    for vid in video_ids:
        s = songs.get(vid) if isinstance(songs, dict) else None
        if isinstance(s, dict):
            tracks.append({
                "video_id": vid,
                "title": s.get("title_override") or s.get("title") or vid,
                "artist": s.get("artist") or "",
                "album": s.get("album") or "",
                "thumbnail_url": s.get("thumbnail_url") or "",
                "duration_seconds": int(s.get("duration_seconds") or 0),
                "filename": s.get("filename") or f"{vid}.mp3",
                "favorite": bool(s.get("favorite") or False),
            })
        elif owner_id == user_id:
            tracks.append({
                "video_id": vid,
                "title": vid,
                "artist": "",
                "album": "",
                "thumbnail_url": "",
                "duration_seconds": 0,
                "filename": f"{vid}.mp3",
                "favorite": False,
            })
        # A listener sees only tracks present in their authorized library.

    return JSONResponse({
        "type": playlist_type,
        "id": playlist_id,
        "name": name,
        "video_ids": video_ids,
        "tracks": tracks,
        "owner_user_id": owner_id,
        "owner_username": _playlist_owner_name(owner_id),
        "visibility": _playlist_visibility(pdata),
        "is_owner": owner_id == user_id,
        "read_only": owner_id != user_id,
    })


class StreamingService:
    @staticmethod
    def resolve_song_path_for_user(user_id: str, video_id: str) -> tuple[str | None, str | None]:
        lib = CatalogService.load_user_library(user_id)
        songs = lib.get("songs") or {}
        filename = None
        reason = None
        if isinstance(songs, dict):
            entry = songs.get(video_id)
            if isinstance(entry, dict):
                filename = entry.get("filename")

        path = os.path.join(SONGS_DIR, filename) if isinstance(filename, str) and filename else None
        root = os.path.realpath(SONGS_DIR)
        resolved = os.path.realpath(path) if path else None
        try:
            if resolved and os.path.commonpath((root, resolved)) == root and os.path.isfile(resolved):
                return resolved, None
        except (OSError, ValueError):
            # A different-volume path or an inaccessible symlink is outside this media root.
            pass
        reason = "file_not_found"
        return None, reason

    @staticmethod
    def parse_range(range_header: str | None, file_size: int) -> tuple[int, int] | None:
        if not range_header:
            return None

        def invalid_range(message: str):
            raise HTTPException(
                status_code=416,
                detail={"code": "range_invalid", "message": message},
                headers={"Content-Range": f"bytes */{file_size}", "Accept-Ranges": "bytes"},
            )

        m = re.match(r"bytes=(\d*)-(\d*)$", range_header.strip())
        if not m:
            invalid_range("Invalid range header")
        start_s, end_s = m.group(1), m.group(2)
        if not start_s and not end_s:
            invalid_range("Invalid range bounds")

        try:
            if start_s:
                start = int(start_s)
                end = int(end_s) if end_s else file_size - 1
            else:
                # suffix range: bytes=-N
                suffix = int(end_s)
                if suffix <= 0:
                    invalid_range("Invalid suffix range")
                start = max(0, file_size - suffix)
                end = file_size - 1
        except ValueError:
            invalid_range("Invalid range bounds")
        if start < 0 or end < start or start >= file_size:
            invalid_range("Requested range not satisfiable")
        end = min(end, file_size - 1)
        return start, end


@app.get('/library/song/{video_id}')
def library_song(video_id: str, request: Request):
    if not VIDEO_ID_RE.match(video_id):
        _raise_bad_request(request, "invalid_video_id", "Invalid video id", {"video_id": video_id})

    user_id = getattr(request.state, "user_id", DEFAULT_USER_ID) or DEFAULT_USER_ID
    path, reason = StreamingService.resolve_song_path_for_user(user_id, video_id)
    if not path:
        raise HTTPException(status_code=404, detail={"code": reason or "song_not_found", "message": "Song not found", "video_id": video_id})

    filename = os.path.basename(path)
    media_type = mimetypes.guess_type(path)[0] or "application/octet-stream"
    file_size = os.path.getsize(path)
    byte_range = StreamingService.parse_range(request.headers.get("range"), file_size)
    headers = {"Accept-Ranges": "bytes"}
    if byte_range is None:
        return FileResponse(path, media_type=media_type, filename=filename, headers=headers)

    start, end = byte_range
    chunk_size = (end - start) + 1
    headers.update({
        "Content-Range": f"bytes {start}-{end}/{file_size}",
        "Content-Length": str(chunk_size),
    })

    def iter_file():
        with open(path, "rb") as f:
            f.seek(start)
            remaining = chunk_size
            while remaining > 0:
                data = f.read(min(64 * 1024, remaining))
                if not data:
                    break
                remaining -= len(data)
                yield data

    return StreamingResponse(iter_file(), status_code=206, media_type=media_type, headers=headers)


@app.get('/library/artwork/{video_id}')
def library_artwork(video_id: str, request: Request):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    song = (lib.get("songs") or {}).get(video_id)
    if not isinstance(song, dict):
        raise HTTPException(status_code=404, detail={"code": "artwork_not_found", "message": "Artwork not found."})
    artwork_filename = str(song.get("artwork_filename") or "")
    mime_type = str(song.get("artwork_mime") or "")
    if not artwork_filename or mime_type not in {"image/jpeg", "image/png", "image/gif", "image/webp"}:
        raise HTTPException(status_code=404, detail={"code": "artwork_not_found", "message": "Artwork not found."})
    path = os.path.abspath(os.path.join(SONGS_DIR, artwork_filename))
    artwork_root = os.path.abspath(os.path.join(SONGS_DIR, ".artwork"))
    if os.path.commonpath((artwork_root, path)) != artwork_root or not os.path.isfile(path):
        raise HTTPException(status_code=404, detail={"code": "artwork_not_found", "message": "Artwork not found."})
    return FileResponse(path, media_type=mime_type, headers={"Cache-Control": "private, max-age=86400", "X-Content-Type-Options": "nosniff"})


@app.post('/api/local-playlists')
def api_local_playlist_create(request: Request, payload: dict = Body(...)):
    name = str((payload or {}).get("name") or "").strip()
    if not name:
        _raise_bad_request(request, "missing_name", "Missing name")

    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    local = lib.setdefault("local_playlists", {})

    pid = f"lp_{uuid.uuid4().hex[:10]}"
    local[pid] = {
        "name": name,
        "video_ids": [],
        "visibility": "shared",
        "created_at": now_iso(),
        "updated_at": now_iso(),
    }
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"id": pid})


@app.patch('/api/local-playlists/{playlist_id}')
def api_local_playlist_rename(request: Request, playlist_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    local = lib.get("local_playlists") or {}
    pdata = local.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": "local", "playlist_id": playlist_id})

    name = str((payload or {}).get("name") or "").strip()
    if not name:
        _raise_bad_request(request, "missing_name", "Missing name")

    pdata["name"] = name
    pdata["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.delete('/api/local-playlists/{playlist_id}')
def api_local_playlist_delete(request: Request, playlist_id: str):
    return api_playlist_delete(request, "local", playlist_id)


@app.post('/api/local-playlists/{playlist_id}/tracks')
def api_local_playlist_add_tracks(request: Request, playlist_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    local = lib.get("local_playlists") or {}
    pdata = local.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": "local", "playlist_id": playlist_id})

    video_ids = (payload or {}).get("video_ids") or []
    if not isinstance(video_ids, list):
        _raise_bad_request(request, "invalid_video_ids", "video_ids must be a list")

    known = set((lib.get("songs") or {}).keys())
    for vid in video_ids:
        if not isinstance(vid, str):
            continue
        if vid not in known:
            continue
        if vid not in pdata.get("video_ids", []):
            pdata.setdefault("video_ids", []).append(vid)

    pdata["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.delete('/api/local-playlists/{playlist_id}/tracks')
def api_local_playlist_remove_tracks(request: Request, playlist_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    local = lib.get("local_playlists") or {}
    pdata = local.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": "local", "playlist_id": playlist_id})

    video_ids = (payload or {}).get("video_ids") or []
    if not isinstance(video_ids, list):
        _raise_bad_request(request, "invalid_video_ids", "video_ids must be a list")

    current = list(pdata.get("video_ids") or [])
    remove = set([v for v in video_ids if isinstance(v, str)])
    pdata["video_ids"] = [v for v in current if v not in remove]
    pdata["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})


@app.post('/api/local-playlists/{playlist_id}/reorder')
def api_local_playlist_reorder(request: Request, playlist_id: str, payload: dict = Body(...)):
    user_id = _effective_user_id(request)
    lib = CatalogService.load_user_library(user_id)
    local = lib.get("local_playlists") or {}
    pdata = local.get(playlist_id)
    if not isinstance(pdata, dict):
        _raise_not_found(request, "playlist_not_found", "Playlist not found", {"playlist_type": "local", "playlist_id": playlist_id})

    video_ids = (payload or {}).get("video_ids") or []
    if not isinstance(video_ids, list):
        _raise_bad_request(request, "invalid_video_ids", "video_ids must be a list")

    current = list(pdata.get("video_ids") or [])
    if sorted(current) != sorted([v for v in video_ids if isinstance(v, str)]):
        _raise_bad_request(request, "invalid_video_order", "video_ids must be a permutation of current playlist")

    pdata["video_ids"] = [str(v) for v in video_ids]
    pdata["updated_at"] = now_iso()
    CatalogService.save_user_library(lib, user_id)
    return JSONResponse({"ok": True})
