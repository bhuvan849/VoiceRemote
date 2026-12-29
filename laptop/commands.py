"""Turns spoken words into actions.

Nothing the watch sends is ever run as a program. If the words don't match
something below, or in my_commands.json, the laptop does nothing.
"""
import re

import timers
from personal import tidy

SITES = {
    "youtube": "https://www.youtube.com",
    "google": "https://www.google.com",
    "gmail": "https://mail.google.com",
    "github": "https://github.com",
    "whatsapp": "https://web.whatsapp.com",
    "instagram": "https://www.instagram.com",
    "maps": "https://www.google.com/maps",
}

# Each site's own search page. {} is replaced by the words. Add yours in my_commands.json.
SEARCHES = {
    "youtube": "https://www.youtube.com/results?search_query={}",
    "hotstar": "https://www.hotstar.com/in/explore?search_query={}",
    "netflix": "https://www.netflix.com/search?q={}",
    "prime video": "https://www.primevideo.com/search/?phrase={}",
    "spotify": "https://open.spotify.com/search/{}",
    "amazon": "https://www.amazon.in/s?k={}",
    "flipkart": "https://www.flipkart.com/search?q={}",
    "wikipedia": "https://en.wikipedia.org/w/index.php?search={}",
    "github": "https://github.com/search?q={}",
    "gmail": "https://mail.google.com/mail/u/0/#search/{}",
    "maps": "https://www.google.com/maps/search/{}",
    "google": "https://www.google.com/search?q={}",
}

APPS = {
    "calculator": "calc.exe",
    "notepad": "notepad.exe",
    "paint": "mspaint.exe",
    "file explorer": "explorer.exe",
}

# Exact phrases. The value is (action, detail, what the watch shows).
PHRASES = {}


def _add(phrases, action, detail, reply):
    for phrase in phrases:
        PHRASES[phrase] = (action, detail, reply)


def _keys(phrases, keys, reply):
    _add(phrases, "keys", keys, reply)


# Music and video
_keys(["pause", "play", "resume", "stop", "play pause"], "media play", "Play / pause")
_keys(["next", "skip", "next song", "next track"], "media next", "Next track")
_keys(["previous", "previous song", "previous track"], "media previous", "Previous track")
_keys(["mute", "unmute"], "mute", "Mute on / off")
_add(["volume up", "louder", "increase volume"], "louder", 5, "Volume up")
_add(["volume down", "quieter", "decrease volume"], "quieter", 5, "Volume down")

# Slides
_keys(["next slide"], "right", "Next slide")
_keys(["previous slide", "last slide", "slide back"], "left", "Previous slide")
_keys(["start slideshow", "start presentation"], "f5", "Slideshow started")

# Windows
_keys(["switch window", "switch app"], "alt+tab", "Switched window")
_keys(["close window", "close app"], "alt+f4", "Closed window")
_keys(["show desktop", "minimize everything", "minimise everything"], "win+d", "Desktop")
_keys(["maximize", "maximise", "maximize window", "maximise window"], "win+up", "Maximised")
_keys(["minimize", "minimise", "minimize window", "minimise window"], "win+down", "Minimised")
_keys(["start menu", "open start menu"], "win", "Start menu")
_keys(["screenshot", "take screenshot", "take a screenshot"], "win+printscreen", "Saved in Pictures > Screenshots")
_keys(["full screen", "fullscreen", "exit full screen"], "f11", "Full screen on / off")
_add(["lock", "lock pc", "lock laptop", "lock computer", "lock screen"], "lock", None, "Locked")

_add(["sleep", "go to sleep", "sleep pc", "sleep laptop"], "sleep", None, "Going to sleep")
_add(["shut down", "shutdown", "shut down pc", "shut down laptop", "turn off laptop", "turn off pc"],
     "shut down", None, "Shutting down in 1 minute. Say \"cancel\" to stop")
_add(["restart", "restart pc", "restart laptop"],
     "restart", None, "Restarting in 1 minute. Say \"cancel\" to stop")
_add(["cancel", "cancel timer", "cancel timers", "cancel shutdown", "cancel shut down", "cancel restart"],
     "cancel", None, "Cancelled")
_add(["find laptop", "find pc", "where is laptop", "where is pc", "ring laptop"], "ring", None, "Ringing")

# Browser
_keys(["new tab"], "ctrl+t", "New tab")
_keys(["close tab"], "ctrl+w", "Closed tab")
_keys(["next tab"], "ctrl+tab", "Next tab")
_keys(["previous tab"], "ctrl+shift+tab", "Previous tab")
_keys(["reopen tab"], "ctrl+shift+t", "Reopened tab")
_keys(["refresh", "reload"], "f5", "Refreshed")
_keys(["go back"], "alt+left", "Back")
_keys(["go forward"], "alt+right", "Forward")

# Editing
_keys(["copy"], "ctrl+c", "Copied")
_keys(["paste"], "ctrl+v", "Pasted")
_keys(["cut"], "ctrl+x", "Cut")
_keys(["undo"], "ctrl+z", "Undone")
_keys(["redo"], "ctrl+y", "Redone")
_keys(["select all"], "ctrl+a", "Selected all")
_keys(["save"], "ctrl+s", "Saved")
_keys(["backspace", "delete letter", "delete that letter"], "backspace", "Deleted")
_keys(["delete word", "delete last word"], "ctrl+backspace", "Deleted word")
_keys(["delete line"], "end, shift+home, backspace", "Deleted line")
_keys(["clear text", "clear all", "delete all text"], "ctrl+a, backspace", "Cleared")
_keys(["enter", "new line"], "enter", "Pressed enter")
for _name in ["enter", "escape", "tab", "space", "backspace", "delete", "up", "down", "left", "right",
              "home", "end", "page up", "page down"]:
    _keys([f"press {_name}"], _name, f"Pressed {_name}")

# Mouse
_add(["click", "left click"], "click", "left", "Clicked")
_add(["right click"], "click", "right", "Right-clicked")
_add(["double click"], "click", "double", "Double-clicked")
_add(["scroll up"], "scroll", 480, "Scrolled up")
_add(["scroll down"], "scroll", -480, "Scrolled down")


def find(text, personal=None):
    """Returns (action, detail, reply), or None if the words aren't a known command."""
    # Before tidying, so that capitals and punctuation are kept.
    match = re.fullmatch(r"\s*type\s+(.+?)\s*", text, re.IGNORECASE | re.DOTALL)
    if match:
        return "type", match[1], "Typed"

    whole = tidy(text)
    if personal:
        personal.refresh()
        if whole in personal.routines:
            return "routine", personal.routines[whole], f"Starting {whole}"
    words = " ".join(re.sub(r"\b(please|my|the)\b", " ", whole).split())

    if words in PHRASES:
        return PHRASES[words]

    later = timers.split(words)
    if later and not re.match(r"(search|google)\b", words):
        command, seconds, when = later
        found = find(command, personal)
        if found and found[0] not in ("later", "type"):
            return "later", (seconds, command), f"{found[2].split('.')[0]}: in {when}"

    match = re.fullmatch(r"(?:set )?volume (?:to )?(\d{1,3})(?: percent)?", words)
    if match and int(match[1]) <= 100:
        return "volume", int(match[1]), f"Volume {match[1]}"

    match = re.fullmatch(r"(?:backspace|delete) (\d{1,3})(?: (letters?|characters?|words?|times))?", words)
    if match and 1 <= int(match[1]) <= 100:
        key = "ctrl+backspace" if (match[2] or "").startswith("word") else "backspace"
        return "keys", ", ".join([key] * int(match[1])), "Deleted"

    search = _search(words.replace("you tube", "youtube").replace("git hub", "github"), personal)
    if search:
        return search

    match = re.fullmatch(r"(?:open|start|launch) (.+)", words)
    if match:
        return _open(match[1].replace("you tube", "youtube").replace("git hub", "github"), personal)
    return None


def _search(words, personal):
    sites = {**SEARCHES, **(personal.searches if personal else {})}

    def on(site, what):
        site = {"prime": "prime video", "jiohotstar": "hotstar", "jio hotstar": "hotstar"}.get(site, site)
        return ("search site", (sites[site], what), f"{site.capitalize()}: {what}") if site in sites else None

    match = re.fullmatch(r"google (?:for )?(.+)", words)
    if match:
        return on("google", match[1])
    match = re.fullmatch(r"find (.+?)(?: (?:here|on this page|in this page))?", words)
    if match:
        return "find here", match[1], f"Finding: {match[1]}"
    # "search harry potter on hotstar"
    match = re.fullmatch(r"(?:search|play|look) (?:for )?(.+) (?:on|in) (.+)", words)
    found = match and on(match[2], match[1])
    if found:
        return found
    # "search hotstar for harry potter"
    match = re.fullmatch(r"search (.+?) for (.+)", words)
    found = match and on(match[1], match[2])
    if found:
        return found
    # "search youtube lofi music"
    for site in sites:
        if words.startswith(f"search {site} "):
            return on(site, words[len(site) + 8:])
    # Just "search for harry potter": server.py picks the site you're looking at.
    match = re.fullmatch(r"search (?:for )?(.+)", words)
    return ("search", match[1], f"Searching: {match[1]}") if match else None


def site_in_window(title, personal=None):
    """The site a window is showing, going by its title. Google if it's none we can search."""
    sites = {**SEARCHES, **(personal.searches if personal else {})}
    title = tidy(title)
    # The site's name is normally near the end, as in "Harry Potter - JioHotstar - Google Chrome".
    title = re.sub(r"(google chrome|microsoft edge|mozilla firefox|brave|opera)( \w+)?$", "", title)
    places = {site: title.rfind(site) for site in sites if site in title}
    return max(places, key=places.get) if places else "google"


def _open(name, personal):
    reply = f"Opening {name}"
    if personal and name in personal.sites:
        return "site", personal.sites[name], reply
    if personal and name in personal.folders:
        return "folder", personal.folders[name], reply
    if name in SITES:
        return "site", SITES[name], reply
    if name in APPS:
        return "app", APPS[name], reply
    app = personal and personal.find_app(name)
    if app:
        return "start app", app[1], f"Opening {app[0]}"
    return None
