# Codebase map

Navigation aid based on the implementation at `b04f04f` (2026-12-09), incorporated from merged PR #1. Start with `ROADMAP.md`, `STATUS.md` and `VERIFICATION.md`. Keep the existing application running; extract modules only when necessary for the active milestone.

## Ownership and entry points

| Area | Source | Relevant checks |
| --- | --- | --- |
| Server entry, HTTP routes, compatibility adapter | `main.py`; `_build_app`, `AuthService`, `CatalogService`, `UserLibraryService`, `StreamingService` | `tests/test_api_compat.py`, `tests/test_arch_foundation.py` |
| Persistence, migration, catalog and media | `database.py`; initialization, import, state and media-hash operations | `tests/test_database_migrations.py`, `tests/test_accounts_and_access.py` |
| Authentication and authorization | `security.py`, `database.py`, auth middleware in `main.py` | `tests/test_accounts_and_access.py` |
| Runtime and storage configuration | `config.py`, `.env.example`, `start_music_library.cmd` | `tests/test_arch_foundation.py` |
| Browser player | `templates/library.html` (inline JavaScript), `static/style.css` | backend tests plus browser automation to add |
| Legacy JSON CLI helper | `playlist_manager.py` | not the active persistence layer |
| Android screen, queue construction and interaction | `android/app/src/main/java/com/kevin/personalmusic/MainActivity.kt` | Android UI tests to add |
| Android playback | `PlaybackService.kt` in the same package | Media3/session instrumentation to add |
| Android API and parsing | `ServerApi.kt` | parser and HTTP contract tests to add |
| Android credentials | `SecureStore.kt` | Keystore/device tests to add |
| Android offline database and blobs | `OfflineStore.kt` | storage and recovery tests to add |
| Periodic Android synchronization | `PlaylistSyncWorker.kt` | WorkManager tests to add |

## API boundaries to preserve

- `/api/health`, `/api/contract-version`: service discovery and contract.
- `/auth/setup`, `/auth/login`, `/auth/logout`, `/auth/sessions`: account/session lifecycle.
- `/api/users`, `/api/collections`, `/api/devices`, `/api/playback-sessions`: access and device management.
- `/api/library`, `/api/library/import`, `/api/library/import-roots`, `/api/library/import-folders/{root_id}`: catalog and imports.
- `/library/song/{video_id}`, `/library/artwork/{video_id}`: authorized media and song range requests.
- `/api/local-playlists`, `/api/playlists`: playlist management.
- `/api/listening-events`, `/api/stats`: listening history and statistics.

Some legacy parameter names use `video_id` even though local track identities are independent. Check browser and Android callers before altering an endpoint. Keep authorization enforcement server-side.

## Structural improvements

1. Establish missing automated checks before moving production code. Keep `main:app` stable.
2. Extract cohesive server code from `main.py` only as relevant milestones require, preserving routes and compatibility adapters.
3. Move inline browser JavaScript into static modules when touching those workflows; preserve playback across navigation and validate the actual scripts rather than assuming `static/app.js` exists.
4. Keep SQLite migrations sequential and backward compatible. Do not split `database.py` for aesthetics; isolate queries when there is a tested reason.
5. Extract Android queue selection, offline reference accounting, parsing and sync decisions into testable units where practical. Preserve Media3 playback ownership and app-private credential storage.

No wholesale rewrite, directory churn, framework migration or speculative redesign. Structural changes must serve the approved roadmap and have regression coverage.

## Protected local state

Never commit `.env`, live databases, music, backup archives, session credentials, `local.properties` or generated APK/build outputs. Use temporary data roots and generated audio for tests. Do not use personal playlists as test fixtures. Preserve the original migration JSON and M0 recovery manifest.
