"""Starts Voice Remote by itself when you sign in to Windows."""
import subprocess
import sys
from pathlib import Path

RUN = r"Software\Microsoft\Windows\CurrentVersion\Run"
NAME = "VoiceRemote"


def _command():
    if getattr(sys, "frozen", False):  # the installed app
        return [sys.executable, "--background"]
    quiet = Path(sys.executable).with_name("pythonw.exe")  # Python without a window
    return [str(quiet if quiet.exists() else sys.executable), str(Path(__file__).with_name("app.py")), "--background"]


def is_on():
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN) as key:
            return bool(winreg.QueryValueEx(key, NAME)[0])
    except FileNotFoundError:
        return False


def turn_on():
    import winreg
    with winreg.CreateKey(winreg.HKEY_CURRENT_USER, RUN) as key:
        winreg.SetValueEx(key, NAME, 0, winreg.REG_SZ, subprocess.list2cmdline(_command()))


def turn_off():
    import winreg
    try:
        with winreg.OpenKey(winreg.HKEY_CURRENT_USER, RUN, 0, winreg.KEY_SET_VALUE) as key:
            winreg.DeleteValue(key, NAME)
    except FileNotFoundError:
        pass
