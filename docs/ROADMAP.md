# PERSONAL MUSIC PLATFORM — MASTER DEVELOPMENT ROADMAP

> **Active goal (2026-12-12): V2 UX & QoL.** See [approved V2 specification](MUSIC_LIBRARY_V2_UX_QOL_SPEC.md) and [mandatory implementation/acceptance contract](V2_ACCEPTANCE.md). These supersede conflicting V1 UX layouts and old stopping criteria. The roadmap below remains the architectural/history reference; prior M4–M9 implementation completion does not close V2. Continue through V2 hard gates before consolidated physical acceptance.

## 1. Project context

**Existing workspace:**
`F:\PRG\tiny_tools\spotify-to-youtube-playlist-converter`

**Existing repository:**
https://github.com/KevinRabbe/spotify-to-youtube-playlist-converter

The existing application is a functional Python/FastAPI-based music player with a browser interface, local audio storage, playlists, playback queues, favorites, listening statistics and external downloading functionality.

The objective is to transform this existing application into a dedicated personal music platform.

This is a non-commercial project intended for personal use and a small number of trusted users.

## 2. Project vision

A self-hosted, personal music platform with a feature-rich audio player, centralized music management, multi-device streaming and offline synchronization, without subscriptions or dependence on external music services.

The PC hosts the music server. Users can access their music through the browser-based player and, eventually, a dedicated mobile application.

The application must support independent simultaneous playback across users and devices.

## 3. Development principles

- Preserve working functionality wherever practical.
- Refactor existing code instead of unnecessarily rebuilding the application.
- Keep FastAPI as the backend.
- Preserve the browser-based desktop interface.
- Build a dedicated mobile application after establishing the core server architecture.
- Prioritize mobile streaming and offline playback over advanced library features.
- Do not introduce unapproved features.
- Do not copy Spotify's visual identity.
- Improve actual workflows instead of merely changing visual styling.
- Prefer reusable, configurable systems over hardcoded functionality.
- Keep dependencies and architectural complexity proportionate to a personal application.
- Use automated tests as a normal part of implementation: Python, browser, Gradle/JVM, Android instrumentation/UI automation, API integration, ADB/logcat, media-session inspection, controlled network faults, and database/filesystem integrity checks where relevant.
- Codex owns implementation, debugging, test setup, integration testing and regression testing. The owner is not the routine QA operator.
- Do not interrupt the owner for checks that can reasonably be automated, repeat a manual reproduction without new diagnostic evidence, or install speculative fixes before investigating the cause.
- Keep physical-device checks in one consolidated acceptance list. Distinguish implemented, automatically verified and manually verified functionality; never mark pending work as passed.
- Continue independent approved work when a human-only check is pending. A physical acceptance gate may be deferred only when the owner is unavailable and has explicitly approved that temporary exception; actual implementation failures, security defects and data-integrity problems still block dependent work.
- Do not introduce commercial release processes or excessive QA bureaucracy.
- Never sacrifice music files, playlists or existing user data during migration.

## 4. Non-negotiable architectural requirements

### Centralized music storage

Each byte-identical audio file must exist only once within each managed storage location.

Multiple playlists, favorites, users and libraries may reference the same physical file.

Import behavior:

- Calculate a file hash to detect exact duplicates.
- Reuse existing files when an exact duplicate is found.
- Detect filename conflicts.
- Allow the user to keep or skip different files with identical filenames.
- Never silently delete or overwrite different recordings.
- Do not implement acoustic fingerprinting or complicated audio similarity systems.

Apply the same deduplication principles to future mobile offline storage.

### Multi-user support

Support multiple locally managed accounts.

Each user must have independent:

- Playlists.
- Favorites.
- Listening history.
- Listening statistics.
- Personal library access.
- Interface preferences.
- Custom tags when implemented.

Support private and shared music collections without creating redundant physical audio files.

### Permissions

Two account roles are sufficient:

**Administrator**

- Server configuration.
- User creation and management.
- Shared library management.
- Authorized permanent file deletion.
- All regular user functionality.

**Regular user**

- Access authorized music.
- Manage personal playlists and favorites.
- Import music into authorized collections.
- Manage personal listening preferences.
- Synchronize music to personal devices.

Authorization must be enforced by the backend, not merely by hiding interface controls.

### Independent playback

Playback state must be independent per device or playback session.

Starting, pausing, seeking or skipping a track on one device must not interrupt another user's playback.

Queues, volume, playback position and device-specific audio settings must remain independent.

### Data safety

- Separate logical track records from physical audio storage.
- Use stable track identifiers independent of Spotify and YouTube.
- Use transactional persistent storage.
- Protect existing files during imports and migrations.
- Removing a song from a playlist must never delete its physical audio file.
- Removing a personal library reference must not affect other users.
- Physical deletion requires explicit authorization and reference checks.

---

# PHASE 1 — CORE PLATFORM

## M0 — Preserve and establish the existing baseline

**Objective:** Protect the existing project and establish its actual working state before making changes.

### Implementation

1. Inspect the complete local repository, including uncommitted changes and untracked source files.
2. Identify existing application components, dependencies, storage formats, API endpoints and implemented features.
3. Create a recoverable source-code checkpoint.
4. Back up existing library metadata, playlists, configuration and listening statistics.
5. Protect existing audio files and establish a recovery strategy before performing any migration.
6. Ensure credentials, local music, virtual environments and generated files are excluded from Git.
7. Launch the existing application.
8. Execute the existing automated tests.
9. Document existing failures separately from newly introduced regressions.

### Completion criteria

- Existing source code is recoverable.
- Existing music and library data are protected.
- The application can be launched.
- Current functionality and known issues are documented.
- A baseline test result exists.

Do not proceed with destructive modifications before completing this milestone.

## M1 — Remove external downloader functionality

**Objective:** Convert the existing application into a dedicated music player without breaking its existing library.

### Remove

- Spotify scraping and API integration.
- Spotify playlist conversion.
- YouTube downloading.
- YouTube search and matching.
- External download jobs.
- Download retries and redownload workflows.
- Downloader-specific authentication.
- Unnecessary downloader dependencies.
- Conversion-specific interface elements.

### Preserve

- Existing audio files.
- Existing playlists and favorites.
- Playback controls.
- Queue functionality.
- Library management.
- Listening statistics.
- Relevant keyboard shortcuts.
- LAN streaming.
- Existing useful application settings.

Replace downloader-specific errors and terminology with appropriate local music management behavior.

### Completion criteria

- No external downloading or conversion functionality remains active.
- The existing music collection is playable.
- Existing playlists and favorites remain accessible.
- The application no longer requires Spotify or YouTube credentials.
- No existing music is deleted.
- Relevant regression tests pass.

## M2 — Server architecture and persistent data

**Objective:** Establish a reliable foundation for multiple users, devices and future offline synchronization.

### Implementation

- Retain FastAPI.
- Migrate relevant JSON-based persistent data to SQLite.
- Introduce versioned database migrations.
- Introduce stable local track identifiers.
- Separate physical audio files from logical library references.
- Implement centralized deduplicated storage.
- Implement user accounts and secure authentication.
- Implement administrator and regular-user permissions.
- Implement private and shared library access.
- Associate personal playlists, favorites and listening events with their respective users.
- Separate playback sessions by device.
- Establish a versioned API suitable for browser and mobile clients.
- Separate backend responsibilities into maintainable modules.
- Introduce stable identifiers and modification tracking suitable for future synchronization.
- Preserve existing listening statistics and migrate existing personal data into the initial administrator account.

### Completion criteria

- Existing library data is successfully migrated.
- Repeated imports of identical files do not create additional physical copies.
- Two users can maintain independent playlists and favorites.
- Users cannot access unauthorized private collections.
- Two devices can play different tracks simultaneously.
- Database changes remain consistent after application restarts.
- Migration and authorization tests pass.

## M3 — Core player and practical interface improvements

**Objective:** Establish a reliable everyday music player before implementing mobile access.

### Audio playback

- Reliable play, pause, stop, seek, next and previous controls.
- Persistent playback queue.
- Queue reordering.
- Standard shuffle and repeat.
- Reliable playback position handling.
- Correct track duration and playback progress.
- Graceful handling of missing, unsupported or corrupted audio files.
- Preserve original audio quality during compatible direct playback.

### Library

- Import local music files.
- Import and scan configured music folders.
- Extract standard audio metadata.
- Extract embedded album artwork.
- Support common audio formats.
- Search, sort and filter the music library.
- Support basic track and metadata management.
- Handle missing files without deleting unrelated library data.

### Manual playlists

- Create, rename and delete playlists.
- Add and remove tracks.
- Reorder tracks.
- Support multiple track selection.
- Provide convenient playlist creation and editing workflows.
- Maintain personal favorites.

### Interface

Improve the existing interface incrementally.

- Preserve the persistent playback bar.
- Retain a practical navigation structure.
- Improve layout, spacing and visual hierarchy.
- Provide a functional Home page.
- Provide a dedicated Library page.
- Provide accessible playlist management.
- Provide settings and account management.
- Maintain playback when navigating between pages.
- Support responsive browser layouts.

Do not perform an unrestricted visual redesign. Establish coherent reusable interface components and preserve approved functionality.

### Completion criteria

- The application can be used as an everyday PC music player.
- Importing and organizing local music is convenient.
- Manual playlist management is reliable.
- Playback remains uninterrupted during normal navigation.
- Multiple users and devices operate independently.
- Core player regression tests pass.

---

# PHASE 2 — MUSIC ANYWHERE

This phase has priority over smart playlists, custom tags, advanced statistics and other optional desktop improvements.

## M4 — Secure remote access

**Objective:** Enable access to the music server outside the home network.

### Implementation

- Establish secure remote connectivity.
- Prefer an appropriately secured private network or VPN-based approach for the initial personal deployment.
- Do not expose an unsecured FastAPI development server directly to the internet.
- Enforce authenticated access to music, artwork and library information.
- Apply library permissions consistently to streaming and file-transfer endpoints.
- Support reliable HTTP range requests.
- Handle interrupted connections and reconnection.
- Establish server connection configuration for future mobile clients.
- Document the required Windows server setup.

### Completion criteria

- The browser player works on another device within the local network.
- Authorized devices can access the server from an external network.
- Unauthorized requests cannot access music or private library data.
- Multiple simultaneous streams work independently.
- Seeking works during remote playback.

The server must remain running and reachable for remote streaming.

## M5 — Dedicated mobile application

**Objective:** Provide a proper mobile listening experience independent of the browser.

Approved stack: Android-first native Kotlin app using AndroidX Media3. iOS and cross-platform frameworks are out of scope unless the project direction changes.

### Implementation

- Connect to the personal music server.
- Authenticate using the existing user account.
- Display authorized music collections.
- Browse and search songs.
- Browse personal playlists and favorites.
- Stream audio from the server.
- Support independent mobile playback queues.
- Support background audio playback.
- Support lock-screen media controls.
- Support Bluetooth media controls.
- Handle interrupted connections and playback errors.
- Provide a mobile-appropriate interface.
- Reuse the existing server API.

### Completion criteria

- Music can be streamed from the PC to the phone.
- Playback continues when the phone screen is locked.
- Standard mobile media controls work.
- The mobile application does not interfere with PC playback.
- Separate accounts retain separate personal data.

### Approved Android UI redesign progress

The approved native redesign in [`ANDROID_UI_UX_SPEC.md`](ANDROID_UI_UX_SPEC.md) is being implemented in Kotlin with the existing Media3 service and API. The current shell provides Home, Library, Playlists, Downloads and Account destinations, a persistent playback dock, an expanded Now Playing screen with seek/repeat controls and a device-local playback volume slider, a queue workspace for play/remove/reorder/clear-upcoming actions, saved-session reconnect, device-storage verification, global search across tracks, artists, albums and playlists, authenticated Statistics with 30-day, 12-month and all-time activity windows plus selectable listening metrics, account-scoped Home section selection/reordering with playable smart-playlist cards, Library tracks/artists/albums/tags modes with authorized collection scope, quick and shared-rule filters, sorting, contextual per-track actions and multi-select operations, a native manual-playlist builder for create/add/reorder/remove/rename/play, and a native smart-playlist rule editor for nested AND/OR conditions, exclusions, sorting and result limits. The smart-playlist screen supports account-authenticated create/update/pin/delete operations using the existing server schema. Android count labels now use singular/plural forms across Home, Library, playlists, downloads, statistics and queue summaries; the Home overview labels are asserted by emulator UI automation. The volume slider is tested against the active MediaSession and stores an app-local device preference. This is a partial UI foundation, not completion of M5 or the full redesign. Home collection rule editing is implemented. Statistics now renders accessible per-day/per-month bars for the selected metric and fills missing calendar buckets with zeroes; the manual playlist editor provides previews that restore the queue, position and modes without recording preview listens. The playlist builder keeps its two-workspace tabs in portrait and presents Available and Playlist side by side in landscape/tablet width; its query, selected tracks and editor are restored across orientation changes. UI Automator verifies both layouts and the restored draft. UI Automator also checks that visible actionable controls have accessible names across Home, Library, playlist overview/detail, Downloads and Account; the compact player and Now Playing seek bars expose the label “Track position.” Responsive layout, accessibility and visual acceptance remain in scope. Lock-screen media controls are verified on the Android 17 emulator; physical-device acceptance remains pending. See `STATUS.md` and `VERIFICATION.md` for current evidence.

## M6 — Offline music and synchronization

**Objective:** Allow mobile music playback without an active server or internet connection.

### Implementation

- Download individual tracks from the personal server.
- Download entire playlists.
- Maintain deduplicated local audio storage.
- Track offline availability.
- Prefer local audio files when available.
- Support automatic synchronization of selected playlists.
- Provide a Wi-Fi-only synchronization option.
- Resume interrupted transfers where practical.
- Display synchronization progress and failures.
- Verify completed file transfers.
- Reconcile app-private final audio blobs left unreferenced by a process crash without deleting resumable partial transfers.
- Serialize per-account playlist sync with playlist-sync selection changes so a stale in-flight sync cannot undo a removal.
- Store necessary metadata and artwork locally, including favorites, personal tags and play/skip history fields required for offline library organization and intelligent shuffle.
- Preserve offline access when the PC is switched off.
- Synchronize supported personal changes after reconnecting.
- Record offline listening events and synchronize them without counting events twice.
- Allow removal of offline files without deleting server originals.

If a song belongs to multiple synchronized playlists, download and store it only once.

Removing a playlist from offline synchronization must not remove songs still required by another synchronized playlist.

### Completion criteria

- Downloaded music plays in airplane mode.
- Downloaded music plays while the server is switched off.
- Overlapping playlists do not create duplicate files.
- Interrupted transfers recover safely.
- Playlist changes synchronize correctly.
- Offline listening events synchronize without duplication.
- Removing offline content does not affect the original server collection.

**Primary project target reached: reliable personal music playback on PC and mobile, both online and offline.**

---

# PHASE 3 — ADVANCED PLAYER FUNCTIONALITY

## M7 — Advanced audio playback

**Objective:** Improve listening quality and playback control.

### Implementation

- Gapless playback.
- Configurable crossfade.
- Equalizer with configurable settings.
- Volume normalization.
- Improved shuffle behavior.
- Configurable intelligent shuffle.

Intelligent shuffle should support reusable, configurable rules such as:

- Avoid unnecessary repeated songs.
- Avoid consecutive songs from the same artist where practical.
- Favor selected favorites.
- Prioritize less recently played music.
- Reduce the likelihood of frequently skipped tracks.

Settings must be optional and understandable.

Verify actual browser and mobile audio capabilities before choosing an implementation. Do not claim gapless playback, normalization or other audio capabilities without validating their behavior.

### Completion criteria

- Advanced audio settings work reliably on supported clients.
- Users can disable optional audio processing.
- Shuffle avoids unintended repetition.
- Existing playback reliability is preserved.

Current Android progress (updated 2026-12-11): the configurable five-band equalizer is now a decoded-PCM filter pipeline, not a device-dependent output effect. Its 60/250/1,000/4,000/16,000 Hz peaking controls and four presets are stored per device and applied consistently to active and crossfade players. JVM signal tests verify PCM16 and interleaved float/stereo processing; Android 17 AVD integration decodes a 60 Hz bass fixture and a 1,000 Hz mid fixture through the production renderer, verifying the bass boost raises the captured RMS ratio above 2.5. This confirms application-side sample processing before Android's output path, not acoustic or subjective quality. Optional track loudness normalization is implemented after equalization and is off by default. It targets -18 dBFS RMS with smoothed gain bounded from 0.25x to 4x, and a per-device Audio Settings control persists the choice. A reusable JVM policy test covers quiet/loud gain bounds; an Android 17 AVD integration test decodes generated quiet and loud WAVs through the production renderer factory and verifies their steady-state RMS ratio falls between 0.70 and 1.30. These captures are before Android's output device, so final acoustic acceptance remains pending. The Now Playing volume slider persists the device's master volume while PlaybackService owns the effective player volumes during a fade. Android crossfade is configurable from Off to 8 seconds in one-second steps; a second Media3 player preloads the next queue item and applies an equal-power ramp before transferring the MediaSession to the incoming player. The Android 17 AVD integration test uses generated 440 Hz, 660 Hz and 550 Hz WAVs and verifies the outgoing volume ramp, a 1,948 ms overlap, successful MediaSession handoff at 1,796 ms into the selected next track, and preservation of shuffle/repeat modes. A separate UI Automator assertion changes the accessible duration control and verifies its saved value. An additional production MediaSession test serves three generated WAV tracks over isolated HTTPS and verifies the standby player fetches the shuffled successor before handoff, the outgoing fade is observed, and master volume/repeat/shuffle state survive the remote-to-remote transition. The same AVD verifies a production MediaSession playlist transition without returning to BUFFERING and decoded PCM continuity for two generated local tracks through the shared renderer factory: the captured 16 kHz mono signal changes from 440 Hz to 660 Hz near the two-second boundary, with no silent 10 ms windows within 100 ms of that boundary. The PCM capture occurs before Android's output device and does not prove acoustic gaplessness. M7 remains partial pending physical audio acceptance and broader real-world playback review.

Current browser progress (updated 2026-12-11): Chrome's same-origin Web Audio path now provides five configurable peaking bands (60/250/1,000/4,000/16,000 Hz, ±12 dB), Flat/Bass/Vocal/Treble presets, and optional per-track RMS normalization targeting -18 dBFS with gain bounded from 0.25x to 4x. Settings are account-scoped to this browser and default off; unsupported Web Audio leaves ordinary streaming playback available. Unit tests cover settings bounds, band/Nyquist behavior, graph construction, normalization response, reset and fallback. Browser crossfade is configurable from Off to 8 seconds, defaults Off, preloads the next authorized server stream and uses a two-element equal-power fade with queue-safe handoff; it does not create permanent offline downloads. Chrome integration coverage verifies the incoming stream is already playing at handoff. Crossfade timing and account-scoped persistence are automatically verified; audible output and real-device acceptance remain pending, so M7 stays partial.

## M8 — Advanced library organization and playlists

**Objective:** Improve music organization, discovery and playlist creation.

### Custom tags

- User-defined tags.
- Multiple tags per track.
- Personal tags separated by account.
- Bulk tag assignment and removal.
- Tag-based filtering.

### Universal rule engine

Implement one reusable rule system supporting:

- Configurable conditions.
- Grouped AND/OR logic.
- Inclusion and exclusion.
- Sorting.
- Result limits.

Supported rule properties should include:

- Artist.
- Album.
- Genre.
- Custom tags.
- Track duration.
- Date added.
- Play count.
- Skip count.
- Last played date.
- Favorites.
- Playlist membership.

Prevent circular playlist dependencies.

The same rule engine should power smart playlists, library filters, Home collections and playlist builder filters.

### Smart playlists

- Automatically evaluate saved rules.
- Update results when relevant data changes.
- Allow rule modification.
- Convert current smart playlist results into a manual playlist.

### Dedicated playlist builder

Provide an efficient workflow for creating and editing playlists.

- Browse available music alongside the playlist being edited.
- Preview songs.
- Filter music using available library properties.
- Select and add multiple songs.
- Remove and reorder songs.
- Clearly display playlist duration and contents.
- Avoid forcing users to search for each individual track.

### Completion criteria

- Users can organize music without relying exclusively on folders.
- Smart playlists are configurable rather than hardcoded.
- Multiple application areas reuse the same rule engine.
- Creating and editing playlists is substantially more convenient than in the original application.

## M9 — Statistics, Home and interface refinement

**Objective:** Complete the personalized music experience.

### Listening statistics

Use accurate listening events collected by earlier milestones.

- Actual listening time.
- Play counts.
- Skip counts.
- Recently played tracks.
- Most played songs and artists.
- Listening trends.
- Historical summaries.

Distinguish between starting a track and meaningfully listening to it.

### Personalized Home page

Home is intended for enjoying, rediscovering and combining existing music.

- Provide configurable quick-access shortcuts for built-in music collections and the signed-in user's own manual and smart playlists; opening browses and Play explicitly starts the selected collection.

Include configurable sections for:

- Recently played.
- Favorites.
- Recently added.
- Personal playlists.
- Frequently played music.
- Forgotten favorites.
- Rarely played music.
- Unplayed tracks.
- User-defined smart collections.

Predefined automatic collections should be editable rule presets, not hardcoded systems.

### Interface refinement

- Consistent visual identity.
- Improved navigation and spacing.
- Resizable and collapsible panels where appropriate.
- Convenient context menus.
- Efficient track selection.
- Drag-and-drop playlist and queue management.
- In the browser playback queue, upcoming tracks can be dragged to reorder; the current and played portion remains fixed. Keyboard-accessible Move Up/Down controls remain available. Native Android retains its explicit move controls.
- Configurable library presentation.
- Personal Home page configuration.
- Consistent settings interface.

Preserve a distinct visual identity rather than recreating Spotify.

### Completion criteria

- Statistics reflect actual listening behavior.
- Each user receives independent statistics and Home content.
- Users can customize and reuse automatic collections.
- The application has coherent, practical workflows.
- Core functionality remains reliable across desktop and mobile.

## Approved M8/M9 addition — Server Storage Management

**Objective:** Let the administrator manage total music storage and the additional physical storage contributed by each account, while showing each regular account only its own usage and allowance.

### Storage accounting and controls

- Configure an optional global managed-music limit and an optional per-account limit. A blank account limit means unlimited for that account; the global limit and physical disk capacity still apply.
- Count account quota by unique physical audio files first contributed by that account. Reimporting an exact SHA-256 duplicate, importing bytes already stored by another account, adding playlist membership, or accessing shared music adds no account quota or physical music storage.
- Keep exact-content SHA-256 deduplication. Do not add acoustic fingerprinting.
- Show unique managed audio bytes, logical library bytes (unique content per account), bytes saved by deduplication, configured global remaining allowance, actual filesystem capacity/free space, and per-account attributed usage/quota/remaining allowance as distinct measures.
- Put administration in the existing Server Settings panel. Regular accounts see only their own attributed usage and allowance and cannot inspect or edit other accounts' storage data.
- Surface the signed-in account's own attributed usage, quota and remaining allowance in the native Android Account screen as well; do not display the administrator account breakdown there.
- Enforce account and global limits on the backend for browser uploads and configured-folder imports. Unlimited accounts remain subject to the global limit and physical disk capacity.
- Serialize/reserve concurrent imports so unique content is charged once and concurrent additions cannot bypass limits. Failed requests release reservations and remove uncommitted content; after a process interruption, stale reservations are cleared and app-owned partial staging files are removed under the next exclusive import lease. Lowering a limit never deletes existing music; it blocks further storage-increasing imports until allowance permits them.
- Return a clear error naming the applicable account, global or filesystem limit.

### Safe attribution migration

- Persist the account that first contributed each new unique managed audio file.
- Inspect available historical import evidence before assigning existing contributors. Never invent an owner when the original contributor is unknown; keep those bytes in global usage and expose/document their unattributed count and size.
- Store global and per-account limits persistently in SQLite, preserve existing media and user data, and verify limits survive server restart.

### Verification

Use temporary databases, generated audio and disposable accounts. Cover global/account enforcement, unlimited accounts, cross-account exact duplicates, repeated imports and playlists, concurrent identical/different imports, reduced limits, failure cleanup, configured-folder imports, authorization/isolation, safe migration, persistence and rendered administrator workflows. Do not use the owner's live music library.

---

# 5. Development operating procedure

Work through milestones in the specified order.

For every milestone:

1. Inspect the current implementation.
2. Identify affected components and dependencies.
3. Implement the approved requirements.
4. Preserve unrelated functionality.
5. Execute relevant automated tests.
6. Resolve regressions introduced by the changes.
7. Update project documentation and milestone status.
8. Create a recoverable Git checkpoint.

When a relevant automated check is missing, add a reusable test for the important behavior before relying on manual repetition. Use isolated temporary databases, synthetic audio and test accounts; never use the owner's live library for destructive tests. Keep credentials, personal data, generated APKs, build artifacts and local SDK configuration out of Git. Do not interact with or install updates on the owner's physical device without explicit authorization.

Do not mark incomplete functionality as completed.

Do not substitute placeholder implementations for required working functionality.

Do not continue adding features beyond the current milestone.

Technical implementation decisions may be made autonomously when they do not change agreed functionality, user workflows, security or data safety.

If a decision materially changes the project direction or introduces an irreversible operation, document the issue and obtain approval before proceeding.

## 6. Project documentation

Maintain a small, practical documentation structure:

- `README.md` — Setup, launching and everyday use.
- `docs/ROADMAP.md` — Approved development roadmap.
- `docs/ARCHITECTURE.md` — Current architecture and important technical decisions.
- `docs/STATUS.md` — Milestone progress, test results and known issues.
- `docs/CODEBASE_MAP.md` — Component ownership and navigation aid.
- `docs/VERIFICATION.md` — Reusable verification plan and pending acceptance checks.
- `AGENTS.md` — Permanent repository-specific development and testing instructions.

Keep documentation concise and synchronized with the implementation.

Avoid excessive process documentation.

## 7. Scope restrictions

Do not implement:

- External music downloading.
- Spotify or YouTube conversion.
- Commercial monetization.
- Subscriptions.
- External account services.
- Public user registration.
- Cloud hosting requirements.
- Acoustic fingerprinting.
- Lyrics functionality for now.
- External AI recommendation systems.
- Features not approved in this roadmap.

Future additions require an explicit user decision or a demonstrated need during actual personal use.

## 8. Final project objective

Deliver a reliable, maintainable and convenient personal music platform that supports independent users, centralized music storage, desktop browser playback, remote mobile streaming and offline mobile listening.

Advanced audio features, smart playlists, library organization and personalized statistics are secondary improvements built upon that working foundation.

The project succeeds when the owner can comfortably use it as their everyday music player without depending on external music services.
