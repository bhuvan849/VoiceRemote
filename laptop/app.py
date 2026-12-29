"""Voice Remote's window. Closing it leaves the remote running; open the app again to get it back."""
import ctypes
import os
import queue
import sys
import threading
import tkinter as tk
from pathlib import Path
from tkinter import messagebox

import personal
import security
import server
import startup

BACK, CARD, TEXT, SOFT, ACCENT, DARK = "#0F1424", "#1A2138", "#FFFFFF", "#A9B4D0", "#9DB4FF", "#10183A"
FONT = "Segoe UI"
WINDOWS = os.name == "nt"


class App:
    def __init__(self, hidden):
        self.todo = queue.Queue()  # other threads leave work here, because only this one may touch the window
        self.root = tk.Tk()
        self.root.title("Voice Remote")
        self.root.configure(bg=BACK, padx=28, pady=22)
        self.root.resizable(False, False)
        icon = Path(__file__).with_name("icon.ico")
        if WINDOWS and icon.exists():
            self.root.iconbitmap(default=str(icon))
        self.root.protocol("WM_DELETE_WINDOW", self.hide)
        self.explained = hidden

        self.service = server.Service(security.load_code())
        self.service.laptop.log = lambda text: self.todo.put(lambda: self.last.config(text=text[:90]))
        self.service.laptop.show = lambda: self.todo.put(self.show)
        self.service.laptop.stop = lambda: self.todo.put(self.quit)

        self.build()
        self.service.start()
        if hidden:
            self.root.withdraw()
        self.root.after(100, self.work)
        self.root.after(0, self.update_address)

    def label(self, parent, text="", size=10, color=TEXT, weight="normal", **options):
        return tk.Label(parent, text=text, bg=parent["bg"], fg=color, font=(FONT, size, weight), **options)

    def button(self, parent, text, action, main=False):
        return tk.Button(parent, text=text, command=action, relief="flat", bd=0, padx=14, pady=7, cursor="hand2",
                         font=(FONT, 10), bg=ACCENT if main else CARD, fg=DARK if main else TEXT,
                         activebackground=SOFT, activeforeground=DARK)

    def build(self):
        self.label(self.root, "Voice Remote", 18, weight="bold").pack(anchor="w")
        self.address = self.label(self.root, "", 10, SOFT)
        self.address.pack(anchor="w", pady=(0, 14))

        card = tk.Frame(self.root, bg=CARD, padx=26, pady=16)
        card.pack(fill="x")
        self.label(card, "Pairing code", 10, SOFT).pack()
        self.code = self.label(card, "", 28, ACCENT, "bold")
        self.code.pack()
        self.label(card, "On your watch, open Voice Remote and enter this code once.", 10, SOFT).pack()
        self.show_code()

        self.last = self.label(self.root, "Waiting for your watch", 10, SOFT, wraplength=380, justify="left", height=2)
        self.last.pack(anchor="w", pady=(12, 4))

        self.auto = tk.BooleanVar(value=WINDOWS and startup.is_on())
        tk.Checkbutton(self.root, text="Start when I sign in to Windows", variable=self.auto, command=self.set_auto,
                       bg=BACK, fg=TEXT, selectcolor=CARD, activebackground=BACK, activeforeground=TEXT,
                       font=(FONT, 10)).pack(anchor="w", pady=(0, 14))

        row = tk.Frame(self.root, bg=BACK)
        row.pack(fill="x")
        self.button(row, "Edit my commands", self.edit, main=True).pack(side="left")
        self.button(row, "New code", self.new_code).pack(side="left", padx=8)
        self.button(row, "Quit", self.quit).pack(side="right")

    def show_code(self):
        code = self.service.code
        self.code.config(text=f"{code[:5]} {code[5:]}")

    def update_address(self):
        self.address.config(text=f"Running on this laptop: {server.my_address()}")
        self.root.after(10_000, self.update_address)

    def work(self):
        while not self.todo.empty():
            self.todo.get()()
        self.root.after(100, self.work)

    def show(self):
        self.root.deiconify()
        self.root.lift()
        self.root.focus_force()

    def hide(self):
        if not self.explained:
            self.explained = True
            messagebox.showinfo("Voice Remote", "Voice Remote is still running, so your watch keeps working.\n\n"
                                "To see this window again, open Voice Remote. To stop it, press Quit.")
        self.root.withdraw()

    def set_auto(self):
        (startup.turn_on if self.auto.get() else startup.turn_off)()

    def edit(self):
        if WINDOWS:
            import subprocess
            subprocess.Popen(["notepad.exe", str(personal.FILE)])

    def new_code(self):
        if messagebox.askyesno("New code", "Your watch will stop working until you enter the new code. Continue?"):
            self.service.use_code(security.load_code(new=True))
            self.show_code()

    def quit(self):
        self.root.withdraw()
        threading.Thread(target=self.service.stop, daemon=True).start()
        self.root.after(300, self.root.destroy)


def main():
    if "--check" in sys.argv:  # used when building, to prove that nothing is missing
        return
    if WINDOWS:
        ctypes.windll.shcore.SetProcessDpiAwareness(1)  # sharp text on high-resolution screens
    try:
        app = App(hidden="--background" in sys.argv)
    except server.AlreadyRunning:
        if not server.ask_running_copy("show", security.load_code()):
            messagebox.showerror("Voice Remote", "Another copy or an older version is already running.\n\n"
                                 "Close it, or restart the laptop, then try again.")
        return
    app.root.mainloop()


if __name__ == "__main__":
    main()
