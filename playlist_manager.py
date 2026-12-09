import os
import json
import argparse

LIBRARY_PATH = os.path.join('downloads', 'library.json')
SONGS_DIR = os.path.join('downloads', 'songs')

def load_library():
    if not os.path.exists(LIBRARY_PATH):
        print("Library index not found. Add songs to your library first.")
        return {"songs": {}, "playlists": {}}
    with open(LIBRARY_PATH, 'r', encoding='utf-8') as f:
        try:
            lib = json.load(f)
        except json.JSONDecodeError:
            return {"songs": {}, "playlists": {}}

    if not isinstance(lib, dict):
        return {"songs": {}, "playlists": {}}

    lib.setdefault("songs", {})
    lib.setdefault("playlists", {})
    return lib

def playlist_display_name(playlists: dict, playlist_id: str) -> str:
    data = playlists.get(playlist_id)
    if isinstance(data, dict) and data.get("name"):
        return str(data["name"])
    return str(playlist_id)

def save_library(library):
    with open(LIBRARY_PATH, 'w', encoding='utf-8') as f:
        json.dump(library, f, indent=4)

def list_playlists():
    lib = load_library()
    playlists = lib.get('playlists', {})
    if not playlists:
        print("No playlists found.")
        return
    
    print("\n=== Playlists ===")
    for playlist_id, data in playlists.items():
        name = playlist_display_name(playlists, playlist_id)
        count = len((data or {}).get('video_ids', [])) if isinstance(data, dict) else 0
        print(f"- {name} ({playlist_id}) ({count} songs)")

def list_songs():
    lib = load_library()
    songs = lib.get('songs', {})
    playlists = lib.get('playlists', {})
    if not songs:
        print("No songs found.")
        return
        
    print("\n=== Songs in Library ===")
    for vid, data in songs.items():
        pl_ids = data.get('playlists', [])
        pl_list = ", ".join([f"{playlist_display_name(playlists, pl)} ({pl})" for pl in pl_ids])
        print(f"- {data.get('title', vid)} (Playlists: {pl_list})")

def find_duplicates():
    lib = load_library()
    songs = lib.get('songs', {})
    playlists = lib.get('playlists', {})
    print("\n=== Duplicates (Songs in multiple playlists) ===")
    found = False
    for vid, data in songs.items():
        pls = data.get('playlists', [])
        if len(pls) > 1:
            pretty = ", ".join([f"{playlist_display_name(playlists, pl)} ({pl})" for pl in pls])
            print(f"- {data.get('title', vid)} -> in: {pretty}")
            found = True
    if not found:
        print("No duplicate usage found.")

def find_orphans():
    lib = load_library()
    songs = lib.get('songs', {})
    print("\n=== Orphaned Songs (Not in any playlist) ===")
    orphans = []
    for vid, data in songs.items():
        if not data.get('playlists'):
            orphans.append(vid)
            print(f"- {data.get('title', vid)} ({data.get('filename')})")
            
    if not orphans:
        print("No orphans found.")
    return orphans

def cleanup():
    lib = load_library()
    orphans = find_orphans()
    
    if not orphans:
        print("Library is already clean!")
        return
        
    confirm = input(f"\nDo you want to delete these {len(orphans)} orphaned files? (y/n): ")
    if confirm.lower() == 'y':
        for vid in orphans:
            filename = lib['songs'][vid].get('filename')
            if filename:
                filepath = os.path.join(SONGS_DIR, filename)
                if os.path.exists(filepath):
                    os.remove(filepath)
            del lib['songs'][vid]
            
        save_library(lib)
        print("Cleanup complete!")
    else:
        print("Cleanup cancelled.")

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description="Manage your local music library")
    subparsers = parser.add_subparsers(dest='command', help='Command to run')
    
    subparsers.add_parser('list-playlists', help='List all playlists and their song counts')
    subparsers.add_parser('list-songs', help='List all songs in the library')
    subparsers.add_parser('find-orphans', help='Find songs not in any playlist')
    subparsers.add_parser('find-duplicates', help='Find songs that appear in multiple playlists')
    subparsers.add_parser('cleanup', help='Delete orphaned files and update library')
    
    args = parser.parse_args()
    
    if not os.path.exists('downloads'):
        print("No music data folder found yet.")
        exit(0)
        
    if args.command == 'list-playlists':
        list_playlists()
    elif args.command == 'list-songs':
        list_songs()
    elif args.command == 'find-orphans':
        find_orphans()
    elif args.command == 'find-duplicates':
        find_duplicates()
    elif args.command == 'cleanup':
        cleanup()
    else:
        parser.print_help()
