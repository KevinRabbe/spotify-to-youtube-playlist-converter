# Verification plan: M4–M9

## Latest run — 2026-12-10

- Backend: 43 unittests pass with `MODE=local` and temporary data, media, backup and temp roots; includes v5 migration, normalized smart-playlist persistence, per-user tags, smart rules and listening aggregates.
- Static checks: Python `py_compile`, `node --check` on the extracted actual inline browser script and `git diff --check` pass.
- Android: Gradle wrapper `:app:assembleDebug` and `:app:testDebugUnitTest` pass; 4 JVM tests cover HTTPS endpoint and same-origin artwork URL policy. No emulator image is installed. No physical device was targeted.
- Browser interaction: not run. Playwright/Selenium are not installed in the available Python environment, and browser-based authentication is unavailable during unattended work. Do not treat syntax checks or API tests as UI acceptance.
- M8 UI now offers a flat AND/OR rule editor with conditions, exclusions, sort, limit, saved smart playlists, playback and conversion to a manual playlist. Nested-group editing and the dedicated playlist builder still need implementation/verification.
- M7 not implemented. M9 statistics and Home collection sections are partial; Home customization remains open.

`ROADMAP.md` defines scope; `STATUS.md` records implementation and evidence. This plan consolidates automated checks, not a declaration that all checks have passed. Reconcile status with current evidence before each milestone.

## Evidence at the start of resumed work

- M0–M3 are marked complete in `STATUS.md`. The latest recorded backend run was 34 unittests, Python compilation and inline JavaScript syntax checks after M4 changes. Original 122 audio hashes and legacy JSON preservation were last recorded at M3.
- Tailscale Serve private HTTPS health and authentication protection were verified. The Pixel authenticated and requested authorized audio. Mobile-data access, seeking/range and interrupted-stream recovery remain open.
- Android Studio debug build and physical Pixel installation succeeded. The user confirmed titles, individual downloads, airplane-mode playback, locked-screen audio and background Next.
- Logcat recorded app-controller Next transitions to Media3 READY, not SystemUI commands. Lock-screen media controls are absent. Do not assume an OS defect or claim system controls are verified.
- Offline listening-event replay was observed; retry/reconciliation and integrity coverage remain to be automated.
- The signed-in server account has an empty playlist, so physical playlist synchronization cannot currently be accepted against a real playlist.

## M4–M6 verification

| ID | Area | Automated evidence expected |
| --- | --- | --- |
| V01 | Reproducible Android build | Complete pinned Gradle wrapper; `assembleDebug` and JVM unit tests; record SDK/JDK setup. Do not commit build outputs. |
| V02 | HTTP authorization and range | Isolated server, two test users and synthetic files; test unauthorized access, private/shared scope, 206 and invalid ranges, session revocation and simultaneous requests. |
| V03 | Stream recovery | Controlled fault server; interrupted stream/range retry; assert position recovery and bounded retry. |
| V04 | Android API/session | Parser null/title fallback, HTTPS origin restrictions, cookie refresh/revocation and request errors without production credentials. |
| V05 | Media3 queue | Generated short tracks and authenticated test streams: local/remote transitions, next/previous, completion and offline-only queue; assert media ID/READY and no permanent-download side effect. |
| V06 | System media controls | Inspect MediaSession commands, playback state, available actions, service lifecycle and notification using instrumentation/ADB. Distinguish test controller from SystemUI. |
| V07 | Offline transfer integrity | Overlapping references, concurrent same-hash transfers, corruption/truncation, Range resume and server ignoring Range; assert one verified blob and safe publication. |
| V08 | Sync reconciliation | Seed multiple playlists in isolated test account; membership changes, selection removal, access revocation and account switch; assert correct reference accounting and isolation. |
| V09 | Offline playback/events | Test with server/network disabled; downloaded-only queue; retry event replay with stable IDs, cumulative duration and rejected-event retention. |
| V10 | Periodic refresh | WorkManager test harness for constraints, cancellation, retry and repeated scheduling; no six-hour manual wait. |
| V11 | Browser regression | Automate setup/sign-in on temporary data, import, playlists, playback controls and independent browser/device state. |
| V12 | M7 playback | Automated queue-transition/gapless behavior, crossfade timing, normalization output and shuffle rules using generated fixtures; compare signal/output behavior, not compilation alone. |
| V13 | M8 organization | Rule-engine unit/integration tests for AND/OR groups, inclusion/exclusion, ordering/limits, circular dependencies, smart-playlist refresh and playlist edits. |
| V14 | M9 statistics/Home | Synthetic listening histories for play/skip thresholds and trends; per-user isolation; configurable Home section/rule persistence and UI/browser regression. |

Use host JVM tests for pure Android decisions and instrumentation for SQLite/Keystore/Media3/WorkManager. Add missing tests before moving production code. Compilation alone does not verify behavior.

## Reproducible commands

Backend from repository root (Windows):

```powershell
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
.\.venv\Scripts\python.exe -m py_compile main.py database.py config.py security.py
git diff --check
```

For new test runners, set isolated temporary data/media/backup/temp roots before importing the application. Inspect fixtures; never point them at live downloads. Extract the actual inline JavaScript from `templates/library.html` for syntax checking until it is modularized.

Android from `android/` once wrapper and SDK are available:

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
adb devices
adb shell dumpsys media_session
adb logcat -d -s PersonalMusicPlayback
```

At the start of this work, the repository had Gradle wrapper properties but no wrapper scripts/JAR or committed Android test sources. Previous standalone Gradle failed on a Windows native library, though Android Studio sync/build succeeded. Resolve or document the reproducibility gap.

## Consolidated physical-device acceptance

Do not repeatedly interrupt the owner. Automate where feasible and collect remaining checks into one session. Already confirmed: Tailscale sign-in/library access, individual download, airplane-mode playback with server still running, audio continuing while locked, and Next while app is backgrounded. Do not ask for these again absent a regression.

Pending for the Pixel:

- Lock-screen media card and controls appear and respond on Android 17; global lock-screen notification visibility may need checking if diagnostics show it relevant.
- Bluetooth transport controls and real audible behavior, if not already demonstrated.
- Playback while the PC server is fully shut down, if automated testing cannot establish it.
- Playlist offline sync and overlap/removal, once a populated playlist exists.
- Any genuinely physical-only mobile-data/VPN and seek scenario remaining after controlled integration tests.

Never toggle the owner's network, wipe their app data or interrupt a live music session during unattended work.

## Progress/gate rules

Record status as not run/pass/fail/blocked with revision, command or device observation, and concise evidence. A physical-only check can remain pending while independent work proceeds under the owner's explicit temporary exception. Actual implementation failures, security defects and data-integrity problems block dependent work. Do not falsely mark an unverified feature complete.
