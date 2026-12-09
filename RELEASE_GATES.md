# Release Gates

## Storage and migration

- [x] Storage roots are created and checked at startup.
- [x] SQLite schema migrations are versioned and idempotent.
- [x] Legacy JSON imports once without rewriting the source file.
- [x] Existing library records and listening counts migrate to the initial admin.
- [x] Exact duplicate audio hashes share one managed media row and path.

## Identity and authorization

- [x] Local account authentication is required in every runtime mode.
- [x] Passwords are salted and hashed; session cookies contain opaque tokens whose hashes are stored in SQLite.
- [x] Sessions and devices can be revoked.
- [x] User libraries, playlists, favorites and listening state are isolated.
- [x] Private/shared collection checks are enforced for library reads and streaming.
- [x] User administration, whole-library backups and permanent file deletion require admin permissions.
- [x] Remote mode enforces HTTPS when configured, including trusted proxy headers.

## Streaming and compatibility

- [x] Valid byte ranges return `206` with a correct `Content-Range`.
- [x] Unauthorized stream requests return `401`; inaccessible tracks return `404`.
- [x] Existing library, playlist, stats, backup/restore and health contracts have coverage.
- [x] Retired Spotify/YouTube conversion and download routes remain unavailable.

## Verification

- [x] 32 unit and integration tests pass with `.venv/Scripts/python.exe -m unittest discover -s tests -v`.
- [x] Python modules pass `py_compile`.
- [x] All 122 live audio files match the M0 recovery manifest.
- [x] SQLite migration and account/access checks pass.

Remote VPN deployment, the native Android client, offline synchronization and advanced playback remain later roadmap milestones.
