"""Carries out the actions on Windows."""
import ctypes
import os
import subprocess
import threading
import time
import webbrowser
from ctypes import wintypes
from urllib.parse import quote

# Windows' own number for each key.
KEYS = {
    "backspace": 0x08, "tab": 0x09, "enter": 0x0D, "shift": 0x10, "ctrl": 0x11, "alt": 0x12,
    "escape": 0x1B, "space": 0x20, "page up": 0x21, "page down": 0x22, "end": 0x23, "home": 0x24,
    "left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28, "printscreen": 0x2C, "delete": 0x2E,
    "win": 0x5B, "f4": 0x73, "f5": 0x74, "f11": 0x7A,
    "mute": 0xAD, "volume down": 0xAE, "volume up": 0xAF,
    "media next": 0xB0, "media previous": 0xB1, "media play": 0xB3,
}
KEYS.update({letter: ord(letter.upper()) for letter in "abcdefghijklmnopqrstuvwxyz"})

# These need an extra flag, or Windows can mistake them for the number pad.
EXTENDED = {"page up", "page down", "end", "home", "left", "up", "right", "down", "printscreen", "delete",
            "win", "mute", "volume down", "volume up", "media next", "media previous", "media play"}

MOVE, LEFT_DOWN, LEFT_UP, RIGHT_DOWN, RIGHT_UP, WHEEL = 0x1, 0x2, 0x4, 0x8, 0x10, 0x800


# --- Keyboard ---------------------------------------------------------------

def _key(name, up=False):
    flags = (1 if name in EXTENDED else 0) | (2 if up else 0)
    ctypes.windll.user32.keybd_event(KEYS[name], 0, flags, 0)


def press(keys, times=1):
    """press("enter"), press("ctrl+shift+t"), or one after another: press("ctrl+a, backspace")"""
    for _ in range(times):
        for together in keys.split(", "):
            names = together.split("+")
            for name in names:
                _key(name)
            for name in reversed(names):
                _key(name, up=True)


class _KeyInput(ctypes.Structure):
    _fields_ = [("vk", wintypes.WORD), ("scan", wintypes.WORD), ("flags", wintypes.DWORD),
                ("time", wintypes.DWORD), ("extra", ctypes.c_size_t)]


class _MouseInput(ctypes.Structure):  # only here because it sets the size Windows expects
    _fields_ = [("dx", wintypes.LONG), ("dy", wintypes.LONG), ("data", wintypes.DWORD),
                ("flags", wintypes.DWORD), ("time", wintypes.DWORD), ("extra", ctypes.c_size_t)]


class _Either(ctypes.Union):
    _fields_ = [("key", _KeyInput), ("mouse", _MouseInput)]


class _Input(ctypes.Structure):
    _fields_ = [("type", wintypes.DWORD), ("either", _Either)]


def typing_events(text):
    """One press and one release for each character, in any language."""
    text = "".join(c for c in text if c.isprintable())[:1000]
    units = text.encode("utf-16-le")
    events = []
    for i in range(0, len(units), 2):
        for up in (0, 2):
            event = _Input(type=1)
            event.either.key = _KeyInput(0, int.from_bytes(units[i:i + 2], "little"), 4 | up, 0, 0)
            events.append(event)
    return (_Input * len(events))(*events)


def type_text(text):
    events = typing_events(text)
    if len(events) and not ctypes.windll.user32.SendInput(len(events), events, ctypes.sizeof(_Input)):
        raise OSError("Windows blocked the typing")


# --- Mouse ------------------------------------------------------------------

def _mouse(flags, dx=0, dy=0, data=0):
    ctypes.windll.user32.mouse_event(flags, dx, dy, data, 0)


def move(dx, dy):
    _mouse(MOVE, dx, dy)


def scroll(amount):
    _mouse(WHEEL, data=amount)


def click(kind):
    down, up = (RIGHT_DOWN, RIGHT_UP) if kind == "right" else (LEFT_DOWN, LEFT_UP)
    for _ in range(2 if kind == "double" else 1):
        _mouse(down)
        _mouse(up)


_release = None


def hold(down):
    """Holds the left button for dragging. Lets go by itself after a minute, in case the watch vanishes."""
    global _release
    if _release:
        _release.cancel()
        _release = None
    _mouse(LEFT_DOWN if down else LEFT_UP)
    if down:
        _release = threading.Timer(60, hold, [False])
        _release.daemon = True
        _release.start()


# --- Everything else --------------------------------------------------------

def open_folder(path):
    if not os.path.isdir(path):  # never opens files, so it can't start a program
        raise OSError(f"No folder at {path}")
    os.startfile(path)


def ring():
    """Plays a loud, rising sound for about 8 seconds, so you can find the laptop."""
    import winsound
    press("volume up", 50)
    for _ in range(8):
        for note in (880, 1175, 1568):
            winsound.Beep(note, 220)
        time.sleep(0.3)


class _Power(ctypes.Structure):
    _fields_ = [("plugged_in", ctypes.c_ubyte), ("flag", ctypes.c_ubyte), ("percent", ctypes.c_ubyte),
                ("saver", ctypes.c_ubyte), ("left", wintypes.DWORD), ("full", wintypes.DWORD)]


def status():
    """What the watch shows about the laptop. The battery is -1 if there isn't one."""
    user32, power = ctypes.windll.user32, _Power()
    known = ctypes.windll.kernel32.GetSystemPowerStatus(ctypes.byref(power)) and power.percent <= 100
    user32.GetForegroundWindow.restype = wintypes.HWND
    title = ctypes.create_unicode_buffer(200)
    user32.GetWindowTextW(wintypes.HWND(user32.GetForegroundWindow()), title, 200)
    return {
        "name": os.environ.get("COMPUTERNAME", "Laptop"),
        "battery": power.percent if known else -1,
        "charging": bool(known and power.plugged_in == 1),
        "window": title.value,
    }


def shutdown(option):
    # Waits a minute, so there's time to say "cancel".
    subprocess.Popen(["shutdown", option, "/t", "60"], creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def cancel_shutdown():
    subprocess.run(["shutdown", "/a"], capture_output=True,
                   creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))


def find_here(words):
    """Uses the Find box that Ctrl+F opens in browsers and most apps."""
    press("ctrl+f")
    time.sleep(0.4)
    type_text(words)
    time.sleep(0.1)
    press("enter")


ACTIONS = {
    "ring": lambda _: threading.Thread(target=ring, daemon=True).start(),
    "sleep": lambda _: threading.Timer(1, lambda: ctypes.windll.powrprof.SetSuspendState(0, 0, 0)).start(),
    "shut down": lambda _: shutdown("/s"),
    "restart": lambda _: shutdown("/r"),
    "keys": press,
    "louder": lambda times: press("volume up", times),  # one press is 2%
    "quieter": lambda times: press("volume down", times),
    "volume": lambda level: (press("volume down", 50), press("volume up", level // 2)),
    "type": type_text,
    "click": click,
    "scroll": scroll,
    "lock": lambda _: ctypes.windll.user32.LockWorkStation(),
    "site": webbrowser.open,
    "folder": open_folder,
    "app": lambda program: subprocess.Popen([program]),
    "start app": lambda app_id: subprocess.Popen(["explorer.exe", "shell:AppsFolder\\" + app_id]),
    "search site": lambda detail: webbrowser.open(detail[0].replace("{}", quote(detail[1], safe=""))),
    "find here": find_here,
}


def run(action, detail):
    ACTIONS[action](detail)
