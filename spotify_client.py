import re
import json
import requests
from bs4 import BeautifulSoup

from models import SpotifyTrack


class SpotifyClient:
    def __init__(self):
        self.base_url = 'https://open.spotify.com'

    def extract_playlist_id(self, playlist_url: str) -> str:
        if 'playlist/' not in playlist_url:
            raise ValueError('Invalid Spotify playlist URL')

        playlist_id = playlist_url.split('playlist/')[1]
        playlist_id = playlist_id.split('?')[0]

        return playlist_id

    def get_playlist_tracks(self, playlist_url: str) -> list[SpotifyTrack]:
        playlist_id = self.extract_playlist_id(playlist_url)
        embed_url = f"{self.base_url}/embed/playlist/{playlist_id}"

        headers = {
            'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
        }

        response = requests.get(embed_url, headers=headers)
        response.raise_for_status()

        soup = BeautifulSoup(response.text, 'html.parser')

        # The embed page stores playlist data in a <script> tag
        # Look for the JSON resource data
        script_tags = soup.find_all('script')

        tracks = []

        for script in script_tags:
            text = script.string
            if not text:
                continue

            # Try to find the resource JSON blob
            if '"trackList"' in text or '"tracks"' in text:
                try:
                    data = json.loads(text)
                    tracks = self._extract_from_json(data)
                    if tracks:
                        return tracks
                except json.JSONDecodeError:
                    continue

        # Fallback: try to find __NEXT_DATA__ or similar embedded JSON
        for script in script_tags:
            if script.get('id') == '__NEXT_DATA__':
                try:
                    data = json.loads(script.string)
                    tracks = self._extract_from_next_data(data)
                    if tracks:
                        return tracks
                except (json.JSONDecodeError, TypeError):
                    continue

        # Fallback: scrape the meta tags for track URLs, then
        # fetch each track page individually for details
        if not tracks:
            tracks = self._extract_from_playlist_page(playlist_url, headers)

        return tracks

    def _extract_from_json(self, data: dict) -> list[SpotifyTrack]:
        """Try to extract tracks from embedded JSON data."""
        tracks = []

        # Navigate various possible JSON structures
        track_list = None

        if isinstance(data, dict):
            # Try common paths
            track_list = data.get('trackList', [])
            if not track_list:
                track_list = data.get('tracks', {}).get('items', [])
            if not track_list:
                # Deep search for tracks
                track_list = self._deep_find(data, 'trackList') or []

        for item in track_list:
            try:
                title = item.get('title', item.get('name', ''))
                artist = item.get('subtitle', item.get('artist', ''))

                # Duration might be in ms or seconds
                duration = item.get('duration', 0)
                if duration > 10000:  # Likely milliseconds
                    duration = duration // 1000

                album = item.get('album', '')
                if isinstance(album, dict):
                    album = album.get('name', '')

                if title:
                    tracks.append(SpotifyTrack(
                        title=title,
                        artist=artist,
                        album=album,
                        duration_seconds=duration
                    ))
            except (KeyError, TypeError):
                continue

        return tracks

    def _extract_from_next_data(self, data: dict) -> list[SpotifyTrack]:
        """Try to extract tracks from Next.js __NEXT_DATA__ JSON."""
        tracks = []
        try:
            props = data.get('props', {}).get('pageProps', {})
            state = props.get('state', {})
            # Navigate to the track data
            track_data = self._deep_find(state, 'trackList') or self._deep_find(state, 'tracks') or []

            for item in track_data:
                title = item.get('title', item.get('name', ''))
                artist = item.get('subtitle', item.get('artists', [{}])[0].get('name', ''))
                album = item.get('album', {})
                if isinstance(album, dict):
                    album = album.get('name', '')
                duration = item.get('duration_ms', item.get('duration', 0))
                if duration > 10000:
                    duration = duration // 1000

                if title:
                    tracks.append(SpotifyTrack(
                        title=title,
                        artist=artist,
                        album=album,
                        duration_seconds=duration
                    ))
        except (KeyError, TypeError, AttributeError):
            pass

        return tracks

    def _extract_from_playlist_page(self, playlist_url: str, headers: dict) -> list[SpotifyTrack]:
        """Fallback: scrape the main playlist page meta tags for track URLs,
        then fetch individual track embed pages for details."""
        tracks = []

        response = requests.get(playlist_url, headers=headers)
        response.raise_for_status()
        soup = BeautifulSoup(response.text, 'html.parser')

        # Find all music:song meta tags (these contain track URLs)
        song_metas = soup.find_all('meta', attrs={'name': 'music:song'})

        for meta in song_metas:
            track_url = meta.get('content', '')
            if '/track/' not in track_url:
                continue

            track_id = track_url.split('/track/')[1].split('?')[0]

            try:
                track = self._get_track_from_embed(track_id, headers)
                if track:
                    tracks.append(track)
            except Exception as e:
                print(f"Warning: Could not fetch track {track_id}: {e}")
                continue

        return tracks

    def _get_track_from_embed(self, track_id: str, headers: dict) -> SpotifyTrack | None:
        """Fetch a single track's embed page and extract its metadata."""
        embed_url = f"{self.base_url}/embed/track/{track_id}"
        response = requests.get(embed_url, headers=headers)

        if response.status_code != 200:
            return None

        soup = BeautifulSoup(response.text, 'html.parser')

        # Try to get title and artist from meta tags
        title_tag = soup.find('meta', property='og:title')
        desc_tag = soup.find('meta', property='og:description')

        title = title_tag.get('content', '') if title_tag else ''
        description = desc_tag.get('content', '') if desc_tag else ''

        # The og:title is usually "Song Name" and og:description contains artist info
        artist = description.split(' · ')[0] if description else ''
        album = ''
        parts = description.split(' · ')
        if len(parts) >= 2:
            album = parts[1]

        if title:
            return SpotifyTrack(
                title=title,
                artist=artist,
                album=album,
                duration_seconds=0
            )

        return None

    def _deep_find(self, data, key):
        """Recursively search for a key in nested dicts/lists."""
        if isinstance(data, dict):
            if key in data:
                return data[key]
            for v in data.values():
                result = self._deep_find(v, key)
                if result is not None:
                    return result
        elif isinstance(data, list):
            for item in data:
                result = self._deep_find(item, key)
                if result is not None:
                    return result
        return None
