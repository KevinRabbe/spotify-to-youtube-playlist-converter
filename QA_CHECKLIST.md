# Personal Music Library QA Checklist

Use this checklist for lightweight regression checks after changes.

## App and navigation

- Start the app on `127.0.0.1` and complete first-run administrator setup, then sign in.
- Switch between Library, Playlists and Stats.
- Toggle the inspector and check a narrow window size.
- Confirm the page has no external conversion or download controls.

## Library

- Import a small set of audio files and a selected folder; confirm tags and duration populate where available.
- Import the same audio again and confirm it is skipped without another managed file.
- Search by title and artist.
- Sort by Recently added, Most played and A-Z.
- Filter by All, Available, Favorites and Never played.
- Select visible rows and try queue, playlist, title cleanup and delete actions.
- Toggle favorites and verify they remain after refresh.

## Queue and playback

- Add tracks to the queue from rows and menus.
- Verify play, next, previous, seek, volume, shuffle and repeat.
- Refresh and confirm the queue restores.
- Play a recent item and verify recent history updates.
- Check that a missing file produces a clear error without triggering a download.

## Playlists and stats

- Create, rename, pin and delete a local playlist.
- Rename and remove tracks from an existing imported playlist.
- Delete a playlist and confirm tracks referenced elsewhere remain.
- Confirm totals, favorites, top tracks and artists render.

## Accounts and devices

- Confirm unauthenticated API and audio requests are rejected.
- Create a regular user and confirm its playlists and favorites are private by default.
- Share a collection from its owner and verify the member can browse and stream it.
- Confirm a regular user cannot manage accounts, create global backups or permanently delete audio.
- Save separate playback positions on two devices and revoke one device.

## Retired routes

- `/convert`, `/download`, YouTube OAuth, downloader retry and job routes are unavailable.
- Existing audio files, playlists, favorites and listening stats remain accessible.
