import requests
import urllib.parse
from fastapi import FastAPI, Form, Request
from fastapi.responses import HTMLResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles
from fastapi.templating import Jinja2Templates
from starlette.middleware.sessions import SessionMiddleware

import config
from matcher import sort_youtube_options
from models import MatchResult
from spotify_client import SpotifyClient

try:
    from youtube_client import YouTubeClient
except ImportError:
    YouTubeClient = None

app = FastAPI(title='Spotify to YouTube Converter')

app.add_middleware(SessionMiddleware, secret_key="super-secret-youtube-key")

app.mount('/static', StaticFiles(directory='static'), name='static')

templates = Jinja2Templates(directory='templates')
spotify_client = SpotifyClient()
youtube_client = YouTubeClient() if YouTubeClient else None
latest_matches = []


@app.get('/', response_class=HTMLResponse)
def index(request: Request):
    has_youtube_token = 'youtube_access_token' in request.session
    return templates.TemplateResponse(
        'index.html',
        {
            'request': request,
            'has_youtube_token': has_youtube_token
        }
    )

@app.get('/auth/youtube/login')
def youtube_login():
    params = {
        'client_id': config.YOUTUBE_CLIENT_ID,
        'redirect_uri': config.YOUTUBE_REDIRECT_URI,
        'response_type': 'code',
        'scope': 'https://www.googleapis.com/auth/youtube.force-ssl',
        'access_type': 'offline',
        'prompt': 'consent'
    }
    url = f"https://accounts.google.com/o/oauth2/v2/auth?{urllib.parse.urlencode(params)}"
    return RedirectResponse(url)

@app.get('/auth/youtube/callback')
def youtube_callback(request: Request, code: str = None):
    if not code:
        return {"error": "Authorization failed"}

    token_url = "https://oauth2.googleapis.com/token"
    data = {
        'client_id': config.YOUTUBE_CLIENT_ID,
        'client_secret': config.YOUTUBE_CLIENT_SECRET,
        'code': code,
        'grant_type': 'authorization_code',
        'redirect_uri': config.YOUTUBE_REDIRECT_URI
    }

    response = requests.post(token_url, data=data)
    if response.status_code == 200:
        tokens = response.json()
        request.session['youtube_access_token'] = tokens.get('access_token')
        request.session['youtube_refresh_token'] = tokens.get('refresh_token')
        return RedirectResponse('/')
    else:
        return {"error": "Failed to retrieve token", "details": response.json()}


@app.post('/convert', response_class=HTMLResponse)
def convert_playlist(request: Request, playlist_url: str = Form(...)):
    global latest_matches

    spotify_tracks = spotify_client.get_playlist_tracks(playlist_url)
    matches = []

    youtube_token = request.session.get('youtube_access_token')
    for track in spotify_tracks:
        if youtube_client and youtube_token:
            youtube_options = youtube_client.search_track(track, youtube_token)
        elif youtube_client:
            youtube_options = youtube_client.search_track(track)
        else:
            youtube_options = []

        sorted_options = sort_youtube_options(track, youtube_options)

        matches.append(
            MatchResult(
                spotify_track=track,
                youtube_options=sorted_options
            )
        )

    latest_matches = matches

    return templates.TemplateResponse(
        'review.html',
        {
            'request': request,
            'playlist_url': playlist_url,
            'matches': matches
        }
    )


@app.post('/create-youtube-playlist', response_class=HTMLResponse)
async def create_youtube_playlist(request: Request):
    form_data = await request.form()
    video_ids = []
    
    for key, value in form_data.items():
        if key.startswith('track_'):
            video_ids.append(value)

    youtube_token = request.session.get('youtube_access_token')

    if youtube_client and youtube_token:
        playlist_url = youtube_client.create_playlist('Converted Spotify Playlist', video_ids, youtube_token)
    else:
        playlist_url = 'https://www.youtube.com/'

    return templates.TemplateResponse(
        'success.html',
        {
            'request': request,
            'playlist_url': playlist_url
        }
    )


@app.post('/download', response_class=HTMLResponse)
async def download_videos(request: Request):
    form_data = await request.form()
    video_ids = []
    
    for key, value in form_data.items():
        if key.startswith('track_'):
            video_ids.append(value)

    if youtube_client:
        # Pass a default or dynamic playlist name. For now, hardcoded as 'Converted Spotify Playlist'
        result = youtube_client.download_tracks(video_ids, 'Converted Spotify Playlist')
    else:
        result = {'downloaded': 0, 'skipped': 0}

    return templates.TemplateResponse(
        'download_success.html',
        {
            'request': request,
            'downloaded': result['downloaded'],
            'skipped': result['skipped']
        }
    )
