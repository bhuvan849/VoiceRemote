"""Carries out the actions on Windows."""
import ctypes
import subprocess
import webbrowser
from urllib.parse import quote_plus

# Windows' own numbers for each key.
KEYS = {
    "mute": 0xAD,
    "volume down": 0xAE,
    "volume up": 0xAF,
    "next": 0xB0,
    "previous": 0xB1,
    "play": 0xB3,
    "left": 0x25,
    "right": 0x27,
}


def press(name, times=1):
    extended, released = 1, 2
    for _ in range(times):
        ctypes.windll.user32.keybd_event(KEYS[name], 0, extended, 0)
        ctypes.windll.user32.keybd_event(KEYS[name], 0, extended | released, 0)


def run(action, detail):
    if action == "key":
        press(detail, 5 if detail.startswith("volume") else 1)  # one press is 2%
    elif action == "volume":
        press("volume down", 50)  # down to zero, then up to the level asked for
        press("volume up", detail // 2)
    elif action == "lock":
        ctypes.windll.user32.LockWorkStation()
    elif action == "site":
        webbrowser.open(detail)
    elif action == "app":
        subprocess.Popen([detail])
    elif action == "search google":
        webbrowser.open("https://www.google.com/search?q=" + quote_plus(detail))
    elif action == "search youtube":
        webbrowser.open("https://www.youtube.com/results?search_query=" + quote_plus(detail))
