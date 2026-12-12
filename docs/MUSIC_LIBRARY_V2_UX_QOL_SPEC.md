# Personal Music Library — V2 UX & QoL Specification

**Status:** Approved product direction, ready for implementation planning and execution  
**Scope:** Android application and desktop website  
**Repository:** `KevinRabbe/spotify-to-youtube-playlist-converter`  
**Baseline:** Existing functional release candidate on `ui/website-shell`; inspect the current checkout and remote before choosing the implementation base. The last reported release-candidate checkpoint was `aa183c289264da8bd7590428e47046f7ee9c8759`.

## 1. Objective and boundaries

The existing application is a working foundation, but the physical-device review revealed that it behaves more like a music administration tool than a comfortable everyday music player. V2 is a usability and workflow refinement, not a rewrite or a new product.

**Design identity: Spotify usability, music-studio atmosphere, our own functionality.** Spotify is the primary interaction reference; Symfonium is a secondary reference for personal collections and offline management, and Deezer is a secondary reference for personalization. YouTube Music is not a design reference.

- Music should dominate everyday screens. Expose advanced controls when requested, not on every row.
- Keep the existing dark studio palette as the starting point: canvas `#11161d`, navigation/panels `#1e252e`, content `#1b222a`, controls `#28323d`, primary text `#e2e8f0`, secondary text `#94a3b8`, muted teal `#93c5b7`. Adjust contrast and spacing as necessary for accessibility. Do not equate professional design with dense technical dashboards.
- Retain the existing backend, authentication, authorized personal/shared libraries, storage attribution and quotas, SHA-256 deduplication, playback engines, offline sync, listening statistics, smart rules, intelligent shuffle, device sessions and test infrastructure. Extend existing production paths where needed; do not create parallel throwaway implementations.
- No mobile file-import functionality in this iteration. File/folder imports and comprehensive server administration are website workflows.
- Keep server administration distinct from listening. An administrator should experience the same everyday player as a regular account. Do not reopen already verified storage-management requirements without a concrete regression or needed interface integration.
- Do not introduce external music catalogs, downloaders, recommendation services, lyrics, acoustic matching or unrelated storage policies. Preserve existing authorization, media protection and data-management behavior.
- The approved concepts establish structure and interaction intent, not pixel-exact measurements. Use practical responsive dimensions, consistent components, accessibility and actual populated-screen evidence to refine implementation. Do not copy Spotify branding or invent unavailable artwork or live signal readings.

## 2. Functional stabilization — real-library defects

Resolve these observations from physical acceptance separately from the visual redesign. Treat them as symptoms, not diagnosed root causes. Reproduce against safe representative fixtures; inspect server schema, migrations, client cache, import paths and logs before changing behavior. Do not use the owner's real library as destructive QA data.

| Observation | Required outcome |
|---|---|
| Download error: “This track does not have a verified server content manifest.” | Trace missing/stale manifest handling in existing/imported tracks. Restore valid manifests through supported, verified media paths. Keep hash/size integrity enforcement; never bypass it to make downloads work. Surface genuinely unavailable media with a useful recovery action. |
| Persistent “Sync needs attention” | Identify actual failed operations, distinguish transient/offline failures from permanent ones, provide understandable status and retry. Do not merely suppress the warning. |
| Rejected listening events (observed counter increasing from 11 to 12) | Diagnose rejected payloads, account/session boundaries, legacy/cache compatibility and idempotent retry. Preserve legitimate statistics; do not invent, duplicate or silently drop valid history. Explain unresolved events in diagnostics. |
| Many Unknown artist entries and missing durations | Implement the filename fallback and metadata repair workflows below. Diagnose duration extraction separately; unknown durations must not be presented as known zero. |
| 50-track collection displayed 4:03 total duration | Investigate duration aggregation, units and missing metadata. Report only known duration or clearly indicate incomplete coverage. |
| Home instructions refer to browser-only playlist creation | Update stale copy and connect users to the existing native playlist creation flow. |
| Library counts differed between views (122 vs 50) | Investigate only if reproduction shows equivalent scope, filters, account and cache state. Do not presume it is a bug based on screenshots alone. |

## 3. Shared interaction system

Implement reusable components and state handling rather than per-screen variants of the same interaction.

### 3.1 Navigation and state

Android bottom navigation is **Home / Library / Playlists / Downloads (navigation B)**. Global Search is in the top header. Profile/avatar opens account, listening statistics, audio, settings, devices and authorized administration access. The compact mini-player persists above bottom navigation across ordinary browsing screens. Expanded player, full-screen editors and dialogs may use appropriate dedicated navigation without losing playback state.

Desktop uses a persistent left navigation and playlist sidebar, top global search/account/connection controls, central workspace, collapsible/resizable right panel and persistent bottom playback bar. Sidebars and display preferences are remembered per applicable account/client. At narrow widths, collapse panels rather than introduce horizontal page overflow.

Restore the prior screen, collection, scroll position, search, filters, sort and selection when returning from a detail view, player, context menu or editor. Do not reset the playback session while browsing. Account changes must not expose or restore another account's private state.

### 3.2 Track rows and collection controls

Android: tap the row to play; long-press enters selection mode; also provide an explicit accessible Select entry. Use compact artwork/fallback, title, secondary artist information, optional duration, downloaded indicator, favorite shortcut and a three-dot menu where space permits. Do not use permanently visible large Play/More/Download buttons for every row. Support long titles, missing artwork and larger system text. Compact and Comfortable density settings must preserve adequate touch targets.

Desktop: click selects/focuses; double-click plays; row hover exposes a Play shortcut; Ctrl-click toggles, Shift-click selects a range, Ctrl+A selects matching tracks when the list is focused (not while editing text); Escape exits contextual state; right-click opens contextual actions. Provide accessible keyboard alternatives to drag-and-drop and pointer actions.

Use consistent collection headers for artists, albums, tags, favorites, playlists and filtered result sets. Expose Play, Shuffle, Select, Download where supported, Add to playlists and context-specific actions. Play/Shuffle operate on the full matching authorized collection, not only the visible preview. Hide or disable impossible operations with clear feedback; Browse remains available for empty collections.

### 3.3 Context menus, selection and bulk actions

Use contextual bottom sheets on Android, context menus on desktop. Show relevant actions only: Play next, Add to queue, Add to playlists, favorite toggle, Download/Remove download on Android, Go to artist/album when known, tags, metadata (where authorized), track information and context-specific actions. Keep queue actions distinct from playlist changes.

Selection mode replaces ordinary row actions with checkboxes and a contextual toolbar. Show total selected, hidden/filtered selected count when applicable, Select all matching current query/filter, Deselect and Cancel. Preserve selection by stable track ID across scrolling/searching within the current collection. Select all must cover all matching results, including those outside the visible viewport. Explicitly communicate scope before applying bulk actions; never silently apply to other accounts or unrelated collections. Clear or reconcile selection on collection/account changes and removed/unauthorized IDs.

Support bulk download and local download removal on Android; playlist assignment, favorite add/remove and personal tag editing on supported clients; authorized metadata editing. Make bulk actions available consistently in relevant track collections, not solely in a special library screen. Provide appropriate undo for reversible favorite/playlist edits, without changing media-management policy. Optional swipe shortcuts may supplement, never replace, accessible actions; no gesture-only requirements.

### 3.4 Reusable multi-playlist picker

One reusable interaction for single tracks, bulk selections and website import organization. Search existing writable manual playlists, select several, create named manual playlists without leaving the workflow, and apply once. Show counts and existing membership; skip already-present memberships rather than creating duplicate entries. Smart playlists are rule-driven and not direct assignment targets unless converted through the existing supported workflow. Keep favorite state separate from playlist membership.

For mixed membership, show unambiguous state and do not silently remove membership when adding. Respect existing write permissions; return per-target results on partial failures. A direct add operation should not unexpectedly modify unrelated playlists.

### 3.5 Playback and errors

Persistent playback, current queue, shuffle/repeat, track position, session and listening-event semantics must survive navigation and temporary preview. Queue edits must not restart the active track unnecessarily. Retain proven crossfade, normalization, EQ, gapless and recovery behavior. Do not replace verified signal processing for cosmetic reasons.

A small status indicator communicates connectivity. Download progress/errors and retries live in Downloads; account/connection diagnostics show detailed sync errors and rejected events. Critical actionable errors remain visible, but routine technical details should not occupy Home and Library. Never hide failed operations as if successful. Offline state should distinguish cached metadata from playable local audio and stale server values.

## 4. Android — screen specification

### 4.1 Home

Purpose: choose something to listen to immediately. Header: profile, Home title, global Search. Compact configurable quick-access grid (favorites, downloaded music, history, user playlists, smart collections). Compact recently played preview, featured rediscovery collection with Play and Browse, playlist previews, other configurable sections. Retain existing recent additions, frequently/rarely played, unplayed, forgotten favorites, personal playlists and smart collection rules. Do not make every section a large dashboard card or duplicate the entire library. Empty sections normally hidden; new account gets helpful onboarding pointing to website import and native playlist creation. Empty pinned shortcuts remain browseable but cannot play nonexistent tracks. Home configuration (order, visibility, shortcuts, custom rules) belongs in Settings. Preserve all existing supported defaults/rules unless user changes them.

### 4.2 Library

Header plus compact Tracks / Artists / Albums / Tags browsing modes. Local search separate from Global Search. Compact sort selector, on-demand filters (favorites, offline availability, authorized personal/shared scope, advanced rule engine), Select entry, count and collection Play/Shuffle. Keep most vertical space for music. Remember view state; avoid a permanently expanded filter form. Artists/albums/tags display meaningful collection counts; opening a collection uses shared detail layout. Actual large list rendering should be efficient and scrollable, not a monolithic column of all controls.

### 4.3 Global Search

Dedicated screen opened from header. Search accessible tracks, artists, albums, manual/smart playlists and personal tags. Use meaningful result categories and standard track/collection interactions. Search cached accessible metadata offline; distinguish unavailable tracks. Recent searches can be cleared individually or all at once. Restore query and position on back. No external catalog discovery.

### 4.4 Artist / album / tag / favorites details

Shared compact header: collection identity, count, known duration, artwork or consistent fallback; collection Play, Shuffle, Download, Add to playlists and selection. Artist page can show album previews plus all tracks. Album page uses track order where available. Tags and favorites use the same track list and contextual interactions. Preserve sort/filter state and support bulk actions. No invented artist artwork or album metadata.

### 4.5 Mini-player

One compact horizontal row with optional artwork/fallback, title, artist, favorite, play/pause, next and thin progress indicator. Tapping title/artwork expands Now Playing. Keep it above bottom navigation; do not put permanent volume, repeat, EQ, crossfade or diagnostics controls in this component. Ensure long titles and large text do not hide essential playback controls. Define useful empty/paused/buffering states.

### 4.6 Now Playing

Focused studio atmosphere: collapse/back, playing-from context, artwork or restrained static record-inspired fallback, prominent title/artist, favorite, local/streaming indicator, seek bar with elapsed/total, shuffle, previous, play/pause, next, repeat, volume. Direct access to Audio Studio, playlist picker and Queue; compact Up next preview. Avoid oversized decorative artwork pushing essential controls out of reach. No simulated waveform/spectrum presented as real data. Actual audio visuals are not required. Use scroll/reflow for larger text and small screens; support lock screen/media session behavior already implemented.

### 4.7 Queue

Clearly separate active track from upcoming items; optional existing history access. Upcoming count/duration when known, drag reorder with accessible alternative, remove occurrence, clear upcoming, Play next/Add to queue from other views. Preserve active track, correct ordering, duplicate occurrences where the queue supports them, and shuffle/repeat semantics. Existing verified crossfade preload/reorder/cancel behavior must remain correct.

### 4.8 Playlists overview and details

Permanent bottom navigation destination. Overview: All / Manual / Smart, search, remembered grid/list layout and sort, pinning, offline state, playlist creation (+ offers Manual or Smart). Retain access to existing imported collections where supported. Details reuse collection header and track rows; manual playlist exposes Add tracks and Edit, smart exposes Edit rules and supported convert-to-manual workflow. Display actual download/sync state, not just a generic icon. Distinguish a one-time download selection from continuously keeping a playlist offline.

### 4.9 Manual playlist workspace

Two connected tabs, Available tracks and Contents, independent searches, filters and selections. Available tracks supports select all matching, membership state, preview and bulk add in visible result order. Contents supports select/remove, preview, reorder (disabled while filtered unless a clearly safe ordering workflow exists), rename and playback. Show current preview and Stop. Preserve original queue/order/index/position/state/modes when preview stops or ends; preview does not count as listening. Persist each successful mutation and show truthful save status; Done exits, not silently discards committed changes. Landscape may use a two-pane layout.

### 4.10 Smart playlist workspace

Name, understandable Include tracks where section, All/Any (AND/OR) switch, nested rule groups, field-specific operators and typed value controls, rule removal, sorting and optional limit separate from conditions. Preserve existing reusable rule engine and all supported fields (title, artist, album, genre, custom tags, duration, date added, play count, skip count, last played, favorite, playlist membership). Actual matching preview and validation before save. Editable starter templates such as Forgotten favorites, Never played, Frequently played. No simplified editor that loses existing nested conditions. Rules also reusable in Library advanced filters and Home customization.

### 4.11 Downloads

Purpose: offline collection and transfer management. Show device-local unique music bytes, downloaded track count and actual device free space/known applicable limits; separately show signed-in account's attributed server usage/quota/remaining allowance. Do not conflate server allowance with phone storage or invent a device quota. Unlimited and stale/offline states are explicit.

Download queue shows active, waiting, completed and failed work, actual progress where known, retry, pause/resume/cancel where supported or implemented safely. No fake percentage or unsupported control. Synced collections show state and last known progress. Downloaded music uses searchable/selectable compact rows with Select all and Remove selected downloads.

Support one-off bulk downloads from Library and relevant collection views: entire library, artist, album, tag, favorites, manual/smart playlist snapshot and arbitrary selected tracks. Keep existing automatic playlist sync as a distinct explicit choice. Before large/bulk transfer show track count, already available count, additional unique bytes estimate and available space; exact hash-aware accounting where manifests exist, disclose unknown estimates. Use durable existing transfer/offline architecture; do not launch unbounded per-track tasks or require creating a playlist to bulk download. Honor Wi-Fi preferences and recover interrupted transfers.

Local bulk removal must never affect server music. Explain retained shared offline references and actual reclaimable bytes, distinguish direct downloads from synced-collection references, and avoid automatic re-download surprises. If a desired removal is retained by an active sync, make this understandable and expose the existing appropriate sync-management action. Preserve established last-reference cleanup rules.

### 4.12 Metadata editor

Individual authorized metadata correction and personal tags, original filename shown, title/artist/album/genre/year as supported; recognize filename action with review. Bulk field changes affect only explicitly selected fields. Personal metadata/organization must not mutate another account's private records because a physical audio blob is shared. Detailed file import and large repair workspace remain website-first; no Android importer.

### 4.13 Audio Studio

Reachable directly from Now Playing and profile. Five-band EQ, real supported frequency labels/gain range, enabled state, Flat/Bass/Vocal/Treble and current custom settings. Curve must represent configured band gains (label accordingly) or actual verified response, not a fake measured spectrum. Show normalization toggle, crossfade duration 0–8 seconds, natural/gapless behavior with crossfade off (do not claim physical gaplessness beyond verified support), volume and reset audio processing. Settings apply to actual existing playback path, persist on appropriate client/account and do not unnecessarily interrupt playback. Disabled/unsupported states are truthful. Retain existing preset values and processing limits unless a verified technical requirement changes them.

### 4.14 Intelligent shuffle

Dedicated understandable configuration accessible from profile and playback shortcut. Preserve artist spacing, optional weighting of unplayed and forgotten favorites, and skipped-track preference, existing default policy and algorithm. Explain that it reorders own music without altering playlist membership or adding external content. Avoid changing default preferences unintentionally during visual redesign.

### 4.15 Listening statistics

Personal dashboard: Week/Month/Year/All time (use real supported date ranges or extend endpoint correctly), listening time, track starts, meaningful plays, skips, sessions and unique tracks/artists only if computed from genuine records. Metric-selectable calendar chart with real data, accessible values and zero-filled periods as appropriate. Top tracks/artists and history link to normal collection/track actions. Rankings and totals respect authorized account and selected period/metric. Do not fake sample data in production; retain legacy-count distinction and event idempotency.

### 4.16 Profile, Settings, Account, Devices, Diagnostics

Profile/avatar menu: listening statistics, Audio Studio, intelligent shuffle, Settings, Account, Devices, administration link only for authorized administrator (open appropriate website workspace).

Settings categories: Playback, Downloads, Appearance, Home, Library, Connection, Notifications, About/diagnostics. Use actual supported preferences; avoid duplicating conflicting settings. Appearance offers Compact/Comfortable, artwork and optional durations; Home section visibility/order/shortcuts/rules. Respect system text scaling. No elaborate theme editor required.

Account: identity, personal attributed server storage, logical library size when supported, device download bytes, remaining/unlimited quota, own devices and account security actions. Devices: current/other device labels, actual last activity, authorized revocation and existing session semantics. Do not expose server-wide user data to regular users.

Diagnostics: actionable connection, sync and listening-event state, safe retry and useful error detail. Preserve HTTPS and security boundaries. Sign-in/offline entry remain supported; review form ergonomics and keyboard/navigation behavior, not a new auth system.

## 5. Desktop website — screen specification

### 5.1 Shell and Home

Left sidebar: Home, Library, Favorites shortcut, Statistics, dedicated Playlists overview and pinned/visible playlists (manual and smart distinguished), Import music, Settings. Top bar: persistent global search, subtle connection indicator, profile/account. Central Home uses quick access, compact playlist previews, recently played and rediscovery sections with the same configurable semantics as Android. Sidebars are independently resizable/collapsible with remembered state. Right panel tabs Now Playing / Queue / Audio Studio; central workspace can expand for editing/importing. Persistent bottom bar: track/artwork, favorite, shuffle, previous/play/pause/next/repeat, seek, time, volume, queue/audio access. Navigation never interrupts audio unnecessarily.

### 5.2 Library, search and collections

Compact table with configurable columns, default useful title/artist/album/duration, optional tags, size, added date, play/skip counts, last played and other supported fields. Use existing data/permissions. Search, sort, filter, scope and advanced rules accessible without permanently showing all controls. Persist account/client column/density and sort settings. Support keyboard/range selection and contextual bulk operations per section 3; collection headers and global search equivalent in semantics to Android. Tables are responsive, with appropriate column hiding or contained scrolling. Do not offer device-download functionality on desktop unless actually supported; offline Android behavior is not a browser requirement.

### 5.3 Playlist overview, detail and builders

Overview and collection details follow the shared interaction model with desktop density. Two-pane manual builder: available tracks and contents, independent search/filter/selection, membership, preview, bulk add, reorder and truthful persistence state. Preview uses one audible output and restores the original session without recording a listen. Drag selected tracks to compatible writable manual playlists with accessible alternatives; no accidental changes while dropping onto other navigation elements. Smart builder uses the same full nested rule model, typed controls and actual preview as Android, with more room for groups/results. Narrow desktop fallback uses connected tabs.

### 5.4 Import workspace (website only)

Support current browser file/folder upload and authorized configured-server-folder import paths. Use a central workspace rather than a crowded modal. Drag/drop and file/folder picker where supported; configured roots remain authorization-restricted. Quick import remains possible without organization. Organized import:

1. Select files/folders; show selection count and size.
2. Analyze actual audio, metadata, content identity and validity; show original filename, proposed title/artist, album where available, duration/status, new/existing/needs review. Provide per-row corrections and bulk selection.
3. Optional organization: assign an album name, add to **multiple existing or newly created writable manual playlists**, assign personal tags. Album and playlist choices are independent and optional; no preselected real destination or forced organization. Allow different subsets within the same import to receive different assignments. Selecting a subset for organization must not silently exclude other files from import: separate import inclusion from assignment selection.
4. Review selected files, new unique physical bytes, duplicate reuse, logical bytes and applicable remaining quota. Calculate actual hash/metadata from authorized production import mechanisms or staging; label estimates before analysis. Do not expose other users' private media metadata through duplicate previews. Revalidate quotas and permissions at commit; preflight is not a reservation guarantee unless explicitly implemented.
5. Import through common existing enforcement; report success/duplicates/invalid/rejected/failed, assignment results and retry options. Existing identical authorized imports can be assigned to playlists without creating duplicate physical audio or memberships. Use canonical IDs and only assign tracks actually accessible after import. A failed file must not create phantom playlist entries. Preserve progress, cancellation and staging/recovery guarantees. New playlists may be created in this workflow; clearly report partial organization failures instead of claiming full success.

#### Metadata fallback contract

Read valid embedded tags first; fill missing/unknown fields from original filename. Recognize `Artist - Title.ext` by splitting the filename stem at the first valid literal ` - ` separator with nonempty sides, preserving remaining title text (e.g. `Artist - Song - Extended Mix.mp3` → Artist / Song - Extended Mix). Trim outer whitespace; do not split hyphens inside words or guess absent metadata. With unrecognized filename, use a reasonable filename title fallback, leave unknown artist where necessary. Treat a generated full-filename title and missing artist as repair candidates, not reliable embedded metadata. Preserve valid embedded values unless explicitly overridden after review. Do not infer album from folders or invent track numbers/artists automatically. Existing original filename stays available for repair and audit. Duration extraction is separate and must use valid audio metadata/probing. No acoustic matching or network metadata service required.

#### Metadata repair workspace

Select existing tracks, choose Recognize filenames (default missing/unknown only) or Edit selected fields, show before/after and skipped/conflicting rows, allow explicit review, apply safely, report errors. Preserve individually meaningful title/artist when bulk assigning album/tags. Metadata should be stored in appropriate authorized database records without rewriting content-addressed audio unnecessarily. Keep personal organization/account isolation, shared-library permissions, original file/hash and references intact. Reevaluate affected smart playlists/search/cache and synchronize corrected metadata to Android using existing mechanisms.

### 5.5 Audio and statistics

Right panel tabs Now Playing, Queue, Audio Studio; expose full audio controls in expanded workspace if needed. Use actual existing Web Audio/playback processing and supported fallbacks. Same settings intent as Android; preserve account/client preference scope and verified browser crossfade handoff, pause/Next, queue reorder and progress clamping. Desktop Statistics uses same actual metric definitions, selected periods and collection drill-down, with suitable charts and rankings. No sample numbers in production.

### 5.6 Settings and account

Use categories parallel to Android as applicable, retain account, session/device, appearance, Home, playback and library/sharing controls already supported. Users see own quota in Account and relevant import context. Keep diagnostics accessible without cluttering listening screens. Do not expose administrative data by role-inappropriate UI or API.

### 5.7 Separate administration workspace

This separation is a firm product decision. Enter intentionally from administrator profile menu; provide obvious return to personal music environment. Dedicated navigation: Overview, Storage, Users, Sharing, Backups, Diagnostics (existing server configuration actions in appropriate categories). Preserve all supported admin actions, authorization and safeguards. No requirement to build a full native Android administration panel.

Storage: unique managed audio bytes, configured global limit/remaining, filesystem capacity/free, deduplication savings, per-account attributed bytes and quota, historical/unattributed count/bytes. Distinguish logical library sizes from physical consumption. Use precise editable numeric limit inputs and units/unlimited controls, validation and explicit save feedback; sliders in illustrative concepts are not required. Preserve established first-contributor accounting: new unique audio charged once to initial importing account; later byte-identical imports and playlist memberships do not consume additional quota; shared read access does not charge; historical unknown contributors remain unknown and count globally; unlimited account respects global/physical limits; lowered limits preserve existing music. Do not redesign quota backend policy. Verify presentation and integrations only as affected.

## 6. Implementation scope classification

| Preserve and integrate | Redesign/refine | Extend where absent or incomplete |
|---|---|---|
| FastAPI/SQLite and existing migrations, authorization and sessions | Android shell, all music and management screens | Real-library manifest/metadata/event stabilization |
| Media3 and web playback, tested audio effects and queue logic | Desktop shell, central workspace, sidebars and playback bar | Reliable filename fallback and safe repair |
| Offline hash verification, sync and recovery | Track rows, context menus, responsive collection layouts | Reusable bulk downloads/local removal and progress/retry workflows |
| SHA-256 dedup and first-contributor quotas | Downloads/account/admin presentation | Multi-playlist picker and assignment from imports/selections |
| Smart rules, shuffle policies, statistics semantics | Manual/smart editors, audio/stats/settings | Optional album/playlist/tag organization in website imports |
| Existing QA fixtures and scripts | Error/status presentation and navigation consistency | Navigation-state retention, recent searches, keyboard/range selection, relevant display preferences and any actual missing supported fields |

Inspect the current implementation first to distinguish existing partial/full support from truly new work. Do not duplicate functioning features. Add migrations only when necessary and backward-compatible; no speculative rewrites. Optional gestures are secondary; prioritize reliable ordinary actions.

## 7. Realistic acceptance and testing

The earlier suite proved many individual functions but missed everyday UX and compatibility with the actual library. V2 acceptance requires both functional evidence and screen/workflow evidence, not just passing unit-test totals.

### 7.1 Isolated realistic fixtures

Use reusable synthetic and licensed/generated test audio only, isolated temporary accounts/databases/media roots and QA app. Populate empty account, ~120-track representative library, ~1,000-track browsing case, and ~10,000-track stress case. Stress fixtures may reuse generated blobs and distinct logical metadata appropriately; do not manufacture false storage results. Include 20–50 playlists where relevant, overlapping membership, multiple accounts, actual metadata fallback cases (valid embedded/missing/filename with additional separators), missing art, long titles, invalid media, unknown durations, verified manifests, mixed offline status, rejected/transient events, server unavailability, and active playback. Use realistic title and artist patterns, not just Track 1–3. Existing 122-track production library must not be modified by tests.

### 7.2 Workflow acceptance

| Workflow | Acceptance evidence |
|---|---|
| Browse and play | Compact rows, actual playback via row, meaningful empty state, no oversized repeated buttons. Back restores query/sort/scroll. |
| Bulk selection | Select all filtered matches beyond viewport; preserve deliberate hidden selection; show counts; correct target IDs; keyboard/long press works. |
| Download 100 tracks | Single bulk flow, exact additional unique bytes where known, correct existing-file reuse, progress and recovery, Wi-Fi behavior. |
| Remove local downloads | Bulk selection, truthful reclaimable space/reference retention, server library untouched. |
| Assign 50 tracks to 3 playlists | One picker, create/select several, existing memberships skipped, permissions and partial failure tested. |
| Import and organize | Quick import with no organization; optional album only, playlists only, both, subsets; exact duplicate quota reuse; rejection and failure recovery. |
| Repair metadata | Missing artist/title from filename, valid tags preserved, additional separators preserved, explicit override, no file rewrite/account leakage; Android cache reflects changes. |
| Playlist editor | Preview/Stop restore prior session, bulk add, remove, reorder and persistence; nested smart rules retained. |
| Player and audio | Navigation and layout do not regress Media3/Web Audio behavior; active queue, crossfade, normalization, EQ and existing lock-screen integration. |
| Storage and role separation | Own quota clearly distinct from device/disk/logical sizes; admin workspace isolated in UI and API. |
| Errors and offline | Missing manifest diagnosis, actionable sync retries, event handling, correct unavailable/stale states; no false success. |

### 7.3 Visual acceptance gates

Before marking each UI stage complete, generate and inspect actual rendered screenshots from the production UI (isolated QA variant or disposable browser server), not just layout markup or conceptual images. Cover Home, Library, collection, selection, context menu, playlist overview/editor, Downloads, mini-player/Now Playing, Audio Studio, Statistics, account/settings, desktop import/repair and separate administration. Include populated, empty, offline/error, long-title and active-playback states as relevant. Review portrait, landscape/desktop and narrow browser (~390 px) plus normal desktop (~1366×768 or larger), normal and larger text, touch targets, text clipping, overlap and scroll reachability. Compare with the design intent: music must occupy most of the ordinary browsing viewport, compact persistent controls, contextual advanced actions, coherent reusable components. Record actionable findings and fix before proceeding; no pixel-perfect requirement invented from mockups.

Measure large-library responsiveness (initial render, scroll, search, bulk selection) and investigate observed bottlenecks. Do not claim a numerical performance guarantee not agreed or measured. Use existing automation (Python, browser DOM, rendered Chrome, JVM, guarded emulator instrumentation and dedicated HTTPS/process-death harnesses). Run affected tests per checkpoint and full relevant regressions for final candidate. Preserve and report intentional environment/harness skips honestly. Actual AVD decoded-PCM evidence does not substitute for audible physical output.

## 8. Execution order and stopping condition

Use current release candidate as reusable foundation, keep the previous verified checkpoint recoverable, and document current implementation base. Work on an appropriate development branch without racing concurrent edits; preserve `main` until user-authorized merge. Update roadmap, UX specs, architecture/status/verification as appropriate. This specification supersedes conflicting old UX layouts, not approved functionality, security or storage semantics.

1. **Stabilize:** reproduce real-library defects, fix underlying causes with migration/recovery coverage, capture current populated screenshots and map existing support versus gaps.
2. **Shared foundations:** reusable navigation/state, track rows, collection controls, selection, context menu, multi-playlist picker, mini-player and responsive shell. Validate representative rendered journeys before repeating components across all screens.
3. **Android everyday UX:** Home, Library, Search, collections, player/queue; then playlists, Downloads and account/advanced screens. Reuse native playback/storage paths.
4. **QoL workflows and website:** implement bulk actions, import organization, safe metadata repair and required backend/cache extensions; adapt desktop shell/library/playlist workspace, complete profile/settings/Audio/Statistics and distinct administration. Sequence interdependent backend and frontend work as technically appropriate; do not postpone a necessary data change merely to follow numbering.
5. **Integrated candidate:** realistic fixtures, visual and workflow gates, full regression, build APK, update concise server startup/update and consolidated acceptance checklist. No production library or physical phone access during automated work unless explicitly authorized.

Execute autonomously with verified checkpoints, inspect failures, fix defects, rerun and commit/push tested changes. Do not stop merely after writing a plan. Do not repeatedly audit completed quota work after context compression. Do not create endless synthetic tests without a concrete requirement, observed regression or meaningful acceptance gap. Record what was actually tested versus not tested, exact commit and known blockers.

The owner is the product evaluator, not routine QA. Batch genuine subjective/hardware-only acceptance (actual Tailscale route, physical Pixel lock-screen, server-off local playback, audio quality/Bluetooth where used, final visual usability) into one release-candidate session. Do not request repetition of already confirmed physical checks unless regression or changed implementation warrants it. When implementation gaps are closed and automated/visual evidence is satisfactory, deliver candidate and stop for consolidated acceptance; do not claim release complete or merge without authorization.
