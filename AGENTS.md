# Development and testing instructions

## Developer responsibility

Codex owns implementation, debugging, automated testing, integration testing and regression testing. The user is not the primary software tester. Use the existing development and test infrastructure autonomously, and add reusable automated coverage when an important behavior lacks it.

## Verification

- Use the appropriate checks for each change: Python tests; browser automation; Gradle/JVM tests; Android instrumentation or UI automation; API integration tests; ADB and Logcat; MediaSession/playback-state inspection; server request logs; controlled network interruption; and database/filesystem integrity checks.
- Do not treat compilation as behavioral verification. Record the command, revision and concise result for each important check.
- Distinguish implemented, automatically verified, manually verified, pending and blocked work. Never claim an unverified behavior passed.
- Diagnose from logs, traces and reproducible tests before changing behavior. Do not repeatedly ask the user to reproduce an issue without new diagnostic evidence or install speculative fixes.

## User involvement

- Do not interrupt the user for routine checks that can reasonably be automated or ask for a manual check immediately after every minor change.
- Collect physical-device-only checks into one concise acceptance session. Reserve user involvement primarily for sign-ins/security approvals, physical actions that cannot be automated, subjective audio quality, interface/workflow preferences and final real-world acceptance.
- When a physical check is unavailable, record it as pending and continue independent approved work. A user-approved temporary milestone-gate exception permits implementation to continue after all available automated verification passes; real implementation failures, security defects and data-integrity problems still block dependent work.
- Never interact with or install updates on the owner's physical phone unless explicitly authorized for that session.

## Milestones and scope

- Read `docs/ROADMAP.md`, `docs/STATUS.md`, `docs/ARCHITECTURE.md`, `docs/CODEBASE_MAP.md` and `docs/VERIFICATION.md` before substantial work.
- Follow the approved milestone order and scope. Make routine technical choices autonomously; do not introduce unapproved features.
- Continue through independent work rather than stopping at each milestone for routine approval. Keep the roadmap and status current; keep physical acceptance pending until actually completed.
- Prefer targeted structural changes with regression coverage. Keep `main:app`, legacy API compatibility and established Android Media3 ownership stable unless a milestone requires a tested change.

## Data and repository safety

- Use isolated temporary databases, synthetic audio, and test accounts. Never run destructive tests against the owner's live music library, database, playlists or migration backups.
- Preserve original audio and migration backups. Protect files from unauthorized filesystem access.
- Never commit credentials, session secrets, personal databases/data, music files, generated APKs, build artifacts, `.env`, `local.properties`, or local SDK configuration.
- Create recoverable Git checkpoints at meaningful verified boundaries. Keep tests, source, documentation and reproducibility configuration required to build the app.
