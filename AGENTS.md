# Development and testing instructions

## Active goal — V2 UX & QoL (mandatory; 2026-12-12)

- The owner has approved the V2 screen mapping and workflow redesign. **The active implementation goal is V2, not the previous M4–M9 roadmap.**
- Before substantial work read `docs/MUSIC_LIBRARY_V2_UX_QOL_SPEC.md` and `docs/V2_ACCEPTANCE.md` in full, then the existing architecture, roadmap, status, codebase map and verification documents. The V2 documents supersede older UX layouts and completion criteria where they conflict. Preserve all existing security, data, storage and playback guarantees.
- Create/maintain `docs/V2_PROGRESS.md` with every requirement ID from V2_ACCEPTANCE.md and evidence. Resume outstanding rows after context compression; do not confuse past completed tests or previous milestone completion with V2 acceptance.
- Implement the actual production screens and workflows, not concept mockups or cosmetic CSS-only tweaks. Reuse verified implementation. The required work is the approved design, not another design exploration. No Android imports. Comprehensive server administration belongs in a separate authorized website workspace, not personal account settings.
- Inspect actual rendered browser/emulator screenshots and compare each screen against its explicit contract; fix visual and workflow failures. Passing unit tests or compiling an APK alone cannot close a screen. Run real end-to-end workflows on isolated realistic data, including actual imports with missing metadata. Follow all hard gates G01–G08.
- Work autonomously through the entire approved V2 goal, commit and push meaningful verified checkpoints. Do not stop after planning, individual fixes, or old roadmap completion. Stop at consolidated candidate acceptance or a concrete blocker after all independent work is exhausted. No merge or physical phone operation without explicit owner authorization.
- **Owner-approved unified design (2026-12-12; mandatory):** read `docs/design/music-design-system.md` and open `docs/design/music-design-reference.html` locally in a browser. The owner approved this actual interactive PC/Android reference after rejecting inconsistent V2 visual execution. These are authoritative for visual identity, layout, component ownership and screen composition; they supersede conflicting older visual details (including C01 palette values). All V2 functionality, workflow, accessibility, security, regression and data requirements remain binding. Do not copy illustrative prototype state/handlers or replace production playback/backend. Do not invent another design.
- **Component-first migration:** inventory existing web/native styles, establish shared theme tokens, AppShell, PageFrame/PageHeader, Section, buttons, TrackIdentity/TrackRow/TrackList, collection and settings primitives before migrating screens. Use the existing native architecture and browser stack; no framework rewrite. Page code composes shared components, never independently hardcodes their styling. Keep real interactions and verified fixes. Use one authoritative implementation per conceptual component per platform with justified semantic variants. Remove dead duplicate styling after migration. Build/verify common components first, then migrate every affected screen, then close outstanding functional/visual V2 requirements.
- **Unified visual gates U01–U04:** compare the real production browser and Android screen families with the approved reference, including contact sheets of successive pages and cross-platform pairs. Alignment, spacing, component ownership, consistent visual hierarchy and responsive/accessibility behavior are mandatory. Previously verified behavior remains evidence; earlier visual signoff does not waive unified-design review. Maintain both functional and visual evidence in V2_PROGRESS. No final candidate until all U gates and remaining C/A/W/D/G gates pass (apart from explicitly deferred physical-only acceptance). The implementing agent must not alter the approved reference, design-system rules or these gates without owner approval. After context compression, read the current matrix and resume the next unfinished requirement, not an old request.
- **Owner visual rejection — website Home (W01):** the current horizontal song strips, prominent scrollbars, truncated titles, bare quick links and sparse rediscovery presentation are rejected. Reopen W01 and complete the mandatory W01 visual correction in V2_ACCEPTANCE.md, preserving functional checks. Capture and inspect the specified sparse/realistic and populated fixtures. Passing generic tests cannot override owner rejection. Treat this as a concrete remaining V2 defect, not permission to redesign other screens or restart the roadmap. Continue all independent V2 work. After context compression, resume from the current V2_PROGRESS matrix; do not repeatedly revisit already verified Download all or other closed behavior unless a specific regression is evidenced.
- **Shared playlists QoL (owner-approved, 2026-12-12):** read `docs/SHARED_PLAYLISTS_SPEC.md` and implement S01–S04 within V2. New playlists are Shared by default for authenticated server users, with one-click Private; existing privacy and track authorization are preserved, only owners edit, listeners may play/pin/keep offline independently. Do not interrupt the current PC component migration or restart work; integrate at a verified boundary, then complete native Android in its planned phase. Add S01–S04 to V2_PROGRESS at the next synchronized checkpoint, and require their evidence for final V2 acceptance.
- **Goal authority:** AGENTS.md and the approved product/acceptance specifications are owner-controlled. The implementation agent must not rewrite them to weaken scope, waive checks, move the goal, or declare its own changed requirements approved. Future owner-approved goal changes must be explicitly reflected in AGENTS.md before work starts; do not delegate product-direction approval to the implementing agent. Updating factual progress and verification is expected; changing the acceptance contract requires owner authorization.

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
