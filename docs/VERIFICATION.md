# Verification plan: M4–M6

Status at b04f04f (2026-12-09): roadmap paused by owner. This document consolidates the next work; it does not resume implementation or mark any milestone complete. ROADMAP.md defines acceptance requirements; STATUS.md contains historical evidence. Reconcile this list with newer local evidence before resuming.

## Evidence already recorded

- M0–M3 marked complete in STATUS.md. Last reported backend run: 34 unittests, Python compilation and inline JavaScript syntax checks passed after M4 changes. Original 122 audio hashes and legacy JSON preservation last recorded at M3.
- Tailscale Serve private HTTPS health and authentication protection verified; Pixel authenticated and requested authorized audio. Off-LAN mobile data, seeking and recovery still open.
- Android Studio debug build and physical Pixel installation succeeded. User confirmed title fix, individual downloads, airplane-mode playback, locked-screen audio and background Next.
- Logcat recorded app-controller Next transitions to READY; not SystemUI commands. Lock-screen card currently absent; do not assume a platform bug or treat app-controller traces as lock-screen validation.
- Offline listening-event replay observed; comprehensive retry, overlap and recovery checks remain.
- Mutagen installation was blocked by DNS in earlier environment; embedded artwork/tag verification remains a known gap.

## First engineering work after resume

| ID | Milestone | Verification | Method / expected evidence |
| --- | --- | --- | --- |
| V01 | M4–M6 | Reproducible Android build | Generate complete wrapper using project-pinned Gradle; commit wrapper scripts/JAR/properties, not build outputs. Run assembleDebug and unit tasks outside IDE if possible; document actual SDK/JDK setup. |
| V02 | M4 | HTTP authorization and range contract | Temporary server with two users and synthetic files; test unauthorized access, private/shared scope, 206 ranges, invalid ranges, session revocation and simultaneous requests. Reuse existing backend coverage. |
| V03 | M4 | Network interruption and seek | Controlled test server faults, interrupted stream and range retry; assert position recovery and bounded retry. |
| V04 | M5 | API parsing and credentials | Test JSON null/title fallback, same-origin HTTPS restriction, cookie refresh/revocation and request error handling. No production secrets. |
| V05 | M5 | Queue transitions | Instrument Media3 player/service with generated short tracks and authenticated test streams: local-to-remote, remote-to-local, remote-to-remote, next/previous, automatic completion, offline-only queue. Assert media ID and READY state, no permanent download side effect. |
| V06 | M5 | System controls | Inspect MediaSession commands, playback state, available actions, service lifecycle and media notification via ADB/instrumentation. Exercise system controller where possible; distinguish own controller from SystemUI. Investigate lock-screen visibility using logs and settings evidence, not speculative fixes. |
| V07 | M6 | Offline transfer integrity | Test overlapping playlists, manual references, concurrent same-hash transfers, corrupt or truncated files, Range resume and server ignoring Range. Assert one valid blob per hash and safe publication only after verification. |
| V08 | M6 | Sync reconciliation | Seed two overlapping playlists in test account, remove one selection, edit memberships, revoke access, switch account and verify reference accounting and isolation. No need for owner's real playlists. |
| V09 | M6 | Offline playback and events | Disable test connectivity/stop test server; play downloaded tracks, verify offline-only queue; retry listening-event replay and check stable IDs, cumulative duration and rejected-event retention. |
| V10 | M6 | Periodic refresh | WorkManager test harness, network constraints, cancellation, retry and repeated scheduling. No six-hour manual wait. |
| V11 | M3 regression | Metadata and artwork | Install declared Mutagen dependency, test generated tagged fixtures, artwork authorization and unreadable input rejection. |
| V12 | M4–M6 | Browser regression | Automate setup/sign-in on temporary data, library import, manual playlists, playback controls and independent browser/device state. |

Use the test mechanism appropriate to the code: host JVM tests for pure decisions, Android instrumentation for SQLite/Keystore/Media3/WorkManager, UI automation for screen flows, backend unittest for HTTP and persistence. Add missing test dependencies only as needed. Do not count compilation as behavioral verification.

## Commands and reproducibility

Backend from repository root (Windows):

```powershell
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe -m py_compile main.py database.py config.py security.py
git diff --check
```

Set isolated temporary DATA_ROOT, MEDIA_ROOT, BACKUP_ROOT and TEMP_ROOT before importing the application in any new test runner. Inspect existing fixture setup; never redirect tests to live downloads. Extract the actual inline JavaScript from templates/library.html for node --check until it is modularized.

Android (from android/ after complete wrapper and SDK setup):

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
adb devices
adb shell dumpsys media_session
adb logcat -d -s PersonalMusicPlayback
```

The current repository has wrapper properties but no wrapper scripts/JAR or committed Android test source sets. These commands are target checks, not claims that tests already exist. Previous standalone Gradle failed on a Windows native library; IDE builds succeeded. Resolve or document that reproducibility gap.

## Single physical acceptance batch

Only after automated work is complete, group remaining human-only checks. Do not repeatedly interrupt the owner. Prefer device automation and test accounts wherever feasible.

- Real mobile-data/Tailscale streaming, seeking and simultaneous PC playback.
- Audible playback and Bluetooth headset behavior, if not already demonstrated.
- Lock-screen controls visible and responsive on the actual Pixel; confirm any remaining device setting only if diagnostics require it.
- Offline playback while PC server is fully stopped, if still unverified after automated testing.

Keep tests against isolated fixtures. Do not toggle the owner's network, wipe their app data or stop their live music session without permission. Record already confirmed results and avoid asking for them again unless a relevant regression requires retest.

## Evidence and gate rules

For each check record status (not run / pass / fail / blocked), revision, command or device observation, and concise evidence. Distinguish source implementation from execution evidence. A manual-only blocker does not prevent independent work within M4–M6, but cannot be silently marked passed. Do not advance to M7 until M4–M6 acceptance is satisfied or the owner explicitly approves a documented exception.

Once resumed, Codex owns test setup, diagnosis, implementation, and regression testing. The owner is the end user, not the routine QA operator.
