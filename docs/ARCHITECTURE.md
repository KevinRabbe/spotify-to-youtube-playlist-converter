# Current architecture

## Runtime

- FastAPI and Uvicorn provide the server and browser interface.
- Jinja templates, static JavaScript and CSS implement the desktop browser client.
- Browser playback uses two same-origin audio elements for optional streamed crossfade, while a shared Web Audio graph provides five peaking EQ bands and bounded, smoothed RMS loudness normalization. Crossfade is account-scoped and defaults off; it preloads the next authorized stream without creating a permanent offline download, then hands the active audio element and queue to the incoming track after an equal-power fade. Pause, seek, skip and queue changes cancel or revalidate an in-progress fade. EQ/normalization settings, including Flat/Bass/Vocal/Treble presets, are also account-scoped and default off. The compressor acts as a peak limiter only when EQ or normalization is enabled.
- FastAPI remains bound to `127.0.0.1`. Current remote access is through private Tailscale Serve HTTPS inside the tailnet; the FastAPI listener is not exposed directly and Tailscale Funnel is not used. Remote mode continues to enforce HTTPS.
- The first visit opens a one-time administrator setup form. Later requests require an individual account session in every runtime mode.

## Persistent data and media

- `downloads/music.sqlite3` is the active source of truth. SQLite migrations are versioned through `PRAGMA user_version` (currently version 11) and enable foreign keys and WAL.
- Optional server-side folder import is limited to directories explicitly listed in `MUSIC_IMPORT_ROOTS` in `.env`, separated by semicolons. Browser-selected imports remain available independently.
- `downloads/library.json` is imported once when the database is empty. The importer leaves it unchanged as a rollback source.
- `downloads/songs/` retains managed audio. Tracks use stable local UUIDs and a legacy source-id mapping; media records use SHA-256 identities. Exact duplicates are normalized to one managed storage key after the database transaction commits.
- Each newly imported unique audio blob records its first contributing account on the `media_files` row. Migration 9 intentionally leaves historical contributors null when existing records do not establish who first imported the file; these bytes still count toward global managed storage and are reported as unattributed. Global and per-account byte limits are persisted in SQLite.
- Import quota reservations and a SQLite-backed process lease serialize concurrent browser and configured-folder imports, and also serialize administrator limit changes against active imports. Reservations count toward global/account allowance until the corresponding catalog commit completes, and are released on successful or failed requests. Stale reservations and leases from dead processes are cleared using platform-specific process liveness checks; app-owned partial `.import-<uuid>.tmp` staging files are removed while the next exclusive import lease is held. Imports check exact SHA-256 content before reserving quota, so existing duplicates remain allowed when an account or global limit is full.
- `/api/storage` returns only a regular account's own attributed usage and allowance; administrators also receive managed unique audio bytes, logical bytes across each account's distinct content, estimated exact-deduplication savings, global allowance, filesystem capacity/free bytes and per-account attribution. `/api/storage/limits` is administrator-only. Filesystem free space is reported separately from managed music size and logical library size.
- The native Android Account screen reads `/api/storage` and renders only the signed-in account's attributed bytes, quota and remaining allowance. It does not expose or parse the administrator-wide account breakdown.
- The browser can import audio files or scan a user-selected local folder. An optional secure-context SHA-256 preflight estimates exact duplicate reuse, additional unique physical/logical bytes, the signed-in account's quota and available import constraints; it is an estimate, not a reservation. Uploads are staged on the media volume, capped at 250 MB per file and 1 GB per batch, rehashed server-side before storage, and added to the authenticated user’s private library. Mutagen extracts common title, artist, album and duration tags when installed from `requirements.txt`.
- User library membership and per-user favorites, title/artist/album overrides, original imported filenames, play counts, playlists and listening events are stored separately from shared track/media metadata. Filename conflict choices are account-specific and never change shared media identity. New imports read valid embedded tags first, then conservatively fill missing title/artist from the original filename's first literal ` - ` separator.
- Account preferences include ordered Home sections, Home rule overrides and up to six validated quick-access shortcut IDs. Shortcut targets are checked against the signed-in user's own manual and smart playlists.
- The authenticated library response includes each readable collection's authorized track IDs for collection-scoped browsing. Browser column visibility, density and selected collection scope are stored in local storage under account-specific keys.
- Accounts can create private named collections and direct imports to collections they own. Per-user collection-to-track references are retained in the compatibility snapshot; adding identical audio to another owned collection reuses its existing logical track and content-addressed media blob.
- Private collections are the default. Owners can grant another active user read access. Streaming checks membership through the authenticated user’s library view.
- Backups contain the shared database state and therefore require administrator permissions. Permanent media deletion is administrator-only and checks references after removing the administrator’s library entry. Removing a playlist leaves the physical file intact.
- `downloads/backups/` contains the M0 recovery checkpoint and later source/data checkpoints.

## Android playback

- `OfflineStore` keeps account-scoped cached catalog metadata in SQLite alongside hash-addressed audio blobs and playlist references. Schema version 4 preserves play counts, skip counts, last-played timestamps and personal tags needed for offline library browsing and shuffle; upgrading the version 3 cache adds defaults without dropping cached tracks. AVD instrumentation verifies round-trip metadata, legacy-row preservation, deduplicated blob references and a populated 120-track offline library.
- The native client owns playback in `PlaybackService` through a Media3 `MediaSession`. Crossfade is optional and device-local. When enabled, a standby ExoPlayer prepares the next queue item, copies the active player's shuffle order and repeat mode, applies an equal-power volume envelope, and transfers the session to the incoming player after the overlap. Loudness is the phone's own media volume: the Now Playing slider and the hardware buttons both control it through Android's `AudioManager` (Media3 controllers block device-volume commands for local playback), and player gain is only used for the fade envelope. This is Android-only behavior and remains subject to real-output acceptance.
- The five-band Android equalizer is implemented as Media3 decoded-PCM peaking filters rather than device-dependent audio effects. Each player, including the crossfade standby player, reads the same per-device settings; filters are centered at 60, 250, 1,000, 4,000 and 16,000 Hz with ±12 dB controls, and bands above the decoded stream's Nyquist frequency are skipped. A generated-tone test verifies the configured filter changes decoded PCM before Android's output path; subjective and hardware output remain subject to device acceptance.
- Optional Android loudness normalization is a Media3 decoded-PCM `AudioProcessor`, attached to each playback player including the crossfade standby player after the equalizer. It targets a smoothed per-track RMS level, bounds gain from 0.25x to 4x, clamps output at full scale, and defaults off. The per-device preference is stored in app-private audio settings. Generated WAV integration tests verify relative decoded PCM levels before Android's output path; audible results remain subject to device acceptance.
- Android's `ServerApiProvider` constructs the regular system-trust client by default. Its internal instrumentation-only configurator lets the isolated FastAPI harness trust exactly its generated test certificate for a native sign-in/library UI journey; the setting is cleared after the test. This does not add a user-facing certificate bypass or weaken release trust.

## Authentication and devices

- Passwords use PBKDF2-HMAC-SHA256 with a per-password random salt and 310,000 rounds.
- The browser receives a signed, HTTP-only, SameSite=Lax cookie containing an opaque random session token. SQLite stores only its SHA-256 hash; sessions can be revoked.
- Remote mode marks cookies Secure and enforces HTTPS, including behind a trusted proxy when configured.
- Administrators can create users and change active status. A regular user cannot manage users, access another private library, or read whole-library backups.
- Users can register named devices, maintain independent playback state per device, and revoke devices. Playback updates cannot point at a track outside that user’s authorized collections.

## Backend components

- `main.py`: FastAPI routes, compatibility adapter for the existing browser API, request authentication and streaming.
- `database.py`: SQLite migrations, normalized persistence, import, sessions, user/collection access, devices and playback sessions.
- `security.py`: salted password hashing and constant-time verification.
- `config.py`: environment-backed runtime and storage configuration.
- `playlist_manager.py`: legacy command-line JSON helper; it is not the active application persistence layer.
- `templates/` and `static/`: browser UI.
- `tests/`: migration, account authorization, per-user state, device playback and compatibility checks.

## API

The contract version is available at `/api/contract-version`. Protected browser and API requests use the same local-account session. Main API areas cover library, songs, playlists, stats, streaming, backups, user and collection management, device registration and per-device playback state. Shared access tokens are retired.

## Agreed target decisions

FastAPI/Python, SQLite, browser desktop client, native Kotlin Android client using Media3, VPN-based remote access, locally managed users, centralized deduplicated server storage and deduplicated offline storage per device. Cloud infrastructure and commercial release are not planned. See [ROADMAP.md](ROADMAP.md) for the full milestone sequence.
