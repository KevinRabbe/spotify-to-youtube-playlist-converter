# Shared playlists — approved QoL extension

Status: owner-approved for PC and Android, 2026-12-12. Add to the existing V2 goal without restarting or interrupting the current PC component migration. Schedule the shared backend/PC implementation at a verified boundary, then implement the Android presentation during its planned mobile phase. Preserve all existing music access, storage, offline and account guarantees.

## S01 — Visibility and ownership

One playlist, one owner, multiple listeners. New playlists are shared by default with authenticated users of this personal server. This is not public Internet access. The creator can set Private when creating a playlist or toggle it later with one action. Persist the visibility, owner and existing identity. Existing playlists remain private unless their owner explicitly shares them (preserve any already explicitly granted access). Migration must not silently disclose existing data. Apply the default consistently to new manual/smart/imported playlists and new named conversion snapshots where applicable. A read-only shared playlist is not a collaborative playlist.

- Shared: other signed-in accounts can discover, open, play, shuffle, queue, pin and download/sync the tracks they are already authorized to access.
- Private: owner-only discovery and listening, subject to existing explicit access policies; unauthenticated callers cannot discover either.
- Only the owner can change name, description, visibility, smart rule definition, membership/order or remove the playlist. Existing authorized server administration remains separate; normal admin listening does not imply collaborative editing.
- Visibility never grants additional track, collection, file, storage or account permissions. All read/list/search/detail/queue/artwork/stream and download paths enforce viewer authorization server-side. Filter inaccessible tracks before returning metadata, counts, duration or results. Show accurate accessible counts, not hidden titles/IDs. Do not copy songs, create duplicate playlists, or transfer ownership to the listener.

## S02 — Discovery and shared presentation

Reuse the approved playlist tiles, collection headers, action menus and picker components on each client. No extra permanent navigation tab or social system.

- Playlist overview filters: All playlists (own + accessible shared), My playlists (owned), Shared with me (accessible playlists owned by others). These combine with existing manual/smart/imported filters and search/sort/view preferences.
- Show a modest owner label and Shared/Private state in relevant cards and details. Shared details are the same music-focused collection screen with Play/Shuffle/queue/pin and Android download actions; hide editing, reorder, visibility and membership-write controls for nonowners.
- A creator sees a Share with other users toggle, enabled by default for new playlists, with clear Shared/Private wording. No recipient management, invitation or collaborator system. Reuse shared settings/sheet components.
- Add-to-playlists picker and import assignment list only writable manual targets. Do not present other people's shared lists as write destinations.
- Home shortcuts, global search, collection browsing and statistics links honor the same visibility/access rules. Favorites remain personal. Discovery stays within this server.

## S03 — Personal use and live updates

Pin/shortcut and offline subscription are per listener, never properties changed on the owner's behalf. Pinning does not clone a playlist. Owner edits are visible to listeners on normal refresh/sync, including reorder and smart results. For shared smart playlists evaluate the owner's defined collection/rules using existing owner semantics, then intersect with the viewer's authorized tracks; do not silently substitute the viewer's personal history or expose private raw rule values/history. Reuse the rule engine and enforce all permissions.

Android retains the existing difference between one-time download and Keep playlist offline; each listener can opt in/out independently. Maintain local exact-hash deduplication and existing reference/account boundaries. On reconnect after visibility/access change, refresh availability, remove inaccessible playlist discovery/shortcut/subscription and reconcile its existing offline references using current offline policy; preserve other still-authorized references, independent downloads and existing data safeguards. Do not promise immediate remote changes while a phone is disconnected. Never make a separate physical copy solely because a playlist is shared. Existing quota attribution remains unchanged.

## S04 — Acceptance

Use disposable accounts A (owner), B (listener), C (restricted/other account), and generated audio with mixed track access. Reuse API, browser and native QA harnesses; no live data or physical phone commands. Record source SHA, commands, results and actual screenshot paths. Extend V2_PROGRESS with S01–S04 rows at the next synchronized checkpoint.

1. Migration retains old privacy and playlist identities/membership; creating a new playlist defaults to Shared; creating Private and toggling visibility persist and survive reload.
2. B discovers/opens A's Shared playlist via overview/search/Home as appropriate and plays only authorized tracks; C cannot infer or stream inaccessible audio or read private playlist metadata. Test direct ID/API requests, not only hidden buttons. Existing account isolation tests remain valid for explicit Private fixtures.
3. B cannot rename, reorder, add/remove tracks, alter rules/visibility or remove A's playlist, including via crafted API requests and multi-picker/import paths. A can edit; B sees updated authorized results without making a duplicate. Repeat for manual and supported smart/imported variants.
4. B can independently pin and unpin; A's preferences unchanged. Android B can independently keep shared playlist offline and stop syncing; verified files reused, no extra quota charge; playlist sync responds to owner edits and visibility changes on reconnect. Other authorized offline refs remain intact. Private fixtures, role isolation and offline transfer regressions pass.
5. Actual PC and native Android screenshots of own shared/private and another user's shared playlist: same shared visual family, discoverable visibility toggle for owner only, no edit controls for listener, accurate offline and accessible counts. Keep mobile listening/organization focused and administration on PC.

This is a bounded QoL feature, not a new redesign. Do not add social profiles, public links, collaboration, external music sources or unrelated changes. All existing V2 acceptance gates remain in force.
