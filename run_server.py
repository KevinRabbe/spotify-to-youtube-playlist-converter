"""Start the music server from start_music_library.cmd with readable failures."""
import socket
import sys


def port_in_use(host: str, port: int) -> bool:
    with socket.socket(socket.AF_INET6 if ":" in host else socket.AF_INET, socket.SOCK_STREAM) as probe:
        probe.settimeout(1)
        return probe.connect_ex(("127.0.0.1" if host == "0.0.0.0" else host, port)) == 0


def disable_click_to_pause() -> None:
    """Windows consoles freeze the running program while text in them is selected."""
    if sys.platform != "win32":
        return
    import ctypes
    from ctypes import wintypes

    enable_quick_edit, enable_extended_flags = 0x0040, 0x0080
    kernel32 = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel32.GetStdHandle.restype = wintypes.HANDLE
    kernel32.GetConsoleMode.argtypes = [wintypes.HANDLE, ctypes.POINTER(wintypes.DWORD)]
    kernel32.SetConsoleMode.argtypes = [wintypes.HANDLE, wintypes.DWORD]
    handle = kernel32.GetStdHandle(wintypes.DWORD(-10 & 0xFFFFFFFF))
    mode = wintypes.DWORD()
    if kernel32.GetConsoleMode(handle, ctypes.byref(mode)):
        kernel32.SetConsoleMode(handle, (mode.value & ~enable_quick_edit) | enable_extended_flags)


def main() -> int:
    import config

    host, port = config.APP_BIND_HOST, config.APP_PORT
    if port_in_use(host, port):
        print(f"Something is already using {host}:{port}, most likely the music server in another window.")
        print("If your phone can connect, there is nothing to do. Otherwise close that window and try again.")
        return 1

    import uvicorn

    disable_click_to_pause()
    print(f"Starting Music Library on http://{host}:{port}")
    print("Press Ctrl+C in this window to stop.\n")
    uvicorn.run("main:app", host=host, port=port)
    return 0


if __name__ == "__main__":
    sys.exit(main())
