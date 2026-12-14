# EldeRadio

An accessible, tremor-friendly Android audiobook player built for elderly listeners who enjoy `.mp3`, `.m4a`, and `.m4b` audiobooks.

## Highlights

- **Impossible to get lost:** Just two clear screens (`My Books` and `Player`) with huge high-contrast buttons, generous spacing, and 500ms tap debouncing so hand tremors don't trigger accidental double-taps.
- **Full audiobook chapter support:**
  - Single-file `.m4b` / `.m4a` embedded chapters (Nero `chpl` atoms and QuickTime chapter tracks).
  - Single-file `.mp3` ID3v2 `CHAP` chapters.
  - Multi-file book folders (automatically natural-sorted so `Chapter 2` precedes `Chapter 10`).
- **Remembers her exact place:** Saves chapter and exact timestamp continuously across books, with a gentle 3-second rewind when resuming after a break.
- **Auto-engaging night sleep timer:** Automatically stops playback after a set duration (default **10 minutes**) whenever anything plays during night hours (default **8:00 PM – 6:00 AM**), fading volume down smoothly and rewinding 10 seconds so she never misses her place.
- **Zero-login daily Google Drive sync:** Pulls books from an unlisted Google Drive folder via a read-only API key — she never has to sign in and can never be logged out.
- **Hidden Caregiver Settings:** Press and hold **"My Books"** for **5 seconds** to configure Google Drive, sleep timer hours, and updates.
- **Built-in GitHub Releases updater:** Automatically checks for newer versions during daily sync, downloads the verified APK in the background, and shows a calm one-tap update banner during daytime hours.

See [SETUP.md](SETUP.md) for step-by-step instructions on setting up Google Drive, signing/installing the APK on her phone, and pushing future updates.
