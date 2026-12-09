from dotenv import load_dotenv
import os

load_dotenv()


# Runtime modes: local | lan | remote
MODE = (os.getenv("MODE") or "local").strip().lower()
if MODE not in {"local", "lan", "remote"}:
    MODE = "local"

APP_BIND_HOST = (os.getenv("APP_BIND_HOST") or "127.0.0.1").strip()
APP_PORT = int(os.getenv("APP_PORT") or "8000")
_configured_session_secret = (os.getenv("SESSION_SECRET") or "").strip()
SESSION_SECRET = _configured_session_secret or os.urandom(32).hex()
# Retained for older health-contract callers; account auth never accepts this value.
STREAM_ACCESS_TOKEN = ""
LAN_MODE = MODE in {"lan", "remote"}

# Storage roots
DATA_ROOT = (os.getenv("DATA_ROOT") or "downloads").strip()
MEDIA_ROOT = (os.getenv("MEDIA_ROOT") or os.path.join(DATA_ROOT, "songs")).strip()
BACKUP_ROOT = (os.getenv("BACKUP_ROOT") or os.path.join(DATA_ROOT, "backups")).strip()
TEMP_ROOT = (os.getenv("TEMP_ROOT") or os.path.join(DATA_ROOT, "tmp")).strip()
# Explicit server-side roots allowed for folder import. Separate entries with semicolons on all platforms.
MUSIC_IMPORT_ROOTS = [os.path.abspath(p.strip()) for p in (os.getenv("MUSIC_IMPORT_ROOTS") or "").split(";") if p.strip()]

# Proxy/remote policy
TRUST_PROXY_HEADERS = (os.getenv("TRUST_PROXY_HEADERS") or "0").strip() in {"1", "true", "TRUE", "yes", "on"}
ENFORCE_HTTPS_IN_REMOTE = (os.getenv("ENFORCE_HTTPS_IN_REMOTE") or "1").strip() in {"1", "true", "TRUE", "yes", "on"}

if MODE == "remote":
    if APP_BIND_HOST.lower() not in {"127.0.0.1", "localhost", "::1"}:
        raise ValueError("Remote mode must bind FastAPI to loopback; use the VPN's private HTTPS proxy for access.")
    if not ENFORCE_HTTPS_IN_REMOTE:
        raise ValueError("Remote mode requires HTTPS at the VPN proxy.")
    if len(_configured_session_secret) < 32:
        raise ValueError("Remote mode requires a stable SESSION_SECRET of at least 32 characters.")
