"""Where your pairing code and commands are kept.

They live in your Windows user folder, not beside the program, so they survive updates.
"""
import os
import shutil
from pathlib import Path

_base = os.environ.get("LOCALAPPDATA")
DATA = Path(_base) / "VoiceRemote" if _base else Path.home() / ".voice-remote"


def data_file(name):
    DATA.mkdir(parents=True, exist_ok=True)
    file = DATA / name
    old = Path(__file__).with_name(name)  # earlier versions kept them here
    if not file.exists() and old.exists():
        shutil.copy(old, file)
    return file
