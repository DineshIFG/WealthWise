# WealthWise for iPhone

The iOS version of WealthWise, written in SwiftUI. It has the same screens and rules as the Android app, and everything stays on the phone.

| Screen | What it does |
|---|---|
| Home | This month's spending, income, a category donut, budget alerts and recent transactions |
| Spending | Search and filter by month and category; tap a row to fix it, or add one by hand (+) |
| Plan | Budgets (a monthly limit per category, with warnings at 80% and 100%), savings goals, and bills with reminders. The credit book (who owes whom) for daily income and businesses |
| Summary | Last 6 months of spending, category totals and top merchants |
| Settings | Connect one or more Gmail inboxes, Google client ID, ATM / cash wallet setting, currency picker, reminders, monthly income, import a CSV, export a CSV backup, add categories |

## Layout

- `WealthWiseCore/`: a Swift package with the logic, ported from the Android `core/` module: CSV import, the Emirates NBD, Dream Dubai and generic email parsers, the categorizer and summaries. It has the same unit tests (`swift test`).
- `WealthWise/`: the app (SwiftUI, SwiftData for storage, Swift Charts).
- `WealthWise.xcodeproj`: open this in Xcode 16 or newer.

Requires iOS 17 or newer.

## Getting it on your iPhone

Apple only lets an app run on an iPhone if it is signed with an Apple ID.

- With a **free Apple ID**, the app stops opening after **7 days** and must be signed again.
- With a **paid Apple Developer account** ($99 a year), it lasts a year.

### Option A: with a Mac

1. Install Xcode from the Mac App Store.
2. Open `ios/WealthWise.xcodeproj`.
3. Click the **WealthWise** target → **Signing & Capabilities** → **Team**, and pick your Apple ID (Add an Account… if it isn't there). If Xcode says the bundle ID is taken, change `com.dineshifg.wealthwise` to something else unique.
4. Plug in your iPhone, pick it at the top of Xcode, and press **Run** (▶).
5. On the iPhone, the first time: **Settings → Privacy & Security → Developer Mode → On**, and **Settings → General → VPN & Device Management** → trust your Apple ID.

### Option B: without a Mac

GitHub builds the app on a Mac for you on every push that changes `ios/` (workflow **iOS**).

1. Open the latest **iOS** run under **Actions** and download `wealthwise-ios-unsigned-ipa`. Unzip it to get `WealthWise-unsigned.ipa`.
2. On a Windows PC or Mac, install **Sideloadly** (https://sideloadly.io), plug in your iPhone, drop the `.ipa` in, enter your Apple ID and press **Start**. Sideloadly signs it with your Apple ID and installs it.
3. On the iPhone: turn on **Developer Mode** and trust your Apple ID as in step 5 above.
4. With a free Apple ID, repeat step 2 every 7 days, installing **over** the existing app with the same Apple ID. iOS treats that as an update, so your transactions, budgets and Gmail sign-in stay. Sideloadly's auto-refresh can do this for you while the PC and iPhone are on the same Wi-Fi.

Deleting the app, or installing with a different Apple ID, starts it empty. Use **Settings → Backup → Export all transactions (CSV)** now and then, and import that file again if you ever need to.

## Turning on Gmail sync (one-time)

Use the **same Google Cloud project** as the Android app (Gmail API already enabled, you are already a test user).

1. Go to https://console.cloud.google.com/ → your WealthWise project → **APIs & Services → Credentials**.
2. **Create credentials → OAuth client ID → iOS**.
   - Bundle ID: `com.dineshifg.wealthwise` (or whatever you set in Xcode).
   - App Store ID and Team ID can stay empty.
3. Copy the **Client ID** (it ends with `.apps.googleusercontent.com`).
4. In the app: **Settings → Google iOS client ID**, paste it, tap **Save client ID**.
5. Tap **Connect Gmail**, sign in, and allow read-only access.
6. For another inbox, tap **Add another inbox**; Google shows its account chooser. Each address must be a **Test user** in the Google project while it is in Testing.

Notes:
- Once connected, the app syncs by itself whenever you open it (if the last sync was over 15 minutes ago), and iOS also wakes it in the background now and then to sync. iOS decides when that happens (usually a few times a day, more if you use the app often), so open the app if you want the latest. **Sync all** still works any time.
- Each inbox has its own refresh token in the iPhone Keychain, so syncing needs no sign-in. While the Google project is in Testing, Google expires it about once a week; Settings then shows **Reconnect** next to that inbox.
- Removing an inbox asks whether to keep or delete its transactions, and revokes WealthWise's access at Google.
- The cash wallet, currency and CSV columns work exactly as on Android (see the main README).
- The app searches only for bank and receipt emails (same query as Android). The first sync looks back 6 months.
- Emirates NBD credit card bill payments are skipped (they would double-count card purchases), and OnlineBanking@ transfer emails are skipped because alert@ already reports them.

## CSV

Same format as Android:

```
date,amount,currency,merchant,category,source,message_id,description
2026-11-02,1717.40,AED,DirectRemit to Sri Lanka,Remittance to Sri Lanka,Emirates NBD alert,1a19bd7951dc0a63,DirectRemit ref E6F57F9238D8
```

Put the file in the Files app (iCloud Drive or On My iPhone), then **Settings → Choose CSV file**. Rows already imported are skipped.

## Keeping Android and iOS in step

The parsing rules exist twice: `core/` (Kotlin) and `ios/WealthWiseCore/` (Swift). When you change a parser or add a bank, change both and add the same test case to both.
