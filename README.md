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
   - SHA-1: `C7:B0:86:9A:E0:73:EC:E8:41:79:B0:96:5E:9E:90:D6:E2:C6:6A:2B`
     (from `app/wealthwise-debug.jks`, which signs every debug build, both from GitHub Actions and Android Studio).
5. Open WealthWise → **Settings → Connect Gmail**, pick your account, and allow read-only access.

Notes:
- While the Google project is in Testing, Google may ask you to sign in again about once a week. Just tap **Sync now** and approve.
- The app only searches for bank and receipt emails (`EmailParsers.GMAIL_QUERY`). The first sync looks back 6 months.
- Emirates NBD credit card bill payments are skipped (they would double-count card purchases), and OnlineBanking@ transfer emails are skipped because alert@ already reports them.

## Automatic sync and backup (Android)

- **When you open the app:** if Gmail is connected and the last sync is over 15 minutes old, new emails are synced quietly.
- **In the background:** about every 6 hours when the phone is online (Android WorkManager decides the exact time).
- Neither ever shows a Google screen. If Google needs you to sign in again, Settings shows a note and the button becomes **Connect Gmail**.
- **Backup:** Settings → Backup → **Export all transactions (CSV)** saves every transaction in the CSV format below (oldest first). Importing that file on Android or iPhone restores everything, and rows already in the app are skipped.

## CSV format

```
date,amount,currency,merchant,category,source,message_id,description
2026-11-02,1717.40,AED,DirectRemit to Sri Lanka,Remittance to Sri Lanka,Emirates NBD alert,1a19bd7951dc0a63,DirectRemit ref E6F57F9238D8
```

Positive amounts are spending, negative amounts are income or refunds. Rows with a `message_id` already in the app are skipped, so re-importing is safe.

## Adding a bank

Add a class implementing `EmailTransactionParser` in `core/`, put it in `EmailParsers.all` before `GenericAlertParser`, and add a test with a sample email.
