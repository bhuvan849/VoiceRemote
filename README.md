<div align="center">

# 🎙️ Voice Remote

**Say it to your watch. Your laptop does it.**

Control a Windows laptop by voice from a Wear OS watch, directly over your own Wi-Fi.

![Wear OS 3+](https://img.shields.io/badge/Wear%20OS-3%2B-4285F4?logo=wearos&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Python](https://img.shields.io/badge/Python-no%20packages%20needed-3776AB?logo=python&logoColor=white)
![Windows](https://img.shields.io/badge/Laptop-Windows-0078D4)

</div>

## ✨ Features

- **Voice first:** tap Speak and say "open YouTube" or "volume 30"
- **One-tap tile:** swipe from the watch face and start talking
- **Quick buttons:** play/pause, volume, next slide and lock
- **Finds the laptop by itself:** no address to type on most networks
- **Free:** no account, no ads and no paid services

## 🗣️ What you can say

| Say | What happens |
|---|---|
| "Open YouTube" (or Google, Gmail, GitHub, WhatsApp, Instagram, Maps) | Opens the site |
| "Open calculator" (or notepad, paint, file explorer) | Opens the app |
| "Search for cricket score" | Searches Google |
| "Search YouTube for lofi music" | Searches YouTube |
| "Pause", "next", "previous", "mute" | Controls whatever is playing |
| "Volume up", "volume down", "volume 30" | Changes the volume |
| "Next slide", "previous slide" | Moves through a presentation |
| "Lock my PC" | Locks Windows |

## ⚙️ How it works

```mermaid
flowchart LR
    A["🎙️ You speak"] --> B["⌚ Watch turns it into text and signs it"]
    B -- "Wi-Fi" --> C["💻 Laptop checks the signature"]
    C --> D{"On the list?"}
    D -- "Yes" --> E["Does it"]
    D -- "No" --> F["Ignores it"]
```

## 🚀 Get started

You need a Windows laptop with [Python 3](https://www.python.org/downloads/), a watch with Wear OS 3 or later,
and [Android Studio](https://developer.android.com/studio). Both devices must be on the same Wi-Fi.

**1. Start the laptop program**

```powershell
cd laptop
python server.py
```

If Windows asks, allow it on **private networks**. Keep the window open.

**2. Install the watch app**

Open the `watch` folder in Android Studio, select your watch and press **Run**.

**3. Pair them (once)**

On the watch, tap **Enter code** and type the 10-digit code the laptop shows. Then tap **Speak**.

<details>
<summary><b>The watch can't find the laptop?</b></summary>

- Check that `server.py` is still running and both devices are on the same Wi-Fi.
- Set your Wi-Fi to **Private network** in Windows Settings.
- Scroll down in the watch app, tap **Type laptop address**, and enter the address `server.py` shows.

</details>

## ➕ Add your own command

To open another site, add one line to `SITES` in [`laptop/commands.py`](laptop/commands.py):

```python
"wikipedia": "https://www.wikipedia.org",
```

Restart `server.py` and say "open Wikipedia".

## 🔒 Security

- The laptop only does what is on its fixed list. Spoken words are never run as a program.
- Every command is signed with a key made from the pairing code, and the code is never sent.
- Old commands can't be recorded and sent again.
- Commands are signed but **not encrypted**, so someone on the same Wi-Fi could read them.
  Don't search for anything private.
- To change the pairing code, run `python server.py --new-code`, then enter the new one on the watch.

Turning speech into text is done by the watch's own speech service, which may use the internet.

## 📁 Project layout

| Folder | What's inside |
|---|---|
| [`laptop`](laptop) | The Python program that listens and carries out commands |
| [`watch`](watch) | The Wear OS app, in Kotlin with Compose |

Run the laptop tests with `python -m unittest` inside `laptop`.

## 🗺️ Ideas for later

- [ ] Encrypt commands
- [ ] Start the laptop program with Windows
- [ ] Mac and Linux support
