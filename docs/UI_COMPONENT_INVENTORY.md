# Unified UI component ownership

Updated: 2026-12-12
Current source: `ui/website-shell` (record the verified implementation SHA in V2_PROGRESS)

This inventory records production owners and current consumers. It distinguishes a shared implementation from pages that still use legacy composition; it is not acceptance evidence by itself.

| Component | Website owner | Website consumers | Android owner | Android consumers | Migration state |
| --- | --- | --- | --- | --- | --- |
| Design tokens | `static/ui-shell.css` (`--canvas`, surfaces, text, spacing, radii, accent) | `templates/library.html` app shell and all `.app-console` views | `AndroidUi.kt` color constants and dp helpers | `MainActivity.kt`, dialogs and shared Android views | Foundation established; full screen contrast/render review pending |
| AppShell | `templates/library.html` shell; `static/ui-shell.js:createLayout` owns responsive rail/inspector state | all website destinations, right workspace and player | `MainActivity.kt` root shell and `PlaybackService.kt` playback ownership | all native destinations, persistent mini-player | Existing owners retained; migration review pending |
| PageFrame / PageHeader | `.page-frame`, `.page-header`, `.page-title` in `static/ui-shell.css`; common header in `templates/library.html` | Every top-level website view uses `.page-frame`; Home and Global Search additionally use the explicit shared header/content classes. Other view internals still need composition migration and visual review. | `MainActivity.kt` destination composition; `AndroidUi.pageFrame` foundation | destination roots pending migration; shared `sectionHeader` is in use | Partial; native migration deferred until PC work is accepted |
| Section / SectionHeader | `.section`, `.section-header`, `.section-heading`; existing `.panel` aliases | Home section headings; legacy panel headers elsewhere | `AndroidUi.sectionHeader`; `MainActivity.sectionTitle` delegates to it | native Home, Library, playlist, statistics and settings sections using `addSectionTitle` | Partial |
| ActionButton / IconButton | `.btn`, `.action-button`, `.icon-btn`, `.icon-button` in `static/ui-shell.css` | all template controls; Home uses explicit action aliases | `AndroidUi.action` and Android accessibility sizing | all MainActivity actions and dialogs | Shared owner; semantic conversion and visual review pending |
| TrackIdentity | `MusicShell.trackIdentity` in `static/ui-shell.js`; `.track-identity*` in `static/ui-shell.css`; optional fixed class aliases preserve established selectors | Home previews, global Search results, Library table title cell, queue, manual builder Available list and statistics track rankings/history; playlist Contents retains its specialized identity markup pending migration | `AndroidUi.trackIdentity` | `MainActivity.trackRow` and downstream consumers | Shared owner reused across the named PC consumers; remaining list variants pending |
| TrackRow / TrackList | `.track-row` and mode styles in `static/ui-shell.css`; list renderers remain in production page modules | Home preview and global Search use TrackRow classes; Library keeps its semantic table; queue, playlist builder and rankings use the shared TrackIdentity within specialized rows | `MainActivity.trackRow` and screen list owners | library, search, playlist and collection lists; other specialized rows remain | Partial; preserve semantic table/builder/queue variants |
| CollectionTile / CollectionHeader | Website collection markup/styles in `templates/library.html`, `static/ui-shell.css` | quick access and playlist overview; details pending common contract | `MainActivity.kt` collection screen composition | Android playlist and library collection destinations | Pending unified conversion |
| Filter / Segmented / Selection toolbar | shared CSS selectors and state in `templates/library.html` + `static/ui-shell.js` | Library and playlist builder; common reuse review pending | `MainActivity.kt` plus `TrackSelectionPolicy.kt` | Library, downloads and builders | Existing shared behavior; visual ownership review pending |
| MenuSheet / PlaylistPicker | website modal/picker templates and production handlers | track actions, bulk selection, importer organization | `MainActivity.kt` action-sheet and picker builders | track, selection, collection and importer flows where supported | Existing implementation; common visual consolidation pending |
| SettingsGroup / SettingRow | `.settings-*` styles in `static/ui-shell.css` and existing settings markup | account, preferences, admin and devices | `MainActivity.kt` settings row/group helpers | native profile and settings | Reuse inventory pending |
| StatusNotice / EmptyState | `.status-notice` and `.empty` in `static/ui-shell.css`; connection and import status variants | Import storage notice; library, home, connection and admin empties/notices still use specialized owners | `MainActivity.emptyState` and status presentation models | native destinations and downloads | StatusNotice owner and first PC consumer established; migrate remaining states |
| PlayerDock / NowPlaying / QueueList | `static/browser-audio.js` owns audio; website player/panel markup in `templates/library.html` | all website pages | `PlaybackService.kt` owns playback; `MainActivity.kt` renders dock/expanded views | all native pages | Preserve verified owners; common presentation review pending |
| AudioControlGroup / MetricTile / ActivityChart | production audio and statistics templates/styles | Audio Studio, statistics and storage summaries | `MainActivity.kt`, `StatisticsPresentationModel.kt`, `EqualizerPolicy.kt` | native Audio Studio and Statistics | Existing owners; shared visual review pending |

## Migration order

1. Tokens, shell and page frame; record baselines and verify shared source ownership.
2. Buttons, identity, rows/lists and collection tiles; migrate Home previews and rankings before other consumers.
3. Forms/settings, filters, empty states, menus, sheets and player.
4. Re-evaluate the cross-page and PC/Android contact sheets after the whole family is migrated.

The interactive design reference is illustrative. Production state, permissions, playback, import, offline behavior and data continue to come from the existing implementation.
