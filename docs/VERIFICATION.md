# Verification history and V2 checkpoints

## PC Library selection accessibility — checkpoint `717ad04` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks with 0 JavaScript exceptions. The rendered Library accessibility audit checked 608 visible buttons, inputs, selects, summaries and role=button controls; none lacked an accessible name. Each row selection checkbox now announces its track title.
- The run also passed Library search restoration, range and all-match selection for 120 tracks, compact 12-row layout, playback continuity, import conflict skip/keep and partial-success/retry, playlist, statistics and responsive PC workflows.
- `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` — 75/75. `node --check tests/browser_smoke.cjs`, `node --check static/ui-shell.js`, and `git diff --check` passed.

## PC Home quick-access grid — checkpoint `74f8bd3` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='50'; $env:UX_FIXTURE_PROFILE='sparse-home'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed the production sparse fixture at 1366x768, 1920x1080 and 390x844. The approved quick-access grid measures three columns at both desktop sizes and two columns on phone. Four-row track previews remain vertical and contained, with zero horizontal overflow.
- The populated 120-track run and 75/75 Node suite also passed with three-column quick access at 1366px. Inspected `desktop-home.png`, `desktop-home-1920x1080.png`, `desktop-home-sparse-1920-panel-open-top.png` and `mobile-home-sparse-390-top.png`; the fourth shortcut wraps below the three desktop columns.
- This checkpoint changes website CSS and browser acceptance assertions only. The full Python suite remains verified at `c399cc9`; focused account/access authorization remained 11/11 at `1a6fbcf`.

## PC Home playlist tile grid — checkpoint `1a6fbcf` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks with 0 JavaScript exceptions. At 1920x1080, the production browser measured the Home playlist section at the full 1384px content width, arranged four playlists in a seven-column available grid, and reported no horizontal overflow. Existing sparse Home checks still pass.
- `docs/V2_EVIDENCE/current/desktop-home-1920x1080.png` was inspected: the recent track sections remain paired above a full-width, wrapping Your playlists grid. The correction raises the playlist-grid selector above the legacy one-column list rule and lets manual/smart playlist sections span the Home grid.
- `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` — 75/75. `node --check static/ui-shell.js`, `node --check tests/browser_smoke.cjs`, and `git diff --check` passed. Full Python suite last passed at `c399cc9` (103 passed, 1 environment-related Windows symlink-fixture skip); this checkpoint changes CSS and browser assertions only.
- `$env:UX_FIXTURE_COUNT='50'; $env:UX_FIXTURE_PROFILE='sparse-home'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed the sparse 50-track production fixture at 1366x768, 1920x1080 and 390x844. Four-row vertical previews remain within their containers; the long title wraps, unknown durations remain explicit, and empty Favorites/playlist sections stay hidden. Inspected `desktop-home-sparse-1920-panel-open-top.png` and `mobile-home-sparse-390-top.png`.
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -p test_accounts_and_access.py -q` — 11/11, including foreign-collection import denial (403). The integrated 120-track production run at this checkpoint also passed the real selected-file partial-success/retry flow and both same-name conflict choices.

## PC Library global and local search alignment — checkpoint `c399cc9` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks with 0 JavaScript exceptions. Production Chrome verifies a 420px global Search control in the shared header and a 199.6px Library-only search in the Library toolbar. At 1366x768, 12 complete compact tracks fit above the active player; horizontal overflow is 0. Existing Library selection, playback, import, playlist, statistics, settings and responsive workflows in the integrated run passed.
- `docs/V2_EVIDENCE/current/desktop-library-compact.png` was inspected. It shows global and Library-only search in their separate approved locations, the Import action in the page heading, the complete Library toolbar and 12 visible compact rows with the dock and inspector open.
- The 120-track run exposed a timing gap in the same-filename conflict smoke: it clicked before asynchronous file staging completed. The harness now waits for the staged row before each skip/keep action; both cases and all subsequent integrated workflows passed. `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` — 75/75; full Python suite — 103 passed, 1 environment-related Windows symlink-fixture skip; `node --check static/ui-shell.js`, `node --check tests/browser_smoke.cjs`, and `git diff --check` passed.

## PC Settings category overview — checkpoint `8beb757` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. Chrome verifies the Settings overview category set, shared readable-width limit, Back-to-Settings navigation, entry into Home preferences, existing Account/Connection/Appearance workflows, and role-gated administration.
- `docs/V2_EVIDENCE/current/desktop-settings-overview.png` was inspected against the supplied approved Settings composition and reference source: grouped Preferences and Account rows now appear before detail panels. Existing account and connection workflows remain reachable.
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 103 passed, 1 environment-related Windows symlink-fixture skip. `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` — 75/75. `node --check static/ui-shell.js`, `node --check tests/browser_smoke.cjs` and `git diff --check` passed.

## PC stale/offline Library recovery — checkpoint `cad714d` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. The test injects one failed `/api/library` fetch while a track is playing, verifies truthful Disconnected/stale-library state and retention of 120 loaded rows, current track, playing state and queue, then restores connectivity and retries without restarting playback.
- `docs/V2_EVIDENCE/current/desktop-stale-library-recovery.png` was visually inspected; it shows the stale-data notice, last successful refresh, retry affordance and continuing player/queue.
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 103 passed, 1 environment-related Windows symlink-fixture skip. `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` — 74/74. `node --check tests/browser_smoke.cjs` and `git diff --check` passed. Android offline/outbox recovery and additional failure classes remain pending.

## PC Library enlarged-zoom review — checkpoint `8a6beae` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. At the 125% zoom-equivalent viewport (1093x614 CSS px, deviceScaleFactor 1.25), Chrome verifies no page-level horizontal overflow, visible Library content, reachable filter/sort/column tools and the persistent player.
- `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `node --check tests/browser_smoke.cjs`; `git diff --check` passed. Visually inspected `desktop-library-125pct.png`; 12-row compact target remains verified at normal 1366x768.

## PC playlist overview hierarchy — checkpoint `141b0f3` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. It asserts the top-level Playlist frame has a distinct “Browse playlists” panel heading and exactly one active core navigation item, while list/grid, owner/type filters, sorting, creation, details, imports, playback and responsive flows continue.
- `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `node --check tests/browser_smoke.cjs`; `git diff --check` passed. Inspected the refreshed `desktop-playlists-grid.png` capture.

## PC Import partial-result retry — checkpoint `90f1a0a` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. A one-shot synthetic 503 fails the first staged WAV while the second imports; Chrome/API verifies one saved result, one retryable failed row, no pre-retry catalog/membership residue for the failed file, then a successful retry with two cumulative result rows and exactly one membership per file.
- `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `node --check tests/browser_smoke.cjs`; `git diff --check` passed. `$env:MODE='local'; .venv\Scripts\python.exe -m unittest discover -s tests -p test_accounts_and_access.py` — 11/11, including foreign-collection import denial.
- Visually inspected `desktop-import-partial-retry.png` and `desktop-import-partial-retry-complete.png`. No backend or Android source changed; the physical phone and owner library were not used.

## PC Home visual correction — checkpoint `6177102` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='50'; $env:UX_FIXTURE_PROFILE='sparse-home'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed. Exactly 50 isolated tracks, 14 recently played, zero favorites, zero playlists and 49 unknown durations; production Chrome asserted vertical/bounded four-row previews, empty-section behavior, long-title handling and responsive layout, with panel-open/closed and top/scrolled captures at 1366x768, 1920x1080 and 390x844. Refreshed captures were visually inspected.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed, 0 JavaScript exceptions. `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `$env:MODE='local'; .venv\Scripts\python.exe -m unittest discover -s tests -p test_smart_playlists_and_tags.py` — 13/13; `node --check tests/browser_smoke.cjs` and `git diff --check` passed.
- Inspected the populated Home, compact Library, and regenerated sparse Home screenshots against the approved composition imagery. Direct opening of the interactive reference HTML remains blocked by the computer-use browser local-file policy. PC-only source/tests/docs changed; no backend, Android or device files changed in this checkpoint.

## PC shared picker and Library preferences — checkpoint `d2cd9ee` (2026-12-12)

- `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `git diff --check` passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. Production Chrome verifies per-account Library sort across reload/account switch; Import search and in-flow playlist creation; the shared target-row picker from row, bulk, collection, player and Import; subset assignments; all four album/tag/playlist combinations; and existing assignment failure/retry and active-playback continuity.
- Inspected `desktop-import-playlist-picker.png` and `mobile-import-playlist-picker.png` at 1366x768 and 390x844. Browser security policy rejected opening the local interactive reference HTML (`file:` protocol) and explicitly disallowed alternate routes, so direct visual comparison remains blocked. No backend or Android source was part of this checkpoint; no physical phone or live library was used.

## PC navigation restoration — checkpoint `eb597bb` (2026-12-13)

- `node --check tests/browser_smoke.cjs` and `git diff --check` passed. `node --test tests/test_audio_tags.js tests/test_ui_shell.js` remains 68/68.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed with 120 synthetic tracks, isolated accounts and 0 JavaScript exceptions. It verifies Library query/sort/filter/selection/scroll restoration after Global Search and current track/play state/queue/source-position continuity when navigating Home to Library.
- No production code changed in this checkpoint; the check exercises existing navigation/playback owners. Android and physical-device coverage remain pending.

## PC PageFrame alignment — checkpoint `195e81a` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts with 0 JavaScript exceptions. At 1920x1080, the rendered Chrome check verifies one shared computed left/right content inset across all eight PC `.page-frame` screens and the shared page-title font metrics, alongside the established production workflows.
- `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `git diff --check` passed.
- This is browser acceptance coverage only; no production, backend, Android or device code changed. Direct comparison with the approved interactive reference remains blocked by the browser's local-file policy.
## Library preferences — checkpoint `073c417` (2026-12-13)

- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed with 120 synthetic tracks, isolated accounts and 0 JavaScript exceptions. It verifies Library sort and column visibility survive reload, Reset returns the default columns, and the second account receives independent sort/column defaults.
- `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_ui_shell.js` — 68/68; `git diff --check` passed.
- No production code, backend, Android files or device changed in this checkpoint.
## Browser playback workspace — checkpoint `c2f27d9` (2026-12-12)

- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 54/54. The added reusable browser-shell test covers the Now Playing, Queue and Audio Studio views, persisted per-account tab selection, and exactly one active panel.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts. Chrome switches views while a track is active and verifies the current track, play/pause state, advancing position and queue remain intact. It verifies the bottom-bar Audio shortcut, audio processing and crossfade settings, and a 390px mobile overlay with no page overflow. The whole workflow reports 0 JavaScript exceptions.
- `node --check tests/browser_smoke.cjs` and `git diff --check` passed. Desktop 1366×768 and mobile 390×844 Audio Studio captures were inspected. No server/API behavior changed, so backend and Gradle were not rerun. No physical phone or live library was used. Source commit `c2f27d9` is pushed to `origin/ui/website-shell`.

## Library selection retention — checkpoint `7b014b3` (2026-12-12)

- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53. The focused DOM suite verifies that selecting tracks, narrowing the Library by an advanced rule and then by local search preserves both selected IDs, updates the selected count and reports hidden matches without starting playback.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic fixtures plus isolated import rows. Real Chrome verifies selection survives a narrowing query, a hidden selected item is identified, bulk metadata still applies to all explicitly selected tracks, Select all matching selects the filtered result, and all later playlist/playback flows continue. 0 JavaScript exceptions and no measured horizontal overflow.
- `node --check tests/browser_smoke.cjs` and `git diff --check` passed. `docs/V2_EVIDENCE/current/desktop-library-hidden-selection.png` was inspected at 1366×768. Android source was not changed; 1k/10k performance and physical-device acceptance remain pending. No phone or live library was used. Source commit `7b014b3` is pushed to `origin/ui/website-shell`.

## Selected-track bulk metadata editor — checkpoint `73fa37f` (2026-12-12)

- `$env:PYTHONPATH='tests'; $env:MODE='local'; .\.venv\Scripts\python.exe -m unittest test_import_organization -q` — 9/9 passed, including explicit-field bulk edits, inaccessible-track all-or-nothing behavior, duplicate-ID normalization and invalid-field rejection.
- `$env:PYTHONPATH='tests'; $env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 98 passed; 1 environment-related Windows symlink-fixture skip.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53; `node --check tests/browser_smoke.cjs`, `.\.venv\Scripts\python.exe -m py_compile main.py database.py`, and `git diff --check` passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks and isolated accounts. The rendered workflow edits only title on two selected tracks, verifies the third track and unselected fields remain unchanged, clears the personal overrides, and continues the rest of the import/playlist/playback regression. Desktop 1366×768 and mobile 390×844 bulk editor screenshots were inspected; mobile modal bounds are asserted. Chrome reported 0 JavaScript exceptions and no measured horizontal overflow.
- Website/backend only; Android sources and APK were not changed or rebuilt. No physical phone, live library, database, or music was accessed. Source commit `73fa37f` is pushed to `origin/ui/website-shell`. W07/D02/G02 remain partial due to broader metadata-format coverage and Android cache propagation, as well as other V2 gates.

## Staged audio preview and corrupt-file checkpoint — 2026-12-12 (`782c539`)

- `$env:PYTHONPATH='tests'; $env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 97 passed; 1 environment-related Windows symlink-fixture skip. The new malformed WAV test confirms the import is rejected with `audio_unreadable`, leaves the catalog unchanged and removes the server staging file.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53. `node --check tests/browser_smoke.cjs`, `git diff --check`, and `.\.venv\Scripts\python.exe -m py_compile main.py database.py` passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks. Staged valid WAVs display filename title suggestions and browser-read 0:03 duration; embedded tags and definitive validity are explicitly shown as server-checked during import. Mobile review verifies the preview row stays within the 390px viewport. The full import/organization, metadata, playback and library workflows completed with 0 JS exceptions and no measured horizontal overflow.
- `docs/V2_EVIDENCE/current/mobile-import-audio-preview.png` was inspected; screenshot outputs are ignored. No live library, database, or phone was used. `782c539` is pushed to `origin/ui/website-shell`.
- Still partial: browser-dependent duration is not a full embedded-tag preview or definitive validity check; the server remains authoritative during import. Unsupported codecs, malformed-format matrix, quota/concurrency/assignment fault recovery and cancellation remain open. This is not a V2 release candidate.

## Account-scoped manual metadata editor checkpoint — 2026-12-12 (`6bfac78`)

- At backend checkpoint `8a63a9d`, `$env:PYTHONPATH='tests'; $env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 96 passed; 1 environment-related Windows symlink-fixture skip. The API now enforces 200-character title overrides, consistent with artist and album validation.
- At `6bfac78`, `node --test tests/test_ui_shell.js` — 47/47; `node --check tests/browser_smoke.cjs` and `git diff --check` passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against isolated synthetic accounts and 120 generated tracks. The flow edits title/artist/album, verifies account API state, clears overrides back to shared metadata, closes/reopens with Escape, and continues the playlist/playback workflow; 0 JS exceptions and no measured horizontal overflow.
- Desktop 1366×768 and mobile 390×844 captures for the editor were visually inspected in ignored `docs/V2_EVIDENCE/current/desktop-track-metadata-editor.png` and `mobile-track-metadata-editor.png`. No live database, music library, or phone was used. `6bfac78` is pushed to `origin/ui/website-shell`.
- W07/D02 remain partial: multi-track manual override, broader ID3/FLAC/Ogg and independent duration coverage, and Android cache propagation are still open. This is not a V2 release candidate.

## Import storage preflight checkpoint — 2026-12-12 (`ca3e411`)

- `$env:MODE='local'; $env:PYTHONPATH='tests'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 96 passed; 1 environment-related Windows symlink-fixture skip. API tests verify existing/repeated/new content byte estimates, duplicate reuse, account quota presentation and that regular users receive no global quota or filesystem totals.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53 passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed with 120 synthetic tracks, 0 JavaScript exceptions, no measured horizontal overflow. It computes actual Web Crypto SHA-256 values for staged audio, verifies existing and repeated duplicate counts, new logical/physical bytes and account quota text, then completes the organization/import and downstream playback workflows.
- `node --check tests/browser_smoke.cjs` and `git diff --check` passed. `docs/V2_EVIDENCE/current/desktop-import-storage-preflight.png` was inspected; screenshot outputs are ignored. No live library or phone was used. `ca3e411` is pushed to `origin/ui/website-shell`.
- Preflight is not a storage reservation; quotas and space remain checked during commit. Import metadata/audio validity/duration preview, invalid-file/concurrent quota/partial-failure matrix and the remaining V2 UI, integration and performance gates remain open.

## Filename metadata fallback and review checkpoint — 2026-12-12 (`66104ed`)

- `$env:MODE='local'; $env:PYTHONPATH='tests'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 94 passed; 1 environment-related Windows symlink-fixture skip. The full run includes migration 11 and filename tag/fallback regressions. After adding explicit allowed/rejected/unauthorized apply assertions, the focused `test_metadata_import test_import_organization test_database_migrations` suite passed 16/16.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53 passed.
- `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed with 120 synthetic tracks, 0 JavaScript exceptions, no measured horizontal overflow. The integrated browser selects a legacy row, previews title/artist changes, asserts the mobile modal bounds, applies the choices, and confirms the authorized API state.
- `node --check tests/browser_smoke.cjs` and `git diff --check` passed. Desktop and 390×844 mobile metadata-review screenshots were visually inspected in ignored `docs/V2_EVIDENCE/current/`. No live database, library or phone was used. `66104ed` is pushed to `origin/ui/website-shell`.
- Remaining: pre-import server metadata/hash/quota/free-space review; broader tag-format and independent duration matrix; generic freeform artist/title/album editing; Android cache propagation after changed metadata; and the other open W07/D02, G02/G03 and performance gates. This is not a V2 release candidate.

## Website import organization checkpoint — 2026-12-12 (`b94e539`)

- `$env:MODE='local'; $env:PYTHONPATH='tests'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 90 passed; 1 environment-related Windows symlink-fixture skip. Coverage includes migration 10, per-account album override isolation/clear, title override preservation, input validation and duplicate import track IDs.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 53/53 passed.
- `$env:UX_FIXTURE_COUNT='120'; node tests/browser_smoke.cjs` — passed against disposable generated tracks/accounts. The flow imports synthetic audio, reuses an existing exact duplicate, handles a repeat within the same batch, assigns different staged subsets to two manual playlists, preserves preexisting personal tags, checks collection counts, downstream playback and mobile review/actions; zero JavaScript exceptions and no horizontal overflow were observed.
- Focused import API tests and Chrome flow use isolated test databases/media. No live library or phone was used. `git diff --check` passed before the source checkpoint was committed. Source checkpoint `b94e539` is pushed to `origin/ui/website-shell`.
- Remaining W06/D03 gaps are pre-import server-side audio/metadata/hash review and actual unique-byte/quota/free-space preflight, plus invalid/rejected/concurrent quota and broader injected organization-failure tests. Existing import commit paths still revalidate authorization and storage quotas. This checkpoint does not complete V2 or refresh the Android APK.

`ROADMAP.md` defines scope; `STATUS.md` records current implementation and evidence. This plan consolidates automated checks, not a declaration that all checks have passed. Reconcile status with current evidence before each milestone.

## Android Download all visibility — 2026-12-12 (`664d0e96adcfd4abb2765851be63e2b5c3d04707`)

- Android QA JVM and debug APK: from `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — `BUILD SUCCESSFUL`; 79/79 JVM tests passed and the debug APK was rebuilt.
- Isolated emulator integration: `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — Download all/library-safety journey passed 1/1 on `emulator-5554`. It verified the Library action is immediately below its summary, opens selected-count/storage preflight, cancels cleanly, then completes the existing hash-verified download and library-removal safety checks against synthetic HTTPS media.
- `git diff --check` passed. A first UI automation attempt exposed a brittle Cancel-button selector; the test was corrected to find the dialog button by class/text, and the complete isolated journey then passed. A connected physical phone was listed by ADB but received no ADB commands; every install and instrumentation action was explicitly pinned to `emulator-5554`.
- APK output remains ignored at `android/app/build/outputs/apk/debug/app-debug.apk`.

## V2 checkpoint — 2026-12-12 (`68a136ac397949316bb8104ad64267f0f8a2515a`)

- Android QA from `android/`: `$env:JAVA_HOME='F:\android_studio\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest --offline --rerun-tasks --console=plain` — `BUILD SUCCESSFUL` on Android 17 `Pixel_9_Pro_XL` AVD. Instrumentation XML reports 38 cases, 0 failures/errors, 5 expected harness/process-death skips (33 executed passes); QA JVM XML reports 79 tests, 0 failures/errors/skips. All Gradle tasks were rerun. ADB was pinned to `emulator-5554`; no commands were sent to the connected physical phone.
- Full isolated Android HTTPS integration: `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1` — core authenticated sign-in/library journey 2/2; Downloads screen Download all and library-removal safety 1/1. Uses a disposable database, account, certificate and generated WAV; the download was hash-verified and removal left server audio present.
- Python: `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 87 passed, 1 environment-related Windows symlink-fixture skip.
- Browser unit/regression: `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 52/52 passed.
- Rendered Chrome: `$env:UX_FIXTURE_COUNT='120'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks with 0 JavaScript exceptions. It also reproduced open V2 presentation gaps: Home displays nine tall dashboard sections; mobile Library's table measures 410px in a 340px content viewport; playlist overview still lacks the approved filter chips and remembered grid/list switch. These are tracked in `docs/V2_PROGRESS.md`; passing smoke behavior does not close those visual requirements.
- Download all changes and captured evidence are in checkpoint `68a136a`. APK output and test result XML remain ignored build artifacts; the release APK still needs rebuilding after the final V2 implementation.

## Release candidate revalidation — 2026-12-11

- Final guarded Android regression after notification-test reliability work: `:app:connectedQaAndroidTest :app:testQaUnitTest --offline --console=plain` succeeded on the Android 17 `Pixel_9_Pro_XL` AVD. Instrumentation XML: 36 tests, 0 failures/errors, 4 expected harness/process-death skips; QA JVM results: 74/74. The ADB preflight required only `emulator-5554` and verified `ro.kernel.qemu=1`.
- Foreground sync notification reliability: an earlier full run missed the notification-shade card although an isolated run passed. The reusable instrumentation now separately waits for Android's active notification, clears any prior shade state, then checks the rendered SystemUI card with diagnostic text on failure. The focused case passed, then the complete AVD suite passed with it included. No playback/notification production behavior changed.
- The isolated FastAPI-to-Android HTTPS integration passed 2/2. It now confirms the actual Account screen renders the account-only storage summary after the API returns the synthetic account's attributed bytes; it also covers sign-in, streamed playback, playlist preview, offline sync and Statistics. Temporary database, account, certificate and synthetic audio only.
- Latest debug APK: `android/app/build/outputs/apk/debug/app-debug.apk` (ignored; not committed). On the user's request to run the completed build, it was installed with update mode and launched on the Pixel; the app process was confirmed running. No library entries were changed. The rest of physical acceptance remains pending.
- Review of M4–M9 found no remaining automated implementation blocker. Consolidated physical acceptance remains pending; see the checklist below. Do not mark the milestones complete before those checks.

## Consolidated physical acceptance — run once when the owner begins

The requested APK install and launch are complete. Continue with the remaining checks when the owner begins this session. Keep the production library intact; for removal, verify the confirmation and cancel it on a real library item.

1. Install/update and launch the latest APK, sign in, and confirm the private Tailscale HTTPS URL reaches the PC server.
2. Stream a track over Tailscale; seek, use Next/Previous, lock the screen, and check notification plus lock-screen Play/Pause/Next controls.
3. Download one track (and a playlist if available), turn Tailscale off and stop the PC server, then verify the downloaded items play offline and remote-only items stay unavailable. Reconnect and verify normal streaming resumes.
4. In Library, check search, favorite swipe in both directions, the left-swipe removal confirmation (cancel it), manual playlist add/play/remove, and the Download all estimate/confirmation (cancel if the full library is not intended for the phone).
5. Review portrait and landscape layout, text scaling, touch targets, library/playlist navigation and the persistent player on the Pixel.
6. Listen through the intended speaker/headphone/Bluetooth outputs; assess EQ, normalization, crossfade and track transitions for audibility, clipping, gaps and background behavior.

Record each item as pass, fail or not applicable. The emulator and synthetic integration checks do not substitute for this hardware and preference review. Do not use permanent server-file deletion during acceptance.

## 2026-12-11 — Owner-requested Pixel launch

| Check | Result | Evidence |
| --- | --- | --- |
| Debug build | Pass | `:app:assembleDebug --offline --console=plain` completed successfully; all tasks were already current. APK: `android/app/build/outputs/apk/debug/app-debug.apk`. |
| Install and launch | Pass | `adb install -r` installed the current APK on the connected Pixel 9 Pro XL; `am start -n com.kevin.personalmusic/.MainActivity` returned successfully and `pidof` confirmed the app process. |
| Data scope | Verified | No library/favorite/playlist/removal actions were performed. The remainder of the consolidated physical acceptance list above is still pending. |

## Latest verification — Android offline cache and populated library (2026-12-11)

- `OfflineStoreIntegrationTest.cachedSnapshotRetainsLibraryRuleMetadataAndV3MigrationPreservesLegacyRows` passed on Android 17 `Pixel_9_Pro_XL`. The test reopens a version 4 cache and compares complete `Track` metadata, then opens a synthetic version 3 SQLite database and verifies the legacy row survives with safe defaults for the four new columns.
- `MainActivityUiTest.offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags` passed on the same AVD. The synthetic account contains 120 tracks, 12 artists, 20 albums, 30 favorites, four personal tags, two overlapping 80-track playlists and one physical hash-addressed audio fixture. UI Automator verifies Home/library counts, tag and artist browsing, scroll access to track 119, both playlist cards and one deduplicated audio blob.
- Full Android command `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` succeeded: 36 instrumentation cases, 32 passed, 4 expected harness-only skips, no failures/errors; QA JVM 74/74; debug APK assembled. The isolated FastAPI-to-Android HTTPS integration passed 2/2. `verify_process_crash_recovery.ps1` and `verify_transfer_process_death.ps1` each passed both prepare and post-process-death recovery stages using the isolated QA package.
- Cross-platform regression on the same checkout: Python suite 83 passed with 1 environment-related Windows symlink-fixture skip; browser audio/UI tests 49/49; rendered Chrome smoke passed on 12 generated tracks with 0 JavaScript exceptions and 0 desktop/mobile overflow. ADB was guarded to require only `emulator-5554`; no physical device or live music data was accessed. The physical server-off check and real audio/lock-screen/Tailscale acceptance remain pending.

## Current audit — Server Storage Management (2026-12-11)

- Audited source revision `b02212e0ecb0a6e389ae391f955128188d616952`; the approved storage-management implementation and reusable coverage were already present and pushed, so this was a verification/documentation checkpoint rather than a new implementation change.
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 83 passed, 1 environment-related Windows symlink-fixture skip.
- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 49/49 passed (43 shell checks and 6 browser-audio policy checks).
- `node tests/browser_smoke.cjs` — passed against disposable data/accounts and 12 generated audio tracks. Chrome saved global and per-account storage limits, rendered managed/logical/deduplication/filesystem metrics, confirmed regular-account access shows only its own allowance and no administrator storage rows, and completed the surrounding playback/UI workflow with 0 JavaScript exceptions and 0 horizontal overflow at desktop and mobile widths.
- `JAVA_HOME=F:\\android_studio\\jbr; ANDROID_SERIAL=emulator-5554; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — successful on Android 17 `Pixel_9_Pro_XL`: 34 instrumentation cases, 30 passed, 4 expected harness/process-death skips, 0 failures/errors; the 74-case QA JVM suite passed in a fresh `--rerun-tasks` run; the debug APK assembled (source tasks were up-to-date).
- `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` — 2/2 passed with a disposable HTTPS FastAPI database, account, certificate and generated WAV. Before both Android runs, ADB was guarded to require that `emulator-5554` was the only connected device.
- Storage-specific backend and migration coverage, rendered admin workflow and Android Account quota UI remain documented in the entries below. The physical Pixel was not accessed; physical lock-screen/audio/VPN and visual acceptance remain pending.

## Reverification — Approved Server Storage Management on current branch (2026-12-11)

- Current source head before the smoke-test timing adjustment: `769b92b`. `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -q` — 83 passed, 1 environment-related Windows symlink-fixture skip. `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 49/49 passed.
- The rendered Chrome smoke initially hit a timing-sensitive check after Next: its later CDP poll observed the correctly selected track at 1.04 seconds, just beyond the old `<1 second` assertion. An immediate unmodified rerun passed. The reusable smoke now captures `currentTime` synchronously in the same browser evaluation that dispatches Next and asserts the reset immediately. Two consecutive `node tests/browser_smoke.cjs` runs passed against generated tracks and disposable accounts. Both verified global and per-account limit editing, filesystem/deduplication display, regular-account isolation, streamed playback/crossfade workflows, 0 JavaScript exceptions and no desktop/mobile horizontal overflow.
- Storage behavior is implemented and automatically covered: first-contributor SHA-256 attribution, safe migration with unknown historical attribution left null, global/account/unlimited enforcement, cross-account exact duplicates, playlist references, concurrent imports, configured-folder imports, quota reduction without deletion, failed/interrupted imports and persistence across a fresh process. Android Account summary is separately JVM/UI/integration tested. No live library or physical phone was used.
- Guarded Android revalidation of the same source revision: `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — `BUILD SUCCESSFUL`; Android 17 AVD report contains 36 instrumentation cases, 0 failures/errors and 4 expected harness/process-death skips; QA JVM XML reports 74 tests, 0 failures/errors/skips; debug APK assembled. The guard checked that `emulator-5554` was the sole ADB device and reported `ro.kernel.qemu=1`. The physical Pixel was not accessed.
- `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` — passed 2/2 on `emulator-5554`: the native sign-in UI journey checked Statistics; the API integration checked the disposable account's attributed bytes and quota presentation, authorized streaming, playlist preview and offline sync. Separate Android UI Automator coverage verifies the storage summary on Account. The wrapper's new preflight verified `emulator-5554` is the sole ADB device and `ro.kernel.qemu=1`. It removed only its validated GUID temp directory beneath the system temp root. No live data or physical device was used.

## Latest verification — Browser streamed crossfade (2026-12-11)

- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 49/49 passed after adding crossfade controls and dual-player integration.
- `node tests/browser_smoke.cjs` passed on Chrome against a disposable FastAPI data root, isolated account and 12 generated WAV tracks. It verified the default natural transition, saved the account-scoped one-second crossfade setting, and verified a streamed incoming track was already playing beyond 0.35 seconds at handoff; playback continued, queue state changed to the new active track, and the IDs remained correctly assigned. A second overlap was paused and verified to stop both players; a third was interrupted with Next and verified to start the selected track near the beginning; a fourth changed the upcoming queue during a fade and verified the stale preload was canceled, the replacement preload matches the edited queue and Next starts that replacement. The same run exercised EQ/normalization, storage and account isolation, and desktop/mobile overflow; 0 JS exceptions. It also exposed and led to a fix for a negative first-frame volume caused by an RAF timestamp slightly preceding fade start; progress is now bounded to [0, 1].
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 83 passed, 1 Windows symlink-fixture skip. `node --check static/ui-shell.js`, `node --check tests/browser_smoke.cjs` and `git diff --check` passed. No live library, physical phone or generated APK was used.
- Same-revision regression: `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 83 passed, 1 Windows symlink-fixture skip; Android 17 `Pixel_9_Pro_XL` AVD command `$env:JAVA_HOME='F:\android_studio\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` succeeded with 34 instrumentation cases (30 passed, 4 harness skips, 0 failures/errors), 74 JVM tests passed, and debug APK assembly. `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1` passed 2/2 using temporary server data, certificate and generated audio. The only ADB-visible device was the emulator.
- Browser transition timing and queue handoff are verified; audible fade quality and Android-specific output remain pending physical acceptance. Android source was unchanged in this checkpoint. The physical Pixel was not accessed.

## Latest verification — Android media controls (2026-12-11)

- On the Android 17 `Pixel_9_Pro_XL` AVD (`emulator-5554`), `:app:connectedQaAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.PlaybackServiceIntegrationTest#activeMediaSessionPublishesControlsOnTheSwipeLockScreen --offline --console=plain` passed 1/1. It wakes the display, asserts the synthetic media title/Pause/Next controls on swipe keyguard, invokes Next and verifies the second item remains READY/playing, then restores the previous lock-screen setting.
- `:app:connectedQaAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.PlaybackServiceIntegrationTest#activeMediaSessionPublishesTransportControlsInTheSystemNotificationShade --offline --console=plain` passed 1/1, locating the Android media card, asserting Pause/Next and verifying the Next action advances the still-playing item.
- These are app and Android 17 AVD checks. They do not establish device-specific Pixel lock-screen policy or physical audio output. No physical device was connected or accessed.

## Latest verification — Browser M7 EQ and normalization (2026-12-11)

- `node --test tests/test_browser_audio.js tests/test_ui_shell.js` — 49/49 passed. The reusable browser audio tests cover malformed and bounded settings, five peaking filters, normalized levels, master-volume compensation, optional disable/reset, Nyquist filtering and ordinary-playback fallback when Web Audio is absent or partial.
- `node tests/browser_smoke.cjs` passed against Chrome and a disposable FastAPI server with generated WAVs/test accounts. It saved the EQ and normalization settings under the signed-in account key, played streamed audio through the initialized browser effect graph, verified the graph-ready status and persistent playback, checked regular-account isolation, and measured no JS exceptions or horizontal overflow in Playback settings at 390 px.
- `node --check static/browser-audio.js`, `node --check tests/browser_smoke.cjs` and `git diff --check` passed. No backend or Android source changed in this checkpoint.
- Browser processing is verified through the Web Audio graph and synthetic playback, not subjective or physical output. Browser crossfade is implemented and covered by the current checkpoint above. M7 remains partial pending physical audio acceptance. The physical Pixel was not accessed.

## Latest verification — Approved storage-management checkpoint audit (2026-12-11)

- Audited revision `edd10d5c04f8681f8996265630512387e9b5bc66`. Server storage management was already present across the roadmap, architecture, status, code map, API, migration, admin panel and Android Account screen; no implementation change was needed.
- `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -p 'test_storage_management.py' -q` — 7/7 passed. `test_database_migrations.py` — 5/5 passed. Full backend command `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 83 passed, 1 environment-related Windows symlink skip.
- `node --test tests/test_ui_shell.js` — 42/42. `node tests/browser_smoke.cjs` passed against disposable data and generated audio, including rendered global/account limit editing, filesystem/deduplication display, regular-account isolation, streamed and natural playback transitions, no JavaScript exceptions and no desktop/mobile horizontal overflow.
- On the Android 17 `Pixel_9_Pro_XL` AVD (`emulator-5554`), `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` succeeded: 34 instrumentation cases, 30 passed, 4 expected wrapper-only skips, no failures; QA JVM 74/74; debug APK assembled. The FastAPI-to-Android HTTPS integration wrapper passed 2/2 with disposable data and generated audio.
- Physical Pixel was not accessed or updated. Physical lock-screen visibility, real Tailscale routing, audible effects/audio quality and final human visual acceptance remain pending.

## Latest verification — MediaController lifecycle and Android regression (2026-12-11)

- The combined Android UI suite exposed `IllegalArgumentException: Service not registered` while Media3 deferred a controller service unbind across Activity teardown. `MainActivity.connectController()` now creates the controller with `applicationContext`, so Activity destruction cannot implicitly unregister its service binding before Media3 cleanup. The responsive-playlist UI Automator case verifies the recreated Activity reconnects to its MediaSession after both landscape and portrait rotation.
- The same suite found state leakage in its own assertions. The offline-playback UI test now saves and restores the device's loudness-normalization and master-volume preferences, begins the normalization assertion from a deterministic disabled setting, and uses a 120-second synthetic WAV so emulator load cannot finish the two-second fixture before the READY/playing assertion.
- Focused `MainActivityUiTest` passed 5/5 on the Android 17 `Pixel_9_Pro_XL` AVD. Full command `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed: instrumentation 34 total, 30 passed, 4 expected harness-only skips, 0 failures; QA JVM 74/74; debug APK assembled.
- `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` passed 2/2 on the same AVD using temporary server data, certificate and synthetic audio. Airplane mode was confirmed off after verification. The physical Pixel was not accessed.

## Latest verification — Mutagen metadata and WAV fallback (2026-12-11)

- Installing the declared Mutagen dependency exposed that Mutagen returns no parser for valid RIFF/WAVE fixtures. The importer now routes unsupported-by-Mutagen formats through the existing signature and structural fallback; malformed WAV data still fails validation.
- `MODE=local; .venv\Scripts\python.exe -m unittest discover -s tests -p 'test_metadata_import.py' -v` — 4/4 passed. Generated ID3 MP3 and PNG fixtures verify title/artist/album/duration extraction, content-addressed artwork, authenticated owner-only access, invalid-image rejection and supported image signatures. A generated standard WAV verifies fallback parsing with Mutagen installed.
- `MODE=local; .venv\Scripts\python.exe -m unittest discover -s tests -q` — 83 passed, 1 Windows symlink-fixture skip. This rerun followed an initial Mutagen-enabled run that exposed seven WAV import failures; the fix restored all WAV upload, configured-folder and storage-accounting import paths.
- `node --test tests/test_ui_shell.js` — 42/42. `node tests/browser_smoke.cjs` — passed against disposable data with 12 generated WAVs, rendered playback transitions, storage and account workflows, 0 JavaScript exceptions, and no desktop/mobile horizontal overflow. `python -m py_compile main.py tests/test_metadata_import.py` and `git diff --check` passed.
- Android code was not changed in this checkpoint; the previously recorded Android emulator/JVM results are unchanged. Physical Pixel acceptance remains pending and the device was not accessed.

## 2026-12-11 — Legacy Android download manifest fallback

| Check | Result | Evidence |
| --- | --- | --- |
| Reproduction and fix | Pass | An isolated SQLite fixture with catalog/media rows and an intentionally empty `library_items` projection reproduced the screenshot's missing manifest. The active admin's `/api/library` response now includes the SHA-256 and exact byte size from its legacy catalog, matching the existing administrator-only library fallback. |
| Security regression | Pass | The same test authenticates a regular account and confirms it sees neither the fallback song nor its manifest, and cannot stream the file. The admin's authenticated stream response is also checked against exact synthetic bytes. |
| Targeted backend tests | Pass | `$env:MODE='local'; $env:PYTHONPATH='tests'; .venv\Scripts\python.exe -m unittest test_storage_management -v` — 9/9 passed, including the new legacy-empty-projection regression. |
| Full Python regression | Pass | `$env:MODE='local'; .venv\Scripts\python.exe -m unittest discover -s tests -q` — 85 passed, 1 environment-related skip. |
| Android build/instrumentation | Not run | The Gradle wrapper could not open `C:\Users\kevin\.gradle\wrapper\...\gradle-9.6.0-bin.zip.lck` due to Windows access denied. Connected instrumentation remains protected by the ADB guard because the physical Pixel is visible; no ADB command was sent to it. This change only affects the Python server. |
| Data and acceptance | Pending | All reproduction used a disposable temporary database and synthetic audio. No live database, library files, or physical phone were modified. Restart the server with this code before retrying Download; no Android APK update is expected. |

## 2026-12-11 — Legacy catalog import and removal

| Check | Result | Evidence |
| --- | --- | --- |
| Reproduce delete failure | Pass | A temporary account/database with two legacy catalog entries and zero normalized `library_items` reproduced entries reappearing after `/api/songs/remove`. |
| Removal behavior | Pass | The compatibility view now remembers removed legacy IDs and materializes remaining entries into the administrator's normal private collection on first mutation. Tests remove one entry and then the final entry; neither reappears, and library-only removal leaves files untouched. |
| Import behavior | Pass | Uploading a synthetic WAV while the legacy catalog has no normalized entries preserves the old missing-file catalog row and adds the new track. Both become normal collection references. |
| Backend regression | Pass | `$env:MODE='local'; $env:PYTHONPATH='tests'; .venv\Scripts\python.exe -m unittest test_remove_and_delete test_storage_management -v` — 14/14 passed. Full suite: 87 passed, 1 environment-related skip. |
| Browser regression | Pass | `node --test tests/test_ui_shell.js` — 43/43; `node tests/browser_smoke.cjs` passed against temporary data and synthetic tracks, 0 JS exceptions. |
| Live data | Pending | Tests use disposable databases and synthetic audio only. No live track was removed, imported, or moved. |

## 2026-12-11 — Android library download scroll retention

| Check | Result | Evidence |
| --- | --- | --- |
| Cause and fix | Pass | A successful manual download calls `refreshOfflineAvailability()`. Once the file is verified, that method redraws the current Library destination; `renderDestination()` now restores the same destination's scroll offset after layout. Switching to another destination still starts at its normal top position. |
| UI regression | Implemented, not run | `MainActivityUiTest.offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags` scrolls a synthetic 120-track library to its last track, invokes the same offline-availability refresh used after download completion, and checks that the prior scroll offset and last track remain visible. |
| Android compilation and JVM | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:compileQaAndroidTestKotlin :app:testQaUnitTest --offline --console=plain` — successful; QA JVM tests 74/74. |
| Debug APK | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:assembleDebug --offline --console=plain` — successful. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (ignored). |
| AVD and physical acceptance | Pending | Instrumentation was not run because the guarded ADB runner sees the physical Pixel alongside the emulator. No physical-device command or install occurred. Run the new UI regression on the AVD when only the emulator is connected; physical-device acceptance remains for the consolidated session. |

## Latest verification — Android Home empty-collection actions (2026-12-11)

- Review of the synthetic Android 17 Home screenshot found a misleading enabled Play action on the empty Favorites quick-access card. Empty Home shortcuts, manual/smart playlist cards and collection Play actions now use the disabled control style; browsing remains available. `MainActivityUiTest.offlineShellNavigatesHomeLibraryPlaylistsAndDownloads` asserts that the empty Favorites Play action is disabled and the populated Recently added action remains enabled.
- Focused command: `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.MainActivityUiTest#offlineShellNavigatesHomeLibraryPlaylistsAndDownloads' --offline --console=plain` — passed.
- Full command: `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — passed on the named `Pixel_9_Pro_XL` AVD: 34 instrumentation cases (30 passed, 4 expected harness/process-death skips), 74 JVM tests, no failures/errors, and debug APK assembly. Airplane-mode state is restored to off. Physical visual preference and acceptance remain pending; the Pixel was untouched.
- After the full suite, `pwsh.exe -NoProfile -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` passed both isolated FastAPI-to-Android integration journeys.

## Latest verification — Android accessible control labels (2026-12-11)

- Revision before this checkpoint: `0e8dc67`. The reusable `MainActivityUiTest` journey audits visible clickable/long-clickable views and `SeekBar`s across Home, Library, playlist overview/detail, Downloads and Account; controls must expose text, a content description or an input hint. It found missing accessible names on both playback-position sliders. `MainActivity` now labels the compact dock and Now Playing seek bars `Track position`.
- Focused command: `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.MainActivityUiTest' --offline --console=plain` — passed 4/4 UI tests on the Android 17 `Pixel_9_Pro_XL` AVD.
- Full Android regression: `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — passed on retry: 32 instrumentation cases, 28 passed, 4 expected wrapper-only skips, no failures/errors; 74 JVM tests passed; debug APK assembled. An earlier invocation aborted during fresh-install test cleanup with a Media3 `Service not registered` teardown exception. The focused class and subsequent full run both passed without source changes; retain the event as a transient emulator/test-process teardown issue rather than a fixed application defect.
- `pwsh.exe -NoProfile -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` — passed 2/2 FastAPI-to-Android instrumentation cases using disposable server data, a synthetic WAV, an ephemeral test certificate and the QA app on `emulator-5554`.
- Backend and browser regression at the same source revision: `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -q` — 79 passed, 1 Windows symlink-fixture skip; `node --test tests/test_ui_shell.js` — 42/42; `node tests/browser_smoke.cjs` — passed rendered Chrome workflow with storage limit/account isolation, playback transitions and zero JS exceptions/overflow.
- No physical device or live music data was accessed. The AVD name audit does not replace TalkBack output review, touch-target measurement, subjective visual review or physical-device acceptance.

## Latest verification — Responsive Android playlist builder (2026-12-11)

- `MainActivityUiTest.playlistBuilderShowsResponsivePanesAndRestoresDraftAcrossOrientation` passed on Android 17 `Pixel_9_Pro_XL` AVD (`emulator-5554`). A synthetic offline library verifies portrait's Available/Playlist tabs, selects a track and searches, changes orientation, then asserts both landscape panes render side by side with the selection/search/editor restored and accessible control names intact. Rotating back confirms portrait tabs and the saved draft remain.
- Focused command: `$env:JAVA_HOME='F:\\android_studio\\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\\gradlew.bat :app:connectedQaAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.MainActivityUiTest#playlistBuilderShowsResponsivePanesAndRestoresDraftAcrossOrientation' --offline --console=plain` — passed 1/1.
- Full Android regression: `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` — 34 instrumentation cases, 30 passed, 4 expected harness/process-death skips, 0 failures/errors; 74 JVM tests passed; debug APK assembled. `pwsh.exe -NoProfile -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` passed 2/2 Android-to-FastAPI instrumentation cases with isolated data and audio.
- Only the isolated QA package and named AVD were used. Tablet hardware and final product/visual acceptance remain pending; the physical Pixel was not accessed.

## Latest verification — M6 offline playback and SystemUI notification regression (2026-12-11)

- `MainActivityUiTest.offlineEntryShowsOnlyAHashVerifiedSyntheticLocalTrack` now enables Android airplane mode before playback, confirms the mixed synthetic cache queues only its hash-verified local `file:` URI and Media3 reaches `READY`/playing, then restores the previous network setting in `finally`. The test passed in the full run and `settings get global airplane_mode_on` returned `0` afterward. This proves local playback with the AVD network radios disabled; server-off physical Pixel acceptance remains pending.
- `ForegroundSyncNotificationIntegrationTest.runningSyncShowsItsForegroundNotificationInAndroidNotificationShade` holds a synthetic HTTPS `/api/library` response during real WorkManager foreground execution, opens Android SystemUI's notification shade with UI Automator and confirms “Syncing offline music.” It observes SystemUI directly and does not rely on `NotificationManager.activeNotifications`.
- Two full-suite attempts before the final pass failed only at this notification assertion. Logcat showed Android 17 shedding the QA package's foreground notification after the preceding Media3 tests exceeded the per-package enqueue rate. Renaming the integration class to run before notification-heavy playback tests fixed the suite order. The focused test passed, then `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed: 34 instrumentation cases (30 passed, 4 expected harness/process-death skips), 74 JVM tests, no failures/errors, and debug APK assembly. The retry/constraints worker test passed in the same suite.
- `pwsh.exe -NoProfile -File .\\android\\scripts\\verify_fastapi_android_integration.ps1` passed afterward: both isolated Android-to-FastAPI instrumentation journeys passed using disposable server fixtures. The existing browser verification also passed at this source state: Python 79 passed/1 Windows symlink skip, DOM regression 42/42, rendered Chrome smoke with zero JavaScript exceptions or horizontal overflow.
- This verifies notification display on the emulator with the QA package's test-granted notification permission. Pixel-specific visibility, user-configured notification-channel settings, long-duration scheduling and background execution under real Android battery policies remain pending physical acceptance.

## Latest verification — M7 HTTPS crossfade (2026-12-11)

- Focused test `PlaybackServiceIntegrationTest.configuredCrossfadePreloadsAndHandsOffHttpsStreamedTracks` passed 1/1 on `Pixel_9_Pro_XL` Android 17/API 37 (`emulator-5554`). A test-only HTTPS MockWebServer serves three generated WAVs; the production service's active and standby Media3 players stream shuffled successors, and instrumentation asserts successor fetch before handoff, an observed outgoing volume ramp, continued playback of the same queue successor, and master-volume/repeat/shuffle preservation.
- Full `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed: 32 instrumentation cases, 28 passed, 4 expected wrapper-only skips, no failures/errors; 74 JVM tests passed; the debug APK assembled. `android/scripts/verify_fastapi_android_integration.ps1` passed with temporary server data and account fixtures.
- This verifies HTTPS stream and MediaSession state transitions on the emulator. It does not evaluate audible fade quality or device output, and it does not use the real Tailscale VPN. Physical audio acceptance remains pending.

## Latest verification — M6 offline-only playback queue (2026-12-11)

- Focused test `MainActivityUiTest.offlineEntryShowsOnlyAHashVerifiedSyntheticLocalTrack` passed on the Android 17 `Pixel_9_Pro_XL` AVD. Its isolated cached snapshot contains one SHA-256 verified audio blob and one server-only track. From the signed-out offline entry, the Downloads screen hides the server-only item; selecting the saved track produces a one-item MediaSession queue whose URI is a verified local `file:` URI and reaches `READY`/playing.
- The full Android command `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed: 32 instrumentation cases, 28 passed, 4 expected harness-only skips, no failures/errors; 74 JVM tests passed; the debug APK assembled.
- This test does not turn off emulator connectivity; it proves the offline-only app path cannot queue the remote-only fixture when no server session/configuration is available. The previously reported physical airplane-mode playback remains manual acceptance; Android-server-off real-device behavior is still pending.

## Latest verification — Media3 stream retry after response interruption (2026-12-11)

- On the existing `Pixel_9_Pro_XL` AVD (Android 17/API 37; `emulator-5554`), `:app:connectedQaAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.PlaybackServiceIntegrationTest#productionMediaSessionRecoversStreamAfterOneInterruptedHttpResponse --offline --console=plain` passed 1/1. The reusable instrumentation test serves a generated WAV through a test-only HTTPS MockWebServer, deliberately disconnects the first throttled response body, and verifies that the production `PlaybackService` Media3 player issues a retry with a nonzero HTTP `Range` offset, retains the same media item, resumes playing past 1 second and reports no fatal playback error.
- Full `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed afterward: 31 instrumentation cases, 27 passed, 4 expected wrapper-only skips, no failures/errors; 74 JVM tests passed; the debug APK assembled. `android/scripts/verify_fastapi_android_integration.ps1` also passed using isolated temporary FastAPI data and account fixtures to exercise authenticated real-backend streaming. The physical Pixel was not connected or accessed.
- This verifies recovery from a single interrupted HTTP response through Media3's existing retry path. It does not verify a sustained network/VPN outage, the real Tailscale route, or physical-device recovery; those remain pending.

## Latest verification — M6 periodic offline sync (2026-12-11)

- Android 17 AVD test `ForegroundSyncNotificationIntegrationTest.retryConstraintsReplacementAndCancellationAreObservableWithoutWaitingSixHours` passed on `emulator-5554`. It enqueues the production worker as one-time WorkManager work against a disposable HTTPS server returning HTTP 503 and verifies WorkManager requeues it after the actual request. It then invokes the production periodic scheduler twice and asserts one active unique work chain, `UNMETERED` for Wi-Fi-only and `CONNECTED` otherwise, and cancellation after playlist deselection and sign-out. This avoids waiting for the six-hour interval while exercising the same worker implementation.
- The first diagnostic run showed the worker's direct `ServerApi` construction bypassed the test certificate configuration, so the retry happened before an HTTP request. Both the worker and scheduler now use `ServerApiProvider`; the passing test asserts the MockWebServer received `/api/library`, ensuring it exercised the intended HTTP 503. Worker/scheduler SQLite helpers are closed deterministically, and cancellation exceptions are rethrown instead of converted to retry.
- Full `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` passed afterward: 31 instrumentation cases, 27 passed, 4 expected harness-only skips, no failures/errors; 74 JVM tests passed; the debug APK assembled. `android/scripts/verify_fastapi_android_integration.ps1` also passed. Only the isolated QA package on `emulator-5554` was used; no physical phone or personal data was used.
- Notification-shade rendering is verified in the latest Android SystemUI test above. Real six-hour scheduling over elapsed time and physical-device background constraints remain pending acceptance.

## Latest verification — Android lifecycle, font scale and insets (2026-12-11)

- `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` succeeded on the existing `Pixel_9_Pro_XL` AVD (Android 17/API 37; `emulator-5554`). Instrumentation reported 29 cases, 25 passed, 4 expected harness-only skips, 0 failures/errors; QA JVM tests passed 74/74; debug APK assembled at `android/app/build/outputs/apk/debug/app-debug.apk` (ignored artifact).
- The new UI Automator test changes system font scale to 1.3 and verifies the offline Downloads screen and destination selection survive Activity recreation, Home/Library/Playlists/Downloads remain reachable, and the Account action remains between status and navigation system bars. It then rotates to landscape with Account open and verifies that destination and toolbar remain available. It restores portrait orientation and the original emulator font scale (1.0).
- This test exposed an ANR: the Media3 `MediaController` future listener called blocking `get()` on the main thread while reconnecting during Activity recreation. Resolution now runs on a dedicated background thread, posts attachment to the main thread, and releases stale results after Activity destruction or a newer connection. The focused text-scale test passed after the fix; the full AVD suite also passed.
- After the full suite, `verify_fastapi_android_integration.ps1`, `verify_process_crash_recovery.ps1` and `verify_transfer_process_death.ps1` all exited successfully on the same AVD, using temporary server data, synthetic audio and test accounts. The Python/browser source was unchanged in this Android checkpoint.
- No physical device was connected or accessed. Physical lock-screen reliability, audible audio quality and owner visual acceptance remain pending.

## Latest verification — Browser queue drag-and-drop (2026-12-11)

- `node --test tests/test_ui_shell.js` passed 42/42. The added reusable queue-move policy preserves duplicate occurrences and rejects movement of the active or played portion and invalid indexes.
- `node tests/browser_smoke.cjs` passed against Chrome with 12 generated tracks on an isolated local server. During HTML audio playback, the smoke dispatched a drag-and-drop event sequence from the second upcoming item onto the next item and verified the active entry stayed fixed and only those two upcoming entries swapped. The same run exercised streamed and natural track transitions, storage administration/account isolation, zero JavaScript exceptions and no desktop/mobile horizontal overflow.
- `MODE=local .venv\Scripts\python.exe -m unittest discover -s tests -q` passed 79 tests with 1 environment-related Windows symlink-fixture skip. `git diff --check` and JavaScript syntax checks passed.
- This checkpoint does not change Android playback or the server storage implementation. The physical Pixel remains untouched; Android hardware acceptance remains pending.

## Prior verification — Android playlist preview and storage management (2026-12-11)

- Android QA on the existing `Pixel_9_Pro_XL` AVD (Android 17/API 37; `emulator-5554`): `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` succeeded with 28 instrumentation cases, 24 passed, 4 expected harness-only skips, 0 failures/errors; Android JVM 74/74; debug APK assembled at `android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- The dedicated isolated FastAPI-to-Android HTTPS harness passed 2/2. It streams synthetic audio while the actual app task is backgrounded, verifies native playlist preview/restore through the UI, checks the Statistics screen, and uses temporary accounts, media and database only. The focused service test also passes preview switching and restoration of a previously paused queue.
- The approved storage-management addition is already implemented on this branch. Current regressions independently passed: Python 79 tests with 1 Windows symlink-fixture skip, browser DOM 41/41, and rendered Chrome workflow for administrator global/account limits plus regular-user isolation. Storage migration leaves historical contributor attribution unknown when evidence is unavailable, while those bytes remain counted globally.
- The physical Pixel was not accessed or updated. Device-specific audio, lock-screen and visual acceptance remains pending in the consolidated checklist below.

## Earlier checkpoint — Android Statistics visualization (2026-12-11)

- Android API changes aggregate sessions, starts, meaningful plays and skips per daily/monthly trend bucket alongside listened time. The native Statistics screen displays a compact vertical bar per calendar bucket for the selected metric, zero-fills missing dates/months, and uses accessible descriptions containing each bucket and its exact metric value. Sub-minute listening is displayed in seconds.
- QA JVM tests: `:app:testQaUnitTest` passed 74/74. Added assertions cover small listening values, normalized bar heights, and 30-day/12-month bucket sequence boundaries.
- Dedicated Android HTTPS integration: `android/scripts/verify_fastapi_android_integration.ps1` passed with a disposable FastAPI account, temporary SQLite/media roots, and one synthetic five-second listening event. UI Automator authenticated, browsed the fixture, opened Account → Listening statistics, and verified the chart title and accessible `5 sec` bucket. This is emulator/UI integration evidence; the app was not rendered on a physical Pixel.
- Full Android run on `Pixel_9_Pro_XL` AVD (Android 17/API 37; serial `emulator-5554`): `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --rerun-tasks --console=plain` succeeded; 27 instrumentation cases, 23 passed, 0 failures, 4 wrapper-only skips; JVM 74/74; debug APK assembled at `android/app/build/outputs/apk/debug/app-debug.apk` (ignored). The skipped harness cases are run by dedicated wrappers, including the FastAPI integration above.
- Cross-platform regression at that Android checkpoint: `MODE=local python -m unittest discover -s tests -q` — 79 passed, 1 Windows symlink-fixture skip; browser DOM — 41/41 at that revision; `node tests/browser_smoke.cjs` passed with synthetic music, streamed/natural transitions, storage-limit/role isolation, zero browser exceptions and no desktop/mobile overflow. `git diff --check` passes.
- No real library, personal database, physical phone, or physical audio output was used. M4–M9 and overall M9 visual/product acceptance remain open; physical visual and audio acceptance are pending.

## Latest verification — Android playback resilience (2026-12-11)

- Device: existing `Pixel_9_Pro_XL` AVD, Android 17 / API 37, serial `emulator-5554`; the physical Pixel was not accessed or updated.
- From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --rerun-tasks --console=plain` — build successful; 27 instrumentation cases, 23 passed, 0 failed and 4 wrapper-only skips; QA JVM tests 74/74; debug APK assembled at `android/app/build/outputs/apk/debug/app-debug.apk` (ignored artifact). The skips are the two FastAPI integration methods and two transfer process-death stages; their dedicated wrappers remain the verification route.
- The suite exposed a real crossfade resilience gap: the outgoing Media3 player can briefly enter `BUFFERING` while `playWhenReady` remains true. `PlaybackService` now holds the fade and pauses the incoming player during that interval, resumes from the active player's position, and still cancels on explicit pause/seek. `CrossfadePolicy` JVM coverage verifies advance/hold/cancel decisions. The full AVD run passed the crossfade overlap/handoff case; Logcat recorded completion on the shuffled next track.
- `localPlaylistTransitionEmitsContiguousDecodedPcm` now focuses on decoded samples: it verifies both generated tracks, the transition near the two-second boundary and no silent PCM windows. It no longer treats a transient emulator output rebuffer as a decoder gap. The separate production MediaSession transition integration case still checks post-start buffering behavior.
- The shared Android test setup now wakes and dismisses only a swipe-only keyguard; credential-protected screens are skipped without entering credentials. UI Automator allows up to 30 seconds for the initial sign-in activity to appear. The full suite passed all 3 MainActivity UI tests, including the offline shell navigation flow; that navigation test was rerun by itself after its startup wait was strengthened and passed. QA JVM tests remained 74/74.
- The dedicated `pwsh` FastAPI harness passed 2/2 after the shared keyguard recovery change, covering native UI sign-in/library browsing plus disposable-account device registration, authenticated library access and streamed PCM over test HTTPS, playlist offline sync, idempotent event upload, revocation and logout. `verify_process_crash_recovery.ps1` verifies offline SQLite/blob recovery after stopping the QA app process; `verify_transfer_process_death.ps1` verifies authenticated HTTPS range resume, exact bytes/hash and promotion after stopping the QA app process; both passed at their latest recorded checkpoints.
- `PlaybackServiceIntegrationTest.enabledLoudnessNormalizationBalancesQuietAndLoudDecodedTracks` decoded synthetic 0.04- and 0.20-amplitude WAV tracks through the production renderer factory and confirmed the steady-state RMS ratio is within 0.70–1.30. The UI Automator test verifies the normalization control persists. The policy JVM test checks safe gain bounds. Captured PCM is before Android's output device and does not establish audible or subjective quality.
- `PlaybackServiceIntegrationTest.equalizerChangesConfiguredToneInDecodedPcm` applies the configured +12 dB 60 Hz peaking filter through the production Media3 renderer before a recording processor; the captured bass-tone RMS is more than 2.5× the 1 kHz mid-tone RMS. JVM tests verify PCM16 filtering, stereo float channel alignment, unaffected adjacent bands and settings bounds. This confirms decoded-sample processing only; it is not an acoustic-output measurement.
- The same full AVD suite exercises MediaSession playback transitions, notification controls and swipe-keyguard controls. Crossfade overlap, shuffle/repeat preservation and pre-output PCM continuity remain as recorded below. Device output, subjective audio quality, VPN/Tailscale routing, physical lock-screen behavior and final visual/product acceptance remain pending.
- Cross-platform regression: `MODE=local python -m unittest discover -s tests -q` — 79 passed, 1 environment-related Windows symlink skip; `node --test tests/test_ui_shell.js` — 41/41; `node tests/browser_smoke.cjs` passed with 12 generated tracks, streamed/natural transitions, storage limit/role isolation, zero JS exceptions and no desktop/mobile overflow. `git diff --check` passes.

## Prior verification — Android crossfade checkpoint (2026-12-11)

- Device: existing `Pixel_9_Pro_XL` AVD, Android 17 / API 37, serial `emulator-5554`; no physical device was connected or targeted.
- From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest :app:testQaUnitTest --offline --rerun-tasks` — QA app and instrumentation APKs compiled; 72 JVM tests passed.
- From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:connectedQaAndroidTest --offline --rerun-tasks` — 24 instrumentation cases, 0 failures, 0 errors and 3 conditional skips. The skips are the FastAPI wrapper-only test and two authenticated process-death wrapper phases; dedicated harnesses run those checks separately.
- `PlaybackServiceIntegrationTest.configuredCrossfadeOverlapsTracksAndTransfersTheMediaSessionAtFullVolume` played generated 8-second 440 Hz, 660 Hz and 550 Hz WAVs through the production MediaSession service with shuffle and repeat-all enabled. The latest service log records a 1,948 ms crossfade and completion at 1,796 ms into the selected next item. Assertions verified reduced outgoing player volume during the fade, continued READY/playing state, correct shuffled next item, preserved shuffle/repeat modes and restoration of saved master volume after handoff. The offline-shell UI Automator test also sets the Crossfade duration through the accessible progress action, checks the visible label and persisted 2-second value, then restores the prior setting. These tests measure app and Media3 player state/volume, not acoustic output.
- The same run passed notification shade and swipe-lock-screen media controls, the existing Android UI journey, storage summary and offline transfer cases. Three skips remain as described above; the dedicated FastAPI and process-death wrappers remain the verification route for those cases.
- `android/app/build/outputs/apk/qa/app-qa.apk` and the instrumentation APK are generated ignored artifacts. Physical audio quality and equalizer output remain unverified/incomplete.

## Approved storage-management regression (2026-12-11)

- Backend: `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 79 passed, 1 environment-related Windows symlink skip. The 7 storage tests and migration test cover first-contributor attribution, cross-account exact deduplication, playlist membership without extra charge, account/global/unlimited enforcement, lower limits, persistence through a fresh process, configured folders, concurrent same/different imports, failed commit cleanup, no-disk-space rejection and stale reservation/staging recovery.
- Browser DOM: `node --test tests/test_ui_shell.js` — 41/41 passed. Rendered Chrome: `node tests/browser_smoke.cjs` passed using synthetic music and temporary accounts; it saved and rendered a 128 GiB global limit and 64 GiB account limit, verified administrators see the control and a regular account sees only its own storage, and reported zero browser exceptions or mobile/desktop overflow.
- Android: the full `Pixel_9_Pro_XL` AVD run above also passed account-only storage presentation and authenticated storage summary integration cases. No live database, music library or physical phone was used.

## Latest verification — Android emulator instrumentation baseline (2026-12-10)

- Device: existing `Pixel_9_Pro_XL` AVD, Android 17 / API 37, serial `emulator-5554`. Commands are pinned to this emulator; the owner's physical phone was not targeted.
- Command from `android/`: `$env:JAVA_HOME='F:\android_studio\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` — build successful; instrumentation has 16 passed, 3 intentional wrapper-only skips and 0 failures; QA JVM tests are 66/66. The skips are the FastAPI server harness and both phases of the dedicated process-death harness, each run separately by its wrapper.
- Reusable checks: fresh-install sign-in guidance and offline empty state; offline-shell navigation over a synthetic downloaded track through Home, Library, Playlists and Downloads; hash-verified local Media3 playback; explicit Next outside the Activity and natural transition; SystemUI notification-shade and swipe-keyguard controls; isolated `OfflineStore` SQLite reopen, account isolation and crash recovery; local-HTTPS session/device revocation; mid-response HTTPS interruption and authenticated Range resume; gated sync-versus-deselect serialization and orphan-blob cleanup; shared content-addressed playback files referenced by multiple playlists until the final reference is removed; and process-death recovery in a new instrumentation invocation.
- Latest combined Android verification: broad instrumentation is 16 passed/3 wrapper-only skips; QA JVM tests are 66/66; the debug APK built successfully at `android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- True process-death reproduction: from the repo root, `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_process_crash_recovery.ps1`. The harness pins ADB to `emulator-5554`, prepares only `.qa` synthetic data, completes the first instrumentation invocation, force-stops `.qa`, asserts no target PID remains, then starts a separate instrumentation invocation that verifies a new PID, SQLite references and blob cleanup. It changes no global PowerShell policy and does not target the physical Pixel.
- Authenticated transfer recovery after process death: `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_transfer_process_death.ps1` passed both phases. The first phase saves an interrupted HTTPS response and encrypted cookie; the wrapper force-stops the isolated `.qa` process; the second phase verifies a new process, resumes through `OfflineStore`, authenticates the Range request, verifies exact bytes/SHA-256, promotes the `.part` file and persists its SQLite reference.
- Real backend integration: from the repo root, `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1` — passed 1/1. This starts the repository's FastAPI app on host loopback with disposable temporary database/media roots and a generated certificate for the emulator host bridge. Only the Android test trusts that exact temporary certificate. The test creates a random disposable account and synthetic WAV fixture, then verifies login/device registration, authenticated library access and streaming through the production MediaSession/Media3 service before download, playlist offline synchronization with exact size/hash, idempotent listening-event synchronization, revocation and logout. The wrapper cleans up the server and temporary roots.
- `qa` is an isolated build type with application ID suffix `.qa`; setup clears only this test package's preferences, database and fixture directories. The regular app installation and its saved sessions/library are not reset.
- The keyguard test uses the AVD's uncredentialed swipe lock and restores its previous enabled/disabled setting; it skips a credential-protected device rather than attempting an unlock. Synthetic MockWebServer cases use local test certificates; the dedicated FastAPI harness separately exercises the real backend over the emulator bridge. Media3 streaming through the VPN route, playback-position recovery after network interruption, real audio output and physical-device behavior remain open. The cleartext URL policy remains covered by the JVM `ServerEndpointPolicyTest`.

## Latest verification — M9 account-scoped Android Home shortcuts (2026-12-10)

- Backend contract: `MODE=local; .venv\\Scripts\\python.exe -m unittest discover -s tests -p test_smart_playlists_and_tags.py -q` — 13 tests passed. Coverage verifies default and saved shortcuts, preservation when a website client saves only sections/rules, valid account-owned manual/smart playlist references, removal of deleted playlist shortcuts, and rejection of unknown, duplicate, excessive or another user's playlist IDs.
- Android: latest `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful, 66 tests, 0 failures/errors/skips. Home policy tests cover account-available IDs, stable normalization, limits and distinct track-list/featured grouping. Visual rendering and the authenticated Android/server round trip remain pending; no emulator image is available and the Pixel was not accessed.
- Full isolated backend suite: 71 passed, 1 environment-related Windows symlink skip. `python -m py_compile main.py database.py config.py security.py` passed.
- Browser: `node --test tests/test_ui_shell.js` — 41/41 passed; `node tests/browser_smoke.cjs` passed against temporary server data and synthetic audio, with streamed/natural transitions, manual builder operations, 0 JS exceptions and no desktop/mobile overflow.
- Android: 66 JVM tests, 0 failures, 0 errors, 0 skips; `:app:assembleDebug` succeeded. APK is at `android/app/build/outputs/apk/debug/app-debug.apk` and ignored. `git diff --check` passed.

## Latest verification — M8 cancellable browser file uploads (2026-12-10)

- `node --test tests/test_ui_shell.js` — 41/41 passed. Added a synthetic XHR regression for upload percentage, cancel availability during transfer, cancel removal at server processing, and abort feedback that tells the user to refresh before retrying. The simulated abort verifies browser behavior only; it does not assert server rollback. Configured server-folder scans are not cancellable.
- `node tests/browser_smoke.cjs` passed against a temporary isolated server, account and generated audio. It exercised streamed/natural transitions, nested smart rules, manual builder search/add/reorder/remove, Statistics, account isolation and compact layout; 0 JS exceptions and 0 horizontal overflow. The builder check now waits for loading to finish before closing, removing an asynchronous smoke-test race. This smoke does not exercise upload cancellation; that path is covered by the synthetic XHR test. `node --check tests/browser_smoke.cjs` and `git diff --check` pass. No live library was used.

## Latest verification — M6 crash recovery and playlist-sync serialization (2026-12-10)

- Android: `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; JUnit XML reports 61 tests, 0 failures, 0 errors, 0 skips. Four new JVM cases verify orphan-final-blob selection while keeping `.part` resume files, same-account sync/selection exclusion, independent account sync, and blank-account rejection. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- Backend: `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -q` — 69 passed; 1 environment-related Windows symlink skip.
- Browser: `node --test tests/test_ui_shell.js` — 40/40 passed. `node tests/browser_smoke.cjs` passed against isolated generated music and temporary accounts; streamed and natural transitions reached ready, there were 0 browser exceptions, and desktop/mobile horizontal overflow was 0.
- `git diff --check` passed. No live library or phone was used. The Android changes compile and their pure synchronization/recovery policies are JVM-tested; SQLite transaction/process-crash integration, actual overlapping playlist transfers and physical-device behavior remain pending. The existing environment has no emulator image.

## Latest verification — M6 background offline-sync progress (2026-12-10)

- Android: `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passed with all 41 Gradle tasks executed. JUnit XML reports 35 JVM tests, 0 failures and 0 skips. New pure Kotlin tests cover notification percentage calculation, overflow-safe clamping, unknown transfer sizes, notification update throttling, account-key isolation and failure classification.
- The worker updates its foreground notification from the existing transfer-byte callback, throttled to percentage or track changes. Background playlist/listening-event failures persist in an account-scoped flag and the app surfaces a generic warning on the next reconnect/offline-library open; a later successful sync clears the flag. Compilation verifies Android notification wiring and pure policy decisions are JVM-tested. Notification rendering, SharedPreferences behavior and WorkManager callback lifecycle still need emulator/device observation. No Pixel was accessed.
- The debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` and is ignored by Git.

## Latest verification — M8 collection scope and columns (2026-12-10)

- Backend: full isolated suite passed 68 tests with one Windows symlink fixture skipped. A shared-library account sees the accessible collection and its source IDs; a private account sees neither.
- Browser: DOM regression suite passed 37/37. Chrome CDP smoke verified collection filtering, per-account column controls and reset, filename conflict skip/keep, personal tags, Statistics and role-gated Settings. Desktop/compact layouts had no horizontal overflow; zero browser exceptions.
- `python -m py_compile main.py database.py config.py security.py` and `git diff --check` passed. No Android source or physical phone was touched.
- Import destination selection and human visual/physical acceptance remain pending.

## Latest verification — M8 named destinations and deduplicated references (2026-12-10)

- Backend: full isolated suite passed 68 tests with one Windows symlink fixture skipped. API tests verify owner-only private collection writes, case-insensitive collection-name uniqueness, collection membership survival after other account writes, and linking an existing track into another destination without creating another media file.
- Browser: 37/37 DOM regression tests pass. Chrome CDP smoke created a secondary collection, selected it as the import destination, linked a duplicate synthetic WAV, verified the secondary scope has one reference while the original collection retains all 12 and the catalog still has 12 tracks, then verified scope filtering, column reset, conflict keep/skip, tags, Statistics and role-gated Settings. No JS exceptions or horizontal overflow.
- `python -m py_compile main.py database.py config.py security.py`, `node --check tests/browser_smoke.cjs` and `git diff --check` passed. No Android source or physical device was changed.
- User-visible progress is non-blocking, but import cancellation and precise per-file progress remain unimplemented; human visual/physical acceptance remains pending.

## Latest verification — M9 account-scoped density (2026-12-10)

- Browser DOM regression suite passed 37/37. Chrome smoke changed density to compact, observed the `data-density` layout state and confirmed the local preference key includes the signed-in user ID. Desktop and compact viewport overflow checks remained at zero; no browser exceptions.
- `python -m py_compile main.py database.py config.py security.py`, `node --check tests/browser_smoke.cjs` and `git diff --check` passed. No backend, Android or physical-device behavior changed.

## Latest verification — M8 filename conflict choice (2026-12-10)

- Backend: the full suite passed 68 tests with one Windows symlink fixture skipped. Tests use isolated temporary data and synthetic WAV files; they cover schema v7-to-v8 migration, per-user original filenames, retaining or skipping different-content name conflicts, exact duplicate deduplication, and configured-folder imports.
- Browser: `node --test tests/test_ui_shell.js` passed 36/36. `node tests/browser_smoke.cjs` passed in Chrome; canceling the conflict prompt left the library unchanged, choosing keep imported the additional distinct track, and the existing tag, Statistics and Settings flows remained successful. Desktop and compact viewport checks found no horizontal overflow and no JavaScript exceptions.
- `python -m py_compile main.py database.py config.py security.py` and `git diff --check` passed. Android source was unchanged; no phone was accessed or updated.
- This checkpoint does not complete M8. Remaining work includes the other approved organization workflows and pending human visual/physical acceptance recorded below.

## Latest verification — Android M6 transfer integration (2026-12-10)

- Android: `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` passed; all 41 Gradle tasks executed, 30 JVM tests passed, with 0 failures and 0 skips. The latest debug APK is `android/app/build/outputs/apk/debug/app-debug.apk` (ignored build output; do not commit). This is a host JVM/build result, not a phone install or instrumentation run.
- Backend: `.venv\Scripts\python.exe -m unittest discover -s tests -v` passed 67 tests with one skip because this Windows environment cannot create the symlink fixture. An additional deterministic regression simulates a resolved media target outside the managed root and verifies the request is rejected. All test data roots were isolated under a fresh temporary directory.
- Browser: `node --test tests/test_ui_shell.js` passed 36/36; `node tests/browser_smoke.cjs` passed in Chrome using 12 generated tracks, one synthetic listening event and separate temporary administrator and regular-user sessions. It exercised Home, Library personal-tag assignment/normalization/search/isolation, smart pin/conversion, populated Statistics daily/monthly charts and metric changes, empty history and no history leakage for the second account, administrator and regular-user Settings visibility, and Appearance controls. Desktop and compact viewport had no horizontal overflow; zero browser exceptions.
- `python -m py_compile main.py database.py config.py security.py` and `git diff --check` passed. No physical device was connected or modified.

## Latest verification — smart playlist follow-up (2026-12-10)

- Isolated baseline before the change: full Python suite passed 65 tests with one Windows symlink fixture skipped; `node --test tests/test_ui_shell.js` passed 35 DOM-stub tests.
- After the change: full isolated Python suite passed 66 tests with the same Windows symlink fixture skipped; browser DOM-stub suite passed 36/36, including smart pinning, named conversion and updated-time order; Python `py_compile` and `git diff --check` passed. Offline Gradle `:app:assembleDebug :app:testDebugUnitTest --rerun-tasks` executed all 41 tasks successfully; JUnit XML reports 28 passed, 0 failures, 0 skipped.
- A focused synthetic import regression also confirms that two different WAVs with the same submitted filename are both retained under distinct managed names with exact bytes; byte-identical uploads remain deduplicated. `test_accounts_and_access.py` passes 11/11 after this addition.
- Added and ran `node tests/browser_smoke.cjs` using installed headless Chrome, Node's built-in WebSocket/CDP client, and a fresh isolated FastAPI data root. The test created a temporary account, imported 12 generated WAV fixtures, and verified Home renders 8 recent additions, Library renders 12 rows, manual/smart playlist overview renders, clicking the smart pin control adds its navigation shortcut, named conversion opens the builder with all 12 tracks, 1366×768 desktop and 390×844 mobile layouts have no horizontal overflow, and the browser reports no JavaScript exceptions. It closes the temporary browser/server and removes only its generated temp folder. This is rendered-browser smoke coverage, not human visual or audio quality review.
- Pixel acceptance remains pending; the Pixel was not accessed or updated.

## Prior recorded M4–M9 verification — 2026-12-10

- Backend: 56 unittests pass with `MODE=local` and isolated temporary data, media, backup and temp roots; one Windows symlink fixture is skipped because creating it is denied. Includes v6 migration, normalized smart-playlist and Home-preference persistence, per-user tags, smart rules, mobile event-driven Home activity, listening aggregates and monthly history, bulk tag editing, local playlist editing, broader byte-range responses, simultaneous authorized account streams, and builder filters for all 12 approved rule properties.
- Static checks: Python `py_compile`, the reusable browser-template ID/reference test, `node --check` on the actual inline browser script and `git diff --check` pass.
- Android: Gradle wrapper `:app:assembleDebug` and `:app:testDebugUnitTest` pass using Android Studio's bundled JDK and existing Gradle cache; 28 JVM tests cover HTTPS endpoint/same-origin artwork policy, configurable intelligent-shuffle behavior, played/skipped event payloads, offline blob integrity, same-hash transfer/deletion locking, stale offline manifest detection, full Content-Range validation, safe restart on ignored ranges, bounded response writes, fsynced partial files after interrupted reads, and removed-playlist-track selection. Playlist reconciliation now prunes removed membership before remaining downloads, so a failed transfer does not defer those removals; SQLite/instrumentation recovery tests are still pending. No emulator image or instrumentation test dependencies are installed. No physical device was targeted.
- Browser interaction: Playwright/Selenium are not installed. Desktop UI automation against an isolated temporary server passed the nested smart-playlist create/reopen/edit/save flow (POST 201, PATCH 200); broader UI and visual acceptance remain pending. A reusable static test also verifies unique DOM IDs and literal selector references.
- M8 UI offers a recursive AND/OR rule-group editor with conditions, exclusions, sort, limit, saved smart playlists, playback and conversion to a manual playlist. Personal tags now support bulk add, remove and replace for up to 5,000 selected tracks with server-side authorization and validation. The side-by-side manual playlist builder has text search and an advanced shared-rule-engine filter covering title, artist, album, genre, tags, duration, dates, play/skip counts, favorites and playlist membership; it offers playlist names in a picker, plus multi-select, preview, remove/reorder controls and duration totals. API behavior for all 12 properties and builder action/filter wiring are checked; browser interaction and visual checks for the builder remain pending.
- M7 has Android settings for same-artist spacing, favorite weighting, less-played discovery and skip down-ranking, with seeded JVM coverage. Crossfade, gapless behavior, equalizer, normalization and audio-output behavior remain unimplemented/unverified. M9 statistics and Home collection sections are partial; further visual refinement remains open.
- Home section choices and editable per-section rule presets persist through authenticated, account-scoped preferences. Home collections evaluate through the shared rule engine; tests cover default rules, custom rule persistence/evaluation, invalid-rule rejection and account isolation. Android played events contribute per-user play counts and recency to the same rule rows; a synthetic integration test verifies a phone event appears in the recent/frequent collections. Listening stats include a 30-day daily trend and 12-month monthly totals; API coverage checks current/prior-month aggregation and user isolation. Top-song and top-artist rows include both track starts and event-derived meaningful-play/listening-duration totals, with account-isolation coverage. Browser interaction and visual layout checks remain pending.
- Browser-template wiring, Python compilation, inline-script `node --check`, and `git diff --check` all pass for the latest builder and monthly-history changes. Browser automation libraries (Playwright/Selenium) are not installed; no physical device was targeted.
- M4 security/range regression: verified parent-path media references and a resolved target outside the managed root are rejected; suffix and clamped ranges return correct bytes; malformed/unsatisfiable ranges return 416 with `Content-Range`; two shared-library accounts can receive separate concurrent ranges. The actual symlink escape fixture remains skipped here because Windows disallows creating symlinks; external mobile-network and Media3 interrupted-stream recovery remain pending.
- M6 source hardening: offline blob cleanup now occurs after reference-removal transactions commit and is serialized with transfers by content hash. A refreshed server manifest prunes offline references whose content hash/size changed or is no longer authorized. Resume handling validates the full byte range and limits file writes to its declared length; range-policy and file-writer tests cover server range errors, ignored ranges, partial append, overflow rejection and preserving a synced prefix after an interrupted read. A new loopback integration test exercises the production OkHttp transfer seam: truncated fixed-length response, durable partial prefix, resumed Range request and exact final bytes; a second test confirms a server that ignores Range is handled by restarting. Android SQLite/filesystem integration, process-crash recovery, authenticated FastAPI-to-OkHttp integration and playlist-overlap reconciliation remain unverified because no instrumentation dependencies or emulator image are available.

## Existing evidence and physical acceptance state

- M0–M3 are marked complete in `STATUS.md`. The original 122 audio hashes and legacy JSON preservation were last verified at M3.
- Tailscale Serve private HTTPS health and authentication protection were verified. The Pixel authenticated and requested authorized audio. Mobile-data access, seeking/range and interrupted-stream recovery remain open.
- The user confirmed Android titles, individual downloads, airplane-mode playback while the server remained on, audio continuing while locked and Next while the app was backgrounded.
- Logcat recorded app-controller Next transitions to Media3 READY, not SystemUI commands. Lock-screen media controls remain absent; do not assume an OS defect or treat app-controller traces as lock-screen validation.
- Offline listening-event replay was observed. Retry/reconciliation and integrity coverage remain to be automated.
- Android now queues both streamed and downloaded listening events through a stable-ID outbox. Payload mapping is JVM-tested; local SQLite migration, server-offline replay and real streaming-event aggregation remain pending instrumentation/integration checks.
- Offline blob verification now checks expected SHA-256 and size on local-file resolution, with a small cache keyed by file timestamp/size/hash. JVM tests detect same-size corruption and reject wrong hashes/sizes; transfer interruption/resume and account-reference behavior still need integration coverage.
- The signed-in server account has an empty playlist, so physical playlist synchronization cannot currently be accepted against a real playlist.
- Mutagen installation was blocked by DNS in an earlier environment; embedded artwork/tag verification remains open.

## M4–M6 verification

| ID | Area | Automated evidence expected |
| --- | --- | --- |
| V01 | Reproducible Android build | Complete pinned Gradle wrapper; `assembleDebug` and JVM unit tests; record SDK/JDK setup. Do not commit build outputs. |
| V02 | HTTP authorization and range | Isolated server, two test users and synthetic files; test unauthorized access, private/shared scope, 206 and invalid ranges, session revocation and simultaneous requests. |
| V03 | Stream recovery | **Verified for one transient interruption:** Android 17 AVD production Media3 test truncates a throttled HTTPS response, then asserts retry at a nonzero Range offset, continued playback of the same item and no fatal error. Host JVM and Android download tests also cover saved prefixes, authenticated Range and exact completed file. Sustained outage/reconnect and actual VPN-route behavior remain pending. |
| V04 | Android API/session | Parser null/title fallback, HTTPS origin restrictions, cookie refresh/revocation and request errors without production credentials. |
| V05 | Media3 queue | Generated short tracks and authenticated test streams: local/remote transitions, next/previous, completion and offline-only queue; assert media ID/READY and no permanent-download side effect. |
| V06 | System media controls | Inspect MediaSession commands, playback state, available actions, service lifecycle and notification using instrumentation/ADB. Distinguish test controller from SystemUI. |
| V07 | Offline transfer integrity | **Partially verified:** JVM tests cover hash corruption/rejection, bounded Range resume and serialized same-hash operations; Android TLS tests verify truncated transfer recovery, authenticated Range resume and exact final content; gated emulator tests verify sync-versus-deselect serialization and shared-blob references; SQLite tests verify accounting; two-phase ADB harnesses verify orphan cleanup and an authenticated partial transfer resumed after an actual QA app process stop. Physical server-off and airplane-mode acceptance remains pending. |
| V08 | Sync reconciliation | Seed multiple playlists in an isolated test account; membership changes, selection removal, access revocation and account switch; assert correct reference accounting and isolation. |
| V09 | Offline playback/events | **AVD playback verified; physical acceptance pending:** the isolated Android UI test seeds one verified local track plus one server-only track, enables Android airplane mode and confirms the offline Downloads view hides the remote-only item while Media3 plays only the verified local `file:` URI. The test restores airplane mode afterward. Android/server tests verify stable-ID acknowledgment and rejected-event retry; the FastAPI journey verifies event idempotency. Physical server-off and airplane-mode acceptance remains pending. |
| V10 | Periodic refresh | **AVD integration verified:** production worker one-time invocation receives a synthetic HTTP 503 and is requeued; real periodic scheduler is checked for Wi-Fi-only/unmetered and connected constraints, unique repeated refresh and cancellation on deselection/sign-out without waiting six hours. Notification rendering and long-duration physical behavior remain pending. |
| V11 | Browser regression | Automate setup/sign-in on temporary data, import, playlists, playback controls and independent browser/device state. |

Use host JVM tests for pure Android decisions and instrumentation for SQLite/Keystore/Media3/WorkManager. Add missing tests before moving production code. Compilation alone does not verify behavior.

## M7–M9 verification

| ID | Area | Automated evidence expected |
| --- | --- | --- |
| V12 | M7 playback | Queue-transition/gapless behavior, crossfade timing, normalization output and shuffle rules using generated fixtures; compare signal/output behavior, not compilation alone. Smart-shuffle uniqueness, artist spacing/fallback, favorite/discovery weighting and skip down-ranking currently pass JVM tests. |
| V13 | M8 organization | Rule-engine tests for AND/OR groups, inclusion/exclusion, ordering/limits, circular dependencies, smart-playlist refresh and playlist edits. Browser checks should cover tag assignment/filtering and create/edit/play/convert flows. |
| V14 | M9 statistics/Home | Synthetic listening histories for play/skip thresholds and trends; per-user isolation; configurable Home section/rule persistence and browser regression. |
| V15 | Metadata/artwork regression | **Automated coverage added:** generated ID3-tagged audio and image fixtures verify embedded metadata, artwork storage/authorization, supported image signatures, invalid cover rejection and WAV fallback while Mutagen is installed. Full metadata suite passes 4/4; remaining format-specific human review is not required for this regression. |
| V16 | Android redesigned shell | JVM tests for shared display helpers; compile and inspect generated layouts; use the installed `Pixel_9_Pro_XL` AVD to automate destination navigation, sign-in/error/loading/empty states, text scaling, insets, TalkBack labels, persistent playback dock, and offline verification. Font scale 1.3, offline destination restoration, Home/Library/Playlists/Downloads navigation, landscape rotation with Account retained, and toolbar system-bar insets are now AVD-verified. Larger-screen, broader TalkBack, visual and physical-device audio acceptance remain pending. |

## Reproducible commands

Backend from repository root (Windows):

```powershell
$env:MODE = "local"  # .env may select remote mode; tests use local HTTP clients.
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe -m py_compile main.py database.py config.py security.py
node --test tests/test_ui_shell.js
node tests/browser_smoke.cjs
git diff --check
```

`tests/browser_smoke.cjs` requires Node.js 22+, the repository `.venv` (or `PYTHON`), and Chrome/Edge (or `CHROME_PATH`). It uses temporary accounts, audio, browser profile and database; it never signs into the owner's normal browser profile.

For new test runners, set isolated `DATA_ROOT`, `MEDIA_ROOT`, `BACKUP_ROOT` and `TEMP_ROOT` before importing the application. Keep `MODE=local` for the HTTP test clients. Inspect fixtures; never point them at live downloads. Extract the actual inline JavaScript from `templates/library.html` for syntax checking until it is modularized.

Android from `android/` with Android Studio's JDK and SDK installed:

```powershell
.\gradlew.bat :app:assembleDebug :app:testQaUnitTest
$env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:connectedQaAndroidTest
adb -s emulator-5554 shell dumpsys media_session
adb -s emulator-5554 logcat -d -s PersonalMusicPlayback
```

The repository now includes Gradle wrapper scripts/JAR and JVM test sources. The current Android SDK/JDK configuration is machine-local and must stay out of version control.

## Consolidated physical-device acceptance

Routine QA is automated on `Pixel_9_Pro_XL`; do not ask for repeated spot checks. The owner previously confirmed Tailscale sign-in/library access, individual downloads, airplane-mode playback with the PC server still running, audio continuing when locked, and Next while the app is backgrounded. Repeat those only if a regression appears.

Pending for the Pixel:

- **Lock screen and notifications:** confirm the media card and controls remain visible after locking, then test Play/Pause, Next and Previous on both a downloaded track and a streamed track while Tailscale/server access is available. The unlocked notification shade has shown a media card; lock-screen controls remain intermittent on the Pixel.
- **Server-off offline use:** turn off the PC music server (leave the phone/network otherwise unchanged) and play a downloaded track. Airplane-mode playback was previously confirmed while the PC server remained on.
- **Playlist workflow:** with a populated playlist, preview a song and stop it, confirm the previous queue resumes, then edit/reorder and enable offline sync. Retry playback with the PC server off; include an overlapping track if available. If no physical playlist exists, leave this item pending rather than manufacturing user data.
- **Audio output:** listen to representative tracks with equalizer, normalization and crossfade individually enabled/disabled; confirm settings persist after app restart and that volume remains usable. Check Bluetooth transport only if those headphones/car controls are part of normal use.
- **Visual acceptance:** review Home shortcuts/sections, Library modes and filters, playlist builder/preview, Statistics charts and Account storage summary at normal and larger font sizes. Check tap targets and scrolling on the Pixel; browser and emulator layouts are already automated.
- **Remote route, if still needed:** from a non-home Wi-Fi/mobile network, verify Tailscale reconnect, HTTPS streaming and seeking. Ordinary tailnet sign-in/library access is already confirmed; only the outside-network route is still open.

Never toggle the owner's network, wipe their app data or interrupt a live music session during unattended work.

## Progress/gate rules

Record status as not run/pass/fail/blocked with revision, command or device observation, and concise evidence. A physical-only check can remain pending while independent work proceeds under the owner's explicit temporary exception. Actual implementation failures, security defects and data-integrity problems block dependent work. Do not falsely mark an unverified feature complete.

## 2026-12-10 — Android interrupted HTTPS transfer recovery

| Area | Result | Evidence |
| --- | --- | --- |
| Android transfer and shared references | Pass | `:app:connectedQaAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.ServerApiIntegrationTest'` on `emulator-5554` — 4/4 tests passed. A TLS MockWebServer disconnects during a synthetic audio response; the test verifies exact-prefix authenticated `Range` resume, reassembled bytes and SHA-256. Gated deselection waits for sync and removes its orphan; two playlists make one audio request and keep the shared blob until the final reference is removed. |
| Android regression | Pass | `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug` — 15 instrumentation tests passed and 1 wrapper-only FastAPI test skipped; JVM suite 66/66; debug APK assembled. The separate FastAPI integration passed 1/1 via `android/scripts/verify_fastapi_android_integration.ps1`. |
| Backend/browser regression | Pass | Python backend: 71 passed, 1 Windows symlink-environment skip. Browser DOM tests: 41/41. Rendered Chrome smoke passed; Statistics selects its play-count metric before asserting the seeded event so the assertion does not depend on transient listening-time ranking updates. Streamed playback transitions pass; 0 JS exceptions and no desktop/mobile overflow. |
| Data and device scope | Pass | Synthetic 64 KiB fixture and isolated `.qa` package cache only. No live library or physical phone was used. |

## 2026-12-10 — Settings and access-control checkpoint

| Area | Result | Evidence |
| --- | --- | --- |
| Python backend and API | Pass, 65 tests with one skip | `.venv/Scripts/python.exe -m unittest discover -s tests -v`; isolated temporary DATA_ROOT/MEDIA_ROOT/BACKUP_ROOT/TEMP_ROOT. Includes session-to-device binding/reuse, current-device revoke, collection-grant owner checks/revocation, final-grant privacy and admin-only system information. One Windows symlink-escape fixture is skipped because the environment cannot create symlinks. |
| Browser logic | Pass, 35 tests | `node --test tests/test_ui_shell.js`; isolated synthetic catalog and DOM stub. Covers regular/admin Settings tabs, device-local layout controls, server visibility, grant rendering, and safety-backup-before-restore ordering, plus previous queue/history/UI regressions. This is not a rendered Chromium/browser-engine run. |
| Python syntax and whitespace | Pass | `python -m py_compile main.py database.py config.py security.py`; `git diff --check`. |
| Android | Pass for latest Android source checkpoint | `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline`; Gradle reported `BUILD SUCCESSFUL`. No Android source changed during this Settings checkpoint. APK output is ignored under `android/app/build/outputs/apk/debug/app-debug.apk`. |
| Public filesystem disclosure | Pass | Unauthenticated `/api/health` retains coarse health and compatibility fields but omits storage paths/bind details. `/api/system/info` returns 403 to a regular account and full paths only to an administrator. |
| Rendered browser and physical device | Pending | No browser-engine automation dependency is installed in the workspace; no login was automated through the Windows UI. Physical Pixel checks are consolidated below and remain for the owner. |

Run all application tests with isolated roots. Never point automated integration tests at the owner's live database, music directory or migration backups. `ui/website-shell` remains an open draft PR branch; this checkpoint is not merged to `main`.

## 2026-12-10 — Android MediaSession diagnostic follow-up

| Area | Result | Evidence |
| --- | --- | --- |
| Android build and JVM tests | Pass | `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline`; Gradle reported `BUILD SUCCESSFUL`. JUnit XML reports 28 tests, 0 failures, 0 skipped. The rebuilt APK is `android/app/build/outputs/apk/debug/app-debug.apk` (ignored). |
| Android controller diagnostic | Implemented, device observation pending | MediaSession has a valid activity PendingIntent, the activity reconnects to the existing session on launch, and the service logs controller package plus play/pause, previous and next availability on connection. No queue-transition behavior was changed. |
| Lock-screen/system UI | Pending physical acceptance | No emulator system image/AVD is installed. No ADB/instrumentation run or Pixel install was performed. Tomorrow's check should verify notification and lock-screen controls, tap-through, and inspect `PersonalMusicPlayback` controller-connection logs if controls remain missing. |

## 2026-12-10 — Rendered manual playlist builder verification

| Area | Result | Evidence |
| --- | --- | --- |
| Rendered playlist, smart-rule and Home workflows | Pass | On the current `ui/website-shell` source checkpoint (`27cfd21` plus the Home-rule smoke extension), `node tests/browser_smoke.cjs` used isolated temporary server data and headless Chrome to search two distinct same-title recordings, clear the filter, select/add two tracks, reorder them, remove one, and verify persisted server order/membership. It creates a nested OR smart playlist, previews, reopens and edits a condition, and verifies the persisted rule tree. It changes Home section visibility/order and edits the Frequently Played rule in the customization flow, then verifies rendered state and persisted `/api/preferences`. Zero browser JavaScript exceptions and no desktop/mobile horizontal overflow. |
| Browser test syntax | Pass | `node --check tests/browser_smoke.cjs`. |
| Backend and browser regression | Pass | Isolated backend: `python -m unittest discover -s tests -q` — 68 tests, one Windows symlink fixture skipped. `node --test tests/test_ui_shell.js` — 37/37. |
| Android build/JVM regression | Pass | `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline` — build successful; JUnit XML reports 30 tests, 0 failures, 0 skipped. APK remains ignored at `android/app/build/outputs/apk/debug/app-debug.apk`. |
| Physical device and human visual review | Pending | No Pixel or normal browser profile was accessed. |

## 2026-12-10 — Browser import upload progress

| Area | Result | Evidence |
| --- | --- | --- |
| Upload status | Pass | Selected-file uploads now show determinate byte-transfer percentage, then switch to server-processing status; folder scans keep their existing indeterminate status. The DOM regression test drives synthetic XHR progress and response events and asserts the progress bar and phase changes. |
| Browser logic | Pass | `node --test tests/test_ui_shell.js` — 38/38; `node --check tests/browser_smoke.cjs` passes. |
| Backend and rendered workflows | Pass | With `$env:MODE='local'`, `python -m unittest discover -s tests -q` — 68 tests, one Windows symlink fixture skipped. `node tests/browser_smoke.cjs` passes using temporary data, accounts, generated WAV files and Chrome profile; zero JS exceptions and no desktop/mobile horizontal overflow. |
| Physical device | Not applicable | Browser-only change; no Android source or phone was touched. |

One Python suite invocation without `MODE=local` inherited `MODE=remote` from the developer's local `.env`; test HTTP cookies then failed their local-client assumptions. The documented command now explicitly sets local mode. The successful suite result is from the isolated `MODE=local` rerun.

## 2026-12-10 — M7 browser smart shuffle

| Area | Result | Evidence |
| --- | --- | --- |
| Ordering invariants and weighting | Pass | DOM/rule suite verifies every queue occurrence is retained, no adjacent same-artist pair when a feasible arrangement exists across 25 seeded runs, and favorite, discovery, and skip preferences affect ordering. |
| Queue integration and preferences | Pass | The Queue action keeps current/played positions fixed, smart-shuffles only upcoming tracks, disables itself with fewer than two upcoming entries, and stores the four options under the signed-in account key. DOM test covers queue invariants and persistence. |
| Android smart shuffle feasibility | Pass | Added seeded Kotlin regression coverage for the tail-stranding case; `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful, 36 JVM tests, 0 failures, 0 errors, 0 skipped. The updated debug APK is ignored at `android/app/build/outputs/apk/debug/app-debug.apk`. |
| Rendered browser | Pass | Isolated Chrome smoke verifies four Playback controls, account-scoped preference save, smart shuffle artist spacing, and zero JavaScript exceptions/layout overflow. |
| Actual browser streaming and track transitions | Pass | The same Chrome run uses generated three-second PCM WAV fixtures, streams through the isolated authenticated FastAPI server, checks explicit Next and natural end-of-track advance, and confirms the following item is ready and playing. This does not verify Android background or lock-screen controls. |
| Remaining M7 audio processing | Pending implementation/verification | Crossfade, equalizer, normalization and actual gapless/output behavior remain unavailable and must be validated against generated audio before they can be claimed. Android Media3 behavior has not been changed. |

## 2026-12-10 — Android UI redesign initial shell

| Area | Result | Evidence |
| --- | --- | --- |
| Native shell build | Pass | `JAVA_HOME=F:\android_studio\jbr; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful. |
| Shared display helpers | Pass | 38 JVM tests, 0 failures/errors/skips; new cases cover durations and locale-stable byte labels. |
| Download verification concurrency | Implemented, JVM UI-state integration pending | Main-thread generation ownership prevents duplicate scans and stale account/library scan results. No instrumentation target is installed to exercise Activity rendering. |
| Statistics data source | Backend pass; Android request/render pending device automation | Full backend regression passed 68 tests (1 Windows symlink skip), including `/api/stats` account isolation and recorded listening aggregation. Kotlin request and UI compile in the Android build; no emulator exists to automate the end-to-end view. |
| APK | Built | `android/app/build/outputs/apk/debug/app-debug.apk` (ignored build output; do not commit). |
| Emulator / physical UI | Pending | No AVD/system image is installed. No physical phone was accessed or updated. Tomorrow's visual and playback-control acceptance remains pending. |
| Scope | Partial | Home, Library, Playlists, Downloads, Account, Statistics and persistent playback dock form the first shell. Statistics uses the authenticated `/api/stats` route, whose account isolation is covered by backend tests; Android fetch/render integration and all richer Home/library/playlist workflows, expanded Now Playing, responsive and accessibility refinements remain open. |

## 2026-12-10 — Android Home collections and customization

| Area | Result | Evidence |
| --- | --- | --- |
| Home preference logic | Pass | JVM tests cover supported IDs, duplicate removal, stable order, enable/disable, and reorder boundaries. |
| Account APIs | Backend pass; Android end-to-end pending | Existing Python tests exercise account-scoped preferences and smart-playlist rule evaluation/membership. Android uses authenticated `/api/preferences`, `/api/stats`, `/api/smart-playlists` and per-playlist track routes. |
| Android build and JVM suite | Pass | `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 40 tests, 0 failures, 0 errors, 0 skipped. |
| UI automation | Pending | No emulator AVD/system image is installed. No physical phone was targeted. |

## 2026-12-10 — Android Library multi-select

| Area | Result | Evidence |
| --- | --- | --- |
| Selection behavior | Pass | JVM tests cover toggle, additive Select visible, retaining hidden selections, and visible-count reporting. Long-press and row-checkbox rendering compile; selection suppresses accidental play actions while active. |
| Bulk server operations | Backend pass; Android end-to-end pending | Existing server tests cover bulk tag replacement and local playlist membership; favorite updates are individually authorized. Android applies local updates only after successful responses. |
| Android build and JVM suite | Pass | `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 43 tests, 0 failures, 0 errors, 0 skipped. |
| Emulator / phone UI | Pending | No emulator AVD/system image is installed. No physical phone was targeted. |

## 2026-12-10 — Android manual playlist editor

| Area | Result | Evidence |
| --- | --- | --- |
| Playlist workflow | Implemented | Android supports creating and renaming manual playlists, searching/selecting available tracks, adding selected tracks, playing the list, moving entries, and removing membership without deleting audio. Updates are applied locally only after the authenticated API request succeeds; an add failure restores the Add action. |
| Ordering policy | Pass | JVM regression verifies moving an entry while retaining duplicate playlist entries and rejecting a move past the end. |
| Android build/JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 44 tests, 0 failures, 0 errors, 0 skipped. The APK at `android/app/build/outputs/apk/debug/app-debug.apk` is an ignored build artifact. |
| Server playlist contract | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_playlist_builder.py -v` — 1 isolated API test passed, covering playlist creation/add/reorder/remove/preview behavior. |
| Android UI acceptance | Pending | No emulator image/AVD is installed; no physical phone was accessed or updated. Playlist preview is not offered in this editor. |

## 2026-12-10 — Android Now Playing and queue workspace

| Area | Result | Evidence |
| --- | --- | --- |
| Playback view | Implemented | Dock track information opens an expanded screen bound to the existing Media3 controller. It reports actual track/source/playback state, supports seeking when duration is known, exposes transport and favorite actions, and cycles repeat off/all/one. |
| Queue operations | Pass | Queue lists the live Media3 timeline and remaining known duration; play, remove, upcoming reorder, and confirmed clear-upcoming actions operate on the queue. A pure JVM policy test rejects moving the active item or moving an upcoming item across it. Timeline changes redraw the queue. |
| Android build/JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 46 tests, 0 failures, 0 errors, 0 skipped. The APK at `android/app/build/outputs/apk/debug/app-debug.apk` is ignored. |
| Emulator / physical acceptance | Pending | The SDK has no installed emulator system image/AVD, and the Pixel was not accessed or updated. The existing Android 17 lock-screen media-controls issue remains unresolved and unverified by this source-only change. |

## 2026-12-10 — Android Library collection scope

| Area | Result | Evidence |
| --- | --- | --- |
| Authorized collection model | Pass | Android parses the authenticated `/api/library` collections list and its `source_ids`; the selector offers All accessible music plus only those returned collections. The selected scope composes before existing quick filters, search, sort and browse grouping, and is cleared across account/server/offline changes. |
| Scope filtering | Pass | JVM tests cover two collections, an empty collection, composition with favorites and preservation of title ordering. |
| Backend authorization regression | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_accounts_and_access.py -v` — 11/11 passed, including collection access isolation and revocation. |
| Android build/JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 47 tests, 0 failures, 0 errors, 0 skipped. The APK at `android/app/build/outputs/apk/debug/app-debug.apk` is ignored. |
| UI acceptance | Pending | No emulator system image/AVD is installed; no physical phone was accessed or updated. |

## 2026-12-10 — Full regression at `cdcde4f`

- Backend: `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -q` — 68 tests passed; one Windows symlink fixture skipped because this environment cannot create that fixture.
- Browser: `node --test tests/test_ui_shell.js` — 40/40 passed. `node tests/browser_smoke.cjs` passed in Chrome against isolated temporary server data and generated audio; it verified Home, Library, collection destination/deduplication, filename conflicts, personal tags and account isolation, nested smart rules, manual playlist edits, Statistics, admin/user settings, compact layout, streamed Next and natural track transitions, zero JS exceptions, and zero horizontal overflow at desktop and mobile widths.
- Android: `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 47 tests, 0 failures, 0 errors, 0 skips. APK: `android/app/build/outputs/apk/debug/app-debug.apk` (ignored).
- Physical/emulator acceptance remains pending: no emulator system image/AVD is installed and the Pixel was not accessed. Android UI presentation, the Android 17 lock-screen controls, and audible/device-specific audio behavior remain unverified.

## 2026-12-10 — Android smart-playlist editor

| Area | Result | Evidence |
| --- | --- | --- |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 49 tests, 0 failures, 0 errors, 0 skips. |
| Smart-playlist API contract | Backend pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_smart_playlists_and_tags.py -v` — 10/10 passed; covers nested rules, create/update/delete, pin state and user isolation. |
| Native rule editing | Implemented; UI acceptance pending | Added native recursive AND/OR rule editor and Playlists actions for create, edit, pin/unpin, view/play and confirmed delete. Kotlin value-policy tests cover supported value kinds and invalid comparisons. No emulator AVD is installed; no Android UI automation or authenticated app-to-server round trip was run. |
| APK | Built | `android/app/build/outputs/apk/debug/app-debug.apk` (ignored build output; do not commit). |
| Physical device | Pending | Pixel was not accessed or updated. Tomorrow's consolidated acceptance session should include create/edit/reopen a nested smart playlist, pin/unpin Home visibility, play/view matching tracks, and delete confirmation. |

## 2026-12-10 — Android Advanced Library filters

| Area | Result | Evidence |
| --- | --- | --- |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 50 tests, 0 failures, 0 errors, 0 skips. New coverage checks intersection of rule results with authorized collection and favorite filters. |
| Shared rule engine | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_library_rules.py -v` — 7/7 passed, including nested groups, exclusions, validation, sorting and limits. |
| Android query integration | Source implemented; app-to-server round trip pending | The app posts the shared nested schema to authenticated `/api/library/query`, stores returned track IDs for the current context, and composes them in `LibraryBrowserModel`. The isolated smart-playlist/API suite exercises `/api/library/query` with all supported rule properties (10/10 passed). No emulator AVD is installed; no Android UI automation was run. |
| Physical device | Pending | Pixel was not accessed or updated. Tomorrow's acceptance list includes composing a nested rule with collection scope, quick filters and search, reopening/clearing it, and checking server errors leave the prior filter active. |

## 2026-12-10 — Android Statistics periods

| Area | Result | Evidence |
| --- | --- | --- |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 51 tests, 0 failures, 0 errors, 0 skips. New policy checks cover period/metric labels and listened-time formatting. |
| Statistics API | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_stats_and_rename.py -v` — 6/6 passed, including 30-day, 12-month, all-time and account-isolated activity. |
| Android period/ranking workflow | Source implemented; app-to-server round trip pending | Android requests the selected account activity period, shows period totals/trend, selects listening-time/meaningful-play/start rankings, and offers Play for authorized returned track rows. No emulator AVD is installed; no Android UI automation was run. |
| Physical device | Pending | Pixel was not accessed or updated. Tomorrow's acceptance list includes all three time windows, switching ranking metrics, refresh/error recovery and playing a ranked track. |

## 2026-12-10 — Android Global Search

| Area | Result | Evidence |
| --- | --- | --- |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 52 tests, 0 failures, 0 errors, 0 skips. New coverage checks case-insensitive title/artist/album/tag search, playlist-name ordering, artist groups and empty queries. |
| Search behavior | Source implemented; UI acceptance pending | Search reads the current account's authorized local library/playlist snapshot and server-loaded smart playlists, then offers explicit Browse/View and Play actions. It introduces no new API or storage behavior. No emulator AVD is installed; no Android UI automation was run. |
| Physical device | Pending | Pixel was not accessed or updated. Tomorrow's acceptance list includes search by title, artist, album, personal tag and manual/smart playlist name, plus browse/play actions and keyboard layout. |

## 2026-12-10 — Android Library browse modes

| Area | Result | Evidence |
| --- | --- | --- |
| Library filter/group logic | Pass | JVM tests cover case-insensitive search across title/metadata, favorites and offline filters, title ordering, artist grouping, normalized tag grouping and group membership. |
| Native Library build | Pass | `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 41 tests, 0 failures, 0 errors, 0 skipped. |
| Emulator / phone UI | Pending | No emulator image/AVD is installed; the Pixel was not accessed or updated. Advanced filters and playlist-builder workflows are not implemented yet. |

## 2026-12-10 — Android contextual track actions

| Area | Result | Evidence |
| --- | --- | --- |
| Queue insertion | Pass | JVM tests cover Play next after current, queue-tail append, empty queue and invalid index boundaries. |
| Track mutation API | Backend pass; Android end-to-end pending | Existing server regression tests cover favorite updates, personal tag persistence and manual-playlist membership. Android actions use the account-authenticated routes and apply local changes only after successful responses. |
| Android build and JVM suite | Pass | `:app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 42 tests, 0 failures, 0 errors, 0 skipped. |
| UI automation | Pending | No Android emulator image/AVD is installed; no physical phone was targeted. |

## 2026-12-10 — Android Home rule customization

| Area | Result | Evidence |
| --- | --- | --- |
| Home rule editing | Implemented | Customize Home now opens the shared nested rule editor for each server-rule section. Edits remain staged until Save; individual sections can restore the server preset. Section ordering and rule changes are submitted together. |
| Account and preset handling | Pass | Android sends only explicitly changed rule keys; JSON null removes just that user override. Draft state is cleared on account/server/offline context changes. Existing authenticated `/api/preferences` behavior remains the authorization and persistence boundary. |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 54 tests, 0 failures, 0 errors, 0 skipped. JVM tests cover partial draft retention, preset reset, unedited-section retention and rejecting non-rule sections. |
| Home preferences API | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -p test_smart_playlists_and_tags.py -v` — 11/11 passed, including a new partial update proving that restoring one section does not erase another rule override. |
| Physical-device acceptance | Pending | No emulator AVD is installed. Pixel was not accessed or updated. Verify editing a nested Home rule, cancel versus save, restoring one preset, and confirming Home results refresh while other sections remain customized. M5/M9 remain partial. |

## 2026-12-10 — Android equalizer session controls

| Area | Result | Evidence |
| --- | --- | --- |
| Equalizer controls | Implemented | Now Playing and account settings open a dedicated screen with Flat, Bass, Vocal and Treble presets plus five configurable band controls. Settings are persisted locally on this Android device. |
| Media3 session ownership | Pass | PlaybackService listens for Media3 audio-session changes and creates/releases the Android Equalizer effect for that session. Effect creation/application failures are contained and logged so they do not throw through playback. Preference changes reapply to the active session. |
| Policy and lifecycle | Pass | JVM tests cover settings encoding/clamps, band interpolation/clamping across device band layouts, session rebind/release, disable and unavailable-effect failure. |
| Android build and JVM suite | Pass | `JAVA_HOME=F:\\android_studio\\jbr; .\\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --offline --rerun-tasks` — build successful; 57 tests, 0 failures, 0 errors, 0 skipped. The APK at `android/app/build/outputs/apk/debug/app-debug.apk` is ignored. |
| Audible signal / physical device | Pending | No emulator AVD is installed and the Pixel was not accessed or updated. Confirm effect audibility, slider response, persistence, disable/reset, Bluetooth/output changes and background playback at the consolidated acceptance session. M7 remains partial; crossfade, gapless verification and true volume normalization are still outstanding. |

## 2026-12-10 — Android transfer recovery across process death

| Area | Result | Evidence |
| --- | --- | --- |
| Root cause and fix | Pass | A two-phase emulator integration test found that the encrypted auth cookie was available in memory but had not reached disk before force-stop. `SecureStore.write` now uses synchronous `SharedPreferences.commit()` and fails explicitly if persistence fails. The WorkManager foreground service now declares `dataSync`, matching `PlaylistSyncWorker`'s `ForegroundInfo`; Logcat had shown API 37 crashing because the merged service type was `0`. |
| Cross-process transfer integration | Pass | `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_transfer_process_death.ps1` — both test phases passed on `emulator-5554` / `Pixel_9_Pro_XL`. Phase one logs in over test HTTPS and leaves a truncated, byte-checked `.part`; the wrapper force-stops only `com.kevin.personalmusic.qa` and verifies no PID remains; phase two verifies a new PID, decrypts the saved cookie, resumes with `Range: bytes=<prefix>-`, then checks exact bytes and SHA-256. No physical device was accessed. |
| Android regression | Pass | `JAVA_HOME=F:\\android_studio\\jbr; ANDROID_SERIAL=emulator-5554; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` — build successful; emulator instrumentation 16 passed, 0 failed, 3 intentional wrapper-only skips (FastAPI server harness and both process-death phases); Android JVM 66/66; debug APK assembled. The FastAPI harness was run separately with its dedicated script and passed. |
| Listening-event reconciliation | Pass | Focused `ServerApiIntegrationTest` passes 5/5 on the AVD. A synthetic account sends one accepted and one rejected event; SQLite removes only the accepted ID; retry transmits only the rejected ID; the second acknowledgement clears the queue. The real FastAPI AVD harness also sends a queued offline event, verifies acknowledgment and outbox removal, resends the same 32-hex ID, and confirms server statistics still show one session and 45,000 ms. |
| Backend and browser regression | Pass | `$env:MODE='local'; .\\.venv\\Scripts\\python.exe -m unittest discover -s tests -q` — 71 passed, 1 environment skip. `node --test tests/test_ui_shell.js` — 41/41. `node tests/browser_smoke.cjs` — passed against generated fixtures with streamed transitions, 0 JS exceptions and no desktop/mobile overflow. |
| Remaining verification | Pending | Emulator lock-screen behavior is verified by automation, but physical Android behavior remains pending acceptance. Media3 streaming through the actual Tailscale route, streamed playback-position recovery, audible output and physical-only audio/session behavior remain unverified. |

## 2026-12-11 — Offline listening-event synchronization

| Area | Result | Evidence |
| --- | --- | --- |
| Client outbox reconciliation | Pass | Focused `ServerApiIntegrationTest` passed 5/5 on `Pixel_9_Pro_XL`. A valid 32-hex event ID is acknowledged, removed from SQLite, and is not included in the next retry; a rejected event remains queued and is retried until accepted. |
| Real backend idempotency | Pass | `verify_fastapi_android_integration.ps1` passed 1/1 against disposable FastAPI/database/media roots. Android queued and sent a synthetic offline play event; the server accepted the repeated event ID but recorded one listening session totaling 45,000 ms. |
| Android streaming integration | Pass | The same real FastAPI harness streams the synthetic track over test HTTPS through the production `PlaybackService`/MediaSession before it exists in offline storage. The authenticated request reaches Media3 `STATE_READY` and playing state. This verifies the emulator-to-host HTTPS path; Tailscale/VPN routing and physical audio remain unverified. |
| Full Android regression | Pass | `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` succeeded on the pinned AVD: 16 instrumentation tests passed, 3 wrapper-only skips, no failures; JVM tests remain 66/66; APK assembled. |

## 2026-12-11 — Authenticated stream background continuation

| Area | Result | Evidence |
| --- | --- | --- |
| Focused FastAPI/Media3 integration | Pass | `pwsh.exe -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1` passed 1/1 on `Pixel_9_Pro_XL`. The synthetic fixture was lengthened to five seconds; after Media3 reached READY/playing over authenticated HTTPS, UI Automator pressed Home and the test confirmed the same track remained READY and playing 750 ms later. The event outbox assertion now selects its unique event ID instead of assuming no other playback events exist. |
| Broad Android regression | Pass | `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` completed successfully: 16 instrumentation tests passed, 3 intentional wrapper-only skips, JVM 66/66 and debug APK assembled. |
| Limits | Pending | This establishes emulator background continuation over the emulator-host HTTPS bridge only. Physical background/lock-screen controls, actual Tailscale routing, audible output and streamed playback-position recovery remain pending. The physical Pixel was not accessed. |

## 2026-12-11 — M8/M9 server storage management

| Area | Result | Evidence |
| --- | --- | --- |
| Backend, migration and import accounting | Pass | `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 79 passed, 1 environment-related Windows symlink skip. Seven reusable storage tests cover first-contributor physical attribution, legacy unattributed bytes, global/account limits, unlimited accounts subject to global limits, cross-account exact duplicates at exhausted quotas, repeated imports and playlist membership, concurrent identical/different imports and quota limits, quota reduction without deletion, configured-folder imports, failed commit cleanup, stale reservation/lease and partial-stage recovery after process interruption, preservation of unrelated files, filesystem-full rejection, authorization/isolation and limit persistence across database reopen. The migration test upgrades a populated v8 media table and confirms data is retained without fabricated ownership.
| Rendered administrator workflow | Pass | `node tests/browser_smoke.cjs` passed against a disposable server, account and generated WAV fixtures. Chrome saved a global 128 GiB limit and a 64 GiB account limit in the existing Server Settings panel, rendered managed/logical/dedup/free-space metrics, and confirmed a regular account sees its own allowance with no administrator account rows. There were 0 JavaScript exceptions and 0 horizontal overflow at desktop/mobile sizes.
| Browser regressions | Pass | Current `node --test tests/test_ui_shell.js` — 42/42; `node --check tests/browser_smoke.cjs` and Python `py_compile main.py database.py` pass. Current rendered Chrome smoke also passes with storage administration/account isolation, playback transitions and no JavaScript exceptions or horizontal overflow.
| Accounting limits | Pass | Contributor attribution is written only on first insertion of a new exact SHA-256 blob. Existing v8 files remain unattributed unless historical evidence proves their first contributor; their bytes still count globally. Logical library bytes count distinct managed content per account; deduplication savings are logical bytes minus unique managed audio bytes, clamped to zero. Filesystem capacity/free is independently measured from the volume containing the managed music root. No live database or music directory was used.

## 2026-12-11 — Android account storage summary

| Check | Result | Evidence |
| --- | --- | --- |
| Storage display policy | Pass | Two Android JVM tests verify limited and unlimited presentation using only the signed-in account's attributed bytes, quota and remaining allowance. `MainActivityUiTest.offlineShellNavigatesHomeLibraryPlaylistsAndDownloads` verifies the Account screen shows the synthetic `2 MB of 5 MB · 3 MB remaining` summary after the offline state is replaced with an online model, while omitting administrator-wide storage metrics. |
| Authenticated API integration | Pass | A TLS MockWebServer test logs in, fetches `/api/storage` with the session cookie and parses account fields while ignoring administrator-wide fields. The isolated Android-to-FastAPI HTTPS harness also imports a generated WAV, fetches `/api/storage` through `ServerApi`, and verifies first-contributor attribution equals the WAV byte size and produces the expected unlimited-account summary; test passed on the Android 17 AVD. |
| Android build and regression | Pass | Latest full run on Android 17 `Pixel_9_Pro_XL`: 34 instrumentation cases (30 pass, 0 failures, 4 intentional harness/process-death skips), JVM 74/74 and debug APK assembly. The Account quota UI assertion passed. The separate FastAPI-to-Android harness passed 2/2. Physical Pixel is untouched; visual acceptance remains pending. |

## 2026-12-11 — Android system-bar inset and account navigation fix

| Check | Result | Evidence |
| --- | --- | --- |
| Root cause | Resolved | On the Android 17 target-SDK edge-to-edge layout, the app shell began at the top of the display and placed the Account toolbar action under the status bar. The action existed and was clickable, but its visible screen coordinates overlapped system UI. |
| Insets implementation | Pass | `MainActivity` applies status/navigation-bar insets to the sign-in and app-shell roots while retaining edge-to-edge window layout. The Account action has an explicit accessibility description. |
| Emulator UI regression | Pass | `offlineShellNavigatesHomeLibraryPlaylistsAndDownloads` checks the Account action is below the status-bar boundary, taps its measured screen coordinates, then confirms navigation to Account and the offline storage message. |
| Android regression | Pass | On the existing `Pixel_9_Pro_XL` Android 17 AVD, `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` completed successfully: instrumentation 18 passed, 0 failed, 3 intentional wrapper-only skips; JVM 68/68; debug APK assembled. The physical Pixel was not accessed. |

## 2026-12-11 — Android queued-track transition continuity

| Check | Result | Evidence |
| --- | --- | --- |
| Prepared local playlist transition | Pass | Focused `:app:connectedQaAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.kevin.personalmusic.PlaybackServiceIntegrationTest#preparedLocalPlaylistTransitionsWithoutReturningToBuffering --console=plain` passed 1/1 on `Pixel_9_Pro_XL` Android 17. Two generated local PCM WAV items play through the production MediaSession; the natural transition reaches the second item without a post-start `STATE_BUFFERING` event. |
| Scope of evidence | Partial | This verifies Media3 state continuity for prebuffered local PCM fixtures. A separate decoded-PCM capture test is recorded below. Neither test establishes acoustic continuity after Android's AudioTrack/device output, and neither covers streamed transitions. Crossfade, true volume normalization, streamed gapless behavior, and physical audio remain unverified. The physical Pixel was not accessed. |

## 2026-12-11 — Android notification and lock-screen transport controls

| Check | Result | Evidence |
| --- | --- | --- |
| Notification shade Next | Pass | UI Automator locates the active media card and its Pause/Next action, taps the actual Android “Next track” accessibility node, and verifies the second synthetic local item remains READY and playing. The QA package's notification permission is granted through UiAutomation before the service test. |
| Swipe lock-screen Next | Pass | On the unlocked test AVD, UI Automator sleeps/wakes the display, verifies the media title and transport controls on the lock screen, taps “Next track,” and confirms the second item stays READY and playing before restoring the swipe-keyguard state. |
| Test diagnosis | Resolved | The prior assertions used `onElements`, which returns matches without asserting that any were found, and searched for “Next” while Android exposes “Next track.” The production MediaSession notification was present; no playback implementation change was needed. |
| Limits | Pending physical acceptance | This validates Android 17 emulator SystemUI and the QA app only. Pixel-specific lock-screen visibility and real audio output remain pending the consolidated phone acceptance session; the physical Pixel was not accessed. |

## 2026-12-11 — Android count labels and Home UI regression

| Check | Result | Evidence |
| --- | --- | --- |
| Count formatting | Pass | A reusable `CountLabels` policy formats zero/one/many values for tracks, favorites, playlists, matching results, sessions, starts, meaningful plays and skips. Home, Library, playlist, download, statistics, selection, status and queue summaries use the shared policy. JVM tests cover zero, singular, plural and custom nouns. |
| Home UI assertions and preview | Pass | `MainActivityUiTest.offlineShellNavigatesHomeLibraryPlaylistsAndDownloads` asserts `1 track · 0 favorites · 1 playlist` and `1 track in your collection`, then captures a QA screenshot under app cache. The test only uses the isolated synthetic QA account and library. |
| Full Android regression | Pass | `JAVA_HOME=F:\\android_studio\\jbr; ANDROID_SERIAL=emulator-5554; .\\gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` — build successful; AVD instrumentation 22 cases, 0 failures, 3 intentional harness/process-death skips; JVM 71/71; debug APK assembled on `Pixel_9_Pro_XL` Android 17. The generated APK and screenshot are ignored by Git. |
| Physical acceptance | Pending | The automated preview confirms count wording and navigation only. Touch sizing, font scaling and final visual preference remain for the consolidated device session; the physical Pixel was not accessed or updated. |

## 2026-12-11 — Android device-local playback volume

| Check | Result | Evidence |
| --- | --- | --- |
| Volume control | Pass | Now Playing exposes a labeled 0–100% slider. Changes call `MediaController.volume`; release stores an app-private device preference, and `PlaybackService` restores it when creating the player. It does not write Android's global media-stream volume. |
| Emulator integration | Pass | `offlineEntryShowsOnlyAHashVerifiedSyntheticLocalTrack` plays a generated offline WAV through the production MediaSession, opens Now Playing, drags the accessible volume slider, verifies the percentage label, checks the MediaController volume on its application thread, and checks the saved device preference. |
| Android regressions | Pass | `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` completed successfully on Android 17 `Pixel_9_Pro_XL`: 22 instrumentation cases, 0 failures, 3 intentional skips; JVM 71/71; APK assembled. The focused volume journey and service-recreation restore test also passed independently. |
| Service-recreation restore | Pass | `PlaybackServiceIntegrationTest.playbackServiceRestoresSavedDeviceVolumeWhenRecreated` releases the current controller, stops the QA service, stores a synthetic 42% preference, reconnects to a newly created MediaSession service, and verifies its ExoPlayer volume is 0.42. |
| Verification limits | Pending | This proves the slider updates Media3 state and persists a preference. It does not measure sound pressure or verify the equalizer/volume effect on physical speakers, wired headphones or Bluetooth. The physical Pixel remains untouched. |

## 2026-12-11 — Android decoded-PCM playlist continuity

| Check | Result | Evidence |
| --- | --- | --- |
| PCM signal capture | Pass | `PlaybackServiceIntegrationTest.localPlaylistTransitionEmitsContiguousDecodedPcm` uses `PlaybackRenderersFactory`, the same renderer factory used by `PlaybackService`, with an injected pass-through capture processor. On `Pixel_9_Pro_XL` Android 17, it plays two generated 16 kHz mono WAVs (440 Hz and 660 Hz), captures decoded PCM from both, locates the second tone near the two-second playlist boundary, and confirms no 10 ms RMS window below threshold within 100 ms of that boundary. Test result: 1/1 pass. |
| Production player continuity | Pass | `preparedLocalPlaylistTransitionsWithoutReturningToBuffering` still runs two local PCM items through the production MediaSession and confirms the natural transition stays READY/playing without a post-start `STATE_BUFFERING` event. |
| Full Android regression | Pass | `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` succeeded on the existing Android 17 AVD: 23 instrumentation cases, 0 failures, 3 intentional harness/process-death skips; 71 JVM tests, 0 failures; debug APK assembled. |
| Scope limits | Pending | PCM is observed before `AudioTrack` and the physical output path. This does not prove acoustic gaplessness, speaker/headphone output quality, streamed-transition continuity, crossfade, or volume normalization. The physical Pixel was not accessed. |

## 2026-12-11 — Android playlist preview and session restoration

| Check | Result | Evidence |
| --- | --- | --- |
| Preview interaction | Pass | The native manual-playlist editor adds Preview to available and included track rows. Starting a preview immediately exposes Stop playlist preview and changes the row action to Stop preview. Explicit stop restores the prior Media3 queue, current item, approximate position, repeat/shuffle modes and whether playback was active. Natural preview end also restores the session. Starting a second preview preserves the original snapshot, and a previously paused queue returns paused. Preview audio is excluded from listening-event accounting. |
| Service instrumentation | Pass | `PlaybackServiceIntegrationTest.playlistPreviewRestoresQueuePositionAndModesWithoutRecordingPreview` uses synthetic WAVs with the production MediaSession and verifies manual stop, automatic end, switching preview items, paused-session restoration and no preview event in the offline outbox. The paused-session case waits for the MediaSession pause command to settle before starting preview, matching the actual UI action sequence. |
| FastAPI/native UI integration | Pass | `verify_fastapi_android_integration.ps1` passed 2/2 on Android 17 `Pixel_9_Pro_XL`. The integration signs in to an isolated HTTPS FastAPI server, streams a 120-second synthetic WAV while the actual app task is backgrounded, injects a synthetic manual playlist, starts/stops its preview from the UI, verifies prior player state restoration, and checks the statistics chart. The long fixture avoids expiration during slow emulator UI automation; its listening chart remains based on a separately injected five-second synthetic event. |
| Full Android QA regression | Pass | `:app:connectedQaAndroidTest --offline --console=plain` against only `emulator-5554` completed successfully: 28 instrumentation cases, 24 passed, 4 expected harness-only skips, 0 failures/errors. `:app:testQaUnitTest` passed 74/74. The interrupted earlier invocation was not counted; ADB/AVD was restored and this is the completed run. |
| Physical acceptance | Pending | Only the named virtual device and isolated QA package were used. Physical Pixel review of playlist preview behavior, controls and overall Android appearance remains pending. |

## 2026-12-11 — Android Library swipe actions

| Check | Result | Evidence |
| --- | --- | --- |
| Gesture policy | Pass | `LibrarySwipePolicyTest` verifies right/left directions and rejects short or diagonal gestures. The Android QA JVM suite passed 76/76. |
| API contract | Pass | `ServerApiIntegrationTest.libraryRemovalUsesAuthenticatedLibraryOnlyMode` verifies the authenticated `POST /api/songs/remove` payload explicitly uses `library_only`. |
| Mobile UI and backend integration | Pass | `AndroidLibrarySwipeIntegrationTest.rightSwipeTogglesFavoriteAndLeftSwipeConfirmsLibraryRemoval` ran on `emulator-5554` with a disposable HTTPS FastAPI server. It verifies server-persisted favorite and unfavorite actions, the left-swipe confirmation and removal from the account library. The runner additionally verifies that both the original source and server-managed synthetic audio remain present after removal. `verify_fastapi_android_integration.ps1` passed the two existing backend journeys and this new swipe journey. |
| Full Android instrumentation | Pass | The full Android 17 emulator suite reported 38 tests, 0 failures; cases requiring separate server/process-death harnesses were skipped by their explicit assumptions. QA APKs were installed and run using only `adb -s emulator-5554`; no physical device was targeted. |
| Physical acceptance | Partial | The preceding swipe build installed and launched on the Pixel 9 Pro XL; this latest Download all build could not be installed because the Pixel was absent from ADB after emulator verification. No real library data was changed. Swipe feel and behavior remain pending; do not remove a real track as part of acceptance unless explicitly requested. |

## 2026-12-11 — Android Library Download all

| Check | Result | Evidence |
| --- | --- | --- |
| Bulk-download controls | Pass | The online Library's full-width **Download all tracks** action covers all account-accessible tracks, reports a unique-file size estimate and Wi-Fi policy before starting, displays per-track transfer progress, and can stop after the in-progress song. Existing verified manual copies are skipped; a verified playlist-only blob is reused and receives a manual reference. Tracks without a valid SHA-256/size manifest are reported as failures without a network request. |
| Download and removal integration | Pass | `AndroidLibrarySwipeIntegrationTest.rightSwipeTogglesFavoriteAndLeftSwipeConfirmsLibraryRemoval` now presses Download all against a disposable HTTPS FastAPI server, verifies the saved local file, removes the library entry and confirms its local reference is gone. The integration runner confirms both the original source audio and managed server audio remain present. |
| Automated regression | Pass | `:app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` succeeded; QA JVM tests 76/76. Focused FastAPI/UI journey passed 1/1. Full Android emulator instrumentation reported 38 tests, 0 failures; dedicated harness-only cases were skipped by assumptions. |
| Physical install | Pending | The Pixel was absent from `adb devices -l` after emulator verification, so this APK has not been installed on the phone in this checkpoint. The debug APK is available at `android/app/build/outputs/apk/debug/app-debug.apk`; rerun install/launch when the Pixel reconnects. |

## 2026-12-11 — Website UX rendered-library review

| Check | Result | Evidence |
| --- | --- | --- |
| Reusable browser UI units | Pass | `node --test tests/test_ui_shell.js`: 46/46 pass. Coverage includes singular/plural counts, complete vs filtered library summaries, compact chart labels and responsive chart ceiling selection. |
| Populated browser integration | Pass | `UX_FIXTURE_COUNT=112 node tests/browser_smoke.cjs`: full isolated FastAPI/Chrome workflow passed, including online streaming and transitions, import deduplication and same-name conflict handling, collection scope, personal tag search, manual/smart playlist workflows and editing, statistics periods, audio settings, authorization isolation and zero JavaScript exceptions. The test verifies named artist/album metadata in the catalog and playlist builder. |
| Rendered layouts | Pass | Actual Chrome captures at 1366×768, 1920×1080 and 390×844 were visually inspected. Assertions confirm no horizontal overflow, compact empty Home sections, no clipped Statistics cards, chart labels that do not wrap and visible low-activity bars. Screenshots are stored outside the repository in the Codex visualization folder noted in `STATUS.md`. |
| Python backend regression | Pass | `MODE=local .venv\Scripts\python.exe -m unittest discover -s tests -q`: 87 passed, 1 environment-related skip. Tests use isolated data; the production library was not used. |
| Physical acceptance | Pending | No command targeted the Pixel and no real library data was read or changed. Consolidated device acceptance remains for the release-candidate stage. |

## 2026-12-11 — Mobile library gestures and responsive builder follow-up

| Check | Result | Evidence |
| --- | --- | --- |
| Android gesture and removal flow | Pass | On source revision `f083d0f`, `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` passed on only `emulator-5554`. The UI test toggled Favorite both ways, downloaded the synthetic track, confirmed library-only removal, and verified the original import source and server-managed audio file remain. |
| Mobile browser workflow | Pass | `UX_FIXTURE_COUNT=112 node tests/browser_smoke.cjs` passed against an isolated synthetic FastAPI account. At 390×844, all 36 playlist entries rendered with wrapped titles, no horizontal overflow and zero clipped titles; builder tabs switched correctly. Chrome reported zero JavaScript exceptions. |
| Rendered screenshot | Pass | `mobile-playlist-builder-playlist.png` was inspected from the 390×844 Chrome capture directory recorded in `STATUS.md`; titles and row controls are readable without truncation. |
| Reusable frontend regression | Pass | `node --check tests/browser_smoke.cjs`, `node --test tests/test_ui_shell.js` (46/46) and `git diff --check` passed. |
| Scope | Verified | The emulator integration generated its own account, HTTPS certificate and synthetic WAV under a temporary directory. No production library or physical phone was accessed. The integration script now serializes PEM material without depending on newer .NET PEM-export extensions. |

## 2026-12-12 — V2 website Home, Library and Playlists checkpoint (`fe8f226`)

| Check | Result | Evidence |
| --- | --- | --- |
| Reusable website regression | Pass | `node tests/test_ui_shell.js` — 47/47. `node --check tests/browser_smoke.cjs` and `git diff --check` passed. |
| Isolated website integration | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — complete FastAPI/Chrome workflow passed with 120 synthetic tracks, 0 JavaScript exceptions, zero horizontal overflow, account-scoped Home shortcut save/defaults, full 22-track Rediscover queue, empty Home and playlist creation flows, playlist type filters and account-remembered grid/list mode. |
| Visual review | Pass for W01/W03; partial for W02 | Chrome captures at 1366×768, 1920×1080 and 390×844 were visually inspected. Home now uses configured quick access, featured Rediscover and compact ordered previews; empty Home onboarding and full-width empty playlist overview were inspected. The mobile Library table measures 340px in a 340px content viewport and its controls collapse on demand. W02's separate single-entry Import workspace remains open under W06. Current synthetic captures are local under the ignored `docs/V2_EVIDENCE/current/` directory. |
| Android emulator regression | Pass | From `android/`, `JAVA_HOME=F:\android_studio\jbr`, `ANDROID_SERIAL=emulator-5554`: `gradlew.bat :app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --console=plain` succeeded on the Android 17 `Pixel_9_Pro_XL` AVD. Instrumentation: 38 cases, 0 failures/errors, 5 explicit harness/process-death skips. JVM: 79/79. Debug APK assembled at `android/app/build/outputs/apk/debug/app-debug.apk`. |
| Scope | Verified | Browser data was isolated synthetic FastAPI state. Android tests were pinned to `emulator-5554`; no physical Pixel was targeted. The website-only checkpoint has been pushed to `ui/website-shell`. Physical device acceptance remains pending. |

## 2026-12-12 — V2 website Import workspace and safe library removal (`98206aa`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 47/47; `git diff --check`. |
| Isolated website workflow | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against disposable FastAPI data and generated WAV audio. The run exercises the dedicated Import route, staged upload review, destination collection selection, deduplicated add of an existing track, same-name skip/keep, browser playback, playlist editing and account isolation. The new website removal journey confirms the catalog entry disappears while its synthetic managed audio file remains; 0 JS exceptions and no measured horizontal overflow. |
| Rendered Import workspace | Pass for current states | Actual Chrome captures at desktop 1366×768 show empty and staged review states; the 390×844 responsive staged view was inspected. The desktop workspace clearly says import copies audio and leaves original files in place. Screenshots are ignored local synthetic evidence under `docs/V2_EVIDENCE/current/`. |
| Android swipe feature | Previously emulator-verified | Existing Android implementation exposes right-swipe favorite toggle and left-swipe confirmed library removal, with an explicit More-menu action. The prior isolated HTTPS/UI Automator run verified favorite-on/off, removal, and source/server-file preservation. No Android source changed in this checkpoint and the physical phone was not accessed. |
| Scope still open | Partial | W06/D03 do not yet implement per-subset album, personal tags and multiple manual-playlist import organization, full preflight quota/space estimates or granular per-file rejection reporting. These remain active V2 work. |

## 2026-12-12 — Mobile smart-rule editor reachability (`2a857e0`)

| Check | Result | Evidence |
| --- | --- | --- |
| Responsive smart-rule editor | Pass | Screenshot review at 390×844 showed the Create action clipped below the viewport. Standard dialogs now use a viewport-constrained internal scroll region. The browser test scrolls the long nested editor to its end and asserts the Save/Create button is wholly within the viewport before continuing the save journey. Desktop and mobile top/action screenshots were inspected. |
| Browser regressions | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 47/47; `git diff --check`; `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed; 120 synthetic tracks, 0 JS exceptions, no horizontal overflow. |
| Scope still open | Partial | Nested conditions, OR logic, preview and save/reopen are verified; all supported fields/operators/templates and Android parity remain open. No physical phone was used. |

## 2026-12-12 — Android Downloads and Download all verification (`c48c1ca`)

| Check | Result | Evidence |
| --- | --- | --- |
| QA build and JVM tests | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --rerun-tasks --console=plain` — 80 QA JVM tests, 0 failures; instrumentation sources compiled; current debug APK assembled from `c48c1ca`. APK SHA-256: `3F75CEA707A640CE7EA85C6528B679990AD735809EF2DC38F5294E0052005401`. |
| Isolated HTTPS Download all journey | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554`. It checks actual app free space, distinct authenticated server usage, Download all preflight, hash-verified transfer, and that library-only removal preserves server audio. Temporary database, account, certificate and WAV were synthetic. |
| Full Android instrumented regression | Pass | `adb -s emulator-5554 shell am instrument -w -r com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — `OK (38 tests)`, 33 passed, 5 expected harness-only assumption skips, 0 failures. The skipped tests require dedicated HTTPS or separate-process harness runners and were not claimed as passed here. |
| Visual evidence | Pass for Downloads states | Fresh emulator captures at `docs/V2_EVIDENCE/current/android-downloads-local-server-storage.png` and `android-download-all-confirmation.png` were inspected. The action is clearly visible under Device storage; local free space and account server usage are visually separate. The confirmation shows selected/eligible/already verified counts, unique bytes, free space and Wi-Fi policy. |
| ADB and physical-device scope | Pass | `adb devices -l` showed `emulator-5554` and the physical Pixel. Install, integration and full-suite commands were all explicitly targeted to `emulator-5554`; no ADB command was sent to the physical phone. |

## 2026-12-12 — Android Downloads search and safe bulk removal (`498d5a5`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM and source compilation | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --rerun-tasks --console=plain` — 83 JVM tests, 0 failures; Android instrumentation Kotlin compiled; debug APK assembled. APK SHA-256: `A0206678F481A963BE8E6A1105E2DC19C2A0C64950891EA7C77A91DD92DB62D2`. |
| Download all and local-removal workflow | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — 1/1 isolated HTTPS journey passed on `emulator-5554`. It confirms the Library/Downloads Download all preflight, hash-verified save, search, select-all-matching, reclaimable-space confirmation, local removal and server-library preservation. It creates a synthetic server playlist and confirms **Stop keeping offline** removes only its playlist reference while the direct download keeps the shared file available. |
| Shared-file safety | Pass | `OfflineStoreIntegrationTest.removingSelectedManualDownloadsPreservesPlaylistAndOtherAccountReferences` uses a uniquely named temporary database and synthetic blobs. It verifies reclaimable bytes, preserves the same-device playlist and cross-account references, and deletes only an unreferenced blob. |
| Full Android instrumentation | Pass | `adb -s emulator-5554 shell am instrument -w -r com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — `OK (39 tests)`, 0 failures. Five cases that require dedicated HTTPS or separate-process harness arguments are assumption-skipped by this direct invocation; their dedicated scripts remain separate. This run caught two accessibility-label regressions in downloaded rows, which were fixed and rechecked in the passing run. |
| Physical-device scope | Pass | All install and ADB test commands explicitly targeted `emulator-5554`; the physical Pixel was not accessed or updated. Consolidated physical acceptance remains pending. |

## 2026-12-12 — Duration coverage reporting (`23381db`)

| Check | Result | Evidence |
| --- | --- | --- |
| Python backend regression | Pass | `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 98 tests, 0 failures, 1 environment-related Windows skip. Statistics now count tracks with known and unknown durations while keeping the aggregate as the sum of known durations. |
| Browser unit and source checks | Pass | `node --test tests/test_ui_shell.js` — 49/49; `node --check tests/browser_smoke.cjs`; `git diff --check`. Unknown durations display as unknown and contribute to explicit coverage summaries. |
| Browser integration and visual review | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — 120 synthetic tracks, 0 JavaScript exceptions, no horizontal overflow. A zero-duration synthetic row is disclosed as missing from the known total. The 1366×768 capture was visually inspected. |
| Android build and JVM tests | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 86 JVM tests, 0 failures; instrumentation sources compiled; debug APK assembled. SHA-256: `40ECC392EE0BEC0AB580E60FB2C6B67F000CC8531F80B0C1F26DE3379FDE0B9E`. |
| Android emulator instrumentation | Pass | `adb -s emulator-5554 shell am instrument -w -r com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — `OK (39 tests)`, 0 failures. Five network/process-death cases require dedicated harness arguments and are not represented as full-suite passes; the dedicated Download all HTTPS journey had passed earlier at `498d5a5`. |
| Focused Android HTTPS rerun | Environment blocked | `android/scripts/verify_fastapi_android_integration.ps1 -SkipCoreIntegration` could not start because ADB reported no connected `emulator-5554` and then failed to start its server. No phone was targeted. Existing isolated Download all coverage at `498d5a5` remains valid because this checkpoint does not change download behavior. |
| Physical-device scope | Pass | The physical Pixel was not accessed or updated. Latest APK is at `android/app/build/outputs/apk/debug/app-debug.apk`; installation remains pending the consolidated acceptance session. |

## 2026-12-12 — Legacy listening-event access (`692fdb6`)

| Check | Result | Evidence |
| --- | --- | --- |
| Defect reproduction | Reproduced | Before the fix, `test_legacy_admin_catalog_without_library_items_accepts_listening_events` failed because `/api/library` exposed a legacy track and `/library/song/{id}` streamed it, but `/api/listening-events` returned its valid event ID under `rejected`. The fixture used a disposable SQLite database and synthetic audio. |
| Compatibility and authorization regression | Pass | The same test now verifies catalog visibility, advertised SHA-256 and size, exact streamed bytes, acceptance and idempotent retry for the default admin, and continued rejection for an unrelated regular account. `test_stats_and_rename.StatsAndRenameTests.test_listening_event_retries_and_account_scope` also passed. |
| Python backend regression | Pass | `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` at `692fdb6` — 99 tests, 0 failures, 1 environment-related Windows skip. |
| Browser regressions | Pass | `node --test tests/test_ui_shell.js` — 49/49; `node --check tests/browser_smoke.cjs`; `git diff --check`. The backend change does not alter browser behavior. |
| Integrated browser/API workflow | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — 120 synthetic tracks, 0 JavaScript exceptions, no horizontal overflow; playback, import, collection, playlist, statistics and account-isolation flows passed. |
| Scope still unresolved | Pending | This reproduces a supported legacy compatibility defect consistent with the rejected-event symptom. The Pixel's preexisting pending event payloads and server logs were not accessed, so this does not prove that the same condition explains every previously rejected event. ADB currently reports no connected emulator; no physical phone was targeted. |

## 2026-12-12 — V2 website Connection settings (`58e5dc7`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser UI regression | Pass | `node --test tests/test_ui_shell.js` — 49/49; the new checks cover current origin, HTTPS disclosure, live connection state, retry, and the connection popover's Settings deep link. `node --check tests/browser_smoke.cjs` and `git diff --check` passed. |
| Isolated website workflow | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against disposable data with 120 synthetic tracks, 0 JavaScript exceptions, and no horizontal overflow. It verifies the displayed test-server origin, accurately discloses local HTTP as unencrypted, retries and refreshes the library, checks 30-day/12-month statistics totals and chart/metric selection, and verifies a regular account sees its own storage without administrator controls. |
| Visual review | Pass for captured website states | Inspected `desktop-settings-connection.png`, `desktop-settings-appearance.png`, `desktop-statistics-30d.png`, `desktop-statistics-12m.png`, and `mobile-statistics.png`. The connection category exposes address, transport, status, last refresh and retry without displaying credentials; statistics metrics and charts are legible at desktop and mobile sizes. Synthetic captures remain local/ignored under `docs/V2_EVIDENCE/current/`. |
| Scope | Verified | Website source only. No Android source or APK changed, and no ADB/physical-phone action was performed. W09 remains partial until the Android Settings/Statistics screens are visually and behaviorally accepted under A14/A15. |

## 2026-12-12 — V2 website administration workspace (`6e0d60b`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 49/49; `git diff --check`. Tests cover distinct Settings/Admin navigation, admin-role visibility, diagnostics and server restore confirmation. |
| Isolated website workflow | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against disposable data with 120 synthetic tracks, 0 JavaScript exceptions and no measured horizontal overflow. It visits all six admin panels, saves storage limits, creates a disposable regular account, grants it access to the browser-test collection and confirms the account under that collection, runs three authenticated diagnostics, then confirms a regular account cannot open the admin workspace and sees only its own storage. |
| Responsive and visual review | Pass for inspected states | At 390×844, the admin Overview panel and Refresh action remain within the viewport. Desktop Overview, Storage, Users, Sharing, granted-sharing, Backups and Diagnostics captures were produced; the granted-sharing capture was inspected and shows the new user as a member of `Personal library · browser-test`. Captures are local/ignored synthetic evidence under `docs/V2_EVIDENCE/current/`. |
| Android build readiness | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --rerun-tasks --console=plain` from `android/` — 86 JVM tests, 0 failures; instrumentation Kotlin compiled; debug APK assembled. SHA-256 `A85746D5C3C2CBD56C189AD2AF7A33EBCC21778A3B8839B874A0704BC64C50E4`. Android source did not change in this checkpoint; the existing Download all action is included in the APK. No install or ADB command was sent to the physical phone. |
| Scope | Partial | Website workspace checkpoint `6e0d60b` is pushed to `origin/ui/website-shell`. Broader V2 administration/accessibility and physical acceptance remain open. |

## 2026-12-12 — Android scoped bulk downloads (`b5a7a7a`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --rerun-tasks --console=plain` — 86 QA JVM tests, 0 failures; Android instrumentation Kotlin compiled; debug APK assembled. APK SHA-256: `F5D357C48F004DE8DE4868C4D03E98BAEEE7199E7C655978229026A33549D719`. |
| Scoped Download all / Download selected workflow | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554`. A disposable HTTPS server and synthetic WAV verify the Library Download all preflight, selected-track preflight reached through long-press → Actions → Download selected, and the manual playlist snapshot preflight. The test then completes a hash-verified transfer and reference-safe local removal while retaining server audio. The Downloads screen Download all route remains covered. |
| Full Android instrument regression | Pass | `C:\Users\kevin\AppData\Local\Android\Sdk\platform-tools\adb.exe -s emulator-5554 shell am instrument -w -r com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — `OK (39 tests)`, 34 passed, 5 expected assumption skips requiring the dedicated HTTPS or separate-process harnesses, 0 failures. The dedicated HTTPS/UI Automator run above passed those Download all/download-selected scenarios. |
| Environment and device scope | Pass | The integration script asserts `emulator-5554` is an emulator, pins every ADB command/install to that serial, and refuses to proceed if the emulator is absent. The physical Pixel was not installed, contacted or changed. |
| Remaining scope | Partial | Whole-library, selected-track and manual playlist snapshot flows are verified; smart/Home snapshots and Library view/filter use the same selection logic but still need broader collection-specific automated cases. Physical acceptance and Pixel install remain pending. |

## 2026-12-12 — Android Downloads screen action label

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 86 QA JVM tests, 0 failures; instrumentation Kotlin compiled; debug APK assembled. SHA-256: `0F9E64456408471483CF257EC0D97B23813E3A12E4D4A8FD6C56F47F5A2F9D18`. |
| Download all on Downloads screen | Pass | `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 via `android/scripts/verify_fastapi_android_integration.ps1 -SkipCoreIntegration` on `emulator-5554`. It located the **Download all songs** action, confirmed the preflight, completed a verified download, and checked safe library removal against the isolated HTTPS fixture. |
| Device scope | Pass | The QA package was installed and exercised only on `emulator-5554`; no physical phone was contacted or modified. |

## 2026-12-12 — V2 integrated regression (`8ec0382`)

| Check | Result | Evidence |
| --- | --- | --- |
| Python backend | Pass | `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 99 passed, 1 environment-related Windows skip, 0 failures. `MODE=local` isolates HTTP `TestClient` fixtures from the owner’s remote-mode `.env`. |
| Browser unit suite | Pass | `node --test tests/test_ui_shell.js` — 50/50; `node --check tests/browser_smoke.cjs` and `git diff --check` passed. |
| Real Chrome/API workflow | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — 120 synthetic tracks; 0 JS exceptions; no horizontal overflow. Verified streaming/transition, effects, crossfade queue edits, imports, tags, playlist workflows, statistics, role isolation and safe library-only removal. |
| Android JVM/build | Pass | From `android/`, `:app:connectedQaAndroidTest :app:testQaUnitTest :app:assembleDebug --offline --console=plain` with `JAVA_HOME=F:\android_studio\jbr` and `ANDROID_SERIAL=emulator-5554` — 86 JVM tests passed; debug APK assembled, SHA-256 `0F9E64456408471483CF257EC0D97B23813E3A12E4D4A8FD6C56F47F5A2F9D18`. |
| Android emulator instrumentation | Pass with expected harness skips | `Pixel_9_Pro_XL` Android 17: 40 total cases, 35 passed, 5 skipped by explicit assumptions for dedicated HTTPS/server or separate-process harnesses, 0 failures. The separate isolated Download all HTTPS/UI journey passed 1/1. The 10k-track Android UI/performance case passed 1/1. |
| Android large-library timing | Pass | Tagged `V2_G04` log on `emulator-5554`: 1k initial render 77 ms, query+select 60 ms; 10k initial 344 ms, query+scroll 119 ms, full select 3,770 ms. Website still has only 10k DOM-harness coverage; actual Chrome/API performance remains open. |
| Physical device | Pending | All ADB installs and instrumentation were pinned to `emulator-5554`; the physical Pixel was not accessed or updated. |

## 2026-12-12 — V2 compact Library and left-swipe removal (`03f71b5`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 50/50; `git diff --check`. |
| Real Chrome/API workflow and desktop compact density | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks, 0 JavaScript exceptions, no measured overflow. At 1366×768, comfortable mode shows 8 complete rows and Compact mode shows 12 complete rows (34.75px each) above the active player. The test switches the saved appearance preference through Settings and asserts the rendered layout. The capture `desktop-library-compact.png` was inspected. |
| Android QA build and instrumentation source | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — successful; Android instrumentation Kotlin compiled. |
| Android isolated HTTPS/UI Automator journey | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554`. This test now performs the actual left swipe, verifies the removal confirmation, confirms server-side library removal, and asserts the server music file is retained. It also reruns the Download all and download-removal flow. |
| Device safety | Pass | Integration runner targeted only `emulator-5554`; the physical Pixel was not contacted or modified. |

## 2026-12-12 — V2 playlist assignment workflow (`48a456b`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 50/50; `git diff --check`. |
| Integrated Chrome/API playlist assignment | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks with 0 JavaScript exceptions and no measured horizontal overflow. Chrome creates three manual playlists through the UI and assigns 30, 20 and 15 selected tracks with 10- and 5-track overlaps (50 unique tracks total). A simulated HTTP 503 produces no phantom membership and retains selection; retry succeeds. A second account's write to an owner's private playlist returns 404, leaving owner membership unchanged. |
| Scope | Pass | All writes and generated audio/database fixtures use the disposable FastAPI test root; the physical Pixel is untouched. |

## 2026-12-12 — V2 Chrome 1,000-track workflow and performance (`ed42e93`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 50/50; `git diff --check`. |
| Real Chrome/API 1,000-track workflow | Pass | `$env:UX_FIXTURE_COUNT='1000'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against generated WAV fixtures and isolated loopback FastAPI. It includes import, metadata repair/search, playback, playlists, three overlapping manual playlists (50 unique tracks), failed-write retry, a denied cross-account write, responsive layouts, no JavaScript exceptions, and no horizontal overflow. The bounded Library initially renders 200 of 1,000 rows. |
| Browser performance measurements | Pass | Same run, Windows 10.0.26300, Node 26.7, headless Chrome at 1366×768: Library navigation/render 41 ms; local artist query 6 ms; scrolling the final rendered row into view 2.6 ms; Select all matching across 1,001 remaining authorized tracks 14 ms. Timings use browser harness wall time except scroll, which is measured with `performance.now()` through the next animation frame. These are one run's observed timings, not guarantees. |
| Remaining scale coverage | Partial at that checkpoint | Android emulator already measured 1k/10k. Actual Chrome 10k stress was recorded in the following checkpoint. |

## 2026-12-12 — V2 rendered Chrome 10,000-track stress (`10958fc`)

| Check | Result | Evidence |
| --- | --- | --- |
| Real Chrome production-page stress | Pass | `$env:UX_CHROME_STRESS_COUNT='10000'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed on the actual FastAPI-served production page. A CDP-installed test-only fetch adapter expanded the isolated base library to exactly 10,000 logical synthetic tracks in the browser response; the generated rows were never written into the test database or audio store. It verifies a bounded 200-row initial render, query, scroll, Select all count 10,000 and no horizontal overflow. |
| Browser timings | Pass | Windows 10.0.26300, Node 26.7.0, headless Chrome 1366×768: initial Library 64 ms, query 11 ms, scroll 8.7 ms, Select all 55 ms. Timings are observed in this run only. |
| Visual review | Pass for captured state | `docs/V2_EVIDENCE/current/chrome-library-10k.png` visually inspected: compact bounded rows remain accessible and the selection toolbar remains within the viewport. |
| Fixture boundary | Note | This verifies production frontend behavior with a 10,000-record synthetic response over the real local FastAPI page; it does not measure server-side database serialization or a persisted 10k API fixture. |

## 2026-12-12 — Android 100-track Download all stop/resume checkpoint (`a8affb8`)

| Check | Result | Evidence |
| --- | --- | --- |
| Dedicated 100-track integrated workflow | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration -BulkDownloadTrackCount 100` — imported 100 distinct synthetic WAV files to a disposable HTTPS FastAPI server and exercised the production Android Download all flow on `emulator-5554`. The test pre-seeded one verified local item and temporarily blanked one track's client manifest, asserting 100 selected, 99 eligible, one already verified and one disclosed skip. A test-only OkHttp gate held the first new audio response; UI Automator requested stop-after-current, released the response and observed a clean stop. Download all resumed all eligible tracks, then the test restored the missing manifest and retried the final item. Independent `OfflineStore.localFile` checks verified all 100 hashes, byte sizes and per-account manual references, with 100 unique blobs. The temporary server, certificate, account, DB and synthetic media are removed. Latest rerun: `OK (1 test)` in 44.962 seconds. |
| Existing one-track integrated workflow | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — 1/1 passed at source `de7a121` (55.693 seconds). Verified Library Download all preflight/cancel, selected download, playlist-snapshot one-off download, Downloads Download all, local download removal, and swipe-left library removal while retaining server-managed audio. The swipe test asserts that it runs in the online Library with no selection active, then performs a fast UI Automator fling. |
| Android JVM/build regression | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\android\gradlew.bat -p .\android :app:testQaUnitTest :app:assembleDebug --offline --rerun-tasks --console=plain` — 86 QA JVM tests passed; debug APK SHA-256 `72FCE784C55127D62D6D4E368E8657B0E4AB17C1BD959187E292E57C81DA9A52`. |
| Full Android emulator instrumentation | Pass | `adb -s emulator-5554 shell am instrument -w -r com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — 41 cases, 0 failures; 6 expected assumption skips require the dedicated HTTPS or separate-process harnesses. The newly added offline-entry wait with visible UI diagnostics passed in the full suite after it had timed out once under suite load; its targeted rerun passed 1/1. |
| Scope and pending cases | Partial | Every device command was pinned to `emulator-5554`; physical Pixel untouched. Missing-manifest disclosure/skip and an already verified local item within the initial bulk operation are now covered. Playlist-reference overlap during bulk removal, batch process death, other collection scopes, final visual gates, and final acceptance remain open. |

## 2026-12-12 — Recheck Download all and swipe removal (`b81d67c`)

| Check | Result | Evidence |
| --- | --- | --- |
| Isolated Android integration | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 in 55.286 seconds on `emulator-5554`. It locates Download all on Downloads and Library, exercises preflight and hash-verified transfer, confirms the explicit left-swipe removal action, and verifies that the server-managed audio remains. |
| QA build and instrumentation | Pass | The guarded runner built/installed QA packages on `emulator-5554` and then ran the isolated HTTPS/UI Automator scenario. The first sandboxed attempt could not access the ADB server; rerunning the explicitly emulator-pinned script with approved device access succeeded. |
| Device safety | Pass | The integration script checks `ro.kernel.qemu`, fixes its serial to `emulator-5554`, and refuses to continue when that emulator is unavailable. No install or test command targeted the physical Pixel. |

## 2026-12-12 — Android Global Search recent queries (`c6bbcd5`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\android\gradlew.bat -p .\android :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 89 tests, 0 failures or skips; instrumentation source compiled and debug APK built. APK SHA-256: `53F2B0DBDA61419DDDF3D65C7ED1E5325AF2AFD24903642C7B93D21B90F80D95`. |
| Authenticated Android UI integration | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — 1/1 passed in 68.451 seconds on `emulator-5554`. UI Automator searches the synthetic track, reuses a saved query, individually removes a history item, clears all, returns to Library, then exercises Download all and left-swipe removal. The isolated backend confirms its managed audio remains after library removal. |
| Privacy and device scope | Pass | Search history is stored locally with a server/account-specific key and capped at eight distinct queries. All ADB installation and interaction ran on `emulator-5554`; the physical Pixel was not installed, contacted or changed. |

## 2026-12-12 — Website Global Search and Chrome fixture reliability (`7085aef`)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser unit and source checks | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 50/50; `git diff --check`. |
| Real Chrome/API workflow | Pass | `$env:UX_FIXTURE_COUNT='12'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against an isolated FastAPI server and synthetic WAV fixtures. It verifies the dedicated categorized Search page, track actions, artist Browse and return, playlist and personal-tag results, account-scoped recent-query reuse/remove/Clear all, and Home return, then continues the existing import, playback, playlist, statistics and responsive-layout smoke. Zero JavaScript exceptions; no desktop/mobile horizontal overflow. |
| Fixture and regression repair | Pass | The default 12-track fixture now seeds metadata, tags and the playlist rows required by existing search and mobile-detail checks. The playlist-assignment test derives its expected row count and available selection IDs from the current API library after the workflow intentionally removes one track, rather than assuming deleted IDs remain available. |
| Visual review | Pass for captured states | `docs/V2_EVIDENCE/current/desktop-global-search-results.png` and `mobile-global-search-results.png` were inspected at 1366×768 and 390×844. The mobile assertion retains category and track actions without horizontal overflow. Captures are ignored synthetic evidence. |
| Scope | Pass | All server state and WAVs were disposable. Android code was unchanged. No ADB commands or physical-device interaction occurred. |

## 2026-12-12 — Compact Android track rows (`bfdd4a0`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 89 QA JVM tests passed, 0 failures/skips; instrumentation source compiled; debug APK assembled. |
| HTTPS/UI Automator workflow | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554` with isolated synthetic HTTPS server. It verifies compact row labels/overflow, long-press selection, reversible favorite action, whole-library Download all preflight, selected download, playlist snapshot download, local removal, left-swipe confirmation and server-audio preservation. |
| Visual review | Pass for captured state | `docs/V2_EVIDENCE/current/android-library-compact-rows.png` captured in the authenticated synthetic Library at Android 17 `Pixel_9_Pro_XL` and visually inspected. One-track fixture only; long-title and dense populated-list visual review remain open. |
| Device safety and scope | Pass | All installs and UI actions used the runner's pinned `emulator-5554`; it checks `ro.kernel.qemu` and refuses a physical device. No physical phone was contacted or changed. Website C04, large text and long-title cases remain unverified. |
## 2026-12-12 — Android context action bottom sheets (`fc9c3cb`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 89 QA JVM tests passed, 0 failures/skips; instrumentation source compiled; debug APK assembled. |
| HTTPS/UI Automator workflow | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554`. It verifies compact row labels/overflow, context sheet bottom alignment and dismissal, favorite add/remove, long-press selection, Download all preflight/transfer, local download removal and confirmed library removal while retaining server audio. |
| Visual review | Pass for captured state | `docs/V2_EVIDENCE/current/android-track-actions-bottom-sheet.png` was captured from the authenticated synthetic Library at Android 17 `Pixel_9_Pro_XL` and visually inspected. The sheet is bottom-aligned and scrollable; Download and Remove from library entries sit below the initially visible actions and need a focused scroll assertion. |
| Scope | Partial | Track and selected-track Android menus use the shared bottom-sheet helper. Website context menus, authorization/undo review and remaining large-text/long-title cases are not closed by this checkpoint. The physical Pixel remains untouched. |

## 2026-12-12 — Android multi-playlist assignment and focused retry (`be7dc7d`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM tests and debug build | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 89 JVM tests passed; instrumentation Kotlin compiled; debug APK assembled. |
| Android emulator integration | Pass | From `android/`, `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 on `emulator-5554` with isolated HTTPS FastAPI and synthetic media. The workflow verifies row assignment, in-flow playlist creation, existing-membership skipping, persisted target memberships, a stale-target failure, and retry preselection of only the failed target; it also exercises Download all and safe library-only removal. |
| Visual review and scope | Pass | `docs/V2_EVIDENCE/current/android-playlist-multiselect-picker.png` visually inspected on Android 17 `Pixel_9_Pro_XL`. The physical Pixel was not contacted or modified. Website integration is covered by prior checkpoints; website visual review and Android entry points beyond the track row remain open. |

## 2026-12-12 — Android Home empty-state and settings navigation (`689ea95`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — 89 JVM tests passed, 0 failures/skips; instrumentation Kotlin compiled; debug APK assembled. |
| Android offline Home UI | Pass | After building/installing current QA APK through `android/scripts/verify_fastapi_android_integration.ps1 -SkipCoreIntegration`, `adb -s emulator-5554 shell am instrument -w -r -e class com.kevin.personalmusic.MainActivityUiTest com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — 7/7 passed, including large font, populated 120-track library, hidden empty Home collections, playlist creation/navigation and offline states. |
| Android online Home settings | Pass | The guarded isolated HTTPS/UI Automator journey passed 1/1 on `emulator-5554`; it opened Account → Customize Home and confirmed the saved layout editor. |
| Visual review and scope | Pass for captured state | The freshly extracted screenshot `docs/V2_EVIDENCE/current/qa-home-preview.png` was inspected from the rebuilt QA app. Empty Favorites and Recently played cards and the direct Home customization button are absent; populated Recently added and playlist content remain visible. Empty online onboarding, ordinary font, landscape and broader Home screen states remain pending. The physical Pixel was untouched. |

## 2026-12-12 — V2 regression checkpoint (`78682c0` source set)

| Check | Result | Evidence |
| --- | --- | --- |
| Python backend | Pass | `$env:MODE='local'; .\.venv\Scripts\python.exe -m unittest discover -s tests -q` — 99 tests passed, 0 failures, 1 environment-related Windows fixture skip. |
| Browser unit and source | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_ui_shell.js` — 50/50; `git diff --check`. |
| Rendered Chrome/API | Pass | `$env:UX_FIXTURE_COUNT='120'; $env:UX_SNAPSHOT_DIR='docs/V2_EVIDENCE/current'; node tests/browser_smoke.cjs` — passed against 120 synthetic tracks, 0 JavaScript exceptions, no measured overflow; verifies website playback, playlist assignment/retry/security, import, metadata, statistics, settings and responsive layouts. |
| Full Android instrumentation | Pass with harness assumptions | Guarded ADB invocation pinned to `emulator-5554` and verified `ro.kernel.qemu=1`; `am instrument -w -r` completed 41 cases with 0 failures. Dedicated HTTPS and 100-track batch cases require their explicit isolated backend arguments and are run separately by the guarded script. Physical Pixel untouched. |

## 2026-12-12 — Offline Android Global Search (`f1acca0`)

| Check | Result | Evidence |
| --- | --- | --- |
| QA variant and instrumentation build | Pass | From `android/`, `$env:JAVA_HOME='F:\android_studio\jbr'; .\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest --offline --console=plain` — both QA APK variants assembled. |
| Cached offline search UI | Pass | After guarded install on `emulator-5554`, `adb -s emulator-5554 shell am instrument -w -r -e class com.kevin.personalmusic.MainActivityUiTest#offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — 1/1 passed in 65.682s. With only the account-scoped 120-track snapshot available, Global Search found a cached track and cached manual playlist; the existing flow continued through tag/artist collection browsing, scroll retention and overlapping playlists. |
| Device scope | Pass | Explicit target was `emulator-5554`; `ro.kernel.qemu=1` was checked before APK installation. No physical phone, live library or network server was used. |

## 2026-12-12 — Offline Android album collection test correction (`6ae8905`)

| Check | Result | Evidence |
| --- | --- | --- |
| QA instrumentation build | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; $env:ANDROID_SERIAL='emulator-5554'; .\gradlew.bat :app:assembleQaAndroidTest --offline --console=plain` — instrumentation APK built successfully. |
| Offline collection UI journey | Pass | After installing the test APK only on `emulator-5554`, `adb -s emulator-5554 shell am instrument -w -e class 'com.kevin.personalmusic.MainActivityUiTest#offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags' com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner` — 1/1 passed in 72.533 s. The 120-track offline flow exercised cached global track/playlist search, tag and artist browsing, Album 00 detail, Favorites filtering, end-of-list reachability, scroll retention and overlapping playlists. |
| Failure diagnosis and visual review | Pass | Initial lookup used an exact `Browse Album 00` content description, but the rendered production group includes its artist (`Album 00 · Artist 00`). The capture `docs/V2_EVIDENCE/current/qa-offline-albums.png` showed the album groups rendered normally; the test now locates the accessible label by the `Browse Album 00` prefix. |
| Device scope | Pass | Before installation/testing the runner checked `adb -s emulator-5554 shell getprop ro.kernel.qemu` returned `1`. A connected physical Pixel was intentionally not targeted. |
| Download all request | Already implemented | The online Library and Downloads screens both expose **Download all songs** with the established hash-aware preflight and bounded transfer. The prior isolated integration evidence is recorded under `2026-12-12 — Recheck Download all and swipe removal`. No duplicate control was added. |

## 2026-12-12 — Android scoped collection actions and compact filters (`2dbbfae`)

| Check | Result | Evidence |
| --- | --- | --- |
| Android JVM/build regression | Pass | `$env:JAVA_HOME='F:\android_studio\jbr'; .\android\gradlew.bat -p .\android :app:testQaUnitTest :app:compileQaAndroidTestKotlin :app:assembleDebug --offline --console=plain` — succeeded; QA test result XML totals 89 tests, 0 failures/errors/skips; instrumentation sources compiled. Debug APK: `android/app/build/outputs/apk/debug/app-debug.apk`, SHA-256 `FE453CC66F62783661329EF1881E59DA141DD78EE597D2C691AC4A86AE88CE49`. |
| Online Android HTTPS/UI workflow | Pass | `pwsh.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File .\android\scripts\verify_fastapi_android_integration.ps1 -SkipCoreIntegration` — `AndroidLibrarySwipeIntegrationTest.downloadsScreenDownloadsAllAndLibraryRemovalKeepsServerAudio` passed 1/1 in 102.396 s on pinned `emulator-5554`. It verifies Library and Downloads Download all visibility, artist-scoped download preflight and playlist picker, successful synthetic hash-verified download, cancellation and server-media preservation after local removal. |
| Populated offline Library | Pass | `MainActivityUiTest#offlineShellBrowsesPopulated120TrackLibraryWithOverlappingPlaylistsAndTags` passed 1/1 after Filters moved on demand. Captures `qa-offline-library-compact.png`, `qa-offline-library-filters.png`, `qa-offline-artist-detail.png`, `qa-offline-albums.png`, `qa-offline-album-detail.png`, `qa-offline-tag-detail.png`, `qa-offline-favorites.png` are ignored synthetic emulator evidence under `docs/V2_EVIDENCE/current/`; compact Library, filter dialog and artist detail were visually inspected. |
| Scope | Partial | Source commit is pushed to `origin/ui/website-shell`; `main` untouched. Online bulk download is available only while connected, as streaming requires the authorized server; saved verified files remain playable offline. Physical Pixel remains untouched. |

## 2026-12-13 - PC shell keyboard focus sweep (f8add2d)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser and Node checks | Pass | node --check tests/browser_smoke.cjs; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75; git diff --check. |
| Real keyboard traversal | Pass for captured shell path | UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs - production Chrome traversed 24 real Tab stops on Home. Every visited focus target was on-screen and matched :focus-visible with a visible outline; the path reached global Search and Account. The full 120-track/API workflow passed with 0 JavaScript exceptions. |
| Visual evidence and limits | Pass for captured state | docs/V2_EVIDENCE/current/desktop-keyboard-focus-search.png was inspected and shows the keyboard focus ring around global Search. This closes only the sampled shell path; exhaustive control-by-control keyboard review and owner comparison against the interactive reference remain open. |

## 2026-12-13 - PC Global Search page header alignment (5362076)

| Check | Result | Evidence |
| --- | --- | --- |
| Browser and Node checks | Pass | node --check tests/browser_smoke.cjs; node --check static/ui-shell.js; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75; git diff --check. |
| Production Search composition | Pass | UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs - the isolated production Chrome/API workflow verified Back in the shared PageHeader action slot, one page title with no repeated panel heading, and the query field aligned to the page content grid; the complete 120-track workflow finished with 0 JavaScript exceptions. |
| Visual evidence | Pass for captured state | docs/V2_EVIDENCE/current/desktop-global-search-results.png was inspected. Search now uses the shared PageHeader title/subtitle and Back action, with query and categorized results aligned below. |

## 2026-12-13 - Refreshed sparse Home acceptance fixture (5362076)

| Check | Result | Evidence |
| --- | --- | --- |
| Sparse production Home | Pass | UX_FIXTURE_COUNT=50; UX_FIXTURE_PROFILE=sparse-home; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs - 50 tracks, 14 recently played, 0 favorites, 0 playlists, 49 unknown durations, and 4 long filename-style titles. Production Chrome verified vertical four-row previews within section bounds, no horizontal overflow, hidden empty sections, 3/3/2 quick-access columns at 1366/1920/390 widths, and panel open/closed states. |
| Visual review | Pass for captured states | Refreshed docs/V2_EVIDENCE/current/desktop-home-sparse-1366-panel-open-top.png, desktop-home-sparse-1920-panel-closed-top.png, and mobile-home-sparse-390-top.png were inspected. Long titles remain readable, unknown duration is explicit, empty Favorites/playlist sections are hidden, and the compact Rediscover band keeps Play/Browse together. |
| Scope | Pass | Disposable synthetic database and generated audio only. No live library or Android source was changed. |

## 2026-12-13 - PC cross-screen accessible-name audit (b43bdf4)

| Check | Result | Evidence |
| --- | --- | --- |
| Visible control names | Pass for audited states | UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs - production Chrome audited eight PC shell states: Home (65 and 59 visible controls), Search (62), Settings (118), Import (23), Playlists (538), Statistics (566), and Administration (518). Every visible control had a non-empty accessible name; the Library table's separate 608-control audit also found none missing. |
| Browser regressions | Pass | node --check tests/browser_smoke.cjs; node --check static/ui-shell.js; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75; full 120-track production Chrome/API workflow passed with 0 JavaScript exceptions. |
| Limits | Partial | This audit checks visible accessible names, not exhaustive screen-reader announcements or keyboard focus order on every control. The real 24-stop Home Tab path is separately verified; cross-screen owner visual acceptance remains pending. |

## 2026-12-13 - PC cross-screen keyboard focus sample (0e4febb)

| Check | Result | Evidence |
| --- | --- | --- |
| Screen focus paths | Pass for sampled paths | UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. Production Chrome sent 16 real Tab stops each on Search, Settings, Import, Playlists, Statistics and Administration. Every reached control showed a visible focus ring and stayed on-screen; 15/16 controls were reached on Import and Statistics, 16/16 on the other four. The existing separate Home 24-stop check still reaches global Search and Account. |
| Browser regressions | Pass | node --check tests/browser_smoke.cjs; node --check static/ui-shell.js; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75; full 120-track production Chrome/API workflow passed with 0 JavaScript exceptions. |
| Limits | Partial | This is sampled keyboard traversal, not a control-by-control audit. It does not replace screen-reader testing or owner visual comparison with the interactive reference. |

## 2026-12-13 - PC configured-folder Import workflow (8d48755)

| Check | Result | Evidence |
| --- | --- | --- |
| Configured server folder | Pass | UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. The isolated FastAPI server exposed a synthetic configured import root to the administrator account. Production Chrome scanned one generated WAV through the Import screen; the track appeared in the authenticated catalog and the original source bytes remained unchanged. |
| Browser and Node regressions | Pass | Full 120-track production Chrome/API workflow passed with 0 JavaScript exceptions; the cross-screen accessible-name and sampled keyboard-focus checks passed. node --check tests/browser_smoke.cjs; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75. |
| Sparse Home regression | Pass | UX_FIXTURE_COUNT=50; UX_FIXTURE_PROFILE=sparse-home; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. Desktop 1366x768 and 1920x1080 with panel open/closed and phone-width 390x844 passed row bounds, quick-access columns, hidden empty sections and no horizontal overflow; refreshed captures inspected. |
| Limits | Partial | Native OS directory chooser interaction, remaining codec matrix, concurrent import faults, full PC keyboard/screen-reader review and owner visual acceptance against the interactive reference remain open. |

## 2026-12-13 - Brave production PC verification (58f61eb)

| Check | Result | Evidence |
| --- | --- | --- |
| 120-track production workflow | Pass | BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. Brave reported its executable as brave.exe, completed the integrated API/browser workflow, including partial-success Import retry and configured server-folder Import with original-source preservation, passed eight visible-name states and six 16-stop keyboard focus samples, and recorded 0 JavaScript exceptions. |
| Node regressions | Pass | node --check tests/browser_smoke.cjs; node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js - 75/75. |
| Sparse Home visual fixture | Pass | BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=50; UX_FIXTURE_PROFILE=sparse-home; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. Passed 1366x768 and 1920x1080 with inspector open/closed and 390x844; refreshed Home captures were inspected. Vertical previews, 3/3/2 shortcut columns, hidden empty sections and no horizontal page overflow passed. |
| Limits | Partial | Native OS folder selection remains unverified; the folder chooser opened in Brave, but the computer-use window handle became unavailable before the synthetic folder could be selected. Direct approved-reference comparison and full owner visual acceptance remain open. |

## 2026-12-13 - Brave 10,000-track Library performance (58f61eb)

| Check | Result | Evidence |
| --- | --- | --- |
| Production Library stress | Pass | BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_CHROME_STRESS_COUNT=10000; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs. Headless Brave against the isolated FastAPI page and a client-injected logical library rendered 200 initial rows in 72 ms, queried locally in 8 ms, scrolled in 5.8 ms and selected all 10,000 tracks in 59 ms; no horizontal overflow. The 10k synthetic records were not persisted in the backend. |
| Visual review | Pass for captured state | `docs/V2_EVIDENCE/current/chrome-library-10k.png` was inspected; all 10,000 tracks are selected while row rendering stays bounded and the page has no horizontal overflow. |

## 2026-12-13 - Brave PC Library reference alignment

| Check | Result | Evidence |
| --- | --- | --- |
| Library composition | Pass for the compared state | Compared attached approved PC Library reference image #1 with `docs/V2_EVIDENCE/current/desktop-library-compact.png`. Browse modes now occupy a dedicated row; the default track view suppresses the duplicate Songs heading; Play all, Shuffle, local Find, Filter and Select share one action row. Sorting, quick filters, collection scope, column visibility and advanced rules remain available from the Filter disclosure. |
| 120-track production workflow | Pass | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs`. Brave passed the complete isolated production browser/API flow with 0 JavaScript exceptions, including Library action row/disclosure geometry, Shuffle queuing all 128 visible tracks exactly once, sort/column reload persistence, Search back-state, Import retry and configured-folder source preservation. Compact desktop retained at least 12 visible rows and no horizontal overflow. |
| Frontend regression suite | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` - 75/75. |
| Limits | Partial | This compares the supplied Library reference image and one production state. U01-U04, remaining screens, exhaustive accessibility, direct interactive-reference access, native Android pairing and consolidated candidate requirements remain open. No Android work was started. |

## 2026-12-13 - Brave Library stress after toolbar alignment

| Check | Result | Evidence |
| --- | --- | --- |
| 10,000-track logical-library stress | Pass | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_LIBRARY_STRESS_COUNT=10000; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs`. Brave rendered 200 initial rows in 69 ms, queried in 8 ms, scrolled in 8.4 ms and selected all 10,000 in 59 ms with no overflow. The fixture was client-injected and not persisted. Refreshed `brave-library-10k.png` was inspected. |

## 2026-12-13 - Brave PC reference composition follow-up

| Check | Result | Evidence |
| --- | --- | --- |
| Supplied PC reference comparison | Pass for compared states | Compared attached approved images #1-#4 with fresh production captures: `desktop-library-compact.png`, `desktop-home-sparse-1366-panel-open-top.png`, `desktop-playlists-grid.png`, and `desktop-settings-overview.png`. Corrected Library row hierarchy, Home's content-width shortcuts, playlist header/cards, and Settings subtitle. The rest of the approved PC/interactive states and native family comparison remain open. |
| Sparse 50-track Home | Pass | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=50; UX_FIXTURE_PROFILE=sparse-home; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs`. Brave verified 14 recently played, 0 favorites, 0 playlists and 49 unknown durations. Grid columns followed central content width: 2 at 815px, 4 above 1050px, 2 at 366px. Four vertical rows per populated section, long-title reachability, empty-section hiding, and no overflow passed at desktop panel open/closed and phone web widths. Refreshed captures were inspected. |
| 120-track production workflow | Pass | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs`. Full isolated browser/API workflow passed with 0 JavaScript exceptions, including playlist grid and Filter menu assertions, responsive mobile screens, and Shuffle queueing each of 128 visible playable tracks exactly once. |
| Frontend regression suite | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` - 75/75. |
| Limits | Partial | Supplied stills cover four states, not the entire reference. U01-U04, remaining PC workflows/accessibility, direct interactive-reference access and the later authorized Android phase remain open. |

## 2026-12-13 - Current-source Brave PC production rerun (5cf80b4; code 3ecc36a)

| Check | Result | Evidence |
| --- | --- | --- |
| Integrated production workflow | Pass | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs` ran at repository HEAD `5cf80b4` (latest PC code `3ecc36a`). Brave completed the 120-track isolated FastAPI workflow with 0 JavaScript exceptions, including partial-success Import retry, configured-folder Import with source preservation, playlist assignment, playback/effects, settings, statistics and responsive web checks. Library Shuffle queued 128 visible playable tracks exactly once and stopped. No Chrome session was opened.
| Accessible names and focus sample | Pass for sampled states | Eight visible-control audits found no missing accessible names: counts 65, 59, 62, 118, 25, 532, 566 and 518. Six 16-stop focus samples kept focus visible for every reached control; Import reached 15/16, the other screens 16/16. The 120-track Library audit found no missing names among 610 controls.
| Frontend regressions | Pass | `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` - 75/75; `git diff --check` passed.
| Remaining limits | Partial | This rerun does not close exhaustive keyboard/screen-reader review, all PC reference states, the inaccessible interactive reference, Android pairing or consolidated candidate gates. |

## 2026-12-13 - Brave PC keyboard focus audit correction (721a56c)

| Check | Result | Evidence |
| --- | --- | --- |
| Reachable keyboard controls | Pass for sampled paths | `BRAVE_PATH=C:\Users\kevin\AppData\Local\BraveSoftware\Brave-Browser\Application\brave.exe; UX_FIXTURE_COUNT=120; UX_SNAPSHOT_DIR=docs/V2_EVIDENCE/current; node tests/browser_smoke.cjs` - at source `721a56c`, Search, Settings, Import, Playlists, Statistics and Administration each exposed 16 reachable controls with visible on-screen focus. Import required 17 key events because the first BODY focus event resets from the document body and is excluded; all 16 actual controls were focused successfully. |
| Browser and Node regressions | Pass | Full 120-track Brave production workflow completed with 0 JavaScript exceptions. `node --check tests/browser_smoke.cjs`; `node --test tests/test_audio_tags.js tests/test_browser_audio.js tests/test_ui_shell.js` - 75/75; `git diff --check` passed. |
| Scope | Partial | This improves the browser audit's control count; it does not close exhaustive keyboard/screen-reader review, all PC reference states, Android, or consolidated candidate gates. |
