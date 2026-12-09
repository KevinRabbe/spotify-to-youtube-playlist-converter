# Codebase map

Reviewed against b04f04f67d533d75f04b715971becba42460dc7a (2026-12-09). This is a navigation aid, not a new roadmap. Start with ROADMAP.md, STATUS.md and VERIFICATION.md. Keep the existing application running; extract modules only when necessary for the active milestone.

## Current ownership and entry points

| Area | Source | Relevant checks |
| --- | --- | --- |
| Server entry, HTTP routes, compatibility adapter | main.py; _build_app, AuthService, CatalogService, UserLibraryService, StreamingService | tests/test_api_compat.py, test_arch_foundation.py |
| Persistence, migration, catalog and media | database.py; initialize, import_json_once, load_state, save_state, get_media_by_sha256 | test_database_migrations.py, test_accounts_and_access.py |
| Auth and authorization | security.py, database.py, main.py auth_context_middleware | test_accounts_and_access.py |
| Runtime and storage configuration | config.py, .env.example, start_music_library.cmd | test_arch_foundation.py |
| Browser player | templates/library.html (inline JavaScript), static/style.css | backend tests plus browser automation to add |
| Legacy JSON CLI helper | playlist_manager.py | Not the active persistence layer |
| Android screen, queue construction and interaction | android/app/src/main/java/com/kevin/personalmusic/MainActivity.kt | Android UI tests to add |
| Android playback | same package: PlaybackService.kt | Media3/session instrumentation to add |
| Android API and parsing | ServerApi.kt | Parser and HTTP contract tests to add |
| Android credentials | SecureStore.kt | Keystore/device tests to add |
| Android offline database and blobs | OfflineStore.kt | Storage and recovery tests to add |
| Periodic Android synchronization | PlaylistSyncWorker.kt | WorkManager tests to add |

## API boundaries to preserve

- /api/health and /api/contract-version: service discovery and contract.
- /auth/setup, /auth/login, /auth/logout, /auth/sessions: account/session lifecycle.
- /api/users, /api/collections, /api/devices, /api/playback-sessions: access and device management.
- /api/library, /api/library/import, /api/library/import-roots, /api/library/import-folders/{root_id}: catalog and imports.
- /library/song/{video_id}, /library/artwork/{video_id}: authorized media; song range requests.
- /api/local-playlists and /api/playlists: playlist management.
- /api/listening-events, /api/stats: listening history and stats.

Some legacy parameter names use video_id even though local track identities are independent. Do not remove the compatibility contract merely to rename identifiers. Check both browser and Android callers before altering an endpoint. Keep authorization enforcement server-side.

## Targeted structural improvements (not a separate feature milestone)

1. Establish missing automated checks before moving production code. Keep the server entry point main:app stable.
2. Extract cohesive, independently testable server code from main.py as the relevant milestone requires: audio inspection/import, streaming, session/authentication, and library/playlist operations. Existing services provide initial seams. Preserve route behavior and legacy compatibility adapters.
3. Move inline browser JavaScript into static modules when touching its workflows; keep persistent playback across navigation. Validate actual scripts rather than assuming static/app.js exists.
4. Keep SQLite migrations sequential and backward compatible. Do not split database.py just for aesthetics; isolate queries or repositories when there is a tested reason.
5. Extract Android queue selection, offline reference accounting, parsing and sync decisions into testable units where practical. Preserve Media3 ownership of playback and app-private credential storage.

No wholesale rewrite, directory churn, framework migration or speculative UI redesign. Structural changes must serve the approved roadmap and have regression coverage.

## Protected local state

Never commit .env, live databases, music, backup archives, session credentials, local.properties or generated APK/build outputs. Use temporary data roots and generated audio for tests. Do not run destructive tests against the live library or use the user's personal playlists as test fixtures. Preserve the original migration JSON and M0 recovery manifest.
