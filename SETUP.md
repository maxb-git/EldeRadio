# EldeRadio — Caregiver Setup & Update Guide

Follow these steps once to set up Google Drive sync, install **EldeRadio** on her Android phone, and enable effortless future updates via GitHub Releases.

---

## Step 1: Prepare the Google Drive Folder (Zero-Login, Never Expires)

1. In your Google Drive, create a folder (e.g. **Grandma Audiobooks**).
2. Right-click the folder → **Share** → change **General access** to **Anyone with the link** with role **Viewer**.
3. Copy the folder link (it looks like `https://drive.google.com/drive/folders/1AbCdEf...xyz`).
4. Add audiobooks to the folder in either format:
   - **Single-file books:** Drop `.m4b`, `.m4a`, or `.mp3` files directly into the root folder.
   - **Multi-file books:** Create one subfolder per book (e.g. `Pride and Prejudice/`) containing numbered `.mp3`/`.m4a`/`.m4b` files (and an optional `cover.jpg` or `cover.png`).

---

## Step 2: Create a Free Read-Only Google Drive API Key (~2 minutes)

1. Go to [Google Cloud Console](https://console.cloud.google.com/) and create a project (e.g. `EldeRadio`).
2. Open **APIs & Services → Library**, search for **Google Drive API**, and click **Enable**.
3. Open **APIs & Services → Credentials → + Create Credentials → API key**.
4. *(Recommended)* Click **Edit API key** → under **API restrictions**, select **Restrict key** → check **Google Drive API** → **Save**.
5. Copy the API key (you'll paste it into Caregiver Settings on her phone in Step 4).

> Why an API Key + unlisted folder? Unlike personal Google OAuth sign-in (which expires every 7 days in Testing mode), an API key never expires and never asks her to sign into Google on her phone.

---

## Step 3: Create One Permanent Signing Keystore (Important for Auto-Updates!)

Android only allows an in-app update to install over an existing app if **both APKs are signed with the same keystore**.

Run this once in PowerShell on your PC (keep `elderadio-release.jks` backed up safely — it is `.gitignore`d and must **never** be committed):

```powershell
keytool -genkeypair -v `
  -keystore elderadio-release.jks `
  -alias elderadio `
  -keyalg RSA -keysize 2048 -validity 10000
```

### Use it for local signed release builds
Add these lines to your local `local.properties` (never committed):

```properties
ELDERADIO_KEYSTORE_FILE=elderadio-release.jks
ELDERADIO_KEYSTORE_PASSWORD=your_keystore_password
ELDERADIO_KEY_ALIAS=elderadio
ELDERADIO_KEY_PASSWORD=your_key_password
```

Then build your signed release APK:
```powershell
.\gradlew.bat assembleRelease
```
The signed APK will be at:
`app\build\outputs\apk\release\app-release.apk`

### Add the same keystore to GitHub Actions Secrets (for automatic GitHub Releases)
1. Convert the keystore to Base64 in PowerShell:
   ```powershell
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("elderadio-release.jks")) | Set-Clipboard
   ```
2. In your GitHub repo (**Settings → Secrets and variables → Actions → New repository secret**), add:
   - `ELDERADIO_KEYSTORE_BASE64` — pasted Base64 string
   - `ELDERADIO_KEYSTORE_PASSWORD` — your keystore password
   - `ELDERADIO_KEY_ALIAS` — `elderadio`
   - `ELDERADIO_KEY_PASSWORD` — your key password

---

## Step 4: First-Time In-Person Install on Her Phone

1. Transfer `app-release.apk` (or `app-debug.apk` if testing) to her Android phone (USB cable, email, or file transfer) and tap it to install.
2. Open **EldeRadio** and grant Notifications permission if prompted (so playback controls show cleanly on the lock screen).
3. **Open hidden Caregiver Settings:** Press and hold the **"My Books"** title at the top of the screen for **5 continuous seconds** (a thin gold bar fills along the bottom of the header).
4. In **Caregiver Settings**:
   - **1. Google Drive Sync:** Paste your Drive Folder URL (or Folder ID) and API Key → tap **Save Drive** → tap **Sync Now** to verify her first books download!
   - **2. Night Sleep Timer:** Confirm defaults (**8:00 PM – 6:00 AM**, **10 min**) or adjust as needed → tap **Save Sleep Timer**.
   - **3. Automatic App Updates:** Confirm the GitHub Repo is `maxb-git/EldeRadio` (leave Token blank since the repo is Public), and tap **"Open Android Permission Setting"** to toggle **"Allow from this source"** ON for EldeRadio once.
5. Tap **Done** — her phone is now ready!

---

## Step 5: Pushing Future Updates Automatically

Whenever you make an improvement or fix a bug and want her phone to update:

```bash
git tag v1.0.1
git push origin v1.0.1
```

GitHub Actions (`.github/workflows/release.yml`) will automatically:
1. Run all unit tests.
2. Build and sign `EldeRadio-1.0.1-release.apk` + its `.sha256` checksum.
3. Publish a GitHub Release tagged `v1.0.1`.

Within 24 hours (on her next daily sync), EldeRadio downloads the verified APK in the background and shows a calm **"New App Update Ready — Tap to Update"** button at the top of **My Books** (hidden during night hours so it never disturbs bedtime listening). One tap on **Update** installs it while keeping all her books, playback positions, and Drive settings intact!

---

## Step 6: Remote Caregiver Portal (For You, Your Father & Family)

Your Vercel Control Centre (`control-centre/`) includes a **Listener Phones & Remote Settings** portal where multiple caregivers can remotely manage Grandma's phone without visiting:

1. In Vercel → **Project Settings → Environment Variables**, optionally add:
   - `CAREGIVER_PASSWORDS` — comma-separated passwords for family caregivers (e.g. your father). Caregivers can manage listener profiles, podcasts, sleep timers, and 2:00 AM nightly sync without seeing admin release controls.
   - *(All Drive API keys, folder IDs, and sync codes are encrypted with AES-256-GCM before being saved to `listener-profiles.enc.json`, so zero secrets are readable in your public GitHub repo.)*
2. Sign into your Vercel Caregiver Portal → click **+ Create Listener Profile** (e.g. `Grandma's Phone`).
3. On her phone (one-time), open Caregiver Settings → **5. Remote Caregiver Portal Link** → enter the Portal URL, **Profile ID**, and **Sync Key** → tap **Link to Caregiver Portal**.
4. From then on, any caregiver can add/remove podcasts, edit Drive settings, or adjust her sleep timer & 2:00 AM sync from any browser — her phone silently pulls changes automatically!

---

## Step 7 (Optional): Silent Zero-Tap App Updates via Google Play Internal Testing

If you want Android app updates to install **100% silently overnight with zero popups or taps** (and to prepare for future commercial publishing):

1. Register a [Google Play Developer](https://play.google.com/console) account (one-time \$25 / ~£20 fee).
2. Click **Create app** → name it **EldeRadio** → choose App / Free.
3. In the left menu, go to **Testing → Internal testing** (no public Play Store review delay and no 12-tester minimum!).
4. Under **Testers**, create an email list containing your grandmother's Gmail address (and yours), and copy the **Join on Android / Web** link.
5. Under **Releases → Create new release**, upload the signed **`EldeRadio-<version>-release.aab`** file attached to every GitHub Release → click **Next → Start rollout to Internal testing**.
6. Send her the Play Store invite link once (or open it on her phone during your next visit) → tap **Accept invite → Download on Google Play → Install**.
   *(If a sideloaded APK is already installed with a different Play App Signing key, uninstall the sideloaded copy once before installing from Google Play.)*

From that point forward, whenever you upload a new `.aab` to Internal Testing, **Google Play automatically updates EldeRadio in the background with zero interaction from her**, while your Vercel Caregiver Portal & 2:00 AM nightly sync silently keep her podcasts, settings, and audiobooks up to date!

