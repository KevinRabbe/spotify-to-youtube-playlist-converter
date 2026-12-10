# Project status

Updated: 2026-12-10

## Milestones

- [x] M0 — Preserve and establish the existing baseline.
- [x] M1 — Remove external downloader functionality.
- [x] M2 — Server architecture and persistent data.
- [x] M3 — Core player and practical interface improvements.
- [ ] M4 — Remote access and multi-user foundation.
- [ ] M5 — Dedicated Android application.
- [ ] M6 — Offline mobile synchronization.
- [ ] M7 — Advanced audio playback.
- [ ] M8 — Advanced library organization and playlists.
- [ ] M9 — Statistics, Home and interface refinement.

## Current autonomous implementation checkpoint

- M9 Android Home now offers configurable two-column quick access to built-in collections and the account's own manual and smart playlists. Browse and Play are separate actions. The selected shortcut IDs are stored in the account's server preferences, limited to six, validated against that account's actual playlist collection, and filtered when a playlist is deleted. Backend contract tests cover persistence, limits, duplicates, unknown IDs, deletion and account isolation; Android JVM tests cover availability, normalization, order and selection limits. Visual and physical acceptance remain pending.
- Android Home now differentiates compact playable track lists for recent, favorite, added and frequently played sections from short rare/unplayed collection cards; Forgotten Favorites remains the featured card. Two presentation-policy JVM tests verify the intended section grouping. Touch layout, text scaling and actual visual hierarchy remain pending device acceptance.
- M8 import recovery: browser file imports now expose a Cancel upload action only during the byte-transfer phase. It aborts the active request; after upload completion the control disappears while the server processes it. Because a late abort can have an ambiguous outcome, the UI asks the user to refresh before retrying instead of claiming no data was imported. DOM regression coverage passes 41/41. Configured server-folder scans remain non-cancelable and file progress is aggregate rather than per-file.
- M6 recovery hardening now serializes a selected-playlist sync with that account's playlist-selection changes, preventing an in-flight download from re-adding a playlist after the user disabled it. Verified hash blobs left between file finalization and reference insertion, or after reference deletion before cleanup, are collected on subsequent sync; resumable `.part` files are retained. The app performs playlist toggle database work away from the UI thread.
- M6 policy tests cover orphan selection, partial-file retention, same-account exclusion, independent-account progress and blank-account rejection. Android build/JVM suite passes with 61 tests; SQLite crash recovery and overlapping transfer/reference behavior remain pending instrumentation because this environment has no emulator image or SQLite test runner.
- Current full regressions: Python 71 passed, 1 environment skip; browser DOM 41/41; rendered Chrome smoke passed with streamed playback, zero JS exceptions and no overflow at desktop/mobile sizes. Latest Android build/JVM suite passes with 66 tests. These do not prove Android SQLite/device behavior.
- Android Global Search is implemented and JVM-verified (52 tests at checkpoint `9a03884`); Android Home now also has per-section automatic rule editing, server-preset reset, and account-scoped partial saves. Home section order and rule changes save together.
- The Home customization change passed the isolated Home/smart-playlist API suite (11/11) and Android build/JVM suite (54 tests, 0 failures/errors/skips). The latest debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` and is ignored by Git.
- Android M7 includes configurable five-band equalizer controls, four presets, per-device app-private preferences and session-scoped Android Equalizer lifecycle management. The equalizer checkpoint passed 57 JVM tests; the latest full Android suite now passes 64. Output-path sound remains unverified pending physical acceptance.
- Android M9 Home shortcuts are server-account scoped, and switch-user handling now clears the prior account's quick collections before the next account's preferences arrive.
- M4–M9 remain open. No emulator AVD/system image is available, and the Pixel has not been accessed or updated. Device acceptance for Home editing and the previously recorded M5/M6 behaviors remains pending.
- Crossfade, verified gapless transitions, true volume normalization, and final Android visual redesign/acceptance remain outstanding; do not infer milestone completion from the source build.

## M0 preservation record

- Existing worktree was already dirty at the start: tracked modifications included `.env.example`, `.gitignore`, `README.md`, `config.py`, `main.py`, `matcher.py`, `playlist_manager.py`, `requirements.txt`, Spotify/YouTube clients, styles and templates. Untracked files included operational docs, a launcher, library templates and tests. No existing changes were discarded or committed.
- `.env` is ignored by Git. `.gitignore` also excludes `downloads/`, Python bytecode and virtual environments.
- A source archive, a copy of `.env`, the two JSON state files, and a complete copy of the audio directory are stored under `downloads/backups/m0-baseline-20261209-160123/`. The audio manifest records SHA-256 hashes for all 122 original audio files (379,859,416 bytes); all originals matched their hashes after the baseline run. The original and backed-up `library.json` hashes also matched.
- The archive intentionally excludes `.git`, `.venv`, generated bytecode, and the separately backed-up `downloads/` data. Restore by extracting `source-checkpoint.zip` over a clean folder, then restore `user-data/` to the configured data location; verify audio against `audio-sha256.json`.
- The source tree includes the FastAPI app, browser templates/static assets, JSON library/playlist manager, Spotify and YouTube integration, and 35 existing tests. The canonical library schema includes catalog, users, songs, download jobs, playlists and local playlists. Existing audio uses legacy video IDs as filenames.
- Uvicorn launched on `127.0.0.1:8765`; `GET /api/health` returned HTTP 200 in local mode. The server was stopped after this check. Health reported FFmpeg unavailable.

## Baseline checks

- `python -m pytest -q`: unavailable because `pytest` is not installed in the existing virtual environment.
- `.venv/Scripts/python.exe -m unittest discover -s tests -v`: 35 tests run; 23 passed, 7 failed, 5 errored. Full output is preserved at `downloads/backups/m0-unittest-output.txt`.
- All five errors are in download/review flows and raise `AssertionError: SessionMiddleware must be installed to access request.session`.
- Four architecture tests fail around LAN/remote authentication behavior and canonical migration idempotence.
- Two deletion tests report zero removed/deleted songs where one is expected.
- The statistics aggregation test ranks Artist A ahead of Artist B contrary to its expected ordering.
- These are baseline failures observed before milestone implementation; they are not treated as regressions from this work.

## Known baseline notes

- At M0, the existing product was a Spotify-to-YouTube converter/music-library hybrid. M1 removed its external conversion and download behavior. M2 now uses SQLite and locally managed accounts; remote access and Android remain future milestones.
- The worktree contains pre-existing user changes. Preserve them while implementing subsequent milestones.
- Baseline recovery files live under ignored `downloads/`; keep that directory out of commits and maintain separate backups before any migration.

## M1 implementation record

- Removed Spotify/YouTube conversion, search/matching, OAuth, downloader, retry and job routes from FastAPI. Removed the corresponding client modules, matching/models modules, templates, dependency requirements, UI controls and obsolete styles. The browser now identifies as Music Library and labels existing provider playlists as imported.
- Kept the existing local audio, imported playlists, favorites, manual playlists, playback queue, listening counts, title cleanup, stats and streaming. The library API no longer returns retired download-job records; existing records remain in the local JSON and backup for preservation.
- Replaced converter setup instructions and environment examples with local music-player setup. Added `start_music_library.cmd`; retired the old launcher name.
- Updated `ERROR_CODES.md`, `QA_CHECKLIST.md` and the current architecture description.
- Added `tests/test_m1_scope.py` to check retired routes and preservation of local playback/library data.
- Validation: 25 tests ran; 18 passed and 7 failed. The seven failures match M0 baseline failures (four auth/session/migration checks, two deletion-count checks, and stats ordering); the new M1 checks passed. The inline browser script passes `node --check`; Python modules pass `py_compile`.
- The live app returned HTTP 200 for `/` and its health endpoint, preserved the existing library and playlists, streamed a 64-byte HTTP range from an existing track with status 206, and returned 404 for `/convert`.
- The 122 existing audio files remained present; the current `library.json` SHA-256 still matches the M0 recovery copy.
- M1 source checkpoint: `downloads/backups/m1-checkpoint-20261209/source-checkpoint.zip` (22 source/documentation/test files; `.env` excluded).

## M2 implementation record

- Added SQLite schema migrations through version 3 for users, private/shared collections, stable local track IDs, legacy source IDs, SHA-256 media records, library membership, user-specific track state and playlists, listening events, revocable sessions, devices, per-device playback state, and sync-change records.
- Imported the existing `downloads/library.json` once into `downloads/music.sqlite3`; the JSON file remains unchanged as a rollback source. Existing tracks, manual playlists, favorites and listening counts are available through the SQLite-backed compatibility API.
- SHA-256 duplicates reuse one media record and one managed storage key. The importer normalizes track filenames to that retained key and removes exact duplicate paths only after the database transaction commits. The original collection contained no duplicate-content groups.
- Added first-run administrator setup, PBKDF2-HMAC-SHA256 password hashes, opaque database-backed login sessions, session revocation, user creation/deactivation, private libraries, owner-granted collection reads, device registration/revocation and independent per-device playback state.
- Enforced authentication for local, LAN and remote requests. Streaming is scoped to the authenticated user. Backups and restore are admin-only; permanent audio deletion is admin-only and uses database-managed paths after reference checks. Deleting a playlist preserves its audio.
- Added server-side sync change records for library, listening and playback updates. Updated architecture and setup documentation. The Android application, VPN deployment, and browser-based user-management interface remain in later milestones.
- Validation: 31 unittests pass; `py_compile` passes for the app, database, security and configuration modules. Tests cover migration idempotence, duplicate-file normalization, existing API behavior, login/session revocation, private/shared access, admin permissions, streaming authorization and per-device playback separation.
- Live data check: SQLite schema version 3 contains 1 initial admin record, 122 tracks, 122 media records, 1 playlist, 122 library references and 122 user-state rows. All 122 audio files match the M0 SHA-256 manifest. The existing JSON hash is unchanged. The app directs a first visit to `/auth/setup`, serves health with HTTP 200, and returns HTTP 401 for unauthenticated library API access.
- M2 source checkpoint: `downloads/backups/m2-checkpoint-20261209/source-checkpoint.zip` (created after the final M2 edits; `.env`, `.git`, `.venv` and `downloads/` are excluded).
- The initial administrator password has not been set in the live database yet. The app presents the one-time setup form; the password is created locally on first use and is not stored in this repository.

## M3 progress

- Added browser actions to import selected audio files or scan a user-selected folder. The FastAPI importer stages files on the media volume, enforces per-file and per-batch limits, calculates SHA-256 before storing, skips same-user duplicates, and writes new logical tracks into that user’s private library.
- Added optional server-side folder scanning through explicitly configured `MUSIC_IMPORT_ROOTS`; the scanner blocks symlink traversal, ignores non-audio files and applies the same importer limits and duplicate checks.
- Added optional Mutagen parsing for title, artist, album, duration and embedded JPEG/PNG/GIF/WebP artwork; `mutagen` is declared in `requirements.txt`. Artwork is content-addressed and served only through an authenticated, library-scoped route. Track IDs are local UUIDs and audio files use content-addressed names when first stored.
- Added a browser Home view, account and device management, collection sharing controls, and per-device playback state restoration. Queue state is stored per authenticated account and synced to the server for the registered browser device.
- Added importer regression coverage using duplicate audio uploads. Validation currently passes 32 tests, Python compilation and an inline JavaScript syntax check.
- Mutagen could not be installed into the existing virtual environment because package-host DNS resolution is unavailable in this environment. Without that dependency, the importer validates supported audio signatures and reads WAV duration but does not extract embedded tags from other formats.
- M3 completion: the existing persistent player now restores per-device playback state, and the browser provides Home, Library, playlist editing, import, search/sort/filter, account/device management and responsive layouts. Original audio is streamed directly with range support. The importer supports common formats and title editing; standard metadata/artwork extraction uses the declared Mutagen dependency.
- Environment limitation: Mutagen could not be installed in this environment because package-host DNS resolution is unavailable. WAV import and duration handling are covered, but embedded metadata/artwork extraction could not be exercised here.
- Validation after M3: 33 unittests pass, Python compilation and inline JavaScript syntax checks pass, and `git diff --check` passes. The live v4 database retains 122 tracks and all 122 M0 audio hashes; `library.json` is byte-for-byte unchanged.

## M4 progress

- Selected Tailscale with Tailscale Serve as the initial Windows VPN and private HTTPS proxy. This avoids a public FastAPI listener and router port forwarding; Tailscale's hosted coordination service remains an external dependency.
- Remote mode now fails fast unless the app binds to loopback, enforces HTTPS and uses a stable 32-character session secret. The Windows launcher runs Uvicorn without reload mode. Added a Windows setup and validation guide.
- Existing authenticated streaming enforces per-user library access, supports byte ranges and has regression coverage for HTTPS proxy handling. The browser retries transient network interruptions up to three times and restores the playback position.
- Tailscale is connected on the Windows host, Serve is enabled, and the private HTTPS route proxies to `http://127.0.0.1:8000`. The HTTPS health endpoint returned remote mode with loopback binding and HTTPS enforcement enabled. An unauthenticated library request was redirected to the sign-in page.
- The live server log confirms the Pixel signed in successfully (`POST /auth/login` 200), registered its device (201), loaded its authorized library (200), and requested four authorized audio routes (200). This verifies app authentication, library access and audio requests over Tailscale.
- The log does not establish that playback was audible or continued with the screen locked. It also shows no Range request yet. M4 remains open for external mobile-data confirmation, range seeking, interrupted-stream recovery and simultaneous playback.
- Validation after M4 code changes: 34 unittests pass, Python compilation and inline JavaScript syntax checks pass, and `git diff --check` passes.

## M5 progress

- Added an initial native Kotlin Android project using Media3 ExoPlayer and MediaSessionService, with library/search/favorites/playlist browsing, background playback controls, revocable device registration and an HTTPS-only server connection.
- Android login uses the existing per-user API. Session cookies are AES-GCM encrypted with an Android Keystore key; passwords are not persisted. The app supports reconnecting with its encrypted session and does not allow cleartext HTTP.
- The service presents native media-session controls for notification, lock-screen and Bluetooth playback, while Android playback remains separate from browser device state.
- The Android API parser now ignores JSON `null` values for display strings, so a missing title override falls back to the catalog title instead of showing the literal `null`.
- Playback resolves authenticated headers per network request, and the encrypted cookie jar refreshes from app-private storage so a service created before sign-in or while offline can use a session established by another app component when streaming resumes.
- Android Studio 2026.2.3 and Android SDK Platform 37 are installed. Gradle sync completed successfully, and `:app:assembleDebug` produced `android/app/build/outputs/apk/debug/app-debug.apk` (about 7.1 MB). Two Kotlin warnings were fixed, and the rebuild succeeded without Kotlin warnings.
- The Pixel 9 Pro XL is connected over USB. Android Studio completed debug builds and installed the app successfully. The live server log confirms successful app sign-in, device registration, library loading and four audio requests from the Pixel. Audible playback, lock-screen playback and media controls still need direct confirmation.
- The command shell's standalone Gradle invocation could not load Gradle's Windows native library, so builds were run through the already-configured Android Studio project. The Android Studio build succeeded.
- The user confirmed the address works, and server logs now verify authenticated library and audio requests from the Pixel. Range seeking, background playback and simultaneous streaming still need confirmation.
- After the 19:19 Android install, the live log shows another successful library refresh and repeated authorized audio requests (HTTP 200). This verifies request delivery only; audible output, range seeks and playback with the screen locked remain unconfirmed.

## M6 progress

- The library API now supplies authorized content SHA-256 and byte-size metadata for Android offline verification.
- Android has an app-private SQLite index and hash-addressed audio blobs, with one logical track reference per account and local deduplication by content hash. Removing a track only removes that device's reference and deletes an unreferenced blob.
- Per-track downloads use HTTP Range to resume interrupted transfers, then verify both expected length and SHA-256 before making a file available. Playback selects a verified local file first and falls back to the authenticated stream.
- Wi-Fi-only downloads now check the active network transport, and replacing a track's offline content hash removes the old blob when no remaining offline reference needs it.
- Added cached track and playlist metadata, local artwork files, a downloaded-only library view that can be opened while the server is unavailable, per-playlist offline-sync selections, and a Wi-Fi-only setting. Selected playlists synchronize when the app refreshes its authorized library; overlapping lists share content-addressed blobs, and removing one sync selection preserves tracks referenced by another list or manual download.
- On authorized library refresh, offline sync now prunes deleted playlists and tracks no longer present in the user's accessible catalog, removing their local blobs only when no remaining offline reference needs them.
- Android queues listening events from local-file playback and uploads them on a later successful connection. Server-side event IDs make retries idempotent, and the API checks the user's collection access before recording an event.
- Offline playback now checkpoints cumulative listening time on pause under one stable playback-event ID; the server updates the same event rather than counting a resumed session twice. The updated backend source compiles and has been loaded by the restarted host Uvicorn process.
- WorkManager now runs unique six-hour periodic work for selected playlist refreshes and pending listening events. It uses `UNMETERED` when Wi-Fi-only is enabled, `CONNECTED` otherwise, promotes longer syncs to a foreground data-sync notification, retries failures, and is refreshed or canceled as account/selection settings change.
- Artwork URLs are restricted to the configured HTTPS server origin before the playback service attaches the authenticated session cookie.
- Android Studio compiled the client and installed it on the connected Pixel at 19:19. At that point offline downloads, airplane-mode playback, resume, playlist reconciliation and event replay still needed device validation; subsequent phone checks are recorded below.
- After the server restart, the user reconnected the Pixel and confirmed the track titles now display correctly and individual downloads work. This confirms online authentication, library refresh, catalog title parsing and at least one offline download flow. At that point, airplane-mode playback, interrupted-transfer recovery, playlist overlap/removal and offline listening-event replay still needed phone validation.
- Listening-event sync source now keeps server-rejected events in the device queue and displays a status message instead of deleting them as if accepted. Only IDs in the server's `accepted` response are removed locally. Android Studio built and installed the event-acknowledgment fix at 19:33, then rebuilt and installed the per-hash transfer lock update at 19:37.
- M6 remains open for phone validation and any sync behavior corrections found there.

- 2026-12-09 recovery: restarted the host Uvicorn process from Android Studio's project terminal after its prior process was stopped to load the listening-event update. Confirmed the private Tailscale HTTPS route opens the library sign-in page; the server remains bound to 127.0.0.1:8000. The listening-event backend update is active. The user reconnected the Pixel; the server log shows a successful library refresh and authorized audio requests, and the user confirmed corrected track titles and successful individual downloads.
- Device check: the user confirmed a previously downloaded track plays on the Pixel with Airplane mode enabled while the server stays running. Offline playback without a phone network and listening-event replay after reconnect are confirmed. Playback with the PC server fully shut down, playlist overlap/removal and interrupted-transfer recovery remain unverified.
- Source review found manual download and WorkManager sync could write the same shared .part file concurrently. OfflineStore now serializes transfers per content hash across instances; the follow-up Android build and install completed successfully at 19:37. The server database has one playlist entry (`ya`) with zero tracks. It is not sync-testable yet; selected-playlist sync and overlap/removal checks are deferred until a populated playlist exists.

- Offline event replay check: after the Pixel reconnected, /api/listening-events returned HTTP 200 and SQLite contains a recent unique listening event (6,445 ms, recorded at 18:34 UTC). The local event uses an idempotent ID; the server stores one row for that ID and updates rather than duplicates it on retry.

- M5 device check: on the Pixel running Android 17, audio continues after locking. The user now confirms that Next works while the app is in the background. Lock-screen media controls currently do not appear; the user previously confirmed the Pixel's “Show media on lock screen” setting was enabled. The expanded system media card was visible in an earlier screenshot. A prior lock-screen Next tap was reported to close the card and stop playback, but newer testing confirms background Next works, so the exact lock-screen behavior remains to be rechecked if the controls reappear. The separate global “Notifications on lock screen” option has not yet been verified. M5 stays open for reliable lock-screen presentation and media-control validation.
- Playback trace follow-up: added local-only Logcat traces for incoming MediaSession player commands (including controller package), queue index/count/next availability, Media3 state and transition changes, plus service task-removal/destruction. This does not alter playback, queue composition, or downloads. Android Studio built and installed the trace build on the Pixel at 20:12. At 20:16 Logcat recorded two command-9 next-item requests from `com.kevin.personalmusic`, moving the 122-item queue from index 6 to 7 to 8, with both next items reaching Media3 `ready` after buffering. This confirms queue transitions through the app controller; the controller package is not Android SystemUI, so the trace does not validate lock-screen controls.
- Source-path comparison: the in-app Next button calls `seekToNextMediaItem()` on the playback MediaController; normal queues contain the visible tracks and resolve each to a verified local file or authenticated HTTPS stream. The captured queue transitions reached `ready`, so no player-side failure was observed in that trace. The current issue is lock-screen control visibility, not a reproduced background queue failure. Media3 session/service and manifest setup are present; do not add a speculative playback change for the missing lock-screen card.
- Latest device update (2026-12-09): the user confirms that Next now works while the app is backgrounded, while media controls still do not appear on the lock screen. The media-specific lock-screen toggle was previously reported enabled; the separate global lock-screen notification option remains unverified. No playback code change was made from this report. M5 remains open. Work paused at the user's request.

## Resumed autonomous work — 2026-12-10

- The owner explicitly resumed M4–M9 implementation and authorized a temporary overnight gate exception: physical-phone checks are pending until tomorrow, but work may continue after available automated checks pass. The Pixel must not be accessed, modified or receive installs during this window.
- At the start of this resumed work, the checkout was behind the already-merged PR #1 (`d1f83d44e638d5a7c8dd2a23fd7a5942b77a919f`) and was reconciled with `main`. PR #1's `docs/CODEBASE_MAP.md` and `docs/VERIFICATION.md` are present in the current branch ancestry and are the active ownership and test guidance.
- Added permanent autonomous development/testing policy in root `AGENTS.md` and updated the roadmap. Codex owns routine tests and debugging; manual-only acceptance is consolidated rather than requested piecemeal.
- Current known physical acceptance list is in `docs/VERIFICATION.md`. Existing confirmations remain recorded; lock-screen controls, Bluetooth, server-off playback and populated playlist sync are pending as applicable.
- M4–M9 implementation and automated verification are now active. No new milestone is marked complete by this entry.
- Automated baseline this session: 34 backend tests pass with `MODE=local` and temporary storage; Python compilation and `git diff --check` pass. The initial test run under the ignored machine `.env` used remote HTTPS mode and failed because the suite uses HTTP TestClient URLs; rerunning in the intended local mode passed.
- Completed Android project reproducibility gap: generated Gradle 9.6 wrapper scripts/JAR from the pinned distribution. Wrapper-driven `:app:assembleDebug` succeeded. Added four JVM tests for HTTPS server-origin validation and same-origin artwork URLs; wrapper-driven build plus `:app:testDebugUnitTest` passed (4 tests). No emulator system images are installed, and no physical device was targeted.
- M8 foundation: added a reusable bounded rule engine for AND/OR groups, inclusion/exclusion, sorting, limits, custom tags and manual playlist membership, plus account-private tag and smart-playlist API endpoints (evaluate, update, delete and convert-to-manual). Personal tags support single-track replace and bulk add/remove/replace for up to 5,000 selected tracks. Bulk validation rejects unknown or unauthorized track IDs atomically and enforces the per-track tag limit. Tests cover persistence, user isolation, conversion, invalid rules, cycle rejection and bulk tag edge cases. The browser provides personal track tags, tag filtering, smart-playlist creation/editing, rule-based playback, and conversion to a manual playlist.
- M8 nested editor and manual playlist builder: the browser smart-playlist editor renders and saves recursively grouped AND/OR conditions so nested rules can be reopened and modified without flattening. The current rendered Chrome smoke creates a nested OR smart playlist, previews its matches, reopens and edits a nested condition, and verifies the persisted rule tree. The side-by-side local playlist builder filters available tracks through the shared library rule engine across title, artist, album, genre and tags; it supports multi-select, preview, remove/reorder controls and a duration summary. An isolated API test verifies create/add/deduplicate/reorder/reject-invalid-permutation/remove and resulting playlist contents. The current rendered Chrome smoke also exercises a regular manual playlist through search, multi-select, add, reorder and remove, then confirms its server-side contents. Human visual acceptance remains pending; M8 is not complete.
- M9 progress: listening events now preserve cumulative listened time and played/skipped type in SQLite; stats report meaningful plays, skip count, listening sessions and a 30-day listening trend. Home includes recent, favorite, added, frequently played, forgotten favorite, unplayed, manual playlist and smart-collection sections. Users can choose which Home sections to show; preferences are stored per account in SQLite. Visual refinement and browser interaction checks remain; M9 is not complete.
- SQLite schema v6 adds normalized, user-scoped `user_track_tags`, `smart_playlists` and `user_preferences` projections while keeping legacy-state migration compatibility. Tests verify projected rules and per-user preference isolation.
- Android listening history now captures streaming and offline playback through the same stable-ID outbox; cumulative updates retain the maximum listened duration and event type across retries. Short Next transitions are classified as skips using the track's duration threshold. Offline DB schema v3 adds the event type while preserving existing pending rows as plays. JVM payload tests cover played/skipped API fields; Android DB migration/instrumentation and server-offline replay still need verification.
- M6 integrity improvement: Android offline playback now validates the content hash as well as file size before resolving a cached audio blob. An unchanged verified file avoids repeat hashing; detected corrupt blobs are removed before a fresh verified transfer. JVM tests cover valid content, wrong sizes, wrong hashes and same-size corruption.
- M6 reference cleanup: playlist, track and hash reference removals now commit SQLite changes before deleting unreferenced blobs; hash-scoped locking coordinates deletion with active downloads. A fresh server manifest prunes per-device references whose content hash or size changed or is no longer authorized. JVM tests cover same-hash serialization, independent-hash progress and stale/invalid manifest rejection. Actual SQLite transaction, crash-recovery and overlapping-playlist behavior remain pending instrumentation because this environment has no emulator image or Android test support libraries.
- M4 verification improvement: streaming now resolves media paths through real filesystem paths and refuses parent-path and symlink escapes. Unsatisfiable range errors now retain `Content-Range: bytes */size` through the structured API exception handler. Tests cover suffix and clamped ranges, malformed/unsatisfiable ranges, parent-path traversal, and independent simultaneous byte ranges for two authorized users. The symlink fixture is skipped on this Windows host because symlink creation is denied; external mobile-network playback and interrupted-stream recovery remain open.
- Latest automated verification (2026-12-10, current M6 reconciliation change): Android `:app:assembleDebug` and `:app:testDebugUnitTest` pass (28 JVM tests) with Android Studio's bundled JDK and the existing Gradle cache. The new policy test covers playlist membership removals independently of retained/new tracks. No emulator system image or instrumentation test dependencies are available, and the Pixel was not accessed. The preceding full backend run recorded 56 passing tests with one Windows symlink fixture skipped; Python `py_compile`, extracted inline-JavaScript `node --check`, reusable template ID/reference checks, and `git diff --check` passed at that backend revision. Browser interaction/visual checks for the builder and monthly stats remain pending.
- M6 range-resume hardening validates the complete `Content-Range` start/end/total tuple, restarts safely when a server ignores Range, bounds response bytes to the expected range, and fsyncs a partial file when its stream is interrupted. Four JVM policy tests and four file-writer tests cover malformed/mismatched ranges, restart behavior, bounded append and preserved interrupted prefixes. Real OkHttp/server interruption, Android SQLite integration and physical-device recovery remain pending.
- M6 playlist reconciliation now removes references for tracks removed from a selected playlist before attempting remaining downloads. A failed transfer no longer delays independent membership removals until a later successful sync. The removed-track set calculation has JVM coverage; SQLite transaction behavior, transfer-failure integration, overlap handling and physical playlist acceptance remain pending.
- The playlist builder's single property filter now exposes all 12 approved rule properties. A new synthetic API integration test exercises title, artist, album, genre, custom tags, duration, added date, play count, skip count, last-played date, favorites and manual playlist membership through the shared query endpoint.
- The playlist membership filter now presents available playlist names in a picker instead of requiring users to know internal playlist IDs. Template ID wiring, JavaScript syntax and all backend tests pass; in-browser behavior and visual review remain pending.
- M9 historical stats now include per-user monthly listening totals for the latest 12-month window, rendered alongside the existing 30-day daily trend. Automated API coverage checks current/prior-month totals and confirms another account receives no listening history. UI rendering is syntax-checked; browser visual acceptance is pending.
- M9 top-song and top-artist rows now pair legacy track-start counts with event-derived meaningful-play totals and actual listening duration. API tests verify aggregation from synthetic events and zero leakage into a second account; browser visual review remains pending.
- M9 Home presets now come from the shared rule engine and can be edited with the existing nested AND/OR rule editor. Preset rules are persisted with each account's Home preferences; API tests cover default rules, per-account save/evaluation, invalid rules and isolation. The browser UI remains syntax-checked, with visual and interactive acceptance pending.
- Android listening events now feed per-account library-rule play counts and recency, so Home collections and saved smart-playlist rules reflect phone listening even when the legacy browser play endpoint was not used. Synthetic API coverage verifies event-derived Home recency/frequency; track-start totals use the greater of legacy counts and event counts to avoid double counting browser play events.
- M7 progress: Android smart shuffle preserves every track, can avoid consecutive artists, weight favorites, prioritize unplayed/long-unheard tracks, and down-rank tracks with repeated skips. Preferences persist on device; seeded JVM tests cover each weighting and queue invariant. Crossfade, gapless/output verification, equalizer and normalization remain unimplemented or unverified; M7 is partial.
- Milestone state: M4–M6 are implemented in source with automated coverage, but incomplete automated transfer/recovery and playlist reconciliation checks plus consolidated physical acceptance remain open. M5 lock-screen media controls remain a known defect/acceptance issue. M8 and M9 are partial as described above; do not mark any of M4–M9 complete from this work alone.
- Android work remains device-independent. The user’s Pixel has not been accessed or changed.

## Website UX implementation — first checkpoint (2026-12-10)

- Implemented the initial browser shell on a separate development branch, following `docs/UI_UX_SPEC.md`: approved dark palette, compact controls and vector icons, page-specific toolbar visibility, persistent player, responsive three-panel layout, collapsible/resizable navigation and queue, Favorites/pinned shortcuts, global search and independent playlist search, and connection/loading/error states. Existing media element and server APIs are preserved. Website Home import button moved out; existing Library import actions remain. Narrow viewports use overlay panels rather than clipped columns. Filtered playlist playback now uses the displayed matching rows; filtered-out library selections are cleared. Saved playback restores paused. No backend/storage or Android changes.
- Direct V8 checks passed against the proposed source: JavaScript syntax, unique IDs and literal selectors, persistent audio element, default/compact panel geometry, bounded preferences, connection-state distinction, icon generation, and existing builder bindings (14 checks). Added reusable `node --test tests/test_ui_shell.js`. Full browser/rendered layout, populated fixture interactions, backend suite and Android builds are **not verified** in this environment; GitHub clone is blocked by DNS. Do not mark M9 complete or merge without the remaining relevant regression checks. Existing milestone status is unchanged.

- Follow-up on the same branch: exercised actual inline JavaScript boot and event handlers in an isolated V8 DOM-stub harness with 120 synthetic tracks. All seven reusable test cases passed under the V8 assertion adapter (including responsive transitions, favorite/global search navigation, persistent audio, initial connection failure, successful retry and stale-data feedback). Corrected two collection selector expressions and compact overlay CSS, reset overlay state across the intermediate breakpoint, and made initial failed connection retry initialize the device session. These are JavaScript/DOM-stub checks, not a rendered Chromium or real API/backend test. No production data was used.

## Website UX — Home checkpoint (2026-12-10)

- Implemented all nine Home sections, compact track/playlist rows, explicit collection Play all and View all, collection counts, contextual favorite/queue actions, separate browse/play semantics, and reorder/show/hide customization with one draft save/cancel/reset. Full collection playback/browsing uses the existing authorized rule-query API; stats retains bounded eight-row previews with separate actual result counts. View all preserves rule result order and does not modify the playing queue. Home uses a relative 90-day rule with explicit never-played condition and adds the rarely-played preset. Store preference overrides rather than materializing defaults; per-section null resets to defaults. Existing explicitly saved absolute dates and custom limits are preserved (including older eight-track limits); Restore defaults resets them deliberately. No storage-policy changes.
- All ten reusable JavaScript cases passed in the isolated V8 assertion harness (including the seven prior shell checks, draft reorder/reset/cancel/save, and full collection browsing without playback). Added Python unit and API regression coverage for relative dates, rare tracks, override storage and reset. Python tests and actual browser layout were not executed here: GitHub clone remains DNS-blocked. No native-app code changed; M9 remains partial.

## Website UX — Library checkpoint (2026-12-10)

- Library refinement: the existing nested shared rule editor now also applies temporary Library filters; rule preview, typed comparisons and named playlist selection are available in the shared editor. Library combines text/quick/rule filters, displays removable filter chips and matching count/duration, retains rule order, provides additional sort choices, album/play-count columns, Play all/Play selected and explicit Select visible. Filtered selections are pruned and batch actions follow visible order. Import feedback reports confirmed counts and identical duplicates, with a shortcut to imported tracks; the existing atomic import API and private-library destination are unchanged. Existing destructive behavior is unchanged.
- Fourteen reusable JavaScript cases passed under the isolated V8 assertion harness (ten earlier tests plus typed rules, combined filters, visible selection and confirmed import results). Added Python regression coverage for invalid ordered comparisons and nonfinite numbers; not executed here. Real browser and backend tests still outstanding. Shared-collection scope, per-account column/density preferences, full import destination/progress/cancel workflow and advanced builder integration remain pending; no Android changes.

## Website UX — Playlist checkpoint (2026-12-10)

- Playlist overview now supports name search, type filtering, ordering, explicit play actions and independent detail loading; stale detail responses ignored. Detail includes count/duration and Play all/one-time shuffled queue snapshot. Manual creation and smart-to-manual conversion open the builder; fixed queue-to-playlist create response ID. Existing deletion policy remains unchanged (including removal of orphaned personal library references; no new physical-delete behavior).
- Builder uses shared nested advanced rules with search and quick filters, retains root sort/limit, shows existing membership, adds in visible order, supports independent right selection, bulk remove, right search, drag reorder and up/down alternatives. Filtered reorder blocked. Mutations serialize, reload confirmed state, and require reload after uncertain failure. Narrow layouts use two tabs. Preview uses separate temporary audio element; main audio remains loaded and paused, queue/index/position unchanged, preview not counted in listening events, restore only prior playing state. Main playback retains ownership of persistent audio element.
- Eighteen reusable JS cases passed under isolated V8 assertion harness (14 prior cases + playlist filtering/snapshot, grouped builder query, actual simulated mutation/failed reorder paths and preview restoration). Browser layout, real media playback, real API/backend and Android not verified here. Playlist updated-time sort, smart pin, named conversion, detailed conflict handling and deletion-policy decisions remain pending. No source changes outside website UI, tests and status.

- Playlist checkpoint follow-up: unified rendered ordering across manual and smart playlists, locked initial builder loading, and made failed initial loading require explicit reload before edits. Nineteen JS regression cases passed in the isolated harness; browser/media/API verification remains outstanding.

## Website UX — queue checkpoint (2026-12-10)

- Corrected repeat-off end behavior, explicit skip under repeat-one, previous/restart, standard shuffle as upcoming-only permutation, duplicate occurrence removal, upcoming-only reorder, append without autoplay, clear upcoming and whole queue confirmation, Stop and Retry actions and playback status. Restore saved queue occurrence by original index. Disabling shuffle retains the displayed queue order. 22 reusable JS tests passed in the isolated V8 harness. Real media/browser/API verification pending. Listening event accounting and smart shuffle remain separate work; no Android or storage changes.

## Website UX — listening history checkpoint (2026-12-10)

- Removed browser's legacy /played call to prevent a second event for each listen. Stable IDs reused for meaningful checkpoints and final events, short listens finalized as skips, zero-duration events ignored; browser account-scoped persistent per-event outbox retries on play/reconnect, serializes sends and removes only acknowledged versions. Unload retains pending final event for next session. Seek jumps and paused time excluded. Optional expected-account guard on server sync; existing Android requests compatible. Library and shared rule skip/count/last-played reads include event totals without changing legacy historical data. 25 JavaScript tests passed under isolated V8 assertion harness; added Python API test for account guard/idempotency and counts, not executed here. Real media/browser/API, multi-tab concurrent synchronization, full history reconciliation and advanced audio remain pending. No native-app changes.

## Website UX — Statistics checkpoint (2026-12-10)

- Statistics has a separate account-scoped, read-only activity API for 30 UTC days, 12 UTC calendar months or all time. Aggregates events once per canonical track; rankings expose only currently accessible tracks. Current library totals and historical track counter remain visibly separate from recorded plays/time/skips. Trend fills zero dates; all-time trend explicitly limited to 12 months. Ranking metric selector, recent tracks, exact track/artist drilldown and explicit playback actions. Stale/error states and async response guards. Existing stats/Home/Android API contract retained; no historical event rewrite or schema migration. 29 reusable JS tests passed in isolated V8 harness. Added Python API regression for scope, totals, ranking and compatibility; Python and rendered browser still not executed here. Historical count reconciliation and full audio tests outstanding; no Android changes.

## Website UX — Settings and access-control checkpoint (2026-12-10)

- Added categorized Playback, Appearance, Account, Devices, Library & sharing, and administrator-only Server sections. Appearance actions use the existing device-local persisted layout controls. Playback settings clearly identify the controls available in the player and label advanced processing that is not implemented. Account creation requires matching temporary-password confirmation. Server settings list configured folders, create library-data backups and restore a selected backup only after an explicit warning and automatic safety backup.
- Settings now list collections available to the signed-in user. Owners and administrators can list current collection grants, select existing accounts and revoke a selected grant; the backend enforces ownership/admin permissions and returns no membership details to an ordinary reader. Revoking the final grant returns the collection to private visibility.
- Current browser/device registration is bound to the authenticated session; re-registration reuses its valid device ID, and current device/session revocation stops browser audio, clears authorized queue/device state and signs out. Existing device IDs are rebound after a fresh login when supplied by that device.
- Server settings are read-only and shown only to administrators. The public health endpoint no longer returns absolute paths or host bind details; `/api/system/info` now requires administrator authorization and provides the host paths needed by this page. No server secrets or credential values are displayed.
- Verification for this checkpoint: full Python suite, inline JavaScript DOM-stub tests and Gradle/JVM unit tests/build are recorded in `docs/VERIFICATION.md`. Rendered Chrome workflow coverage was subsequently added for the current website branch and is recorded below. Remaining Pixel acceptance items are pending; no physical phone was touched.

## Android M5 — Lock-screen investigation checkpoint (2026-12-10)

- Confirmed Media3's default notification derives action buttons from the live Player state and is already being used. Added a valid immutable session-activity `PendingIntent`, activity reconnection to the current session, and controller-connection/available-command diagnostics, without changing queue transitions or playback policy.
- `:app:assembleDebug :app:testDebugUnitTest --offline` passed after the change; 28 JVM tests pass. No Android emulator image/AVD is installed, and the refreshed APK was not installed on the physical phone.
- Lock-screen controls, tap-through, Bluetooth controls and server-off playback remain pending physical acceptance. M5 and M6 remain open; the earlier manual Next/background playback result remains confirmed.

## Android M6 — HTTP transfer integration checkpoint (2026-12-10)

- Extracted the production OkHttp request/range/write flow into `ResumableDownload`, called by `ServerApi.downloadTrack`.
- Added loopback HTTP integration tests using synthetic bytes. The first sends a truncated fixed-length response, verifies the partial prefix survives, confirms the next request carries the exact resume offset, and checks the final bytes. A second confirms a `200` response to a Range request truncates/restarts instead of duplicating bytes.
- `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passed after this change (30 JVM tests; 0 failures, 0 skipped). The full isolated Python suite passed 66 tests with one Windows symlink-fixture skip; browser DOM-stub tests passed 36/36; Chrome smoke passed on desktop and compact view with 0 JS exceptions; Python syntax and `git diff --check` passed. The Pixel was not accessed.
- Real server authentication, Android SQLite reference transactions, app-process crash recovery and physical network interruption remain pending; this test verifies the actual OkHttp transfer seam against a controlled synthetic server only.

## M4 — Cross-platform resolved-path regression (2026-12-10)

- Added a deterministic Windows-compatible security regression that makes the production media resolver return a target outside its configured media root and verifies the streaming route returns 404. This exercises the containment guard on hosts where the OS denies symlink creation; the real symlink fixture remains in place for supported test environments.
- `test_arch_foundation.py` ran 15 tests: 14 passed and the real symlink fixture was skipped; the full isolated backend suite passed 67 tests with that same single skip. No server behavior changed.

## M8 — Smart playlist pinning and named conversion (2026-12-10)

- Smart playlists can now be pinned/unpinned from the playlist overview and appear with manual/imported playlist shortcuts. Pin state is account-private and stored in the normalized SQLite projection; schema migration v7 adds the field with a safe `0` default and retains saved smart-playlist rules. Playlist overview now also sorts all types by latest update time; supported edits refresh that timestamp.
- Converting a smart playlist opens the existing name dialog, prefilled with a manual-copy name. The API accepts an optional validated name, preserving the previous same-name behavior for older clients. The conversion remains a snapshot of current matching tracks.
- Regression coverage includes v6-to-v7 migration preservation, persisted pin state, invalid pin/name rejection, chosen conversion names, updated-time sorting, same-filename/different-content imports retaining both byte-exact audio files, and the actual DOM-stub pin/conversion interactions. M8 remains partial; import conflict choice and human visual acceptance remain open.
- Added a reusable Chrome CDP smoke test with its own local server, temporary account, 12 generated WAV files and isolated profile. It rendered Home, Library, playlist overview and the named-conversion builder; checked 1366×768 desktop and 390×844 mobile for horizontal overflow and observed no browser JavaScript exceptions. This verifies layout/interaction paths but is not visual or audio-quality acceptance.
- Expanded that isolated Chrome run through personal tag assignment (including case-insensitive duplicate normalization), tag-aware Library search, and a second account with no visibility into the first user's tags. It seeds one synthetic listening event and renders the 30 daily and 12 monthly chart bars, ranking/metric changes and the second user's empty history. Settings coverage verifies administrators see server/account controls while a separately authenticated regular account does not, and checks Appearance tab controls. Both accounts/data are temporary; this is rendered workflow and role-gating coverage, not human visual acceptance.
- The Pixel was not accessed or updated.

## M8 — Per-user filename conflict choice (2026-12-10)

- Imports now identify different recordings with the same filename and let the user keep both or skip the incoming conflicts. Exact byte-identical duplicates continue to deduplicate first. The choice applies to uploads and configured-folder scans.
- Schema migration v8 stores each account's original filename in user-specific track state; shared catalog metadata and content-addressed media remain unaffected. Existing rows migrate with an empty filename default.
- Automated coverage checks v7-to-v8 migration, keep/skip behavior, account isolation when the same media hash has different user-visible names, configured-folder behavior, and the rendered browser confirmation flow.
- Verification: full isolated backend suite passed 68 tests with one Windows symlink fixture skipped; browser DOM regression suite passed 36/36; Chrome CDP smoke passed the cancel/keep conflict paths alongside existing tag, Statistics and Settings workflows; Python compilation and `git diff --check` passed.
- No Android source or physical device was changed for this checkpoint. Human visual acceptance and the consolidated Pixel checks remain pending.

## M8 — Collection scope and Library columns (2026-12-10)

- The Library can now scope visible tracks to a readable personal or shared collection. The API returns per-collection source IDs only for collections the authenticated user can read; shared tracks remain protected by the same backend authorization rules.
- Album, play-count and duration columns can be independently hidden or restored. Scope and column preferences are saved separately per account in this browser profile.
- Verification: full isolated backend suite passed 68 tests with one Windows symlink fixture skipped; browser DOM regression suite passed 37/37; rendered Chrome smoke verified the personal collection scope, hide/reset column actions, prior filename-conflict choices, tag, Statistics and Settings workflows, and zero layout overflow or JavaScript exceptions.
- Import progress now reports the browser upload percentage and switches to server-processing status when the transfer finishes. Server-side scanning remains indeterminate because the browser does not transfer its file bytes.
- Latest verification: isolated backend suite passed 68 tests (one Windows symlink fixture skipped), browser DOM suite passed 38/38, and rendered Chrome CDP smoke passed with zero JavaScript exceptions and no desktop/mobile overflow. The first unqualified backend run inherited `MODE=remote` from the developer's `.env` and failed because its test cookies require local mode; rerunning with `MODE=local` passed. No Android source or phone was touched.
- Human visual and physical acceptance remain open.

## M8 — Import destinations and named collections (2026-12-10)

- Users can create private named collections, select an owned collection as the destination for file uploads or configured-folder scans, and scope the Library to any readable collection. The server verifies ownership before writes.
- The compatibility snapshot now preserves per-user collection-to-track references across ordinary saves. Importing audio already present in another owned collection links the existing track and shared media blob; same-name conflict checks are scoped to the destination.
- Isolated API tests cover collection creation/name validation, destination ownership, persistent membership and shared-blob reuse. Rendered Chrome creates a second destination, imports an existing synthetic track into it, confirms the original library remains intact, and browses the destination scope.
- Full isolated backend suite passed 68 tests with one Windows symlink fixture skipped; browser DOM regression suite passed 37/37; Chrome CDP smoke passed with zero JS exceptions and no desktop/compact overflow. Import cancellation/progress reporting beyond the current non-blocking status, plus human visual and physical acceptance, remain pending.
- No phone was accessed or updated.

## M9 — Account-scoped Library density (2026-12-10)

- Settings → Appearance now offers comfortable and compact Library density. The choice is applied immediately and stored per signed-in account in this browser profile; it tightens table, Home and playlist-builder rows without replacing the existing desktop/compact responsive layouts.
- Browser DOM suite passed 37/37. Chrome CDP smoke confirmed compact density selection and account-keyed persistence, alongside collection scopes/destinations, column visibility/reset, conflict decisions, tags, Statistics and account-gated Settings. No JS exceptions or horizontal overflow. Python syntax, browser-script syntax and `git diff --check` passed.
- Android source and physical-device acceptance were not touched. Human visual review remains pending.

## M8 — Rendered manual playlist builder verification (2026-12-10)

- Extended `tests/browser_smoke.cjs` to create/edit a synthetic manual playlist in rendered Chrome: search returns both different recordings with the same title, clear search, select and add two tracks, reorder them, remove one, and verify persisted API order and remaining membership.
- `node --check tests/browser_smoke.cjs` and `node tests/browser_smoke.cjs` passed. Chrome reported zero JavaScript exceptions and no desktop/mobile horizontal overflow. All test data, accounts, browser profile and database were temporary.
- Verification passed: backend 68 tests (1 Windows symlink fixture skipped), browser DOM suite 37/37, Chrome CDP smoke including the manual builder workflow, and Android `:app:assembleDebug :app:testDebugUnitTest --offline` (30 JVM tests; 0 failures/skips). `node --check tests/browser_smoke.cjs` and `git diff --check` also passed. Chrome reported zero JavaScript exceptions and no desktop/mobile horizontal overflow. All backend/browser test data, accounts, browser profile and database were temporary.
- The same rendered Chrome smoke saves a reordered/hidden Home section layout through the customization dialog, verifies the rendered section state, and reads back the account-scoped preference from `/api/preferences`.
- It also changes the Frequently Played collection's saved rule through the nested rule editor, previews the result, saves Home, and verifies the user-scoped rule override through `/api/preferences`.
- It also creates a nested smart playlist through the editor, previews and saves it, then reopens it, modifies a nested condition and verifies the saved rule tree through `/api/smart-playlists`.
- This verifies browser/API workflow behavior, not human visual or audio quality acceptance. No Android source or physical device was changed.

## M6 — Background offline-sync progress (2026-12-10)

- The WorkManager foreground notification now changes from indeterminate setup to a byte-based percentage while an offline track transfers, with updates throttled to percentage changes rather than every file buffer. The user-facing text stays generic and does not expose track titles on the notification surface.
- Background playlist-transfer or rejected listening-event failures are stored as a non-sensitive, account-scoped flag and surfaced in the app on the next reconnect or offline-library open; a later successful sync clears the flag. In-app syncs continue to show their direct per-track/listening errors.
- `OfflineSyncProgress`, its notification-update tracker and account-key/failure policy are isolated pure Kotlin logic. JVM tests cover zero, partial, complete, overflow-scale, out-of-range and unknown-size progress, notification throttling, per-account key isolation and failure classification. `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passed with 35 tests, 0 failures and 0 skips; the updated APK is ignored under `android/app/build/outputs/apk/debug/app-debug.apk`.
- Android notification rendering and WorkManager callback behavior have not been exercised on an emulator or the Pixel. No physical device was accessed or updated.

## M7 — Browser smart shuffle (2026-12-10)

- The browser Queue now offers Smart shuffle, which leaves the active/played portion unchanged and orders only upcoming tracks. It preserves intentional duplicate queue entries, spaces artists when a feasible ordering exists, and can weight favorites, less-played/long-unheard tracks, and down-rank repeated skips.
- The four options are saved per account in the browser profile. They default to artist spacing only and remain opt-in for preference-based weighting.
- Browser and Android smart shuffle use feasibility look-ahead so a locally valid pick does not strand identical-artist tracks at the end when a full no-adjacent ordering exists.
- Verification: 40/40 DOM and rule tests pass; the isolated rendered Chrome smoke validates option rendering/persistence and artist spacing. Browser syntax and `git diff --check` pass. The Pixel was not accessed or updated.
- The rendered Chrome smoke now also streams synthetic three-second PCM WAV tracks through the real FastAPI route, checks both explicit Next and natural track completion to the next playing item. This adds browser online-transition coverage; it does not establish Android background/lock-screen behavior.
- Android's seeded look-ahead regression passes as part of 36 JVM tests (0 failures/skips); `:app:assembleDebug` succeeded. Latest APK: `android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- M7 remains partial: gapless transition behavior, configurable crossfade, equalizer, and volume normalization are not yet implemented and signal-verified.

## Android UI redesign — initial shell checkpoint (2026-12-10)

- Began the approved design in `docs/ANDROID_UI_UX_SPEC.md` as a native Kotlin shell, preserving the existing Media3 service, authentication, API, offline store and playback behavior.
- Added Home, Library, Playlists, Downloads and Account destinations; a persistent track/progress/transport/queue dock; visible connection status; a dedicated sign-in screen; and app-private offline-file verification before listing playable downloads.
- Account now links to a Statistics view backed by the existing authenticated `/api/stats` route, with account totals, recorded listening activity, recent daily/monthly listening, top tracks and top artists. Offline state and fetch failures have explicit messages.
- Added shared palette/view helpers and JVM checks for compact durations and locale-stable storage-size labels. Download verification now has a generation guard to prevent duplicate scans and stale account/library results; the dock ticker pauses with the Activity and resumes when foregrounded.
- Automated verification: `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passed; 38 JVM tests, 0 failures, 0 errors, 0 skipped. Backend regression passed 68 tests with one Windows symlink fixture skipped, including the statistics API’s account-isolation and listening-event aggregation checks. The APK is ignored at `android/app/build/outputs/apk/debug/app-debug.apk`.
- This is an initial implementation checkpoint, not completion of the redesign or M5. Home collection customization, richer Library modes/search/filter/sort/selection, reusable track actions, playlist editing/building, expanded Now Playing, responsive layouts and full accessibility refinement are still pending.
- Emulator and physical acceptance remain pending. No AVD is installed; the Pixel was not accessed or updated. Tomorrow's consolidated phone checklist remains the only physical-device acceptance session.

### Android Home follow-up

- Home now reads account-scoped `/api/preferences`, `/api/stats`, and smart-playlist routes. It renders configured sections in the saved order, allows accessible Up/Down reordering and section toggles, saves changes to the server, and opens playable collection details. Smart-playlist cards resolve their current membership through the server before playback.
- Added pure JVM coverage for section normalization, toggling, order preservation and move boundaries. Android build and JVM suite pass with 40 tests, 0 failures/errors/skips. Backend regression remains 68 passed and one Windows symlink-fixture skip from the same API checkpoint.
- This remains emulator-unverified; Android UI automation is pending an installed emulator image. The full rules editor and advanced Library/playlist workflows are still pending.

### Android Library browsing follow-up

- Added Tracks, Artists, Albums and personal Tags modes; matching groups open detail lists and have explicit play actions. Tracks can be searched across title, artist, album and personal tags, filtered by favorites/offline availability, sorted by title/artist/album/duration/play count, and played or shuffled as the current visible set.
- The Android library parser now reads account-scoped `track_tags` from the authorized library response. Pure JVM tests cover search/filter/sort/group behavior, case-insensitive tag grouping and Home preference selection.
- Build and JVM suite passed with 41 tests at that checkpoint. Android UI remains emulator/phone-unverified; advanced filters, collection scope and the playlist builder remain pending.

### Android track actions follow-up

- Track rows now expose a contextual action menu for Play now, Play next, Add to queue, details, favorites, personal tags, manual-playlist insertion and offline save/removal. Favorite, tag and playlist changes use the existing authenticated user-scoped API routes and update the local view after server success.
- Added JVM coverage for queue insertion boundaries. Android build/JVM suite passes with 42 tests, 0 failures/errors/skips. Backend tests for favorites, tags and playlist membership remain part of the 68-test regression run.
- The actions are compile/JVM-verified only; no emulator or Pixel UI interaction was available.

### Android Library multi-select follow-up

- Long-press or check tracks to select without playback. Selection persists across filters/search and reports both selected and currently visible counts. Select visible adds to the selection; selection actions can play, queue, play next, add to a manual playlist, favorite, or replace personal tags in bulk. Selection is cleared on account/library replacement and sign-out.
- Added selection-policy tests and retained explicit server success before local favorite/tag/playlist state updates. Android build/JVM suite passes with 43 tests, 0 failures/errors/skips.
- Emulator/physical behavior is still pending. Advanced filters, collection scope, playlist builder, and visible-layout review remain open.

### Android manual playlist builder follow-up

- Added manual-playlist creation and a native two-pane workflow adapted for portrait: Available tracks supports search and multi-select, and Playlist view shows persisted order with explicit Move up/Move down and Remove controls. Users can rename and play a playlist. Existing playlist API operations commit before local state changes; order updates are serialized in the UI to avoid overlapping writes.
- Playlist entries are removed only from the playlist; server audio storage is untouched. Preview-with-state-restore is not implemented and is clearly not offered.
- JVM tests cover reorder boundaries and preserving repeated playlist entries. Build and JVM suite pass with 44 tests, 0 failures/errors/skips. API behavior is additionally covered by the existing isolated Python playlist-builder tests; emulator/phone acceptance remains pending.

### Android expanded player and queue follow-up

- The persistent playback dock now opens an expanded Now Playing workspace with actual Media3 title/artist, streaming/offline and buffering/paused state, seek position, transport controls, current favorite state, and a repeat-off/all/one cycle.
- The queue workspace shows actual queued items and remaining known duration. Users can play an entry, reorder upcoming items without crossing/moving the active item, remove an entry, or clear upcoming entries after confirmation; saved playlists are unaffected. Queue rows refresh on Media3 timeline updates.
- Added JVM tests for repeat-mode cycling and the active-item queue movement boundary. Android build and JVM suite pass with 46 tests, 0 failures/errors/skips. No emulator/system image is installed, so Now Playing, queue gestures and Media3 controls remain device-acceptance pending. This change does not resolve or claim to resolve the intermittent Android 17 lock-screen controls.

### Android Library collection scope follow-up

- Android now parses only the authorized collection entries already returned by the authenticated `/api/library` response and offers an All accessible music / collection selector above the Library modes. Scope composes with existing search, favorite/offline filters, sort and artist/album/tag browsing; it resets on account/server/offline context changes.
- Added JVM coverage for membership filtering, empty collections and composition with favorites while retaining the current sort order. Android build/JVM suite passes with 47 tests, 0 failures/errors/skips. The related backend account/collection authorization suite passes 11/11. No emulator is installed; the collection picker and actual API JSON-to-view flow remain acceptance pending.

### Android smart-playlist editor follow-up

- The Playlists destination now separates manual and saved smart playlists. Android can create and edit the server's recursive AND/OR rule tree, add nested groups and exclusions, choose supported library fields/operators, set sort and result limit, and view/play matching tracks. Account-scoped pin/unpin and confirmed delete actions use the existing authenticated server routes; only pinned rules appear in Home's smart-playlist section.
- Rule-value policy has JVM coverage for numeric, text, boolean and relative-date values and rejects invalid comparisons. The debug APK assembles and all Android JVM tests pass (49 total, 0 failures/errors/skips). The isolated backend smart-playlist/tag suite passes 10/10, including account isolation, nested rule evaluation, edits, pinning and deletion.
- Native visual interaction, actual authenticated Android API round trips, accessibility and save/reopen behavior remain pending emulator/physical acceptance. No AVD is installed; the Pixel was not accessed or updated. M8 remains partial.

### Android advanced Library filters

- The Library's Advanced rules action reuses the native nested rule editor and applies the saved draft through authenticated `/api/library/query`. Its returned track IDs compose with collection scope, text search, favorites/offline filters and sort; users can reopen or clear the temporary filter. Rules are held only in the current account/library context and are cleared when that context changes or the library is opened offline.
- Android assembles and all 50 JVM tests pass (0 failures/errors/skips), including advanced-rule result intersection with authorized collection and favorite filters. The backend rule-engine suite passes 7/7, and its smart-playlist/API suite passes 10/10 including the authenticated library-query contract.
- UI interaction and the Android app-to-server round trip remain pending emulator/physical acceptance. No emulator AVD is installed; the Pixel was not accessed or updated. M8 remains partial.

### Android Statistics periods and rankings

- Android Statistics now reads the account-scoped `/api/stats/activity` endpoint for the last 30 days, last 12 months or all time. The screen presents per-period listening sessions, starts, meaningful plays, skips and listened time; daily/monthly trends; and metric-selectable top-track/top-artist rankings with direct track play actions. Ranking results include only tracks returned for the signed-in account by the existing authorized API.
- Requests are guarded by account, server, selected period and a generation token so a late response cannot overwrite a newer period or account. JVM tests cover period/metric labels and listening-time formatting. The Android build/JVM suite passes with 51 tests (0 failures/errors/skips), and the isolated stats API suite passes 6/6 including period windows and account separation.
- Android rendering, period switching and track actions remain emulator/physical acceptance pending; no AVD is installed and the Pixel was not accessed or updated. M9 remains partial.

### Android Global Search

- The top-level Search action now opens a dedicated search screen across authorized tracks, artists, albums and manual/imported/smart playlists. Track search includes title, artist, album and personal tags. Artist and album results offer Browse and Play; playlist results offer Open/View and Play. Results are derived from the current authorized account snapshot; smart playlists are displayed only after that account's server data loads successfully. Offline search uses only the local account snapshot.
- `GlobalSearchModel` has JVM coverage for case-insensitive metadata/tag search, playlist ordering, group matches and empty queries. `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passes with 52 JVM tests (0 failures/errors/skips).
- Visual, touch, keyboard and accessibility review remains pending emulator/physical acceptance. No AVD is installed; the Pixel was not accessed or updated. M5/M8 remain partial.
