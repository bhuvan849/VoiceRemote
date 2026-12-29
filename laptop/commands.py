"""Turns spoken words into one of a fixed list of actions.

Nothing the watch sends is ever run as a program. If the words don't match
something below, the laptop does nothing.
"""
import re

SITES = {
    "youtube": "https://www.youtube.com",
    "google": "https://www.google.com",
    "gmail": "https://mail.google.com",
    "github": "https://github.com",
    "whatsapp": "https://web.whatsapp.com",
    "instagram": "https://www.instagram.com",
    "maps": "https://www.google.com/maps",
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


_add(["pause", "play", "resume", "stop", "play pause"], "key", "play", "Play / pause")
_add(["next", "skip", "next song", "next track"], "key", "next", "Next track")
_add(["previous", "previous song", "previous track"], "key", "previous", "Previous track")
_add(["mute", "unmute"], "key", "mute", "Mute on / off")
_add(["volume up", "louder", "increase volume"], "key", "volume up", "Volume up")
_add(["volume down", "quieter", "decrease volume"], "key", "volume down", "Volume down")
_add(["next slide"], "key", "right", "Next slide")
_add(["previous slide", "last slide", "slide back"], "key", "left", "Previous slide")
_add(["lock", "lock pc", "lock laptop", "lock computer", "lock screen"], "lock", None, "Locked")


def find(text):
    """Returns (action, detail, reply), or None if the words aren't a known command."""
    words = re.sub(r"[^\w\s]", " ", text.lower())
    words = re.sub(r"\b(please|my|the)\b", " ", words)
    words = " ".join(words.split())

    if words in PHRASES:
        return PHRASES[words]

    match = re.fullmatch(r"(?:set )?volume (?:to )?(\d{1,3})(?: percent)?", words)
    if match and int(match[1]) <= 100:
        return "volume", int(match[1]), f"Volume {match[1]}"

    match = re.fullmatch(r"search youtube (?:for )?(.+)", words)
    if match:
        return "search youtube", match[1], f"YouTube: {match[1]}"
    match = re.fullmatch(r"(?:search|google) (?:for )?(.+)", words)
    if match:
        return "search google", match[1], f"Searching: {match[1]}"

    match = re.fullmatch(r"open (.+)", words)
    if match:
        name = match[1].replace("you tube", "youtube").replace("git hub", "github")
        if name in SITES:
            return "site", SITES[name], f"Opening {name}"
        if name in APPS:
            return "app", APPS[name], f"Opening {name}"
    return None
