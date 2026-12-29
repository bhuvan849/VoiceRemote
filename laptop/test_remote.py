"""Run with:  python -m unittest"""
import json
import tempfile
import time
import unittest
from pathlib import Path
from unittest import mock

import actions
import commands
import personal
import security
import server
import timers


def make_personal(data=None):
    file = Path(tempfile.mkdtemp()) / "my_commands.json"
    if data is not None:
        file.write_text(json.dumps(data))
    mine = personal.Personal(file)
    mine.set_apps([{"Name": "Google Chrome", "AppID": "Chrome"}, {"Name": "Chrome Remote Desktop", "AppID": "Crd"},
                   {"Name": "Spotify", "AppID": "Spotify!App"}])
    return mine


class Commands(unittest.TestCase):
    def test_known(self):
        for text, action, detail in [
            ("Open YouTube", "site", commands.SITES["youtube"]),
            ("open you tube.", "site", commands.SITES["youtube"]),
            ("Pause", "keys", "media play"),
            ("volume 30", "volume", 30),
            ("Set the volume to 45%", "volume", 45),
            ("Lock my PC", "lock", None),
            ("next slide", "keys", "right"),
            ("search for cricket score", "search", "cricket score"),
            ("google cricket score", "search site", (commands.SEARCHES["google"], "cricket score")),
            ("search YouTube for lofi music", "search site", (commands.SEARCHES["youtube"], "lofi music")),
            ("Search Harry Potter on Hotstar.", "search site", (commands.SEARCHES["hotstar"], "harry potter")),
            ("play despacito on Spotify", "search site", (commands.SEARCHES["spotify"], "despacito")),
            ("search for life in space", "search", "life in space"),
            ("find invoice on this page", "find here", "invoice"),
            ("Type Hello, I'll be late!", "type", "Hello, I'll be late!"),
            ("double click", "click", "double"),
            ("backspace", "keys", "backspace"),
            ("delete the last word", "keys", "ctrl+backspace"),
            ("delete 3 words", "keys", "ctrl+backspace, ctrl+backspace, ctrl+backspace"),
            ("backspace 2", "keys", "backspace, backspace"),
            ("pause in 30 minutes", "later", (1800, "pause")),
            ("Sleep in half an hour.", "later", (1800, "sleep")),
            ("shut down my laptop in 2 hours", "later", (7200, "shut down laptop")),
            ("search for events in 2 hours", "search", "events in 2 hours"),
            ("Where is my laptop?", "ring", None),
            ("cancel", "cancel", None),
            ("Take a screenshot", "keys", "win+printscreen"),
        ]:
            self.assertEqual(commands.find(text)[:2], (action, detail), text)

    def test_unknown(self):
        for text in ["", "open cmd", "open C:\\Windows", "volume 300", "delete everything", "shutdown /s", "type ", "dance in 5 minutes", "pause in 99 hours"]:
            self.assertIsNone(commands.find(text), text)

    def test_site_in_window(self):
        for title, site in [
            ("Harry Potter - JioHotstar - Google Chrome", "hotstar"),
            ("(3) Google Maps tips - YouTube - Brave", "youtube"),
            ("Inbox (4) - me@x.com - Gmail - Google Chrome", "gmail"),
            ("New Tab - Google Chrome", "google"),
            ("Notepad", "google"),
        ]:
            self.assertEqual(commands.site_in_window(title), site, title)

    def test_every_key_exists(self):
        for phrase, (action, detail, _) in commands.PHRASES.items():
            self.assertIn(action, [*actions.ACTIONS, "cancel"], phrase)
            if action == "keys":
                for key in detail.replace(", ", "+").split("+"):
                    self.assertIn(key, actions.KEYS, phrase)


class PersonalCommands(unittest.TestCase):
    def test_starting_file_works(self):
        mine = make_personal()
        self.assertEqual(commands.find("Study mode", mine)[0], "routine")
        for steps in mine.routines.values():
            for step in steps:
                self.assertIsNotNone(commands.find(step, mine), step)

    def test_own_entries(self):
        mine = make_personal({"sites": {"College": "https://c.edu", "bad": "file:///c:/x.exe"},
                              "folders": {"notes": "~/Notes"},
                              "searches": {"Myntra": "https://m.com/{}", "broken": "https://b.com"}})
        self.assertEqual(commands.find("search shoes on myntra", mine)[1], ("https://m.com/{}", "shoes"))
        self.assertEqual(commands.find("search shoes on broken", mine)[0], "search")
        self.assertEqual(commands.find("open college", mine)[1], "https://c.edu")
        self.assertEqual(commands.find("open my notes", mine)[0], "folder")
        self.assertIsNone(commands.find("open bad", mine))

    def test_apps(self):
        mine = make_personal({})
        self.assertEqual(commands.find("open Chrome", mine)[1], "Chrome")
        self.assertEqual(commands.find("launch spotify", mine)[1], "Spotify!App")
        self.assertIsNone(commands.find("open rome", mine))

    def test_mistake_in_file_keeps_old_commands(self):
        mine = make_personal({"sites": {"college": "https://c.edu"}})
        mine.changed = None
        mine.file.write_text("{ oops")
        with mock.patch("builtins.print"):
            self.assertIsNotNone(commands.find("open college", mine))


class Laptop(unittest.TestCase):
    def setUp(self):
        self.ran = []
        for name in ["run", "move", "scroll", "click", "hold", "type_text"]:
            patch = mock.patch.object(actions, name, lambda *a, _n=name: self.ran.append((_n, *a)))
            patch.start()
            self.addCleanup(patch.stop)
        for target in ["time.sleep"]:
            patch = mock.patch(target)
            patch.start()
            self.addCleanup(patch.stop)
        self.laptop = server.Laptop(make_personal({"routines": {"a": ["pause", "b", "zzz", "copy"], "b": ["a"]}}))
        self.laptop.log = lambda text: None

    def test_messages(self):
        self.assertEqual(self.laptop.handle({"kind": "say", "value": "pause"}, False), "Play / pause")
        self.laptop.handle({"kind": "type", "value": "hi"}, False)
        self.laptop.handle({"kind": "click", "value": "right"}, False)
        self.laptop.handle({"kind": "hold", "value": True}, False)
        self.laptop.pointer({"dx": -5, "dy": 99999, "wheel": 120})
        self.assertEqual(self.ran, [("run", "keys", "media play"), ("type_text", "hi"), ("click", "right"),
                                    ("hold", True), ("move", -5, 2000), ("scroll", 120)])

    def test_search_uses_the_open_site(self):
        with mock.patch.object(actions, "status", lambda: {"window": "Home - JioHotstar - Microsoft Edge"}):
            self.assertEqual(self.laptop.say("search for harry potter"), "Hotstar: harry potter")
        self.assertEqual(self.ran, [("run", "search site", (commands.SEARCHES["hotstar"], "harry potter"))])

    def test_routine_skips_what_it_cannot_do(self):
        self.laptop.routine(self.laptop.mine.routines["a"])
        self.assertEqual(self.ran, [("run", "keys", "media play"), ("run", "keys", "ctrl+c")])

    def test_only_this_laptop_can_stop_it(self):
        self.laptop.stop = lambda: self.ran.append("stopped")
        self.assertNotEqual(self.laptop.handle({"kind": "stop"}, False), "OK")
        self.assertEqual(self.ran, [])


class Later(unittest.TestCase):
    def test_runs_then_cancels(self):
        done, running = [], timers.Timers()
        running.add(0.01, lambda: done.append(1))
        running.add(60, lambda: done.append(2))
        time.sleep(0.1)
        self.assertEqual((done, running.cancel(), running.cancel()), ([1], 1, 0))


class Typing(unittest.TestCase):
    def test_keys_go_down_and_up_in_order(self):
        with mock.patch.object(actions, "_key", side_effect=lambda name, up=False: done.append(("-" if up else "+") + name)):
            done = []
            actions.press("ctrl+a, backspace")
        self.assertEqual(done, ["+ctrl", "+a", "-a", "-ctrl", "+backspace", "-backspace"])

    def test_events(self):
        events = actions.typing_events("aनी😀\n")  # the emoji takes two units, the new line is dropped
        self.assertEqual(len(events), (1 + 2 + 2) * 2)
        self.assertEqual((events[0].type, events[0].either.key.scan, events[0].either.key.flags), (1, ord("a"), 4))
        self.assertEqual(events[1].either.key.flags, 6)


class Security(unittest.TestCase):
    key = security.make_key("1234567890")

    def sealed(self, age=0):
        data = json.dumps({"kind": "hello", "time": time.time() - age}).encode()
        return security.seal(self.key, security.FROM_WATCH, data)

    def test_genuine_then_repeated(self):
        checker, sealed = security.Checker(self.key), self.sealed()
        self.assertEqual(checker.open(sealed)[0]["kind"], "hello")
        self.assertEqual(checker.open(sealed)[1], "Already done")

    def test_refused(self):
        checker, sealed = security.Checker(self.key), self.sealed()
        changed = sealed[:20] + bytes([sealed[20] ^ 1]) + sealed[21:]
        for bad in [b"", b"x" * 100, changed, security.seal(self.key, security.FROM_LAPTOP, b"{}"),
                    security.seal(security.make_key("0000000000"), security.FROM_WATCH, b"{}")]:
            self.assertEqual(checker.open(bad)[1], "Wrong pairing code")
        self.assertEqual(checker.open(self.sealed(age=300))[1], "Watch and laptop clocks differ")

    def test_text_is_hidden(self):
        self.assertNotIn(b"secret", security.seal(self.key, security.FROM_WATCH, b"secret" * 20))

    def test_same_result_as_the_watch(self):
        # SealerTest.kt checks the same value, so both sides are known to agree.
        sealed = security.seal(self.key, security.FROM_WATCH, b"The same forty characters on both sides!", bytes(range(16)))
        self.assertEqual(sealed.hex(), "000102030405060708090a0b0c0d0e0fb5689404f063ef265ad679c04b31f09793d9b69ba05c25a39f722b484fa9c5fbdd53d70308d4fa22641e72fd340e26e40194cf2d258aa8ad0e8fdc343eedeab5b92cd5d860284774")
