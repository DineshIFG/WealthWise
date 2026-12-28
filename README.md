# WealthWise

A personal budget tracker for Android. It reads spending from Gmail (bank alerts and receipts), sorts it into categories, and shows monthly summaries and category budgets. Everything stays on the phone: there is no server.

## What's in the app

| Screen | What it does |
|---|---|
| Setup | First start only: currency (guessed from the country), optional monthly income and first savings goal |
| Home | Left to spend per day, the daily check-in, the weekly recap, bills due, goals, this month's spending, income, a category donut, the cash wallet, budget alerts and recent transactions |
| Spending | Search and filter transactions by month, category and source (cash or inbox); tap one to fix it, or add a cash / card payment by hand |
| Plan | Budgets (a monthly limit per category, with warnings at 80% and 100%), savings goals, and bills with reminders |
| Summary | Last 6 months of spending, category totals and top merchants |
| Settings | Connect one or more Gmail inboxes, the ATM / cash wallet setting, currency picker, reminders, monthly income, import a CSV, backup, add categories |

## Project layout

- `core/`: plain Kotlin, no Android. CSV import, email parsers (Emirates NBD, Dream Dubai, plus a generic one), categorizer and summaries. Unit tested.
- `app/`: the Android app (Jetpack Compose, Room, Google Identity Services for Gmail).

## Build

Publishing to Google Play: see [PLAY_STORE.md](PLAY_STORE.md).
Ads (AdMob placements, ad unit names, frequency caps, test vs real IDs): see [ADS_PLAN.md](ADS_PLAN.md).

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
6. Bank alerts going to another inbox? Tap **Add another inbox** and pick that Google account. While the Google project is in **Testing**, every address you connect must be listed under **Test users** first, or Google blocks the sign-in.

Notes:
- While the Google project is in Testing, Google may ask you to sign in again about once a week. Settings then shows **Reconnect** next to that inbox.
- Each synced transaction remembers which inbox it came from. If the same alert reaches two connected inboxes, it is stored once (same Message-ID).
- Only Gmail can be connected. For Outlook, Yahoo or work email, set that mailbox to forward bank alerts to a connected Gmail.
- Letting other people use their own Gmail needs Google to verify the app: `gmail.readonly` is a restricted scope, so a public release needs Google's OAuth verification and a yearly security assessment. Testing mode allows up to 100 test users you add by hand.
- The app only searches for bank and receipt emails (`EmailParsers.GMAIL_QUERY`). The first sync looks back 6 months.
- Emirates NBD credit card bill payments are skipped (they would double-count card purchases), and OnlineBanking@ transfer emails are skipped because alert@ already reports them.

## Automatic sync and backup (Android)

- **When you open the app:** every connected inbox whose last sync is over 15 minutes old is synced quietly.
- **In the background:** about every 6 hours when the phone is online (Android WorkManager decides the exact time).
- Neither ever shows a Google screen. If Google needs you to sign in again, Settings marks that inbox and shows **Reconnect**.
- **Backup:** Settings → Backup → **Export all transactions (CSV)** saves every transaction in the CSV format below (oldest first). Importing that file on Android or iPhone restores everything, and rows already in the app are skipped.

## Cash wallet

An ATM withdrawal is money moving from the bank to your pocket, not spending. With **Settings → Cash wallet → ATM withdrawals go to the cash wallet** on (the default):

- Withdrawals from your bank emails go into the cash wallet and are left out of spending and budgets.
- Cash payments you add by hand (**+** on Spending, or **Add cash payment** on Home) are the spending, and come out of the cash wallet. So the withdrawn money is never counted twice.
- **Add cash** puts in cash that did not come from an ATM email (cash you already had, cash received). It is not income.
- Cash in hand = withdrawals + cash added − cash payments. Home shows it per currency.
- Turning the setting off makes withdrawals count as spending again (all of them). One withdrawal can be switched in its edit screen.

When updating from the earlier version, existing ATM withdrawals are moved to the cash wallet automatically.

## Currency

Pick the app currency in Settings. Totals, budgets and the cash wallet use it. Transactions in another currency (for example LKR spending synced from a Sri Lankan bank) keep their own currency and are listed as "Also spent, not in totals"; there is no conversion. When you change currency, the app asks whether to keep existing transactions as they are or mark them with the new currency (for when the old one was set by mistake). Amounts are stored with two decimals; JPY and KRW are shown without decimals.

## CSV format

```
date,amount,currency,merchant,category,source,message_id,description,kind,wallet,email_account
2026-11-02,1717.40,AED,DirectRemit,Remittance,Emirates NBD alert,1a19bd7951dc0a63,DirectRemit ref E6F57F9238D8,SPEND,BANK,me@gmail.com
```

Positive amounts are spending, negative amounts are income or refunds. `kind` is `SPEND` or `CASH_IN` (money moved into the cash wallet), `wallet` is `BANK` or `CASH`, and `email_account` is the inbox it was synced from. These three columns are optional, so older backups still import. Rows with a `message_id` already in the app are skipped, so re-importing is safe.

## Adding a bank

Add a class implementing `EmailTransactionParser` in `core/`, put it in `EmailParsers.all` before `GenericAlertParser`, and add a test with a sample email.
