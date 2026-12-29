# Voice Remote

Say a command to your Wear OS watch and your Windows laptop does it. It works over
your own Wi-Fi, with no account and no cloud server of its own.

## Use it
1. On the laptop: `cd laptop`, then `python server.py`. Allow it on **private** networks if Windows asks.
2. Open the `watch` folder in Android Studio and press **Run** with your watch selected.
3. On the watch, tap **Enter code** and type the 10-digit code the laptop shows. You do this once.
4. Tap **Speak**.

## Commands
| Say | What happens |
|---|---|
| open YouTube, Google, Gmail, GitHub, WhatsApp, Instagram, Maps | Opens the site |
| open calculator, notepad, paint, file explorer | Opens the app |
| search for ..., search YouTube for ... | Opens the search results |
| pause, next, previous, mute | Controls whatever is playing |
| volume up, volume down, volume 30 | Changes the volume |
| next slide, previous slide | Presses the right or left arrow key |
| lock my PC | Locks Windows |

Add your own in `laptop/commands.py`.

## How it stays safe
- The laptop only does what is on the list in `commands.py`.
- Every command is signed using the pairing code. The code itself is never sent.
- Commands are signed but not hidden: someone on the same Wi-Fi could read them, so don't
  search for anything private.
- Run `python server.py --new-code` to change the code.

## Tests
`cd laptop` then `python -m unittest`
