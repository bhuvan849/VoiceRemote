"""Keeps the link between watch and laptop private.

Both sides turn the 10-digit pairing code into the same secret key. Every message
is encrypted and signed with it, in both directions, so nobody else on the Wi-Fi
can read what you type, control the laptop, or resend an old message.

A sealed message is:  16 random bytes + encrypted text + 32-byte signature
The watch does exactly the same in Sealer.kt.
"""
import hashlib
import hmac
import json
import secrets
import threading
import time

from paths import data_file

CODE_FILE = data_file("pairing_code.txt")
MAX_AGE = 60  # seconds
FROM_WATCH, FROM_LAPTOP = "watch", "laptop"


def load_code(new=False):
    if new or not CODE_FILE.exists():
        CODE_FILE.write_text("".join(secrets.choice("0123456789") for _ in range(10)))
    return CODE_FILE.read_text().strip()


def make_key(code):
    # Deliberately slow, so that guessing codes takes a very long time.
    return hashlib.pbkdf2_hmac("sha256", code.encode(), b"voice-remote", 200_000)


def _hmac(key, data):
    return hmac.new(key, data, hashlib.sha256).digest()


def _scramble(key, sender, nonce, data):
    """Encrypts, and also decrypts: doing it twice gives back the original."""
    secret = _hmac(key, f"{sender} encrypt".encode())
    stream = b"".join(
        _hmac(secret, nonce + block.to_bytes(4, "big")) for block in range(len(data) // 32 + 1)
    )
    return bytes(a ^ b for a, b in zip(data, stream))


def _signature(key, sender, data):
    return _hmac(_hmac(key, f"{sender} sign".encode()), data)


def seal(key, sender, data, nonce=None):
    nonce = nonce or secrets.token_bytes(16)
    sealed = nonce + _scramble(key, sender, nonce, data)
    return sealed + _signature(key, sender, sealed)


def unseal(key, sender, sealed):
    """Returns the original bytes, or None if it isn't genuine."""
    if len(sealed) < 48:
        return None
    sealed, signature = sealed[:-32], sealed[-32:]
    if not hmac.compare_digest(_signature(key, sender, sealed), signature):
        return None
    return _scramble(key, sender, sealed[:16], sealed[16:])


class Checker:
    """Opens messages from the watch, and refuses old or repeated ones."""

    def __init__(self, key):
        self.key = key
        self.seen = {}
        self.lock = threading.Lock()
        self.cleaned = 0

    def open(self, sealed):
        """Returns (message, None) if genuine, or (None, problem)."""
        data = unseal(self.key, FROM_WATCH, sealed)
        if data is None:
            return None, "Wrong pairing code"
        try:
            message = json.loads(data)
            sent = float(message["time"])
        except (ValueError, KeyError, TypeError):
            return None, "Message not understood"
        now, nonce = time.time(), sealed[:16]
        if not abs(now - sent) <= MAX_AGE:
            return None, "Watch and laptop clocks differ"
        with self.lock:
            if now - self.cleaned > 10:
                self.seen = {n: t for n, t in self.seen.items() if now - t <= MAX_AGE * 2}
                self.cleaned = now
            if nonce in self.seen:
                return None, "Already done"
            self.seen[nonce] = now
        return message, None

    def answer(self, message, to):
        """Seals a reply. It names the message it answers, so replies can't be swapped."""
        return seal(self.key, FROM_LAPTOP, json.dumps({"message": message, "to": to.hex()}).encode())
