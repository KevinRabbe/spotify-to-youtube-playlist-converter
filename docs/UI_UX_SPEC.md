# Personal Music Library — UI and interaction specification

Status: proposed detailed UX plan for owner review; elaborates the approved roadmap without expanding product scope. Based on repository checkpoint 1774caa798637da0fa603051db09ee420e816c3b and the owner's approved desktop shell direction. This is a target specification, not a claim that every control already works. Implement alongside existing M4–M9 gates; preserve functionality and data. Where a capability is incomplete, do not expose a working-looking placeholder.

## 1. Product and design rules

- Personal music player first, administration tool second. Optimize for playing, finding, organizing and rediscovering music.
- Desktop browser is the primary library-management interface. Native Android is primarily for listening on the go and offline. Both use the same authorized server data; playback queues, position and audio settings are device-local.
- Use a compact dark interface as the initial visual direction, with neutral surfaces, a restrained accent, readable typography, proper icons, visible focus, and consistent spacing. No imitation of Spotify's visual identity.
- Artwork: show existing embedded artwork when available; otherwise one neutral music-note fallback. No generated covers, artwork fetching, album identification, cover editor or manual cover setup. Do not make artwork a prominent dependency of a layout.
- Keep everyday controls visible and advanced actions contextual. One consistent design for buttons, row actions, menus, forms, dialogs, tables and status messages. Icons have accessible names/tooltips; text for destructive or unfamiliar actions.
- Do not silently change queue, user data or server configuration merely by navigating, selecting a row, opening a dialog or editing an unsaved draft. Avoid nested scroll containers except where panes genuinely need independent scrolling.
- No external music search/download, lyrics, public profiles, subscriptions or recommendations from external services.

## 2. Desktop application shell

Target desktop structure (not pixel-perfect styling):

```text
+------------------+-----------------------------------+------------------+
| Music Library    | Search all music       Connection | Now playing    x |
| Home             | Page title        Page actions    | Track / artist   |
| Library          |                                   | Favorite / more  |
| Playlists        | MAIN CONTENT                      |                  |
| Statistics       | Page-specific toolbar             | Queue            |
|                  |                                   | Current track    |
| Favorites        | Independent content scrolling    | Upcoming tracks  |
| Pinned playlists |                                   | Clear upcoming   |
|                  |                                   |                  |
| Settings         |                                   |                  |
+------------------+-----------------------------------+------------------+
| Track + artist   | Shuffle Prev Play Next Repeat     | Volume / Queue   |
| Favorite / more  | elapsed -------- seek ------- end |                  |
+-------------------------------------------------------------------------+
```

- Left navigation: Home, Library, Playlists, Statistics, Settings. Favorites opens Library filtered to favorites; pinned playlist shortcuts open its detail. Highlight current location including subpages. Settings replaces Account as top-level destination; Account and Devices remain discoverable inside it.
- Global top search: typing shows a clearable query; Enter opens Library with that query; a search result never starts playback until explicitly selected for playback. Search authorized titles/artists/albums/genres; no external results. Preserve current queue and player. Browser back/forward restore navigation and relevant filters when practical.
- Page header: title, concise count or context, only relevant actions. No import controls on Home, Stats or Settings. Connection indicator is informational; selecting it opens a small status panel with last successful connection, retry and link to connection settings/help. Do not expose credentials or diagnostics containing private data.
- Left and right sidebars resize within sensible minimum/maximum bounds, collapse independently, persist personal layout preferences (local viewport-specific widths). Starting defaults: left 216 px, right 300 px, both adjustable; keep center usable. At narrower widths collapse right first, then left to icon rail or drawer. Never allow horizontal clipping of the player. On narrow browser screens use a drawer and sheet rather than three compressed columns.
- Right pane shows Now playing + Queue. Scroll queue independently. Toggle with player Queue button. Closing it does not change queue. Main content retains selection and scroll on same-page updates where safe; leave focus on initiating control after menu/dialog closure.
- Bottom player remains mounted across page navigation and search, independent of content re-render. Navigation must not rebuild the audio element, change playback state or initiate new sessions.
- Loading, empty, offline/unreachable, auth expired, forbidden and generic error are distinct states. Only show zero tracks when a successful server response confirms zero. Keep last confirmed results labeled stale when safely available for the same account; never show previous account's data. Retry is explicit, bounded and non-destructive.

## 3. Global playback, queue and track interactions

### Persistent player

Left: neutral icon/optional embedded artwork, title, artist, favorite toggle, track menu. Center: shuffle mode, previous, play/pause, stop (secondary control), next, repeat mode, seek bar, elapsed/total. Right: mute, volume, queue toggle, optional audio settings shortcut. No letter placeholders such as sh/rp/v.

| Control | Behavior / boundary |
| --- | --- |
| Play/pause | Resume/pause current item. With no current item but an existing queue, start first valid item. Disabled with no playable item. |
| Stop | Stop playback and reset position; retain queue. No deletion. |
| Next | Advance to next valid item; stop at queue end unless repeat-all. Explicit skip bypasses repeat-one. |
| Previous | Restart current song if more than 3 s into it; otherwise previous available item. Do not wrap unless repeat-all. |
| Seek | Pointer/keyboard accessible slider; actual duration and position. Disabled until seekable. Seeking does not count skipped time as listening. |
| Shuffle | Off / standard / smart, visible active state. Reorder upcoming tracks without interrupting current track or duplicating entries. Preserve already played history; no repeat until cycle exhausted unless user changes queue. |
| Repeat | Off / all / one, clear current mode. Natural end repeats current only in one; repeat-off ends rather than restarting final track. |
| Volume / mute | Device-specific, independent of other players. Restore previous nonzero level on unmute. |
| Favorite | Toggle personal favorite only, immediate feedback; revert if server rejects. |
| Queue | Open/close sidebar; never start playback. |

Buffering, paused, playing, stopped, ended, unavailable and retrying have distinct states. If connection fails, retain queue and position; offer retry. Bounded automatic recovery must not spin forever, expose raw errors or silently advance an entire queue. Missing/corrupt items show an explicit status; provide Skip and Retry.

### Queue semantics

- Play track from a Library/playlist/Home track list: build queue from that list's current visible playable order, starting at selected item. Context menu distinguishes **Play now** (play only chosen selection, replacing queue) from **Play next** (insert after active item) and **Add to queue** (append). Section/playlist Play all replaces queue with that collection. Shuffle play starts shuffled collection. Existing queue replacement is an explicit playback action, never a side effect of selection or navigation.
- Queue row: position, title, artist, duration, current/played indicator, drag handle for upcoming items, menu with Play now / Remove from queue / Move up/down. Queue occurrences have their own identity, even when same track is deliberately added twice. Shuffle cannot introduce extra copies.
- Clear upcoming preserves current track. Clear entire queue is separate and stops playback; confirm if currently playing. Removing queue entry does not remove a playlist/library reference. Removing current item is explicit: move to next available or stop if none; never retain an invalid current index.
- Reordering upcoming items preserves current item, position and historical entries. Keyboard alternatives to drag/drop. Persist queue, index, position and applicable modes per device; restore paused by default after full reload, no unexpected autoplay.
- Never remotely control another device from this interface. Devices page revokes access, not a remote player controller.

### Shared track row and selection model

Default columns: selection checkbox, track/title, artist, album (optional), duration, favorite, overflow menu. Optional columns genre, tags, date added, play count, skip count, last played; choose in Library view settings. Compact rows; truncate long text with accessible full title. Double-click title or explicit Play icon starts playback; single row click selects/focuses, not playback. Touch/narrow layouts use explicit play and menu.

Context menu (show applicable actions only):
- Play now / Play next / Add to queue.
- Add to playlist (existing personal playlist picker; create new option).
- Favorite / Remove favorite.
- Edit my track details (only supported fields and authorized personal overrides; never overwrite audio or shared metadata silently).
- Edit personal tags.
- Show track details (metadata, duration, availability, collection context; not raw filesystem paths).
- Remove from current manual playlist (playlist context only).
- Remove from my library (only if an owned removable reference exists; not a shared read-only collection).

Selection: Ctrl-click toggles, Shift-click selects range in visible ordering, checkbox toggles, select all matching visible results with explicit count, clear selection. Escape closes menu or clears selection, not stop audio. Filter changes clear hidden selections or explicitly disclose retained selection count; no invisible bulk operations. Bulk toolbar appears only with selection: count, Play next, Add to queue, Add to playlist, Favorite/unfavorite, Edit tags, Remove from applicable list/library, Clear. Disallow ambiguous mixed-scope destructive actions. Every operation identifies affected count and destination.

Use standard keyboard navigation and meaningful focus states. Space toggles playback only when not typing or activating another focused control. Escape closes active modal/menu first. Do not intercept browser shortcuts or keyboard input inside forms.

## 4. Home — enjoy and rediscover

Structure:

```text
Home                                      Customize
Recently played                   Play all | View all
  > Title    Artist    Duration       heart / menu
  > ...
Favorites                         Play all | View all
Forgotten favorites               Play all | View all
Recently added                    Play all | View all
My playlists / Smart collections  Open / Play / menu
... enabled sections in chosen order ...
```

- Compact track lists, typically 5–8 entries per section initially. Personal playlists and saved smart collections use simple compact rows with name, type, count, optional duration; no artwork grid requirement. Sections show title, relevant count, Play all, optional Shuffle, View all and overflow. View all opens the corresponding Library rule results or playlist detail. A zero-result enabled section shows brief contextual empty state, not a giant empty card.
- Available sections: recently played, favorites, recently added, personal playlists, frequently played, forgotten favorites, rarely played, unplayed tracks, user-defined smart collections. Default enable the core sections; proposed initial order recent, favorites, added, playlists, forgotten, frequent, rare, unplayed, smart collections. User can hide/show and reorder sections.
- Customize opens a single panel with checkboxes, drag/order buttons, Edit rule for automatic sections, Restore defaults, Save and Cancel. Changes are drafts until Save. Same account sees saved preferences across clients where supported; no global overwrite.
- Automatic sections use the shared rule engine with editable presets. Recently played sorts descending by last-played; favorites filter true; forgotten favorites = favorite and never played or not played in 90 days; rarely played = 1–2 starts; unplayed = zero starts. Relative time presets must remain relative when saved, not freeze today's date. Exact definitions and threshold labels are visible in editor. Smart collection shortcut opens saved rules; do not generate external recommendations.
- Home is not a second administration screen. No import, account creation, global backups or destructive collection controls here. Track context menu remains available.

## 5. Library — find, import, organize

Header: Library, authorized scope selector (All accessible / My library / named shared collection), total tracks and filtered count. Primary buttons Import music, Import folder. Additional configured server-folder import in Import menu if available to authorized user; do not offer arbitrary server path browsing.

Toolbar: search within library, quick filters All / Favorites / Never played / Available / Missing, Advanced filters, Sort, Columns. Advanced filter opens shared rule editor (Section 8). Clear filters resets query/filter only; no data deletion. Combined search/filter uses AND; show active filter chips, each removable. Sorting by header or selector stays consistent. Show selected count only when selected. View settings allow column visibility and density, persisted per account.

Main track table: shared track row and context menu. Scroll efficiently; pagination/virtualization if needed, not required for small collection. Selection actions as above. Explicitly show missing or unsupported tracks, not silently exclude unless filter requests it. No artwork-only browsing dependency.

### Import workflow

1. Import music opens native multi-file picker; Import folder opens browser folder picker (where supported). Server-folder scanning lists only configured allowed roots. Explain upload vs server scan and current limits.
2. Select destination from permitted writable collections; default private library. No extra confirmation for ordinary valid uploads. Show file count, progress and current status; do not block navigation or playback.
3. Display added, skipped identical duplicates, reused existing physical file for new authorized reference, filename conflicts, unsupported/unreadable and failed entries. Different recordings with same filename: keep both safely under distinct storage identity or skip; never overwrite. Resolve conflicts in a focused dialog if needed, with apply-to-remaining option.
4. Cancel stops remaining work where supported; already committed imports remain and are reported. Retry failed items only where file source remains accessible; otherwise reselect. Refresh library on success, retain filters or offer View imported tracks.
5. Extract standard embedded tags and artwork if present. No external lookup or manual artwork management. No import of external links. Respect upload caps and backend permissions.

### Metadata, tags, removal

Edit track details opens labeled form showing current values and editable personal fields. Save only changed fields. Shared global metadata edits require explicit existing permission; if unsupported, offer only personal title override and tags rather than fake fields. Bulk tags dialog: Add / Remove / Replace, existing tag suggestions, new tag entry, affected count, Save/Cancel; Replace clearly replaces personal tags. Tags do not modify audio metadata on disk.

Removal confirmation states exact operation and effect: Remove from playlist, Remove from my library, or (admin-only separate explicit action) permanently delete unreferenced physical media. Default library removal never deletes audio. A shared-only reference cannot be removed by a reader as if owned. Permanent deletion shows consequences and rejects remaining references. Do not hide a backend permission failure as success. No bulk physical deletion by default.

## 6. Playlists — overview and detail

Overview header: Playlists, Create playlist (manual), Create smart playlist. Search by name, filter All / Manual / Smart / Imported, sort name/updated/pinned. List rows: type badge or icon, name, track count, duration if known, pin state, menu. Click name opens detail; Play/Shuffle are explicit. Pin/unpin changes shortcut only. Imported existing playlists remain accessible, renamed/edited only as existing permissions allow; no external-source refresh/download.

Manual creation: name field (required, trimmed, length validation), Create or Cancel. Create opens dedicated builder with new playlist selected. Empty manual playlist is valid. Existing detail: Back, name, type, count/duration, Play all, Shuffle, Edit playlist (builder), Rename, Pin, Delete via overflow. Track table ordered by playlist; play from selected row starts there. Search inside playlist for viewing; reordering disabled when filtered/sorted away from actual order (or explain and clear filter). Removing track affects playlist only.

Delete playlist: confirmation name/count and statement that songs remain. Delete active playlist does not abruptly interrupt already constructed authorized queue. Smart detail: rules summary, Play all, Shuffle, Edit rules, Convert to manual, Rename, Pin where supported, Delete. Smart result is read-only membership/order: no manual add/remove/reorder. Conversion creates a new manual snapshot with chosen name; keep smart original, open new builder. Empty smart results are valid and show rule edit action. A smart collection updates on relevant data refresh; existing playing queue remains a snapshot until explicit replay.

### Dedicated manual playlist builder

```text
< Back to playlist    Editing: Evening music         Done
+----------------------------------+-----------------------------------+
| Available tracks                 | Playlist tracks: 24 | 1h 32m     |
| Search [____] Advanced filters    | Search inside playlist (optional)|
| [ ] Title      Artist   Time [>] | 1  :: Title   Artist    Time [x]  |
| [x] ...                           | 2  :: ...                         |
| [x] ...                           | ...                               |
| 2 selected          Add selected >| Remove selected | Move up/down   |
+----------------------------------+-----------------------------------+
                     Persistent player
```

- Left pane is authorized library, with text search, common filters and full shared rule editor, not just individual search-and-add. Right pane is current playlist with count/duration; selection independent from left. Center action Add selected adds in visible order, deduplicates existing membership and reports added/skipped. Already included tracks display indicator. Double click/explicit add may add one; no accidental insertion from normal selection.
- Preview button on either pane temporarily plays selected track through a controlled preview state. One audio output at a time; save main queue/index/position/playing state, pause main, play preview with explicit Stop preview/Return to playback. Stop preview or close builder restores previous state and position; resume only if previously playing. Preview does not create permanent queue changes or falsely record full listens. No background overlapping audio. If preview fails, restore main player and show error.
- Right pane drag handles and Move up/down; keyboard alternative. Multi-remove prompts only if necessary, never deletes audio. Add/remove/reorder persist immediately with per-action feedback (no misleading Cancel or unsaved indicator); failed operation leaves previous confirmed state, reload/retry on conflict. Done returns to detail. If newly created empty playlist remains, keep it; deleting requires explicit action.
- Reordering when right search active is disabled until clear filter; maintain full playlist order. At narrow widths use tabs Available / Playlist with persistent selected count and add action instead of squeezed columns.
- Never make the owner search every track individually. Never require internal IDs. Test with overlapping playlists and generated tracks.

## 7. Statistics — understandable listening data

Header: Statistics, time scope selector (last 30 days / last 12 months / all time where supported), explanatory labels. Default recent trend plus all-time summary; clearly label periods rather than implying all cards share a range if backend supports only fixed intervals.

- Summary cards: actual listening time, track starts, meaningful plays, skips. Library track count/total duration/favorites are collection metrics, visually separate from listening metrics.
- Trend: compact daily or monthly chart, axis units, hover/focus accessible values, empty state. Use actual event totals; no fabricated historical listening time from legacy play counts. Display historical counts separately if duration is unavailable.
- Top tracks and artists: name, starts, meaningful plays, listened duration; allow sort by supported metric or label default ranking. Click track opens detail/Library filter; artist opens matching Library filter. Explicit Play control if appropriate. Recently played list links to authorized tracks.
- Define meaningful play threshold consistently on server and clients; distinguish track starts, actual time, skips and seek jumps. Browser and Android must use one authoritative event accounting model with stable IDs and safe retry; do not double count legacy and modern events. Stats never change when merely viewing a page. Refresh after accepted listening updates.
- No leaderboards, cross-account statistics or editing/deleting historical events from ordinary UI. Do not expose other users' history to administrators by default. No extra charts for decorative purposes.

## 8. Shared rule editor (Library, Smart playlists, Home, Builder)

One reusable form and one server-side rule evaluator. Context-specific actions, same field semantics. Library/Builder apply temporary filters; Smart playlist saves named rule definition; Home saves account preference for chosen section. Cancel restores original rule. Do not auto-save while typing.

```text
Match [ALL v] conditions
  [Artist v] [contains v] [___________] [Exclude] [Remove]
  Match [ANY v] conditions
    [Favorite v] [is v] [Yes v]          [Remove]
    [Play count v] [less than v] [3]     [Remove]
    + Add condition   + Add group
  + Add condition     + Add group
Sort [Last played v] [Ascending v]   Limit [100]
Preview results: 17 tracks / 58 min
                                      Cancel | Apply / Save
```

- Fields: title, artist, album, genre, custom tags, duration, date added, play count, skip count, last played, favorite, playlist membership.
- Field determines valid operator/value UI. Text: equals/not equals, contains/does not contain. Number: equals/not, greater/at least/less/at most (nonnegative, duration input minutes/seconds converts to seconds). Date: before/after/on, relative age where required by presets, never played/empty via explicit control. Favorite: yes/no. Tags and playlist membership: contains/does not contain, pick named existing items; never require IDs. No nonsensical comparisons like tag array > number. Backend rejects invalid shapes with controlled 400; editor highlights offending row. Avoid freezing relative date presets.
- AND/OR groups nest within backend limits (current max depth 6, 100 nodes, max result 5000); show limit errors, not silent truncation. Per-condition exclusion negates condition, group labels explain ALL vs ANY. Empty ALL group can match all if intentional (explicit Match all); empty ANY yields no matches or clear validation, consistently across clients. Support clear/reset; no invalid empty-string hack for never-played.
- Sort and result limit optional; show effective maximum and result count/truncation if applicable. Result preview is debounced or explicit, read-only, cancellable; last response wins. Display errors near fields rather than replacing library with blank screen. No API requests on every keystroke without debounce.
- Saved smart rules remain dynamic; preview does not save. Prevent circular dependencies. Current backend supports manual/imported membership and rejects smart dependencies; do not expose smart membership until graph validation, authorization and recursive evaluation are implemented and tested. If manual-only restriction remains, clearly document it rather than claim dependency support.
- Favorite/tag/listening changes feed same authoritative rule inputs on both clients. No separate inconsistent rule implementations for Home and Builder.

## 9. Settings and account management

Use a page with tabs/section navigation: Playback, Appearance, Account, Devices, Library & sharing, Server (admin), with context-specific Save/Cancel. Immediate playback controls (volume, toggle shuffle) remain immediate; settings drafts use Save where multiple related inputs exist. Clearly indicate device-local vs account-wide settings. Do not show credentials or secrets.

### Playback
- Audio settings: gapless enable, crossfade duration/off, equalizer presets and bands/off/reset, volume normalization on/off, standard/smart shuffle rules (avoid repetition, same-artist spacing, favorites weight, less-recent/less-played preference, skip down-ranking). Defaults optional/off except normal playback; show active effect and availability on current client.
- Crossfade and gapless have explicit compatible behavior: crossfade when enabled takes precedence at transitions, gapless only when crossfade off; no claim of sample-perfect behavior until tested. Equalizer/normalization should not cause clipping or destructive audio changes. Reset affects this device only.
- Until a feature is implemented and verified, omit its setting or clearly label unsupported on current platform; never enable a no-op toggle. Preserve source files, no transcoding just for cosmetics. Settings changes apply without rebuilding queue when practical.

### Appearance
- Sidebar visibility/width, Library columns/density and Home customization shortcut. Reset layout returns defaults, not user data. No artwork setup, theme store or generated album artwork. Initial dark style; additional theme choices are not a required new feature.

### Account and Devices
- Account: current username, role, Sign out. Password change only if supported securely; no fake control. First-run administrator setup is separate unauthenticated screen.
- Device list: name, current-device marker, last activity if available, session state, Revoke (confirmation). Session list: current session, revoke others or selected session if supported. Revoking current session signs out. No remote playback controls. Sign out stops this client's playback, clears authorized data and credentials, returns to sign-in; never signs out unrelated sessions unless explicitly selected.
- Administrators see Users subsection: list username/role/active, Create user with password confirmation and role as supported, deactivate/reactivate with warning. No public registration, no viewing existing passwords, no accidental last-admin lockout. Ordinary users do not see administrative controls. Backend remains authority.

### Library & sharing
- List own private and shared collections, owner/access label and authorized members. Owners/admins manage grants according to backend; invite/select existing local account only. Regular readers cannot modify another collection. Revoking grant clearly warns about access and next successful offline reconciliation, not promise instant deletion on unreachable phones. Import destination selector respects write permissions. Personal favorites/tags/playlists remain independent.

### Server (admin only)
- Read-only connection/health/storage information, documented private VPN setup, configured import roots (read-only if configuration file managed), backup list/Create backup/Restore with explicit target and warning. Restore is destructive: confirm, backup before restore, validate selected backup, report outcome. Do not expose raw secrets, arbitrary path editing, public port forwarding or Funnel; do not put shutdown/restart buttons in ordinary music UI. Host-managed settings remain host-managed unless a safe authorized control actually exists.
- Regular users see connection status/help only, no server configuration, global backup/restore or permanent media delete.

## 10. Authentication and system states

Sign-in: server identity where relevant, username, password, Show password, Sign in, status/error. First run admin setup: username, password + confirmation, current minimum policy, Create administrator. No public registration. Failed login gives understandable error, no password in logs. Auth expiry takes user to sign-in with safe return destination; restore same-account state only. Don't expose stale private data after account switch. Never bypass HTTPS or permissions to simplify UI.

Connection banner distinguishes server unreachable, VPN unavailable if identifiable, unauthorized session, and loading. Offer Retry and connection help; no false 0 tracks. Display last confirmed data only for same authorized account and label stale; never pretend cached browser data is offline-playable. Server still required for browser streaming. Import/download failures show recoverable item-level status and clear explanation.

## 11. Native Android — listening-focused adaptation

Do not squeeze desktop three-column UI into phone. Use existing Kotlin/Media3 and a compact mobile layout; no full desktop management replica required by current roadmap.

```text
Personal Music                       Connection / Settings
[Search tracks...] 
Current tab contents
  Title / Artist       Favorite / Download / More
  ...
------------------------------------------------------------
Mini-player: title / artist               Prev  Play  Next
Home / Library / Playlists / Downloads
```

Proposed four destinations: Home (simple recently played/favorites when supported), Library, Playlists, Downloads. Settings from top bar. If Home not yet supported, prioritize Library/Playlists/Downloads and use no empty placeholder destination. Persistent mini-player above bottom navigation. Tap opens Now playing with title, artist, small optional artwork/fallback, seek, time, play/pause, prev/next, shuffle/repeat, favorite, queue and audio settings where supported. Queue sheet supports review and reorder/remove if implemented, device independent. Back closes sheet before navigation; doesn't stop playback. Notification/lock screen/Bluetooth commands go to Media3 service and same queue state.

- First connection screen: private HTTPS server origin, Connect, username/password sign-in, saved-session reconnect, Open downloaded music offline if an existing account has verified files. Explain Tailscale must be connected for online access. No requirement to download next streamed song. Local verified file preferred; otherwise stream. Offline-only queue contains available files only.
- Library: authorized songs, search and favorites, explicit play, download/remove download and menu. Status per track: not downloaded, queued, downloading (progress/cancel), verified offline, failed (retry), stale/unavailable. No automatic permanent downloads from streaming. Do not show all online tracks as offline-playable.
- Playlists: browse existing personal lists and authorized shared content, play/shuffle and Keep offline toggle on supported playlist types; show count, offline progress, errors and last successful sync. Smart playlist mobile access/sync only when server API supports correct dynamic membership; no dead controls. Full nested rule editing, bulk tags, metadata editing, imports, administration and backup/restore remain desktop-first, not required as Android duplicates.
- Downloads: downloaded songs and kept playlists, used storage (unique bytes, not sum of overlapping references), progress/status, retry failed items, Remove download/Stop keeping playlist offline with effect explained. Removing one reference does not delete media needed by another. Remove offline never deletes server originals. Wi-Fi-only shows Waiting for Wi-Fi, manual retry follows policy. Offline metadata/optional embedded artwork cached; no artwork chores.
- Settings: server URL and reconnect, account/device sign-out, Wi-Fi-only, sync status, audio preferences supported on device. Changing server/account stops playback and isolates cached data; no mixing account queues/metadata/credentials. Clearly distinguish offline access from server session validity. Sign-out disables access to prior account's cached files unless policy explicitly authorizes offline re-entry; protect privacy, don't silently destroy downloaded data. No owner-device testing or install without explicit session authorization.
- Online/offline state transitions preserve verified offline playback and independently queue listening events. A reconnect refreshes authorized manifest; failures retain accepted valid local data for offline use according to policy, rejected events remain queued and visible. Backend and device tests cover account isolation and stale references.

## 12. Permissions and destructive action matrix

| Action | Regular user | Admin | Scope |
| --- | --- | --- | --- |
| Listen/search/seek/download | Yes, authorized tracks | Same | Own device |
| Favorites/tags/history/preferences | Own only | Own only by default | Account |
| Create/edit/delete own playlists | Yes | Yes | Personal references |
| Import music | Writable authorized collection | Writable authorized collection | Deduplicated storage |
| Share/manage collection | Owner if permitted | Authorized admin | Explicit grants |
| Edit/remove shared reader's source | No | Only authorized management | Never implied by read access |
| Remove own library reference | Yes | Yes | No physical deletion by default |
| Permanently delete audio | No | Explicit, unreferenced only | Physical storage |
| Manage users/global backups/server config | No | Yes, authorized | Server |
| Revoke own sessions/devices | Yes | Yes | Session/account |

UI hides actions never authorized; disables temporarily unavailable ones with reason; server checks every request. Confirmation for permanent delete, restore, revoke, deactivate, clear playing queue and playlist deletion; ordinary reversible operations should not demand repeated confirmation. Always distinguish remove from queue/playlist/library/device vs delete physical file.

## 13. Implementation sequence and verification

This is not a mandate to skip unfinished correctness work or reopen all completed milestones. Follow ROADMAP and AGENTS. Make safe incremental changes; avoid a wholesale framework rewrite.

1. Shared shell, navigation, responsive panes, icons, connection states, reusable components and persistent player lifecycle. Establish browser regression harness using temporary server and synthetic fixture library (roughly 100 tracks with realistic names, durations, tags, overlapping playlists and histories; generated audio where needed, no cover generation). Verify desktop and narrow viewport layout.
2. Playback/queue semantics, event accounting, contextual controls, selection and error recovery. Resolve known duplicate-event, queue-end, repeat/shuffle and rule validation defects. Keep source of truth independent per device.
3. Library and import workflow, personal metadata/tags, permissions and safe removal. Reuse shared rule engine/editor; ensure correct typed operators and errors.
4. Playlists overview/detail, builder and preview isolation; smart rules and conversion; keyboard and drag/reorder. Reuse components rather than implementing new independent screens.
5. Home customization and stats, real listening values, responsive lists and meaningful empty states.
6. Settings/account/devices, supported audio features, Android listening-focused adaptation and offline states. Implement/verify remaining M4–M7 requirements in roadmap order as dependencies permit. Do not claim unsupported audio processing works.
7. Polish spacing/typography/focus and reduce large inline JS by extracting cohesive modules while preserving main:app and playback. No artwork project. Document final behavior.

Minimum acceptance (automated first):
- Navigation/search/layout changes do not interrupt active playback or lose queue/position; browser refresh restores same device paused.
- Distinguish server down vs actual empty library, auth expiry vs forbidden, and failed vs successful mutations. No blank UI masquerading as success.
- Each primary button has behavioral test covering its actual effect, not only DOM ID presence; menus accessible; no broken or placeholder controls. Test multiple viewport widths and keyboard operation.
- Import duplicate/conflict/failure; playlist bulk add/remove/reorder, preview restoring prior state; nested smart rule round-trip, invalid typed rules rejected, account preferences isolated.
- Queue next/previous/end/repeat/shuffle, no unintended repetition, listening-event dedup/retry; controls on all clients use correct device queue.
- Server authorization and physical deletion invariants; original music preservation checks; temporary fixtures only. No live owner library mutations during QA.
- Android offline/stream transitions, verified downloads, overlapping lists, failure/recovery, session/account separation; use instrumentation/emulator where feasible. Physical-only acceptance consolidated with owner, never one interruption per control.
- Update docs/STATUS.md and docs/VERIFICATION.md with actual test evidence. Keep implementation, automated verification and physical acceptance distinct. Commit/push meaningful checkpoints.

## 14. Decisions to review

The approved page-shell direction and artwork restriction are fixed by the owner's discussion. Proposed detail defaults here include dark compact style, panel widths, page names, Home ordering, player Previous threshold, paused restore, queue-context semantics, builder preview behavior, mobile tab arrangement, and device-local vs account preference placement. These are practical UX choices for review, not proof of existing implementation. No new product feature or runtime change is authorized by this document alone. Adjust details if owner feedback requires it; do not expand beyond the agreed roadmap.
