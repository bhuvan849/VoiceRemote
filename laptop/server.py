"""Listens for the watch and carries out what it asks.

app.py is the normal way to start this. To run it without a window:  python server.py
"""
import json
import socket
import threading
import time
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import actions
import commands
import personal
import security
import timers

PORT = 8765
HELLO = b"voice-remote?"
MOUSE = b"VR2"


class AlreadyRunning(Exception):
    pass


class Laptop:
    """Decides what to do with each genuine message."""

    def __init__(self, mine):
        self.mine = mine
        self.timers = timers.Timers()
        self.log = print
        # app.py sets these. Only this laptop can ask for them.
        self.stop = lambda: None
        self.show = lambda: None

    def handle(self, message, local):
        kind, value = message.get("kind"), message.get("value")
        if kind == "hello":
            return "Ready"
        if kind == "status":
            self.mine.refresh()
            return {**actions.status(), "routines": list(self.mine.routines)[:8]}
        if kind == "say":
            return self.say(str(value))
        if kind == "type":
            actions.type_text(str(value))
            return "Typed"
        if kind == "click" and value in ("left", "right", "double"):
            actions.click(value)
            return "Clicked"
        if kind == "hold":
            actions.hold(value is True)
            return "Dragging" if value is True else "Dropped"
        if kind in ("stop", "show") and local:
            threading.Thread(target=self.stop if kind == "stop" else self.show, daemon=True).start()
            return "OK"
        return "Update Voice Remote on the laptop"

    def say(self, text):
        found = commands.find(text, self.mine)
        if not found:
            self.log(f"Heard \"{text}\": not a known command")
            return f"I don't know \"{text[:60]}\""
        action, detail, reply = found
        if action == "search":  # search the site that's open now
            site = commands.site_in_window(actions.status()["window"], self.mine)
            action, detail, reply = commands.find(f"search {detail} on {site}", self.mine)
        # Dictated words can be private, so they aren't shown.
        self.log("Heard dictation" if action == "type" else f"Heard \"{text}\": {reply}")
        if action == "routine":
            threading.Thread(target=self.routine, args=[detail], daemon=True).start()
        elif action == "later":
            seconds, command = detail
            self.timers.add(seconds, lambda: self.run_later(command))
        elif action == "cancel":
            self.timers.cancel()
            actions.cancel_shutdown()
        else:
            actions.run(action, detail)
        return reply

    def run_later(self, command):
        try:
            self.say(command)
        except Exception as error:
            self.log(f"Problem: {error}")

    def routine(self, steps):
        for step in steps:
            found = commands.find(step, self.mine)
            if not found or found[0] == "routine":  # a routine can't start another
                self.log(f"Skipped \"{step}\": not a known command")
                continue
            self.run_later(step)
            time.sleep(1.5)  # give each app a moment to open

    def pointer(self, message):
        """Mouse movement. It comes many times a second, so there is no reply."""
        def number(value):
            return max(-2000, min(2000, int(value)))
        dx, dy, wheel = number(message.get("dx", 0)), number(message.get("dy", 0)), number(message.get("wheel", 0))
        if dx or dy:
            actions.move(dx, dy)
        if wheel:
            actions.scroll(wheel)


class Remote(BaseHTTPRequestHandler):
    timeout = 5

    def do_POST(self):
        service = self.server.service
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if self.path != "/v2" or not 0 < length <= 8000:
            return self.reply(404, json.dumps({"message": "Update the watch app"}).encode())
        sealed = self.rfile.read(length)
        checker = service.checker
        message, problem = checker.open(sealed)
        if problem:
            service.laptop.log(f"Refused: {problem}")
            return self.reply(403, json.dumps({"message": problem}).encode())
        try:
            answer = service.laptop.handle(message, local=self.client_address[0] == "127.0.0.1")
        except Exception as error:
            service.laptop.log(f"Problem: {error}")
            answer = "The laptop couldn't do that"
        self.reply(200, checker.answer(answer, to=sealed[:16]))

    def reply(self, status, data):
        self.send_response(status)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass  # we write our own, clearer messages


class Server(ThreadingHTTPServer):
    allow_reuse_address = False  # so a second copy can't start by accident
    daemon_threads = True


class Service:
    """Everything that runs in the background."""

    def __init__(self, code):
        self.laptop = Laptop(personal.Personal())
        self.use_code(code)

    def use_code(self, code):
        self.code = code
        self.checker = security.Checker(security.make_key(code))

    def start(self):
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            self.server = Server(("", PORT), Remote)
            self.sock.bind(("", PORT))
        except OSError as error:
            self.sock.close()
            raise AlreadyRunning from error
        self.server.service = self
        self.laptop.mine.load_apps()
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        threading.Thread(target=self.listen, daemon=True).start()

    def stop(self):
        self.laptop.timers.cancel()
        self.server.shutdown()
        self.server.server_close()
        self.sock.close()

    def listen(self):
        """Answers the watch's search for the laptop, and receives mouse movement."""
        while True:
            try:
                data, sender = self.sock.recvfrom(2000)
                if data == HELLO:
                    self.sock.sendto(b"voice-remote!", sender)
                elif data.startswith(MOUSE):
                    message, problem = self.checker.open(data[len(MOUSE):])
                    if not problem:
                        self.laptop.pointer(message)
            except (ValueError, TypeError, OverflowError):
                pass  # not a proper message
            except OSError:
                if self.sock.fileno() < 0:
                    return  # closed because we're stopping
                time.sleep(0.01)  # for example, a watch that left before our answer arrived


def my_address():
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        try:
            sock.connect(("8.8.8.8", 80))  # sends nothing, only picks the network
            return sock.getsockname()[0]
        except OSError:
            return "Not on Wi-Fi"


def ask_running_copy(kind, code):
    """Asks the copy that's already running to "show" its window or "stop". True if it agreed."""
    data = json.dumps({"time": time.time(), "kind": kind}).encode()
    key = security.make_key(code)
    request = urllib.request.Request(f"http://127.0.0.1:{PORT}/v2", security.seal(key, security.FROM_WATCH, data))
    try:
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        answer = security.unseal(key, security.FROM_LAPTOP, opener.open(request, timeout=5).read())
        return answer is not None and json.loads(answer)["message"] == "OK"  # older versions say something else
    except OSError:
        return False


if __name__ == "__main__":
    service = Service(security.load_code())
    try:
        service.start()
    except AlreadyRunning:
        raise SystemExit("Voice Remote is already running.")
    print(f"Ready. Pairing code: {service.code}   Address: {my_address()}   Press Ctrl+C to stop.")
    try:
        while True:
            time.sleep(1)
    except KeyboardInterrupt:
        service.stop()
