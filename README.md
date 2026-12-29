<div align="center">

# 🎙️ Voice Remote

**Say it to your watch. Your laptop does it.**

Control a Windows laptop from a Wear OS watch, by voice and touchpad, directly over your own Wi-Fi.

![Wear OS 3+](https://img.shields.io/badge/Wear%20OS-3%2B-4285F4?logo=wearos&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?logo=kotlin&logoColor=white)
![Build](https://github.com/bhuvan849/VoiceRemote/actions/workflows/build.yml/badge.svg)
![Python](https://img.shields.io/badge/Python-3776AB?logo=python&logoColor=white)
![Windows](https://img.shields.io/badge/Laptop-Windows-0078D4)

</div>

## ✨ Features

- **Voice first:** tap Speak and say "open YouTube" or "volume 30"
- **Touchpad:** move the pointer, click, drag, scroll with the crown and type
- **Routines:** "study mode" can open your notes, start music and set the volume
- **One-tap tile:** swipe from the watch face and start talking
- **Presentations:** big next and back buttons, with a timer that buzzes before time is up
- **LG TV remote:** arrows, volume, apps, inputs and voice, straight from the watch with no laptop
- **Timers:** "pause in 30 minutes", "sleep in 1 hour"
- **Laptop battery** and quick buttons on your wrist
- **Finds the laptop by itself:** no address to type on most networks
- **Free:** no account, no ads and no paid services

## 🗣️ What you can say

| Say | What happens |
|---|---|
| "Open YouTube" (or Google, Gmail, GitHub, WhatsApp, Instagram, Maps) | Opens the site |
| "Open Chrome", "open Spotify" (any app in the Start menu) | Opens the app |
| "Type hello, I'll be late" | Types it where the cursor is |
| "Click", "right click", "double click", "scroll down" | Uses the mouse |
| "Search Harry Potter on Hotstar" (or YouTube, Netflix, Prime Video, Spotify, Amazon, Flipkart, Wikipedia, GitHub, Gmail, Maps) | Opens that site's results |
| "Search for Harry Potter" | Searches the site you're looking at, or Google |
| "Google cricket score" | Always searches Google |
| "Find invoice on this page" | Finds words on the page or in the document |
| "Pause", "next", "previous", "mute" | Controls whatever is playing |
| "Volume up", "volume down", "volume 30" | Changes the volume |
| "Next slide", "previous slide" | Moves through a presentation |
| "New tab", "close tab", "go back", "refresh" | Controls the browser |
| "Backspace", "delete 3 words", "delete line", "clear text" | Deletes text |
| "Copy", "paste", "undo", "press enter" | Presses the keys |
| "Switch window", "show desktop", "screenshot" | Controls Windows |
| "Lock my PC", "sleep" | Locks Windows, or puts it to sleep |
| "Shut down", "restart" | Waits a minute first, so you can say "cancel" |
| "Pause in 30 minutes", "sleep in 1 hour" | Does it later. "Cancel" stops all timers |
| "Where is my laptop?" | Plays a loud sound |

## 🖱️ Touchpad

Tap **Mouse** in the watch app. The whole screen becomes a touchpad.

| On the watch | On the laptop |
|---|---|
| Slide | Moves the pointer |
| Tap, or tap twice | Click, or double-click |
| Press and hold, then let go | Right-click |
| Turn the crown | Scroll |
| **Drag**, slide, then tap | Drags something and drops it |
| **Type** | Types where the cursor is |
| **⌫** tap / hold | Deletes a letter / word after word |
| **↵** | Presses Enter |

## 📺 LG TV remote

Works with LG smart TVs (webOS) on the same Wi-Fi. The laptop doesn't need to be on.

1. Turn on the TV, tap **TV remote** on the watch, then **Connect**.
2. Press **Accept** on the TV with its own remote. You do this once.

Then use the buttons, or say "open Netflix", "volume 15" or "HDMI 2". From the main microphone, add "on TV":
"open YouTube on TV", "turn off the TV".

Tap **Mouse** to move the TV's own pointer: slide to move, tap to click, press and hold for Back, and turn the
crown to scroll.

Say "search Harry Potter on Hotstar" to open the app. Select its search box, and the watch types the words for you.
This works in apps that use LG's own keyboard. Some apps, such as Netflix, have their own keyboard and don't accept
text from outside.

Older TVs may need **LG Connect Apps** turned on in their network settings. To turn the TV on from the watch, allow
turning on over Wi-Fi in the TV's settings. This doesn't work on every model.

## ⚙️ How it works

```mermaid
flowchart LR
    A["🎙️ You speak"] --> B["⌚ Watch turns it into text and encrypts it"]
    B -- "Wi-Fi" --> C["💻 Laptop checks it came from your watch"]
    C --> D{"On the list?"}
    D -- "Yes" --> E["Does it"]
    D -- "No" --> F["Ignores it"]
```

## 🚀 Get started

You need a Windows 10 or 11 laptop and a watch with Wear OS 3 or later, on the same Wi-Fi.

**1. Install the laptop app**

Download **VoiceRemote-Setup.exe** from [Releases](../../releases/latest) and run it. There's nothing else to install.

- Windows may say it doesn't recognise the app, because it isn't signed by a paid certificate. If you downloaded it
  from this page, choose **More info > Run anyway**.
- When the firewall asks, allow it on **private networks**.
- Tick **Start when I sign in to Windows** so that it's always ready.

**2. Install the watch app**

For now this needs [Android Studio](https://developer.android.com/studio): open the `watch` folder, select your watch
and press **Run**.

**3. Pair them (once)**

On the watch, tap **Enter code** and type the 10-digit code from the laptop window. Then tap the microphone.

<details>
<summary><b>The watch can't find the laptop?</b></summary>

- Check that Voice Remote is running on the laptop and both devices are on the same Wi-Fi.
- Set your Wi-Fi to **Private network** in Windows Settings.
- Scroll down in the watch app, tap **Type laptop address**, and enter the address shown in the laptop window.

</details>

## ➕ Add your own command

In the laptop window, press **Edit my commands**, change the list and save. There's no need to restart.

```json
{
  "sites": { "wikipedia": "https://www.wikipedia.org" },
  "searches": { "myntra": "https://www.myntra.com/{}" },
  "folders": { "downloads": "~/Downloads" },
  "routines": {
    "study mode": ["open notepad", "search YouTube for lofi music", "volume 20"]
  }
}
```

Say "open Wikipedia", "open downloads" or "study mode". A routine can use anything you could say,
and also appears as a button on the watch.

## 🔒 Security

- Everything is encrypted and signed with a key made from the pairing code. The code itself is never sent.
- Old messages can't be recorded and sent again.
- Spoken words are never run as a program. They only pick from a list of commands.
- The touchpad and typing give **full control of the laptop**, so treat the pairing code like a password,
  and use a screen lock on your watch.
- The encryption is built from standard parts (HMAC-SHA256 and PBKDF2) but hasn't been reviewed by an expert.
  Don't use it to type passwords.
- It can't control the Windows lock screen or programs running as administrator. Windows blocks that.
- To change the pairing code, press **New code** in the laptop window, then enter it on the watch.

Turning speech into text is done by the watch's own speech service, which may use the internet.

## 📁 Project layout

| Folder | What's inside |
|---|---|
| [`laptop`](laptop) | The Windows app, in Python. Run it from source with `python app.py` |
| [`watch`](watch) | The Wear OS app, in Kotlin with Compose |
| [`installer`](installer) | Makes the Windows installer |
| [`.github`](.github/workflows) | Tests and builds everything on each push |

Run the laptop tests with `python -m unittest` inside `laptop`.

## 🗺️ Ideas for later

- [ ] Samsung and Roku TVs
- [ ] Watch app on Google Play
- [ ] Buzz the watch when a download finishes
- [ ] Lock the laptop when you walk away
- [ ] Move the pointer by tilting your wrist
- [ ] Mac and Linux support
