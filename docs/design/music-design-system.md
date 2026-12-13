# Music Library — unified UI design system

**Status: owner-approved visual and component system, 2026-12-12. Mandatory for the V2 production implementation on both PC and Android.**

Companion: `music-design-reference.html`, an offline, interactive responsive visual reference. The PC and Android modes render the same component vocabulary and sample state; they are not separate mockup files. The reference demonstrates composition and navigation, not production behavior. Sample music metadata, listening metrics, capacity estimates and playback progress are illustrative; no real media is played or imported. Some advanced actions are demonstrative rather than complete. The already approved V2 functional requirements remain binding. Do not copy the prototype's synthetic data, temporary event handlers or CSS implementation wholesale into production.

## 1. Identity and implementation boundary

One personal music player, two platform adaptations. Preserve the muted teal, dark studio palette; use small restrained colored collection symbols and a static record fallback for absent album art. Emphasize music, not server details. No new brand, fake album covers or fake live audio visualization. No Android import. Keep the existing FastAPI/SQLite and Media3 foundation, playback ownership, data/access boundaries, offline deduplication and verified functional workflows. This is a replacement visual system, not a feature reset.

### Shared tokens (logical px on web; dp/sp equivalent on Android)

| Token | Value | Use |
|---|---|---|
| `canvas` | `#11161D` | Main canvas and header |
| `navigation` | `#171E26` | Sidebar, phone bottom navigation, right panel |
| `surface` | `#1B222A` | Collection tiles, settings groups, workspaces |
| `control` | `#232D37` | Secondary controls |
| `line` | `#303B46` | Structural dividers, quiet borders |
| `primaryText` | `#E2E8F0` | Titles and body |
| `secondaryText` | `#A2AFBF` | Artist, descriptions, metadata |
| `accent` | `#93C5B7` | Play, selection, selected navigation, active state |
| `onAccent` | `#11231F` | Text/icons on accent |
| `selected` | `#253A38` | Selected navigation surface |
| `collectionTeal` | `#304B48` / `#ACD8CC` | Collection icon background/foreground |
| `collectionGold` | `#4B4032` / `#D4BE9E` | Same |
| `collectionViolet` | `#3D3B50` / `#B9B5D5` | Same |
| `artFallback` | `#29343F` / `#90A2B3` | Missing track artwork |

Spacing scale: **4 / 8 / 12 / 16 / 24 / 32**. Prefer these values for structural spacing, not per-screen guesses. Radius: small 6, controls 8, tiles and panels 10, featured/cover 12, sheets 16 top. Round only circular avatars/play controls. Use the same icon family (20–24 units, thin consistent outline, filled active heart/play as appropriate). Web uses a system sans stack; Android uses its native equivalent. Title 28px/26sp semibold; section heading 18; row title 13–14; supporting text 12–13. Android must respect system font scale. These are engineering defaults for the approved visual system, not a reason to clip or shrink text at accessibility scales.

## 2. Layout invariants

| Region | PC | Android |
|---|---|---|
| Navigation | 212px default left rail; compact 184px at narrow desktop widths | Bottom four tabs Home / Library / Playlists / Downloads, 64dp + system insets |
| App header | 64px, global search left, account and connection right | 60dp, app identity left, global search and account right |
| Main page inset | 24px, 20px when workspace constrained | 16dp |
| Page header | Title and subtitle left, primary action right, 58px minimum | Same composition, 48dp minimum, wrap actions below if necessary |
| Section separation | 24px | 20–24dp |
| Section internals | 12px | 12dp |
| Right workspace | 276px default, 236px when constrained; resizable/collapsible | Full-screen Now Playing / Queue / Audio Studio |
| Persistent player | 86px bottom, track/transport/volume | 66dp compact row above navigation, thin progress line |

Keep page header origin, content insets, button height and typography consistent when navigating. The whole shell is created once and survives navigation; playback ownership never belongs to a page. Main workspace scrolls independently; nav, header and player do not move. Apply real Android system insets instead of copying browser viewport pixels. Use content-width breakpoints (central workspace, not full monitor width): quick access two columns, four when sufficiently wide; preview columns become one when narrower than about 690px; wrap controls without hiding them. No forced horizontal page scrolling. Narrow web can use a collapsed navigation variant, not a separate design language. Keep desktop keyboard access and Android 48dp critical touch targets. Compact desktop density may reduce row height to the previously accepted 34–40px for table rows if two-line text remains legible; normal shared preview rows are ~52px, Android rows ~54–58dp, expanding for long text/accessibility.

## 3. Reusable production components — required ownership

The web should expose shared CSS tokens and structural classes plus common rendering helpers/templates. Android should expose theme/style tokens and reusable native view factories or shared composables compatible with its existing architecture. Do not require a framework migration. Platform implementation names can differ, but each conceptual component must have exactly one authoritative implementation per platform, configurable through typed inputs/slots rather than copied page-specific layouts.

| Component | Inputs / responsibility | Reuse |
|---|---|---|
| `AppShell` | Navigation destinations, active destination, account, connection, panel state, playback reference | Every normal screen |
| `PageFrame` / `PageHeader` | Title, subtitle, primary action and optional contextual actions | Home, Library, Import, Playlists, Statistics, Settings, collection and editors |
| `Section` / `SectionHeader` | Heading, optional count, trailing actions, child content | All pages; same heading rhythm |
| `ActionButton` / `IconButton` | Semantic variant primary/secondary/outline/ghost, icon, label, disabled, busy | All pages and dialogs |
| `TrackIdentity` | Stable ID, title, artist, artwork or fallback, unknown state | Every track row, player, queue, statistics, picker |
| `TrackRow` / `TrackList` | TrackIdentity, mode (preview/list/table/queue/selection), optional album/duration, favorite/download state, actions, selected state | Home, Library, artist/album/tag/favorites/playlist detail, Search, builder, Downloads, queue and rankings |
| `CollectionTile` | Identity, collection kind, actual count/state, icon/art fallback, action | Home shortcuts, playlists, album and artist results |
| `CollectionHeader` | Collection identity, count, duration coverage, supported action set | All detail screens |
| `FilterToolbar` / `SegmentedTabs` | View modes, scope, query, filter/sort, optional bulk selection | Library, playlists, builder, downloads |
| `SelectionToolbar` | Selected count, hidden count, eligible IDs, relevant actions | All track collections |
| `MenuSheet` | Header, list of authorized actions, optional content | Android bottom sheet; web context menu/modal |
| `PlaylistPicker` | Track IDs, writable targets, membership state, create/apply/retry | Track, selection, collection, player, web importer |
| `SettingsGroup` / `SettingRow` | Icon, label, description, accessory/toggle, action | Settings, Account, Audio, Downloads preferences, Admin |
| `StatusNotice` / `EmptyState` | State, human-readable explanation, retry or next step | All relevant screens, contextual only |
| `PlayerDock` / `NowPlaying` / `QueueList` | Shared playback state, track identity, actions, actual progress | Persistent dock and expanded/right-panel workspaces |
| `AudioControlGroup` | EQ bands, actual gain/preset, normalization, crossfade | Audio Studio, playback settings |
| `MetricTile` / `ActivityChart` | Real metric, unit, period, accessible values | Statistics; storage metrics where relevant |

A component's spacing, typography, border, surface, icon sizing, focus/selected/disabled state are defined in the component/theme, not its call sites. Page code owns composition and data, not duplicated visual styling. Variants reflect real semantics (table vs compact row, sheet vs menu, full vs mini player), never page names merely to make isolated screenshots look different. Content-dependent sizes are allowed: variable text, responsive grid, chart, full-width table, readable forms. All begin on the same PageFrame grid. Use a single shared maximum form width only where readability requires it, left-aligned to the common content grid; no arbitrary centered or half-width page containers.

### Production migration order (approved)

1. Inventory existing CSS/native style rules and shared interaction code. Capture baseline pages. Establish tokens, shell, page frame and component API. Verify before touching functional handlers.
2. Convert common controls, TrackIdentity, TrackRow and collection tiles. Replace all legacy per-page versions, including Home previews and rankings. Preserve accessible row actions, swipe, selection, dedup and transfer behavior. Convert every screen using shared primitives; no new parallel demo route.
3. Convert settings/forms, filter bars, empty states, menus, sheets and player. Keep specialized screens distinct only by data and composition. Delete dead styling after production consumers migrate. Avoid wholesale changes to tested backend or playback code.
4. Review cross-page visual coherence before signing off a single screen. Reuse existing V2 progress matrix; do not mark any functional gate complete based on this prototype. AGENTS.md records owner approval and makes this design mandatory.

## 4. Screen composition (same family, different purpose)

- **Home:** consistent PageHeader, quick access grid, compact featured rediscovery band, recently played and recently added vertical previews (up to four rows per section), playlist tile grid, other enabled nonempty sections. In two-column mode use independent sections without empty paired gaps. One-column on phone. No horizontal song strips/native scrollbar. Playlist/album collections may use wrapping grids. No fake tracks or cover art.
- **Library:** PageHeader, Tracks/Artists/Albums/Tags tabs, one shared toolbar; PC table with useful album/duration and optional columns. Android compact list with play, shuffle, discoverable bulk download, on-demand search/filter and Select. On Android tap/long press; desktop focus/select/double-click. Scope-aware bulk actions, metadata repair, keyboard shortcuts and all previous V2 semantics remain required.
- **Search:** PageHeader, one prominent query field, recents and categorized results. Reuse track and collection components. No permanent local-search placeholder in the global search bar.
- **Playlists:** PageHeader with New action, type tabs, sort/view controls, collection tiles or list. Details use CollectionHeader + TrackList. Empty screen has one helpful creation prompt. Manual builder uses same track rows in two panes PC, two connected tabs Android; smart editor uses same field/group system. Keep actual preview, nested rules and selection contracts.
- **Import:** website-only PageHeader, left-aligned file chooser/review workspace using standard panel, field, status and selection components. Human wording about duplicate reuse; implementation diagnostics remain in appropriate detail view. Optional album/multiple playlists/subsets/tags, no forced organization. Actual import and repair requirements unchanged.
- **Now Playing:** shared track identity and restrained cover/fallback, actual playback controls, visible queue and Audio Studio entry. On PC right workspace is the normal access, bottom bar persists; Android full-screen focus from compact mini-player. Expanded UI must not duplicate independent playback state. Queue and Audio Studio use common list/control components.
- **Downloads:** Android PageHeader, primary Download all action, local storage overview, transfer status, kept-offline collections, saved tracks. Separate server allowance. Reuse selection and track controls, actual transfer results and reference-aware estimates. No new media deletion policy.
- **Statistics:** same PageHeader and spacing; metric tiles, chart, top tracks and artists using shared identities and actions. Actual period/metrics only.
- **Settings/Profile:** grouped setting rows, same section headings and surface treatment; account, devices, appearance, connection, Home, audio and download preferences. PC administration distinct from listening. The phone offers only approved authorized link to website administration, not server forms.

## 5. Acceptance of the unified design (mandatory)

Prototype is a visual reference, not a passing implementation. Codex must produce actual running app screenshots, not generated concept images. At 1366x768 and 1920x1080 PC and phone portrait (~390dp), landscape and larger text, capture every primary page with the same account/data and session. Include right panel both open/closed, empty/sparse library, 120-track representative populated fixture, long titles, missing artwork and metadata, active playback/selection. Actual functional test gates from V2 remain. Review the screenshots as a contact sheet of successive pages and PC/Android pairs. Record component source paths, layout metrics, interaction checks and screenshot names/source SHA. Specifically:

- Header and page left edges aligned across Home, Library, Playlists, Import, Statistics and Settings (same viewport/shell state); width variation only intentional and documented.
- Shared component styles have single owners; inspect source and list each screen's component consumers. No duplicated row/button/header CSS or native view construction unless semantic variant justified.
- Same page in PC and Android recognizable by hierarchy, surface, typography, icon family, colors and action meaning; platform navigation differences intentional.
- No horizontal track-strip scroll, illegible/truncated ordinary title, clipped controls, empty dashboard cards or faux album art. Ensure true unknown duration states and readable labels.
- Music-first pages use available space for actual content, not forms or technical banners. Use the approved density targets where compatible with accessibility. Do not sacrifice interaction or existing features to fit arbitrary rows.
- Check keyboard focus, touch targets, responsive reflow and return navigation; preserve actual playback and data. Maintain the existing automated regression and isolated QA environment. Final subjective owner review cannot be replaced by a DOM overflow assertion.

## 6. Reference review and known limits

The HTML has a PC/Android switch and populated/sparse sample library selector (on desktop review toolbar). It includes Home, Library, Search, collection, Playlists, manual/smart builder, Import (PC), Now Playing, Queue, Audio Studio, Statistics, Settings, Downloads (phone) and an administration layout example. The example uses client-side in-memory state and some demonstration controls, not actual persistence, complete permissions, audio, transfer, import or rule evaluation. Its PC and Android view are browser renderings; Android native rendering, font scaling and real touch behavior are not verified here. Actual production requirements remain in the V2 documents; the owner has approved this reference as the visual direction. The reference does not prove that the production implementation meets it; production acceptance remains pending.
