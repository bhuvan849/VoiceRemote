"""Commands that run later, such as "pause in 30 minutes"."""
import re
import threading

UNITS = {"second": 1, "minute": 60, "hour": 3600}
WORDS = {"a": 1, "an": 1, "one": 1, "two": 2, "three": 3, "five": 5, "ten": 10, "half an": 0.5}


def split(words):
    """"pause in 30 minutes" gives ("pause", 1800, "30 minutes"), or None if there's no time in it."""
    match = re.fullmatch(r"(.+) in (half an|an?|one|two|three|five|ten|\d{1,3}) (second|minute|hour)s?", words)
    if not match:
        return None
    amount = WORDS.get(match[2]) or float(match[2])
    seconds = amount * UNITS[match[3]]
    if not 0 < seconds <= 12 * 3600:
        return None
    return match[1], seconds, words[len(match[1]) + 4:]


class Timers:
    def __init__(self):
        self.running = []

    def add(self, seconds, action):
        timer = threading.Timer(seconds, action)
        timer.daemon = True
        self.running = [t for t in self.running if t.is_alive()] + [timer]
        timer.start()

    def cancel(self):
        """Stops them all and returns how many there were."""
        alive = [t for t in self.running if t.is_alive()]
        for timer in alive:
            timer.cancel()
        self.running = []
        return len(alive)
