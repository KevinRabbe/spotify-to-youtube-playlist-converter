# Personal Music — Android UI and interaction specification

Status: approved design direction (owner approval, 2026-12-10). Companion to [Website UI and interaction specification](UI_UX_SPEC.md). The approved Android proposal supersedes earlier mobile mockups. This document specifies target behavior and presentation, not current implementation or verification status. Preserve existing Kotlin/Media3 playback, authentication, synchronization, offline data and server API. No backend storage-policy redesign is part of this work.

## 1. Design direction

The Android app is another interface to the same personal music platform, not a reduced library browser or a generic music player. The approved design weighting is approximately:
- 20% Spotify inspiration: quick access, personalized Home, intuitive listening workflows and mobile usability.
- 40% website: shared visual identity, hierarchy, component design, organization and customization.
- 40% our own functionality: intelligent shuffle, smart collections, personal tags, playlist management, offline listening and statistics.

These are qualitative design priorities, not literal pixel percentages. Do not copy Spotify branding or depend on external content or recommendations. The website specification remains unchanged. Preserve equivalent personal listening and organization capabilities; adapt presentation to touch and screen width rather than arbitrarily removing functionality.

## 2. Shared design system and application shell

Use the approved website palette as the starting point:
| Token | Color |
| --- | --- |
| Canvas | #11161d |
| Navigation and panel | #1e252e |
| Content surface | #1b222a |
| Control surface | #28323d |
| Active surface | #364e4b |
| Current track / selected surface | #263b39 |
| Primary text | #e2e8f0 |
| Secondary text | #94a3b8 |
| Accent | #93c5b7 |
| Text on accent | #182622 |
| Subtle border | #38434f |

Use clear typography, compact but touch-accessible rows, consistent spacing, restrained corner radii, proper vector icons, meaningful active states, and subtle borders. Larger title typography establishes hierarchy; artist, counts, duration and state use secondary text. Avoid large native test buttons, excessive boxes, crowded dashboards, ornamental gradients, and huge unused artwork placeholders. Existing embedded artwork may be displayed where useful; otherwise neutral icons. No generated covers, external lookup, manual artwork setup or album-cover management. Maintain readable contrast and accessible controls, including meaningful names for icon-only actions; respect Android system bars, text scaling and keyboard insets.

Portrait shell:
```text
+------------------------------------------------+
| Personal Music    connection  Search  Account  |
| PAGE TITLE                  contextual action  |
|                                                |
| Independent scrolling page content             |
|                                                |
| ...                                            |
+------------------------------------------------+
| progress ===================================   |
| Track title          Prev  Play/Pause Next Queue|
| Artist · elapsed / total                       |
+------------------------------------------------+
| Home       Library       Playlists   Downloads  |
+------------------------------------------------+
```

- Four primary destinations in the bottom navigation: Home, Library, Playlists, Downloads. Active destination visually highlighted. Home is the normal entry after first successful setup.
- Account/profile entry provides access to Settings and Statistics. Global Search accessible from the top; connection indicator opens contextual status. No server address/password inputs on normal listening pages.
- Persistent playback console above navigation shows track, artist, progress, elapsed/total where space permits, previous, play/pause, next and queue. Tap track information to expand Now Playing; queue button opens full queue directly. Progress and controls reflect actual Media3 state. No redundant player instances.
- Detail pages and editors can use a Back header; retain playback console wherever practical and never interrupt playback by navigating. Close active sheet/editor before exiting page. Preserve selected destination, list scroll, filters and relevant selections when returning.
- Expanded playback occupies its own workspace, dismissible to return to the same page. Responsive landscape/tablet layouts can show navigation/content/playback or both builder panes side by side, preserving the website's logical structure. Do not force three compressed columns into portrait.
- Loading, confirmed empty collection, disconnected, offline-ready, expired session, unavailable track and operation failure are distinct states. Do not render a failed fetch as an empty library. No dead controls pretending to implement unsupported features.

## 3. Home — primary listening experience

Home is the destination for enjoying, combining and rediscovering existing music. It is not a shortened library or an administrative screen. Preserve every website Home section and the shared rule engine.

Approved layout, with fictional example content:
```text
Home                                      Customize

[♡ Favorites      28 tracks] [≡ Evening music 24]
[+ Recently added 12 tracks] [≡ Gym           32]

FROM YOUR COLLECTION
Rediscover your favorites
19 songs you haven't played recently.
[Play mix]  [View tracks]  [Configure]

Recently played                         View all →
 > Night Drive       Parallel Lines       4:18 ⋮
 > Morning Light     Northern Lights      3:42 ⋮
 > Quiet Rain        Northern Lights      3:06 ⋮

Explore your music                All collections →
[Never played 14 tracks  >] [Rarely played 21  >]

Further enabled sections in configured order ...
--------------------------------------------------
Persistent playback console + bottom navigation
```

- Quick access: compact two-column collection shortcuts with neutral semantic icons, name and track count. Tap to browse; explicit playback action starts the collection. Shortcuts configurable, not fixed to sample content.
- Featured rediscovery: visually emphasized but restrained collection based on an existing editable smart rule; show what the collection contains and why. Play mix starts that collection; View tracks opens matching results; Configure opens its rule settings. No new recommendation engine, fake personalization or external data.
- Recently played: compact playable track list with title, artist, duration, current track indicator and overflow. View all opens full matching list.
- Explore your music: collection shortcuts for unplayed, rarely played and other enabled discovery collections.
- All sections are available: favorites, recently played, recently added, personal playlists, frequently played, forgotten favorites, rarely played, unplayed tracks, user-defined smart collections.
- Presentation differs by purpose: quick-access collection, featured collection, ranked/ordinary track list, collection list/shortcut. Do not render every section identically. Personal playlists may be pinned or frequently accessed. No fabricated ranking; use actual available history.
- Reuse website preset definitions and saved rule semantics, including relative time cutoffs and result limits. Empty collections receive concise explanatory states and a way to adjust rules where appropriate. Show accurate data for the signed-in account; when disconnected, use available account-scoped cached data with clear status.
- Playing a collection is explicit; opening it never changes the current queue. Filter/view all opens matching tracks, with normal Library actions.

### Customize Home

```text
< Customize Home                              Save
QUICK ACCESS
[:: Favorites ×]           [:: Evening music ×]
[:: Recently added ×]      [:: Gym ×]
[+ Add collection]

HOME SECTIONS · DRAG TO REORDER
:: Forgotten favorites   Featured collection   ⚙ [on]
:: Recently played       Track list            ⚙ [on]
:: Rarely played         Collection shortcut   ⚙ [on]
:: Unplayed music        Collection shortcut   ⚙ [on]
:: Frequently played     Track list            ⚙ [off]
:: Personal playlists    Collection list       ⚙ [on]

Restore defaults                    Add smart collection
```

Choose shortcut collections, reorder/remove them, enable/disable and reorder Home sections, select presentation, and configure each automatic section's rules, sort and limit. Add smart collection opens the reusable rule editor. Restore defaults affects Home presentation only; Save commits configuration, Back/Cancel discards unsaved changes with appropriate warning. Preserve account separation. Do not hardcode the illustrated counts or section contents. Reordering also has an accessible non-drag alternative.

## 4. Library — organization and search

```text
Library                                     Search ⋮
122 tracks · 8h 42m                   All libraries v
[Tracks] [Artists] [Albums] [Tags]
[All music] [Favorites] [Offline]           [Filter]
[Play all] [Shuffle]                  Select  Sort
--------------------------------------------------
 > After Hours        Signal Theory        5:24  ⋮
 > Distant Echoes     Signal Theory        3:56 ↓⋮
 > Morning Light      Northern Lights      3:42 ↓⋮
 > Night Drive        Parallel Lines        4:18 ↓⋮
 > Quiet Rain         Northern Lights      3:06  ⋮
--------------------------------------------------
Persistent player and navigation
```

- Scope selector: authorized library collections. Tracks, Artists, Albums and Tags are alternate browsing modes of the same authorized library. Opening artist/album/tag shows matching tracks using existing metadata and personal tags. No requirement for album artwork.
- Search, quick filters (All music, Favorites, Offline), advanced filters, sort property/direction, Play all, Shuffle and selection. Show active criteria and filtered counts. Advanced filtering uses the shared editor (section 8).
- Track rows: title, artist, duration, current-playing state, offline availability and overflow. Long titles truncate gracefully without losing accessible full text. Tap track plays from current visible collection; explicit play icon where presented. Tap current playing row may open Now Playing as proposed; do not inadvertently restart a track from browsing. Long-press enters multi-selection, not playback.
- Selection mode: replace regular toolbar with selected count, Add to playlist, Add to queue and other applicable actions (Play next, favorite/unfavorite, edit personal tags). Select all matching visible results, clear selection, clear/disclose hidden selections when filters change. Normal browsing controls return after selection exit. No accidental playback while selecting.
- Global search: tracks, artists, albums and playlists. Result groups distinguish entity types. Open a collection or artist to browse; play explicitly. No external search.
- Track overflow: Play now, Play next, Add to queue, Add to playlist, Favorite/unfavorite, offline action appropriate to state, Track details and applicable personal metadata/tag editing. Reuse across Home, Library, Playlists and Queue. Existing authorized removal actions preserve the server's current safeguards; no new permanent-deletion policies.
- Track details: metadata, personal tags, duration and availability. Editing authorized personal data uses explicit Save/Cancel and reports failure. No manual cover editor.
- Personal collection administration and imports not illustrated as new mobile workflows; preserve approved project scope and website capabilities. Do not invent additional features to fill screens.

## 5. Playlists — overview, detail, builder

Overview:
```text
Playlists                                Search  [+]
[All] [Manual] [Smart]                        Sort

PINNED COLLECTIONS
[≡] Evening music   24 tracks · 1h 32m     > ⋮
    Available offline
[≡] Gym             32 tracks · 2h 14m     > ⋮
    Available offline

SMART COLLECTIONS
[rule] Rediscover favorites   19 tracks    > ⋮
       Not played in 90 days
[rule] Recently added         12 tracks    > ⋮
[rule] Unexplored music        14 tracks    > ⋮
```

- Separate browsing from playing: name opens detail; play button starts collection. Show type, count, duration and offline state. Pinned collections and smart collections are recognizable without cover art. Filter all/manual/smart, search and sort.
- Plus opens manual or smart creation workflow. Manual names validated; creation opens builder. Smart opens shared rule editor. Existing imported collections remain accessible as appropriate.
- Playlist detail: Back, name/type/count/duration, Play all, Shuffle, Edit or Edit rules, playlist-level offline toggle/progress, search within, ordered tracks and contextual menu. Pin/rename and other existing authorized actions via overflow. Smart memberships/order come from rules; do not present manual reorder/remove for dynamic results. Reuse website conversion-to-manual behavior when supported.
- Keep available offline is an explicit setting; show progress, pending Wi-Fi, failure or verified completion as appropriate. Playback and browsing remain available during transfer.

### Mobile manual playlist builder

Portrait uses two connected workspaces; landscape/tablet uses side-by-side panes matching the website. Do not reduce builder to individual song searches.

```text
< Editing playlist
Evening music
[Available] [Playlist · 24]
Search music
Advanced filters
[x] Morning Light    [Preview]
[ ] Night Drive      [Preview]
[x] Quiet Rain       [Preview]
...
[Add 2 selected]

Switch workspace (retains filters and selections):

< Editing playlist
Evening music
[Available] [Playlist · 26]
26 tracks · 1h 39m
:: Daybreak          ⋮
:: Northern Sky      ⋮
:: Dusk              ⋮
:: Midnight          ⋮
:: Morning Light     ⋮
:: Quiet Rain        ⋮
2 tracks added successfully
[Done]
```

- Available workspace searches/filters authorized library, shows existing membership, supports multi-selection and preview. Add selected appends in visible order with clear added/skipped feedback, following website semantics.
- Playlist workspace shows actual order, count and duration. Reorder with drag handles or Move up/down, remove entries only from the edited playlist via existing controls, preview, and multi-selection. Preserve complete order when search/filter is active; disable ambiguous reorder.
- Preview follows website contract: temporarily pause main playback, preserve queue/index/position/state, stop preview restores original session and resumes only if it was playing. No overlapping audio or false listening statistics.
- Add/remove/reorder operations report accepted state; failures do not silently change confirmed membership. Done returns to detail. Workspace switches do not lose selection or filters. Narrow layout action bars remain reachable above system/keyboard/player insets.

## 6. Playback console, Now Playing and Queue

Persistent console is shared across primary pages. Expanded Now Playing uses available space for listening controls and information, not a giant generic cover.

```text
v             Playing from Evening music          ⋯
+-------------------------------------------------+
| [♪] Night Drive                           ♡     |
|     Parallel Lines                              |
| ✓ Playing offline · Audio source: device         |
| 1:38  ================●-------------  4:18       |
| Shuffle     Previous   PAUSE    Next    Repeat   |
| Volume  -----------------------●------ 65%       |
+-------------------------------------------------+
[Smart shuffle             ] [Audio settings       ]
[Active · Artist spacing   ] [Equalizer and effects]

Up next · 23 tracks                      Full queue
:: Quiet Rain        Artist 1            3:06  ⋮
:: After Hours       Artist 2            5:24  ⋮
:: Distant Echoes    Artist 3            3:56  ⋮
...
```

- Optional small embedded artwork or neutral icon. Track title and artist have prominence. Favorite updates account-specific state; if unsupported offline, communicate unavailable/pending state rather than claim success.
- Show actual current playback source (device/stream), buffering, paused, ended, error or retrying state. Seek slider and elapsed/total use real Media3 values; disable seek until supported.
- Play/pause, previous/next, shuffle and repeat follow the website's playback contracts. Explicit modes off/standard/smart and repeat off/all/one. Do not duplicate queue occurrences unintentionally, replay the last item with repeat off or reset position while changing view.
- Volume control represents appropriate device/media volume. No interference with other devices.
- Smart shuffle card opens configurable behavior (artist spacing, repetition, favorites, less-played or less-recent discovery, skipped-track downranking). Audio settings card opens dedicated audio interface. No dummy options.
- Up next lists actual upcoming items and supports full queue. Full queue shows current track, upcoming entries, order and duration; reorder upcoming via drag or accessible controls, Play now, Remove from queue, Clear upcoming and existing explicit queue-clear behavior. Queue occurrences retain identity; preserve current track/position when modifying upcoming entries. Queue operations do not change saved playlists.
- Android Back or collapse returns to preceding screen without stopping. Preserve playing state on orientation and app lifecycle transitions. Media3 service remains source of truth for in-app, background, lock-screen, notification and Bluetooth media commands.

## 7. Downloads — mobile-specific workspace

```text
Downloads
Device storage
486 MB · 94 unique tracks
[usage / progress]
Ready for offline listening

Synchronization                           Refresh
Evening music
22 / 24 tracks      [progress]
Downloading ...

Offline collections
Gym                         Up to date  ✓
Favorites                   Up to date  ✓
Individual tracks                       >

Wi-Fi only                               [on]
```

- Show verified downloaded music, actual unique storage consumption, kept-offline collections, individual tracks, active transfers, pending/failed work, retry and synchronization status. Display actual denominators for progress or storage bars; no fictional usage. Existing offline reference handling remains intact.
- Open a downloaded collection to browse/play available tracks. Track rows and playlist detail expose contextual download status: not downloaded, queued, downloading, verified, waiting for Wi-Fi, failed or unavailable.
- Use existing transfer/sync functionality and safeguards. Do not modify server originals through Downloads. No new deletion or storage-policy specification here.
- Synchronization progress is localized here and in the relevant collection, not a full-screen blocker. Listening and navigation continue during transfers. Wi-Fi-only policy and retries are understandable.
- When server unavailable, preserve verified offline listening. Do not display unavailable streaming tracks as playable offline. Reconnect refreshes authorized data and syncs listening events without resetting active playback. Respect current account/session isolation and offline access policy.

## 8. Reusable rule editor

One rule model/evaluator shared with website Library filters, Home collections, smart playlists and playlist builder. Mobile stacks conditions vertically for touch; no reduction in supported logic.

```text
< Edit smart collection
Forgotten favorites
Match [All conditions v]
+---------------------------------------------+
| CONDITION 01                            [×] |
| Favorite                                 v  |
| is                                      Yes |
+---------------------------------------------+
                     AND
+---------------------------------------------+
| Match ANY of these                       ⋯  |
| Last played                                 |
| More than                     90 days ago   |
|                   OR                        |
| Play count                                  |
| Equals                                  0   |
| + Add condition                             |
+---------------------------------------------+
[+ Condition] [+ Group]
Sort by                           Last played ↑
Result limit                          50 tracks
[19 matching tracks > Preview]
[Save collection]
```

- Typed field/operator/value editors, nested AND/OR groups, inclusion/exclusion, sort and result limit; same fields, validation, supported membership rules and relative dates as website.
- Add/remove/reorder conditions and groups as appropriate; clear group boundaries, collapsible complex groups if necessary. Use field-specific controls; no internal IDs.
- Preview matches and duration when available, with visible loading and error states. Preview does not save. Save commits named rule or Home preferences; Apply uses temporary filter; Cancel restores previous state. No competing rule engines or independent divergent mobile presets.

## 9. Statistics

Same account listening data as website: listening time, track starts, meaningful plays, skips, date ranges, trends, top tracks/artists and recent history. Compact vertical layout with a prominent listening-time summary and chart, secondary metrics, rankings and history link. Distinguish starts from meaningful plays, show actual time; no fabricated historical duration.

Selecting an artist/track opens corresponding authorized library results/detail. Date range clearly applies to displayed values; show stale/offline status if data cannot refresh. No separate mobile counts inconsistent with server event accounting. Statistics accessible from account/profile navigation; never remove this functionality because of screen size.

## 10. Settings, authentication and connection

Settings is categorized, not a large checkbox dashboard.

```text
< Settings
[K] Personal account
    Connected to your music server              >

LISTENING EXPERIENCE
Playback                    Gapless, crossfade  >
Equalizer & audio           Effects             >
Intelligent shuffle         Personal preferences>
Home & appearance           Collections, density>

LIBRARY AND CONNECTIVITY
Offline synchronization                         >
Library preferences                             >
Server connection                               >
Account & devices                               >
```

- Playback: repeat behavior, supported gapless/crossfade preferences. Equalizer & audio: supported presets/bands, normalization, disable/reset. Match website's compatible audio behavior; actual implementation/capability verification required before enabling options.
- Intelligent shuffle: configurable existing rules for repetition, artist spacing, favorites, less played/recent and skipped-track preferences. User can disable optional processing.
- Home & appearance: opens Home customization, relevant display/density settings; no cover setup.
- Offline synchronization: Wi-Fi policy, transfer/sync status and supported scheduling preferences.
- Library preferences: relevant personal browsing preferences and scope. No unsupported switches.
- Server connection: server address, connection status, reconnect and relevant private-network guidance. Account & devices: current identity, sign out, existing session/device management. Respect backend authorization; no new server administration surface implied.
- First launch: dedicated connection and sign-in form, password masked, understandable connection/auth errors. After successful authentication enter Home. Returning users reconnect automatically where possible and restore accessible listening workspace; no permanent credential inputs on main pages.
- Connection loss: visible non-blocking status, offline access and retry. Authentication/account changes never reveal another account's data. Reconnect must not replace active queue or interrupt verified offline playback.
- Settings drafts and immediate controls follow consistent Save/Cancel behavior. Clearly distinguish device audio preferences and account organization settings.

## 11. Implementation and acceptance

Use the same populated synthetic dataset concept as website (approximately 100–120 tracks, varied titles, artists, albums, tags, favorites, manual/smart playlists, realistic histories, overlapping downloads and long queues). Include some embedded and missing artwork; no cover-generation project. Use temporary test data, not the owner's live library.

Implement incrementally: shared UI components and shell; personalized Home and customization; Library and selection; Playlists and builder; shared rule editor; expanded playback and queue; Downloads; Statistics; settings and connection states. Preserve existing working service, API, account and offline behavior. Follow ROADMAP, AGENTS and VERIFICATION; no wholesale architecture replacement or unrelated feature expansion.

Automated acceptance includes:
- Realistic populated and empty/loading/error layouts; narrow portrait, landscape, larger Android screen and text scaling. No clipped controls or unusable scrolling.
- Home matches website capabilities; customization, editable rules, collection results and navigation persist correctly.
- Search, browse, selection, bulk add, builder preview/reorder and smart rules work rather than merely showing controls.
- Persistent player and Media3 controls remain synchronized through navigation, orientation, background, notification/Bluetooth and error recovery. Queue/playback remain device-independent.
- Offline playback, synchronization progress/failure/reconnect, account isolation and deduplication retain existing guarantees.
- Unsupported features clearly unavailable until implemented/verified. No placeholder buttons advertised as complete.
- Codex owns automated tests, integration checks, emulator/instrumentation, regression verification and issue resolution. Consolidate only genuinely physical acceptance; no owner-device install without authorization.
- Record actual evidence in project status and verification docs. Separate implemented, automatically verified and physical acceptance.

## 12. Approval boundary

Owner approved the Android proposal following the 20% Spotify / 40% website / 40% project functionality direction. The final approved screens supersede earlier generic mobile layouts. Illustrative track names, counts, listening totals and transfer states are fictional. Exact icon implementation, responsive breakpoints and accessible spacing may be refined during implementation without changing approved hierarchy or functionality. The website specification stays intact. No new storage or permanent-deletion policy is decided by this document.
