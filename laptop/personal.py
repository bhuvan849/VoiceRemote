"""Your own commands (my_commands.json) and the apps installed on this laptop."""
import json
import re
import subprocess
import threading
from pathlib import Path

from paths import data_file

FILE = data_file("my_commands.json")

START = {
    "sites": {"wikipedia": "https://www.wikipedia.org"},
    "searches": {"myntra": "https://www.myntra.com/{}"},
    "folders": {"downloads": "~/Downloads", "documents": "~/Documents"},
    "routines": {
        "study mode": ["open notepad", "search YouTube for lofi music", "volume 20"],
        "break time": ["pause", "lock my pc"],
    },
}


def tidy(text):
    """Lower case, no punctuation, single spaces."""
    return " ".join(re.sub(r"[^\w\s]", " ", text.lower()).split())


class Personal:
    def __init__(self, file=FILE):
        self.file = file
        self.changed = None
        self.sites, self.searches, self.folders, self.routines, self.apps = {}, {}, {}, {}, {}
        if not file.exists():
            file.write_text(json.dumps(START, indent=2), encoding="utf-8")
        self.refresh()

    def refresh(self):
        """Reads the file again if you've edited it, so there's no need to restart."""
        try:
            changed = self.file.stat().st_mtime_ns
            if changed == self.changed:
                return
            self.changed = changed
            data = json.loads(self.file.read_text(encoding="utf-8-sig"))
            sites = {tidy(k): v for k, v in data.get("sites", {}).items()
                     if v.startswith(("https://", "http://"))}
            searches = {tidy(k): v for k, v in data.get("searches", {}).items()
                        if v.startswith(("https://", "http://")) and "{}" in v}
            folders = {tidy(k): str(Path(v).expanduser()) for k, v in data.get("folders", {}).items()}
            routines = {tidy(k): [str(step) for step in v] for k, v in data.get("routines", {}).items()}
        except (OSError, ValueError, AttributeError, TypeError) as error:
            print("Couldn't read my_commands.json, so it was left as before:", error)
            return
        self.sites, self.searches, self.folders, self.routines = sites, searches, folders, routines

    def load_apps(self):
        """Asks Windows for the apps in the Start menu. Takes a few seconds, so runs on the side."""
        threading.Thread(target=self._load_apps, daemon=True).start()

    def _load_apps(self):
        script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8; Get-StartApps | ConvertTo-Json"
        try:
            result = subprocess.run(
                ["powershell.exe", "-NoProfile", "-Command", script], capture_output=True, timeout=60,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            self.set_apps(json.loads(result.stdout.decode("utf-8-sig")))
        except (OSError, ValueError, subprocess.SubprocessError) as error:
            print("Couldn't list the installed apps:", error)

    def set_apps(self, found):
        found = [found] if isinstance(found, dict) else found
        self.apps = {tidy(app["Name"]): app["AppID"] for app in found if app.get("Name") and app.get("AppID")}

    def find_app(self, name):
        """Finds "chrome" in "google chrome". Prefers an exact name, then the shortest match."""
        if name in self.apps:
            return name, self.apps[name]
        matches = [app for app in self.apps if f" {name} " in f" {app} "]
        if not matches:
            return None
        best = min(matches, key=len)
        return best, self.apps[best]
