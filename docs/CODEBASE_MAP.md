# Codebase map

Navigation aid based on the `ui/website-shell` implementation (2026-12-10), incorporating the ownership map from merged PR #1. Start with `ROADMAP.md`, `STATUS.md` and `VERIFICATION.md`. Keep the working application and extract cohesive modules only when an approved milestone needs them.

## Ownership and entry points

| Area | Source | Relevant checks |
| --- | --- | --- |
| Server entry, HTTP routes, compatibility adapter | `main.py`; `_build_app`, `AuthService`, `CatalogService`, `UserLibraryService`, `StreamingService` | `tests/test_api_compat.py`, `tests/test_arch_foundation.py` |
| Persistence, migration, catalog and media | `database.py`; initialization, import, state, SHA-256 media attribution, storage quotas and serialized import reservations | `tests/test_database_migrations.py`, `tests/test_accounts_and_access.py`, `tests/test_storage_management.py` |
| Authentication and authorization | `security.py`, `database.py`, auth middleware in `main.py` | `tests/test_accounts_and_access.py` |
| Runtime and storage configuration | `config.py`, `.env.example`, `start_music_library.cmd` | `tests/test_arch_foundation.py` |
| Browser player and optional Web Audio effects | `templates/library.html`, `static/browser-audio.js`, `static/style.css` | `tests/test_browser_audio.js`, `tests/test_ui_shell.js`, rendered `tests/browser_smoke.cjs` |
| Legacy JSON CLI helper | `playlist_manager.py` | not the active persistence layer |
| Android screen, queue construction and interaction | `android/app/src/main/java/com/kevin/personalmusic/MainActivity.kt` | Android UI tests |
| Android Home shortcut, section presentation and rule customization | `MainActivity.kt`, `HomeRuleDraft.kt`, `HomeSectionSelection.kt`, `HomeShortcutSelection.kt`, `HomeSectionPresentation.kt`, `ServerApi.kt`, `/api/preferences` in `main.py` | `AndroidUiTest.kt`, `HomeShortcutSelectionTest.kt`, `HomeSectionPresentationTest.kt`; `tests/test_smart_playlists_and_tags.py` |
| Android smart-playlist editor and rule policy | `NativeSmartRuleEditorDialog.kt`, `RuleEditorModel.kt` in the Android package | `AndroidUiTest.kt`; backend smart-playlist contract tests |
| Android Library filtering and browse policy | `LibraryBrowserModel.kt` in the Android package | `AndroidUiTest.kt`; backend library-rule contract tests |
| Android Global Search matching | `GlobalSearchModel.kt` in the Android package | `AndroidUiTest.kt` |
| Android Statistics presentation policy | `StatisticsPresentationModel.kt` in the Android package | `AndroidUiTest.kt`; backend stats period contract tests |
| Android own-account storage summary | `StorageUsagePresentation.kt`, `MainActivity.kt`, `/api/storage` via `ServerApi.kt` | `StorageUsagePresentationTest.kt`, authenticated HTTPS test in `ServerApiIntegrationTest.kt` |
| Android playback, crossfade, five-band PCM equalizer and normalization | `PlaybackService.kt`, `PlaybackRenderersFactory.kt`, `CrossfadePolicy.kt`, `EqualizerPolicy.kt`, `EqualizerAudioProcessor.kt`, `AudioSettingsStore.kt`, `LoudnessNormalization.kt` in the same package | `AndroidUiTest.kt`; Media3/session and generated-audio instrumentation; physical audio acceptance |
| Android API, parsing, test client construction and transfer requests | `ServerApi.kt` (`ServerApiProvider` defaults to normal trust; the integration test supplies trust for its one disposable certificate), `ResumableDownload.kt` | parser, HTTP contract, native sign-in/API journey and OkHttp range-resume integration tests |
| Android credentials | `SecureStore.kt` | Keystore/device tests |
| Android offline database and blobs | `OfflineStore.kt` (SQLite v4 cached metadata, hash-addressed audio and references), `OfflineSyncLocks.kt`, `OfflineBlobRecoveryPolicy` | `OfflineStoreIntegrationTest.kt` covers metadata round-trip and v3 migration; `MainActivityUiTest.kt` covers the populated 120-track/overlapping-playlist UI; `OfflineReferencePolicyTest.kt`, `OfflineRecoveryTest.kt`, transfer integration tests; `verify_process_crash_recovery.ps1` and `verify_transfer_process_death.ps1` exercise separate-process recovery on the pinned AVD |
| Periodic Android synchronization | `PlaylistSyncWorker.kt` | WorkManager tests |

## API boundaries to preserve

- `/api/health`, `/api/contract-version`: service discovery and contract.
- `/auth/setup`, `/auth/login`, `/auth/logout`, `/auth/sessions`: account/session lifecycle.
- `/api/users`, `/api/collections`, `/api/devices`, `/api/playback-sessions`: access and device management.
- `/api/library`, `/api/library/import`, `/api/library/import-roots`, `/api/library/import-folders/{root_id}`: catalog and imports.
- `/api/storage`, `/api/storage/limits`: per-account storage allowance and administrator storage management; backend quotas apply to both import routes above.
- `/library/song/{video_id}`, `/library/artwork/{video_id}`: authorized media and song range requests.
- `/api/local-playlists`, `/api/playlists`: playlist management.
- `/api/listening-events`, `/api/stats`: listening history and statistics.

Legacy parameter names may use `video_id` even though local track identities are independent. Do not remove the compatibility contract merely to rename identifiers; check browser and Android callers before altering an endpoint. Keep authorization enforcement server-side.

## Targeted structural improvements

1. Establish missing automated checks before moving production code. Keep `main:app` stable.
2. Extract cohesive, independently testable code from `main.py` only when relevant milestones require it. Candidate seams include audio inspection/import, streaming, authentication/session handling and library/playlist operations. Preserve route behavior and compatibility adapters.
3. Move inline browser JavaScript into static modules when touching those workflows; preserve playback across navigation and validate actual scripts rather than assuming `static/app.js` exists.
4. Keep SQLite migrations sequential and backward compatible. Do not split `database.py` for aesthetics; isolate queries when there is a tested reason.
5. Extract Android queue selection, offline reference accounting, parsing and sync decisions into testable units where practical. Preserve Media3 playback ownership and app-private credential storage.

No wholesale rewrite, directory churn, framework migration or speculative redesign. Structural changes must serve the approved roadmap and have regression coverage.

## Protected local state

Never commit `.env`, live databases, music, backup archives, session credentials, `local.properties`, generated APK/build outputs or local SDK configuration. Use temporary data roots and generated audio for tests. Do not use personal playlists as test fixtures. Preserve the original migration JSON and M0 recovery manifest.
