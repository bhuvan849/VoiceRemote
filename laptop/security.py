"""Makes sure commands come from your watch.

The watch and laptop share a 10-digit pairing code. The code itself is never
sent. The watch uses it to sign each command, and the laptop checks the
signature. The time and a random number stop anyone resending an old command.
"""
import hashlib
import hmac
import json
import secrets
import threading
import time
from pathlib import Path

CODE_FILE = Path(__file__).with_name("pairing_code.txt")
MAX_AGE = 60  # seconds


def load_code(new=False):
    if new or not CODE_FILE.exists():
        CODE_FILE.write_text("".join(secrets.choice("0123456789") for _ in range(10)))
    return CODE_FILE.read_text().strip()


def make_key(code):
    # Deliberately slow, so that guessing codes takes a very long time.
    return hashlib.pbkdf2_hmac("sha256", code.encode(), b"voice-remote", 200_000)


def sign(key, body):
    return hmac.new(key, body, hashlib.sha256).hexdigest()


class Checker:
    def __init__(self, key):
        self.key = key
        self.seen = {}
        self.lock = threading.Lock()

    def check(self, body, signature):
        """Returns (text, None) for a genuine command, or (None, problem)."""
        if not hmac.compare_digest(sign(self.key, body).encode(), signature.encode()):
            return None, "Wrong pairing code"
        try:
            message = json.loads(body)
            text, sent, nonce = str(message["text"]), float(message["time"]), str(message["nonce"])
        except (ValueError, KeyError, TypeError):
            return None, "Message not understood"
        now = time.time()
        if not abs(now - sent) <= MAX_AGE:
            return None, "Watch and laptop clocks differ"
        with self.lock:
            self.seen = {n: t for n, t in self.seen.items() if now - t <= MAX_AGE * 2}
            if nonce in self.seen:
                return None, "Already done"
            self.seen[nonce] = now
        return text, None
