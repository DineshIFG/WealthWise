# WealthWise

A personal budget tracker for Android. It reads spending from Gmail (bank alerts and receipts), sorts it into categories, and shows monthly summaries and category budgets. Everything stays on the phone: there is no server.

## What's in the app

| Screen | What it does |
|---|---|
| Home | This month's spending, income, a category donut, budget alerts and recent transactions |
| Spending | Search and filter transactions by month and category; tap one to fix it, or add one by hand |
| Budgets | A monthly limit per category, with warnings at 80% and 100% |
| Summary | Last 6 months of spending, category totals and top merchants |
| Settings | Connect Gmail and sync, import a CSV, currency (AED by default), add categories |

## Project layout

- `core/`: plain Kotlin, no Android. CSV import, email parsers (Emirates NBD, Dream Dubai, plus a generic one), categorizer and summaries. Unit tested.
- `app/`: the Android app (Jetpack Compose, Room, Google Identity Services for Gmail).

## Build

- **Easiest:** every push to `main` runs GitHub Actions, which builds a debug APK. Open the latest run under **Actions**, download `wealthwise-debug-apk`, and install it on your phone (allow "install unknown apps" for your browser or Files app).
- **Android Studio:** open this folder and press Run.
- **Core tests only (no Android SDK needed):** `./gradlew -PcoreOnly=true :core:test`

## Turning on Gmail sync (one-time, about 10 minutes)

The app uses your own Google Cloud project, so no third party ever sees your email. Because only you use it, Google doesn't need to review the app.

1. Go to https://console.cloud.google.com/ and create a project, for example "WealthWise".
2. **APIs & Services → Library**, search for **Gmail API**, and click **Enable**.
3. **APIs & Services → OAuth consent screen** (or **Google Auth Platform**): choose **External**, fill in the app name and your email, and add the scope `https://www.googleapis.com/auth/gmail.readonly`. Under **Test users** (Audience), add your own Gmail address. Leave the app in **Testing**.
4. **Credentials → Create credentials → OAuth client ID → Android**:
   - Package name: `app.wealthwise`
   - SHA-1: the fingerprint of the key that signs the APK you install.
     - For APKs built by GitHub Actions, the debug key changes on each runner, so for a stable key add a keystore to the repo secrets (ask Claude to set this up), or build from Android Studio.
     - For Android Studio builds, run `./gradlew signingReport` and copy the SHA1 of the `debug` variant.
5. Open WealthWise → **Settings → Connect Gmail**, pick your account, and allow read-only access.

Notes:
- While the Google project is in Testing, Google may ask you to sign in again about once a week. Just tap **Sync now** and approve.
- The app only searches for bank and receipt emails (`EmailParsers.GMAIL_QUERY`). The first sync looks back 6 months.
- Emirates NBD credit card bill payments are skipped (they would double-count card purchases), and OnlineBanking@ transfer emails are skipped because alert@ already reports them.

## CSV format

```
date,amount,currency,merchant,category,source,message_id,description
2026-11-02,1717.40,AED,DirectRemit to Sri Lanka,Remittance to Sri Lanka,Emirates NBD alert,1a19bd7951dc0a63,DirectRemit ref E6F57F9238D8
```

Positive amounts are spending, negative amounts are income or refunds. Rows with a `message_id` already in the app are skipped, so re-importing is safe.

## Adding a bank

Add a class implementing `EmailTransactionParser` in `core/`, put it in `EmailParsers.all` before `GenericAlertParser`, and add a test with a sample email.
