# Personal Music Library

A local FastAPI music library and browser player. The existing library and audio were retained while the app moved to SQLite and locally managed user accounts.

## Run locally

```powershell
.\.venv\Scripts\python.exe -m uvicorn main:app --host 127.0.0.1 --port 8000
```

Open <http://127.0.0.1:8000>. On first run, create the administrator account with a password of at least 12 characters. Install project dependencies with `\.venv\Scripts\python.exe -m pip install -r requirements.txt` if needed.

The app listens on localhost by default. Keep it on localhost for local use. For the initial remote setup, use the Tailscale VPN with Tailscale Serve as the tailnet-only HTTPS proxy; FastAPI stays on `127.0.0.1`. Do not expose the FastAPI listener or enable Tailscale Funnel. Follow [Remote access setup](docs/REMOTE_ACCESS.md).

Set a stable, random `SESSION_SECRET` in `.env` to keep browser sessions valid across restarts. `.env.example` lists the available runtime and storage settings.

## Existing data and migration

- `downloads/music.sqlite3` is the active persistent database.
- `downloads/library.json` is imported once if the database is empty and remains unchanged as a rollback source.
- `downloads/songs/` contains the existing audio collection. Exact content duplicates are represented by one managed media record and storage key.
- `downloads/backups/` contains recoverable source and user-data checkpoints. Keep this directory safe and out of Git.

Backups and restore include shared database state and are restricted to administrators. Regular users receive private libraries by default; an owner can share a collection with another account.

Use **Import music** to choose audio files or **Import folder** to scan a selected local folder from the browser. The importer accepts common audio formats, reads basic tags and duration with Mutagen, limits uploads to 250 MB per file and 1 GB per batch, and stores audio under a content hash. Re-importing identical audio for the same account is skipped.

## Documentation

- [Approved roadmap](docs/ROADMAP.md)
- [Current architecture](docs/ARCHITECTURE.md)
- [Codebase map](docs/CODEBASE_MAP.md)
- [Verification plan](docs/VERIFICATION.md)
- [Remote access setup](docs/REMOTE_ACCESS.md)
- [Android client](android/README.md)
- [Milestone status and baseline](docs/STATUS.md)
- [QA checklist](QA_CHECKLIST.md)
