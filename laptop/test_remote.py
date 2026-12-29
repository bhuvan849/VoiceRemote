"""Run with:  python -m unittest"""
import json
import time
import unittest

import commands
import security


class Commands(unittest.TestCase):
    def test_known(self):
        for text, action, detail in [
            ("Open YouTube", "site", commands.SITES["youtube"]),
            ("open you tube.", "site", commands.SITES["youtube"]),
            ("Pause", "key", "play"),
            ("volume 30", "volume", 30),
            ("Set the volume to 45%", "volume", 45),
            ("Lock my PC", "lock", None),
            ("next slide", "key", "right"),
            ("search for cricket score", "search google", "cricket score"),
            ("search YouTube for lofi music", "search youtube", "lofi music"),
        ]:
            self.assertEqual(commands.find(text)[:2], (action, detail), text)

    def test_unknown(self):
        for text in ["", "open cmd", "open C:\\Windows", "volume 300", "delete everything", "shutdown /s"]:
            self.assertIsNone(commands.find(text), text)


class Security(unittest.TestCase):
    key = security.make_key("1234567890")

    def message(self, age=0, nonce="a"):
        return json.dumps({"text": "pause", "time": time.time() - age, "nonce": nonce}).encode()

    def test_genuine_then_repeated(self):
        checker, body = security.Checker(self.key), self.message()
        self.assertEqual(checker.check(body, security.sign(self.key, body)), ("pause", None))
        self.assertEqual(checker.check(body, security.sign(self.key, body))[1], "Already done")

    def test_refused(self):
        checker, body, old = security.Checker(self.key), self.message(), self.message(age=300)
        other = security.make_key("0000000000")
        self.assertEqual(checker.check(body, security.sign(other, body))[1], "Wrong pairing code")
        self.assertEqual(checker.check(body, "é")[1], "Wrong pairing code")
        self.assertEqual(checker.check(old, security.sign(self.key, old))[1], "Watch and laptop clocks differ")

    def test_same_signature_as_the_watch(self):
        # The watch app has the same test, so both sides are known to agree.
        self.assertEqual(security.sign(self.key, b'{"text":"pause"}'), "df5371fc393cf29735ea8642ed9ce954d2ca775efd2a518cc2654ad78ed48e1d")
