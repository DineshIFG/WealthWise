# Publishing WealthWise on Google Play

This is the one-time setup and the checklist for getting the Android app into Google Play.
The order matters: do steps 1 to 3 once, then build, then fill in Play Console.

## 1. Make your private upload key (on your own computer, once)

Google Play uses **Play App Signing**: Google keeps the real app signing key, and you sign each
upload with your own **upload key**. If the upload key is ever lost, Google can reset it, so it is
not the end of the world, but keep it safe and never commit it.

You need Java installed (Android Studio includes it; on Windows use the `keytool` from
`C:\Program Files\Android\Android Studio\jbr\bin`).

```bash
keytool -genkeypair -v \
  -keystore wealthwise-upload.jks \
  -alias wealthwise-upload \
  -keyalg RSA -keysize 4096 -validity 10000
```

It asks for a password (use a long one, the same for keystore and key is fine) and your name /
country. Save the `.jks` file and the password in a password manager or a safe backup.
**Do not put this file in the repo** (`.gitignore` already blocks `*.jks`).

Show its fingerprints (you need the SHA-1 later):

```bash
keytool -list -v -keystore wealthwise-upload.jks -alias wealthwise-upload
```

## 2. Add the GitHub secrets (once)

Turn the keystore into one line of base64:

- macOS / Linux: `base64 -i wealthwise-upload.jks | tr -d '\n' > upload.b64`
- Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("wealthwise-upload.jks")) > upload.b64`

GitHub → this repo → **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|---|---|
| `WW_UPLOAD_KEYSTORE_BASE64` | the content of `upload.b64` |
| `WW_UPLOAD_STORE_PASSWORD` | keystore password |
| `WW_UPLOAD_KEY_ALIAS` | `wealthwise-upload` |
| `WW_UPLOAD_KEY_PASSWORD` | key password |

Delete `upload.b64` afterwards.

Building on your own computer instead? Create `keystore.properties` next to `settings.gradle.kts`
(it is git-ignored):

```properties
storeFile=/full/path/to/wealthwise-upload.jks
storePassword=...
keyAlias=wealthwise-upload
keyPassword=...
```

then run `./gradlew :app:bundleRelease`.

## 3. Build the signed bundle (every release)

GitHub → **Actions → Release (Play Store AAB) → Run workflow**, type the version name
(for example `1.0.0`), and run. Or push a tag such as `v1.0.0`.

The workflow runs the tests, builds `app-release.aab` with R8 shrinking, checks that it is signed
with your upload key (and fails if it ever used the public debug key), and uploads two artifacts:

- `wealthwise-release-aab-…`: unzip it and upload the `.aab` to Play Console.
- `r8-mapping-…`: `mapping.txt`, upload it in Play Console (App bundle explorer → the version →
  Downloads → ReTrace mapping file) so crash reports are readable.

`versionCode` is `100 + the workflow run number`, so it always goes up. Change `versionName`
yourself for each release.

## 4. Fix Gmail sign-in for the Play version (after the first upload)

Play re-signs the app with Google's app signing key, so the installed app has a **different SHA-1**
from the debug build. Without this step, "Connect Gmail" fails for anyone who installs from Play.

1. Play Console → your app → **Test and release → Setup → App signing** (older menus:
   *Setup → App integrity → App signing*). Copy the **App signing key certificate → SHA-1**.
2. Google Cloud Console → **APIs & Services → Credentials → Create credentials → OAuth client ID →
   Android**: package `app.wealthwise`, paste that SHA-1. Keep the existing debug client
   (`C7:B0:86:…:2B`) too, so debug builds still work.
3. Optional: add another Android client with the **upload key** SHA-1 from step 1 if you install the
   signed AAB directly (for example with bundletool) before Play re-signs it.

## 5. Play Console checklist

Create the app: **Create app** → name *WealthWise*, default language, **App**, **Free**.

**Main store listing**
- [ ] Short description (80 chars), for example: *Track spending from your bank emails. Budgets and summaries, all on your phone.*
- [ ] Full description (what it does, that data stays on the phone, Gmail read-only)
- [ ] App icon 512×512: `play-store/icon-512.png`
- [ ] Feature graphic 1024×500: `play-store/feature-graphic-1024x500.png`
- [ ] At least 2 phone screenshots (take them on your phone; use sample data, not your real bank emails)
- [ ] Category: **Finance**. Contact email (required, it is shown publicly)

**App content (Policy → App content)**
- [ ] **Privacy policy**: `https://dineshifg.github.io/WealthWise/privacy.html` (from `docs/`).
      First replace `{{SUPPORT_EMAIL}}` in `docs/*.html` with your public support email.
- [ ] **App access**: "All or some functionality is restricted". Explain that Gmail sync needs a
      Google account and that the rest (manual cash payments, CSV import, budgets) works without
      sign-in. While the Google project is in Testing, reviewers cannot connect Gmail; say so.
- [ ] **Ads**: **Yes, my app contains ads** (Google AdMob, see `ADS_PLAN.md`).
- [ ] **Advertising ID**: **Yes**, the app uses the advertising ID, for **Advertising or marketing**
      (the Google Mobile Ads SDK adds the `AD_ID` permission).
- [ ] **Content rating**: fill the questionnaire (category *Utility / Productivity / Other*; no
      violence, no user-generated content, no gambling features). Expect "Everyone"/"3+".
- [ ] **Target audience**: 18 and over.
- [ ] **Data safety**: see below.
- [ ] **Financial features**: declare it is a personal budgeting / expense tracking app with no
      loans, payments, banking or crypto.
- [ ] Government app: No. Health: none. News: No.

**Data safety form (suggested answers, check them against the current form)**

The app contains the Google Mobile Ads SDK, so the answer is now **Yes, the app collects and
shares data**, but only what the ads SDK collects. Gmail and financial data still never leave the
phone. Google's own guide for the SDK: *AdMob Help → "Prepare for Google Play's data disclosure
requirements"*. Suggested answers:

- Does the app collect or share user data? **Yes.**
- Is all collected data encrypted in transit? **Yes.**
- Can users request deletion? Gmail data: delete by removing the inbox in Settings or uninstalling.
  Ads data: handled by Google (users can reset/delete their advertising ID in Android settings).

| Data type (form) | Collected | Shared | Purpose | Optional? |
|---|---|---|---|---|
| Location → **Approximate location** (from IP) | Yes | Yes | Advertising or marketing; Fraud prevention, security | Required |
| App activity → **App interactions** (ad views/taps) | Yes | Yes | Advertising or marketing; Analytics; Fraud prevention | Required |
| App info and performance → **Diagnostics**, **Crash logs** | Yes | Yes | Analytics; Fraud prevention | Required |
| Device or other IDs → **Device or other IDs** (advertising ID, app set ID) | Yes | Yes | Advertising or marketing; Analytics; Fraud prevention | Required |

- All four rows: *processed ephemerally: No*. They come only from the ads SDK, not from Gmail.
- **Gmail / financial data**: processed **only on the phone**, never sent to you or any server
  other than Google's Gmail API, so by Google's definition it is not "collected". If you prefer to
  be extra careful (Google sometimes asks about restricted Gmail scopes), also declare
  **Messages → Emails** and **Financial info → Purchase history** as *collected*, *not shared*,
  *processed ephemerally: No*, *required: No (users can choose)*, purpose **App functionality**
  only (never Advertising).
- Keep the answers consistent with `docs/privacy.html`.

**Testing and release**
- [ ] **New personal developer accounts must run a closed test first**: at least **12 testers
      opted in for 14 days in a row** before you can apply for production access.
      Testing → Closed testing → create a track, add testers by email list (or a Google Group),
      upload the AAB, share the opt-in link.
- [ ] Add every tester's Gmail as a **Test user** in Google Cloud (OAuth consent screen →
      Audience) too, otherwise their Gmail sign-in is blocked while the project is in Testing
      (limit 100 test users).
- [ ] After 14 days: Dashboard → **Apply for production** and answer the questions about the test.
- [ ] Before letting the public use Gmail sync, finish Google's OAuth verification of
      `gmail.readonly` (see `google-verification/README.md`).

## Release config in this repo

- `applicationId` `app.wealthwise` (permanent once uploaded), `minSdk` 26, `compileSdk`/`targetSdk`
  36 (Play requires API 36 for new apps and updates since 31 Aug 2026).
- Release builds: R8 minify + resource shrinking, rules in `app/proguard-rules.pro`.
- Adaptive launcher icon: `res/mipmap-anydpi-v26/ic_launcher.xml`.
- The committed `app/wealthwise-debug.jks` signs **debug builds only**; release builds are left
  unsigned unless the upload key is provided, so the public key can never end up in Play.
