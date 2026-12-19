# EldeRadio Control Centre (Vercel)

A lightweight Next.js dashboard for managing **Public** (Grandma / default phones) vs **Private Testing** (beta tester phones) releases for **EldeRadio**.

## Deploy to Vercel (3 minutes — Free Hobby Plan)

1. Go to [vercel.com/new](https://vercel.com/new) and import **`maxb-git/EldeRadio`**.
2. Set **Root Directory** to **`control-centre`** (leave Framework Preset as **Next.js**).
3. Add these **Environment Variables** before clicking **Deploy**:
   - `ADMIN_PASSWORD` — strong password to sign into this web dashboard.
   - `TESTER_ACCESS_CODE` — long unguessable random string (at least 16 characters; 40+ recommended) that you will enter on your private test phone in Caregiver Settings.
   - `GITHUB_TOKEN` — a GitHub Fine-Grained Personal Access Token scoped **only** to `maxb-git/EldeRadio` with **Contents: Read and write** permission (so the Control Centre can update `release-channels.json` and track linked tester phones).
4. Click **Deploy**!

## Linking Your Test Phone as a Private Tester

1. Open **EldeRadio** (v1.2.0+) on your phone.
2. Press and hold **"My Books"** for **5 seconds** to open Caregiver Settings.
3. Scroll to the bottom (**Admin / Private Tester Access**).
4. Enter your Vercel Control Centre URL (e.g. `https://elderadio-control.vercel.app`) and your `TESTER_ACCESS_CODE`, then tap **Link Phone as Private Tester**.
5. Your phone immediately joins the **Private Testing** channel and downloads the assigned beta release (such as `v1.3.0-beta.1` with RSS Podcasts), while Public phones remain safely on `v1.2.0` until you click **Promote → Public** in the Control Centre!
