"""Voice Remote for the laptop. Start it with:  python server.py

Use  python server.py --new-code  to change the pairing code.
"""
import json
import socket
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import actions
import commands
import security

PORT = 8765
HELLO = b"voice-remote?"


class Remote(BaseHTTPRequestHandler):
    timeout = 5
    checker = None

    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", 0))
        except ValueError:
            length = 0
        if self.path != "/command" or not 0 < length <= 2000:
            return self.reply(404, "Not found")

        body = self.rfile.read(length)
        text, problem = self.checker.check(body, self.headers.get("X-Signature", ""))
        if problem:
            print("Refused:", problem)
            return self.reply(403, problem)

        found = commands.find(text)
        if not found:
            print(f"Heard {text!r}: not a known command")
            return self.reply(400, f"I don't know \"{text[:60]}\"")

        action, detail, message = found
        print(f"Heard {text!r}: {message}")
        try:
            actions.run(action, detail)
        except Exception as error:
            print("Problem:", error)
            return self.reply(500, "The laptop couldn't do that")
        self.reply(200, message)

    def reply(self, status, message):
        data = json.dumps({"message": message}).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, *args):
        pass  # we print our own, clearer messages


def answer_searches():
    """The watch shouts "voice-remote?" on the Wi-Fi, and we answer "here"."""
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        sock.bind(("", PORT))
        while True:
            try:
                data, sender = sock.recvfrom(100)
                if data == HELLO:
                    sock.sendto(b"voice-remote!", sender)
            except OSError:
                pass  # a watch that left before our answer arrived


def my_address():
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
        try:
            sock.connect(("8.8.8.8", 80))  # sends nothing, only picks the network
            return sock.getsockname()[0]
        except OSError:
            return "not connected to a network"


def main():
    code = security.load_code(new="--new-code" in sys.argv)
    Remote.checker = security.Checker(security.make_key(code))
    server = ThreadingHTTPServer(("", PORT), Remote)
    threading.Thread(target=answer_searches, daemon=True).start()
    print("Voice Remote is ready. Press Ctrl+C to stop.")
    print("  Pairing code:  ", code)
    print("  Laptop address:", my_address())
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("Stopped.")


if __name__ == "__main__":
    main()
